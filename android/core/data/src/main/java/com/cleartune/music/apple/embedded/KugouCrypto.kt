package com.cleartune.music.apple.embedded

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.zip.Inflater
import javax.crypto.Cipher

/**
 * Pure protocol primitives used by KuGou's public music endpoints.
 *
 * These are ports of the MIT-licensed KuGouMusicApi helpers that previously
 * ran in the Node gateway (request signing, device MID derivation, RSA
 * parameter protection and KRC decoding). Keeping them in-process means the
 * installed app has no dependency on a PC-side server.
 */
internal object KugouCrypto {
    const val APP_ID = 1005
    const val CLIENT_VER = 20489
    const val SRC_APP_ID = 2919
    private const val ANDROID_SALT = "OIlwieks28dk2k092lksi2UIkp"
    private const val WEB_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
    private const val SIGN_KEY_SALT = "57ae12eb6890223e355ccfcb74edf70d"
    private const val TRACKER_SALT = "185672dd44712f60bb1736df5a377e82"

    // Standard-edition public key published by KuGouMusicApi (util/crypto.js).
    private const val RSA_PUBLIC_KEY_DER =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDIAG7QOELSYoIJvTFJhMpe1s/g" +
            "bjDJX51HBNnEl5HXqTW6lQ7LC8jr9fWZTwusknp+sVGzwd40MwP6U5yDE27M/X1+" +
            "UR4tvOGOqp94TJtQ1EPnWGWXngpeIW5GxoQGao1rmYWAu6oi1z9XkChrsUdC6DJE" +
            "5E221wf/4WLFxwAtRQIDAQAB"

    private val random = SecureRandom()
    private val hexChars = "0123456789abcdef".toCharArray()

    private val rsaKey: RSAPublicKey by lazy {
        val der = Base64.decode(RSA_PUBLIC_KEY_DER, Base64.DEFAULT)
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as RSAPublicKey
    }

    fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (index in digest.indices) {
            val value = digest[index].toInt() and 0xff
            out[index * 2] = hexChars[value ushr 4]
            out[index * 2 + 1] = hexChars[value and 0x0f]
        }
        return String(out)
    }

    /** Mirrors JavaScript's string coercion for the parameter shapes we sign. */
    fun jsString(value: Any?): String = when (value) {
        null -> ""
        JSONObject.NULL -> "null"
        is String -> value
        is Boolean -> value.toString()
        is Int, is Long, is Short, is Byte, is BigInteger -> value.toString()
        is Float, is Double -> {
            val number = (value as Number).toDouble()
            if (number.isFinite() && number == Math.floor(number) && Math.abs(number) < 1e15) number.toLong().toString() else number.toString()
        }
        is JSONObject, is JSONArray -> value.toString()
        else -> value.toString()
    }

    fun paramsString(params: Map<String, *>): String =
        params.keys.sorted().joinToString("") { key -> "$key=${jsString(params[key])}" }

    fun signatureAndroid(params: Map<String, *>, data: String): String =
        md5(ANDROID_SALT + paramsString(params) + data + ANDROID_SALT)

    fun signatureWeb(params: Map<String, *>, data: String): String =
        md5(WEB_SALT + paramsString(params) + data + WEB_SALT)

    fun paramsKey(data: String, appid: Int = APP_ID, clientver: Int = CLIENT_VER): String =
        md5("$appid$ANDROID_SALT$clientver$data")

    fun signKey(hash: String, mid: String, userid: Any?, appid: Any?): String {
        val resolvedAppId = if (appid == null || appid == "" || appid == 0) APP_ID else appid
        val resolvedUser = if (userid == null || userid == "" || userid == 0) 0 else userid
        return md5("$hash$SIGN_KEY_SALT${jsString(resolvedAppId)}$mid${jsString(resolvedUser)}")
    }

    /** Key used by the official tracker payload (`/v6/priv_url`). */
    fun trackerKey(hash: String, mid: String, userid: Any?): String {
        val resolvedUser = if (userid == null || userid == "" || userid == 0) 0 else userid
        return md5("$hash$TRACKER_SALT${APP_ID}$mid${jsString(resolvedUser)}")
    }

    /**
     * Raw RSA (m^e mod n) with zero left-padding, used for the encrypted `p`
     * profile parameter. This is the exact scheme of the reference helper,
     * not a bespoke crypto construction.
     */
    fun rsaEncryptUnpadded(data: String): String {
        val modulus = rsaKey.modulus
        val keyLength = (modulus.bitLength() + 7) / 8
        val message = BigInteger(1, data.toByteArray(Charsets.UTF_8))
        val encrypted = message.modPow(rsaKey.publicExponent, modulus)
        return encrypted.toString(16).padStart(keyLength * 2, '0').uppercase(Locale.ROOT)
    }

    /**
     * The JS reference copies the short plaintext at the start of a fixed-width
     * block, i.e. zero-pads on the RIGHT. That is a different integer from
     * [rsaEncryptUnpadded]'s left-aligned numeric value. Account endpoints that
     * protect `p` use this variant.
     */
    fun rsaEncryptRightPadded(data: String): String {
        val modulus = rsaKey.modulus
        val keyLength = (modulus.bitLength() + 7) / 8
        val input = data.toByteArray(Charsets.UTF_8)
        require(input.size <= keyLength) { "RSA plaintext too long" }
        val block = ByteArray(keyLength)
        input.copyInto(block)
        val encrypted = BigInteger(1, block).modPow(rsaKey.publicExponent, modulus)
        return encrypted.toString(16).padStart(keyLength * 2, '0').uppercase(Locale.ROOT)
    }

    /** RSAES-PKCS1-v1_5 with the standard public key, hex encoded. */
    fun rsaEncryptPkcs1(data: String): String {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, rsaKey)
        return cipher.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    /** KuGou's virtual device identifier: MD5 viewed as a big decimal number. */
    fun calculateMid(input: String): String = BigInteger(md5(input), 16).toString(10)

    fun randomString(length: Int, alphabet: String = "1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZ"): String {
        val builder = StringBuilder(length)
        repeat(length) { builder.append(alphabet[random.nextInt(alphabet.length)]) }
        return builder.toString()
    }

    fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        val out = StringBuilder(byteCount * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xff
            out.append(hexChars[value ushr 4]).append(hexChars[value and 0x0f])
        }
        return out.toString()
    }

    fun base64DecodeUtf8(content: String): String = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)

    /**
     * KRC files are Base64 -> 4-byte header removed -> repeating XOR key ->
     * zlib stream. Returns an empty string when the payload is not valid KRC.
     */
    fun decodeKrcBase64(content: String): String {
        val bytes = runCatching { Base64.decode(content, Base64.DEFAULT) }.getOrNull() ?: return ""
        if (bytes.size <= 4) return ""
        val key = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
        val decoded = ByteArray(bytes.size - 4)
        for (index in decoded.indices) {
            val source = bytes[index + 4].toInt() and 0xff
            decoded[index] = (source xor key[index % key.size]).toByte()
        }
        val inflater = Inflater()
        return try {
            inflater.setInput(decoded)
            val output = ByteArrayOutputStream(decoded.size * 2)
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    output.write(buffer, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                } else {
                    break
                }
            }
            String(output.toByteArray(), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        } finally {
            inflater.end()
        }
    }
}
