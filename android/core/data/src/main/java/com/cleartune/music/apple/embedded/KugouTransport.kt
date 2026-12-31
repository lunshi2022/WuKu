package com.cleartune.music.apple.embedded

import com.cleartune.music.data.ApiException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/** One upstream call description, mirroring the vendored request options. */
internal class KugouRequest(
    val path: String,
    val baseUrl: String = "https://gateway.kugou.com",
    val method: String = "GET",
    val params: Map<String, Any?> = emptyMap(),
    val data: Any? = null,
    val headers: Map<String, String> = emptyMap(),
    val cookie: Map<String, String> = emptyMap(),
    val encryptType: String = "android",
    val encryptKey: Boolean = false,
    val clearDefaultParams: Boolean = false,
    val clearDefaultHeaders: Boolean = false,
    val notSignature: Boolean = false,
    /**
     * Some account endpoints authenticate from the Cookie header rather than
     * from token/userid query parameters. Existing catalogue requests keep
     * their original wire shape; new account calls opt in explicitly.
     */
    val sendCookieHeader: Boolean = false,
)

internal class KugouResponse(
    val body: JSONObject,
    val raw: String,
    val cookies: List<String>,
    val httpStatus: Int,
    val bytes: ByteArray = ByteArray(0),
)

/**
 * Small in-process HTTP client for KuGou upstream services. It reproduces the
 * signing and parameter rules of KuGouMusicApi's `createRequest` without Node,
 * axios or any local listening port.
 */
internal class KugouTransport {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun execute(request: KugouRequest): KugouResponse {
        val cookie = request.cookie
        val dfid = cookie["dfid"]?.takeIf { it.isNotEmpty() } ?: "-"
        val mid = cookie["KUGOU_API_MID"] ?: ""
        val uuid = "-"
        val token = cookie["token"].orEmpty()
        val userid = cookie["userid"].orEmpty()
        val now = System.currentTimeMillis() / 1000

        val params = LinkedHashMap<String, Any?>()
        if (!request.clearDefaultParams) {
            params["dfid"] = dfid
            params["mid"] = mid
            params["uuid"] = uuid
            params["appid"] = KugouCrypto.APP_ID
            params["clientver"] = KugouCrypto.CLIENT_VER
            params["clienttime"] = now
            if (token.isNotEmpty()) params["token"] = token
            if (userid.isNotEmpty() && userid != "0") params["userid"] = userid
        }
        params.putAll(request.params)

        val headers = LinkedHashMap<String, String>()
        if (!request.clearDefaultHeaders) {
            headers["User-Agent"] = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi"
            headers.putAll(request.headers)
            headers["dfid"] = dfid
            headers["clienttime"] = KugouCrypto.jsString(params["clienttime"] ?: now)
            headers["mid"] = mid
            headers["kg-rc"] = "1"
            headers["kg-thash"] = "5d816a0"
            headers["kg-rec"] = "1"
            headers["kg-rf"] = "B9EDA08A64250DEFFBCADDEE00F8F25F"
            if (!headers.keys.any { it.equals("Accept", ignoreCase = true) }) headers["Accept"] = "application/json, text/plain, */*"
        } else {
            headers.putAll(request.headers)
        }
        if (request.sendCookieHeader && request.cookie.isNotEmpty() && !headers.keys.any { it.equals("Cookie", ignoreCase = true) }) {
            headers["Cookie"] = request.cookie.entries.joinToString("; ") { (key, value) -> "$key=$value" }
        }

        if (request.encryptKey) {
            params["key"] = KugouCrypto.signKey(
                KugouCrypto.jsString(params["hash"]),
                mid,
                params["userid"],
                params["appid"] ?: KugouCrypto.APP_ID,
            )
        }

        val dataBytes: ByteArray = when (val data = request.data) {
            null -> ByteArray(0)
            is ByteArray -> data
            is JSONObject -> data.toString().toByteArray(Charsets.UTF_8)
            is String -> data.toByteArray(Charsets.UTF_8)
            else -> data.toString().toByteArray(Charsets.UTF_8)
        }
        val dataString: String = if (request.data is ByteArray) "" else String(dataBytes, Charsets.UTF_8)

        if (!params.containsKey("signature") && !request.notSignature) {
            params["signature"] = when (request.encryptType) {
                "web" -> KugouCrypto.signatureWeb(params, dataString)
                else -> KugouCrypto.signatureAndroid(params, dataString)
            }
        }

        val endpoint = request.baseUrl.trimEnd('/') + request.path
        val parsed = endpoint.toHttpUrlOrNull() ?: throw ApiException("上游地址无效。", "BAD_UPSTREAM_URL")
        val urlBuilder = parsed.newBuilder()
        for ((key, value) in params) {
            if (value == null) continue
            urlBuilder.addQueryParameter(key, KugouCrypto.jsString(value))
        }

        val method = request.method.uppercase()
        val builder = Request.Builder().url(urlBuilder.build())
        for ((key, value) in headers) {
            if (key.equals("Content-Type", ignoreCase = true) && method == "POST") continue
            builder.header(key, value)
        }
        if (method == "POST") {
            val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                ?: "application/json;charset=utf-8"
            val body = dataBytes.toRequestBody(contentType.toMediaTypeOrNull())
            builder.post(body)
        } else {
            builder.get()
        }

        try {
            client.newCall(builder.build()).execute().use { response ->
                val bytes = response.body?.bytes() ?: ByteArray(0)
                val raw = String(bytes, Charsets.UTF_8)
                val json = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                val setCookies = response.headers.values("Set-Cookie")
                return KugouResponse(json, raw, setCookies, response.code, bytes)
            }
        } catch (error: IOException) {
            throw ApiException("网络连接失败，请检查网络后重试。", "NETWORK_ERROR")
        }
    }
}

/** Merge Set-Cookie values into the virtual device / login cookie map. */
internal fun mergeCookies(cookie: Map<String, String>, setCookies: List<String>): LinkedHashMap<String, String> {
    val merged = LinkedHashMap(cookie)
    for (raw in setCookies) {
        val text = raw.trim()
        val first = text.indexOf('=')
        if (first < 1) continue
        val key = text.substring(0, first).trim()
        val value = text.substring(first + 1).substringBefore(';').trim()
        if (key.isNotEmpty() && value.isNotEmpty()) merged[key] = decodeUriComponentSafe(value)
    }
    return merged
}

private fun decodeUriComponentSafe(value: String): String = runCatching {
    URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
}.getOrDefault(value)
