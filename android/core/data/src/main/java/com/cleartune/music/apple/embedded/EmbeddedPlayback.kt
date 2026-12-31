package com.cleartune.music.apple.embedded

import android.util.Log
import com.cleartune.music.data.ApiException
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Playback URL resolution for one upstream session, kept separate from
 * [EmbeddedBackend] so redacted synthetic fixtures can exercise each branch
 * without Android stores, sockets or real credentials.
 */
internal class PlaybackResolver(
    private val call: (KugouRequest) -> KugouResponse,
    private val cookieProvider: () -> Map<String, String>,
) {
    companion object {
        private const val TAG = "ClearTuneEmbedded"
        // Order is the upstream contract for /v6/priv_url's indexed url[] reply.
        private val TRACKER_QUALITIES = listOf("128", "320", "flac", "high", "multitrack", "viper_atmos", "viper_tape", "viper_clear", "super")
    }

    private fun playbackPayload(body: JSONObject): JSONObject {
        val data = body.opt("data")
        return when {
            data is JSONObject -> data
            data is JSONArray -> data.optJSONObject(0) ?: body
            else -> body
        }
    }

    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("https://", ignoreCase = true) || value.startsWith("http://", ignoreCase = true)

    private fun collectHttpUrls(value: Any?, target: MutableSet<String>) {
        when (value) {
            is String -> value.trim().takeIf { it.length in 8..8192 && isHttpUrl(it) }?.let { target += it }
            is JSONArray -> for (index in 0 until value.length()) collectHttpUrls(value.opt(index), target)
            is JSONObject -> for (key in listOf("url", "urls", "backupUrl", "backup_url", "play_url", "play_urls")) {
                collectHttpUrls(value.opt(key), target)
            }
            else -> Unit
        }
    }

    /** `/v5/url` answers at the root (`status/url/backupUrl`); some variants wrap `data`. */
    private fun playbackUrls(payload: JSONObject): List<String> {
        val found = LinkedHashSet<String>()
        for (key in listOf("url", "urls", "play_url", "play_urls", "backupUrl", "backup_url", "backup_urls")) {
            collectHttpUrls(payload.opt(key), found)
        }
        return found.toList()
    }

    private fun numericField(obj: JSONObject, vararg keys: String): Double? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val number = KugouNormalize.numberValue(obj.opt(key)) ?: continue
            if (number.isFinite()) return number
        }
        return null
    }

    private fun failProcessFlags(payload: JSONObject): List<String> {
        val array = payload.optJSONArray("fail_process") ?: return emptyList()
        val flags = mutableListOf<String>()
        for (index in 0 until array.length()) {
            val flag = KugouNormalize.cleanText(array.opt(index))
            if (flag.isNotEmpty()) flags += flag
        }
        return flags
    }

    /**
     * 由码率/文件体积反推真实档位，避免把上游静默降质或试听片段标成所选音质。
     * 口径与参考客户端 md3Music 的 Rust `quality_from_bitrate` 一致。
     */
    private fun qualityFromBitrate(payload: JSONObject): String? {
        val fileSize = numericField(payload, "fileSize", "file_size") ?: 0.0
        val timeLength = numericField(payload, "timeLength", "time_length") ?: 0.0
        var bps = if (fileSize > 0.0 && timeLength > 0.0) fileSize * 8.0 / timeLength else 0.0
        if (bps <= 0.0) {
            bps = numericField(payload, "bitRate", "bit_rate") ?: 0.0
            if (bps > 0.0 && bps < 1000.0) bps *= 1000.0
        }
        if (bps <= 0.0) return null
        val kbps = bps / 1000.0
        val ext = KugouNormalize.pick(payload, "extName", "extname", "ext")?.let { KugouNormalize.cleanText(it).lowercase(Locale.ROOT) }.orEmpty()
        if (ext in setOf("ogg", "mp3", "aac", "m4a", "wma")) return if (kbps <= 200.0) "128" else "320"
        return when {
            kbps <= 200.0 -> "128"
            kbps <= 500.0 -> "320"
            kbps > 1500.0 -> "high"
            else -> "flac"
        }
    }

    private fun indexedTrackerUrls(payload: JSONObject): List<String> {
        val raw = payload.opt("url") ?: return emptyList()
        return when (raw) {
            is String -> listOf(raw)
            is JSONArray -> (0 until raw.length()).map { index -> raw.optString(index, "") }
            else -> emptyList()
        }
    }

    private data class PickedStream(val url: String, val quality: String)

    /**
     * `/v6/priv_url` 的 `url` 既可能是与九个 `qualities` 一一对应的数组，
     * 也可能只返回账号当前可用的一个链接；两种情况都按参考实现挑选并标注实际档位。
     */
    private fun pickIndexedStream(payload: JSONObject, requestedQuality: String): PickedStream? {
        val urls = indexedTrackerUrls(payload)
        if (urls.isEmpty()) return null
        val desired = TRACKER_QUALITIES.indexOf(requestedQuality).let { if (it < 0) 0 else it }
        val indexed = urls.size > 1
        var index = if (indexed) minOf(desired, urls.size - 1) else 0
        while (index > 0 && urls[index].isBlank()) index--
        val url = urls[index].trim()
        if (!isHttpUrl(url)) return null
        val actual = if (indexed && desired == index) TRACKER_QUALITIES[index] else qualityFromBitrate(payload) ?: requestedQuality
        return PickedStream(url, actual)
    }

    /**
     * `/v6/priv_url` 在会员凭证未被承认时会返回非空的试听链接。宁可回退到
     * 标准取流，也不能把 30 秒试听或需要购买的结果当成完整歌曲播放。
     */
    private fun isTrialTrackerPayload(payload: JSONObject): Boolean {
        val privStatus = numericField(payload, "priv_status")
        if (privStatus != null && privStatus.toInt() == 0) return true
        if ((payload.opt("fail_process") as? JSONArray)?.length()?.let { it > 0 } == true) return true
        val fileSize = numericField(payload, "fileSize", "file_size")?.toLong() ?: 0L
        return fileSize in 1L until 200L * 1024L
    }

    private fun playbackErrorCode(obj: JSONObject): Long? {
        for (key in listOf("error_code", "errcode", "err_code")) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val number = KugouNormalize.numberValue(obj.opt(key)) ?: continue
            if (number.isFinite() && number != 0.0) return number.toLong()
        }
        return null
    }

    private fun playbackFailureFrom(body: JSONObject, payload: JSONObject = playbackPayload(body), fallbackCode: String = "PLAYBACK_SOURCE_UNAVAILABLE"): ApiException {
        val code = playbackErrorCode(payload) ?: playbackErrorCode(body) ?: 0L
        val rawMessage = listOf(payload, body).firstNotNullOfOrNull { obj ->
            KugouNormalize.pick(obj, "msg", "errmsg", "message", "error")?.let { KugouNormalize.cleanText(it) }?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        if (code == 20028L || rawMessage.contains("需要验证") || rawMessage.contains("验证")) {
            return ApiException(
                "请先登录酷狗账号，再试一次播放。",
                "PLAYBACK_VERIFICATION_REQUIRED",
                403,
            )
        }
        if (code == 30010L || code == 30011L || code == 30012L || Regex("VIP|会员|购买|付费", RegexOption.IGNORE_CASE).containsMatchIn(rawMessage)) {
            return ApiException(
                "当前账号没有以所选音质播放这首歌的权益，可在设置中改用标准音质或选择其他歌曲。",
                "PLAYBACK_NOT_ENTITLED",
                403,
            )
        }
        Log.w(TAG, "playback source unavailable ($fallbackCode / upstream $code)")
        return ApiException(
            "暂时无法取得这首歌的播放地址，可能是版权或上游服务限制，请稍后再试。",
            fallbackCode,
            502,
        )
    }

    private fun streamJson(url: String, quality: String, formatValue: Any?, source: String): JSONObject = JSONObject().apply {
        val format = KugouNormalize.pick(JSONObject().put("f", formatValue ?: ""), "f")?.let { KugouCrypto.jsString(it).take(12) }.orEmpty()
        put("ok", true)
        put("url", url)
        put("quality", quality)
        if (format.isNotEmpty()) put("format", format)
        put("source", source)
    }

    private fun legacyPlayback(
        cookie: Map<String, String>,
        hash: String,
        albumId: Long,
        albumAudioId: Long,
        quality: String,
    ): KugouResponse {
        val params = linkedMapOf<String, Any?>(
            "album_id" to albumId,
            "area_code" to 1,
            "hash" to hash,
            "ssa_flag" to "is_fromtrack",
            "version" to 11430,
            "page_id" to 151369488,
            "quality" to quality,
            "album_audio_id" to albumAudioId,
            "behavior" to "play",
            "pid" to 2,
            "cmd" to 26,
            "pidversion" to 3001,
            "IsFreePart" to 0,
            "ppage_id" to "463467626,350369493,788954147",
            "cdnBackup" to 1,
            "module" to "",
            "clientver" to 11430,
        )
        val cookieForLegacy = LinkedHashMap(cookie).apply { put("dfid", KugouCrypto.randomString(24)) }
        return call(
            KugouRequest(
                path = "/v5/url",
                params = params,
                cookie = cookieForLegacy,
                encryptKey = true,
                headers = linkedMapOf("x-router" to "trackercdn.kugou.com"),
            ),
        )
    }

    /**
     * Resolve a short-lived official playback URL for the current account.
     * The URL is returned only to the in-process player and never logged.
     *
     * Reference behaviour borrowed from the shared md3Music client:
     * - read either `{data:{...}}` or the flat root object (`data ?? json`);
     * - only prefer `/v6/priv_url` when a VIP token exists, reject trial clips;
     * - use `/v5/url` as the general path, downgrade `fail_process: buy`, and
     *   report the actual bitrate-derived quality instead of the requested one.
     */
    fun resolveSongUrl(hash: String, albumAudioId: String, albumId: String, quality: String): JSONObject {
        val normalizedHash = hash.trim().uppercase(Locale.ROOT)
        if (!Regex("^[A-F0-9]{32}$").matches(normalizedHash)) {
            throw ApiException("这首歌缺少有效的播放标识，无法取流。", "INVALID_TRACK", 400)
        }
        val selectedQuality = when (quality) {
            "320" -> "320"
            "flac" -> "flac"
            "high" -> "high"
            else -> "128"
        }
        val cookie = cookieProvider()
        val albumAudioIdNumber = KugouNormalize.numberValue(albumAudioId)?.takeIf { it.isFinite() }?.toLong() ?: 0L
        val albumIdNumber = KugouNormalize.numberValue(albumId)?.takeIf { it.isFinite() }?.toLong() ?: 0L
        val token = cookie["token"].orEmpty()
        val useridNumeric = KugouNormalize.numberValue(cookie["userid"])?.takeIf { it.isFinite() }?.toLong() ?: 0L
        val vipToken = cookie["vip_token"]?.takeIf { it.isNotEmpty() }.orEmpty()
        val vipType: Any = when {
            vipToken.isEmpty() -> cookie["vip_type"]?.takeIf { it.isNotBlank() } ?: 0
            cookie["vip_type"]?.let { it.isNotBlank() && it.trim().toLongOrNull() != null && it.trim().toLong() != 0L } == true -> cookie["vip_type"]!!
            else -> 6
        }
        val mid = cookie["KUGOU_API_MID"].orEmpty()
        val hashParam = normalizedHash.lowercase(Locale.ROOT)

        var firstError: ApiException? = null

        // The tracker endpoint needs the VIP playback token. Without it the
        // upstream only answers 20010, so go straight to the general endpoint.
        if (vipToken.isNotEmpty()) {
            try {
                val nowMs = System.currentTimeMillis()
                val resource = JSONObject().apply {
                    put("album_audio_id", albumAudioIdNumber)
                    put("collect_list_id", "3")
                    put("collect_time", nowMs)
                    put("hash", hashParam)
                    put("id", 0)
                    put("page_id", 1)
                    put("type", "audio")
                }
                val trackerParam = JSONObject().apply {
                    put("all_m", 1)
                    put("auth", "")
                    put("is_free_part", 0)
                    put("key", KugouCrypto.trackerKey(hashParam, mid, useridNumeric))
                    put("module_id", 0)
                    put("need_climax", 1)
                    put("need_xcdn", 1)
                    put("open_time", "")
                    put("pid", "411")
                    put("pidversion", "3001")
                    put("priv_vip_type", "6")
                    put("viptoken", vipToken)
                }
                val data = JSONObject().apply {
                    put("area_code", "1")
                    put("behavior", "play")
                    put("qualities", JSONArray(TRACKER_QUALITIES))
                    put("resource", resource)
                    put("token", token)
                    put("tracker_param", trackerParam)
                    put("userid", useridNumeric.toString())
                    put("vip", vipType)
                }
                val cookieForTracker = LinkedHashMap(cookie).apply { put("dfid", KugouCrypto.randomString(24)) }
                val fresh = call(
                    KugouRequest(
                        baseUrl = "https://tracker.kugou.com",
                        path = "/v6/priv_url",
                        method = "POST",
                        data = data,
                        cookie = cookieForTracker,
                    ),
                )
                val payload = playbackPayload(fresh.body)
                val picked = if (isTrialTrackerPayload(payload)) null else pickIndexedStream(payload, selectedQuality)
                if (picked != null) {
                    val formatValue = KugouNormalize.pick(payload, "extName", "extname", "ext")
                    Log.i(TAG, "playback ready: path=tracker requested=$selectedQuality actual=${picked.quality} format=${KugouNormalize.cleanText(formatValue)}")
                    return streamJson(
                        url = picked.url,
                        quality = picked.quality,
                        formatValue = formatValue,
                        source = "kugou-official-playback",
                    )
                }
                firstError = playbackFailureFrom(fresh.body, payload)
            } catch (error: ApiException) {
                if (error.httpStatus == 403) throw error
                if (error.code == "NETWORK_ERROR") firstError = error else firstError = playbackFailureFrom(JSONObject())
            }
        }

        // General endpoint: the current live upstream answers at the root,
        // e.g. {status:1, url:[...], backupUrl:[...], bitRate:128027, ...}.
        var response = legacyPlayback(cookie, hashParam, albumIdNumber, albumAudioIdNumber, selectedQuality)
        var payload = playbackPayload(response.body)
        var flags = failProcessFlags(payload)
        if ("buy" in flags && selectedQuality != "128") {
            // Requested tier needs purchase/VIP: retry the standard tier rather
            // than handing ExoPlayer the short trial link from this response.
            response = legacyPlayback(cookie, hashParam, albumIdNumber, albumAudioIdNumber, "128")
            payload = playbackPayload(response.body)
            flags = failProcessFlags(payload)
        }
        val urls = playbackUrls(payload)
        if (urls.isNotEmpty() && "buy" !in flags) {
            val url = urls.firstOrNull { it.lowercase(Locale.ROOT).startsWith("https://") } ?: urls.first()
            val actualQuality = qualityFromBitrate(payload) ?: if (selectedQuality == "128" || "buy" in flags) "128" else selectedQuality
            val formatValue = KugouNormalize.pick(payload, "extName", "extname", "ext")
            Log.i(TAG, "playback ready: path=legacy requested=$selectedQuality actual=$actualQuality format=${KugouNormalize.cleanText(formatValue)} bitRate=${numericField(payload, "bitRate", "bit_rate")?.toLong() ?: 0} fileSize=${numericField(payload, "fileSize", "file_size")?.toLong() ?: 0} timeLength=${numericField(payload, "timeLength", "time_length")?.toLong() ?: 0}")
            return streamJson(
                url = url,
                quality = actualQuality,
                formatValue = formatValue,
                source = "kugou-official-playback-legacy",
            )
        }
        val legacyError = playbackFailureFrom(response.body, payload)
        if (legacyError.httpStatus == 403) throw legacyError
        throw firstError ?: legacyError
    }
}
