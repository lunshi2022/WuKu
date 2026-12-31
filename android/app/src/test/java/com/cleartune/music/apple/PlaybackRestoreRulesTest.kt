package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRestoreRulesTest {
    @Test
    fun negativeProgressIsRestoredAtTheBeginning() {
        assertEquals(0L, PlaybackRestoreRules.normalizePosition(-50L, 180_000L))
        assertEquals(0L, PlaybackRestoreRules.normalizePosition(0L, 180_000L))
    }

    @Test
    fun progressInsideKnownDurationIsPreserved() {
        assertEquals(42_000L, PlaybackRestoreRules.normalizePosition(42_000L, 180_000L))
        assertEquals(179_999L, PlaybackRestoreRules.normalizePosition(179_999L, 180_000L))
        assertEquals(180_000L, PlaybackRestoreRules.normalizePosition(180_000L, 180_000L))
    }

    @Test
    fun progressPastKnownDurationIsClampedToTheEnd() {
        assertEquals(180_000L, PlaybackRestoreRules.normalizePosition(999_000L, 180_000L))
    }

    @Test
    fun progressIsPreservedWhenDurationIsUnknown() {
        assertEquals(42_000L, PlaybackRestoreRules.normalizePosition(42_000L, 0L))
        assertEquals(42_000L, PlaybackRestoreRules.normalizePosition(42_000L, -1L))
    }
}
