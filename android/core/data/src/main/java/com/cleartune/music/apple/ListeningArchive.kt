package com.cleartune.music.apple

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.cleartune.music.apple.embedded.EmbeddedBackend
import com.cleartune.music.apple.embedded.accountUploadPlayHistory
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * WuKu's own listening log. Only real playback time emitted by the app's
 * ExoPlayer is recorded; this is deliberately separate from KuGou's official
 * server counters and is always labelled as a device-local record.
 */
data class LocalPlayRecord(
    val songKey: String,
    val audioId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val playedMs: Long,
    val playedAt: Long,
    /** Public artwork URL only; never a signed audio URL. */
    val coverUrl: String = "",
)

data class LocalArchiveSummary(
    val totalMs: Long = 0L,
    val todayMs: Long = 0L,
    val weekMs: Long = 0L,
    val monthMs: Long = 0L,
    val todayPlays: Int = 0,
    val weekPlays: Int = 0,
    val monthPlays: Int = 0,
    val totalPlays: Int = 0,
    val activeDays: Int = 0,
    val topSongs: List<LocalSongStat> = emptyList(),
    val topArtists: List<LocalArtistStat> = emptyList(),
    val recordedSince: Long = 0L,
)

data class LocalSongStat(
    val songId: String,
    val title: String,
    val artist: String,
    val playedMs: Long,
    val playCount: Int,
    val coverUrl: String = "",
    val hash: String = "",
)

data class LocalArtistStat(val name: String, val playedMs: Long, val playCount: Int)

object ListeningArchiveEvents {
    /** Incremented after every committed playback segment; UI can refresh without polling SQLite. */
    val revision = MutableStateFlow(0L)
}

class ListeningArchive private constructor(context: Context) {
    private val helper = Helper(context.applicationContext)

    private class Helper(context: Context) : SQLiteOpenHelper(context, "cleartune_listening_v1.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE plays (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "song_key TEXT NOT NULL," +
                    "audio_id TEXT NOT NULL DEFAULT ''," +
                    "title TEXT NOT NULL," +
                    "artist TEXT NOT NULL DEFAULT ''," +
                    "album TEXT NOT NULL DEFAULT ''," +
                    "duration_ms INTEGER NOT NULL DEFAULT 0," +
                    "played_ms INTEGER NOT NULL," +
                    "played_at INTEGER NOT NULL," +
                    "cover_url TEXT NOT NULL DEFAULT '')",
            )
            db.execSQL("CREATE INDEX idx_plays_time ON plays(played_at)")
            db.execSQL("CREATE INDEX idx_plays_song ON plays(song_key)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                runCatching { db.execSQL("ALTER TABLE plays ADD COLUMN cover_url TEXT NOT NULL DEFAULT ''") }
            }
        }
    }

    fun record(record: LocalPlayRecord): Boolean {
        if (record.playedMs <= 0L || record.songKey.isBlank()) return false
        val values = ContentValues().apply {
            put("song_key", record.songKey)
            put("audio_id", record.audioId)
            put("title", record.title.ifBlank { "未知歌曲" })
            put("artist", record.artist)
            put("album", record.album)
            put("duration_ms", record.durationMs.coerceAtLeast(0L))
            put("played_ms", record.playedMs)
            put("played_at", record.playedAt.coerceAtLeast(1L))
            put("cover_url", record.coverUrl.takeIf { it.startsWith("http") }.orEmpty())
        }
        val ok = runCatching {
            val id = helper.writableDatabase.insertOrThrow("plays", null, values)
            // Keep the local archive bounded without ever touching official server data.
            helper.writableDatabase.execSQL("DELETE FROM plays WHERE id NOT IN (SELECT id FROM plays ORDER BY played_at DESC, id DESC LIMIT 20000)")
            id > 0
        }.getOrDefault(false)
        if (ok) ListeningArchiveEvents.revision.value += 1L
        return ok
    }

    fun rows(): List<LocalPlayRecord> {
        val out = ArrayList<LocalPlayRecord>()
        runCatching {
            helper.readableDatabase.query(
                "plays",
                arrayOf("song_key", "audio_id", "title", "artist", "album", "duration_ms", "played_ms", "played_at", "cover_url"),
                null, null, null, null, "played_at DESC, id DESC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val cleaned = SongDisplayText.clean(cursor.getString(2), cursor.getString(3))
                    out += LocalPlayRecord(
                        songKey = cursor.getString(0),
                        audioId = cursor.getString(1),
                        title = cleaned.title,
                        artist = cleaned.artist,
                        album = cursor.getString(4),
                        durationMs = cursor.getLong(5),
                        playedMs = cursor.getLong(6),
                        playedAt = cursor.getLong(7),
                        coverUrl = cursor.getString(8).orEmpty(),
                    )
                }
            }
        }
        return out
    }

    fun clear() {
        runCatching { helper.writableDatabase.delete("plays", null, null) }
        ListeningArchiveEvents.revision.value += 1L
    }

    /** Persists a resolved public HTTPS cover onto rows that still have none. */
    fun updateCover(songKey: String, coverUrl: String) {
        if (songKey.isBlank() || !coverUrl.startsWith("https://")) return
        runCatching {
            helper.writableDatabase.execSQL(
                "UPDATE plays SET cover_url = ? WHERE song_key = ? " +
                    "AND (cover_url IS NULL OR cover_url = '' OR cover_url NOT LIKE 'http%')",
                arrayOf(coverUrl, songKey),
            )
        }
    }

    companion object {
        @Volatile private var instance: ListeningArchive? = null
        fun get(context: Context): ListeningArchive =
            instance ?: synchronized(this) {
                instance ?: ListeningArchive(context.applicationContext).also { instance = it }
            }
    }
}

object LocalListeningAggregator {
    private val artistSeparator = Regex("\\s*(?:/|、|&|，|,|;|；)\\s*")

    fun isQualifiedPlay(playedMs: Long, durationMs: Long): Boolean {
        if (playedMs < 1000L) return false
        val threshold = if (durationMs > 0L) min(30_000L, max(5_000L, durationMs / 2L)) else 5_000L
        return playedMs >= threshold
    }

    fun summarize(rows: List<LocalPlayRecord>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): LocalArchiveSummary {
        if (rows.isEmpty()) return LocalArchiveSummary()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()

        var totalMs = 0L
        var todayMs = 0L
        var weekMs = 0L
        var monthMs = 0L
        var todayPlays = 0
        var weekPlays = 0
        var monthPlays = 0
        var totalPlays = 0
        val activeDays = HashSet<LocalDate>()
        val songs = LinkedHashMap<String, SongAccumulator>()
        val artists = LinkedHashMap<String, ArtistAccumulator>()
        var recordedSince = Long.MAX_VALUE
        for (row in rows) {
            val ms = row.playedMs.coerceAtLeast(0L)
            totalMs += ms
            recordedSince = min(recordedSince, row.playedAt)
            val day = Instant.ofEpochMilli(row.playedAt).atZone(zone).toLocalDate()
            if (ms > 0) activeDays += day
            if (row.playedAt >= todayStart) todayMs += ms
            if (row.playedAt >= weekStart) weekMs += ms
            if (row.playedAt >= monthStart) monthMs += ms
            val qualified = isQualifiedPlay(row.playedMs, row.durationMs)
            if (qualified) {
                totalPlays++
                if (row.playedAt >= todayStart) todayPlays++
                if (row.playedAt >= weekStart) weekPlays++
                if (row.playedAt >= monthStart) monthPlays++
            }
            val key = row.songKey.ifBlank { row.title }
            val cleaned = SongDisplayText.clean(row.title, row.artist)
            val acc = songs.getOrPut(key) { SongAccumulator(row.songKey, cleaned.title.ifBlank { "未知歌曲" }, cleaned.artist.ifBlank { "未知歌手" }) }
            acc.playedMs += ms
            if (acc.coverUrl.isBlank() && row.coverUrl.startsWith("http")) acc.coverUrl = row.coverUrl
            if (qualified) acc.playCount++
            val names = cleaned.artist.split(artistSeparator).map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("未知歌手") }.distinct()
            for (name in names) {
                val artist = artists.getOrPut(name) { ArtistAccumulator(name) }
                artist.playedMs += ms
                if (qualified) artist.playCount++
            }
        }
        return LocalArchiveSummary(
            totalMs = totalMs,
            todayMs = todayMs,
            weekMs = weekMs,
            monthMs = monthMs,
            todayPlays = todayPlays,
            weekPlays = weekPlays,
            monthPlays = monthPlays,
            totalPlays = totalPlays,
            activeDays = activeDays.size,
            topSongs = songs.values.sortedWith(
                compareByDescending<SongAccumulator> { it.playCount }.thenByDescending { it.playedMs },
            ).take(6).map {
                LocalSongStat(
                    it.songKey,
                    it.title,
                    it.artist,
                    it.playedMs,
                    it.playCount,
                    coverUrl = it.coverUrl,
                    hash = it.songKey.uppercase(Locale.ROOT),
                )
            },
            topArtists = artists.values.sortedWith(compareByDescending<ArtistAccumulator> { it.playedMs }.thenByDescending { it.playCount }).take(6).map {
                LocalArtistStat(it.name, it.playedMs, it.playCount)
            },
            recordedSince = if (recordedSince == Long.MAX_VALUE) 0L else recordedSince,
        )
    }

    /**
     * Backfills missing local cover URLs from the device's own library (favorites,
     * recents, local playlists) keyed by uppercase song hash. Only public http(s)
     * artwork URLs are accepted; an existing cover is never overwritten.
     */
    fun attachCovers(summary: LocalArchiveSummary, covers: Map<String, String>): LocalArchiveSummary {
        if (summary.topSongs.isEmpty() || covers.isEmpty()) return summary
        return summary.copy(
            topSongs = summary.topSongs.map { stat ->
                if (stat.coverUrl.startsWith("http")) {
                    stat
                } else {
                    val found = covers[stat.hash.uppercase(Locale.ROOT)].orEmpty()
                    if (found.startsWith("http")) stat.copy(coverUrl = found) else stat
                }
            },
        )
    }

    private class SongAccumulator(val songKey: String, val title: String, val artist: String) {
        var playedMs = 0L
        var playCount = 0
        var coverUrl = ""
    }

    private class ArtistAccumulator(val name: String) {
        var playedMs = 0L
        var playCount = 0
    }
}

/**
 * Lives with PlaybackService, so background/screen-off playback still counts.
 * It measures sounding wall-clock time only: buffering and paused periods are
 * excluded. Each pause boundary closes a segment; the local archive sums all
 * segments. Official history is uploaded at most once for a qualified play.
 */
@OptIn(UnstableApi::class)
class ListeningPlaybackTracker(
    private val context: Context,
    private val player: Player,
    private val store: AppleStore,
) : Player.Listener {
    private val archive = ListeningArchive.get(context)
    private val handler = Handler(Looper.getMainLooper())
    private var active: Active? = null
    private var historyUploadedForItem: String? = null

    private data class Active(
        val mediaId: String,
        val hash: String,
        val audioId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val firstWallMs: Long,
        val coverUrl: String = "",
        var playedMs: Long = 0L,
        var wallSinceElapsed: Long = 0L,
    )

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            if (active == null) active = snapshot(player.currentMediaItem)
            val session = active ?: return
            if (session.wallSinceElapsed == 0L) session.wallSinceElapsed = SystemClock.elapsedRealtime()
        } else {
            settle()
            commitIfUseful()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_ENDED -> { settle(); commitIfUseful() }
            Player.STATE_IDLE -> { settle(); commitIfUseful() }
            Player.STATE_READY -> if (active == null) active = snapshot(player.currentMediaItem)
            else -> Unit
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        settle()
        commitIfUseful()
        historyUploadedForItem = null
        active = snapshot(mediaItem)
        if (player.isPlaying) active?.let { it.wallSinceElapsed = SystemClock.elapsedRealtime(); if (it.firstWallMs == 0L) Unit }
    }

    private fun settle() {
        val session = active ?: return
        if (session.wallSinceElapsed != 0L) {
            val now = SystemClock.elapsedRealtime()
            session.playedMs += (now - session.wallSinceElapsed).coerceAtLeast(0L)
            session.wallSinceElapsed = 0L
        }
    }

    private fun commitIfUseful() {
        val session = active ?: return
        active = null
        val totalDuration = session.durationMs.takeIf { it > 0L } ?: player.duration.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET } ?: 0L
        val played = if (totalDuration > 0L) min(session.playedMs, totalDuration) else session.playedMs
        if (played < 1000L) return
        val record = LocalPlayRecord(
            songKey = session.hash.ifBlank { session.mediaId },
            audioId = session.audioId,
            title = session.title,
            artist = session.artist,
            album = session.album,
            durationMs = totalDuration,
            playedMs = played,
            playedAt = session.firstWallMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
            coverUrl = session.coverUrl,
        )
        archive.record(record)
        val mxid = session.audioId.trim().toLongOrNull() ?: 0L
        val qualified = LocalListeningAggregator.isQualifiedPlay(played, totalDuration)
        if (qualified && mxid > 0L && historyUploadedForItem != session.mediaId) {
            historyUploadedForItem = session.mediaId
            val reportedAt = session.firstWallMs / 1000L
            Thread {
                runCatching {
                    if (!store.loadSettings().cloudSync) return@runCatching
                    val cookie = EmbeddedBackend.get(store).requestCookie()
                    if (cookie["token"].isNullOrBlank() || cookie["userid"].isNullOrBlank()) return@runCatching
                    val result = EmbeddedBackend.get(store).accountUploadPlayHistory(mxid, reportedAt, 1)
                    android.util.Log.i("ClearTunePersonal", "history sync ok=${result.opt("status")?.toString() == "1"}")
                }.onFailure { error ->
                    android.util.Log.w("ClearTunePersonal", "history sync failed code=${(error as? com.cleartune.music.data.ApiException)?.code ?: error.javaClass.simpleName}")
                }
            }.start()
        }
    }

    private fun snapshot(item: MediaItem?): Active? {
        item ?: return null
        val metadata = item.mediaMetadata
        val extras = metadata.extras
        val audioId = extras?.getString(EXTRA_AUDIO_ID).orEmpty()
        val hash = extras?.getString(EXTRA_HASH).orEmpty()
        val mediaId = item.mediaId.ifBlank { audioId }
        val title = metadata.title?.toString().orEmpty()
        val artist = metadata.artist?.toString().orEmpty()
        val album = metadata.albumTitle?.toString().orEmpty()
        val duration = extras?.getLong(EXTRA_DURATION_MS, 0L)?.takeIf { it > 0L } ?: metadata.durationMs?.takeIf { it > 0L } ?: player.duration.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET } ?: 0L
        val coverUrl = extras?.getString(EXTRA_COVER_URL).orEmpty().ifBlank { metadata.artworkUri?.toString().orEmpty() }
        return Active(mediaId, hash.ifBlank { mediaId }, audioId, title, artist, album, duration, System.currentTimeMillis(), coverUrl.takeIf { it.startsWith("http") }.orEmpty())
    }

    fun release() {
        settle()
        commitIfUseful()
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        const val EXTRA_AUDIO_ID = "cleartune.audioId"
        const val EXTRA_DURATION_MS = "cleartune.durationMs"
        const val EXTRA_HASH = "cleartune.hash"
        const val EXTRA_COVER_URL = "cleartune.coverUrl"
    }
}
