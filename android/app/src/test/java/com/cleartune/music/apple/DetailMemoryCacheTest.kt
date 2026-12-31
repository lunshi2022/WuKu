package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailMemoryCacheTest {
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

    private fun artist(id: String) = DetailRoute.Artist(
        id = id,
        name = "歌手$id",
        avatarUrl = "https://example.invalid/$id.jpg",
        songCount = 30,
        albumCount = 2,
    )

    private fun snapshot(id: String, hasMore: Boolean = false, nextPage: Int = 2) = DetailSnapshot(
        songs = listOf(song(id)),
        total = 30,
        description = "简介$id",
        hasMore = hasMore,
        nextPage = nextPage,
    )

    @Test
    fun artistPageIsRestoredByRouteKeyWithoutRefetching() {
        val cache = DetailMemoryCache()
        val route = artist("42")
        cache.put(route, snapshot("42", hasMore = true, nextPage = 3))

        val restored = cache.get(artist("42"))
        assertEquals(listOf("42"), restored?.songs?.map { it.id })
        assertEquals(30, restored?.total)
        assertEquals("简介42", restored?.description)
        assertEquals(true, restored?.hasMore)
        assertEquals(3, restored?.nextPage)

        assertNull(cache.get(artist("43")))
    }

    @Test
    fun albumChartAndPlaylistUseIndependentKeys() {
        val cache = DetailMemoryCache()
        val album = DetailRoute.Album(
            id = "a1",
            title = "专辑",
            artist = "歌手",
            coverUrl = "https://example.invalid/cover.jpg",
            songCount = 10,
        )
        val playlist = Playlist(
            id = "p1",
            title = "歌单",
            coverUrl = "",
            creator = "官方",
            description = "",
            playCount = 0L,
            trackCount = 20,
            tags = emptyList(),
        )
        cache.put(album, snapshot("a1", hasMore = true))
        cache.put(DetailRoute.RemotePlaylist(playlist), snapshot("p1", hasMore = true, nextPage = 4))
        cache.put(DetailRoute.Chart("c1", "榜", "", ""), snapshot("c1"))

        assertEquals("a1", cache.get(album)?.songs?.single()?.id)
        assertEquals(4, cache.get(DetailRoute.RemotePlaylist(playlist))?.nextPage)
        assertEquals("c1", cache.get(DetailRoute.Chart("c1", "榜", "", ""))?.songs?.single()?.id)
        assertNull(cache.get(DetailRoute.Chart("c2", "榜", "", "")))
    }

    @Test
    fun pagingUpdatesTheSameEntryAndEmptyResultsAreNotCached() {
        val cache = DetailMemoryCache()
        val route = artist("7")
        cache.put(route, snapshot("7", hasMore = true, nextPage = 2))
        cache.put(route, snapshot("7", hasMore = false, nextPage = 5))

        val updated = cache.get(route)
        assertEquals(false, updated?.hasMore)
        assertEquals(5, updated?.nextPage)
        assertEquals(1, cache.size)

        cache.put(artist("8"), DetailSnapshot(songs = emptyList(), total = 0))
        assertNull(cache.get(artist("8")))

        cache.put(DetailRoute.Daily, snapshot("daily"))
        cache.put(DetailRoute.Local(LocalKind.FAVORITES), snapshot("fav"))
        assertEquals(1, cache.size)
    }

    @Test
    fun lruKeepsRecentlyReadRoutesWithinCapacity() {
        val cache = DetailMemoryCache(maxEntries = 2)
        cache.put(artist("1"), snapshot("1"))
        cache.put(artist("2"), snapshot("2"))
        cache.get(artist("1"))
        cache.put(artist("3"), snapshot("3"))

        assertEquals("1", cache.get(artist("1"))?.songs?.single()?.id)
        assertEquals("3", cache.get(artist("3"))?.songs?.single()?.id)
        assertNull(cache.get(artist("2")))
        assertEquals(2, cache.size)
    }
}
