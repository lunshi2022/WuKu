package com.cleartune.music.apple.embedded

import com.cleartune.music.apple.SongClimax
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Official KuGou chorus/climax range for one track hash.
 *
 * Upstream route mirrors the vendored MIT KuGouMusicApi `song_climax` module
 * and the reference Android/Rust ports:
 * `GET https://expendablekmrcdn.kugou.com/v1/audio_climax/audio`
 * with `data=[{"hash":"<lowercase>"}]` and the standard Android profile
 * signature. The range is precomputed upstream; nothing is analysed on device.
 */
internal object KugouClimax {
    private const val BASE_URL = "https://expendablekmrcdn.kugou.com"
    private const val PATH = "/v1/audio_climax/audio"
    private const val HASH_PATTERN = "^[a-f0-9]{32}$"

    /** Request description; null when the hash is not a valid KuGou audio hash. */
    fun buildRequest(hash: String, cookie: Map<String, String>): KugouRequest? {
        val normalized = hash.trim().lowercase(Locale.ROOT)
        if (!Regex(HASH_PATTERN).matches(normalized)) return null
        val data = JSONArray().put(JSONObject().put("hash", normalized)).toString()
        return KugouRequest(
            baseUrl = BASE_URL,
            path = PATH,
            params = linkedMapOf("data" to data),
            cookie = cookie,
        )
    }

    /**
     * Parse one upstream body. Accepts a JSON object carrying a `data` array
     * or a bare root array. Upstream resolves a requested audio hash to the
     * canonical version of the same song and can answer with another audio
     * hash (e.g. an alternate audio id), so an exact-hash row is preferred but
     * a valid range returned for the request is accepted as fallback. Rows
     * without a real range are always ignored.
     */
    fun parse(raw: String, expectedHash: String): SongClimax? {
        val expected = expectedHash.trim().lowercase(Locale.ROOT)
        if (expected.isEmpty()) return null
        val items: List<JSONObject> = runCatching {
            val text = raw.trim()
            when {
                text.startsWith("[") -> JSONArray(text).objects()
                text.startsWith("{") -> {
                    val data = JSONObject(text).optJSONArray("data") ?: return@runCatching emptyList()
                    data.objects()
                }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
        var fallback: SongClimax? = null
        for (item in items) {
            val hash = KugouNormalize.cleanText(item.opt("hash")).lowercase(Locale.ROOT)
            val start = KugouNormalize.toSafeLong(item.opt("start_time"), -1L)
            val end = KugouNormalize.toSafeLong(item.opt("end_time"), -1L)
            if (start < 0L || end <= start) continue
            val range = SongClimax(start, end)
            if (hash == expected) return range
            if (fallback == null) fallback = range
        }
        return fallback
    }

    private fun JSONArray.objects(): List<JSONObject> =
        (0 until length()).mapNotNull { optJSONObject(it) }
}

/** Official chorus range for [hash], or null when absent/unreachable. */
internal fun EmbeddedBackend.songClimax(hash: String): SongClimax? {
    val request = KugouClimax.buildRequest(hash, requestCookie()) ?: return null
    val response = try {
        call(request)
    } catch (_: Exception) {
        return null
    }
    if (response.httpStatus !in 200..299) return null
    return KugouClimax.parse(response.raw, hash)
}
