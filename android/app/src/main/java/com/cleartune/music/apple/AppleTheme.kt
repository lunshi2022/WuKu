package com.cleartune.music.apple

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Adaptive "fluid glass" colour system. Hues come from cover art, while layout
 * and surfaces stay calm and legible. The palette is intentionally generated
 * at runtime from our own sampled artwork, not copied from any reference app.
 */
data class AppleColors(
    val dark: Boolean,
    val background: Color,
    val backgroundElevated: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val dock: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val divider: Color,
    val success: Color,
    val gold: Color,
    val warningSurface: Color,
    val warningText: Color,
    val washTop: Color = background,
    val washMid: Color = background,
    val washBottom: Color = background,
    val glassBorder: Color = Color.White.copy(alpha = 0.5f),
    val ambientGlow: Color = accent,
    val shadow: Color = Color.Black.copy(alpha = 0.18f),
    val onAccent: Color = Color.White,
    /** Ink on the fixed gold member badge; independent of theme mode like [favorite]. */
    val onGold: Color = Color(0xFF2B1E00),
    val artBackdrop: Color = background,
    /** Fixed red-heart colour for favorites, independent of the cover-derived accent. */
    val favorite: Color = Color(0xFFF0454A),
)

private data class ArtHue(val hue: Float, val saturation: Float)

private fun hsv(hue: Float, saturation: Float, value: Float): Color {
    val wrapped = ((hue % 360f) + 360f) % 360f
    return Color(AndroidColor.HSVToColor(floatArrayOf(wrapped, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f))))
}

internal fun mixColors(first: Color, second: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = first.red + (second.red - first.red) * t,
        green = first.green + (second.green - first.green) * t,
        blue = first.blue + (second.blue - first.blue) * t,
        alpha = first.alpha + (second.alpha - first.alpha) * t,
    )
}

private fun Color.withAlpha(value: Float): Color = copy(alpha = value.coerceIn(0f, 1f))

/** Finds the most influential chromatic hue inside an album cover. */
private object ArtColorExtractor {
    private val cache = object : android.util.LruCache<String, ArtHue>(48) {}

    fun cached(url: String): ArtHue? = cache.get(url)

    fun extract(bitmap: ImageBitmap, cacheKey: String? = null): ArtHue {
        cacheKey?.let { cache.get(it) }?.let { return it }
        val android = bitmap.asAndroidBitmap()
        val width = android.width
        val height = android.height
        if (width <= 0 || height <= 0) return ArtHue(222f, 0.5f)
        val stepX = max(1, width / 40)
        val stepY = max(1, height / 40)
        val weightBins = FloatArray(24)
        val hsv = FloatArray(3)
        var colourful = 0f
        var samples = 0
        var y = stepY / 2
        while (y < height) {
            var x = stepX / 2
            while (x < width) {
                val pixel = android.getPixel(x, y)
                val alpha = AndroidColor.alpha(pixel) / 255f
                if (alpha > 0.6f) {
                    AndroidColor.colorToHSV(pixel, hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    samples++
                    if (s > 0.10f && v > 0.10f && v < 0.97f) {
                        val weight = (0.25f + s) * (0.35f + v)
                        val bin = ((hsv[0] / 15f).roundToInt()) % 24
                        weightBins[bin] += weight
                        colourful += weight
                    }
                }
                x += stepX
            }
            y += stepY
        }
        if (samples == 0) return ArtHue(222f, 0.5f)
        var best = -1
        var bestWeight = 0f
        for (bin in 0..23) {
            val weight = weightBins[bin]
            if (weight > bestWeight) {
                best = bin
                bestWeight = weight
            }
        }
        val result = if (best < 0 || bestWeight <= 0f) ArtHue(222f, 0.45f) else {
            // Re-sample the chosen hue neighbourhood with clean weighted sums.
            var hueSum = 0f
            var satSum = 0f
            var weightSum = 0f
            y = stepY / 2
            while (y < height) {
                var x = stepX / 2
                while (x < width) {
                    val pixel = android.getPixel(x, y)
                    if (AndroidColor.alpha(pixel) > 153) {
                        AndroidColor.colorToHSV(pixel, hsv)
                        if (hsv[1] > 0.10f && hsv[2] > 0.10f && hsv[2] < 0.97f) {
                            var distance = kotlin.math.abs(hsv[0] - (best * 15f))
                            if (distance > 180f) distance = 360f - distance
                            if (distance <= 22.5f) {
                                val weight = (0.25f + hsv[1]) * (0.35f + hsv[2])
                                hueSum += hsv[0] * weight
                                satSum += hsv[1] * weight
                                weightSum += weight
                            }
                        }
                    }
                    x += stepX
                }
                y += stepY
            }
            if (weightSum > 0f) {
                ArtHue((hueSum / weightSum + 360f) % 360f, (satSum / weightSum).coerceIn(0.15f, 0.85f))
            } else ArtHue(222f, 0.45f)
        }
        // Grayscale or nearly monochrome artwork gets a cool atmospheric tint.
        val finalHue = if (colourful / samples < 0.045f || result.saturation < 0.12f) ArtHue(220f, 0.42f) else result
        cacheKey?.let { cache.put(it, finalHue) }
        return finalHue
    }
}

fun buildFluidColors(hue: Float, saturation: Float, dark: Boolean): AppleColors {
    val warm = hue in 8f..76f || hue >= 336f
    val accentHue = when {
        dark && warm -> 188f
        dark && hue in 170f..310f -> hue
        dark -> 214f
        warm -> 232f
        hue in 90f..180f -> 204f
        hue in 180f..310f -> hue.coerceIn(205f, 255f)
        else -> 228f
    }
    return if (!dark) {
        val topSat = (0.11f + saturation * 0.30f).coerceIn(0.13f, 0.34f)
        val top = hsv(hue, topSat, 0.992f)
        val mid = hsv(hue, topSat * 0.55f, 0.992f)
        val coolMist = hsv(accentHue, 0.15f, 0.985f)
        val bottom = mixColors(hsv(hue, topSat * 0.28f, 0.985f), coolMist, if (warm) 0.46f else 0.32f)
        val ink = hsv(hue, 0.24f, 0.17f)
        val accent = hsv(accentHue, 0.56f, 0.77f)
        val accentSoft = hsv(accentHue + 12f, 0.43f, 0.88f)
        AppleColors(
            dark = false,
            background = mixColors(mid, bottom, 0.5f),
            backgroundElevated = mixColors(mixColors(mid, bottom, 0.7f), Color.White, 0.88f),
            surface = Color.White.copy(alpha = 0.52f),
            surface2 = Color.White.copy(alpha = 0.38f),
            surface3 = Color.White.copy(alpha = 0.72f),
            dock = Color.White.copy(alpha = 0.62f),
            textPrimary = ink,
            textSecondary = hsv(hue, 0.19f, 0.37f),
            textTertiary = hsv(hue, 0.15f, 0.52f),
            accent = accent,
            accentSecondary = accentSoft,
            divider = ink.copy(alpha = 0.085f),
            success = hsv(148f, 0.55f, 0.55f),
            gold = hsv(38f, 0.70f, 0.69f),
            warningSurface = mixColors(hsv(355f, 0.58f, 0.95f), Color.White, 0.52f),
            warningText = hsv(354f, 0.65f, 0.48f),
            washTop = top,
            washMid = mixColors(mid, bottom, 0.5f),
            washBottom = bottom,
            glassBorder = Color.White.copy(alpha = 0.74f),
            ambientGlow = accentSoft,
            shadow = ink.copy(alpha = 0.16f),
            onAccent = Color.White,
            artBackdrop = mixColors(top, bottom, 0.35f),
        )
    } else {
        val accent = hsv(accentHue, 0.54f, 0.99f)
        val deep = hsv(hue.coerceAtLeast(0f), 0.38f, 0.15f)
        val top = hsv(hue, 0.32f, 0.25f)
        val mid = hsv(hue, 0.36f, 0.17f)
        val bottom = hsv(hue, 0.40f, 0.105f)
        val elevated = mixColors(mid, hsv(hue, 0.30f, 0.21f), 0.55f)
        AppleColors(
            dark = true,
            background = deep,
            backgroundElevated = elevated,
            surface = Color.White.copy(alpha = 0.072f),
            surface2 = Color.White.copy(alpha = 0.105f),
            surface3 = Color.White.copy(alpha = 0.16f),
            dock = mixColors(elevated, Color.White, 0.045f).copy(alpha = 0.92f),
            textPrimary = hsv(hue, 0.10f, 0.965f),
            textSecondary = hsv(hue, 0.12f, 0.78f).copy(alpha = 0.86f),
            textTertiary = hsv(hue, 0.12f, 0.75f).copy(alpha = 0.55f),
            accent = accent,
            accentSecondary = hsv((accentHue + 18f) % 360f, 0.44f, 0.98f),
            divider = Color.White.copy(alpha = 0.10f),
            success = hsv(146f, 0.52f, 0.86f),
            gold = hsv(43f, 0.62f, 0.96f),
            warningSurface = hsv(353f, 0.42f, 0.30f).copy(alpha = 0.86f),
            warningText = hsv(354f, 0.30f, 0.98f),
            washTop = top,
            washMid = mixColors(top, mid, 0.58f),
            washBottom = bottom,
            glassBorder = Color.White.copy(alpha = 0.19f),
            ambientGlow = accent,
            shadow = Color.Black.copy(alpha = 0.38f),
            onAccent = hsv(accentHue, 0.35f, 0.11f),
            artBackdrop = mixColors(hsv(hue, 0.30f, 0.24f), Color.Black, 0.18f),
        )
    }
}

val DarkAppleColors: AppleColors = buildFluidColors(30f, 0.52f, dark = true)
val LightAppleColors: AppleColors = buildFluidColors(222f, 0.55f, dark = false)
val LocalAppleColors = staticCompositionLocalOf { LightAppleColors }

object AppleType {
    private val family = FontFamily.Default

    // Centered line-height keeps icons, switches and checkmarks on the same
    // visual axis as their label; static text keeps Skia's glyph cache warm,
    // while titles/numbers that may scale or roll opt into animated motions.
    private val centeredLineHeight = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    )

    private fun ctText(
        size: Int,
        line: Int,
        weight: FontWeight,
        tracking: Float = 0f,
        animated: Boolean = false,
    ): TextStyle = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
        lineHeightStyle = centeredLineHeight,
        textMotion = if (animated) TextMotion.Animated else TextMotion.Static,
    )

    // Mochi iOS 字阶（defaultTextStyles）：largeTitle 34/41、navTitle 17/22、body 17/22、subhead 15/20、footnote 13/18。
    val hero = ctText(36, 44, FontWeight.Bold, -0.6f, animated = true)
    val largeTitle = ctText(34, 41, FontWeight.Bold, 0f, animated = true)
    val title = ctText(22, 28, FontWeight.Bold, -0.2f)
    val section = ctText(20, 25, FontWeight.SemiBold, -0.2f)
    val cardTitle = ctText(17, 22, FontWeight.SemiBold, -0.1f)
    val songTitle = ctText(16, 20, FontWeight.SemiBold, -0.1f)
    val body = ctText(17, 22, FontWeight.Normal)
    val bodyMedium = ctText(15, 20, FontWeight.Medium)
    val subhead = ctText(17, 22, FontWeight.SemiBold)
    val caption = ctText(13, 18, FontWeight.Normal)
    val micro = ctText(12, 16, FontWeight.SemiBold, 0.2f)
    val badge = ctText(11, 16, FontWeight.Bold, 0.3f)
    val button = ctText(17, 22, FontWeight.SemiBold, -0.1f)
    val number = ctText(28, 32, FontWeight.Bold, -0.5f, animated = true)

    /** Tabular figures for counts, timers and live values that must not jitter. */
    val numeric = ctText(15, 20, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum")

    fun numeric(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")
}

private suspend fun sampleArtHue(context: Context, ambientUrl: String): ArtHue? {
    if (ambientUrl.isBlank()) return null
    val cached = ArtColorExtractor.cached(ambientUrl)
    if (cached != null) return cached
    val art = loadSoftwareArtwork(context, ambientUrl, 96)?.asImageBitmap() ?: return null
    return ArtColorExtractor.extract(art, ambientUrl)
}

@Composable
private fun rememberFluidColors(ambientUrl: String, dark: Boolean): AppleColors {
    val context = LocalContext.current
    var colors by remember { mutableStateOf(if (dark) DarkAppleColors else LightAppleColors) }
    LaunchedEffect(ambientUrl, dark, context) {
        val sampled = withContext(Dispatchers.IO) { sampleArtHue(context, ambientUrl) }
        colors = when {
            sampled != null -> buildFluidColors(sampled.hue, sampled.saturation, dark)
            dark -> DarkAppleColors
            else -> LightAppleColors
        }
    }
    return colors
}

/**
 * The MeloX player room keeps its dark material (white type, raw white glyphs)
 * but takes its hue from the current cover through the same sampler as the
 * home wash, so both pages share one living, cover-derived atmosphere.
 */
@Composable
internal fun rememberMeloXPlayerColors(ambientUrl: String): AppleColors =
    rememberFluidColors(ambientUrl, dark = true)

@Composable
fun ClearTuneAppleTheme(settings: AppleSettings, ambientUrl: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.appearance) {
        AppleAppearance.DUSK -> true
        AppleAppearance.FLUID -> false
        AppleAppearance.SYSTEM -> systemDark
    }
    val colors = rememberFluidColors(ambientUrl, dark)
    val scheme = remember(colors) {
        if (dark) {
            darkColorScheme(
                primary = colors.accent, onPrimary = colors.onAccent,
                secondary = colors.accentSecondary, onSecondary = colors.onAccent,
                background = colors.background, onBackground = colors.textPrimary,
                surface = colors.backgroundElevated, onSurface = colors.textPrimary,
                surfaceVariant = colors.surface2, onSurfaceVariant = colors.textSecondary,
                outline = colors.textTertiary, error = colors.accentSecondary,
            )
        } else {
            lightColorScheme(
                primary = colors.accent, onPrimary = Color.White,
                secondary = colors.accentSecondary, onSecondary = Color.White,
                background = colors.background, onBackground = colors.textPrimary,
                surface = colors.backgroundElevated, onSurface = colors.textPrimary,
                surfaceVariant = colors.surface2, onSurfaceVariant = colors.textSecondary,
                outline = colors.textTertiary, error = colors.warningText,
            )
        }
    }
    val mochiScheme = rememberMochiColorScheme(colors)
    val mochiMaterials = remember(settings.glassBlur) {
        if (settings.glassBlur) {
            // Mochi's default iOS 27 frosted scroll edge (blur + translucent page
            // tint + hairline) whenever glass is enabled; SolidFade otherwise.
            // Menus/alerts keep Mochi's Thick default; the floating dock and mini
            // player use WuKu's own Backdrop liquid optics in LiquidChrome.
            ui.feice.mochi.theme.mochiGlassMaterials(
                scrollEdge = ui.feice.mochi.theme.MochiScrollEdge.Default,
            )
        } else {
            ui.feice.mochi.theme.MochiMaterials(scrollEdge = null)
        }
    }
    CompositionLocalProvider(LocalAppleColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
            ui.feice.mochi.theme.MochiTheme(
                colors = mochiScheme,
                materials = mochiMaterials,
                systemBarAppearance = false,
            ) { content() }
        }
    }
}
