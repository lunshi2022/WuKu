package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBehaviorRulesTest {
    @Test
    fun fadeCurveStartsAndEndsAtTargets() {
        assertEquals(1f, fadeVolume(1f, 0f, 0f), 0.0001f)
        assertEquals(0f, fadeVolume(1f, 0f, 1f), 0.0001f)
        assertEquals(0f, fadeVolume(0f, 1f, 0f), 0.0001f)
        assertEquals(1f, fadeVolume(0f, 1f, 1f), 0.0001f)
    }

    @Test
    fun fadeCurveIsMonotonicAndClamped() {
        var previous = fadeVolume(0f, 1f, 0f)
        for (step in 1..20) {
            val next = fadeVolume(0f, 1f, step / 20f)
            assertTrue("fade must not go backwards at step $step", next >= previous)
            assertTrue(next in 0f..1f)
            previous = next
        }
        assertEquals(0f, fadeVolume(0f, 1f, -0.5f), 0.0001f)
        assertEquals(1f, fadeVolume(0f, 1f, 2f), 0.0001f)
    }

    @Test
    fun ambientIntensitySnapsToTwoGears() {
        assertEquals(2, AMBIENT_INTENSITY_GEARS)
        assertEquals(1f, snapAmbientIntensity(0.1f), 0.0001f)
        assertEquals(1f, snapAmbientIntensity(0.7f), 0.0001f)
        assertEquals(1f, snapAmbientIntensity(1.02f), 0.0001f)
        assertEquals(1f, snapAmbientIntensity(1.2f), 0.0001f)
        assertEquals(1.4f, snapAmbientIntensity(1.21f), 0.0001f)
        assertEquals(1.4f, snapAmbientIntensity(3f), 0.0001f)
        assertEquals("标准", ambientIntensityGearLabel(1f))
        assertEquals("强烈", ambientIntensityGearLabel(1.4f))
        for (gear in listOf(AMBIENT_GEAR_STANDARD, AMBIENT_GEAR_STRONG)) {
            assertEquals("gear $gear must be a fixed point", gear, snapAmbientIntensity(gear), 0.0001f)
        }
    }

    @Test
    fun screenStaysAwakeOnlyWhilePlayerIsVisibleAndSounding() {
        assertTrue(shouldKeepScreenOn(true, true, true, isPlaying = true, isBuffering = false))
        assertTrue(shouldKeepScreenOn(true, true, true, isPlaying = false, isBuffering = true))
        assertFalse(shouldKeepScreenOn(false, true, true, isPlaying = true, isBuffering = false))
        assertFalse(shouldKeepScreenOn(true, false, true, isPlaying = true, isBuffering = false))
        assertFalse(shouldKeepScreenOn(true, true, false, isPlaying = true, isBuffering = false))
        assertFalse(shouldKeepScreenOn(true, true, true, isPlaying = false, isBuffering = false))
    }

    @Test
    fun cacheFormattingIsCompactAndHonest() {
        assertEquals("0 B", formatCacheBytes(-10L))
        assertEquals("512 B", formatCacheBytes(512L))
        assertEquals("2 KB", formatCacheBytes(2048L))
        assertEquals("1.5 MB", formatCacheBytes(1_572_864L))
        assertEquals("1.0 GB", formatCacheBytes(1024L * 1024L * 1024L))
    }

    @Test
    fun cacheUsageShowsUsedOverLimit() {
        assertEquals(
            "1.5 MB / 160.0 MB",
            formatCacheUsage(1_572_864L, 160L * 1024L * 1024L),
        )
        assertEquals("0 B / 160.0 MB", formatCacheUsage(-1L, 160L * 1024L * 1024L))
    }

    @Test
    fun newSettingsDefaultsAreConservativeAndReal() {
        val defaults = AppleSettings()
        assertTrue(defaults.keepScreenOn)
        assertTrue(defaults.audioFade)
        assertTrue(defaults.showQualityBadge)
        assertFalse(defaults.playWithOtherApps)
        assertEquals(1f, defaults.ambientIntensity, 0.0001f)
        val stats = ArtworkCacheStats()
        assertFalse(stats.loaded)
        assertEquals(160L * 1024L * 1024L, stats.maxBytes)
        assertTrue(defaults.lyricTranslation)
        assertTrue(lyricAppearanceFor(defaults).showTranslation)
        assertFalse(lyricAppearanceFor(defaults.copy(lyricTranslation = false)).showTranslation)
        assertFalse(com.cleartune.music.apple.LyricsUi(available = true, lines = listOf(LyricLine(0L, "Hello"))).hasTranslation)
        assertTrue(
            com.cleartune.music.apple.LyricsUi(
                available = true,
                lines = listOf(LyricLine(0L, "Hello", translation = "你好")),
            ).hasTranslation,
        )
    }
}
