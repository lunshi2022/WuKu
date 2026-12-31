package com.cleartune.music.apple

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPolicyTest {
    @Test
    fun systemRemoveAnimationsOverridesEnabledInAppPreference() {
        assertFalse(MotionPolicy.isMotionEnabled(liveMotion = true, systemAnimatorScale = 0f))
        assertFalse(MotionPolicy.isMotionEnabled(liveMotion = true, systemAnimatorScale = -1f))
    }

    @Test
    fun positiveSystemAnimationScalesKeepMotionAvailable() {
        assertTrue(MotionPolicy.isMotionEnabled(liveMotion = true, systemAnimatorScale = 1f))
        assertTrue(MotionPolicy.isMotionEnabled(liveMotion = true, systemAnimatorScale = 0.5f))
        assertTrue(MotionPolicy.isMotionEnabled(liveMotion = true, systemAnimatorScale = 2f))
    }

    @Test
    fun inAppPreferenceStillDisablesMotionEvenWithSystemAnimationsEnabled() {
        assertFalse(MotionPolicy.isMotionEnabled(liveMotion = false, systemAnimatorScale = 1f))
        assertFalse(MotionPolicy.isMotionEnabled(liveMotion = false, systemAnimatorScale = 0.5f))
    }

    @Test
    fun playbackMotionOnlyRunsWhileThePlayerIsActivelyPlaying() {
        assertFalse(MotionPolicy.isPlaybackMotionActive(true, PlaybackUi()))
        assertTrue(MotionPolicy.isPlaybackMotionActive(true, PlaybackUi(isPlaying = true)))
    }

    @Test
    fun failedOrBufferingPlaybackNeverDrivesTheBackground() {
        assertFalse(MotionPolicy.isPlaybackMotionActive(false, PlaybackUi(isPlaying = true)))
        assertFalse(
            MotionPolicy.isPlaybackMotionActive(
                true,
                PlaybackUi(isPlaying = true, isBuffering = true),
            ),
        )
        assertFalse(
            MotionPolicy.isPlaybackMotionActive(
                true,
                PlaybackUi(isPlaying = true, error = PlaybackFailure("PLAYBACK_UNAVAILABLE", "失败")),
            ),
        )
        assertFalse(
            MotionPolicy.isPlaybackMotionActive(
                true,
                PlaybackUi(isPlaying = true, alert = PlaybackFailure("PLAYBACK_NOT_ENTITLED", "无权益")),
            ),
        )
    }
}
