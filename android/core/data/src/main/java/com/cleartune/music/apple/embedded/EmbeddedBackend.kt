package com.cleartune.music.apple.embedded

import android.util.Log
import com.cleartune.music.apple.AppleStore
import com.cleartune.music.data.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.time.Instant
import java.util.Locale

internal data class SessionProfile(val nickname: String, val avatarUrl: String, val userId: String)

internal data class VipState(
    val verified: Boolean = false,
    val active: Boolean = false,
    val tier: String = "unknown",
    val labels: List<String> = emptyList(),
    val expiresAt: String? = null,
)

internal data class VipCache(val checkedAt: Long, val state: VipState, val error: String?)

internal class LoginSession(
    var cookie: LinkedHashMap<String, String>,
    val createdAt: Long,
    var profile: SessionProfile? = null,
    var vipCache: VipCache? = null,
)

internal class PendingQr(val cookie: LinkedHashMap<String, String>, val key: String, val createdAt: Long)

internal data class DailyResult(
    val date: String,
    val coverUrl: String,
    val subtitle: String,
    val declaredCount: Int,
    val items: List<JSONObject>,
    val moreSongIds: List<Long>,
    val responseCookie: LinkedHashMap<String, String>,
)

/**
 * The data layer that used to live in `server/` as an Express gateway now
 * runs inside the app process. Nothing here listens on a socket, so it works
 * on a real phone without a PC, a LAN address or a background service.
 *
 * The protocol is a faithful Kotlin port of the MIT-licensed KuGouMusicApi
 * calls the gateway previously made. Credentials are kept on-device only.
 */
internal class EmbeddedBackend private constructor(private val store: AppleStore) {
    private val transport = KugouTransport()
    private val qrSessions = mutableMapOf<String, PendingQr>()

    init {
        synchronized(lock) {
            if (!runtimeInitialized) {
                runtimeInitialized = true
                runtimeSession = restoreSession(store.loadUpstreamSession())
            }
        }
    }

    companion object {
        private const val TAG = "ClearTuneEmbedded"
        private const val VIP_CACHE_TTL_MS = 2L * 60L * 1000L
        private const val QR_TTL_MS = 10L * 60L * 1000L
        private const val LOGIN_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val MEMBER_MORE_CLIENTVER = 11320
        private const val MEMBER_MORE_APPKEY = "OIlwieks28dk2k092lksi2UIkp"

        private val lock = Any()
        private var runtimeInitialized = false
        private var runtimeSession: LoginSession? = null
        @Volatile
        private var instance: EmbeddedBackend? = null

        fun get(store: AppleStore): EmbeddedBackend {
            instance?.let { return it }
            synchronized(lock) {
                instance?.let { return it }
                return EmbeddedBackend(store).also { instance = it }
            }
        }

        /** Called when the app drops its local login session. */
        fun forget() {
            synchronized(lock) {
                runtimeInitialized = true
                runtimeSession = null
            }
            instance?.qrSessions?.clear()
        }
    }

    // ------------------------------------------------------------------
    // Session persistence (Keystore-encrypted blob owned by AppleStore)
    // ------------------------------------------------------------------

    private fun currentSession(): LoginSession? = synchronized(lock) { runtimeSession }

    private fun restoreSession(raw: String?): LoginSession? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val cookieObject = root.optJSONObject("cookie") ?: return null
            val cookie = LinkedHashMap<String, String>()
            for (key in cookieObject.keys()) {
                val value = KugouNormalize.cleanText(cookieObject.opt(key))
                if (value.isNotEmpty()) cookie[key] = value
            }
            if (cookie["token"].isNullOrBlank() || cookie["userid"].isNullOrBlank()) return null
            val profile = root.optJSONObject("profile")?.let {
                SessionProfile(
                    nickname = it.optString("nickname", "酷狗用户"),
                    avatarUrl = it.optString("avatarUrl", ""),
                    userId = it.optString("userId", cookie["userid"].orEmpty()),
                )
            }
            val vipCache = root.optJSONObject("vipCache")?.let { cache ->
                val state = cache.optJSONObject("state") ?: JSONObject()
                val labels = mutableListOf<String>()
                state.optJSONArray("labels")?.let { array ->
                    for (index in 0 until array.length()) array.optString(index, "").takeIf { it.isNotBlank() }?.let { labels += it }
                }
                VipCache(
                    checkedAt = cache.optLong("checkedAt", 0L),
                    state = VipState(
                        verified = state.optBoolean("verified", false),
                        active = state.optBoolean("active", false),
                        tier = state.optString("tier", "unknown"),
                        labels = labels,
                        expiresAt = if (state.has("expiresAt") && !state.isNull("expiresAt")) state.optString("expiresAt") else null,
                    ),
                    error = if (cache.has("error") && !cache.isNull("error")) cache.optString("error") else null,
                )
            }
            LoginSession(cookie, root.optLong("createdAt", System.currentTimeMillis()), profile, vipCache)
        }.getOrNull()
    }

    private fun persistSession(session: LoginSession?) {
        if (session == null) {
            store.eraseUpstreamSession()
            return
        }
        val cookieObject = JSONObject()
        for ((key, value) in session.cookie) cookieObject.put(key, value)
        val root = JSONObject().apply {
            put("version", 1)
            put("createdAt", session.createdAt)
            put("cookie", cookieObject)
            session.profile?.let { profile ->
                put(
                    "profile",
                    JSONObject().apply {
                        put("nickname", profile.nickname)
                        put("avatarUrl", profile.avatarUrl)
                        put("userId", profile.userId)
                    },
                )
            }
            session.vipCache?.let { cache ->
                put(
                    "vipCache",
                    JSONObject().apply {
                        put("checkedAt", cache.checkedAt)
                        put(
                            "state",
                            JSONObject().apply {
                                put("verified", cache.state.verified)
                                put("active", cache.state.active)
                                put("tier", cache.state.tier)
                                put("labels", KugouNormalize.jsonArrayOfStrings(cache.state.labels))
                                put("expiresAt", cache.state.expiresAt ?: JSONObject.NULL)
                            },
                        )
                        put("error", cache.error ?: JSONObject.NULL)
                    },
                )
            }
        }
        store.saveUpstreamSession(root.toString())
    }

    private fun saveSession(session: LoginSession) {
        synchronized(lock) {
            runtimeSession = session
            persistSession(session)
        }
    }

    fun logout() {
        synchronized(lock) {
            runtimeSession = null
            instance?.qrSessions?.clear()
            persistSession(null)
        }
    }

    // ------------------------------------------------------------------
    // Transport / cookie helpers shared with EmbeddedCatalog.kt
    // ------------------------------------------------------------------

    fun guestCookie(): LinkedHashMap<String, String> {
        val seed = store.installId
        val guid = KugouCrypto.md5("cleartune-device:$seed")
        return linkedMapOf(
            "KUGOU_API_PLATFORM" to "",
            "KUGOU_API_MID" to KugouCrypto.calculateMid(guid),
            "KUGOU_API_GUID" to guid,
            "KUGOU_API_DEV" to KugouCrypto.md5("cleartune-dev:$seed").uppercase(Locale.ROOT).take(10),
            "KUGOU_API_MAC" to "02:00:00:00:00:00",
            "KUGOU_API_WEBGL" to BigInteger(KugouCrypto.md5("cleartune-webgl:$seed").take(16), 16).toString(10),
        )
    }

    /** Guest device plus the logged-in account when one is stored on this phone. */
    fun requestCookie(): LinkedHashMap<String, String> {
        val merged = guestCookie()
        currentSession()?.let { merged.putAll(it.cookie) }
        return merged
    }

    fun call(request: KugouRequest): KugouResponse = transport.execute(request)

    fun badRequest(message: String, code: String): Nothing = throw ApiException(message, code, 400)

    fun assertOk(body: JSONObject, label: String): JSONObject {
        if (body.length() == 0) {
            Log.w(TAG, "$label failed: empty upstream response")
            throw ApiException("上游服务暂时没有返回内容，请稍后重试。", "EMPTY_UPSTREAM_RESPONSE", 502)
        }
        val status = KugouNormalize.numberValue(body.opt("status"))
        val errorCode = KugouNormalize.toSafeLong(body.opt("error_code"), 0L)
        if ((status != null && status == 0.0) || errorCode != 0L) {
            Log.w(TAG, "$label rejected by upstream")
            throw ApiException("酷狗上游暂时拒绝了请求，请稍后重试。", "UPSTREAM_REJECTED", 502)
        }
        return body
    }

    // ------------------------------------------------------------------
    // Official QR login
    // ------------------------------------------------------------------

    fun qrStart(): JSONObject {
        val cookie = guestCookie()
        val params = linkedMapOf<String, Any?>(
            "appid" to 1001,
            "type" to 1,
            "plat" to 4,
            "qrcode_txt" to "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=${KugouCrypto.APP_ID}&",
            "srcappid" to KugouCrypto.SRC_APP_ID,
        )
        val response = call(
            KugouRequest(
                baseUrl = "https://login-user.kugou.com",
                path = "/v2/qrcode",
                params = params,
                cookie = cookie,
                encryptType = "web",
            ),
        )
        val body = assertOk(response.body, "QR key")
        val data = body.optJSONObject("data") ?: JSONObject()
        val keyValue = data.opt("qrcode")
        val imageValue = data.opt("qrcode_img")
        if (keyValue == null || keyValue == JSONObject.NULL || imageValue == null || imageValue == JSONObject.NULL) {
            throw ApiException("官方登录服务没有返回二维码，请稍后重试。", "BAD_QR_RESPONSE", 502)
        }
        val id = KugouCrypto.randomHex(18)
        synchronized(qrSessions) { qrSessions[id] = PendingQr(cookie, KugouCrypto.jsString(keyValue), System.currentTimeMillis()) }
        return JSONObject().apply {
            put("ok", true)
            put("qrSessionId", id)
            put("imageDataUri", KugouCrypto.jsString(imageValue))
            put("expiresInSeconds", (QR_TTL_MS / 1000).toInt())
        }
    }

    fun pollQr(qrSessionId: String): JSONObject {
        val pending = synchronized(qrSessions) { qrSessions[qrSessionId] }
            ?: return JSONObject().apply { put("ok", true); put("status", "expired"); put("message", "二维码会话已过期，请重新生成。") }
        if (System.currentTimeMillis() - pending.createdAt > QR_TTL_MS) {
            synchronized(qrSessions) { qrSessions.remove(qrSessionId) }
            return JSONObject().apply { put("ok", true); put("status", "expired"); put("message", "二维码会话已过期，请重新生成。") }
        }
        val params = linkedMapOf<String, Any?>(
            "plat" to 4,
            "appid" to KugouCrypto.APP_ID,
            "srcappid" to KugouCrypto.SRC_APP_ID,
            "qrcode" to pending.key,
            "dev" to pending.cookie["KUGOU_API_DEV"].orEmpty(),
        )
        val result = call(
            KugouRequest(
                baseUrl = "https://login-user.kugou.com",
                path = "/v2/get_userinfo_qrcode",
                params = params,
                cookie = pending.cookie,
                encryptType = "web",
            ),
        )
        val body = assertOk(result.body, "QR status")
        val data = body.optJSONObject("data") ?: JSONObject()
        val code = KugouNormalize.toSafeInt(data.opt("status"), -1)
        val mergedCookie = mergeCookies(pending.cookie, result.cookies)
        if (code == 0) {
            synchronized(qrSessions) { qrSessions.remove(qrSessionId) }
            return JSONObject().apply { put("ok", true); put("status", "expired"); put("message", "二维码已过期，请重新生成。") }
        }
        if (code != 4) {
            val status = when (code) {
                1 -> "waiting"
                2 -> "scanned"
                else -> "unknown"
            }
            val message = if (status == "scanned") "已扫码，请在手机上确认。" else "等待扫码…"
            return JSONObject().apply { put("ok", true); put("status", status); put("message", message) }
        }
        synchronized(qrSessions) { qrSessions.remove(qrSessionId) }
        fun takeCredential(name: String) {
            val value = data.opt(name)
            if (value != null && value != JSONObject.NULL) mergedCookie[name] = KugouCrypto.jsString(value)
        }
        takeCredential("token")
        takeCredential("userid")
        for (name in listOf("t1", "vip_type", "vip_token")) takeCredential(name)
        if (mergedCookie["token"].isNullOrEmpty() || mergedCookie["userid"].isNullOrEmpty()) {
            throw ApiException("扫码已确认，但登录服务没有返回完整凭证，请重新生成二维码。", "INCOMPLETE_QR_CREDENTIALS", 502)
        }
        val session = LoginSession(LinkedHashMap(mergedCookie), System.currentTimeMillis())
        session.cookie["KUGOU_API_PLATFORM"] = ""
        runCatching { userDetail(session.cookie) }.onSuccess { session.profile = it }.onFailure { Log.w(TAG, "profile lookup failed after login") }
        refreshVip(session, force = true)
        saveSession(session)
        return JSONObject().apply {
            put("ok", true)
            put("status", "confirmed")
            put("sessionToken", KugouCrypto.randomHex(24))
            put("expiresInSeconds", (LOGIN_TTL_MS / 1000).toInt())
            put("account", accountJson(session))
        }
    }

    fun userDetail(cookie: Map<String, String>): SessionProfile {
        val response = accountMyInfoRaw(cookie)
        val body = assertOk(response.body, "User profile")
        val normalized = KugouNormalize.normalizeProfile(body)
        return SessionProfile(
            nickname = normalized.optString("nickname", "酷狗用户"),
            avatarUrl = normalized.optString("avatarUrl", ""),
            userId = normalized.optString("userId", cookie["userid"].orEmpty()),
        )
    }

    fun vipState(cookie: Map<String, String>): VipState {
        val response = call(
            KugouRequest(
                baseUrl = "https://kugouvip.kugou.com",
                path = "/v1/get_union_vip",
                params = linkedMapOf("busi_type" to "concept"),
                cookie = cookie,
            ),
        )
        val body = assertOk(response.body, "VIP detail")
        return summarizeVip(body.optJSONObject("data") ?: JSONObject())
    }

    private fun flagEnabled(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() == 1.0
        is String -> value == "1"
        else -> false
    }

    private fun productLabel(type: String): String = when (type) {
        "svip" -> "SVIP"
        "tvip" -> "畅听 VIP"
        "dvip" -> "VIP"
        "qvip" -> "会员"
        "vip" -> "VIP"
        else -> type.uppercase(Locale.ROOT)
    }

    private fun summarizeVip(raw: JSONObject): VipState {
        data class Product(val type: String, val label: String, val expiresAt: String?)

        val products = mutableListOf<Product>()
        raw.optJSONArray("busi_vip")?.let { array ->
            for (index in 0 until array.length()) {
                val product = array.optJSONObject(index) ?: continue
                if (!flagEnabled(product.opt("is_vip"))) continue
                val type = product.optString("product_type", "").trim().lowercase(Locale.ROOT)
                if (type.isEmpty()) continue
                val expires = KugouNormalize.pick(product, "vip_end_time", "expire_time")
                products += Product(type, productLabel(type), expires?.let { KugouCrypto.jsString(it) })
            }
        }
        val topLevelActive = flagEnabled(raw.opt("is_vip")) || KugouNormalize.toSafeInt(raw.opt("vip_type"), 0) > 0
        if (products.isEmpty() && topLevelActive) {
            val expires = raw.opt("vip_end_time")
            val expiresText = if (expires != null && expires != JSONObject.NULL && KugouCrypto.jsString(expires).isNotEmpty() && KugouCrypto.jsString(expires) != "0") KugouCrypto.jsString(expires) else null
            products += Product("vip", productLabel("vip"), expiresText)
        }
        val labels = products.map { it.label }.distinct()
        val expiryCandidates = products.mapNotNull { it.expiresAt }.filter { it.isNotEmpty() }.sorted()
        return VipState(
            verified = true,
            active = products.isNotEmpty(),
            tier = products.firstOrNull()?.type ?: "none",
            labels = labels,
            expiresAt = expiryCandidates.lastOrNull(),
        )
    }

    private fun computeVipCache(cookie: Map<String, String>, cached: VipCache?, force: Boolean): VipCache {
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.checkedAt < VIP_CACHE_TTL_MS) return cached
        return try {
            VipCache(now, vipState(cookie), null)
        } catch (error: Exception) {
            val raw = (error as? ApiException)?.code ?: "VIP_LOOKUP_FAILED"
            val code = if (Regex("^[A-Z0-9_]+$").matches(raw)) raw else "VIP_LOOKUP_FAILED"
            Log.w(TAG, "VIP lookup failed: $code")
            VipCache(now, VipState(), code)
        }
    }

    private fun refreshVip(session: LoginSession, force: Boolean = false): VipCache {
        val cache = computeVipCache(session.cookie, session.vipCache, force)
        session.vipCache = cache
        return cache
    }

    /**
     * Merge credentials returned by a successful refresh-token call into the
     * in-memory session and the Keystore-encrypted vault. Nothing is logged.
     */
    internal fun applyRefreshedAccountCookies(values: Map<String, String>) {
        val session = currentSession() ?: return
        synchronized(lock) {
            for ((key, value) in values) {
                if (key.isNotBlank() && value.isNotBlank()) session.cookie[key] = value
            }
            session.cookie["KUGOU_API_PLATFORM"] = ""
            session.vipCache = null
            persistSession(session)
        }
    }

    fun accountJson(session: LoginSession): JSONObject {
        val profile = session.profile
        val cache = session.vipCache
        val state = cache?.state ?: VipState()
        return JSONObject().apply {
            put("authenticated", true)
            put("nickname", profile?.nickname?.takeIf { it.isNotBlank() } ?: "酷狗用户")
            put("avatarUrl", profile?.avatarUrl.orEmpty())
            put("userId", profile?.userId?.takeIf { it.isNotBlank() } ?: session.cookie["userid"].orEmpty())
            put(
                "vip",
                JSONObject().apply {
                    put("checked", cache != null && cache.checkedAt > 0)
                    put("checkedAt", if (cache != null && cache.checkedAt > 0) Instant.ofEpochMilli(cache.checkedAt).toString() else JSONObject.NULL)
                    put("verified", state.verified)
                    put("active", state.active)
                    put("tier", state.tier)
                    put("labels", KugouNormalize.jsonArrayOfStrings(state.labels))
                    put("expiresAt", state.expiresAt ?: JSONObject.NULL)
                    put("error", cache?.error ?: JSONObject.NULL)
                },
            )
        }
    }

    // ------------------------------------------------------------------
    // Daily recommendations + verified member bonus
    // ------------------------------------------------------------------

    private fun normalizeDaily(body: JSONObject): DailyResult {
        val data = body.optJSONObject("data") ?: JSONObject()
        val songs = data.optJSONArray("song_list") ?: JSONArray()
        val items = mutableListOf<JSONObject>()
        for (index in 0 until songs.length()) {
            val song = KugouNormalize.normalizeSong(songs.optJSONObject(index))
            if (song.optString("hash").isNotEmpty() || song.optString("title") != "未知歌曲") items += song
        }
        val moreIds = mutableListOf<Long>()
        for (index in 0 until songs.length()) {
            val raw = songs.optJSONObject(index) ?: continue
            var idValue: Any? = null
            for (key in listOf("mixsongid", "album_audio_id", "audio_id", "songid")) {
                val value = raw.opt(key)
                if (value != null && value != JSONObject.NULL) {
                    idValue = value
                    break
                }
            }
            val number = KugouNormalize.numberValue(idValue) ?: continue
            if (number.isFinite() && number > 0) {
                val id = number.toLong()
                if (id > 0) moreIds += id
            }
        }
        // Upstream `cover_img_url` is a rotating campaign image (its timestamp changes on every
        // request even for the same creation_date). Pin the card to the first playable daily
        // song with a real cover instead, so reopening the app never reshuffles the artwork.
        val stableCover = items.asSequence()
            .map { it.optString("coverUrl") }
            .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
            .orEmpty()
        return DailyResult(
            date = KugouNormalize.cleanText(data.opt("creation_date")),
            coverUrl = stableCover,
            subtitle = KugouNormalize.cleanText(data.opt("sub_title")),
            declaredCount = KugouNormalize.toSafeInt(data.opt("song_list_size"), songs.length()),
            items = items,
            moreSongIds = moreIds,
            responseCookie = LinkedHashMap(),
        )
    }

    private fun dailyRecommend(cookie: Map<String, String>): DailyResult {
        val response = call(
            KugouRequest(
                path = "/everyday_song_recommend",
                method = "POST",
                params = linkedMapOf("platform" to "ios"),
                cookie = cookie,
                headers = linkedMapOf("x-router" to "everydayrec.service.kugou.com"),
            ),
        )
        val body = assertOk(response.body, "Daily recommendation")
        val data = body.optJSONObject("data") ?: JSONObject()
        if (data.opt("song_list") !is JSONArray) {
            throw ApiException("每日推荐暂时没有可用内容，请稍后重试。", "BAD_DAILY_RESPONSE", 502)
        }
        return normalizeDaily(body).copy(responseCookie = mergeCookies(cookie, response.cookies))
    }

    /**
     * Official VIP "listen to 30 more" batch. The upstream alone decides
     * whether and how many songs to deliver for an entitled account.
     */
    private fun memberDailyRecommend(songIds: List<Long>, cookie: Map<String, String>): DailyResult {
        if (songIds.isEmpty()) throw ApiException("缺少基础推荐标识。", "BAD_MEMBER_DAILY_INPUT", 400)
        val appid = KugouCrypto.APP_ID
        val clientver = MEMBER_MORE_CLIENTVER
        val clienttime = System.currentTimeMillis() / 1000
        val userid = KugouNormalize.numberValue(cookie["userid"])?.takeIf { it.isFinite() }?.toLong() ?: 0L
        val mid = cookie["KUGOU_API_MID"].orEmpty()
        val currentLists = JSONArray()
        for (id in songIds) currentLists.put(JSONObject().put("songid", id))
        val body = JSONObject().apply {
            put("appid", appid)
            put("clientver", clientver)
            put("platform", "android")
            put("clienttime", clienttime)
            put("key", KugouCrypto.md5("$appid$MEMBER_MORE_APPKEY$clientver$clienttime"))
            put("userid", userid)
            put("mid", mid)
            put("area_code", 1)
            put("fakem", "")
            put("current_lists", currentLists)
        }
        val params = linkedMapOf<String, Any?>(
            "appid" to appid,
            "clientver" to clientver,
            "platform" to "android",
            "clienttime" to clienttime,
            "userid" to userid.toString(),
            "mid" to mid,
            "area_code" to 1,
        )
        val response = call(
            KugouRequest(
                baseUrl = "http://everydayrec.service.kugou.com",
                path = "/everyday/api/v1/more",
                method = "POST",
                params = params,
                data = body,
                cookie = cookie,
                headers = linkedMapOf(
                    "Content-Type" to "application/json",
                    "User-Agent" to "Android10-$clientver-$appid-46-0-DiscoveryDRADProtocol-wifi",
                ),
            ),
        )
        val responseBody = assertOk(response.body, "Member bonus daily recommendation")
        val data = responseBody.optJSONObject("data") ?: JSONObject()
        if (data.opt("song_list") !is JSONArray) {
            throw ApiException("会员加赠本次没有返回歌曲列表。", "BAD_MEMBER_DAILY_RESPONSE", 502)
        }
        val normalized = normalizeDaily(responseBody)
        return normalized.copy(
            declaredCount = KugouNormalize.toSafeInt(data.opt("song_list_size"), normalized.items.size),
            responseCookie = mergeCookies(cookie, response.cookies),
        )
    }

    private val playbackResolver = PlaybackResolver(::call, ::requestCookie)

    fun getDaily(forceVipRefresh: Boolean = false): JSONObject {
        val session = currentSession()
        val cookie = requestCookie()
        val sessionSnapshot = session?.let { LinkedHashMap(it.cookie) }
        val cachedVip = session?.vipCache
        val (daily, vipCache) = runBlocking {
            coroutineScope {
                val dailyJob = async(Dispatchers.IO) { dailyRecommend(cookie) }
                val vipJob = sessionSnapshot?.let { snapshot ->
                    async(Dispatchers.IO) { computeVipCache(snapshot, cachedVip, forceVipRefresh) }
                }
                dailyJob.await() to vipJob?.await()
            }
        }

        if (session != null) {
            val merged = LinkedHashMap(session.cookie)
            for ((key, value) in daily.responseCookie) merged[key] = value
            session.cookie = merged
            if (vipCache != null) session.vipCache = vipCache
        }

        val memberEligible = session != null && vipCache != null && vipCache.checkedAt > 0 && vipCache.state.verified && vipCache.state.active
        var bonusDelivered = 0
        var bonusDeclared = 0
        var bonusError: String? = null
        val bonusItems = mutableListOf<JSONObject>()
        if (memberEligible && session != null) {
            try {
                val memberDaily = memberDailyRecommend(daily.moreSongIds, LinkedHashMap(session.cookie))
                if (memberDaily.responseCookie.isNotEmpty()) {
                    for ((key, value) in memberDaily.responseCookie) session.cookie[key] = value
                }
                val seen = mutableSetOf<String>()
                for (item in daily.items) {
                    val key = item.optString("id").ifBlank { item.optString("hash") }
                    if (key.isNotEmpty()) seen += key
                }
                for (item in memberDaily.items) {
                    val key = item.optString("id").ifBlank { item.optString("hash") }
                    if (key.isNotEmpty() && !seen.add(key)) continue
                    bonusItems += item
                }
                bonusDelivered = bonusItems.size
                bonusDeclared = memberDaily.declaredCount
            } catch (error: Exception) {
                val raw = (error as? ApiException)?.code ?: "MEMBER_DAILY_UNAVAILABLE"
                bonusError = if (Regex("^[A-Z0-9_]+$").matches(raw)) raw else "MEMBER_DAILY_UNAVAILABLE"
                Log.w(TAG, "member daily unavailable: $bonusError")
            }
        }
        if (session != null) saveSession(session)
        val items = daily.items + bonusItems
        val entitlement = EntitlementPolicy.classify(
            authenticated = session != null,
            vipState = vipCache?.state,
            vipChecked = vipCache != null && vipCache.checkedAt > 0,
            totalCount = items.size,
            memberBonusError = bonusError,
        )
        val itemsArray = JSONArray()
        for (item in items) itemsArray.put(item)
        return JSONObject().apply {
            put("ok", true)
            put("source", "kugou-upstream")
            put("fetchedAt", Instant.now().toString())
            put("date", daily.date)
            put("coverUrl", daily.coverUrl)
            put("subtitle", daily.subtitle)
            put("declaredCount", daily.declaredCount + bonusDeclared)
            put("totalCount", items.size)
            put("account", session?.let { accountJson(it) } ?: JSONObject.NULL)
            put("entitlement", entitlement)
            put(
                "memberBonus",
                JSONObject().apply {
                    put("requested", memberEligible)
                    put("delivered", bonusDelivered)
                    put("declaredCount", bonusDeclared)
                    put("source", if (memberEligible) "kugou-official-daily-more" else JSONObject.NULL)
                    put("error", bonusError ?: JSONObject.NULL)
                },
            )
            put("items", itemsArray)
        }
    }

    // ------------------------------------------------------------------
    // Authenticated playback URL resolution
    // ------------------------------------------------------------------

    fun resolveSongUrl(hash: String, albumAudioId: String, albumId: String, quality: String): JSONObject =
        playbackResolver.resolveSongUrl(hash, albumAudioId, albumId, quality)
}
