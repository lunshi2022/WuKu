package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomChromeCollapseTest {
    @Test
    fun verticalTravelPastSlopChoosesFoldOrUnfoldFromDirection() {
        val forward = BottomChromeScrollIntent(touchSlop = 10f)
        assertNull(forward.addDelta(0f, 6f))
        assertEquals(true, forward.addDelta(0f, 6f))

        val backward = BottomChromeScrollIntent(touchSlop = 10f)
        assertNull(backward.addDelta(0f, -8f))
        assertEquals(false, backward.addDelta(0f, -4f))
    }

    @Test
    fun distanceInsideSlopNeverChangesTheChrome() {
        val intent = BottomChromeScrollIntent(touchSlop = 10f)
        repeat(20) { assertNull(intent.addDelta(0f, 0.45f)) }
        repeat(20) { assertNull(intent.addDelta(0f, -0.45f)) }
    }

    @Test
    fun primaryHorizontalAxisLocksOutLaterVerticalTravel() {
        val intent = BottomChromeScrollIntent(touchSlop = 10f)
        assertNull(intent.addDelta(8f, 3f))
        assertNull(intent.addDelta(8f, 3f))
        repeat(5) { assertNull(intent.addDelta(0f, 40f)) }

        intent.reset()
        assertEquals(true, intent.addDelta(0f, 12f))
    }

    @Test
    fun reversalMustClearSlopMeasuredFromTheFurthestPoint() {
        val intent = BottomChromeScrollIntent(touchSlop = 10f)
        assertEquals(true, intent.addDelta(0f, 15f))
        assertNull(intent.addDelta(0f, -9f))
        assertEquals(false, intent.addDelta(0f, -2f))
        assertNull(intent.addDelta(0f, 6f))
        assertEquals(true, intent.addDelta(0f, 5f))
    }

    @Test
    fun continuingInTheChosenDirectionDoesNotRetrigger() {
        val intent = BottomChromeScrollIntent(touchSlop = 10f)
        assertEquals(true, intent.addDelta(0f, 12f))
        repeat(10) { assertNull(intent.addDelta(0f, 30f)) }
    }

    @Test
    fun resetStartsAFreshGestureWithoutStaleDirection() {
        val intent = BottomChromeScrollIntent(touchSlop = 10f)
        assertEquals(true, intent.addDelta(0f, 40f))
        intent.reset()
        assertNull(intent.addDelta(0f, 4f))
        assertEquals(false, intent.addDelta(0f, -16f))
    }

    @Test
    fun fadesAndGeometryHelpersKeepTheirEndpoints() {
        assertEquals(0f, chromeSmoothStep(0f, 0.30f, 0.80f), 0f)
        assertEquals(1f, chromeSmoothStep(1f, 0.30f, 0.80f), 0f)
        assertEquals(0.5f, chromeSmoothStep(0.55f, 0.30f, 0.80f), 0.0001f)
        assertEquals(0f, chromeSmoothStep(0.2f, 0.30f, 0.80f), 0f)
        assertEquals(1f, chromeSmoothStep(0.9f, 0.30f, 0.80f), 0f)
        assertEquals(12.5f, chromeLerp(10f, 20f, 0.25f), 0f)
        assertTrue(chromeLerp(100f, 56f, 1f) < chromeLerp(100f, 56f, 0f))
    }
}
