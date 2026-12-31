package com.cleartune.music.apple

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A cover-derived, deliberately low-resolution atmosphere.
 *
 * The cover is softened once on an IO thread into a tiny bitmap instead of
 * blurring a full-screen layer every frame. That keeps the moving backdrop
 * affordable on Android 8+ (the app's minSdk is 26), where RenderEffect is not
 * available, and mirrors the "soften first, move transforms only" approach
 * validated by the reference projects we studied.
 */
private object AmbientArtLoader {
    private val cache = LruCache<String, ImageBitmap>(24)

    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(context: Context, url: String): ImageBitmap? {
        if (url.isBlank()) return null
        cached(url)?.let { return it }
        val source = loadSoftwareArtwork(context, url, 160) ?: return null
        val softened = withContext(Dispatchers.Default) { runCatching { soften(source) }.getOrNull() } ?: return null
        cache.put(url, softened)
        return softened
    }

    private fun soften(original: Bitmap): ImageBitmap {
        val longest = maxOf(original.width, original.height).coerceAtLeast(1)
        val scale = 128f / longest
        val width = (original.width * scale).roundToInt().coerceAtLeast(24)
        val height = (original.height * scale).roundToInt().coerceAtLeast(24)
        val softened = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            maskFilter = BlurMaskFilter(maxOf(width, height) * 0.065f, BlurMaskFilter.Blur.NORMAL)
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.26f) })
        }
        // Overscan so the blur never leaves a transparent rim inside the crop.
        val pad = maxOf(width, height) * 0.2f
        Canvas(softened).drawBitmap(
            original,
            Rect(0, 0, original.width, original.height),
            RectF(-pad, -pad, width + pad, height + pad),
            paint,
        )
        return softened.asImageBitmap()
    }
}

/**
 * Full-canvas atmosphere used by every page.
 *
 * Static mode is one soft cover wash. With [motion] enabled, three copies of
 * that already-softened bitmap orbit at 120 s / 90 s / 70 s while two tinted
 * light pools breathe slowly. Only graphics transforms change per frame; the
 * frame clock is sampled at about 24 fps, never tied to playback position.
 *
 * [playing] gates the frame clock only: pausing freezes the atmosphere where
 * it is, resuming continues from the same phase. With [motion] off it stays
 * on the static single-cover fallback.
 */
@Composable
fun FluidBackdrop(
    url: String,
    colors: AppleColors,
    modifier: Modifier = Modifier,
    vivid: Boolean = false,
    motion: Boolean = false,
    crossfade: Boolean = false,
    playing: Boolean = true,
    intensity: Float = 1f,
) {
    val motionScale = intensity.coerceIn(AMBIENT_INTENSITY_MIN, AMBIENT_INTENSITY_MAX)
    // [crossfade] is opt-in and only used by the full player. Without it the
    // shared root/home path keeps its original switch-on-load behaviour.
    val context = LocalContext.current
    val keepPrevious = crossfade && motion
    var bitmap by remember { mutableStateOf<ImageBitmap?>(if (crossfade) null else AmbientArtLoader.cached(url)) }
    var outgoing by remember { mutableStateOf<ImageBitmap?>(null) }
    val incomingAlpha = remember { Animatable(1f) }
    LaunchedEffect(url, keepPrevious, context) {
        val next = if (url.isBlank()) null else AmbientArtLoader.cached(url) ?: AmbientArtLoader.load(context, url)
        if (!keepPrevious) {
            outgoing = null
            incomingAlpha.snapTo(1f)
            bitmap = next
            return@LaunchedEffect
        }
        if (next === bitmap) {
            outgoing = null
            incomingAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        // Keep the old softened cover underneath while the incoming one
        // fades in. A quick track change cancels the previous tween and uses
        // whatever is currently displayed as the outgoing layer.
        outgoing = bitmap
        bitmap = next
        incomingAlpha.snapTo(0f)
        incomingAlpha.animateTo(1f, tween(durationMillis = 460))
        outgoing = null
    }

    var phaseSeconds by remember(url) { mutableFloatStateOf(0f) }
    val art: ImageBitmap? = bitmap
    val leaving: ImageBitmap? = outgoing?.takeIf { keepPrevious && it !== art }
    LaunchedEffect(url, motion, playing, art) {
        if (!motion || art == null) {
            phaseSeconds = 0f
            return@LaunchedEffect
        }
        if (!playing) return@LaunchedEffect
        val base = phaseSeconds
        var lastUpdate = 0L
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                if (now - lastUpdate >= 42_000_000L) {
                    phaseSeconds = base + ((now - start) / 1_000_000_000.0).toFloat()
                    lastUpdate = now
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.washTop, colors.washMid, colors.washBottom)))) {
        val fade = incomingAlpha.value
        if (leaving != null) {
            CoverAtmosphere(
                art = leaving,
                colors = colors,
                vivid = vivid,
                motion = motion,
                phaseSeconds = phaseSeconds,
                layerAlpha = 1f - fade,
                intensity = motionScale,
            )
        }
        if (art != null) {
            CoverAtmosphere(
                art = art,
                colors = colors,
                vivid = vivid,
                motion = motion,
                phaseSeconds = phaseSeconds,
                layerAlpha = if (leaving != null) fade else 1f,
                intensity = motionScale,
            )
        }

        Box(
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 135.dp, y = (-120).dp).size(330.dp).clip(CircleShape)
                .graphicsLayer {
                    val drift = if (motion) sin(phaseSeconds * TWO_PI / 19f) * motionScale else 0f
                    translationX = 26.dp.toPx() * drift
                    translationY = if (motion) 18.dp.toPx() * motionScale * sin(phaseSeconds * TWO_PI / 23f) else 0f
                    val pulse = 1f + 0.08f * drift
                    scaleX = pulse
                    scaleY = pulse
                }
                .background(Brush.radialGradient(listOf(colors.ambientGlow.copy(alpha = if (colors.dark) 0.34f else 0.45f), Color.Transparent))),
        )
        Box(
            modifier = Modifier.align(Alignment.BottomStart).offset(x = (-130).dp, y = 90.dp).size(360.dp).clip(CircleShape)
                .graphicsLayer {
                    val drift = if (motion) cos(phaseSeconds * TWO_PI / 23f) * motionScale else 0f
                    translationX = 22.dp.toPx() * drift
                    translationY = if (motion) 28.dp.toPx() * motionScale * sin(phaseSeconds * TWO_PI / 17f + 0.8f) else 0f
                    val pulse = 1f + 0.07f * drift
                    scaleX = pulse
                    scaleY = pulse
                }
                .background(Brush.radialGradient(listOf(colors.accent.copy(alpha = if (colors.dark) 0.24f else 0.20f), Color.Transparent))),
        )
        Box(
            modifier = Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(
                        colors.washTop.copy(alpha = if (vivid) { if (colors.dark) 0.32f else 0.48f } else if (colors.dark) 0.26f else 0.58f),
                        colors.washMid.copy(alpha = if (vivid) { if (colors.dark) 0.52f else 0.56f } else { if (colors.dark) 0.55f else 0.62f }),
                        colors.washBottom.copy(alpha = if (vivid) { if (colors.dark) 0.86f else 0.80f } else { if (colors.dark) 0.88f else 0.86f }),
                    ),
                ),
            ),
        )
    }
}

/** The soft cover wash itself, split out so an outgoing cover can fade underneath. */
@Composable
private fun CoverAtmosphere(
    art: ImageBitmap,
    colors: AppleColors,
    vivid: Boolean,
    motion: Boolean,
    phaseSeconds: Float,
    layerAlpha: Float,
    intensity: Float,
) {
    val baseAlpha = when {
        vivid && colors.dark -> 0.56f
        vivid -> 0.52f
        colors.dark -> 0.44f
        else -> 0.38f
    } * layerAlpha.coerceIn(0f, 1f)
    if (motion) {
        // A square, centred canvas larger than the viewport keeps every
        // rotating layer opaque all the way to the corners, including on
        // tall phones. Its diagonal is deliberately wider than the screen.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val side = maxOf(maxWidth, maxHeight) * 1.06f
            val scale = intensity.coerceIn(AMBIENT_INTENSITY_MIN, AMBIENT_INTENSITY_MAX)
            // Far layer: slowest drift, largest.
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).requiredSize(side).graphicsLayer {
                    val drift = sin(phaseSeconds * TWO_PI / 31f)
                    scaleX = 1.10f + 0.035f * scale * sin(phaseSeconds * TWO_PI / 23f)
                    scaleY = scaleX
                    rotationZ = phaseSeconds * 5.142857f * scale
                    translationX = size.width * 0.035f * scale * drift
                    translationY = size.height * 0.025f * scale * cos(phaseSeconds * TWO_PI / 27f)
                    alpha = baseAlpha * 0.24f
                },
            )
            // Middle layer: counter-rotating, carries most of the visible colour flow.
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).requiredSize(side).graphicsLayer {
                    scaleX = 1.04f + 0.028f * scale * sin(phaseSeconds * TWO_PI / 19f)
                    scaleY = scaleX
                    rotationZ = -phaseSeconds * 4.0f * scale
                    translationX = size.width * 0.045f * scale * sin(phaseSeconds * TWO_PI / 24f + 1.3f)
                    translationY = size.height * 0.04f * scale * cos(phaseSeconds * TWO_PI / 17f + 0.4f)
                    alpha = baseAlpha * 0.32f
                },
            )
            // Near layer: the recognisable cover wash, breathing gently.
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).requiredSize(side).graphicsLayer {
                    val breathe = sin(phaseSeconds * TWO_PI / 19f)
                    scaleX = 1.0f + 0.025f * scale * breathe
                    scaleY = scaleX
                    rotationZ = phaseSeconds * 3.0f * scale
                    translationY = -52f + 18f * scale * sin(phaseSeconds * TWO_PI / 23f + 0.7f)
                    alpha = baseAlpha * 0.78f
                },
            )
        }
    } else {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.38f
                scaleY = 1.38f
                translationY = -90f
                alpha = baseAlpha
            },
        )
    }
}

private const val TWO_PI = 6.2831855f

/**
 * The same full-canvas warm wash the root paints, for full-screen layers that
 * must stay opaque (settings, "我的" and its sub-pages). Uses identical inputs
 * so the cover-derived atmosphere never changes tone between pages.
 */
@Composable
internal fun CtFluidBackdrop(state: AppleUiState, modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    val motionEnabled = MotionPolicy.isMotionEnabled(state.settings.liveMotion, LocalSystemAnimationScale.current)
    val playing = rememberPlaybackMotionActive(motionEnabled, state.playback)
    FluidBackdrop(
        url = ambientArtUrl(state),
        colors = colors,
        modifier = modifier,
        motion = motionEnabled,
        playing = playing,
        intensity = snapAmbientIntensity(state.settings.ambientIntensity),
    )
}
