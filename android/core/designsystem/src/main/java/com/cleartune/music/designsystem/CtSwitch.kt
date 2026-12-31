package com.cleartune.music.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.channels.Channel

@Immutable
data class CtSwitchColors(
    val checkedTrack: Color,
    val uncheckedTrack: Color,
    val checkedThumb: Color,
    val uncheckedThumb: Color,
    val disabledAlpha: Float = 0.42f,
)

/**
 * Switch with drag-to-toggle, continuous track tint and a soft thumb stretch.
 *
 * A single frame-driven follower integrates the thumb position, its velocity
 * and the press inflation (a real follow spring, so the finger can change
 * target every frame without restarting an animation). The thumb stretches
 * along its direction of travel in proportion to velocity, inflates slightly
 * while held, and the track colour interpolates continuously with the thumb
 * position. Tapping toggles; dragging past the midpoint toggles, with rubber
 * band resistance past either end. The whole control stays a tap target even
 * when the caller also makes the parent row toggleable by passing
 * [onCheckedChange] = null.
 */
@Composable
fun CtSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    colors: CtSwitchColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    width: Dp = 64.dp,
    height: Dp = 28.dp,
    haptics: CtHaptics = rememberCtHaptics(),
    glowSpec: CtGlowSpec = CtGlowDefaults.spec(false),
) {
    val motionEnabled = LocalCtMotionEnabled.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    // iOS-like proportions: 64 x 28 track, 38 x 24 thumb, 2dp inset (22dp travel).
    val thumbBase = 38.dp
    val thumbHeight = 24.dp
    val pad = 2.dp
    val travelPx = with(density) { (width - pad * 2 - thumbBase).toPx().coerceAtLeast(1f) }
    val shape = RoundedCornerShape(50)

    val pos = remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val vel = remember { mutableFloatStateOf(0f) }
    val press = remember { mutableFloatStateOf(0f) }
    val pressVel = remember { mutableFloatStateOf(0f) }
    val held = remember { mutableStateOf(false) }
    val drag = remember { mutableStateOf<Float?>(null) }
    val dragStart = remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val pending = remember { mutableStateOf<Boolean?>(null) }
    val pendingFrames = remember { mutableIntStateOf(0) }
    val tickSide = remember { mutableStateOf<Boolean?>(null) }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val glow = rememberCtGlowState(glowSpec)

    val currentChecked = rememberUpdatedState(checked)
    val currentOnChange = rememberUpdatedState(onCheckedChange)
    val currentMotion = rememberUpdatedState(motionEnabled)
    val currentHaptics = rememberUpdatedState(haptics)

    LaunchedEffect(Unit) {
        val out = FloatArray(2)
        var posV = pos.floatValue
        var velV = 0f
        var pressV = press.floatValue
        var pressVelV = 0f

        fun resolveTarget(decrement: Boolean): Float {
            val d = drag.value
            if (held.value && d != null) {
                val raw = dragStart.floatValue + d
                val c = raw.coerceIn(0f, 1f)
                return c + ctRubberBand(raw - c, 1f, 0.12f)
            }
            if (held.value) return posV
            val p = pending.value
            if (p != null) {
                if (p == currentChecked.value) {
                    pending.value = null
                } else if (pendingFrames.intValue <= 0) {
                    pending.value = null
                } else {
                    if (decrement) pendingFrames.intValue -= 1
                    return if (p) 1f else 0f
                }
            }
            return if (currentChecked.value) 1f else 0f
        }

        var lastSide = posV > 0.5f
        var lastNanos = 0L
        while (true) {
            val t = resolveTarget(decrement = false)
            val pressing = held.value
            val pressTarget = if (pressing) 1f else 0f
            val dragging = held.value && drag.value != null
            val resting = pending.value == null && !dragging &&
                abs(posV - t) < 0.0005f && abs(velV) < 0.005f &&
                abs(pressV - pressTarget) < 0.001f && abs(pressVelV) < 0.01f
            if (resting) {
                if (posV != t || velV != 0f || pressV != pressTarget || pressVelV != 0f) {
                    posV = t
                    velV = 0f
                    pressV = pressTarget
                    pressVelV = 0f
                    pos.floatValue = t
                    vel.floatValue = 0f
                    press.floatValue = pressTarget
                }
                lastSide = posV > 0.5f
                lastNanos = 0L
                wake.receive()
                continue
            }
            if (!currentMotion.value) {
                lastNanos = 0L
                val snapped = resolveTarget(decrement = true)
                posV = snapped
                velV = 0f
                pressV = if (held.value) 1f else 0f
                pressVelV = 0f
                pos.floatValue = snapped
                vel.floatValue = 0f
                press.floatValue = pressV
                if (held.value && drag.value != null) {
                    val now = snapped > 0.5f
                    if (now != lastSide) {
                        lastSide = now
                        tickSide.value = now
                        currentHaptics.value.tick()
                    }
                } else {
                    lastSide = snapped > 0.5f
                }
                withFrameNanos { }
                continue
            }
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 1f / 120f else ((now - lastNanos) / 1e9f).coerceIn(0f, 1f / 20f)
            lastNanos = now
            // Re-read the live target after the frame; the finger may have moved.
            val liveTarget = resolveTarget(decrement = true)
            val liveDragging = held.value && drag.value != null
            ctSpringStep(
                posV, velV, liveTarget, dt,
                responseSeconds = if (liveDragging) 0.12f else 0.36f,
                dampingRatio = if (liveDragging) 1.0f else 0.68f,
                out = out,
            )
            posV = out[0]
            velV = out[1]
            ctSpringStep(
                pressV, pressVelV, if (held.value) 1f else 0f, dt,
                responseSeconds = 0.24f,
                dampingRatio = 0.70f,
                out = out,
            )
            pressV = out[0]
            pressVelV = out[1]
            pos.floatValue = posV
            vel.floatValue = velV
            press.floatValue = pressV.coerceAtLeast(0f)
            if (liveDragging) {
                val side = posV > 0.5f
                if (side != lastSide) {
                    lastSide = side
                    tickSide.value = side
                    currentHaptics.value.tick()
                }
            } else {
                lastSide = posV > 0.5f
            }
        }
    }

    val interactive = enabled && onCheckedChange != null
    Box(
        modifier = modifier
            .size(width, height)
            .graphicsLayer { alpha = if (enabled) 1f else colors.disabledAlpha }
            .pointerInput(interactive, travelPx, rtl) {
                if (!interactive) return@pointerInput
                val dirSign = if (rtl) -1f else 1f
                val slop = viewConfiguration.touchSlop
                val padX = ((48.dp.toPx() - size.width) / 2f).coerceAtLeast(0f)
                val padY = ((48.dp.toPx() - size.height) / 2f).coerceAtLeast(0f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    held.value = true
                    dragStart.floatValue = pos.floatValue
                    drag.value = null
                    tickSide.value = null
                    wake.trySend(Unit)
                    glow.press(
                        at = down.position,
                        radius = CtGlowDefaults.radius(Size(size.width.toFloat(), size.height.toFloat()), this),
                    )
                    var dx = 0f
                    var dy = 0f
                    var released = false
                    var dragged = false
                    var cancelled = false
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (c.isConsumed) {
                                cancelled = true
                                break
                            }
                            glow.moveTo(c.position)
                            val delta = c.positionChange()
                            dx += delta.x * dirSign
                            dy += delta.y
                            if (drag.value == null) {
                                if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                    cancelled = true
                                    break
                                }
                                if (abs(dx) > slop) {
                                    dx -= sign(dx) * slop
                                    drag.value = dx / travelPx
                                    dragged = true
                                    wake.trySend(Unit)
                                }
                            } else {
                                drag.value = dx / travelPx
                                wake.trySend(Unit)
                            }
                            if (drag.value != null) c.consume()
                            if (!c.pressed) {
                                val insideX = c.position.x in (-padX - slop)..(size.width + padX + slop)
                                val insideY = c.position.y in (-padY - slop)..(size.height + padY + slop)
                                if (dragged || (insideX && insideY)) {
                                    c.consume()
                                    released = true
                                } else {
                                    cancelled = true
                                }
                                break
                            }
                        }
                    } finally {
                        glow.release()
                        val releaseTarget: Boolean? = if (released && !cancelled) {
                            if (dragged) (dragStart.floatValue + dx / travelPx) > 0.5f
                            else !currentChecked.value
                        } else {
                            null
                        }
                        held.value = false
                        drag.value = null
                        wake.trySend(Unit)
                        if (releaseTarget != null) {
                            pending.value = releaseTarget
                            pendingFrames.intValue = 8
                            wake.trySend(Unit)
                            val active = currentChecked.value
                            if (!dragged) {
                                if (releaseTarget != active) currentHaptics.value.confirm()
                            } else if (tickSide.value != releaseTarget) {
                                currentHaptics.value.confirm()
                            }
                            if (releaseTarget != active) currentOnChange.value?.invoke(releaseTarget)
                        }
                    }
                }
            }
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                if (!enabled) {
                    disabled()
                } else if (onCheckedChange != null) {
                    onClick(label = if (checked) "关闭" else "开启") {
                        val next = !checked
                        pending.value = next
                        pendingFrames.intValue = 8
                        wake.trySend(Unit)
                        onCheckedChange(next)
                        haptics.confirm()
                        true
                    }
                }
            },
    ) {
        Canvas(Modifier.size(width, height)) {
            val trackH = size.height
            val p = pos.floatValue
            val pc = p.coerceIn(0f, 1f)
            val trackColor = lerp(colors.uncheckedTrack, colors.checkedTrack, pc)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            val baseW = thumbBase.toPx()
            val baseH = thumbHeight.toPx()
            val padPx = pad.toPx()
            val k = press.floatValue.coerceIn(0f, 1.2f).coerceAtMost(1f)
            // Velocity-based jelly: speed is expressed in thumb-widths per second.
            val speed = (vel.floatValue * travelPx) / baseW
            val s = ctJellyStretch(speed) * 0.6f
            val stretch = abs(s)
            val thumbW = baseW * (1f + 0.22f * k) * (1f + stretch)
            val thumbH = baseH * (1f + 0.34f * k) * ctJellyCrossScale(stretch)
            val centerX = if (rtl) {
                size.width - padPx - baseW / 2f - p * travelPx
            } else {
                padPx + baseW / 2f + p * travelPx
            }
            val thumbColor = lerp(colors.uncheckedThumb, colors.checkedThumb, pc)
            val top = (size.height - thumbH) / 2f
            // Soft contact drop under the thumb, deeper while lifted (pressed).
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.10f + 0.04f * k),
                topLeft = Offset(centerX - thumbW / 2f, top + 0.5.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(centerX - thumbW / 2f, top),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
            )
        }
        // Press glow overlays the track and thumb and is clipped to the switch capsule.
        Box(
            modifier = Modifier
                .matchParentSize()
                .ctGlow(glow, shape),
        )
    }
}
