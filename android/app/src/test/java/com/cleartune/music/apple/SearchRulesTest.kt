package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRulesTest {
    private fun song(id: String) = Song(
        id = id,
        title = "歌$id",
        artist = "歌手",
        album = "专辑",
        hash = "hash$id",
        coverUrl = "",
        durationMs = 0L,
        audioId = id,
        albumId = "",
    )

    @Test
    fun tabsOnlyIncludeCategoriesWithRealRows() {
        assertEquals(
            listOf(SearchResultTab.ALL, SearchResultTab.ARTISTS, SearchResultTab.ALBUMS, SearchResultTab.SONGS),
            SearchRules.tabs(hasSongs = true, hasArtists = true, hasAlbums = true),
        )
        assertEquals(
            listOf(SearchResultTab.ALL, SearchResultTab.ALBUMS),
            SearchRules.tabs(hasSongs = false, hasArtists = false, hasAlbums = true),
        )
        assertEquals(listOf(SearchResultTab.ALL), SearchRules.tabs(false, false, false))
    }

    @Test
    fun allTabSkipsTopResultDuplicateButKeepsOriginalQueueIndex() {
        val songs = listOf(song("a"), song("b"), song("c"))

        val allRows = SearchRules.visibleSongs(SearchResultTab.ALL, songs)
        assertEquals(listOf(1, 2), allRows.map { it.index })
        assertEquals(listOf("b", "c"), allRows.map { it.value.id })

        val songRows = SearchRules.visibleSongs(SearchResultTab.SONGS, songs)
        assertEquals(listOf(0, 1, 2), songRows.map { it.index })
        assertEquals(songs.map { it.id }, songRows.map { it.value.id })

        assertTrue(SearchRules.visibleSongs(SearchResultTab.ALL, listOf(song("only"))).isEmpty())
        assertTrue(SearchRules.visibleSongs(SearchResultTab.ARTISTS, songs).isEmpty())
    }

    @Test
    fun partialFailureIsScopedToTheActiveTab() {
        assertNull(SearchRules.partialFailure(SearchResultTab.ALL, emptyList()))

        val all = SearchRules.partialFailure(SearchResultTab.ALL, listOf("artists", "albums", "artists"))
        assertEquals(listOf("艺人", "专辑"), all?.parts)
        assertEquals("艺人、专辑搜索未完成，结果可能不完整。", all?.message)

        assertNull(SearchRules.partialFailure(SearchResultTab.SONGS, listOf("artists")))
        assertEquals(
            "歌曲搜索未完成，结果可能不完整。",
            SearchRules.partialFailure(SearchResultTab.SONGS, listOf("songs"))?.message,
        )
        assertEquals(
            "艺人搜索未完成，结果可能不完整。",
            SearchRules.partialFailure(SearchResultTab.ARTISTS, listOf("artists"))?.message,
        )
        assertEquals(
            "专辑搜索未完成，结果可能不完整。",
            SearchRules.partialFailure(SearchResultTab.ALBUMS, listOf("albums"))?.message,
        )
    }

    @Test
    fun unknownPartialFailureStillWarnsWithoutInventingThePart() {
        val failure = SearchRules.partialFailure(SearchResultTab.ALL, listOf("lyrics"))
        assertEquals("部分搜索结果未完成，结果可能不完整。", failure?.message)
        assertNull(SearchRules.partialFailure(SearchResultTab.SONGS, listOf("lyrics")))
    }

    @Test
    fun trendGroupsTrimDedupeAndDropEmptyGroups() {
        val groups = listOf(
            HotGroup("热搜榜", listOf(" 白日梦醒 ", "", "白日梦醒", "葡萄成熟时")),
            HotGroup("空榜", listOf("  ", "")),
            HotGroup("新歌榜", listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")),
        )
        val normalized = SearchRules.trendGroups(groups)
        assertEquals(listOf("热搜榜", "新歌榜"), normalized.map { it.name })
        assertEquals(listOf("白日梦醒", "葡萄成熟时"), normalized.first().keywords)
        assertEquals(10, SearchRules.trendKeywords(normalized.last()).size)
        assertTrue(SearchRules.trendKeywords(null).isEmpty())
    }

    @Test
    fun mergeSongsKeepsUpstreamOrderAndDropsDuplicates() {
        val page1 = listOf(song("a"), song("b"), song("c"))
        val page2 = listOf(song("c"), song("d"), song("a"), song("e"))
        assertEquals(listOf("a", "b", "c", "d", "e"), SearchRules.mergeSongs(page1, page2).map { it.id })
        assertEquals(page1, SearchRules.mergeSongs(page1, emptyList()))
        assertEquals(emptyList<String>(), SearchRules.mergeSongs(emptyList(), emptyList()).map { it.id })
    }

    @Test
    fun canLoadMoreOnlyWhileUpstreamTotalExceedsLoadedAndPagesRemain() {
        val rows = listOf(song("a"), song("b"))
        assertFalse(SearchRules.canLoadMore(emptyList(), 40, 2))
        assertFalse(SearchRules.canLoadMore(rows, 2, 2))
        assertFalse(SearchRules.canLoadMore(rows, 0, 2))
        assertTrue(SearchRules.canLoadMore(rows, 40, 2))
        assertTrue(SearchRules.canLoadMore(rows, 40, SearchRules.MAX_SEARCH_PAGES))
        assertFalse(SearchRules.canLoadMore(rows, 40, SearchRules.MAX_SEARCH_PAGES + 1))
        assertFalse(SearchRules.canLoadMore(rows, 40, 1))
    }

    @Test
    fun transientPageRejectionsAreRetriedButOtherErrorsAreNot() {
        assertTrue(SearchRules.shouldRetryPageRequest("UPSTREAM_REJECTED"))
        assertTrue(SearchRules.shouldRetryPageRequest("EMPTY_UPSTREAM_RESPONSE"))
        assertFalse(SearchRules.shouldRetryPageRequest("NETWORK_ERROR"))
        assertFalse(SearchRules.shouldRetryPageRequest("UNAUTHENTICATED"))
        assertTrue(SearchRules.PREFETCH_PACING_MS > 0)
        assertTrue(SearchRules.PREFETCH_RETRY_BASE_MS > 0)
        assertTrue(SearchRules.PREFETCH_RETRIES >= 1)
    }

    @Test
    fun scrollMemoryKeysPerQueryAndTabAndBoundsEntries() {
        val memory = SearchScrollMemory(maxEntries = 2)
        val artistKey = SearchRules.scrollKey("Taylor", SearchResultTab.ARTISTS)
        val songKey = SearchRules.scrollKey("Taylor", SearchResultTab.SONGS)
        val albumKey = SearchRules.scrollKey("Taylor", SearchResultTab.ALBUMS)
        assertEquals(artistKey, SearchRules.scrollKey("Taylor", SearchResultTab.ARTISTS))
        assertTrue(artistKey != songKey && songKey != albumKey && artistKey != albumKey)

        memory.put(artistKey, 3, 120)
        assertEquals(SearchScrollMemory.Position(3, 120), memory.get(artistKey))
        assertNull(memory.get(songKey))

        memory.put(artistKey, 0, 0)
        assertEquals(SearchScrollMemory.Position(0, 0), memory.get(artistKey))
        memory.put(songKey, 2, 40)
        memory.put(albumKey, 1, 10)
        assertEquals(2, listOf(artistKey, songKey, albumKey).count { memory.get(it) != null })
    }
}
