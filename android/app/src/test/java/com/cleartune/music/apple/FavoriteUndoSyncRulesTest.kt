package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteUndoSyncRulesTest {
    private fun song(id: String) = Song(
        id = id,
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        hash = id.repeat(32).take(32),
        coverUrl = "",
        durationMs = 180_000L,
        audioId = "1",
        albumId = "2",
    )

    @Test
    fun staleCloudSnapshotDoesNotRestoreARecentlyRemovedHeart() {
        val removed = song("a")
        val kept = song("b")
        val now = 100_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = listOf(removed, kept),
            localWrites = listOf(LocalFavoriteWrite(removed, liked = false, atMs = now - 2_000L, pending = false)),
            syncStartedAt = now - 3_000L,
            now = now,
        )
        assertEquals(listOf(kept), merged)
    }

    @Test
    fun pendingLocalLikeSurvivesSyncThatReadBeforeItLanded() {
        val added = song("c")
        val now = 100_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = emptyList(),
            localWrites = listOf(LocalFavoriteWrite(added, liked = true, atMs = now - 20_000L, pending = true)),
            syncStartedAt = now - 21_000L,
            now = now,
        )
        assertEquals(listOf(added), merged)
    }

    @Test
    fun localWriteMadeDuringALongSyncIsPreserved() {
        val added = song("d")
        val now = 200_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = emptyList(),
            localWrites = listOf(LocalFavoriteWrite(added, liked = true, atMs = now - 1_000L, pending = false)),
            syncStartedAt = now - 30_000L,
            now = now,
        )
        assertEquals(listOf(added), merged)
    }

    @Test
    fun oldSettledLocalWriteYieldsToTheCloudList() {
        val removedElsewhere = song("e")
        val now = 200_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = listOf(removedElsewhere),
            localWrites = listOf(
                LocalFavoriteWrite(removedElsewhere, liked = false, atMs = now - 40_000L, pending = false),
            ),
            syncStartedAt = now - 25_000L,
            now = now,
        )
        assertEquals(listOf(removedElsewhere), merged)
    }
}
