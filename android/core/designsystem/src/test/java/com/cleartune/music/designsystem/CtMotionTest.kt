package com.cleartune.music.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class CtMotionTest {
    @Test
    fun stiffnessMatchesUndampedPeriodFormula() {
        val expected = Math.pow(2.0 * PI / 0.42, 2.0).toFloat()
        assertEquals(expected, CtMotion.stiffnessFor(0.42f), 0.05f)
    }

    @Test
    fun fasterResponseProducesHigherStiffness() {
        val tiers = CtMotionTier.entries.sortedBy { it.responseSeconds }
        for (i in 1 until tiers.size) {
            val faster = tiers[i - 1]
            val slower = tiers[i]
            if (faster.responseSeconds < slower.responseSeconds) {
                assertTrue(
                    CtMotion.stiffnessFor(faster.responseSeconds) >
                        CtMotion.stiffnessFor(slower.responseSeconds),
                )
            }
        }
    }

    @Test
    fun nonOvershootingTiersAreCriticallyDamped() {
        assertEquals(1f, CtMotionTier.Page.dampingRatio, 0f)
        assertEquals(1f, CtMotionTier.Settle.dampingRatio, 0f)
        assertEquals(1f, CtMotionTier.QuickSettle.dampingRatio, 0f)
        assertTrue(CtMotionTier.Bounce.dampingRatio < 1f)
        assertTrue(CtMotionTier.Pop.dampingRatio < 1f)
    }

    @Test
    fun responseFloorPreventsInfiniteStiffness() {
        val clamped = CtMotion.stiffnessFor(0f)
        assertEquals(CtMotion.stiffnessFor(0.01f), clamped, 0.001f)
        assertTrue(clamped.isFinite())
    }

    @Test
    fun shortContentSwapHonoursReducedMotion() {
        val disabled = CtMotion.shortContentSwap(enabled = false)
        val enabled = CtMotion.shortContentSwap(enabled = true)
        assertTrue(enabled != disabled)
    }
}
