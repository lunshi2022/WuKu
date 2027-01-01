package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyCollectionRulesTest {
    private fun song(id: String) = Song(
        id = id,
        title = "曲目 $id",
        artist = "歌手",
        album = "专辑",
        hash = "hash-$id",
        coverUrl = "",
        durationMs = 1_000L,
        audioId = "10$id",
        albumId = "20$id",
    )

    @Test
    fun collectionNameUsesTheRealFullDate() {
        assertEquals("每日歌曲推荐20261220", dailyCollectionTitle("20261220"))
        assertEquals("每日歌曲推荐20270103", dailyCollectionTitle("20270103"))
        assertEquals("每日歌曲推荐今日", dailyCollectionTitle(""))
        assertEquals("每日歌曲推荐今日", dailyCollectionTitle("not-a-date"))
    }

    @Test
    fun legacyDailyTitleStillResolvesTheCollectedPlaylist() {
        assertEquals("每日推荐 · 2027年1月3日", dailyLegacyCollectionTitle("20270103"))
        assertEquals(null, dailyLegacyCollectionTitle(""))
        val legacy = LocalPlaylist(
            id = "cloud:legacy",
            name = "每日推荐 · 2027年1月3日",
            songs = listOf(song("1")),
            createdAt = 1L,
            updatedAt = 1L,
            remoteListId = "legacy",
        )
        val current = legacy.copy(id = "cloud:current", name = "每日歌曲推荐20270103")
        assertEquals(current.id, dailyCollectionPlaylist("20270103", listOf(legacy, current))?.id)
        assertEquals(legacy.id, dailyCollectionPlaylist("20270103", listOf(legacy))?.id)
        assertEquals(null, dailyCollectionPlaylist("20270104", listOf(legacy)))
    }

    @Test
    fun onlyEveryFetchedSongMakesTheCollectionComplete() {
        val first = song("1")
        val second = song("2")
        val playlist = LocalPlaylist(
            id = "cloud:test",
            name = dailyCollectionTitle("20261220"),
            songs = listOf(first, song("extra")),
            createdAt = 1L,
            updatedAt = 1L,
            remoteListId = "test",
            remoteSongCount = 2,
        )
        assertFalse(dailyCollectionComplete(listOf(first, second), playlist))
        assertTrue(dailyCollectionComplete(listOf(first, second), playlist.copy(songs = playlist.songs + second)))
    }

    @Test
    fun emptyDailyBatchOrMissingPlaylistIsNeverReportedAsCollected() {
        val playlist = LocalPlaylist(id = "local", name = "x", songs = listOf(song("1")), createdAt = 1L, updatedAt = 1L)
        assertFalse(dailyCollectionComplete(emptyList(), playlist))
        assertFalse(dailyCollectionComplete(listOf(song("1")), null))
    }
}
