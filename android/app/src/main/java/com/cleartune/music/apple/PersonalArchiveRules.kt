package com.cleartune.music.apple

import com.cleartune.music.data.Song
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Which source the 声音档案 section is showing. The two sources never merge into one number. */
internal enum class ArchiveScope { Official, Local }

/** Long official ranking lives on its own page; the profile keeps only a short, playable preview. */
internal const val OFFICIAL_RANKING_PREVIEW_LIMIT = 3

private val OFFICIAL_SERVER_TIME_FORMAT =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"))

/**
 * The ranking endpoint may return epoch seconds (or milliseconds) while older responses already
 * contain a formatted timestamp. Keep the latter, render the former in KuGou's server timezone.
 */
internal fun officialServerTimeLabel(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val numeric = text.toLongOrNull() ?: return text
    val epochMillis = if (numeric >= 100_000_000_000L) numeric else numeric * 1000L
    return runCatching { OFFICIAL_SERVER_TIME_FORMAT.format(Instant.ofEpochMilli(epochMillis)) }.getOrNull()
}

/** Guests only have local records; a remembered Official preference is ignored until a verified session returns. */
internal fun resolvedArchiveScope(authenticated: Boolean, preferred: ArchiveScope): ArchiveScope =
    if (authenticated) preferred else ArchiveScope.Local

internal fun officialRankingPreview(
    songs: List<OfficialRankedSong>,
    limit: Int = OFFICIAL_RANKING_PREVIEW_LIMIT,
): List<OfficialRankedSong> = songs.take(limit.coerceAtLeast(0))

internal data class OfficialArtistAgg(val name: String, val plays: Long)

private val ARTIST_SEPARATOR = Regex("\\s*(?:/|、|&|，|,|;|；)\\s*")

/**
 * Derived from the songs the official cumulative board actually returned:
 * each credited artist receives that song's official play count once.
 * This is a labelled estimate for browsing, never an official artist statistic.
 */
internal fun officialArtistAggregates(ranking: OfficialRanking): List<OfficialArtistAgg> {
    val totals = LinkedHashMap<String, Long>()
    for (entry in ranking.songs) {
        val weight = entry.listenCount.coerceAtLeast(0).toLong()
        if (weight <= 0L) continue
        entry.song.artist.split(ARTIST_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "未知歌手" }
            .distinct()
            .forEach { name -> totals[name] = (totals[name] ?: 0L) + weight }
    }
    return totals.entries.sortedByDescending { it.value }.map { OfficialArtistAgg(it.key, it.value) }
}

private val LOCAL_ARCHIVE_HASH = Regex("^[0-9A-Fa-f]{32}$")

/**
 * Rebuilds a playable queue entry from a device-local archive row so the local
 * top songs behave like the official ones. Only genuine KuGou audio hashes can
 * resolve an upstream URL; rows recorded without one stay display-only.
 */
internal fun localArchivePlayableSong(stat: LocalSongStat): Song? {
    val hash = stat.hash.trim()
    if (!LOCAL_ARCHIVE_HASH.matches(hash)) return null
    return Song(
        id = "local_${hash.uppercase(Locale.ROOT)}",
        title = stat.title,
        artist = stat.artist,
        album = "",
        hash = hash,
        coverUrl = stat.coverUrl.takeIf { it.startsWith("https://") }.orEmpty(),
        durationMs = 0L,
        audioId = "",
        albumId = "",
    )
}

/**
 * Favorite toggle target for a local archive row. Prefer the complete Song the
 * device library already knows for the same hash (it carries the album/audio
 * identity official cloud writes need and shares the favorite id), otherwise
 * fall back to the locally rebuilt Song.
 */
internal fun localArchiveFavoriteSong(stat: LocalSongStat, librarySongs: List<Song>): Song {
    val hash = stat.hash.trim()
    if (hash.isNotBlank()) {
        librarySongs.firstOrNull { it.hash.equals(hash, ignoreCase = true) }?.let { full ->
            val cover = full.coverUrl.ifBlank {
                stat.coverUrl.takeIf { it.startsWith("https://") }.orEmpty()
            }
            return if (cover == full.coverUrl) full else full.copy(coverUrl = cover)
        }
    }
    return localArchivePlayableSong(stat) ?: Song(
        id = "local_${stat.songId.ifBlank { hash }.uppercase(Locale.ROOT)}",
        title = stat.title,
        artist = stat.artist,
        album = "",
        hash = hash,
        coverUrl = stat.coverUrl.takeIf { it.startsWith("https://") }.orEmpty(),
        durationMs = 0L,
        audioId = "",
        albumId = "",
    )
}
