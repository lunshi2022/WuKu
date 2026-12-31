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
        assertEquals("每日推荐 · 2026年12月20日", dailyCollectionTitle("20261220"))
        assertEquals("每日推荐 · 2027年1月3日", dailyCollectionTitle("20270103"))
        assertEquals("每日推荐 · 今日", dailyCollectionTitle(""))
        assertEquals("每日推荐 · 今日", dailyCollectionTitle("not-a-date"))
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
