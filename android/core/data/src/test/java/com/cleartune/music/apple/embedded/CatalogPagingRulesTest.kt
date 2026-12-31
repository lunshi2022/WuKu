package com.cleartune.music.apple.embedded

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogPagingRulesTest {

    @Test
    fun artistPagesContinueUntilReportedTotalIsCovered() {
        assertTrue(catalogPageHasMore(page = 1, pageSize = 100, reportedTotal = 1829, rawRowCount = 100))
        assertTrue(catalogPageHasMore(page = 18, pageSize = 100, reportedTotal = 1829, rawRowCount = 100))
        assertFalse(catalogPageHasMore(page = 19, pageSize = 100, reportedTotal = 1829, rawRowCount = 29))
    }

    @Test
    fun exactLastFullPageStopsFromReportedTotal() {
        assertFalse(catalogPageHasMore(page = 2, pageSize = 50, reportedTotal = 100, rawRowCount = 50))
        assertTrue(catalogPageHasMore(page = 1, pageSize = 50, reportedTotal = 100, rawRowCount = 50))
    }

    @Test
    fun filteredUnplayableRowsDoNotMakeFinishedPageLookEndless() {
        // Upstream returned its short last page even though the parsed list is smaller than total.
        assertFalse(catalogPageHasMore(page = 19, pageSize = 100, reportedTotal = 1829, rawRowCount = 29))
    }

    @Test
    fun missingTotalFallsBackToRawPageLength() {
        assertTrue(catalogPageHasMore(page = 1, pageSize = 30, reportedTotal = null, rawRowCount = 30))
        assertFalse(catalogPageHasMore(page = 2, pageSize = 30, reportedTotal = null, rawRowCount = 29))
        assertFalse(catalogPageHasMore(page = 1, pageSize = 50, reportedTotal = null, rawRowCount = 2))
    }

    @Test
    fun chartOfFiveHundredUsesAllFiveHundredRowPages() {
        assertTrue(catalogPageHasMore(page = 1, pageSize = 100, reportedTotal = 500, rawRowCount = 100))
        assertTrue(catalogPageHasMore(page = 4, pageSize = 100, reportedTotal = 500, rawRowCount = 100))
        assertFalse(catalogPageHasMore(page = 5, pageSize = 100, reportedTotal = 500, rawRowCount = 100))
    }

    @Test
    fun remotePlaylistPagesStopAtReportedCount() {
        // 208-track playlist: one 200-row page plus an eight-row tail.
        assertTrue(catalogPageHasMore(page = 1, pageSize = 200, reportedTotal = 208, rawRowCount = 200))
        assertFalse(catalogPageHasMore(page = 2, pageSize = 200, reportedTotal = 208, rawRowCount = 8))
        // 523-track playlist: 200 + 200 + 123 rows.
        assertTrue(catalogPageHasMore(page = 2, pageSize = 200, reportedTotal = 523, rawRowCount = 200))
        assertFalse(catalogPageHasMore(page = 3, pageSize = 200, reportedTotal = 523, rawRowCount = 123))
    }
}
