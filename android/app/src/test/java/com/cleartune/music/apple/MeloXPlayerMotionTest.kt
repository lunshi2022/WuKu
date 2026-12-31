package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure invariants behind the MeloX-style lyric focus and KRC word lighting. */
class MeloXPlayerMotionTest {
    @Test
    fun lyricRevealStyleOnlyChoosesBetweenRealWordTimingAndWholeLine() {
        // Default style keeps the existing paths: KRC tokens → word lighting, LRC → sentence sweep.
        assertEquals(MeloXLineReveal.WORD_TOKENS, meloXLineReveal(lineReveal = false, hasWordTokens = true))
        assertEquals(MeloXLineReveal.SENTENCE_SWEEP, meloXLineReveal(lineReveal = false, hasWordTokens = false))
        // 「整行」 lights the whole current line at once for both KRC and LRC.
        assertEquals(MeloXLineReveal.WHOLE_LINE, meloXLineReveal(lineReveal = true, hasWordTokens = true))
        assertEquals(MeloXLineReveal.WHOLE_LINE, meloXLineReveal(lineReveal = true, hasWordTokens = false))
        assertEquals(MeloXLineReveal.WHOLE_LINE, meloXLineReveal(lyricAppearanceFor(AppleSettings(lyricMotionStyle = LyricMotionStyle.LINE)).lineReveal, true))
        assertEquals(MeloXLineReveal.WORD_TOKENS, meloXLineReveal(lyricAppearanceFor(AppleSettings()).lineReveal, true))
    }

    @Test
    fun activeLyricIsSharpAndOpaque() {
        val active = meloXLyricDepth(index = 4, activeIndex = 4)
        assertEquals(1f, active.alpha, 0.0001f)
        assertEquals(0f, active.blurDp, 0.0001f)
    }

    @Test
    fun distantLinesRecedeInBothLightAndFocus() {
        val previous1 = meloXLyricDepth(index = 3, activeIndex = 4)
        val previous2 = meloXLyricDepth(index = 2, activeIndex = 4)
        val previous3 = meloXLyricDepth(index = 1, activeIndex = 4)
        val next1 = meloXLyricDepth(index = 5, activeIndex = 4)
        val next2 = meloXLyricDepth(index = 6, activeIndex = 4)
        val next3 = meloXLyricDepth(index = 7, activeIndex = 4)
        assertTrue(previous1.alpha > previous2.alpha && previous2.alpha > previous3.alpha)
        assertTrue(next1.alpha > next2.alpha && next2.alpha > next3.alpha)
        assertTrue(previous1.blurDp < previous2.blurDp && previous2.blurDp < previous3.blurDp)
        assertTrue(next1.blurDp < next2.blurDp && next2.blurDp < next3.blurDp)
        // Upcoming words stay a touch brighter than already-sung echoes so the
        // eye can read ahead, as in MeloX's lyric page.
        assertTrue(next1.alpha > previous1.alpha)
    }

    @Test
    fun wordLightingIsDrivenOnlyByItsRealInterval() {
        assertEquals(0f, meloXWordFraction(nowMs = 999L, startMs = 1_000L, endMs = 1_600L), 0f)
        assertEquals(0.5f, meloXWordFraction(nowMs = 1_300L, startMs = 1_000L, endMs = 1_600L), 0.0001f)
        assertEquals(1f, meloXWordFraction(nowMs = 1_800L, startMs = 1_000L, endMs = 1_600L), 0f)
        assertEquals(0f, meloXWordFraction(nowMs = 999L, startMs = 1_000L, endMs = 1_000L), 0f)
        assertEquals(1f, meloXWordFraction(nowMs = 1_000L, startMs = 1_000L, endMs = 1_000L), 0f)
    }

    @Test
    fun browsingClearsDistanceBlurAndKeepsLinesReadable() {
        for (index in listOf(0, 2, 3, 5, 6, 9)) {
            val depth = meloXLyricDepth(index, activeIndex = 4, browsing = true)
            assertEquals(0f, depth.blurDp, 0.0001f)
            assertEquals(if (index == 4) 1f else 0.55f, depth.alpha, 0.0001f)
        }
        // Automatic following restores the distance blur.
        assertTrue(meloXLyricDepth(index = 5, activeIndex = 4, browsing = false).blurDp > 0f)
    }

    @Test
    fun graphemeSpansStayInsideTheRealWordInterval() {
        val spans = lyricGraphemeSpans(startMs = 1_000L, endMs = 1_400L, count = 4)
        assertEquals(4, spans.size)
        assertEquals(1_000L, spans.first().startMs)
        assertEquals(1_400L, spans.last().endMs)
        spans.zipWithNext().forEach { (a, b) -> assertEquals(a.endMs, b.startMs) }
        assertEquals(1_200L, spans[2].startMs)
        assertEquals(1_300L, spans[2].endMs)
        assertEquals(0.5f, meloXWordFraction(1_250L, spans[2].startMs, spans[2].endMs), 0.0001f)
        assertEquals(0f, meloXWordFraction(1_100L, spans[2].startMs, spans[2].endMs), 0f)
        assertEquals(1f, meloXWordFraction(1_350L, spans[2].startMs, spans[2].endMs), 0f)
    }

    @Test
    fun zeroDurationWordNeverFabricatesProgressiveTiming() {
        val spans = lyricGraphemeSpans(startMs = 2_000L, endMs = 2_000L, count = 3)
        assertTrue(spans.all { it.startMs == 2_000L && it.endMs == 2_000L })
        assertEquals(0f, meloXWordFraction(1_999L, spans[0].startMs, spans[0].endMs), 0f)
        assertEquals(1f, meloXWordFraction(2_000L, spans[0].startMs, spans[0].endMs), 0f)
        assertTrue(lyricGraphemeSpans(0L, 100L, 0).isEmpty())
    }

    @Test
    fun graphemesKeepClustersWhole() {
        assertEquals(listOf("h", "e", "l", "l", "o"), splitLyricGraphemes("hello"))
        assertEquals(listOf("小", "花", "妖"), splitLyricGraphemes("小花妖"))
        // Combining acute accent stays with its base letter.
        assertEquals(1, splitLyricGraphemes("e\u0301").size)
        // A surrogate-pair emoji is one user-perceived character.
        assertEquals(1, splitLyricGraphemes("\uD83D\uDE00").size)
        assertTrue(splitLyricGraphemes("").isEmpty())
    }

    @Test
    fun edgeFadeStopsStayOrderedAndReachTheControlShelf() {
        val noOverlap = meloXLyricFadeStops(viewportPx = 1000f, topFadePx = 30f, bottomInsetPx = 0f, bottomBandPx = 48f)
        assertTrue(noOverlap.topEnd > 0f && noOverlap.topEnd < noOverlap.bottomStart)
        assertEquals(1f, noOverlap.bottomEnd, 0.0001f)
        assertTrue(noOverlap.bottomStart < noOverlap.bottomEnd)

        // The lyric list is shifted up 42dp; the shelf overlaps 279dp of the page.
        val shelf = meloXLyricFadeStops(viewportPx = 1000f, topFadePx = 30f, bottomInsetPx = 237f, bottomBandPx = 48f)
        assertEquals(0.763f, shelf.bottomEnd, 0.0001f)
        assertTrue(shelf.topEnd < shelf.bottomStart && shelf.bottomStart < shelf.bottomEnd)

        val tiny = meloXLyricFadeStops(viewportPx = 0f, topFadePx = 30f, bottomInsetPx = 237f, bottomBandPx = 48f)
        assertEquals(0f, tiny.topEnd, 0f)
        assertEquals(1f, tiny.bottomStart, 0f)
        assertEquals(1f, tiny.bottomEnd, 0f)
    }

    @Test
    fun heroTitleStaysInkOnTheDockAndTurnsWhiteInThePlayerRoom() {
        // Docked mini card on the app theme: no white blend.
        assertEquals(0f, playerHeroTitleWhiteFraction(0f), 0f)
        // Fully open Now Playing: pure white type on the dark cover-hue room.
        assertEquals(1f, playerHeroTitleWhiteFraction(1f), 0f)
        // Nothing changes while the player chrome is still fully transparent.
        assertEquals(0f, playerHeroTitleWhiteFraction(PLAYER_CHROME_FADE_IN_START), 0f)
        // White only takes over once the dark room owns the screen.
        assertEquals(0f, playerHeroTitleWhiteFraction(0.12f), 0f)
        assertEquals(1f, playerHeroTitleWhiteFraction(0.26f), 0.0001f)
        // Monotonic through the fixed midpoint so the caption never flickers.
        var previous = -1f
        var progress = 0f
        while (progress <= 1f) {
            val value = playerHeroTitleWhiteFraction(progress)
            assertTrue(value >= previous)
            assertTrue(value in 0f..1f)
            previous = value
            progress += 0.01f
        }
    }
}
