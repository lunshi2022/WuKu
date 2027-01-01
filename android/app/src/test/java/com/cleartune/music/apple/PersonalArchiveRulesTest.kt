package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalArchiveRulesTest {
    private fun ranked(title: String, artist: String, plays: Int) = OfficialRankedSong(
        song = Song(
            id = title,
            title = title,
            artist = artist,
            album = "",
            hash = "hash-$title",
            coverUrl = "",
            durationMs = 0L,
            audioId = "",
            albumId = "",
        ),
        listenCount = plays,
    )

    private fun ranking(songs: List<OfficialRankedSong>) = OfficialRanking(
        type = 1,
        totalWeek = 0L,
        totalHistory = 0L,
        listenTotal = 0L,
        dataDate = "",
        serverTime = "",
        songs = songs,
    )

    @Test
    fun previewKeepsOfficialOrderAndOnlyFirstThree() {
        val songs = listOf(ranked("a", "甲", 9), ranked("b", "乙", 8), ranked("c", "丙", 7), ranked("d", "丁", 6))
        assertEquals(listOf("a", "b", "c"), officialRankingPreview(songs).map { it.song.id })
        assertEquals(listOf("a", "b"), officialRankingPreview(songs, limit = 2).map { it.song.id })
        assertEquals(emptyList<String>(), officialRankingPreview(songs, limit = 0).map { it.song.id })
    }

    @Test
    fun guestAlwaysSeesLocalEvenIfOfficialWasPreferred() {
        assertEquals(ArchiveScope.Local, resolvedArchiveScope(authenticated = false, preferred = ArchiveScope.Official))
        assertEquals(ArchiveScope.Local, resolvedArchiveScope(authenticated = true, preferred = ArchiveScope.Local))
        assertEquals(ArchiveScope.Official, resolvedArchiveScope(authenticated = true, preferred = ArchiveScope.Official))
    }

    @Test
    fun officialServerTimeAcceptsEpochSecondsMillisAndExistingText() {
        assertEquals("2026-12-20 18:02:21", officialServerTimeLabel("1797760941"))
        assertEquals("2026-12-20 18:02:21", officialServerTimeLabel(" 1797760941000 "))
        assertEquals("2026-12-20 14:26:12", officialServerTimeLabel("2026-12-20 14:26:12"))
        assertEquals(null, officialServerTimeLabel("  "))
        assertEquals(null, officialServerTimeLabel(null))
    }

    @Test
    fun localArchivePlayablesRequireRealAudioHash() {
        val valid = LocalSongStat(
            songId = "song1",
            title = "描你的轮廓",
            artist = "苏玫棠",
            playedMs = 713_000L,
            playCount = 12,
            coverUrl = "https://example.com/cover.jpg",
            hash = "5a1b2c3d4e5f60718293a4b5c6d7e8f9",
        )
        val rebuilt = localArchivePlayableSong(valid)
        assertEquals("local_5A1B2C3D4E5F60718293A4B5C6D7E8F9", rebuilt?.id)
        assertEquals("5a1b2c3d4e5f60718293a4b5c6d7e8f9", rebuilt?.hash)
        assertEquals("描你的轮廓", rebuilt?.title)
        assertEquals("https://example.com/cover.jpg", rebuilt?.coverUrl)

        val signedCover = valid.copy(coverUrl = "http://insecure.example.com/signed?token=1")
        assertEquals("", localArchivePlayableSong(signedCover)?.coverUrl)

        val fallback = valid.copy(songId = "media_item", hash = "media-id-not-a-hash")
        assertEquals(null, localArchivePlayableSong(fallback))
        assertEquals(null, localArchivePlayableSong(valid.copy(hash = "  ")))
    }

    @Test
    fun localFavoriteTargetPrefersCompleteLibrarySongByHash() {
        val stat = LocalSongStat(
            songId = "song1",
            title = "描你的轮廓",
            artist = "苏玫棠",
            playedMs = 713_000L,
            playCount = 12,
            coverUrl = "https://example.com/local.jpg",
            hash = "5a1b2c3d4e5f60718293a4b5c6d7e8f9",
        )
        val full = Song(
            id = "full-id",
            title = "描你的轮廓",
            artist = "苏玫棠",
            album = "专辑",
            hash = "5A1B2C3D4E5F60718293A4B5C6D7E8F9",
            coverUrl = "",
            durationMs = 200_000L,
            audioId = "123",
            albumId = "456",
        )
        val resolved = localArchiveFavoriteSong(stat, listOf(full))
        assertEquals("full-id", resolved.id)
        assertEquals("123", resolved.audioId)
        assertEquals("456", resolved.albumId)
        assertEquals("https://example.com/local.jpg", resolved.coverUrl)

        val rebuilt = localArchiveFavoriteSong(stat, emptyList())
        assertEquals("local_5A1B2C3D4E5F60718293A4B5C6D7E8F9", rebuilt.id)
        assertEquals(stat.hash, rebuilt.hash)

        val fallback = localArchiveFavoriteSong(stat.copy(songId = "media", hash = "media-id"), emptyList())
        assertEquals("local_MEDIA", fallback.id)
        assertEquals("media-id", fallback.hash)
    }

    @Test
    fun artistAggregateIsDerivedFromRealBoardCountsOnly() {
        val result = officialArtistAggregates(
            ranking(
                listOf(
                    ranked("s1", "甲 / 乙", 10),
                    ranked("s2", "乙、丙", 6),
                    ranked("s3", "甲", 4),
                    ranked("s4", "未知歌手", 99),
                    ranked("s5", "零次", 0),
                ),
            ),
        )
        assertEquals(
            listOf(OfficialArtistAgg("乙", 16L), OfficialArtistAgg("甲", 14L), OfficialArtistAgg("丙", 6L)),
            result,
        )
    }
}
