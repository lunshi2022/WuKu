package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteIdentityRulesTest {
    private val hash = "35273921D405302290C9B1BDEA1AECEB"

    private fun canonical() = Song(
        id = hash,
        title = "I Was a Fool",
        artist = "Tegan and Sara",
        album = "Heartthrob",
        hash = hash,
        coverUrl = "https://example.com/cover.jpg",
        durationMs = 204_251L,
        audioId = "28444533",
        albumId = "582093",
    )

    private fun localRebuild() = Song(
        id = "local_$hash",
        title = "I Was a Fool",
        artist = "Tegan and Sara",
        album = "",
        hash = hash.lowercase(),
        coverUrl = "",
        durationMs = 0L,
        audioId = "",
        albumId = "",
    )

    @Test
    fun localArchiveRebuildMatchesCanonicalFavoriteByHash() {
        val favorites = listOf(canonical())
        assertTrue(isFavoriteSong(favorites, localRebuild()))
        assertTrue(sameFavoriteSong(localRebuild(), canonical()))
        assertEquals(favoriteSongKey(canonical()), favoriteSongKey(localRebuild()))
    }

    @Test
    fun blankHashFallsBackToIdAndDifferentSongsStayDistinct() {
        val a = canonical().copy(id = "local_A", hash = "", audioId = "", albumId = "")
        val b = canonical().copy(id = "local_B", hash = "", audioId = "", albumId = "")
        assertEquals("I:local_A", favoriteSongKey(a))
        assertFalse(sameFavoriteSong(a, b))
        assertFalse(isFavoriteSong(listOf(a), b))
    }

    @Test
    fun dedupeKeepsFirstPositionAndCanonicalRichRow() {
        val rebuilt = localRebuild()
        val full = canonical()
        val other = canonical().copy(
            id = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            title = "Other",
            hash = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            audioId = "9",
            albumId = "9",
        )
        val deduped = dedupeFavoriteSongs(listOf(rebuilt, other, full))
        assertEquals(2, deduped.size)
        assertEquals(full, deduped[0])
        assertEquals(other, deduped[1])
    }

    @Test
    fun sanitizeLibraryRemovesLegacyLocalDuplicate() {
        val library = sanitizeFavoriteLibrary(
            LibraryData(favorites = listOf(localRebuild(), canonical())),
        )
        assertEquals(listOf(canonical()), library.favorites)
    }

    @Test
    fun syncMergeDoesNotDuplicateLocalRebuildOfExistingCloudLike() {
        val now = 100_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = listOf(canonical()),
            localWrites = listOf(LocalFavoriteWrite(localRebuild(), liked = true, atMs = now - 1_000L, pending = true)),
            syncStartedAt = now - 2_000L,
            now = now,
        )
        assertEquals(listOf(canonical()), merged)
    }

    @Test
    fun syncMergeRemovesCloudLikeWhenUnlikedByLocalRebuildIdentity() {
        val now = 100_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = listOf(canonical()),
            localWrites = listOf(LocalFavoriteWrite(localRebuild(), liked = false, atMs = now - 1_000L, pending = true)),
            syncStartedAt = now - 2_000L,
            now = now,
        )
        assertEquals(emptyList<Song>(), merged)
    }

    @Test
    fun syncMergeUpgradesPlainDuplicateWhenOnlyLocalRowIsPresent() {
        val now = 100_000L
        val merged = mergeSyncedFavorites(
            cloudFavorites = listOf(localRebuild()),
            localWrites = listOf(LocalFavoriteWrite(canonical(), liked = true, atMs = now - 1_000L, pending = false)),
            syncStartedAt = now - 2_000L,
            now = now,
        )
        assertEquals(listOf(canonical()), merged)
    }
}
