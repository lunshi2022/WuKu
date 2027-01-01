package com.cleartune.music.apple.embedded

import com.cleartune.music.data.ApiException
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated KuGou account operations. This file intentionally starts with
 * read-only routes so their real response shapes can be verified before any
 * mutation is exposed to the UI. Credentials are only placed in the request
 * sent to KuGou; none of these helpers log URLs, cookies or raw payloads.
 */

private const val LITE_APP_ID = "3116"
private const val LITE_CLIENT_VER = "11440"
private const val LITE_APP_KEY = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA"

/**
 * Lite-edition public key published by the MIT-licensed KuGouMusicApi. It is
 * only a public key; the lite grade service expects raw RSA over a zero-left-
 * padded block rather than WuKu's existing standard-profile operation.
 */
private const val LITE_RSA_PUBLIC_KEY_DER =
    "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDECi0Np2UR87scwrvTr72L6oO01rBbbBPriSDFPxr3" +
        "Z5syug0O24QyQO8bg27+0+4kBzTBTBOZ/WWU0WryL1JSXRTXLgFVxtzIY41Pe7lPOgsfTCn5kZcv" +
        "KhYKJesKnnJDNr5/abvTGf+rHG3YRwsCHcQ08/q6ifSioBszvb3QiwIDAQAB"

internal object AccountCrypto {
    private val liteKey: java.security.interfaces.RSAPublicKey by lazy {
        val der = android.util.Base64.decode(LITE_RSA_PUBLIC_KEY_DER, android.util.Base64.DEFAULT)
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as java.security.interfaces.RSAPublicKey
    }

    /** KuGou's raw RSA helper: plaintext is right-zero-padded to modulus width before m^e mod n. */
    fun rsaRawHexLite(data: String): String {
        val modulus = liteKey.modulus
        val length = (modulus.bitLength() + 7) / 8
        val bytes = data.toByteArray(Charsets.UTF_8)
        require(bytes.size <= length) { "RSA plaintext too long" }
        val block = ByteArray(length)
        bytes.copyInto(block)
        val encrypted = BigInteger(1, block).modPow(liteKey.publicExponent, modulus)
        return encrypted.toString(16).padStart(length * 2, '0').uppercase(Locale.ROOT)
    }

    fun liteSignParamsKey(clientTime: Long, clientVer: String = LITE_CLIENT_VER): String =
        KugouCrypto.md5("$LITE_APP_ID$LITE_APP_KEY$clientVer$clientTime")

    private val random = SecureRandom()
    private const val SEED_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    /** Same shape as the reference playlistAesEncrypt: 6-char seed -> MD5 hex -> ASCII key/IV. */
    fun playlistAesEncrypt(plain: String): Pair<String, ByteArray> {
        val seed = CharArray(6) { SEED_ALPHABET[random.nextInt(SEED_ALPHABET.length)] }.concatToString()
        val digest = KugouCrypto.md5(seed).toByteArray(Charsets.US_ASCII)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(digest.copyOfRange(0, 16), "AES"),
            IvParameterSpec(digest.copyOfRange(16, 32)),
        )
        return seed to cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    fun playlistAesDecrypt(cipherBytes: ByteArray, seed: String): String {
        val digest = KugouCrypto.md5(seed).toByteArray(Charsets.US_ASCII)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(digest.copyOfRange(0, 16), "AES"),
            IvParameterSpec(digest.copyOfRange(16, 32)),
        )
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    private fun aesHex(plain: ByteArray, key: String, iv: String, encrypt: Boolean): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        val ivSpec = IvParameterSpec(iv.toByteArray(Charsets.UTF_8))
        if (encrypt) {
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
            return cipher.doFinal(plain)
        }
        cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
        return cipher.doFinal(plain)
    }

    private fun ByteArray.toLowerHex(): String = joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "invalid hex" }
        return ByteArray(hex.length / 2) { index -> hex.substring(index * 2, index * 2 + 2).toInt(16).toByte() }
    }

    /** Fixed-key AES-CBC hex encryption used by the official client's token-refresh body. */
    fun aesFixedHex(plain: String, key: String, iv: String): String =
        aesHex(plain.toByteArray(Charsets.UTF_8), key, iv, encrypt = true).toLowerHex()

    /**
     * Mirrors cryptoAesEncrypt({}) without an explicit key: a random 16-character
     * seed is returned, and the AES-256 key/IV are derived from MD5(seed).
     */
    fun aesWithGeneratedSeed(plain: String): Pair<String, String> {
        val seed = KugouCrypto.randomString(16).lowercase(Locale.ROOT)
        val derived = KugouCrypto.md5(seed).substring(0, 32)
        val hex = aesHex(plain.toByteArray(Charsets.UTF_8), derived, derived.substring(16, 32), encrypt = true).toLowerHex()
        return seed to hex
    }

    fun aesDecryptWithSeedHex(hex: String, seed: String): String {
        val derived = KugouCrypto.md5(seed).substring(0, 32)
        val plain = aesHex(hexToBytes(hex), derived, derived.substring(16, 32), encrypt = false)
        return String(plain, Charsets.UTF_8)
    }
}

private fun EmbeddedBackend.authenticatedCookie(): LinkedHashMap<String, String> {
    val cookie = requestCookie()
    if (cookie["token"].isNullOrBlank() || cookie["userid"].isNullOrBlank()) {
        throw ApiException("请先登录酷狗账号，再查看账号资料。", "UNAUTHENTICATED", 401)
    }
    return cookie
}

/** Account endpoints return business failures with HTTP 200; surface login expiry explicitly. */
private fun accountAssertOk(body: JSONObject, label: String): JSONObject {
    if (body.length() == 0) throw ApiException("$label：上游暂时没有返回内容，请稍后重试。", "EMPTY_UPSTREAM_RESPONSE", 502)
    val code = body.opt("error_code")?.toString().orEmpty().ifBlank { body.opt("errcode")?.toString().orEmpty() }
    val status = body.opt("status")?.toString()
    val failed = status == "0" || (code.isNotBlank() && code != "0")
    if (!failed) return body
    if (code == "20017" || code == "20018") {
        throw ApiException("酷狗登录已过期，请重新扫码登录后再同步账号资料。", "SESSION_EXPIRED", 401)
    }
    throw ApiException("${label}暂时被上游拒绝（${code.ifBlank { "UNKNOWN" }}），请稍后重试。", "UPSTREAM_REJECTED", 502)
}

/** Raw `/user/playlist` request; callers decide how to validate the envelope. */
internal fun EmbeddedBackend.accountPlaylistsRaw(page: Int, pageSize: Int): KugouResponse {
    val cookie = authenticatedCookie()
    val userId = cookie["userid"].orEmpty()
    val token = cookie["token"].orEmpty()
    val params = linkedMapOf<String, Any?>(
        "plat" to 1,
        "userid" to (userId.toLongOrNull() ?: 0L),
        "token" to token,
    )
    val data = JSONObject().apply {
        put("userid", userId)
        put("token", token)
        put("total_ver", 979)
        put("type", 2)
        put("page", page.coerceAtLeast(1))
        put("pagesize", pageSize.coerceIn(1, 100))
    }
    return call(
        KugouRequest(
            method = "POST",
            path = "/v7/get_all_list",
            params = params,
            data = data,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "cloudlist.service.kugou.com"),
            sendCookieHeader = true,
        ),
    )
}

/**
 * Raw request for an account playlist's tracks. The newer v3 upstream route
 * is preferred; the caller may request the older route as a diagnostic
 * fallback while contracts are being verified.
 */
internal fun EmbeddedBackend.accountPlaylistTracksRaw(
    listId: String,
    page: Int,
    pageSize: Int,
    newerRoute: Boolean = true,
): KugouResponse {
    val cookie = authenticatedCookie()
    val userId = cookie["userid"].orEmpty()
    val token = cookie["token"].orEmpty()
    val data = JSONObject().apply {
        put("listid", listId)
        put("userid", userId)
        put("type", 0)
        put("page", page.coerceAtLeast(1))
        put("pagesize", pageSize.coerceIn(1, 500))
        put("area_code", 1)
        put("allplatform", 1)
        put("show_cover", 1)
        put("token", token)
    }
    return call(
        KugouRequest(
            method = "POST",
            path = if (newerRoute) "/v4/get_list_all_file_v3" else "/v4/get_list_all_file",
            data = data,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "cloudlist.service.kugou.com"),
            sendCookieHeader = true,
        ),
    )
}

internal fun EmbeddedBackend.accountListenRankingRaw(type: Int, liteP: Boolean = false): KugouResponse {
    val cookie = authenticatedCookie()
    val userId = cookie["userid"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val plain = "{\"clienttime\":$now,\"token\":${JSONObject.quote(cookie["token"].orEmpty())}}"
    val protected = if (liteP) AccountCrypto.rsaRawHexLite(plain) else KugouCrypto.rsaEncryptRightPadded(plain)
    val data = JSONObject().apply {
        put("t_userid", userId)
        put("userid", userId)
        put("list_type", type)
        put("area_code", 1)
        put("cover", 2)
        put("p", protected)
    }
    return call(
        KugouRequest(
            baseUrl = "https://listenservice.kugou.com",
            method = "POST",
            path = "/v2/get_list",
            params = linkedMapOf("clienttime" to now, "plat" to 0),
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
}


/** Standard-profile account profile request; also carries the official listening level and total minutes. */
internal fun EmbeddedBackend.accountMyInfoRaw(cookie: Map<String, String>): KugouResponse {
    val token = cookie["token"].orEmpty()
    val userid = KugouNormalize.numberValue(cookie["userid"])?.takeIf { it.isFinite() }?.toLong() ?: 0L
    val clienttime = System.currentTimeMillis() / 1000
    val plain = JSONObject().apply {
        put("token", token)
        put("clienttime", clienttime)
    }.toString()
    val data = JSONObject().apply {
        put("visit_time", clienttime)
        put("usertype", 1)
        put("p", KugouCrypto.rsaEncryptUnpadded(plain))
        put("userid", userid)
    }
    return call(
        KugouRequest(
            path = "/v3/get_my_info",
            method = "POST",
            params = linkedMapOf("plat" to 1),
            data = data,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "usercenter.kugou.com"),
        ),
    )
}

// ---------------------------------------------------------------------------
// Session refresh (KuGouMusicApi module/login_token.js, standard profile)
// ---------------------------------------------------------------------------

private fun sessionExpired(body: JSONObject): Boolean {
    val code = body.opt("error_code")?.toString().orEmpty().ifBlank { body.opt("errcode")?.toString().orEmpty() }
    return body.opt("status")?.toString() == "0" && (code == "20017" || code == "20018")
}

/**
 * Standard-profile `/v5/login_by_token`. The server t1 credential already in our
 * encrypted vault is sent inside an AES-protected device envelope; a new token
 * is decrypted in memory and written only to the Keystore-backed session.
 * Returns true only when a non-empty replacement token was obtained.
 */
internal fun EmbeddedBackend.refreshAccountToken(): Boolean {
    val cookie = requestCookie()
    val oldToken = cookie["token"].orEmpty()
    if (oldToken.isBlank()) return false
    val dateNow = System.currentTimeMillis()
    val seconds = dateNow / 1000
    val sessionPlain = JSONObject().apply {
        put("clienttime", seconds)
        put("token", oldToken)
    }.toString()
    val p3 = AccountCrypto.aesFixedHex(sessionPlain, "90b8382a1bb4ccdcf063102053fd75b8", "f063102053fd75b8")
    val (tempSeed, paramsHex) = AccountCrypto.aesWithGeneratedSeed("{}")
    val pk = KugouCrypto.rsaEncryptRightPadded(
        JSONObject().apply {
            put("clienttime_ms", dateNow)
            put("key", tempSeed)
        }.toString(),
    ).lowercase(Locale.ROOT)
    val bodyData = JSONObject().apply {
        put("dfid", cookie["dfid"].orEmpty().ifBlank { "-" })
        put("p3", p3)
        put("plat", 1)
        put("t1", 0)
        put("t2", 0)
        put("t3", "MCwwLDAsMCwwLDAsMCwwLDA=")
        put("pk", pk)
        put("params", paramsHex)
        put("userid", cookie["userid"].orEmpty())
        put("clienttime_ms", dateNow)
    }
    val response = call(
        KugouRequest(
            baseUrl = "http://login.user.kugou.com",
            method = "POST",
            path = "/v5/login_by_token",
            data = bodyData,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    val json = response.body
    if (response.httpStatus !in 200..299 || json.opt("status")?.toString() != "1") return false
    val data = json.optJSONObject("data")
    if (data == null) return false
    val updates = LinkedHashMap<String, String>()
    val allowed = setOf("token", "userid", "t1", "t2", "t3", "vip_type", "vip_token", "dfid", "t1_expires_in", "expires_in")
    for ((key, value) in mergeCookies(cookie, response.cookies)) if (key in allowed) updates[key] = value
    val secure = data.optString("secu_params")
    if (secure.isNotBlank()) {
        val decrypted = runCatching { AccountCrypto.aesDecryptWithSeedHex(secure, tempSeed) }.getOrNull()
        if (decrypted != null) {
            val parsed = runCatching { JSONObject(decrypted) }.getOrNull()
            if (parsed != null) {
                for (key in parsed.keys()) {
                    if (key !in allowed) continue
                    val value = parsed.opt(key)
                    if (value != null && value != JSONObject.NULL) updates[key] = value.toString()
                }
            } else if (decrypted.isNotBlank()) {
                updates["token"] = decrypted
            }
        }
    }
    for (key in allowed) {
        val value = data.opt(key)
        if (value != null && value != JSONObject.NULL) {
            val text = value.toString()
            if (text.isNotBlank() && (key != "token" || updates["token"].isNullOrBlank())) updates[key] = text
        }
    }
    val newToken = updates["token"].orEmpty()
    if (newToken.isBlank()) return false
    applyRefreshedAccountCookies(updates)
    return true
}

private fun EmbeddedBackend.refreshIfExpired(response: KugouResponse): KugouResponse =
    if (sessionExpired(response.body) && refreshAccountToken()) response else response

// ---------------------------------------------------------------------------
// Normalised read models
// ---------------------------------------------------------------------------

private fun normaliseAccountPlaylist(row: JSONObject): JSONObject {
    val listId = KugouNormalize.cleanText(KugouNormalize.pick(row, "listid", "listId", "id"))
    val gid = KugouNormalize.cleanText(KugouNormalize.pick(row, "global_collection_id", "gid"))
    val createdGid = KugouNormalize.cleanText(row.opt("list_create_gid"))
    val cover = KugouNormalize.firstNormalizedCover(
        row,
        "pic",
        "imgurl",
        "flexible_cover",
        "cover",
        "sizable_cover",
        "img",
        "cover_url",
        "coverUrl",
    )
    return JSONObject().apply {
        put("listId", listId)
        put("gid", gid)
        put("sourceGid", createdGid.ifBlank { gid })
        put("name", KugouNormalize.cleanText(KugouNormalize.pick(row, "name", "specialname", "title"), "未命名歌单"))
        put("coverUrl", cover)
        put("songCount", KugouNormalize.toSafeInt(KugouNormalize.pick(row, "count", "songcount", "song_count"), 0))
        put("type", KugouNormalize.toSafeInt(row.opt("type"), 0))
        put("source", KugouNormalize.toSafeInt(row.opt("source"), 0))
        put("isDef", KugouNormalize.toSafeInt(row.opt("is_def"), 0))
        put("isPrivate", KugouNormalize.toSafeInt(row.opt("is_pri"), 0) == 1)
        put("sourceUserId", KugouNormalize.cleanText(row.opt("list_create_userid")))
        put("sourceListId", KugouNormalize.cleanText(row.opt("list_create_listid")))
        put("musiclibId", KugouNormalize.cleanText(KugouNormalize.pick(row, "musiclib_id", "musiclibId", "album_id", "albumId")))
        put("listVer", KugouNormalize.toSafeInt(KugouNormalize.pick(row, "list_ver", "total_ver"), 0))
    }
}

/** In-memory fileId hints from the most recent verified track listing; never persisted. */
private object AccountTrackFileCache {
    private val byList = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    fun replace(listId: String, values: Map<String, Long>) {
        byList[listId] = ConcurrentHashMap(values)
    }

    fun find(listId: String, hash: String): Long? = byList[listId]?.get(hash.uppercase(Locale.ROOT))

    fun put(listId: String, hash: String, fileId: Long) {
        byList[listId]?.put(hash.uppercase(Locale.ROOT), fileId)
    }

    fun remove(listId: String, hash: String) {
        byList[listId]?.remove(hash.uppercase(Locale.ROOT))
    }
}

/** All account entries: system playlists, created playlists, subscribed playlists and collected albums. */
internal fun EmbeddedBackend.accountPlaylists(): JSONObject {
    val result = JSONArray()
    val seen = HashSet<String>()
    var totalVer = 0
    var page = 1
    val pageSize = 100
    while (page <= 30) {
        var response = accountPlaylistsRaw(page, pageSize)
        if (sessionExpired(response.body) && refreshAccountToken()) response = accountPlaylistsRaw(page, pageSize)
        val body = accountAssertOk(response.body, "账号歌单")
        val data = body.optJSONObject("data")
            ?: throw ApiException("账号歌单返回格式异常，请稍后重试。", "BAD_ACCOUNT_PLAYLISTS", 502)
        totalVer = KugouNormalize.toSafeInt(data.opt("total_ver"), totalVer)
        val rows = data.optJSONArray("info") ?: data.optJSONArray("list") ?: JSONArray()
        var appended = 0
        for (index in 0 until rows.length()) {
            val raw = rows.optJSONObject(index) ?: continue
            val row = normaliseAccountPlaylist(raw)
            val key = "${row.optInt("type")}:${row.optInt("source")}:${row.optInt("isDef")}:${row.optString("listId")}:${row.optString("sourceGid")}"
            if (row.optString("listId").isBlank() || !seen.add(key)) continue
            result.put(row)
            appended++
        }
        if (rows.length() < pageSize || appended == 0) break
        page++
    }
    return JSONObject().apply {
        put("playlists", result)
        put("totalVer", totalVer)
    }
}

/**
 * Fetches every page of an account playlist and normalises tracks to WuKu's song shape.
 * The returned array is ordered by the upstream `sort` field when present.
 */
internal fun EmbeddedBackend.accountPlaylistTracks(listId: String): JSONArray {
    if (listId.isBlank()) throw ApiException("歌单标识缺失，请刷新账号歌单后重试。", "INVALID_ACCOUNT_PLAYLIST", 400)
    data class Entry(val song: JSONObject, val hasSort: Boolean, val sort: Long, val collectTime: Long, val index: Int)
    val entries = mutableListOf<Entry>()
    var expected = -1
    var page = 1
    val pageSize = 200
    while (page <= 100 && entries.size < 10000) {
        var response = accountPlaylistTracksRaw(listId, page, pageSize, newerRoute = true)
        if (sessionExpired(response.body) && refreshAccountToken()) response = accountPlaylistTracksRaw(listId, page, pageSize, newerRoute = true)
        val body = accountAssertOk(response.body, "账号歌单曲目")
        val data = body.optJSONObject("data") ?: JSONObject()
        val rows = data.optJSONArray("info") ?: data.optJSONArray("songs") ?: data.optJSONArray("list") ?: JSONArray()
        if (rows.length() == 0) break
        expected = KugouNormalize.toSafeInt(data.opt("count"), expected)
        for (i in 0 until rows.length()) {
            val raw = rows.optJSONObject(i) ?: continue
            val normalized = KugouNormalize.normalizeSong(raw)
            normalized.put("fileId", KugouNormalize.toSafeLong(KugouNormalize.pick(raw, "fileid", "fileId"), 0L))
            val rawSort = raw.opt("sort")
            val hasSort = KugouNormalize.numberValue(rawSort) != null
            entries += Entry(
                song = normalized,
                hasSort = hasSort,
                sort = KugouNormalize.toSafeLong(rawSort, Long.MAX_VALUE),
                collectTime = KugouNormalize.toSafeLong(raw.opt("collecttime"), 0L),
                index = entries.size,
            )
        }
        if (expected > 0 && entries.size >= expected) break
        if (rows.length() < pageSize && expected <= entries.size) break
        page++
    }
    val sorted = if (entries.any { it.hasSort }) {
        entries.sortedWith(compareBy<Entry> { if (it.hasSort) it.sort else Long.MAX_VALUE }.thenByDescending { it.collectTime }.thenBy { it.index })
    } else {
        entries
    }
    val cache = HashMap<String, Long>()
    for (entry in sorted) {
        val hash = entry.song.optString("hash").uppercase(Locale.ROOT)
        val fileId = entry.song.optLong("fileId", 0L)
        if (hash.isNotBlank() && fileId > 0L) cache[hash] = fileId
    }
    AccountTrackFileCache.replace(listId, cache)
    return JSONArray().apply { sorted.forEach { put(it.song) } }
}

/**
 * Official listening level and cumulative listening minutes from the standard account profile.
 * The legacy lite `/v2/get_grade_info` snapshot can lag behind the official app by days; its
 * growth-point fields are intentionally not presented as current official statistics.
 */
internal fun EmbeddedBackend.accountGrade(): JSONObject {
    var response = accountMyInfoRaw(authenticatedCookie())
    if (sessionExpired(response.body) && refreshAccountToken()) response = accountMyInfoRaw(authenticatedCookie())
    val body = accountAssertOk(response.body, "官方听歌资料")
    val data = body.optJSONObject("data")
        ?: throw ApiException("账号资料返回格式异常，请稍后重试。", "BAD_GRADE_RESPONSE", 502)
    val hasDuration = data.has("duration") && data.opt("duration") != null && data.opt("duration") != JSONObject.NULL
    val hasLevel = data.has("p_grade") && data.opt("p_grade") != null && data.opt("p_grade") != JSONObject.NULL
    if (!hasDuration) {
        throw ApiException("上游账号资料没有返回累计听歌时长。", "GRADE_MISSING", 502)
    }
    val durationMinutes = KugouNormalize.toSafeLong(data.opt("duration"), 0L).coerceAtLeast(0L)
    val dSec = if (durationMinutes > Long.MAX_VALUE / 60L) Long.MAX_VALUE else durationMinutes * 60L
    val level = if (hasLevel) KugouNormalize.toSafeInt(data.opt("p_grade"), 0).coerceIn(0, 99) else 0
    return JSONObject().apply {
        put("durationMinutes", durationMinutes)
        put("dSec", dSec)
        put("level", level)
    }
}

/**
 * Official listening ranking/listening counts. `type=0` is the recent-week board,
 * `type=1` the all-time board. The player counts are real upstream values.
 */
internal fun EmbeddedBackend.accountListenRanking(type: Int): JSONObject {
    var response = accountListenRankingRaw(type)
    if (sessionExpired(response.body) && refreshAccountToken()) response = accountListenRankingRaw(type)
    val body = accountAssertOk(response.body, "官方听歌排行")
    val data = body.optJSONObject("data")
        ?: throw ApiException("听歌排行返回格式异常，请稍后重试。", "BAD_LISTEN_RESPONSE", 502)
    val rawRows = data.optJSONArray("lists") ?: data.optJSONArray("info") ?: JSONArray()
    val songs = JSONArray()
    for (index in 0 until rawRows.length()) {
        val rawRow = rawRows.optJSONObject(index) ?: continue
        val row = KugouNormalize.mergeNestedInfo(rawRow)
        val song = KugouNormalize.normalizeSong(row)
        song.put("listenCount", KugouNormalize.toSafeInt(KugouNormalize.pick(row, "listen_count", "pc", "play_count"), 0))
        if (song.optString("hash").isNotBlank() || song.optString("title") != "未知歌曲") songs.put(song)
    }
    val listenTotalRaw = data.opt("listen_total")
    val listenTotal = when (listenTotalRaw) {
        is Number -> listenTotalRaw.toString()
        is String -> listenTotalRaw
        else -> ""
    }
    return JSONObject().apply {
        put("type", type)
        put("totalWeek", KugouNormalize.toSafeLong(data.opt("total_week"), 0L))
        put("totalHistory", KugouNormalize.toSafeLong(data.opt("total_history"), 0L))
        put("listenTotal", listenTotal)
        put("dataDate", KugouNormalize.cleanText(data.opt("data_date")))
        put("serverTime", KugouNormalize.cleanText(data.opt("servertime")))
        put("songs", songs)
    }
}

// ---------------------------------------------------------------------------
// Authenticated writes
// ---------------------------------------------------------------------------

private fun EmbeddedBackend.accountUid(cookie: Map<String, String>): Long =
    cookie["userid"].orEmpty().trim().toLongOrNull() ?: 0L

private fun sanitiseTrackTitle(title: String): String =
    title.replace('|', '｜').replace(',', '，').replace(Regex("[\\r\\n\\t]"), " ").trim().take(120)

private fun assertAccountWrite(response: KugouResponse, label: String): JSONObject {
    val body = response.body
    val statusOk = body.opt("status")?.toString() == "1" || body.opt("error_code")?.toString() == "0" || body.opt("errcode")?.toString() == "0"
    if (response.httpStatus !in 200..299 || !statusOk) {
        val code = body.optString("error_code").ifBlank { body.optString("errcode") }.ifBlank { "ACCOUNT_WRITE_FAILED" }
        throw ApiException("${label}失败，请稍后重试（$code）。", "ACCOUNT_WRITE_FAILED", 502)
    }
    return body
}

/** Create a playlist (type=0/source=1), or collect another playlist when [listCreateUserId] is supplied. */
internal fun EmbeddedBackend.accountAddPlaylist(
    name: String,
    type: Int = 0,
    source: Int = 1,
    isPrivate: Boolean = false,
    listCreateUserId: String = "0",
    listCreateListId: String = "0",
    listCreateGid: String = "",
): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val cleanName = name.trim().take(60)
    if (cleanName.isBlank()) throw ApiException("歌单名称不能为空。", "INVALID_PLAYLIST_NAME", 400)
    val data = JSONObject().apply {
        put("userid", uid)
        put("token", token)
        put("total_ver", 0)
        put("name", cleanName)
        put("type", type)
        put("source", source)
        put("is_pri", if (type == 0 && isPrivate) 1 else 0)
        put("list_create_userid", KugouNormalize.toSafeLong(listCreateUserId, 0L))
        put("list_create_listid", KugouNormalize.toSafeLong(listCreateListId, 0L))
        put("list_create_gid", listCreateGid)
        put("from_shupinmv", 0)
    }
    val params = linkedMapOf<String, Any?>()
    if (type == 0) {
        params["last_time"] = now
        params["last_area"] = "gztx"
        params["userid"] = uid
        params["token"] = token
    }
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/cloudlist.service/v5/add_list",
            params = params,
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, "创建歌单")
}

/** Hash / mix id → resolved official `(hash, albumId, album_audio_id)` for cloud writes. */
private val trackIdentityCache = ConcurrentHashMap<String, TrackIdentity>()

/**
 * Resolves the official track identity (`hash` + `album_id` +
 * `album_audio_id`) that `cloudlist.service` requires for `add_song`. Some
 * official listening-ranking rows and older local favourites omit one of these
 * fields. Missing fields are looked up from the real audio hash via the
 * media-store privilege endpoint, and any still-missing album/hash fields from
 * `/kmr/v2/audio` by `album_audio_id`; no id is ever invented. When nothing can
 * be resolved the returned object carries 0/empty fields and the caller
 * reports `TRACK_IDENTITY_INCOMPLETE`.
 */
internal fun EmbeddedBackend.accountResolveTrackIdentity(
    hash: String,
    albumId: Long,
    audioId: Long,
): JSONObject {
    var resolvedHash = hash.trim()
    var resolvedAlbum = albumId.takeIf { it > 0L } ?: 0L
    var resolvedAudio = audioId.takeIf { it > 0L } ?: 0L
    if (resolvedHash.isNotEmpty() && resolvedAlbum > 0L && resolvedAudio > 0L) {
        return identityJson(resolvedHash, resolvedAlbum, resolvedAudio)
    }
    val cacheKey = when {
        resolvedHash.isNotEmpty() -> "H:${resolvedHash.uppercase(Locale.ROOT)}"
        resolvedAudio > 0L -> "M:$resolvedAudio"
        resolvedAlbum > 0L -> "A:$resolvedAlbum"
        else -> ""
    }
    if (cacheKey.isNotEmpty()) {
        trackIdentityCache[cacheKey]?.takeIf { it.isComplete }?.let { return identityJson(it) }
    }
    var lookupError: ApiException? = null
    if (resolvedHash.isNotEmpty()) {
        val privilege = lookupPrivilegeIdentity(resolvedHash).getOrElse { error ->
            lookupError = error as? ApiException
            null
        }
        if (privilege != null) {
            if (resolvedAlbum <= 0L && privilege.albumId > 0L) resolvedAlbum = privilege.albumId
            if (resolvedAudio <= 0L && privilege.audioId > 0L) resolvedAudio = privilege.audioId
        }
    }
    if ((resolvedAlbum <= 0L || resolvedHash.isEmpty()) && resolvedAudio > 0L) {
        val krm = lookupKrmAudioIdentity(resolvedAudio).getOrElse { error ->
            if (lookupError == null) lookupError = error as? ApiException
            null
        }
        if (krm != null) {
            if (resolvedAlbum <= 0L && krm.albumId > 0L) resolvedAlbum = krm.albumId
            if (resolvedHash.isEmpty() && krm.hash.isNotEmpty()) resolvedHash = krm.hash
        }
    }
    if (resolvedHash.isEmpty() || resolvedAlbum <= 0L || resolvedAudio <= 0L) {
        if (lookupError != null && resolvedAudio <= 0L && resolvedHash.isNotEmpty()) throw lookupError!!
        throw ApiException("这首歌缺少完整的酷狗曲目身份，请重新搜索或打开歌曲后再保存到账号。", "TRACK_IDENTITY_INCOMPLETE", 422)
    }
    val identity = TrackIdentity(albumId = resolvedAlbum, audioId = resolvedAudio, hash = resolvedHash.uppercase(Locale.ROOT))
    if (trackIdentityCache.size > 512) trackIdentityCache.clear()
    if (cacheKey.isNotEmpty()) trackIdentityCache[cacheKey] = identity
    return identityJson(identity)
}

private fun identityJson(identity: TrackIdentity): JSONObject =
    identityJson(identity.hash, identity.albumId, identity.audioId)

private fun identityJson(hash: String, albumId: Long, audioId: Long): JSONObject = JSONObject().apply {
    put("hash", hash)
    put("albumId", albumId)
    put("audioId", audioId)
}

private fun EmbeddedBackend.lookupPrivilegeIdentity(hash: String): Result<TrackIdentity?> = runCatching {
    val request = CommentResourceLookup.buildRequest(hash, requestCookie()) ?: return@runCatching null
    val response = call(request)
    if (response.httpStatus !in 200..299) {
        throw ApiException("酷狗曲库暂时无法确认这首歌的身份，请稍后重试。", "TRACK_IDENTITY_LOOKUP_FAILED", 502)
    }
    val body = assertOk(response.body, "track identity")
    val err = KugouNormalize.numberValue(body.opt("err_code"))
    val status = KugouNormalize.numberValue(body.opt("status"))
    if ((err != null && err != 0.0) || (status != null && status != 1.0)) {
        throw ApiException("酷狗曲库暂时无法确认这首歌的身份，请稍后重试。", "TRACK_IDENTITY_LOOKUP_FAILED", 502)
    }
    CommentResourceLookup.parseTrackIdentityFields(body, hash)
}

private fun EmbeddedBackend.lookupKrmAudioIdentity(albumAudioId: Long): Result<TrackIdentity?> = runCatching {
    val data = JSONObject().apply {
        put(
            "data",
            JSONArray().put(JSONObject().put("entity_id", albumAudioId)),
        )
        put("fields", "base,audio_info,album_info")
    }
    val response = call(
        KugouRequest(
            path = "/kmr/v2/audio",
            method = "POST",
            data = data,
            cookie = requestCookie(),
            headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "238"),
        ),
    )
    if (response.httpStatus !in 200..299) {
        throw ApiException("酷狗曲库暂时无法确认这首歌的身份，请稍后重试。", "TRACK_IDENTITY_LOOKUP_FAILED", 502)
    }
    val body = assertOk(response.body, "audio identity")
    CommentResourceLookup.parseKrmAudioIdentity(body)
}

internal fun EmbeddedBackend.accountAddTrack(
    listId: String,
    title: String,
    hash: String,
    albumId: Long,
    mixSongId: Long,
): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val normalHash = hash.trim().lowercase(Locale.ROOT)
    if (listId.isBlank() || normalHash.isBlank()) throw ApiException("歌曲或歌单标识缺失，无法收藏。", "INVALID_TRACK", 400)
    val resource = JSONArray().put(
        JSONObject().apply {
            put("number", 1)
            put("name", sanitiseTrackTitle(title))
            put("hash", normalHash)
            put("size", 0)
            put("sort", 0)
            put("timelen", 0)
            put("bitrate", 0)
            put("album_id", albumId.coerceAtLeast(0L))
            put("mixsongid", mixSongId.coerceAtLeast(0L))
        },
    )
    val data = JSONObject().apply {
        put("userid", uid)
        put("token", token)
        put("listid", listId)
        put("list_ver", 0)
        put("type", 0)
        put("slow_upload", 1)
        put("scene", "false;null")
        put("data", resource)
    }
    val params = linkedMapOf<String, Any?>(
        "last_time" to now,
        "last_area" to "gztx",
        "userid" to uid,
        "token" to token,
    )
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/cloudlist.service/v6/add_song",
            params = params,
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, "添加到歌单")
}

internal fun EmbeddedBackend.accountDeleteTrack(listId: String, fileId: Long, hash: String): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val item = JSONObject().apply {
        put("fileid", fileId.coerceAtLeast(0L))
        if (fileId <= 0L) put("hash", hash.trim().lowercase(Locale.ROOT))
    }
    val data = JSONObject().apply {
        put("listid", listId)
        put("userid", uid)
        put("data", JSONArray().put(item))
        put("type", 0)
        put("token", token)
        put("list_ver", 0)
    }
    val params = linkedMapOf<String, Any?>(
        "last_time" to now,
        "last_area" to "gztx",
        "userid" to uid,
        "token" to token,
    )
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/cloudlist.service/v4/delete_songs",
            params = params,
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, "移除歌曲")
}

/** Resolve the playlist-record fileId from a fresh server read, then remove exactly that track. */
internal fun EmbeddedBackend.accountRemoveTrack(listId: String, hash: String): JSONObject {
    val target = hash.trim()
    if (target.isEmpty()) throw ApiException("歌曲标识缺失，无法从歌单移除。", "INVALID_TRACK", 400)
    var fileId = AccountTrackFileCache.find(listId, target) ?: 0L
    if (fileId <= 0L) {
        // A cache miss is normal for a playlist that has not been opened in this process.
        val tracks = accountPlaylistTracks(listId)
        for (index in 0 until tracks.length()) {
            val row = tracks.optJSONObject(index) ?: continue
            if (row.optString("hash").equals(target, ignoreCase = true)) {
                fileId = KugouNormalize.toSafeLong(row.opt("fileId"), 0L)
                break
            }
        }
    }
    if (fileId <= 0L) throw ApiException("账号歌单中未找到这首歌，可能已在其他设备移除。", "TRACK_NOT_IN_PLAYLIST", 404)
    val result = accountDeleteTrack(listId, fileId, target)
    AccountTrackFileCache.remove(listId, target)
    return result
}

/** Delete a created playlist (type=0) or cancel a collection. Uses the encrypted v2 delete route. */
internal fun EmbeddedBackend.accountDeletePlaylist(listId: String, type: Int): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val data = JSONObject().apply {
        put("listid", listId.trim().toLongOrNull() ?: 0L)
        put("total_ver", 0)
        put("type", type)
        put("userid", uid)
        put("token", token)
    }
    val (seed, encryptedBody) = AccountCrypto.playlistAesEncrypt(data.toString())
    val protected = KugouCrypto.rsaEncryptPkcs1(
        JSONObject().apply {
            put("aes", seed)
            put("uid", uid)
            put("token", token)
        }.toString(),
    ).uppercase(Locale.ROOT)
    val params = linkedMapOf<String, Any?>(
        "last_area" to "gztx",
        "last_time" to now,
        "userid" to uid,
        "token" to token,
        "clienttime" to now,
        "key" to KugouCrypto.paramsKey(now.toString()),
        "clientver" to KugouCrypto.CLIENT_VER,
        "appid" to KugouCrypto.APP_ID,
        "p" to protected,
    )
    val bodyText = android.util.Base64.encodeToString(encryptedBody, android.util.Base64.NO_WRAP)
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/v2/delete_list",
            params = params,
            data = bodyText,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "cloudlist.service.kugou.com"),
            sendCookieHeader = true,
        ),
    )
    if (response.body.length() > 0 && response.body.has("error_code")) {
        return assertAccountWrite(response, "删除歌单")
    }
    val candidates = buildList {
        if (response.bytes.isNotEmpty()) add(response.bytes)
        val rawText = response.raw.trim()
        if (rawText.isNotEmpty()) runCatching { add(android.util.Base64.decode(rawText, android.util.Base64.DEFAULT)) }
    }
    for (candidate in candidates) {
        val decrypted = runCatching { AccountCrypto.playlistAesDecrypt(candidate, seed) }.getOrNull() ?: continue
        val json = runCatching { JSONObject(decrypted) }.getOrNull() ?: continue
        if (json.opt("status")?.toString() == "1" || json.opt("error_code")?.toString() == "0" || json.opt("errcode")?.toString() == "0") return json
        val code = json.optString("error_code").ifBlank { json.optString("errcode") }.ifBlank { "ACCOUNT_WRITE_FAILED" }
        throw ApiException("删除歌单失败，请稍后重试（$code）。", "ACCOUNT_WRITE_FAILED", 502)
    }
    throw ApiException("删除歌单未获得服务端确认，请刷新歌单查看结果。", "ACCOUNT_WRITE_UNCONFIRMED", 502)
}

// ---------------------------------------------------------------------------
// Cloud playlist management: rename, track sort, album collect, artist follow
// ---------------------------------------------------------------------------

private fun cloudWriteError(json: JSONObject): String? {
    val status = json.opt("status")?.toString()
    val code = json.opt("error_code")?.toString().orEmpty().ifBlank { json.opt("errcode")?.toString().orEmpty() }
    val ok = status == "1" || (code == "0" && status != "0")
    if (ok) return null
    return code.takeIf { Regex("^\\d{1,10}$").matches(it) } ?: "ACCOUNT_WRITE_FAILED"
}

private fun decryptCloudPayload(response: KugouResponse, seed: String): JSONObject {
    if (response.body.length() > 0) return response.body
    val candidates = buildList {
        if (response.bytes.isNotEmpty()) add(response.bytes)
        val rawText = response.raw.trim()
        if (rawText.isNotEmpty()) {
            runCatching { add(android.util.Base64.decode(rawText, android.util.Base64.DEFAULT)) }
        }
    }
    for (candidate in candidates) {
        val text = runCatching { AccountCrypto.playlistAesDecrypt(candidate, seed) }.getOrNull() ?: continue
        val json = runCatching { JSONObject(text) }.getOrNull() ?: continue
        return json
    }
    throw ApiException("歌单服务未返回可解析的确认，请刷新查看结果。", "ACCOUNT_WRITE_UNCONFIRMED", 502)
}

/**
 * Cloud-list write with the classic createCloudRequest envelope: AES-CBC
 * ciphertext body, `p` = RSA-PKCS1({aes,uid,token}), signed query with the
 * standard profile config. This is the envelope the song-sort endpoint
 * accepts (the Base64/playlist-AES `delete_list` shape is rejected there).
 */
private fun EmbeddedBackend.cloudEncryptedWrite(path: String, data: JSONObject, label: String): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val (seed, cipherBytes) = AccountCrypto.playlistAesEncrypt(data.toString())
    val clienttime = System.currentTimeMillis() / 1000
    val key = KugouCrypto.md5("${KugouCrypto.APP_ID}OIlwieks28dk2k092lksi2UIkp${KugouCrypto.CLIENT_VER}$clienttime").lowercase(Locale.ROOT)
    val portrait = JSONObject().apply {
        put("aes", seed)
        put("uid", uid)
        put("token", token)
    }.toString()
    val protected = KugouCrypto.rsaEncryptPkcs1(portrait).uppercase(Locale.ROOT)
    val params = linkedMapOf<String, Any?>(
        "appid" to KugouCrypto.APP_ID,
        "clientver" to KugouCrypto.CLIENT_VER,
        "mid" to cookie["KUGOU_API_MID"].orEmpty(),
        "clienttime" to clienttime,
        "key" to key,
        "dfid" to cookie["dfid"].orEmpty().ifBlank { "-" },
        "p" to protected,
    )
    val response = call(
        KugouRequest(
            path = path,
            method = "POST",
            params = params,
            data = cipherBytes,
            cookie = cookie,
            headers = linkedMapOf(
                "x-router" to "cloudlist.service.kugou.com",
                "Content-Type" to "application/json;charset=utf-8",
            ),
            clearDefaultParams = true,
            notSignature = true,
            sendCookieHeader = true,
        ),
    )
    val payload = decryptCloudPayload(response, seed)
    val failure = cloudWriteError(payload)
    if (failure != null) {
        throw ApiException("${label}失败，请稍后重试（$failure）。", "ACCOUNT_WRITE_FAILED", 502)
    }
    return payload
}

/**
 * `/cloudlist.service/v4/modify_list`: plain JSON body with `enckey`
 * (RSA-PKCS1 of the 6-char AES seed) and `encstr` (Base64 AES-CBC of
 * `{"token":…}`) using the standard profile config.
 */
private fun EmbeddedBackend.cloudV4ModifyList(data: JSONObject, label: String): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val (seed, cipherBytes) = AccountCrypto.playlistAesEncrypt(JSONObject().put("token", token).toString())
    val body = JSONObject().apply {
        val keys = data.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            put(key, data.opt(key))
        }
        put("userid", uid)
        put("enckey", KugouCrypto.rsaEncryptPkcs1(seed).uppercase(Locale.ROOT))
        put("encstr", android.util.Base64.encodeToString(cipherBytes, android.util.Base64.NO_WRAP))
    }
    val response = call(
        KugouRequest(
            path = "/cloudlist.service/v4/modify_list",
            method = "POST",
            data = body,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    val failure = cloudWriteError(response.body)
    if (failure != null) {
        throw ApiException("${label}失败，请稍后重试（$failure）。", "ACCOUNT_WRITE_FAILED", 502)
    }
    return response.body
}

/** Rename (and optionally update metadata of) a cloud playlist or collected list. */
internal fun EmbeddedBackend.accountModifyPlaylist(
    listId: String,
    type: Int,
    totalVer: Int,
    name: String? = null,
    sort: Int = 0,
    tags: String = "",
    intro: String = "",
    pic: String? = null,
    useV4: Boolean = false,
): JSONObject {
    val id = listId.trim().toLongOrNull() ?: 0L
    if (id <= 0L) badRequest("歌单标识无效。", "INVALID_PLAYLIST_ID")
    val cleanName = name?.trim()?.take(40)?.takeIf { it.isNotEmpty() }
    val data = JSONObject().apply {
        put("total_ver", totalVer)
        put("listid", id)
        put("type", type)
        put("sort", sort)
        put("tags", tags)
        put("intro", intro)
        if (cleanName != null) put("name", cleanName)
        if (!pic.isNullOrBlank()) put("pic", pic)
    }
    return if (useV4) cloudV4ModifyList(data, "修改歌单") else cloudEncryptedWrite("/v1/modify_list", data, "修改歌单")
}

/** Reorder tracks inside a cloud playlist (`/v1/modify_song_sort`). */
internal fun EmbeddedBackend.accountSortPlaylistTracks(
    listId: String,
    listVer: Int,
    type: Int,
    items: List<Pair<Long, Long>>,
): JSONObject {
    val id = listId.trim().toLongOrNull() ?: 0L
    if (id <= 0L || items.isEmpty()) badRequest("排序信息缺失。", "INVALID_SORT_REQUEST")
    val data = JSONObject().apply {
        put("listid", id)
        put("list_ver", listVer)
        put("type", type)
        put("data", JSONArray().apply {
            for ((fileId, sort) in items) {
                put(JSONObject().apply {
                    put("fileid", fileId)
                    put("sort", sort)
                })
            }
        })
    }
    return cloudEncryptedWrite("/v1/modify_song_sort", data, "调整歌曲顺序")
}

/**
 * Moves one track in a cloud playlist: reads the fresh upstream order, writes
 * ascending sort values 1..N for the new order, and returns the refreshed
 * track list. `move` is "up", "down" or "top".
 */
internal fun EmbeddedBackend.accountMovePlaylistTrack(
    listId: String,
    hash: String,
    move: String,
    type: Int,
): JSONObject {
    val target = hash.trim()
    if (target.isEmpty()) badRequest("歌曲标识缺失，无法调整顺序。", "INVALID_TRACK")
    val tracks = accountPlaylistTracks(listId)
    data class MoveRow(val hash: String, val fileId: Long)
    val rows = ArrayList<MoveRow>()
    for (i in 0 until tracks.length()) {
        val row = tracks.optJSONObject(i) ?: continue
        val h = row.optString("hash")
        val fileId = KugouNormalize.toSafeLong(row.opt("fileId"), 0L)
        if (h.isNotBlank() && fileId > 0L) rows += MoveRow(h, fileId)
    }
    val index = rows.indexOfFirst { it.hash.equals(target, ignoreCase = true) }
    if (index < 0) throw ApiException("账号歌单中未找到这首歌，可能已在其他设备移除。", "TRACK_NOT_IN_PLAYLIST", 404)
    val newIndex = when (move) {
        "up" -> index - 1
        "down" -> index + 1
        "top" -> 0
        else -> throw ApiException("不支持的排序操作。", "INVALID_SORT_ACTION", 400)
    }
    if (newIndex !in rows.indices || newIndex == index) {
        return JSONObject().apply {
            put("changed", false)
            put("songs", tracks)
        }
    }
    val reordered = rows.toMutableList().apply { add(newIndex, removeAt(index)) }
    val raw = accountPlaylistTracksRaw(listId, 1, 50, newerRoute = true)
    val listVer = KugouNormalize.toSafeInt(raw.body.optJSONObject("data")?.opt("list_ver"), 0)
    val items = reordered.mapIndexed { idx, entry -> entry.fileId to (idx + 1).toLong() }
    accountSortPlaylistTracks(listId, listVer, type, items)
    return JSONObject().apply {
        put("changed", true)
        put("songs", accountPlaylistTracks(listId))
    }
}

/**
 * Collect one album into the account (`/cloudlist.service/v5/add_list` with
 * type=1, source=2). `singerId` is the album artist's id, which upstream
 * expects as `list_create_userid`; pass empty to omit the field.
 */
internal fun EmbeddedBackend.accountCollectAlbum(name: String, albumId: String, singerId: String): JSONObject {
    val cleanName = name.trim().take(60)
    val album = albumId.trim()
    if (cleanName.isEmpty() || !Regex("^\\d{1,20}$").matches(album)) {
        badRequest("专辑信息不完整，无法收藏。", "INVALID_ALBUM_ID")
    }
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val data = JSONObject().apply {
        put("userid", uid)
        put("token", token)
        put("total_ver", 0)
        put("name", cleanName)
        put("type", 1)
        put("source", 2)
        put("is_pri", 0)
        put("list_create_listid", album)
        put("list_create_gid", "")
        put("from_shupinmv", 0)
        val singer = singerId.trim().toLongOrNull()
        if (singer != null && singer > 0L) put("list_create_userid", singer)
    }
    val params = linkedMapOf<String, Any?>(
        "last_time" to now,
        "last_area" to "gztx",
        "userid" to uid,
        "token" to token,
    )
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/cloudlist.service/v5/add_list",
            params = params,
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, "收藏专辑")
}

/** Follow or unfollow an artist on the official account. */
internal fun EmbeddedBackend.accountSetArtistFollow(artistId: String, follow: Boolean): JSONObject {
    val id = artistId.trim().toLongOrNull() ?: 0L
    if (id <= 0L) badRequest("歌手标识无效。", "INVALID_ARTIST_ID")
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val plain = JSONObject().apply {
        put("singerid", id)
        put("token", token)
    }.toString()
    val (seed, hexCipher) = AccountCrypto.aesWithGeneratedSeed(plain)
    val protected = KugouCrypto.rsaEncryptPkcs1(
        JSONObject().apply {
            put("clienttime", now)
            put("key", seed)
        }.toString(),
    )
    val data = JSONObject().apply {
        put("plat", 0)
        put("userid", uid)
        put("singerid", id)
        put("source", 7)
        put("p", protected)
        put("params", hexCipher)
    }
    val response = call(
        KugouRequest(
            method = "POST",
            path = if (follow) "/followservice/v3/follow_singer" else "/followservice/v3/unfollow_singer",
            params = if (follow) linkedMapOf("clienttime" to now) else emptyMap(),
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, if (follow) "关注歌手" else "取消关注歌手")
}

/** Artists followed by the signed-in account (`/v4/follow_list`). */
internal fun EmbeddedBackend.accountFollowedArtists(): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    val token = cookie["token"].orEmpty()
    val now = System.currentTimeMillis() / 1000
    val protected = KugouCrypto.rsaEncryptRightPadded(
        JSONObject().apply {
            put("clienttime", now)
            put("token", token)
        }.toString(),
    )
    val data = JSONObject().apply {
        put("merge", 2)
        put("need_iden_type", 1)
        put("ext_params", "k_pic,jumptype,singerid,score")
        put("userid", uid)
        put("type", 0)
        put("id_type", 0)
        put("p", protected)
    }
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/v4/follow_list",
            params = linkedMapOf("plat" to 1),
            data = data,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "relationuser.kugou.com"),
            sendCookieHeader = true,
        ),
    )
    val body = accountAssertOk(response.body, "关注歌手列表")
    return JSONObject().apply {
        put("raw", body)
    }
}

/**
 * Report a qualified playback to the official account history. One upload per completed local
 * session; the timestamp is the real play start/end supplied by the caller.
 */
internal fun EmbeddedBackend.accountUploadPlayHistory(mxid: Long, playedAtSec: Long, playCount: Int = 1): JSONObject {
    val cookie = authenticatedCookie()
    val uid = accountUid(cookie)
    if (mxid <= 0L) throw ApiException("歌曲缺少官方播放标识，无法同步播放历史。", "INVALID_MIXSONGID", 400)
    val song = JSONObject().apply {
        put("mxid", mxid)
        put("op", 1)
        put("ot", playedAtSec.coerceAtLeast(1L))
        put("pc", playCount.coerceAtLeast(1))
    }
    val data = JSONObject().apply {
        put("songs", JSONArray().put(song))
        put("token", cookie["token"].orEmpty())
        put("userid", uid)
    }
    val response = call(
        KugouRequest(
            method = "POST",
            path = "/playhistory/v1/upload_songs",
            params = linkedMapOf("plat" to 3),
            data = data,
            cookie = cookie,
            sendCookieHeader = true,
        ),
    )
    return assertAccountWrite(response, "同步播放历史")
}
