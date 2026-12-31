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
