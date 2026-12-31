package com.cleartune.music.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.pow

/** Whether local content-blur transitions are allowed (ties to liquid glass). */
val LocalCtBlurEnabled = compositionLocalOf { true }

private fun Modifier.ctBlurIf(enabled: Boolean, radius: Dp): Modifier =
    if (enabled && radius > 0.1.dp) this.blur(radius) else this

private const val CtBlurEnterResponse = 0.48f
private const val CtBlurExitResponse = 0.28f
private const val CtBlurHiddenScale = 0.86f
private const val CtBlurOutputMs = 330

private fun smoothStep01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * In-place content replace with a defocus morph: the outgoing slot fades and
 * blurs out over a 280ms critically damped spring, the incoming slot springs
 * in over 480ms while its blur dissolves as 1 - p^1.6. Alpha reaches full at
 * 86% of the spring, scale eases from 0.86 to 1, and p is left unclamped so
 * future bouncier presets can overshoot in scale without breaking the fade.
 * Streaming containers keep both slots mounted at full alpha; the outgoing
 * slot is retired after [CtBlurOutputMs]. Reduced motion snaps state; when
 * blur is disabled only alpha and scale animate.
 */
@Composable
fun CtBlurCrossfade(
    targetState: Any?,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 7.dp,
    contentAlignment: Alignment = Alignment.CenterStart,
    label: String = "ctBlurCrossfade",
    content: @Composable (Any?) -> Unit,
) {
    val motion = LocalCtMotionEnabled.current
    val blurEnabled = LocalCtBlurEnabled.current
    val enteredOnce = remember { mutableStateOf(false) }
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        contentAlignment = contentAlignment,
        transitionSpec = {
            if (!motion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // The container keeps both slots fully opaque for the lifetime of
                // the hand-off; each slot renders its own progress below.
                fadeIn(animationSpec = tween(1), initialAlpha = 1f) togetherWith
                    fadeOut(animationSpec = tween(CtBlurOutputMs), targetAlpha = 1f)
            }
        },
        label = label,
    ) { state ->
        val firstSlot = remember { !enteredOnce.value }
        val outgoing = state != targetState
        val progress = remember { Animatable(if (firstSlot || outgoing) 1f else 0f) }
        LaunchedEffect(state, targetState, motion) {
            enteredOnce.value = true
            val target = if (state == targetState) 1f else 0f
            if (!motion) {
                progress.snapTo(target)
            } else {
                progress.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 1f,
                        stiffness = CtMotion.stiffnessFor(
                            if (target > 0.5f) CtBlurEnterResponse else CtBlurExitResponse,
                        ),
                        visibilityThreshold = 0.002f,
                    ),
                )
            }
        }
        val p = progress.value
        val shown = p.coerceIn(0f, 1f)
        val alpha = smoothStep01(shown / 0.86f)
        val scale = CtBlurHiddenScale + (1f - CtBlurHiddenScale) * p
        val blurDp = if (!motion || !blurEnabled || alpha < 0.01f || p >= 0.997f) {
            0.dp
        } else {
            blurRadius * (1f - p.coerceAtLeast(0f).pow(1.6f))
        }
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .graphicsLayer {
                    this.alpha = alpha
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin.Center
                }
                .ctBlurIf(motion && blurEnabled, blurDp),
        ) {
            content(state)
        }
    }
}

@Composable
fun CtBlurText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 6.dp,
    maxLines: Int = 1,
    softWrap: Boolean = maxLines > 1,
) {
    CtBlurCrossfade(
        targetState = text,
        modifier = modifier,
        blurRadius = blurRadius,
        contentAlignment = Alignment.CenterStart,
        label = "ctBlurText",
    ) { state ->
        BasicText(
            text = state as String,
            style = style.copy(color = color),
            maxLines = maxLines,
            softWrap = softWrap,
        )
    }
}

enum class CtRoomAxis { Horizontal, Vertical }

/**
 * Inline content that makes room for itself before fading/scaling in and
 * releases the space on the way out. No blur: neighbours should not look
 * defocused while reflowing.
 */
@Composable
fun CtRoomVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    axis: CtRoomAxis = CtRoomAxis.Horizontal,
    content: @Composable () -> Unit,
) {
    val motion = LocalCtMotionEnabled.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (motion) {
            fadeIn(tween(160)) +
                scaleIn(tween(200), initialScale = 0.86f) +
                if (axis == CtRoomAxis.Horizontal) {
                    expandHorizontally(tween(200), expandFrom = Alignment.Start)
                } else {
                    expandVertically(tween(200), expandFrom = Alignment.Top)
                }
        } else {
            EnterTransition.None
        },
        exit = if (motion) {
            fadeOut(tween(120)) +
                scaleOut(tween(140), targetScale = 0.9f) +
                if (axis == CtRoomAxis.Horizontal) {
                    shrinkHorizontally(tween(160), shrinkTowards = Alignment.Start)
                } else {
                    shrinkVertically(tween(160), shrinkTowards = Alignment.Top)
                }
        } else {
            ExitTransition.None
        },
    ) {
        content()
    }
}

/**
 * Rolling digits: every changed character slides vertically (digits) or fades
 * (punctuation/letters), tabular figures keep the row width stable. Reduced
 * motion shows the final string immediately.
 */
@Composable
fun CtCounterText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val motion = LocalCtMotionEnabled.current
    if (!motion) {
        BasicText(
            text = text,
            style = (if (style.fontFeatureSettings.isNullOrBlank()) style.copy(fontFeatureSettings = "tnum") else style).copy(color = color),
            modifier = modifier,
            maxLines = 1,
            softWrap = false,
        )
        return
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { index, ch ->
            androidx.compose.runtime.key(index) {
                CtRollingChar(ch = ch, style = style, color = color)
            }
        }
    }
}

@Composable
private fun CtRollingChar(ch: Char, style: TextStyle, color: Color) {
    AnimatedContent(
        targetState = ch,
        modifier = Modifier.clipToBounds(),
        transitionSpec = {
            val bothDigits = initialState.isDigit() && targetState.isDigit()
            if (!bothDigits) {
                fadeIn(tween(160)) togetherWith fadeOut(tween(120))
            } else {
                val up = targetState > initialState
                (slideInVertically(tween(240)) { h -> if (up) h else -h } + fadeIn(tween(170))) togetherWith
                    (slideOutVertically(tween(200)) { h -> if (up) -h else h } + fadeOut(tween(140)))
            }
        },
        label = "ctRollingChar",
    ) { target ->
        BasicText(
            text = target.toString(),
            style = (if (style.fontFeatureSettings.isNullOrBlank()) style.copy(fontFeatureSettings = "tnum") else style).copy(color = color),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Responds once whenever [trigger] changes to a new non-null / non-false value:
 * quick squash, then a soft bounce back. The first composition never plays.
 */
@Composable
fun Modifier.ctBounce(
    trigger: Any?,
    depth: Float = 0.18f,
    enabled: Boolean = LocalCtMotionEnabled.current,
): Modifier {
    val scale = remember { Animatable(1f) }
    var observed by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger, enabled) {
        val previous = observed
        observed = trigger
        if (!enabled || trigger == null || trigger == false || trigger == previous) return@LaunchedEffect
        scale.animateTo(1f - depth.coerceIn(0f, 0.5f), tween(70))
        scale.animateTo(1f, CtMotion.Bounce)
    }
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Compact symbol-effect vocabulary. Discrete effects use [trigger]; continuous ones use [isActive]. */
sealed interface CtSymbolEffect {
    data class Bounce(val squash: Float = 0.88f, val peak: Float = 1.1f) : CtSymbolEffect
    data class Wiggle(val angle: Float = 12f) : CtSymbolEffect
    data class Pulse(val minAlpha: Float = 0.35f) : CtSymbolEffect
    data class Scale(val to: Float = 1.18f) : CtSymbolEffect
    data class Rotate(val clockwise: Boolean = true) : CtSymbolEffect
    data class Breathe(val pulse: Boolean = false) : CtSymbolEffect
}

/**
 * Applies a restrained symbol animation. Discrete effects fire when [trigger]
 * changes to a new non-null / non-false value (first composition excluded).
 * Continuous effects (Pulse / Breathe / Rotate / Scale) run while [isActive];
 * use them only for real ongoing state. Reduced motion turns a discrete effect
 * into a brief alpha dip and leaves continuous ones static.
 */
@Composable
fun Modifier.ctSymbolEffect(
    effect: CtSymbolEffect,
    trigger: Any? = null,
    isActive: Boolean = false,
    transformOrigin: TransformOrigin = TransformOrigin.Center,
): Modifier {
    val motion = LocalCtMotionEnabled.current
    val continuous = effect is CtSymbolEffect.Pulse ||
        effect is CtSymbolEffect.Breathe ||
        effect is CtSymbolEffect.Rotate ||
        (effect is CtSymbolEffect.Scale && isActive)

    // Discrete animation channels.
    val scale = remember { Animatable(1f) }
    val rotation = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    var observed by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger, motion, effect) {
        val previous = observed
        observed = trigger
        if (continuous || trigger == null || trigger == false || trigger == previous) return@LaunchedEffect
        if (!motion) {
            alpha.animateTo(0.45f, tween(110))
            alpha.animateTo(1f, tween(160))
            return@LaunchedEffect
        }
        when (effect) {
            is CtSymbolEffect.Bounce -> {
                scale.animateTo(effect.squash, tween(70))
                scale.animateTo(effect.peak, tween(140))
                scale.animateTo(1f, CtMotion.Bounce)
            }
            is CtSymbolEffect.Wiggle -> {
                rotation.animateTo(effect.angle, tween(90))
                rotation.animateTo(-effect.angle * 0.6f, tween(150))
                rotation.animateTo(effect.angle * 0.3f, tween(150))
                rotation.animateTo(0f, tween(120))
            }
            is CtSymbolEffect.Pulse -> {
                alpha.animateTo(effect.minAlpha, tween(160))
                alpha.animateTo(1f, tween(220))
            }
            is CtSymbolEffect.Scale -> {
                scale.animateTo(effect.to, tween(130))
                scale.animateTo(1f, CtMotion.Bounce)
            }
            is CtSymbolEffect.Rotate -> {
                rotation.animateTo(if (effect.clockwise) 360f else -360f, tween(420))
                rotation.snapTo(0f)
            }
            is CtSymbolEffect.Breathe -> Unit
        }
    }

    // Continuous channels (only created when a continuous effect is active).
    var liveScale = 1f
    var liveAlpha = 1f
    var liveRotation = 0f
    if (continuous && motion) {
        when (effect) {
            is CtSymbolEffect.Pulse -> {
                val transition = rememberInfiniteTransition(label = "ctSymbolPulse")
                val a by transition.animateFloat(
                    initialValue = 1f,
                    targetValue = effect.minAlpha,
                    animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
                    label = "ctPulseAlpha",
                )
                liveAlpha = if (isActive) a else 1f
            }
            is CtSymbolEffect.Breathe -> {
                val transition = rememberInfiniteTransition(label = "ctSymbolBreathe")
                val s by transition.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.08f,
                    animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
                    label = "ctBreatheScale",
                )
                val a by transition.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.55f,
                    animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
                    label = "ctBreatheAlpha",
                )
                liveScale = if (isActive) s else 1f
                liveAlpha = if (isActive && effect.pulse) a else 1f
            }
            is CtSymbolEffect.Rotate -> {
                val transition = rememberInfiniteTransition(label = "ctSymbolRotate")
                val r by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = if (effect.clockwise) 360f else -360f,
                    animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
                    label = "ctRotate",
                )
                liveRotation = if (isActive) r else 0f
            }
            is CtSymbolEffect.Scale -> {
                val s by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (isActive) effect.to else 1f,
                    animationSpec = CtMotion.Control,
                    label = "ctActiveScale",
                )
                liveScale = s
            }
            else -> Unit
        }
    }

    val combinedScale = scale.value * liveScale
    val combinedAlpha = alpha.value * liveAlpha
    val combinedRotation = rotation.value + liveRotation
    return this.graphicsLayer {
        this.transformOrigin = transformOrigin
        scaleX = combinedScale
        scaleY = combinedScale
        this.alpha = combinedAlpha.coerceIn(0f, 1f)
        rotationZ = combinedRotation
    }
}
