package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerRulesTest {
    @Test
    fun minuteModesHaveFixedRealDurations() {
        assertEquals(15L * 60_000L, sleepTimerDurationMs(SleepTimerMode.MIN_15))
        assertEquals(30L * 60_000L, sleepTimerDurationMs(SleepTimerMode.MIN_30))
        assertEquals(60L * 60_000L, sleepTimerDurationMs(SleepTimerMode.MIN_60))
        assertEquals(0L, sleepTimerDurationMs(SleepTimerMode.OFF))
        assertEquals(0L, sleepTimerDurationMs(SleepTimerMode.END_OF_TRACK))
    }

    @Test
    fun remainingTimeRoundsUpAndNeverGoesNegative() {
        assertEquals("0:00", formatSleepTimerRemaining(0L))
        assertEquals("0:00", formatSleepTimerRemaining(-5_000L))
        assertEquals("0:01", formatSleepTimerRemaining(1L))
        assertEquals("0:01", formatSleepTimerRemaining(1_000L))
        assertEquals("0:02", formatSleepTimerRemaining(1_001L))
        assertEquals("15:00", formatSleepTimerRemaining(15L * 60_000L))
        assertEquals("14:59", formatSleepTimerRemaining(15L * 60_000L - 1_000L))
        assertEquals("59:59", formatSleepTimerRemaining(3_599_000L))
        assertEquals("60:00", formatSleepTimerRemaining(60L * 60_000L))
    }

    @Test
    fun statusLabelIsNullOnlyWhenOff() {
        assertNull(sleepTimerStatusLabel(SleepTimerMode.OFF, 0L))
        assertEquals("播完本曲后暂停", sleepTimerStatusLabel(SleepTimerMode.END_OF_TRACK, 0L))
        assertEquals("剩余 9:59", sleepTimerStatusLabel(SleepTimerMode.MIN_15, 599_000L))
        assertEquals("剩余 30:00", sleepTimerStatusLabel(SleepTimerMode.MIN_30, 30L * 60_000L))
        assertFalse(SleepTimerUi().active)
        assertTrue(SleepTimerUi(mode = SleepTimerMode.MIN_15, remainingMs = 10_000L).active)
        assertTrue(SleepTimerUi(mode = SleepTimerMode.END_OF_TRACK).active)
    }

    @Test
    fun endOfTrackCompletesOnlyWhenMedia3PausedAtTheEndOfTheItem() {
        assertTrue(sleepTimerEndOfTrackCompleted(SleepTimerMode.END_OF_TRACK, pausedAtEndOfItem = true))
        // A manual pause (user request, focus loss, noisy route) never completes the timer.
        assertFalse(sleepTimerEndOfTrackCompleted(SleepTimerMode.END_OF_TRACK, pausedAtEndOfItem = false))
        // Minute modes ignore the end-of-item reason; they expire on the wall clock only.
        assertFalse(sleepTimerEndOfTrackCompleted(SleepTimerMode.MIN_15, pausedAtEndOfItem = true))
        assertFalse(sleepTimerEndOfTrackCompleted(SleepTimerMode.OFF, pausedAtEndOfItem = true))
    }

    @Test
    fun onlyEndOfTrackArmsTheRealPauseAtEndFlag() {
        assertTrue(sleepTimerArmsPauseAtEnd(SleepTimerMode.END_OF_TRACK))
        assertFalse(sleepTimerArmsPauseAtEnd(SleepTimerMode.OFF))
        assertFalse(sleepTimerArmsPauseAtEnd(SleepTimerMode.MIN_15))
        assertFalse(sleepTimerArmsPauseAtEnd(SleepTimerMode.MIN_30))
        assertFalse(sleepTimerArmsPauseAtEnd(SleepTimerMode.MIN_60))
    }

    @Test
    fun buttonDescriptionReportsTheRealTimerState() {
        assertEquals("睡眠定时器", sleepTimerButtonDescription(SleepTimerUi()))
        assertEquals("睡眠定时器 · 播完本曲后暂停", sleepTimerButtonDescription(SleepTimerUi(mode = SleepTimerMode.END_OF_TRACK)))
        assertEquals(
            "睡眠定时器 · 剩余 1:00",
            sleepTimerButtonDescription(SleepTimerUi(mode = SleepTimerMode.MIN_60, remainingMs = 59_500L)),
        )
    }
}
