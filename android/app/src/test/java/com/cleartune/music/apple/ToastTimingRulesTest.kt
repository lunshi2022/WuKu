package com.cleartune.music.apple

import com.cleartune.music.apple.AppleToast
import org.junit.Assert.assertEquals
import org.junit.Test

class ToastTimingRulesTest {
    private val toast = AppleToast(
        id = 1L,
        title = "已同步到酷狗「我喜欢」",
        actionLabel = "撤销",
        durationMillis = 5000L,
        createdAtMs = 10_000L,
    )

    @Test
    fun firstDisplayAlwaysGetsTheFullDuration() {
        assertEquals(5000L, remainingToastMillis(toast, nowElapsedMs = 18_000L, firstShow = true))
    }

    @Test
    fun rebuiltBridgeResumesTheRemainingTime() {
        assertEquals(3000L, remainingToastMillis(toast, nowElapsedMs = 12_000L, firstShow = false))
    }

    @Test
    fun expiredToastIsReportedAsFinished() {
        assertEquals(0L, remainingToastMillis(toast, nowElapsedMs = 15_000L, firstShow = false))
        assertEquals(0L, remainingToastMillis(toast, nowElapsedMs = 40_000L, firstShow = false))
    }

    @Test
    fun toastWithoutCreationStampFallsBackToFullDuration() {
        val legacy = toast.copy(createdAtMs = 0L)
        assertEquals(5000L, remainingToastMillis(legacy, nowElapsedMs = 40_000L, firstShow = false))
    }
}
