package com.cleartune.music.designsystem

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/**
 * Reusable liquid-glass optics for WuKu's design system.
 *
 * This module knows nothing about playback, accounts or WuKu's feature
 * state: callers pass a small [GlassPalette] plus a recorded [Backdrop].
 * The material is built on the public Apache-2.0 Backdrop library.
 */
data class GlassPalette(
    val dark: Boolean,
    val background: Color,
    val backgroundElevated: Color,
    val shadow: Color,
    val accent: Color,
)

enum class GlassFinish {
    /** Blur switched off or no recorded backdrop: opaque frosted paint. */
    STATIC,
    /** API 31–32: real-time backdrop blur without lens refraction. */
    FROSTED,
    /** API 33+: vibrancy, light blur and a lens that bends the page behind the glass. */
    LIQUID,
}

object LiquidGlassPolicy {
    const val FROSTED_MIN_API = 31
    const val LIQUID_MIN_API = 33

    /**
     * 无酷 ships Android 14+, so runtime devices only reach [GlassFinish.LIQUID]
     * or [GlassFinish.STATIC]. Lower bands remain as defensive, unit-tested rules
     * for previews or reuse of this module on older API levels.
     */
    fun finishFor(blurEnabled: Boolean, sdkInt: Int): GlassFinish = when {
        !blurEnabled -> GlassFinish.STATIC
        sdkInt >= LIQUID_MIN_API -> GlassFinish.LIQUID
        sdkInt >= FROSTED_MIN_API -> GlassFinish.FROSTED
        else -> GlassFinish.STATIC
    }
}

@Composable
fun rememberLiquidBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** Records the page once for the small floating surfaces above it. */
fun Modifier.liquidBackdropSource(backdrop: LayerBackdrop?, enabled: Boolean): Modifier =
    if (enabled && backdrop != null) this.layerBackdrop(backdrop) else this

/**
 * Body tint applied after the backdrop's optics. Kept light so the moving page
 * remains visible through the material; the opaque fallback in
 * [liquidGlassSurface] is deliberately separate for when optics are off.
 */
fun liquidBodyTint(palette: GlassPalette, finish: GlassFinish): Color = when (finish) {
    GlassFinish.LIQUID -> if (palette.dark) Color(0xFF12172A).copy(alpha = 0.085f) else Color.White.copy(alpha = 0.34f)
    GlassFinish.FROSTED -> if (palette.dark) Color(0xFF12172A).copy(alpha = 0.20f) else Color.White.copy(alpha = 0.48f)
    GlassFinish.STATIC -> Color.Transparent
}

/**
 * Backdrop's `onDrawSurface` runs outside the shape-clipped effect layer, so a
 * plain `drawRect` would leak a rectangular tint into the corners around a
 * rounded glass shape. Clip the surface tint to the same outline first.
 */
private fun DrawScope.drawShapeTint(shape: Shape, color: Color) {
    if (color.alpha <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    clipPath(Path().apply { addOutline(outline) }) { drawRect(color) }
}

/**
 * A rounded surface with real backdrop optics, or a high-opacity static frosted
 * panel when [finish] is [GlassFinish.STATIC] / no backdrop was recorded.
 */
fun Modifier.liquidGlassSurface(
    palette: GlassPalette,
    backdrop: Backdrop?,
    shape: Shape,
    finish: GlassFinish,
    tint: Color,
    elevation: Dp = 16.dp,
): Modifier {
    val active = backdrop != null && finish != GlassFinish.STATIC && Build.VERSION.SDK_INT >= LiquidGlassPolicy.FROSTED_MIN_API
    if (!active) {
        val top = if (palette.dark) palette.backgroundElevated.copy(alpha = 0.965f) else Color.White.copy(alpha = 0.955f)
        val bottom = if (palette.dark) palette.background.copy(alpha = 0.975f) else Color.White.copy(alpha = 0.93f)
        val rim = if (palette.dark) {
            listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.10f))
        } else {
            listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.45f))
        }
        return this
            .shadow(elevation.coerceAtLeast(6.dp), shape, clip = false, ambientColor = palette.shadow, spotColor = palette.shadow)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(0.8.dp, Brush.verticalGradient(rim), shape)
    }

    val rimAlpha = if (finish == GlassFinish.LIQUID) {
        if (palette.dark) 0.42f else 0.82f
    } else {
        if (palette.dark) 0.32f else 0.68f
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            when (finish) {
                GlassFinish.LIQUID -> {
                    blur(3.dp.toPx())
                    lens(
                        refractionHeight = 15.dp.toPx(),
                        refractionAmount = 38.dp.toPx(),
                        chromaticAberration = true,
                    )
                }
                GlassFinish.FROSTED -> blur(15.dp.toPx())
                GlassFinish.STATIC -> Unit
            }
        },
        highlight = { Highlight.Default.copy(alpha = rimAlpha) },
        onDrawSurface = { drawShapeTint(shape, tint) },
    )
}

/** The inset capsule that travels beneath the selected dock tab. */
fun Modifier.liquidTabIndicator(
    palette: GlassPalette,
    backdrop: Backdrop?,
    finish: GlassFinish,
    selectedAmount: Float,
): Modifier {
    val capsule = RoundedCornerShape(50)
    val active = backdrop != null && finish != GlassFinish.STATIC && Build.VERSION.SDK_INT >= LiquidGlassPolicy.FROSTED_MIN_API
    if (!active) {
        return this
            .shadow(4.dp, capsule, clip = false, ambientColor = palette.shadow, spotColor = palette.shadow)
            .clip(capsule)
            .background(palette.accent.copy(alpha = 0.14f + 0.08f * selectedAmount))
            .border(0.8.dp, Color.White.copy(alpha = if (palette.dark) 0.16f else 0.48f), capsule)
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { capsule },
        effects = {
            vibrancy()
            if (finish == GlassFinish.LIQUID) {
                blur(4.dp.toPx())
                lens(
                    refractionHeight = 10.dp.toPx(),
                    refractionAmount = 17.dp.toPx(),
                    chromaticAberration = true,
                )
            } else {
                blur(9.dp.toPx())
            }
        },
        highlight = { Highlight.Default.copy(alpha = if (palette.dark) 0.55f else 0.95f) },
        onDrawSurface = {
            drawShapeTint(capsule, palette.accent.copy(alpha = if (finish == GlassFinish.LIQUID) 0.19f else 0.16f))
            if (finish == GlassFinish.LIQUID && palette.dark) {
                drawShapeTint(capsule, Color.White.copy(alpha = 0.045f))
            }
        },
    )
}
