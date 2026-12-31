package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules behind the full-player downward dismiss gesture. */
class PlayerDismissRulesTest {
    private val max = 148f
    private val threshold = 72f
    private val flingVelocity = 950f
    private val flingMinTravel = 24f

    @Test
    fun pullIsOneToOneForSmallDragsAndNeverPassesTheCap() {
        assertEquals(20f, playerPullOffset(20f, max), 0.2f)
        assertTrue(playerPullOffset(500f, max) > 140f)
        assertTrue(playerPullOffset(100_000f, max) <= max)
        assertEquals(0f, playerPullOffset(0f, max), 0f)
    }

    @Test
    fun upwardDragContributesNoDownwardOffset() {
        assertEquals(0f, playerPullOffset(-40f, max), 0f)
        assertFalse(playerPullOffset(-40f, max) > 0f)
    }

    @Test
    fun pullIsMonotonicAndInvertible() {
        var previous = -1f
        for (distance in floatArrayOf(0f, 4f, 24f, 60f, 120f, 260f)) {
            val offset = playerPullOffset(distance, max)
            assertTrue("offset should grow at $distance", offset > previous)
            previous = offset
            if (distance <= 120f) {
                assertEquals(distance, playerPullDistance(offset, max), 0.05f)
            }
        }
    }

    @Test
    fun distanceThresholdAloneCommitsDismiss() {
        assertTrue(shouldDismissPlayer(73f, threshold, 0f, flingVelocity, flingMinTravel))
        assertFalse(shouldDismissPlayer(72f, threshold, 0f, flingVelocity, flingMinTravel))
        assertFalse(shouldDismissPlayer(20f, threshold, 0f, flingVelocity, flingMinTravel))
    }

    @Test
    fun flingNeedsBothVelocityAndRealTravel() {
        assertTrue(shouldDismissPlayer(30f, threshold, 1200f, flingVelocity, flingMinTravel))
        assertFalse("a tap's noisy velocity must not close the player", shouldDismissPlayer(10f, threshold, 5000f, flingVelocity, flingMinTravel))
        assertFalse(shouldDismissPlayer(30f, threshold, 900f, flingVelocity, flingMinTravel))
        assertFalse("upward fling is not a dismiss", shouldDismissPlayer(30f, threshold, -2000f, flingVelocity, flingMinTravel))
    }
}
