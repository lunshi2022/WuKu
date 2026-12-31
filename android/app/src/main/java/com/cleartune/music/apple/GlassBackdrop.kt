package com.cleartune.music.apple

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Extra bottom content padding for scrollable pages whose rows pass under the
 * floating mini player and dock. Supplied from the measured overlay height.
 */
val LocalGlassBottomInset = compositionLocalOf { 0.dp }

/**
 * API-level policy kept pure for the existing JVM compatibility test. Current
 * dock/mini/player surfaces use LiquidBackdrop; this is not a second glass UI.
 */
internal object GlassPolicy {
    const val REALTIME_BLUR_MIN_API = 31

    fun realtimeBlurEnabled(enabled: Boolean, sdkInt: Int): Boolean =
        enabled && sdkInt >= REALTIME_BLUR_MIN_API
}
