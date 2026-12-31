package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSecondBatchRulesTest {
    @Test
    fun defaultLyricAppearanceMatchesTheExistingLook() {
        val look = lyricAppearanceFor(AppleSettings())
        assertEquals(1f, look.scale, 0f)
        assertTrue(look.bold)
        assertFalse(look.alignStart)
        assertFalse(look.lineReveal)
    }

    @Test
    fun lyricAppearanceUsesOnlyPresentationPreferences() {
        val look = lyricAppearanceFor(
            AppleSettings(
                lyricSize = LyricSize.LARGE,
                lyricWeight = LyricWeight.REGULAR,
                lyricAlignment = LyricAlignment.START,
                lyricMotionStyle = LyricMotionStyle.LINE,
            ),
        )
        assertEquals(1.15f, look.scale, 0f)
        assertFalse(look.bold)
        assertTrue(look.alignStart)
        assertTrue(look.lineReveal)
        assertEquals(0.88f, LyricSize.SMALL.scale, 0f)
        assertFalse(lyricAppearanceFor(AppleSettings(lyricMotionStyle = LyricMotionStyle.WORD)).lineReveal)
    }

    @Test
    fun runtimeQualityLabelsNeverInventUnknownValues() {
        assertEquals("标准", resolvedQualityLabel("128"))
        assertEquals("高品质", resolvedQualityLabel(" 320 "))
        assertEquals("无损", resolvedQualityLabel("FLAC"))
        assertEquals("高解析", resolvedQualityLabel("high"))
        assertNull(resolvedQualityLabel(null))
        assertNull(resolvedQualityLabel(""))
        assertNull(resolvedQualityLabel("made-up"))
    }

    @Test
    fun widePlayerIsOnlyForLandscapeLikeWindows() {
        assertTrue(isWidePlayerLayout(914, 411))
        assertTrue(isWidePlayerLayout(1280, 800))
        assertFalse(isWidePlayerLayout(411, 914))
        assertFalse(isWidePlayerLayout(600, 600))
        assertFalse("short square/landscape window below 600dp is not wide", isWidePlayerLayout(560, 300))
        assertFalse("portrait tablet keeps the single-column layout", isWidePlayerLayout(800, 1280))
    }

    @Test
    fun wideCoverAndInfoRowAlignOnLandscapeAndStayReadableWhenHeightConstrained() {
        assertEquals(301f, wideCoverSideDp(382f, 387f), 0.01f)
        assertEquals(301f, wideInfoRowWidthDp(301f, 382f), 0.01f)
        assertEquals(238f, wideInfoRowWidthDp(238f, 382f), 0.01f)
        assertEquals(154f, wideCoverSideDp(382f, 240f), 0.01f)
        assertEquals(220f, wideInfoRowWidthDp(154f, 382f), 0.01f)
        assertEquals(180f, wideInfoRowWidthDp(120f, 180f), 0.01f)
        assertEquals(96f, wideCoverSideDp(80f, 100f), 0.01f)
    }

    @Test
    fun favoriteToggleIsSingleFlightPerSong() {
        assertTrue(canStartFavoriteToggle("song-a", emptySet()))
        assertFalse(canStartFavoriteToggle("song-a", setOf("song-a")))
        assertTrue(canStartFavoriteToggle("song-b", setOf("song-a")))
        assertFalse(canStartFavoriteToggle("", emptySet()))
        assertNotNull(AppleUiState().favoritePendingIds)
        assertTrue(AppleUiState().favoritePendingIds.isEmpty())
    }
}
