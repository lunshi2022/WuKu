package com.cleartune.music.apple

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pure timing rules for the cold-start brand overlay.
 *
 * The Android 12+ system splash paints only the flat brand colour (the system
 * icon is transparent in themes.xml), then hands off to this overlay on the
 * first Compose frame with the same palette. The overlay is a short,
 * interruptible visual layer: it never owns navigation, login/session
 * restoration or playback state.
 */
internal object BrandSplashPolicy {
    /** If the home is usable this soon after the first frame, skip the logo entirely. */
    const val FAST_PATH_MS = 180L

    const val LOGO_FADE_IN_MS = 260
    const val LOGO_HOLD_MS = 120

    /** Hard ceiling on waiting for real home readiness, so slow networks never pin the splash. */
    const val MAX_READY_WAIT_MS = 1000L

    const val EXIT_FADE_MS = 240

    const val LOGO_MIN_TOTAL_MS = LOGO_FADE_IN_MS + LOGO_HOLD_MS

    /**
     * Only a genuinely fresh launch shows the brand overlay; Activity
     * recreation and returning from the background never replay it. Reduced
     * motion (system animator scale 0) skips it so nothing animates.
     */
    fun shouldShow(freshLaunch: Boolean, animationsOn: Boolean): Boolean =
        freshLaunch && animationsOn

    /** Home became usable inside the probe window: reveal it without ever drawing the logo. */
    fun usesFastPath(readyAtMs: Long?): Boolean =
        readyAtMs != null && readyAtMs < FAST_PATH_MS

    /**
     * Elapsed time (ms since the first Compose frame) at which the exit fade
     * may start.
     *
     * - fast path: right when the home became usable (no logo to show);
     * - logo shown: waits for home readiness, at least for the logo's fade-in
     *   plus short hold, and never beyond [MAX_READY_WAIT_MS].
     */
    fun exitStartMs(readyAtMs: Long?, logoShown: Boolean): Long {
        if (!logoShown) return (readyAtMs ?: FAST_PATH_MS).coerceIn(0L, FAST_PATH_MS)
        if (readyAtMs == null) return MAX_READY_WAIT_MS
        return maxOf(readyAtMs, LOGO_MIN_TOTAL_MS.toLong()).coerceAtMost(MAX_READY_WAIT_MS)
    }
}

/**
 * Warm brand layer shown over the already-composed app on cold start.
 *
 * It shares [R.color.splash_background] and the warm wash colours with the
 * system splash and FluidBackdrop; the crisp foreground PNG is drawn at its
 * own size (no platform upscaling). Exits when the home feed settles
 * ([homeReady]) rather than after a fixed timer; while opaque it swallows
 * touches so the loading page behind cannot be poked, and once fading it
 * lets input through.
 */
@Composable
internal fun CtBrandSplash(
    homeReady: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val latestReady by rememberUpdatedState(homeReady)
    val latestOnFinished by rememberUpdatedState(onFinished)
    val reveal = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    var blocking by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val firstNs = withFrameNanos { it }
        fun elapsedMs(): Long = ((System.nanoTime() - firstNs) / 1_000_000L).coerceAtLeast(0L)

        // Probe the fast-path window on real frames so "ready before the logo"
        // is measured honestly rather than guessed from initial state.
        while (!latestReady && elapsedMs() < BrandSplashPolicy.FAST_PATH_MS) {
            withFrameNanos { }
        }
        val fastReadyAt = if (latestReady) elapsedMs() else null

        if (!BrandSplashPolicy.usesFastPath(fastReadyAt)) {
            // Logo path: reveal and wait for readiness concurrently.
            coroutineScope {
                launch {
                    reveal.animateTo(
                        1f,
                        tween(BrandSplashPolicy.LOGO_FADE_IN_MS, easing = FastOutSlowInEasing),
                    )
                }
                val remaining = BrandSplashPolicy.MAX_READY_WAIT_MS - elapsedMs()
                if (remaining > 0 && !latestReady) {
                    withTimeoutOrNull(remaining) {
                        snapshotFlow { latestReady }.first { it }
                    }
                }
            }
            val readyAt = if (latestReady) elapsedMs() else null
            val wait = BrandSplashPolicy.exitStartMs(readyAt, logoShown = true) - elapsedMs()
            if (wait > 0) delay(wait)
        } else {
            val wait = BrandSplashPolicy.exitStartMs(fastReadyAt, logoShown = false) - elapsedMs()
            if (wait > 0) delay(wait)
        }

        // Fading lets input through to the home underneath.
        blocking = false
        fade.animateTo(0f, tween(BrandSplashPolicy.EXIT_FADE_MS, easing = LinearOutSlowInEasing))
        latestOnFinished()
    }

    val splashBg = colorResource(R.color.splash_background)
    val washTop = colorResource(R.color.splash_wash_top)
    val washBottom = colorResource(R.color.splash_wash_bottom)
    val glow = colorResource(R.color.splash_glow)
    val ink = colorResource(R.color.splash_ink)
    val appName = stringResource(R.string.app_name)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .then(
                if (blocking) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .background(Brush.verticalGradient(listOf(washTop, splashBg, washBottom))),
        contentAlignment = Alignment.Center,
    ) {
        // Soft peach halo echoing the launcher icon's warm sun glow.
        Box(
            modifier = Modifier
                .size(280.dp)
                .graphicsLayer { alpha = reveal.value }
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            glow.copy(alpha = if (dark) 0.22f else 0.50f),
                            glow.copy(alpha = 0f),
                        ),
                    ),
                    shape = CircleShape,
                ),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = appName,
                modifier = Modifier
                    .size(200.dp)
                    .graphicsLayer {
                        val revealValue = reveal.value
                        alpha = revealValue
                        val scale = 0.92f + 0.08f * revealValue
                        scaleX = scale
                        scaleY = scale
                    },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = appName,
                color = ink.copy(alpha = 0.82f * reveal.value),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 4.sp,
                modifier = Modifier.offset(y = (-38).dp),
            )
        }
    }
}
