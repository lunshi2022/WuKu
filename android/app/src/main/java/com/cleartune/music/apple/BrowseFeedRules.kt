package com.cleartune.music.apple

/**
 * Pure rules for merging a browse refresh whose independent sub-feeds can fail
 * separately (charts / home 专属推荐 playlists / hot searches). A partial failure
 * must never blank a section that already had real upstream data, and the home
 * feed must know when its playlists feed specifically failed.
 */
internal object BrowseFeedRules {
    fun merge(previous: BrowseData?, fresh: BrowseData): BrowseData {
        if (previous == null || fresh.partialFailures.isEmpty()) return fresh
        val failed = fresh.partialFailures.toSet()
        return fresh.copy(
            charts = if ("charts" in failed && previous.charts.isNotEmpty()) previous.charts else fresh.charts,
            playlists = if ("playlists" in failed && previous.playlists.isNotEmpty()) previous.playlists else fresh.playlists,
            hotGroups = if ("hotGroups" in failed && previous.hotGroups.isNotEmpty()) previous.hotGroups else fresh.hotGroups,
        )
    }

    /** True when the home 「专属推荐」 source has not produced a usable response yet. */
    fun playlistsFailed(browse: BrowseData?): Boolean =
        browse == null || browse.partialFailures.contains("playlists")
}
