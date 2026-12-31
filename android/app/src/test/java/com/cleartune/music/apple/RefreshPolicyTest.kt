package com.cleartune.music.apple

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshPolicyTest {
    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(LocalDateTime.of(year, month, day, hour, minute), shanghai).toInstant().toEpochMilli()

    @Test
    fun neverFetchedContentIsStale() {
        assertTrue(RefreshPolicy.isDailyStale(0L, "", at(2026, 12, 22, 10, 0), shanghai))
        assertTrue(RefreshPolicy.isSectionStale(0L, at(2026, 12, 22, 10, 0)))
    }

    @Test
    fun freshDailyContentOnTheSameDayIsNotStale() {
        val fetchedAt = at(2026, 12, 22, 10, 0)
        val now = at(2026, 12, 22, 10, 29)
        assertFalse(
            RefreshPolicy.isDailyStale(fetchedAt, RefreshPolicy.localDate(fetchedAt, shanghai), now, shanghai),
        )
    }

    @Test
    fun dailyContentBecomesStaleAtMidnightEvenWithinTheTimeWindow() {
        val fetchedAt = at(2026, 12, 22, 23, 59)
        val justAfterMidnight = at(2026, 12, 23, 0, 0)
        assertTrue(
            RefreshPolicy.isDailyStale(
                fetchedAt,
                RefreshPolicy.localDate(fetchedAt, shanghai),
                justAfterMidnight,
                shanghai,
            ),
        )
    }

    @Test
    fun dailyContentBecomesStaleAfterThirtyMinutes() {
        val fetchedAt = at(2026, 12, 22, 10, 0)
        val boundary = fetchedAt + RefreshPolicy.STALE_AFTER_MS
        assertTrue(
            RefreshPolicy.isDailyStale(fetchedAt, RefreshPolicy.localDate(fetchedAt, shanghai), boundary, shanghai),
        )
        assertFalse(
            RefreshPolicy.isDailyStale(fetchedAt, RefreshPolicy.localDate(fetchedAt, shanghai), boundary - 1L, shanghai),
        )
    }

    @Test
    fun sectionStalenessUsesTheSameThirtyMinuteWindow() {
        val fetchedAt = at(2026, 12, 22, 10, 0)
        assertFalse(RefreshPolicy.isSectionStale(fetchedAt, fetchedAt + RefreshPolicy.STALE_AFTER_MS - 1L))
        assertTrue(RefreshPolicy.isSectionStale(fetchedAt, fetchedAt + RefreshPolicy.STALE_AFTER_MS))
    }

    @Test
    fun localDateUsesTheProvidedZone() {
        val moment = at(2026, 12, 22, 23, 30)
        assertEqualsDate("2026-12-22", RefreshPolicy.localDate(moment, shanghai))
        assertEqualsDate("2026-12-22", RefreshPolicy.localDate(moment, ZoneId.of("UTC")))
        val lateUtc = at(2026, 12, 23, 0, 30)
        assertEqualsDate("2026-12-22", RefreshPolicy.localDate(lateUtc, ZoneId.of("UTC")))
        assertEqualsDate("2026-12-23", RefreshPolicy.localDate(lateUtc, shanghai))
    }

    private fun assertEqualsDate(expected: String, actual: String) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
