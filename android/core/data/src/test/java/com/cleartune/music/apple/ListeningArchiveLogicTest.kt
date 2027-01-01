package com.cleartune.music.apple

import com.cleartune.music.apple.embedded.AccountCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ListeningArchiveLogicTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun row(
        key: String,
        title: String,
        artist: String,
        playedMs: Long,
        durationMs: Long = 200_000L,
        at: Long,
    ) = LocalPlayRecord(key, "100", title, artist, "专辑", durationMs, playedMs, at)

    @Test fun qualifiedPlayUsesHalfOfLongTrackCappedAtThirtySeconds() {
        assertFalse(LocalListeningAggregator.isQualifiedPlay(999L, 180_000L))
        assertFalse(LocalListeningAggregator.isQualifiedPlay(29_999L, 180_000L))
        assertTrue(LocalListeningAggregator.isQualifiedPlay(30_000L, 180_000L))
        assertTrue(LocalListeningAggregator.isQualifiedPlay(5_000L, 8_000L))
        assertFalse(LocalListeningAggregator.isQualifiedPlay(4_999L, 8_000L))
        // Unknown duration falls back to the conservative five-second threshold.
        assertTrue(LocalListeningAggregator.isQualifiedPlay(5_000L, 0L))
    }

    @Test fun summarySeparatesRealDurationFromQualifiedCountsAndCalendarWindows() {
        val now = at(2026, 12, 18, 20, 0)
        val rows = listOf(
            row("HASH_A", "晨光", "甲歌手 / 乙歌手", 20_000L, at = at(2026, 12, 18, 9)),
            row("HASH_A", "晨光", "甲歌手 / 乙歌手", 35_000L, at = at(2026, 12, 18, 10)),
            row("HASH_B", "夜航", "乙歌手", 12_000L, durationMs = 240_000L, at = at(2026, 12, 14, 22)),
            row("HASH_C", "上周的歌", "丙歌手", 60_000L, at = at(2026, 12, 10, 8)),
        )
        val summary = LocalListeningAggregator.summarize(rows, now, zone)
        assertEquals(127_000L, summary.totalMs)
        assertEquals(55_000L, summary.todayMs)
        assertEquals(67_000L, summary.weekMs)
        assertEquals(127_000L, summary.monthMs)
        assertEquals(2, summary.totalPlays) // 20s unfinished + 12s/240s are below qualified thresholds
        assertEquals(1, summary.todayPlays)
        assertEquals(1, summary.weekPlays)
        assertEquals(2, summary.monthPlays)
        assertEquals(3, summary.activeDays)
        assertEquals("上周的歌", summary.topSongs.first().title)
        assertEquals(60_000L, summary.topSongs.first().playedMs)
        assertEquals("晨光", summary.topSongs[1].title)
        assertEquals(55_000L, summary.topSongs[1].playedMs)
        assertEquals("乙歌手", summary.topArtists.first().name)
        assertEquals(67_000L, summary.topArtists.first().playedMs)
        assertEquals(1, summary.topArtists.first().playCount)
    }

    @Test fun topSongsRankByQualifiedPlayCountBeforeDuration() {
        val now = at(2026, 12, 18, 20, 0)
        val rows = listOf(
            // Song B: one long qualified play (60s) beats A on duration but not on count.
            row("HASH_B", "长歌", "乙歌手", 60_000L, at = at(2026, 12, 18, 9)),
            // Song A: two shorter qualified plays (2 × 20s = 40s total).
            row("HASH_A", "短歌", "甲歌手", 20_000L, durationMs = 20_000L, at = at(2026, 12, 18, 10)),
            row("HASH_A", "短歌", "甲歌手", 20_000L, durationMs = 20_000L, at = at(2026, 12, 18, 11)),
        )
        val summary = LocalListeningAggregator.summarize(rows, now, zone)
        assertEquals(listOf("短歌", "长歌"), summary.topSongs.map { it.title })
        assertEquals(2, summary.topSongs.first().playCount)
    }

    @Test fun emptyArchiveIsZeroNotAFabricatedBaseline() {
        val summary = LocalListeningAggregator.summarize(emptyList())
        assertEquals(0L, summary.totalMs)
        assertEquals(0, summary.totalPlays)
        assertEquals(0L, summary.recordedSince)
        assertTrue(summary.topSongs.isEmpty())
        assertTrue(summary.topArtists.isEmpty())
    }

    @Test fun summaryKeepsFirstPublicCoverAndIgnoresNonHttp() {
        val now = at(2026, 12, 18, 20, 0)
        val rows = listOf(
            LocalPlayRecord("HASH_A", "100", "晨光", "甲歌手", "专辑", 200_000L, 30_000L, at(2026, 12, 18, 9), coverUrl = "file:///tmp/a.jpg"),
            LocalPlayRecord("HASH_A", "100", "晨光", "甲歌手", "专辑", 200_000L, 30_000L, at(2026, 12, 18, 10), coverUrl = "https://img.example/a.jpg"),
            LocalPlayRecord("HASH_B", "101", "夜航", "乙歌手", "专辑", 200_000L, 10_000L, at(2026, 12, 18, 11)),
        )
        val summary = LocalListeningAggregator.summarize(rows, now, zone)
        assertEquals("https://img.example/a.jpg", summary.topSongs.first { it.hash == "HASH_A" }.coverUrl)
        assertEquals("", summary.topSongs.first { it.hash == "HASH_B" }.coverUrl)
    }

    @Test fun attachCoversBackfillsMissingOnlyFromPublicLibraryArtwork() {
        val now = at(2026, 12, 18, 20, 0)
        val rows = listOf(
            row("hash_a", "晨光", "甲歌手", 40_000L, at = at(2026, 12, 18, 9)),
            row("HASH_B", "夜航", "乙歌手", 30_000L, at = at(2026, 12, 18, 10)),
            row("HASH_C", "上周的歌", "丙歌手", 20_000L, at = at(2026, 12, 18, 11)),
        )
        val summary = LocalListeningAggregator.summarize(rows, now, zone)
        val covers = mapOf(
            "HASH_A" to "https://img.example/a.jpg",
            "HASH_B" to "file:///local/b.jpg",
        )
        val filled = LocalListeningAggregator.attachCovers(summary, covers)
        assertEquals("https://img.example/a.jpg", filled.topSongs.first { it.hash == "HASH_A" }.coverUrl)
        assertEquals("", filled.topSongs.first { it.hash == "HASH_B" }.coverUrl)
        assertEquals("", filled.topSongs.first { it.hash == "HASH_C" }.coverUrl)
        val existing = summary.copy(topSongs = summary.topSongs.map { if (it.hash == "HASH_A") it.copy(coverUrl = "https://img.example/own.jpg") else it })
        assertEquals("https://img.example/own.jpg", LocalListeningAggregator.attachCovers(existing, covers).topSongs.first { it.hash == "HASH_A" }.coverUrl)
    }

    @Test fun playlistAesRoundTripMatchesReferenceShape() {
        val plain = "{\"listid\":123,\"total_ver\":0,\"type\":0,\"昵称\":\"清唱\"}"
        val (seed, encrypted) = AccountCrypto.playlistAesEncrypt(plain)
        assertEquals(6, seed.length)
        assertTrue(encrypted.isNotEmpty())
        assertEquals(plain, AccountCrypto.playlistAesDecrypt(encrypted, seed))
    }
}
