package com.cleartune.music.apple

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/** Pure rules shared by Compose surfaces and JVM unit tests. */
internal object MotionPolicy {
    /**
     * Decorative motion needs both the in-app 动态氛围 preference and a
     * non-zero system animator duration scale. Android's accessibility
     * "Remove animations" (and Developer options' animation scale 0x) set that
     * scale to zero, independently of our saved preference.
     */
    fun isMotionEnabled(liveMotion: Boolean, systemAnimatorScale: Float): Boolean =
        liveMotion && systemAnimatorScale > 0f

    /**
     * Ambient motion follows the play/pause control, not an optimistic attempt.
     * Buffering, errors and a pending failure alert all keep it stopped, so a
     * rejected stream never starts the background moving.
     */
    fun isPlaybackMotionActive(motionEnabled: Boolean, playback: PlaybackUi): Boolean =
        motionEnabled &&
            playback.isPlaying &&
            !playback.isBuffering &&
            playback.error == null &&
            playback.alert == null
}

/**
 * Time playback must stay healthy before decorative motion starts. A failed
 * prepare can report playing for a single transient frame; requiring a short
 * stable window keeps that attempt from visibly moving the atmosphere.
 */
internal const val PLAYBACK_MOTION_SETTLE_MS = 400L

@Composable
internal fun rememberPlaybackMotionActive(motionEnabled: Boolean, playback: PlaybackUi): Boolean {
    val healthy = MotionPolicy.isPlaybackMotionActive(motionEnabled, playback)
    val songId = playback.currentSong?.id
    val active by produceState(initialValue = false, healthy, songId) {
        if (!healthy) {
            value = false
            return@produceState
        }
        delay(PLAYBACK_MOTION_SETTLE_MS)
        value = true
    }
    return active
}

/**
 * Short, restrained content swap shared by top-level tabs and in-page
 * category filters: the outgoing content fades out over 90ms while the
 * incoming content fades in over 160ms with a ~3% horizontal drift. Reduced
 * motion swaps instantly instead of blending two pages.
 */
internal fun shortContentSwap(animationsOn: Boolean): ContentTransform =
    if (animationsOn) {
        (fadeIn(tween(durationMillis = 160)) +
            slideInHorizontally(tween(durationMillis = 180)) { width -> width / 32 }) togetherWith
            fadeOut(tween(durationMillis = 90))
    } else {
        EnterTransition.None togetherWith ExitTransition.None
    }

/** Observed system animator duration scale; zero means animations are removed. */
internal val LocalSystemAnimationScale = compositionLocalOf { 1f }

internal fun readSystemAnimationScale(context: Context): Float {
    val setting = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    if (setting <= 0f) return 0f
    // ValueAnimator.areAnimatorsEnabled() mirrors the platform's final scale,
    // including accessibility services that request no motion themselves.
    val animatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    return if (animatorsEnabled) setting else 0f
}

@Composable
internal fun rememberSystemAnimationScale(): Float {
    val context = LocalContext.current.applicationContext
    var scale by remember(context) { mutableFloatStateOf(readSystemAnimationScale(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scale = readSystemAnimationScale(context)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }.isSuccess
        // The setting can change while our process is stopped; refresh once
        // when this effect enters composition as well as on each change.
        scale = readSystemAnimationScale(context)
        onDispose {
            if (registered) runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return scale
}
