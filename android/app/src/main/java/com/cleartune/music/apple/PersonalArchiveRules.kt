package com.cleartune.music.apple

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
