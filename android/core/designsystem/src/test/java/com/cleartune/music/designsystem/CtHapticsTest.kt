package com.cleartune.music.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CtHapticsTest {
    private class Recorder : (Int) -> Unit {
        val calls = mutableListOf<Int>()
        override fun invoke(value: Int) {
            calls += value
        }
    }

    @Test
    fun offProfileNeverFires() {
        val recorder = Recorder()
        val haptics = CtHaptics(CtHapticProfile.Off, clock = { 0L }, performFeedback = recorder)
        haptics.tapOpen()
        haptics.longPress()
        haptics.tick()
        haptics.confirm()
        assertTrue(recorder.calls.isEmpty())
    }

    @Test
    fun ticksAreThrottledToTheGap() {
        val recorder = Recorder()
        var now = 1_000L
        val haptics = CtHaptics(CtHapticProfile.IosLike, clock = { now }, performFeedback = recorder)
        haptics.tick()
        now += 10L
        haptics.tick()
        now += CtHaptics.TICK_GAP_MS
        haptics.tick()
        assertEquals(2, recorder.calls.size)
    }

    @Test
    fun richProfileUsesOpenFeedbackAndIosLikeDoesNot() {
        val ios = Recorder()
        CtHaptics(CtHapticProfile.IosLike, clock = { 0L }, performFeedback = ios).tapOpen()
        assertTrue(ios.calls.isEmpty())
        val rich = Recorder()
        CtHaptics(CtHapticProfile.Rich, clock = { 0L }, performFeedback = rich).tapOpen()
        assertEquals(1, rich.calls.size)
    }

    @Test
    fun confirmAndLongPressFireOncePerCall() {
        val recorder = Recorder()
        val haptics = CtHaptics(CtHapticProfile.IosLike, clock = { 0L }, performFeedback = recorder)
        haptics.confirm()
        haptics.longPress()
        assertEquals(2, recorder.calls.size)
    }
}
