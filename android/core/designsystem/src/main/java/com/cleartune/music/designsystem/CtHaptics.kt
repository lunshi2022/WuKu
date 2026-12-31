package com.cleartune.music.designsystem

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

enum class CtHapticProfile {
    /** Light iOS-like ticks; default for 无酷. */
    IosLike,

    /** Richer feedback for menu opening and confirmations. */
    Rich,

    /** No haptics. */
    Off,
}

/**
 * Small, throttled haptic vocabulary shared by controls. It never fakes a
 * state change; callers fire it only on real user actions or confirmed state
 * transitions. The Android view honours the system haptics setting.
 */
@Stable
class CtHaptics internal constructor(
    private val profile: CtHapticProfile,
    private val clock: () -> Long,
    private val performFeedback: (Int) -> Unit,
) {
    private var lastTickAt = Long.MIN_VALUE

    /** Opening a menu or popover; reserved for the richer profile. */
    fun tapOpen() {
        if (profile == CtHapticProfile.Rich) performFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    /** A long-press gesture has been recognised. */
    fun longPress() {
        if (profile == CtHapticProfile.Off) return
        performFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Crossing a tick / segment boundary. At most once per [TICK_GAP_MS]. */
    fun tick() {
        if (profile == CtHapticProfile.Off) return
        val now = clock()
        if (lastTickAt != Long.MIN_VALUE && now - lastTickAt < TICK_GAP_MS) return
        lastTickAt = now
        performFeedback(
            if (profile == CtHapticProfile.Rich) HapticFeedbackConstants.CLOCK_TICK
            else HapticFeedbackConstants.KEYBOARD_TAP,
        )
    }

    /** Confirming a selection, toggle or completed action. */
    fun confirm() {
        if (profile == CtHapticProfile.Off) return
        performFeedback(
            if (profile == CtHapticProfile.Rich) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP,
        )
    }

    companion object {
        const val TICK_GAP_MS = 24L
    }
}

@Composable
fun rememberCtHaptics(profile: CtHapticProfile = CtHapticProfile.IosLike): CtHaptics {
    val view: View = LocalView.current
    return remember(view, profile) {
        CtHaptics(
            profile = profile,
            clock = SystemClock::uptimeMillis,
            performFeedback = { constant -> view.performHapticFeedback(constant) },
        )
    }
}
