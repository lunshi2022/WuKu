package com.cleartune.music.apple

import android.content.Context
import com.cleartune.music.data.Song
import org.json.JSONArray
import org.json.JSONObject

/**
 * The smallest description of a listening session that is safe to keep on disk:
 * public track metadata, queue position and player preferences. Resolved audio
 * URLs are deliberately absent. Cold restore always rebuilds the session in a
 * paused state; only the listener pressing Play asks upstream for a fresh,
 * authorized stream.
 */
internal data class PlaybackCheckpoint(
    val queue: List<Song>,
    val currentIndex: Int,
    val queueTitle: String,
    val positionMs: Long,
    val durationMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    val volume: Float,
)

internal object PlaybackRestoreRules {
    fun normalizePosition(positionMs: Long, durationMs: Long): Long {
        if (positionMs <= 0L) return 0L
        if (durationMs > 0L) return positionMs.coerceAtMost(durationMs)
        return positionMs
    }
}

/**
 * Dedicated on-device preferences for the last listening session. Kept apart
 * from the account vault and from the library so restoring playback never
 * touches credentials or rewrites favourites/playlists.
 */
internal class PlaybackCheckpointStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): PlaybackCheckpoint? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching { decode(raw) }.getOrNull()
    }

    fun save(checkpoint: PlaybackCheckpoint) {
        prefs.edit().putString(KEY_SESSION, encode(checkpoint)).apply()
    }

    /** Removes the saved session so an explicitly cleared queue is not restored. */
    fun clear() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    private fun encode(checkpoint: PlaybackCheckpoint): String = JSONObject().apply {
        put("version", FORMAT_VERSION)
        put("index", checkpoint.currentIndex)
        put("title", checkpoint.queueTitle)
        put("positionMs", checkpoint.positionMs)
        put("durationMs", checkpoint.durationMs)
        put("shuffle", checkpoint.shuffle)
        put("repeatMode", checkpoint.repeatMode)
        put("volume", checkpoint.volume.toDouble())
        put("queue", JSONArray().apply { checkpoint.queue.forEach { put(songToJson(it)) } })
    }.toString()

    private fun decode(raw: String): PlaybackCheckpoint? {
        val json = JSONObject(raw)
        if (json.optInt("version", 0) != FORMAT_VERSION) return null
        val savedIndex = json.optInt("index", -1)
        val array = json.optJSONArray("queue") ?: return null
        val queue = ArrayList<Song>(array.length())
        var restoredIndex = -1
        for (position in 0 until array.length()) {
            val entry = array.optJSONObject(position) ?: continue
            val song = runCatching { SongDisplayText.sanitize(entry.toSong()) }.getOrNull() ?: continue
            if (song.hash.isBlank() && song.id.isBlank()) continue
            if (position == savedIndex) restoredIndex = queue.size
            queue += song
        }
        if (queue.isEmpty() || restoredIndex !in queue.indices) return null
        val songDuration = queue[restoredIndex].durationMs
        val savedDuration = json.optLong("durationMs", songDuration).takeIf { it > 0L } ?: songDuration
        val positionMs = PlaybackRestoreRules.normalizePosition(json.optLong("positionMs", 0L), savedDuration)
        val volume = json.optDouble("volume", 1.0).let { if (it.isFinite()) it.toFloat().coerceIn(0f, 1f) else 1f }
        return PlaybackCheckpoint(
            queue = queue,
            currentIndex = restoredIndex,
            queueTitle = json.optString("title", ""),
            positionMs = positionMs,
            durationMs = savedDuration,
            shuffle = json.optBoolean("shuffle", false),
            repeatMode = json.optInt("repeatMode", 0).takeIf { it in 0..2 } ?: 0,
            volume = volume,
        )
    }

    private fun songToJson(song: Song): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("album", song.album)
        put("hash", song.hash)
        put("coverUrl", song.coverUrl)
        put("durationMs", song.durationMs)
        put("audioId", song.audioId)
        put("albumId", song.albumId)
        if (song.artistId.isNotBlank()) put("artistId", song.artistId)
    }

    private fun JSONObject.toSong(): Song = Song(
        id = optString("id", ""),
        title = optString("title", ""),
        artist = optString("artist", ""),
        album = optString("album", ""),
        hash = optString("hash", ""),
        coverUrl = optString("coverUrl", ""),
        durationMs = optLong("durationMs", 0L).coerceAtLeast(0L),
        audioId = optString("audioId", ""),
        albumId = optString("albumId", ""),
        artistId = optString("artistId", ""),
    )

    private companion object {
        const val PREFERENCES_NAME = "cleartune_playback_v1"
        const val KEY_SESSION = "last_session"
        const val FORMAT_VERSION = 1
    }
}
