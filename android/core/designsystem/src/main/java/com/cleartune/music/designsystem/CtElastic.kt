package com.cleartune.music.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Shared elastic math for finger-driven controls (segment thumb, switch,
 * sliders, sheets). These are the same physical rules used by the whole
 * 无酷 motion vocabulary, collected here so every control behaves
 * consistently and can be unit tested without a device.
 */

/**
 * Rubber-band resistance past a boundary: movement starts at nearly 1:1 and
 * asymptotically approaches [max] as the overshoot grows. [dimension] is the
 * natural span (for example the control's width).
 */
fun ctRubberBand(overshoot: Float, dimension: Float, max: Float): Float {
    if (max <= 0f || dimension <= 0f || overshoot == 0f) return 0f
    val f = (1f - 1f / (abs(overshoot) * 0.55f / dimension + 1f)) * dimension
    return sign(overshoot) * f / (1f + f / max)
}

/**
 * Advances a damped spring by [dtSeconds] using fixed 1/240s semi-implicit
 * Euler substeps. [responseSeconds] is the undamped period; damping ratio
 * below 1 overshoots. Writes value and velocity into [out] (2 elements).
 */
fun ctSpringStep(
    value: Float,
    velocity: Float,
    target: Float,
    dtSeconds: Float,
    responseSeconds: Float,
    dampingRatio: Float,
    out: FloatArray,
) {
    val omega = (2f * PI.toFloat()) / responseSeconds.coerceAtLeast(0.01f)
    val dt = dtSeconds.coerceAtLeast(0f)
    val steps = (dt / (1f / 240f)).toInt().coerceAtLeast(1)
    val h = dt / steps
    var x = value
    var v = velocity
    repeat(steps) {
        val a = (target - x) * (omega * omega) - v * (2f * dampingRatio * omega)
        v += a * h
        x += v * h
    }
    out[0] = x
    out[1] = v
}

/**
 * Jelly stretch from velocity measured in thumb-widths per second: faster
 * travel stretches the shape along its direction of motion, clamped so a
 * fling never becomes a streak.
 */
fun ctJellyStretch(velocityInThumbWidthsPerSecond: Float): Float =
    (velocityInThumbWidthsPerSecond * 0.045f).coerceIn(-0.10f, 0.16f)

/** Counter-scale perpendicular to the jelly stretch so the area stays stable. */
fun ctJellyCrossScale(stretch: Float): Float = 1f / (1f + stretch * 0.6f)

/** Two-dimensional follow spring used by glowing/pressed surfaces. */
internal class CtFollow2D(var response: Float, var dampingRatio: Float) {
    var value: Offset = Offset.Zero
        private set
    var velocity: Offset = Offset.Zero
        private set

    fun snapTo(target: Offset) {
        value = target
        velocity = Offset.Zero
    }

    fun step(target: Offset, dtSeconds: Float): Offset {
        val omega = (2f * PI.toFloat()) / response.coerceAtLeast(0.01f)
        val dt = dtSeconds.coerceAtLeast(0f)
        val steps = (dt / (1f / 240f)).toInt().coerceAtLeast(1)
        val h = dt / steps
        var x = value.x
        var y = value.y
        var vx = velocity.x
        var vy = velocity.y
        repeat(steps) {
            val ax = (target.x - x) * (omega * omega) - vx * (2f * dampingRatio * omega)
            val ay = (target.y - y) * (omega * omega) - vy * (2f * dampingRatio * omega)
            vx += ax * h
            vy += ay * h
            x += vx * h
            y += vy * h
        }
        value = Offset(x, y)
        velocity = Offset(vx, vy)
        return value
    }
}

/**
 * Press deformation: the element shrinks slightly toward [scale] and leans up
 * to [follow] toward the finger while pressed, then springs back on release
 * ([CtMotionTier.PressDown] / [CtMotionTier.PressRelease]). It never consumes
 * pointer events, so it can wrap any clickable surface. Reduced motion leaves
 * the element untouched.
 */
@Composable
fun Modifier.ctPressDeform(
    scale: Float = 0.96f,
    follow: Dp = 3.dp,
): Modifier {
    val motion = LocalCtMotionEnabled.current
    var pressed by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val amount by animateFloatAsState(
        targetValue = if (pressed && motion) 1f else 0f,
        animationSpec = if (pressed) CtMotion.PressDown else CtMotion.PressRelease,
        label = "ctPressDeform",
    )
    return this
        .pointerInput(motion) {
            if (!motion) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                pressed = true
                finger = down.position
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        finger = change.position
                        if (!change.pressed || change.isConsumed) break
                    }
                } finally {
                    pressed = false
                }
            }
        }
        .graphicsLayer {
            val a = amount.coerceIn(0f, 1f)
            if (a <= 0.001f) {
                scaleX = 1f
                scaleY = 1f
                translationX = 0f
                translationY = 0f
                return@graphicsLayer
            }
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val k = 1f - (1f - scale.coerceIn(0.8f, 1f)) * a
            // Normalised finger offset saturates softly at the edges (tanh), so the
            // element leans at most [follow] toward the finger.
            val nx = ((finger.x - w / 2f) / (w / 2f)).coerceIn(-1f, 1f)
            val ny = ((finger.y - h / 2f) / (h / 2f)).coerceIn(-1f, 1f)
            val followPx = follow.toPx()
            val shiftX = followPx * tanh(nx) * a
            val shiftY = followPx * tanh(ny) * a
            translationX = shiftX
            translationY = shiftY
            scaleX = k * (1f + abs(shiftX) / w * 0.6f)
            scaleY = k * (1f + abs(shiftY) / h * 0.6f)
        }
}
