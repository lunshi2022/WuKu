package com.cleartune.music.apple

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSeekRulesTest {
    @Test
    fun staleControllerPositionDoesNotOverwritePendingTarget() {
        assertTrue(shouldKeepPendingSeek(actualPositionMs = 15_000L, pendingSeekMs = 120_000L))
    }

    @Test
    fun nearbyConfirmedPositionSettlesPendingSeek() {
        assertFalse(shouldKeepPendingSeek(actualPositionMs = 120_000L, pendingSeekMs = 120_000L))
        assertFalse(shouldKeepPendingSeek(actualPositionMs = 119_000L, pendingSeekMs = 120_000L))
    }

    @Test
    fun toleranceIsBoundedInBothDirections() {
        assertTrue(shouldKeepPendingSeek(actualPositionMs = 122_500L, pendingSeekMs = 120_000L))
        assertFalse(shouldKeepPendingSeek(actualPositionMs = -500L, pendingSeekMs = 0L))
    }
}
