package com.cleartune.music.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 无酷 press glow: a soft radial light that appears where the finger
 * lands, chases the finger while held and fades out on release.
 *
 * The model is a plain volumetric light without a border: a 12-stop radial
 * brush following 0.85 * exp(-r^3 * 1.6) (r = distance / radius), painted in
 * [BlendMode.Plus] at 0.28 of its alpha so light surfaces never blow out to
 * white and ink on top stays readable. No shader is required, so the exact
 * same look renders on every API level and in static-rendering tests.
 */
@Immutable
data class CtGlowSpec(
    val color: Color = Color.White,
    val followResponse: Float = 0.32f,
    val followDamping: Float = 0.78f,
)

object CtGlowDefaults {
    /** Default light: white at low alpha; dark uses slightly less. */
    fun spec(dark: Boolean): CtGlowSpec =
        CtGlowSpec(color = Color.White.copy(alpha = if (dark) 0.22f else 0.30f))

    /** Radius grows with the element: short side * 1.2 + long side * 0.15, clamped 40..160dp. */
    fun radius(size: Size, density: Density): Float {
        val short = min(size.width, size.height)
        val long = max(size.width, size.height)
        val raw = short * 1.2f + long * 0.15f
        val low = with(density) { 40.dp.toPx() }
        val high = with(density) { 160.dp.toPx() }
        return raw.coerceIn(low, high)
    }
}

/**
 * Mutable light state shared by the surface being pressed. All animation work
 * is lazy: while idle no coroutine is running and no frame callbacks fire.
 */
@Stable
class CtGlowState internal constructor(initialSpec: CtGlowSpec, private val scope: kotlinx.coroutines.CoroutineScope) {
    var spec: CtGlowSpec by mutableStateOf(initialSpec)

    private val intensityAnim = Animatable(0f)
    private val radiusAnim = Animatable(0f)

    /** Current brightness 0..1. */
    val intensity: Float get() = intensityAnim.value

    /** Current light radius in pixels. */
    val radius: Float get() = radiusAnim.value

    /** Light centre in the coordinate space passed to the pointer handlers. */
    var center: Offset by mutableStateOf(Offset.Zero)
        private set

    /** True while the finger is down (the light should grow, not fade). */
    var held: Boolean = false
        private set

    private var target: Offset = Offset.Zero
    private val follow = CtFollow2D(initialSpec.followResponse, initialSpec.followDamping)
    private var followJob: Job? = null
    private var pressJob: Job? = null

    /** Finger moved: the light centre follows with a damped spring. */
    fun moveTo(p: Offset) {
        target = p
        if (held || intensityAnim.value > 0.001f) ensureFollowLoop()
    }

    /** Finger down: turn on and grow from 35% to full radius. */
    fun press(at: Offset, radius: Float, intensity: Float = 1f) {
        target = at
        if (intensityAnim.value <= 0.001f) {
            follow.snapTo(at)
            center = at
        }
        held = true
        ensureFollowLoop()
        pressJob?.cancel()
        pressJob = scope.launch {
            radiusAnim.snapTo(radius * 0.35f)
            coroutineScope {
                launch { radiusAnim.animateTo(radius, ctSpringSpec(0.6f, 1f)) }
                launch { intensityAnim.animateTo(intensity, ctSpringSpec(0.2f, 1f)) }
            }
        }
    }

    /** Finger up: fade the light out with a critically damped spring. */
    fun release() {
        held = false
        pressJob?.cancel()
        if (intensityAnim.value > 0.001f) ensureFollowLoop()
        pressJob = scope.launch { intensityAnim.animateTo(0f, ctSpringSpec(0.5f, 1f)) }
    }

    /** Immediate state jump for previews and tests. */
    internal fun snap(intensity: Float, radius: Float, center: Offset) {
        this.center = center
        target = center
        follow.snapTo(center)
        scope.launch {
            intensityAnim.snapTo(intensity)
            radiusAnim.snapTo(radius)
        }
    }

    private fun ensureFollowLoop() {
        if (followJob?.isActive == true) return
        followJob = scope.launch {
            var lastNanos = 0L
            var lastMs = 0L
            try {
                while (held || intensityAnim.value > 0.001f) {
                    val now = withFrameNanos { it }
                    val ms = now / 1_000_000L
                    val dt = if (lastNanos == 0L) 1f / 120f else ((now - lastNanos) / 1e9f).coerceIn(0f, 1f / 20f)
                    lastNanos = now
                    follow.response = spec.followResponse
                    follow.dampingRatio = spec.followDamping
                    center = follow.step(target, dt)
                    if ((center - target).getDistance() < 0.3f && follow.velocity.getDistance() < 5f) {
                        center = target
                        follow.snapTo(target)
                        if (!held && intensityAnim.value <= 0.001f) break
                    }
                    // Guard against a stale frame clock while the process is backgrounded.
                    if (ms - lastMs > 10_000L) break
                    lastMs = ms
                }
            } finally {
                if (!held && intensityAnim.value <= 0.001f) {
                    center = target
                    follow.snapTo(target)
                }
            }
        }
    }
}

@Composable
fun rememberCtGlowState(spec: CtGlowSpec = CtGlowDefaults.spec(false)): CtGlowState {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { CtGlowState(spec, scope) }
    state.spec = spec
    return state
}

/** Paints [state]'s light clipped to [shape]. */
fun Modifier.ctGlow(
    state: CtGlowState,
    shape: Shape,
    origin: () -> Offset = { Offset.Zero },
): Modifier = this.drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind {
        val a = state.intensity.coerceIn(0f, 1f)
        if (a <= 0.01f) return@onDrawBehind
        drawCtGlowBody(
            outline = outline,
            color = state.spec.color,
            alpha = state.spec.color.alpha * a,
            center = state.center - origin(),
            radius = state.radius.coerceAtLeast(1f),
        )
    }
}

private const val CtGlowStops = 12
private const val CtGlowStep = 0.16f
private const val CtGlowPlusWeight = 0.28f

/**
 * Additive soft light body. [alpha] is the light's own alpha (0..1); the
 * additive amount is scaled down by [CtGlowPlusWeight] so highlights stay
 * gentle on light surfaces.
 */
internal fun DrawScope.drawCtGlowBody(
    outline: Outline,
    color: Color,
    alpha: Float,
    center: Offset,
    radius: Float,
) {
    val a = (alpha * CtGlowPlusWeight).coerceIn(0f, 1f)
    if (a <= 1e-4f) return
    val stops = Array(CtGlowStops) { i ->
        val fraction = i / (CtGlowStops - 1).toFloat()
        val r = i * CtGlowStep
        val falloff = 0.85f * exp(-(r * r * r) * 1.6f)
        fraction to color.copy(alpha = if (i == CtGlowStops - 1) 0f else falloff)
    }
    val end = (CtGlowStops - 1) * CtGlowStep
    val brush = Brush.radialGradient(
        colorStops = stops,
        center = center,
        radius = radius * end,
    )
    drawOutline(outline, brush, alpha = a, blendMode = BlendMode.Plus)
}

/** Spring spec for an arbitrary response/damping pair with the shared tier helper. */
private fun ctSpringSpec(responseSeconds: Float, dampingRatio: Float): FiniteAnimationSpec<Float> =
    spring(
        dampingRatio = dampingRatio,
        stiffness = CtMotion.stiffnessFor(responseSeconds),
        visibilityThreshold = 0.5f,
    )
