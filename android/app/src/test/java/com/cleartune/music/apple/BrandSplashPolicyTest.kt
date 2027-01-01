package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandSplashPolicyTest {
    @Test
    fun splashShowsOnlyOnFreshLaunchWithAnimations() {
        assertTrue(BrandSplashPolicy.shouldShow(freshLaunch = true, animationsOn = true))
        assertFalse(BrandSplashPolicy.shouldShow(freshLaunch = false, animationsOn = true))
        assertFalse(BrandSplashPolicy.shouldShow(freshLaunch = true, animationsOn = false))
    }

    @Test
    fun fastPathOnlyWhenHomeUsableInsideProbeWindow() {
        assertTrue(BrandSplashPolicy.usesFastPath(0L))
        assertTrue(BrandSplashPolicy.usesFastPath(BrandSplashPolicy.FAST_PATH_MS - 1))
        assertFalse(BrandSplashPolicy.usesFastPath(BrandSplashPolicy.FAST_PATH_MS))
        assertFalse(BrandSplashPolicy.usesFastPath(BrandSplashPolicy.FAST_PATH_MS + 1))
        assertFalse(BrandSplashPolicy.usesFastPath(null))
    }

    @Test
    fun fastPathExitsAsSoonAsHomeIsReady() {
        assertEquals(0L, BrandSplashPolicy.exitStartMs(readyAtMs = 0L, logoShown = false))
        assertEquals(90L, BrandSplashPolicy.exitStartMs(readyAtMs = 90L, logoShown = false))
        // Never later than the probe window, even with a weird timestamp.
        assertEquals(
            BrandSplashPolicy.FAST_PATH_MS,
            BrandSplashPolicy.exitStartMs(readyAtMs = 5_000L, logoShown = false),
        )
    }

    @Test
    fun logoPathWaitsForReadinessButKeepsMinimumDisplayDuration() {
        // Ready after the logo already had time to fully appear: exit right away.
        assertEquals(500L, BrandSplashPolicy.exitStartMs(readyAtMs = 500L, logoShown = true))
        // Ready during the entrance: hold until the entrance plus short hold completes.
        assertEquals(
            BrandSplashPolicy.LOGO_MIN_TOTAL_MS.toLong(),
            BrandSplashPolicy.exitStartMs(readyAtMs = 200L, logoShown = true),
        )
    }

    @Test
    fun logoPathIsCappedWhenHomeNeverBecomesReady() {
        assertEquals(
            BrandSplashPolicy.MAX_READY_WAIT_MS,
            BrandSplashPolicy.exitStartMs(readyAtMs = null, logoShown = true),
        )
        assertEquals(
            BrandSplashPolicy.MAX_READY_WAIT_MS,
            BrandSplashPolicy.exitStartMs(readyAtMs = 5_000L, logoShown = true),
        )
    }

    @Test
    fun timingBudgetsStayShort() {
        assertEquals(
            BrandSplashPolicy.LOGO_FADE_IN_MS + BrandSplashPolicy.LOGO_HOLD_MS,
            BrandSplashPolicy.LOGO_MIN_TOTAL_MS,
        )
        assertTrue(BrandSplashPolicy.LOGO_MIN_TOTAL_MS <= 400)
        assertTrue(BrandSplashPolicy.MAX_READY_WAIT_MS <= 1_200L)
        assertTrue(BrandSplashPolicy.EXIT_FADE_MS in 160..320)
    }
}
