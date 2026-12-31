package com.cleartune.music.apple.embedded

/**
 * Whether another catalogue page exists.
 *
 * When upstream reports a total, compare it with the requested offset rather
 * than the parsed song count: rows without a usable hash are filtered after
 * download and must not make a finished list look endless. If a provider
 * omits the total, a full raw page is the only available continuation signal.
 */
internal fun catalogPageHasMore(
    page: Int,
    pageSize: Int,
    reportedTotal: Int?,
    rawRowCount: Int,
): Boolean = if (reportedTotal != null) {
    page.toLong() * pageSize.toLong() < reportedTotal.toLong()
} else {
    rawRowCount >= pageSize
}
