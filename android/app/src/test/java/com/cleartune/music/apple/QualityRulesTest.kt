package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityRulesTest {
    @Test
    fun downgradedReportNeverSatisfiesHigherRequest() {
        assertFalse(qualitySatisfies(PlaybackQuality.HIGH, "128"))
        assertFalse(qualitySatisfies(PlaybackQuality.LOSSLESS, "320"))
        assertFalse(qualitySatisfies(PlaybackQuality.LOSSLESS, "128"))
        assertFalse(qualitySatisfies(PlaybackQuality.HIGH, "flac"))
    }

    @Test
    fun exactTierOrHigherLosslessReportSucceeds() {
        assertTrue(qualitySatisfies(PlaybackQuality.STANDARD, "128"))
        assertTrue(qualitySatisfies(PlaybackQuality.HIGH, "320"))
        assertTrue(qualitySatisfies(PlaybackQuality.LOSSLESS, "flac"))
        assertTrue(qualitySatisfies(PlaybackQuality.LOSSLESS, "high"))
    }

    @Test
    fun missingOrUnknownReportIsNotVerified() {
        assertFalse(qualitySatisfies(PlaybackQuality.STANDARD, null))
        assertFalse(qualitySatisfies(PlaybackQuality.HIGH, ""))
        assertFalse(qualitySatisfies(PlaybackQuality.LOSSLESS, "unknown"))
    }

    @Test
    fun badgeNeverCallsARequestedTierActual() {
        assertTrue(qualityBadgeLabel(actualQuality = null, pending = null, requested = PlaybackQuality.LOSSLESS).contains("默认"))
        assertTrue(qualityBadgeLabel(actualQuality = "128", pending = PlaybackQuality.HIGH, requested = PlaybackQuality.STANDARD).contains("切换"))
        assertTrue(qualityBadgeLabel(actualQuality = "高品质", pending = null, requested = PlaybackQuality.STANDARD) == "高品质")
    }

    @Test
    fun badgeKeepsDefaultSuffixWhenActualMatchesRequestedTier() {
        assertTrue(qualityBadgeLabel(actualQuality = "标准", pending = null, requested = PlaybackQuality.STANDARD) == "标准 · 默认")
        assertTrue(qualityBadgeLabel(actualQuality = "无损", pending = null, requested = PlaybackQuality.LOSSLESS) == "无损 · 默认")
        assertTrue(qualityBadgeLabel(actualQuality = "标准", pending = null, requested = PlaybackQuality.LOSSLESS) == "标准")
    }

    @Test
    fun qualityRowMarksBusyPendingTierAndKeepsDefaultSelectionQuiet() {
        val pendingRow = qualityRowState(
            quality = PlaybackQuality.HIGH,
            defaultQuality = PlaybackQuality.STANDARD,
            pending = PlaybackQuality.HIGH,
            actualQuality = "标准",
        )
        assertTrue(pendingRow.selected)
        assertTrue(pendingRow.busy)
        val defaultRow = qualityRowState(
            quality = PlaybackQuality.STANDARD,
            defaultQuality = PlaybackQuality.STANDARD,
            pending = PlaybackQuality.HIGH,
            actualQuality = "标准",
        )
        assertFalse(defaultRow.selected)
        assertFalse(defaultRow.busy)
        assertEquals("正在播放", defaultRow.tag)
    }

    @Test
    fun qualityRowTagsOnlyTheVerifiedPlayingTier() {
        val row = qualityRowState(
            quality = PlaybackQuality.STANDARD,
            defaultQuality = PlaybackQuality.LOSSLESS,
            pending = null,
            actualQuality = "标准",
        )
        assertFalse(row.selected)
        assertFalse(row.busy)
        assertEquals("正在播放", row.tag)
        val lossless = qualityRowState(
            quality = PlaybackQuality.LOSSLESS,
            defaultQuality = PlaybackQuality.LOSSLESS,
            pending = null,
            actualQuality = "标准",
        )
        assertTrue(lossless.selected)
        assertTrue(lossless.tag == null)
        assertFalse(qualityPlayingMatchesDefault("标准", PlaybackQuality.LOSSLESS))
        assertTrue(qualityPlayingMatchesDefault("无损", PlaybackQuality.LOSSLESS))
        assertFalse(qualityPlayingMatchesDefault(null, PlaybackQuality.STANDARD))
    }
}
