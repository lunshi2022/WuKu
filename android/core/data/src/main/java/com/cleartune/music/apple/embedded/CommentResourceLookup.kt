package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Some persisted / cloud-playlist rows carry a real audio hash but no
 * `album_audio_id` / `mixsongid` (the playlist row itself omitted it). The
 * official media-store privilege lookup resolves the exact audio hash to its
 * official `album_audio_id`, which the comment service requires as
 * `mixsongid`.
 */
internal object CommentResourceLookup {
    private const val PATH = "/v2/get_res_privilege/lite"
    private const val ROUTER = "media.store.kugou.com"

    fun isValidId(id: String): Boolean = id.isNotBlank() && id != "0"

    fun buildRequest(hash: String, cookie: Map<String, String>): KugouRequest? {
        val normalized = hash.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return null
        val data = JSONObject().apply {
            put("appid", KugouCrypto.APP_ID)
            put("area_code", 1)
            put("behavior", "play")
            put("clientver", KugouCrypto.CLIENT_VER)
            put("need_hash_offset", 1)
            put("relate", 1)
            put("support_verify", 1)
            put(
                "resource",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "audio")
                        put("page_id", 0)
                        put("hash", normalized)
                        put("album_id", 0)
                    },
                ),
            )
            put("qualities", JSONArray().put("128").put("320").put("flac").put("high"))
        }
        return KugouRequest(
            path = PATH,
            method = "POST",
            data = data,
            headers = linkedMapOf("x-router" to ROUTER),
            cookie = cookie,
        )
    }

    /**
     * Pick the official `album_audio_id` (comment `mixsongid`) from a
     * `/v2/get_res_privilege/lite` body. An exact-hash row wins; a single-row
     * response for another canonical hash is accepted as fallback. Missing or
     * zero ids yield an empty string.
     */
    fun parseMixSongId(body: JSONObject, expectedHash: String): String {
        val expected = expectedHash.trim().lowercase(Locale.ROOT)
        val rows = body.optJSONArray("data") ?: return ""
        var fallback = ""
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val id = KugouNormalize.cleanText(row.opt("album_audio_id")).ifEmpty {
                KugouNormalize.cleanText(row.optJSONObject("info")?.opt("album_audio_id")).ifEmpty {
                    KugouNormalize.cleanText(row.opt("mixsongid"))
                }
            }
            if (!isValidId(id)) continue
            val hash = KugouNormalize.cleanText(row.opt("hash")).lowercase(Locale.ROOT)
            if (hash == expected) return id
            if (fallback.isEmpty()) fallback = id
        }
        return fallback
    }

    /**
     * Best-effort identity fields from a `/v2/get_res_privilege/lite` body.
     * Either id may be 0 when upstream did not return it; an exact-hash row
     * wins and the first row is used as canonical fallback.
     */
    fun parseTrackIdentityFields(body: JSONObject, expectedHash: String): TrackIdentity? {
        val expected = expectedHash.trim().lowercase(Locale.ROOT)
        val rows = body.optJSONArray("data") ?: return null
        var fallback: TrackIdentity? = null
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val info = row.optJSONObject("info")
            val audioRaw = KugouNormalize.cleanText(row.opt("album_audio_id")).ifEmpty {
                KugouNormalize.cleanText(info?.opt("album_audio_id")).ifEmpty {
                    KugouNormalize.cleanText(row.opt("mixsongid"))
                }
            }
            val albumRaw = KugouNormalize.cleanText(row.opt("album_id")).ifEmpty {
                KugouNormalize.cleanText(info?.opt("album_id")).ifEmpty {
                    KugouNormalize.cleanText(row.opt("albumid"))
                }
            }
            val audioId = positiveId(audioRaw) ?: 0L
            val albumId = positiveId(albumRaw) ?: 0L
            if (audioId <= 0L && albumId <= 0L) continue
            val hash = KugouNormalize.cleanText(row.opt("hash")).uppercase(Locale.ROOT)
            val identity = TrackIdentity(
                albumId = albumId,
                audioId = audioId,
                hash = hash,
            )
            if (hash.equals(expected, ignoreCase = true)) return identity
            if (fallback == null) fallback = identity
        }
        return fallback
    }

    /**
     * Strict pair variant: both positive ids are required, otherwise null.
     */
    fun parseTrackIdentity(body: JSONObject, expectedHash: String): TrackIdentity? =
        parseTrackIdentityFields(body, expectedHash)?.takeIf { it.isComplete }

    /**
     * Extract album/audio ids and standard hash from an official
     * `/kmr/v2/audio` row (`base` + `audio_info` + `album_info` shape).
     */
    fun parseKrmAudioIdentity(body: JSONObject): TrackIdentity? {
        val rows = body.optJSONArray("data") ?: return null
        val row = rows.optJSONObject(0) ?: return null
        val song = KugouNormalize.normalizeSong(row)
        val albumId = positiveId(song.optString("albumId")) ?: 0L
        val audioId = positiveId(song.optString("audioId")) ?: 0L
        val hash = song.optString("hash").trim().uppercase(Locale.ROOT)
        if (albumId <= 0L && audioId <= 0L && hash.isEmpty()) return null
        return TrackIdentity(albumId = albumId, audioId = audioId, hash = hash)
    }

    private fun positiveId(raw: String): Long? = raw.trim().toLongOrNull()?.takeIf { it > 0L }
}

/** Official positive ids required by `cloudlist.service` track writes. */
internal data class TrackIdentity(
    val albumId: Long,
    val audioId: Long,
    val hash: String = "",
) {
    val isComplete: Boolean get() = albumId > 0L && audioId > 0L
}
