package com.cleartune.music.apple

import com.cleartune.music.designsystem.GlassFinish
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The floating dock/mini player must not snap from static paint to live glass at the end of a close. */
class PlayerGlassContinuityTest {
    @Test
    fun homeAlwaysKeepsLiveGlassWhenBlurIsOn() {
        assertTrue(isLiveBackdropRequested(GlassFinish.LIQUID, chromeOpaque = false))
        assertTrue(isLiveBackdropRequested(GlassFinish.FROSTED, chromeOpaque = false))
    }

    @Test
    fun staticFallbackNeverSamplesABackdrop() {
        assertFalse(isLiveBackdropRequested(GlassFinish.STATIC, chromeOpaque = false))
        assertFalse(isLiveBackdropRequested(GlassFinish.STATIC, chromeOpaque = true))
    }

    @Test
    fun closingKeepsSamplingEvenWhileThePlayerIsStillFullyOpen() {
        // fullPlayerVisible turns false the moment a close starts, while progress is still ~1.
        assertFalse(isPlayerChromeOpaque(fullPlayerVisible = false, progress = 1f))
        assertTrue(isLiveBackdropRequested(GlassFinish.LIQUID, isPlayerChromeOpaque(false, 1f)))
        assertTrue(isLiveBackdropRequested(GlassFinish.FROSTED, isPlayerChromeOpaque(false, 0.5f)))
    }

    @Test
    fun openingKeepsSamplingUntilChromeIsOpaque() {
        assertTrue(isLiveBackdropRequested(GlassFinish.LIQUID, isPlayerChromeOpaque(true, 0.1f)))
        assertFalse(isPlayerChromeOpaque(true, 0.325f - 0.001f))
        assertTrue(isPlayerChromeOpaque(true, 0.325f))
    }

    @Test
    fun fullyOpenPlayerReleasesSamplingForPerformance() {
        assertTrue(isPlayerChromeOpaque(true, 1f))
        assertFalse(isLiveBackdropRequested(GlassFinish.LIQUID, isPlayerChromeOpaque(true, 1f)))
        assertFalse(isLiveBackdropRequested(GlassFinish.FROSTED, isPlayerChromeOpaque(true, 0.8f)))
    }
}
