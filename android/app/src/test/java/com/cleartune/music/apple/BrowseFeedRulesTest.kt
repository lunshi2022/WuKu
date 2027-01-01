package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseFeedRulesTest {
    @Test
    fun completeRefreshReplacesEveryFeed() {
        val previous = BrowseData(charts = listOf(chart("old")), playlists = listOf(playlist("old")), hotGroups = emptyList())
        val fresh = BrowseData(charts = listOf(chart("new")), playlists = listOf(playlist("new")), hotGroups = emptyList())

        val merged = BrowseFeedRules.merge(previous, fresh)

        assertEquals(listOf("new"), merged.charts.map { it.id })
        assertEquals(listOf("new"), merged.playlists.map { it.id })
        assertFalse(BrowseFeedRules.playlistsFailed(merged))
    }

    @Test
    fun partialPlaylistFailureKeepsLastGoodPlaylistsForHome() {
        val previous = BrowseData(
            charts = listOf(chart("old-chart")),
            playlists = listOf(playlist("p1"), playlist("p2")),
            hotGroups = emptyList(),
        )
        val fresh = BrowseData(
            charts = listOf(chart("new-chart")),
            playlists = emptyList(),
            hotGroups = emptyList(),
            partialFailures = listOf("playlists"),
        )

        val merged = BrowseFeedRules.merge(previous, fresh)

        assertEquals(listOf("new-chart"), merged.charts.map { it.id })
        assertEquals(listOf("p1", "p2"), merged.playlists.map { it.id })
        // The failure stays flagged so the next foreground retries it.
        assertTrue(BrowseFeedRules.playlistsFailed(merged))
    }

    @Test
    fun partialPlaylistFailureWithoutPreviousKeepsPlaylistsEmptyAndFlagged() {
        val fresh = BrowseData(
            charts = listOf(chart("c1")),
            playlists = emptyList(),
            hotGroups = emptyList(),
            partialFailures = listOf("playlists"),
        )

        val merged = BrowseFeedRules.merge(previous = null, fresh = fresh)

        assertTrue(merged.playlists.isEmpty())
        assertTrue(BrowseFeedRules.playlistsFailed(merged))
    }

    @Test
    fun partialChartsFailureKeepsLastGoodChartsButStillRefreshesPlaylists() {
        val previous = BrowseData(charts = listOf(chart("old-chart")), playlists = listOf(playlist("old")), hotGroups = emptyList())
        val fresh = BrowseData(
            charts = emptyList(),
            playlists = listOf(playlist("new")),
            hotGroups = emptyList(),
            partialFailures = listOf("charts"),
        )

        val merged = BrowseFeedRules.merge(previous, fresh)

        assertEquals(listOf("old-chart"), merged.charts.map { it.id })
        assertEquals(listOf("new"), merged.playlists.map { it.id })
        assertFalse(BrowseFeedRules.playlistsFailed(merged))
    }

    @Test
    fun missingBrowseCountsAsPlaylistsFailed() {
        assertTrue(BrowseFeedRules.playlistsFailed(null))
    }

    private fun chart(id: String) = Chart(
        id = id,
        title = id,
        coverUrl = "https://cover/$id.jpg",
        updateFrequency = "",
        description = "",
        playCount = 0L,
    )

    private fun playlist(id: String) = Playlist(
        id = id,
        title = id,
        coverUrl = "https://cover/$id.jpg",
        creator = "",
        description = "",
        playCount = 0L,
        trackCount = 0,
        tags = emptyList(),
    )
}
