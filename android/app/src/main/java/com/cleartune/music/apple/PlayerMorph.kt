package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * One measured home for the cover and title that are shown by both the docked
 * mini player and Now Playing. The composables own only transparent slots; a
 * single root-level hero paints the live artwork/text between those slots.
 *
 * Keeping the geometry outside the two layers is what makes a reversal
 * (including a close before an opening tween settles, or Back during playback)
 * resume from the frame currently on screen instead of from an old target.
 */
@Stable
class PlayerHeroGeometry {
    var miniCover: Rect? by mutableStateOf(null)
    var miniTitle: Rect? by mutableStateOf(null)
    var artCover: Rect? by mutableStateOf(null)
    var artTitle: Rect? by mutableStateOf(null)
    var headerCover: Rect? by mutableStateOf(null)
    var headerTitle: Rect? by mutableStateOf(null)
}

/**
 * Live downward drag of the full player. The chrome translates by this value
 * and the shared hero follows through the measured [PlayerHeroGeometry]
 * bounds of its placeholder slots (those bounds include the layer shift).
 * Zero whenever the player is docked or fully closed.
 */
@Stable
class PlayerDismissState {
    var offsetPx by mutableFloatStateOf(0f)
    /** Immersive lyric chrome is resting; the root-painted compact hero recedes with it. */
    var immersiveChromeHidden by mutableStateOf(false)
    /** A short-lived player panel is above the stage; the root-painted cover/title yields to it. */
    var floatingPanelOpen by mutableStateOf(false)
}

internal val PlayerMorphEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
internal const val PLAYER_MORPH_MILLIS = 430
private const val MINI_COVER_DP = 44f
private const val MINI_CORNER_DP = 13f
private const val MINI_TITLE_SP = 15f
private const val MINI_TITLE_LINE_SP = 20f
private const val MINI_TITLE_SPACING_SP = -0.15f
private const val MINI_TITLE_WEIGHT = 600

/**
 * How far the shared cover/title hero's caption has moved from the app
 * theme's ink toward the player room's white type, for morph [progress] in
 * 0..1. The hero is painted above both surfaces: at rest it is the docked
 * mini card on the app theme (dark ink in the light Fluid theme), while Now
 * Playing is a dark cover-hue room with white type. The room itself fades in
 * with the chrome over [PLAYER_CHROME_FADE_IN_START]..
 * [PLAYER_CHROME_OPAQUE_PROGRESS], so the caption switches within the middle
 * of that fade: ink only while the page behind is still light, white as soon
 * as the dark room owns the screen. A hard crossing avoids both colors
 * sitting at mid gray over each other's halfway backdrop.
 */
internal fun playerHeroTitleWhiteFraction(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val chrome = ((p - PLAYER_CHROME_FADE_IN_START) /
        (PLAYER_CHROME_OPAQUE_PROGRESS - PLAYER_CHROME_FADE_IN_START)).coerceIn(0f, 1f)
    val t = ((chrome - 0.35f) / 0.4f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * A transparent placeholder that keeps a title's original layout bounds.
 * The real glyphs are supplied once by [PlayerHeroLayer] on top of it.
 */
@Composable
internal fun HeroTitlePlaceholder(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    onBounds: (Rect) -> Unit,
) {
    CtText(
        text = text,
        style = style,
        color = Color.Transparent,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clearAndSetSemantics { }
            .onGloballyPositioned { onBounds(it.boundsInRoot()) },
    )
}

/**
 * The only live cover/title layer. Progress is owned by the root and reverses
 * from its current value. The target pose itself follows the same measured
 * artwork state as Now Playing (1.0 / 0.95 / 0.86x, shadow 28/20/16dp) and the
 * compact lyric-header artwork; target changes settle on the same 300ms curve
 * as the previous Now Playing artwork animation.
 */
@Composable
internal fun PlayerHeroLayer(
    state: AppleUiState,
    geometry: PlayerHeroGeometry,
    progressState: State<Float>,
    motionEnabled: Boolean,
    dismiss: PlayerDismissState? = null,
) {
    val playback = state.playback
    val song = playback.currentSong ?: return
    val miniCover = geometry.miniCover ?: return
    val miniTitle = geometry.miniTitle ?: return
    val colors = LocalAppleColors.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val wideLayout = isWidePlayerLayout(configuration.screenWidthDp, configuration.screenHeightDp)
    val p = progressState.value.coerceIn(0f, 1f)
    val lyricsOpen = playback.lyricsOpen
    // In the wide/landscape stage the big cover and title stay on the left
    // whether the right pane shows the three-line ticker or the cascading
    // lyrics, so the hero keeps using the large artwork slots there. Only the
    // portrait lyrics page morphs to the compact 72dp header.
    val compactLyricsHeader = lyricsOpen && !wideLayout
    // The Now Playing branches use different artwork slots. Keeping them
    // separate avoids a frame of stale geometry while switching the lyric view.
    val baseCover = (if (compactLyricsHeader) geometry.headerCover else geometry.artCover) ?: miniCover
    val baseTitle = (if (compactLyricsHeader) geometry.headerTitle else geometry.artTitle) ?: miniTitle

    val artworkEase = CubicBezierEasing(0.2f, 0.06f, 0f, 1f)
    // While the sheet is being pulled down, its placeholder bounds already
    // include the live drag shift. Chase those measured bounds immediately so
    // the root-painted hero stays glued to the page content under the finger;
    // the 300ms artwork easing stays in charge for ordinary playback changes.
    val dragActive = (dismiss?.offsetPx ?: 0f) > 0.5f
    // MeloX artwork playback effect: a 1.0 playing cover springs back up from
    // 0.74 while paused, with a gentle under-damped overshoot. Drag and motion
    // off stay immediate so dismissal never inherits a title bounce.
    val targetSpec: FiniteAnimationSpec<Float> = if (motionEnabled && !dragActive) {
        if (playback.isPlaying) {
            spring(dampingRatio = 0.70f, stiffness = 280f, visibilityThreshold = 0.001f)
        } else {
            spring(dampingRatio = 0.94f, stiffness = 360f, visibilityThreshold = 0.001f)
        }
    } else {
        tween(durationMillis = 0)
    }

    val playing = playback.isPlaying
    val buffering = playback.isBuffering && playback.error == null
    val coverFactor = if (playing) 1f else 0.74f
    val rawCoverLeft: Float
    val rawCoverTop: Float
    val rawCoverWidth: Float
    val rawCoverHeight: Float
    val rawCornerDp: Float
    val rawShadowDp: Float
    val rawRotation: Float
    if (compactLyricsHeader) {
        rawCoverLeft = baseCover.left
        rawCoverTop = baseCover.top
        rawCoverWidth = baseCover.width
        rawCoverHeight = baseCover.height
        rawCornerDp = 13f
        rawShadowDp = 6f
        rawRotation = 0f
    } else {
        rawCoverWidth = baseCover.width * coverFactor
        rawCoverHeight = baseCover.height * coverFactor
        rawCoverLeft = baseCover.left + (baseCover.width - rawCoverWidth) / 2f
        rawCoverTop = baseCover.top + (baseCover.height - rawCoverHeight) / 2f
        // The old artwork was a 30dp-rounded square scaled around its centre.
        // Scaling the visual radius with the measured square keeps the paused
        // endpoint (0.86x) visually identical while the hero itself resizes.
        rawCornerDp = 12f * coverFactor
        rawShadowDp = when {
            playing -> 24f
            buffering -> 18f
            else -> 12f
        }
        rawRotation = 0f
    }
    val targetLeft by animateFloatAsState(rawCoverLeft, targetSpec, label = "heroTargetLeft")
    val targetTop by animateFloatAsState(rawCoverTop, targetSpec, label = "heroTargetTop")
    val targetWidth by animateFloatAsState(rawCoverWidth, targetSpec, label = "heroTargetWidth")
    val targetHeight by animateFloatAsState(rawCoverHeight, targetSpec, label = "heroTargetHeight")
    val targetCorner by animateFloatAsState(rawCornerDp, targetSpec, label = "heroTargetCorner")
    val targetShadow by animateFloatAsState(rawShadowDp, targetSpec, label = "heroTargetShadow")
    val targetRotation by animateFloatAsState(rawRotation, targetSpec, label = "heroTargetRotation")
    val immersiveChromeHidden = dismiss?.immersiveChromeHidden == true
    val targetHeroAlpha by animateFloatAsState(
        targetValue = if (
            dismiss?.floatingPanelOpen == true ||
            (compactLyricsHeader && immersiveChromeHidden)
        ) 0f else 1f,
        animationSpec = targetSpec,
        label = "heroImmersiveAlpha",
    )
    // Wide two-pane immersive keeps the big cover on the left but tucks away
    // its caption along with the title row and console.
    val targetTitleAlpha by animateFloatAsState(
        targetValue = if (wideLayout && immersiveChromeHidden) 0f else 1f,
        animationSpec = targetSpec,
        label = "heroTitleImmersiveAlpha",
    )

    val rawTitleFont = 20f
    val rawTitleLine = 24f
    val rawTitleSpacing = if (compactLyricsHeader) -0.2f else -0.25f
    val targetTitleFont by animateFloatAsState(rawTitleFont, targetSpec, label = "heroTitleFont")
    val targetTitleLine by animateFloatAsState(rawTitleLine, targetSpec, label = "heroTitleLine")
    val targetTitleSpacing by animateFloatAsState(rawTitleSpacing, targetSpec, label = "heroTitleSpacing")
    val targetTitleLeft by animateFloatAsState(baseTitle.left, targetSpec, label = "heroTitleLeft")
    val targetTitleTop by animateFloatAsState(baseTitle.top, targetSpec, label = "heroTitleTop")
    val targetTitleWidth by animateFloatAsState(baseTitle.width, targetSpec, label = "heroTitleWidth")

    val coverLeft = lerpFloat(miniCover.left, targetLeft, p)
    val coverTop = lerpFloat(miniCover.top, targetTop, p)
    val coverWidth = lerpFloat(miniCover.width, targetWidth, p)
    val coverHeight = lerpFloat(miniCover.height, targetHeight, p)
    val cornerDp = lerpFloat(MINI_CORNER_DP, targetCorner, p)
    val shadowDp = lerpFloat(0f, targetShadow, p)
    val rotation = lerpFloat(0f, targetRotation, p)

    // The caption leads the cover: its ease-out reaches the destination line
    // before the artwork finishes growing, so it never has to sit on top of
    // the destination's artist/favourite row while that chrome fades in.
    val textP = 1f - (1f - p) * (1f - p)
    val titleLeft = lerpFloat(miniTitle.left, targetTitleLeft, textP)
    val titleTop = lerpFloat(miniTitle.top, targetTitleTop, textP)
    val titleFont = lerpFloat(MINI_TITLE_SP, targetTitleFont, textP)
    val titleLine = lerpFloat(MINI_TITLE_LINE_SP, targetTitleLine, textP)
    val titleSpacing = lerpFloat(MINI_TITLE_SPACING_SP, targetTitleSpacing, textP)
    val titleWeight = FontWeight(lerpFloat(MINI_TITLE_WEIGHT.toFloat(), 700f, textP).roundToInt().coerceIn(1, 1000))
    // At a larger font the original caption needs proportionally more room.
    // Keep at least that natural width (measured from the real Now Playing
    // font) so a short title like 寒烟 never flashes as "寒…" mid-flight.
    // The endpoint is the exact measured target width.
    val linearTitleWidth = lerpFloat(miniTitle.width, targetTitleWidth, textP)
    val naturalTitleWidth = baseTitle.width * (titleFont / rawTitleFont)
    val titleWidth = maxOf(linearTitleWidth, naturalTitleWidth)
    // Docked: the app theme's ink on the floating mini card. Now Playing: the
    // dark room's white type. Blending with morph progress keeps the caption
    // legible through the open/close morph (and on the compact lyric header).
    val titleColor = lerp(
        colors.textPrimary,
        MeloXStage.white,
        playerHeroTitleWhiteFraction(p),
    )

    // A title wider than the Now Playing slot scrolls horizontally with soft
    // alpha edge fades instead of ending in an ellipsis, matching the home
    // feature tiles. The mini capsule keeps its single-line ellipsis. With
    // system animations disabled the artwork-page title wraps over two lines.
    val animationsOn = LocalSystemAnimationScale.current > 0f
    val settled = p >= 0.999f
    val allowTwoLine = settled && !compactLyricsHeader && !animationsOn
    val textMeasurer = rememberTextMeasurer()
    val measureKey = if (settled && animationsOn) song.title to titleWidth else null
    val titleOverflowing = remember(measureKey) {
        if (measureKey == null || titleWidth <= 0f) {
            false
        } else {
            textMeasurer.measure(
                text = AnnotatedString(song.title),
                style = AppleType.songTitle.copy(
                    fontSize = rawTitleFont.sp,
                    lineHeight = rawTitleLine.sp,
                    letterSpacing = rawTitleSpacing.sp,
                    fontWeight = FontWeight(700),
                ),
                maxLines = 1,
                softWrap = false,
            ).size.width > titleWidth + 1f
        }
    }
    val titleMarquee = settled && animationsOn && titleOverflowing
    val edgeFadePx = with(density) { 24.dp.toPx() }

    // A shadow is drawn only as the cover lifts toward the Now Playing stage;
    // at the docked endpoint the mini card's own elevation remains in charge.
    Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = targetHeroAlpha }) {
        // MeloX keeps the artwork pure: no glass cradle or outline box.
        Box(
            modifier = Modifier
                .offset { IntOffset(coverLeft.roundToInt(), coverTop.roundToInt()) }
                .size(
                    width = with(density) { coverWidth.toDp() },
                    height = with(density) { coverHeight.toDp() },
                )
                .shadow(
                    elevation = shadowDp.dp,
                    shape = MochiRoundedRectangle(cornerDp.dp),
                    clip = true,
                    ambientColor = colors.shadow,
                    spotColor = colors.shadow,
                )
                .graphicsLayer { rotationZ = rotation },
        ) {
            AppleArt(
                url = song.coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = cornerDp.dp,
                key = song.id.ifBlank { song.title },
                contentDescription = song.title,
                // Paint the prefetched 400px CDN variant from Coil's memory
                // cache on the first frame of a track change; the old layout
                // only deferred to AsyncImage and briefly showed the note.
                cacheSize = 400.dp,
            )
            if (buffering) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(p)
                        .background(colors.background.copy(alpha = 0.32f)),
                    contentAlignment = Alignment.Center,
                ) {
                    ui.feice.mochi.basic.MochiActivityIndicator(
                        color = colors.textPrimary,
                        size = lerpFloat(19f, 38f, p).dp,
                        modifier = Modifier.size(lerpFloat(19f, 38f, p).dp),
                        )
                }
            }
        }
        CtText(
            text = song.title,
            style = AppleType.songTitle.copy(
                fontSize = titleFont.sp,
                lineHeight = titleLine.sp,
                letterSpacing = titleSpacing.sp,
                fontWeight = titleWeight,
            ),
            color = titleColor,
            maxLines = if (allowTwoLine) 2 else 1,
            softWrap = !titleMarquee,
            overflow = if (titleMarquee) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier
                .offset { IntOffset(titleLeft.roundToInt(), titleTop.roundToInt()) }
                .width(with(density) { titleWidth.toDp() })
                .graphicsLayer { alpha = targetTitleAlpha }
                .then(
                    if (titleMarquee) {
                        Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val fade = if (size.width > 0f) (edgeFadePx / size.width).coerceIn(0.08f, 0.3f) else 0.2f
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to Color.Transparent,
                                        fade to Color.Black,
                                        1f - fade to Color.Black,
                                        1f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 900,
                                repeatDelayMillis = 1400,
                                velocity = 30.dp,
                            )
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction
