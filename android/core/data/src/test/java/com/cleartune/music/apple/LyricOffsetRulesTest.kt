package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricOffsetRulesTest {
    @Test
    fun normalizesToHalfSecondStepsWithinRange() {
        assertEquals(0L, normalizeLyricOffsetMs(0L))
        assertEquals(500L, normalizeLyricOffsetMs(499L))
        assertEquals(-500L, normalizeLyricOffsetMs(-499L))
        assertEquals(500L, normalizeLyricOffsetMs(700L))
        assertEquals(-500L, normalizeLyricOffsetMs(-700L))
        assertEquals(1000L, normalizeLyricOffsetMs(4000L))
        assertEquals(-1000L, normalizeLyricOffsetMs(-4000L))
    }

    @Test
    fun positiveOffsetDelaysLyricClockAndUndoesOnSeek() {
        // 10.0 s of audio with +0.5 s offset looks up lyrics at 9.5 s.
        assertEquals(9_500L, lyricDisplayPositionMs(10_000L, 500L))
        assertEquals(10_500L, lyricDisplayPositionMs(10_000L, -500L))
        assertEquals(0L, lyricDisplayPositionMs(200L, 500L))
        // Clicking a line at 9.5 s seeks the real audio to 10.0 s.
        assertEquals(10_000L, lyricSeekTargetMs(9_500L, 500L))
        assertEquals(0L, lyricSeekTargetMs(100L, -500L))
    }

    @Test
    fun formatsSignedOffsetForDisplay() {
        assertEquals("0.0s", formatLyricOffsetMs(0L))
        assertEquals("+0.5s", formatLyricOffsetMs(500L))
        assertEquals("-0.5s", formatLyricOffsetMs(-500L))
        assertEquals("+1.0s", formatLyricOffsetMs(1000L))
    }
}
