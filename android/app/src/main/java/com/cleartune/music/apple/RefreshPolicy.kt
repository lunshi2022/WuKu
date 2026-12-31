package com.cleartune.music.apple

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Decides when cached feed content should be refreshed in the background.
 * Manual header refresh buttons were removed; the app revalidates on resume,
 * on the first foreground tick after midnight, and after [STALE_AFTER_MS].
 */
internal object RefreshPolicy {
    /** Daily picks and browse feeds are revalidated after 30 minutes. */
    const val STALE_AFTER_MS: Long = 30L * 60L * 1000L

    /** Foreground tick that notices a local date rollover while the app stays open. */
    const val FOREGROUND_CHECK_INTERVAL_MS: Long = 60L * 1000L

    fun localDate(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), zone).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun isDailyStale(
        lastSucceededAtMs: Long,
        lastSucceededLocalDate: String,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (lastSucceededAtMs <= 0L) return true
        if (nowMs - lastSucceededAtMs >= STALE_AFTER_MS) return true
        return lastSucceededLocalDate.isNotBlank() && lastSucceededLocalDate != localDate(nowMs, zone)
    }

    fun isSectionStale(lastSucceededAtMs: Long, nowMs: Long): Boolean =
        lastSucceededAtMs <= 0L || nowMs - lastSucceededAtMs >= STALE_AFTER_MS
}
