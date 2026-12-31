package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestLibraryRulesTest {
    @Test
    fun signedOutSessionDropsCloudFavoritesAndMirroredPlaylistsOnly() {
        val song = song("s1")
        val local = LocalPlaylist(id = "local-1", name = "本机歌单", songs = listOf(song), createdAt = 1L, updatedAt = 1L)
        val cloud = LocalPlaylist(
            id = "cloud:9",
            name = "每日歌曲推荐202111025",
            songs = listOf(song),
            createdAt = 1L,
            updatedAt = 1L,
            remoteListId = "9",
            remoteSongCount = 30,
        )
        val library = LibraryData(
            favorites = listOf(song, song("s2")),
            recents = listOf(RecentPlay(song, playedAt = 2L, playCount = 3)),
            playlists = listOf(cloud, local),
            searches = listOf("成龙"),
        )

        val guest = library.forGuestSession(cloudBacked = true)

        assertTrue(guest.favorites.isEmpty())
        assertEquals(listOf(local), guest.playlists)
        assertEquals(library.recents, guest.recents)
        assertEquals(library.searches, guest.searches)
        // Original snapshot is not mutated.
        assertEquals(2, library.favorites.size)
        assertEquals(2, library.playlists.size)
    }

    @Test
    fun guestOnlyLibraryIsLeftUntouched() {
        val song = song("s1")
        val local = LocalPlaylist(id = "local-1", name = "本机歌单", songs = listOf(song), createdAt = 1L, updatedAt = 1L)
        val library = LibraryData(
            favorites = listOf(song),
            recents = listOf(RecentPlay(song, playedAt = 2L)),
            playlists = listOf(local),
            searches = listOf("search"),
        )

        assertEquals(library, library.forGuestSession(cloudBacked = false))
    }

    @Test
    fun mirroredPlaylistIsNeverShownAsGuestLocalDataEvenWithoutMarker() {
        val song = song("s1")
        val local = LocalPlaylist(id = "local-1", name = "本机歌单", songs = listOf(song), createdAt = 1L, updatedAt = 1L)
        val cloud = LocalPlaylist(
            id = "cloud:9",
            name = "云歌单",
            songs = listOf(song),
            createdAt = 1L,
            updatedAt = 1L,
            remoteListId = "9",
        )
        val library = LibraryData(favorites = listOf(song), playlists = listOf(cloud, local))

        val guest = library.forGuestSession(cloudBacked = false)

        assertEquals(listOf(song), guest.favorites)
        assertEquals(listOf(local), guest.playlists)
    }

    private fun song(id: String) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        hash = "hash-$id",
        coverUrl = "https://cover/$id.jpg",
        durationMs = 180_000L,
        audioId = "audio-$id",
        albumId = "album-$id",
    )
}
