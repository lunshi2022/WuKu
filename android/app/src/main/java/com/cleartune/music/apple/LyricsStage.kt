package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * One frame clock shared by the progress rail, artwork-page three-line ticker
 * and immersive lyric stage. Re-anchors on every controller snapshot and
 * stops extrapolating when snapshots stop arriving.
 */
@Composable
internal fun rememberPlaybackClock(positionMs: Long, isPlaying: Boolean): State<Long> {
    val display = remember { mutableLongStateOf(positionMs.coerceAtLeast(0L)) }
    LaunchedEffect(positionMs, isPlaying) {
        val anchorMs = positionMs.coerceAtLeast(0L)
        val anchorFrame = System.nanoTime()
        display.longValue = anchorMs
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            withFrameNanos { frame ->
                val elapsed = ((frame - anchorFrame) / 1_000_000L).coerceIn(0L, 1_500L)
                display.longValue = anchorMs + elapsed
            }
        }
    }
    return display
}

/** Depth treatment for one line in the immersive MeloX-style field. */
internal data class MeloXLineDepth(
    val alpha: Float,
    val blurDp: Float,
)

/**
 * Focus depth for one line. While the listener browses by hand or previews a
 * scrub position, every line stays sharp and evenly readable; automatic
 * following restores the distance dimming/blur once it resumes.
 */
internal fun meloXLyricDepth(index: Int, activeIndex: Int, browsing: Boolean = false): MeloXLineDepth {
    if (index == activeIndex) return MeloXLineDepth(alpha = 1f, blurDp = 0f)
    if (browsing) return MeloXLineDepth(alpha = 0.55f, blurDp = 0f)
    val distance = abs(index - activeIndex)
    val previous = index < activeIndex
    return when {
        distance == 1 && previous -> MeloXLineDepth(0.36f, 1.35f)
        distance == 1 -> MeloXLineDepth(0.52f, 0.55f)
        distance == 2 && previous -> MeloXLineDepth(0.22f, 2.7f)
        distance == 2 -> MeloXLineDepth(0.33f, 2.1f)
        distance == 3 && previous -> MeloXLineDepth(0.11f, 3.8f)
        distance == 3 -> MeloXLineDepth(0.18f, 3.2f)
        else -> MeloXLineDepth(if (previous) 0.045f else 0.075f, 4.4f)
    }
}

/**
 * Even spans of one real KRC word across its characters. The word interval is
 * authoritative; a character's span never starts before or ends after it.
 */
internal data class LyricGraphemeSpan(val startMs: Long, val endMs: Long)

internal fun lyricGraphemeSpans(startMs: Long, endMs: Long, count: Int): List<LyricGraphemeSpan> {
    if (count <= 0) return emptyList()
    val duration = (endMs - startMs).coerceAtLeast(0L)
    return List(count) { index ->
        val from = if (index == 0) startMs else startMs + duration * index / count
        val until = if (index == count - 1) startMs + duration else startMs + duration * (index + 1) / count
        LyricGraphemeSpan(from, until)
    }
}

/**
 * User-perceived characters of one word (combining marks and surrogate pairs
 * stay whole). Only used to spread a real word's own interval; never used to
 * fabricate timings for LRC lines without word tokens.
 */
internal fun splitLyricGraphemes(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    return try {
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val pieces = ArrayList<String>(text.length)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            pieces += text.substring(start, end)
            start = end
            end = iterator.next()
        }
        pieces.ifEmpty { listOf(text) }
    } catch (_: RuntimeException) {
        listOf(text)
    }
}

/** Vertical alpha mask for the scrolling lyric list, in 0..1 viewport fractions. */
internal data class MeloXLyricFade(val topEnd: Float, val bottomStart: Float, val bottomEnd: Float)

internal fun meloXLyricFadeStops(
    viewportPx: Float,
    topFadePx: Float,
    bottomInsetPx: Float,
    bottomBandPx: Float,
): MeloXLyricFade {
    if (!(viewportPx > 0f)) return MeloXLyricFade(topEnd = 0f, bottomStart = 1f, bottomEnd = 1f)
    val minSpan = 0.001f
    val topEnd = (topFadePx / viewportPx).coerceIn(0f, 0.4f)
    val bottomEnd = (1f - bottomInsetPx.coerceAtLeast(0f) / viewportPx).coerceIn(topEnd + minSpan, 1f)
    val bottomStart = ((bottomEnd * viewportPx - bottomBandPx) / viewportPx).coerceIn(topEnd + minSpan, bottomEnd)
    return MeloXLyricFade(topEnd, bottomStart, bottomEnd)
}

/** Upward shift that keeps the active lyric in the upper optical third. */
private val LyricFocusShift = 42.dp
private val LyricTopFade = 30.dp
private val LyricBottomBand = 48.dp

private fun Modifier.lyricEdgeFade(
    topFadePx: Float,
    bottomInsetPx: Float,
    bottomBandPx: Float,
): Modifier = drawWithContent {
    drawContent()
    val height = size.height
    if (height <= 0f) return@drawWithContent
    val fade = meloXLyricFadeStops(height, topFadePx, bottomInsetPx, bottomBandPx)
    val stops = buildList {
        add(0f to Color.Transparent)
        add(fade.topEnd.coerceAtLeast(0.0005f) to Color.Black)
        if (fade.bottomStart > fade.topEnd + 0.0005f && fade.bottomStart < fade.bottomEnd - 0.0005f) {
            add(fade.bottomStart to Color.Black)
        }
        if (fade.bottomEnd < 0.9995f) add(fade.bottomEnd to Color.Transparent)
        add(1f to Color.Transparent)
    }.toTypedArray()
    drawRect(brush = Brush.verticalGradient(colorStops = stops), blendMode = BlendMode.DstIn)
}

/**
 * Progress inside a real KRC word. Token intervals are authoritative; the
 * word's own start/end is used, never a synthetic sentence rhythm.
 */
internal fun meloXWordFraction(nowMs: Long, startMs: Long, endMs: Long): Float {
    val duration = endMs - startMs
    if (duration <= 0L) return if (nowMs >= startMs) 1f else 0f
    return ((nowMs - startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
}

/** How the current line reveals itself; chosen only by user preference, never by timing. */
internal enum class MeloXLineReveal {
    /** Real KRC word tokens, grapheme-interpolated inside each word interval. */
    WORD_TOKENS,
    /** LRC without word timing: feathered horizontal sentence sweep. */
    SENTENCE_SWEEP,
    /** 「整行」 style: the current line lights fully at once (LRC or KRC). */
    WHOLE_LINE,
}

internal fun meloXLineReveal(lineReveal: Boolean, hasWordTokens: Boolean): MeloXLineReveal = when {
    lineReveal -> MeloXLineReveal.WHOLE_LINE
    hasWordTokens -> MeloXLineReveal.WORD_TOKENS
    else -> MeloXLineReveal.SENTENCE_SWEEP
}

/**
 * Artwork-page three-line lyric ticker.
 *
 * Exactly three rows are kept in view: the line just sung, the line being
 * sung and the next line. A line change carries the whole trio upward with a
 * soft spring while the outgoing copy lifts away. KRC word timing lights the
 * middle row token by token (MeloX/Folia-style continuous fill); LRC without
 * word timing falls back to a feathered sentence sweep; the 「整行」 style
 * lights the whole current line at once.
 */
/** True when the loaded lyric carries official translation rows and the user wants them shown. */
internal fun meloXThreeLineShowsTranslation(lyrics: LyricsUi?, appearance: LyricAppearance): Boolean =
    appearance.showTranslation && lyrics?.lines?.any { !it.translation.isNullOrBlank() } == true

/** Height of the three-line artwork ticker, including the translation row when shown. */
internal fun meloXThreeLineHeight(lyrics: LyricsUi?, appearance: LyricAppearance): Dp {
    val scale = appearance.scale.coerceIn(0.82f, 1.30f)
    val extra = if (meloXThreeLineShowsTranslation(lyrics, appearance)) 22f * scale else 0f
    return (96f * scale + extra).dp.coerceAtLeast(90.dp)
}

@Composable
internal fun MeloXThreeLineLyrics(
    lyrics: LyricsUi?,
    clock: State<Long>,
    onOpen: (() -> Unit)?,
    appearance: LyricAppearance,
    animateRoll: Boolean,
    modifier: Modifier = Modifier,
    previewMs: Long? = null,
) {
    val white = MeloXStage.white
    val lines = lyrics?.lines.orEmpty()
    val ready = lyrics != null && !lyrics.loading && lyrics.error == null && lyrics.available && lines.isNotEmpty()
    val activeIndex by remember(lines, previewMs) {
        derivedStateOf {
            val now = previewMs ?: clock.value
            if (lines.isEmpty()) 0 else lines.indexOfLast { it.timeMs <= now + 120L }.coerceAtLeast(0)
        }
    }
    val status = when {
        lyrics == null || lyrics.loading -> "正在获取歌词…"
        lyrics.error != null -> "歌词加载失败，点按查看"
        lines.isEmpty() || !lyrics.available -> "暂无歌词"
        else -> null
    }
    val showTranslation = meloXThreeLineShowsTranslation(lyrics, appearance)
    val currentTranslation = lines.getOrNull(activeIndex)?.translation?.takeIf { showTranslation && it.isNotBlank() }
    val currentLine = lines.getOrNull(activeIndex)?.text
    val description = when {
        ready && currentLine != null -> buildString {
            append("三行歌词：$currentLine")
            if (currentTranslation != null) append("，翻译：$currentTranslation")
            if (onOpen != null) append("，点击打开沉浸歌词")
        }
        status != null -> if (onOpen != null) "$status，点击打开歌词" else status
        else -> "歌词"
    }
    val scale = appearance.scale.coerceIn(0.82f, 1.30f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(meloXThreeLineHeight(lyrics, appearance))
            .clip(MochiRoundedRectangle(14.dp))
            .then(
                if (onOpen != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = "打开沉浸歌词", onClick = onOpen)
                } else {
                    Modifier
                },
            )
            .clearAndSetSemantics {
                if (onOpen != null) role = Role.Button
                contentDescription = description
                if (onOpen != null) {
                    onClick(label = "打开沉浸歌词") {
                        onOpen()
                        true
                    }
                }
            },
    ) {
        if (ready) {
            var tickerAnchor by remember { mutableIntStateOf(activeIndex) }
            val rollDirection = if (activeIndex >= tickerAnchor) 1 else -1
            LaunchedEffect(activeIndex) { tickerAnchor = activeIndex }
            ui.feice.mochi.effect.content.MochiBlurCrossfade(
                targetState = activeIndex,
                modifier = Modifier.fillMaxSize(),
                transition = if (animateRoll) ui.feice.mochi.effect.content.MochiBlurTransitions.Counter else ui.feice.mochi.effect.content.MochiBlurTransitions.Subtle,
                direction = if (animateRoll) rollDirection else 0,
                contentAlignment = Alignment.Center,
            ) { index ->
                val previous = lines.getOrNull(index - 1)
                val current = lines.getOrNull(index)
                val next = lines.getOrNull(index + 1)
                val now = previewMs ?: clock.value
                val alignStart = appearance.alignStart
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    TickerRow(previous?.text.orEmpty(), 17f * scale, 30f * scale, white.copy(alpha = 0.34f), alignStart)
                    TickerCurrent(
                        line = current,
                        nowMs = now,
                        size = 23f * scale,
                        bold = appearance.bold,
                        lineReveal = appearance.lineReveal,
                        alignStart = alignStart,
                        showTranslation = showTranslation,
                    )
                    TickerRow(next?.text.orEmpty(), 17f * scale, 30f * scale, white.copy(alpha = 0.53f), alignStart)
                }
            }
        } else if (status != null) {
            CtText(
                text = status,
                style = AppleType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = white.copy(alpha = 0.58f),
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }
}

@Composable
private fun TickerRow(text: String, size: Float, lineHeight: Float, color: Color, alignStart: Boolean) {
    Box(
        Modifier.fillMaxWidth().height(lineHeight.dp),
        contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
    ) {
        if (text.isNotEmpty()) {
            CtText(
                text = text,
                style = AppleType.body.copy(fontSize = size.sp, lineHeight = lineHeight.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.05.sp),
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (alignStart) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TickerCurrent(
    line: LyricLine?,
    nowMs: Long,
    size: Float,
    bold: Boolean,
    lineReveal: Boolean,
    alignStart: Boolean,
    showTranslation: Boolean,
) {
    val white = MeloXStage.white
    val weight = if (bold) FontWeight.Bold else FontWeight.SemiBold
    val style = AppleType.title.copy(
        fontSize = size.sp,
        lineHeight = (size * 1.36f).sp,
        fontWeight = weight,
        letterSpacing = (-0.25).sp,
    )
    val lineAlign = if (alignStart) TextAlign.Start else TextAlign.Center
    val translationExtra = if (showTranslation) size * 22f / 23f else 0f
    Box(
        Modifier.fillMaxWidth().height((size * 1.52f + translationExtra).dp),
        contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
    ) {
        if (line == null) return@Box
        val translation = line.translation?.takeIf { showTranslation && it.isNotBlank() }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            val reveal = meloXLineReveal(lineReveal, line.words.isNotEmpty())
            if (reveal == MeloXLineReveal.WHOLE_LINE) {
                CtText(
                    text = line.text,
                    style = style,
                    color = white,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = lineAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (reveal == MeloXLineReveal.WORD_TOKENS) {
                MeloXWordLine(
                    line = line,
                    nowMs = nowMs,
                    style = style,
                    weight = weight,
                    centered = !alignStart,
                    animated = true,
                    active = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val end = line.endMs.takeIf { it > line.timeMs } ?: (line.timeMs + 5_000L)
                val progress = ((nowMs - line.timeMs).toFloat() / (end - line.timeMs).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                val unsung = white.copy(alpha = 0.46f)
                val brush = if (progress <= 0f) {
                    Brush.horizontalGradient(listOf(unsung, unsung))
                } else if (progress >= 1f) {
                    Brush.horizontalGradient(listOf(white, white))
                } else {
                    val head = (progress - 0.08f).coerceIn(0.001f, 0.997f)
                    val tail = (progress + 0.08f).coerceIn(head + 0.001f, 0.999f)
                    Brush.horizontalGradient(
                        colorStops = arrayOf(0f to white, head to white, tail to unsung, 1f to unsung),
                    )
                }
                CtText(
                    text = line.text,
                    style = style.copy(brush = brush),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = lineAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (translation != null) {
                Spacer(Modifier.height(2.dp))
                CtText(
                    text = translation,
                    style = AppleType.body.copy(
                        fontSize = (size * 0.5f).sp,
                        lineHeight = (size * 0.5f * 1.3f).sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp,
                    ),
                    color = white.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = lineAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun MeloXLyricsStageHost(
    lyrics: LyricsUi?,
    clock: State<Long>,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    motionEnabled: Boolean,
    appearance: LyricAppearance,
    linesClickable: Boolean,
    seekGuard: () -> Boolean = { true },
    onUserInteraction: () -> Unit,
    resumeBannerBottom: Dp = 16.dp,
    modifier: Modifier = Modifier,
    previewMs: Long? = null,
    bottomFadeOverlap: Dp = 0.dp,
) {
    val white = MeloXStage.white
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
            lyrics == null || lyrics.loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ui.feice.mochi.basic.MochiActivityIndicator(color = white.copy(alpha = 0.86f), size = 26.dp, modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(12.dp))
                CtText("正在获取歌词…", style = AppleType.caption.copy(fontWeight = FontWeight.Medium), color = white.copy(alpha = 0.58f))
            }
            lyrics.error != null -> MeloXLyricMessage(
                title = "歌词加载失败",
                message = lyrics.error.orEmpty(),
                actionLabel = "重试",
                onAction = onRetry,
            )
            !lyrics.available || lyrics.lines.isEmpty() -> MeloXLyricMessage(
                title = "暂无歌词",
                message = when (lyrics.reason) {
                    "NOT_FOUND" -> "这首歌暂时没有匹配到可显示的歌词，你可以纯享旋律。"
                    "CREDITS_ONLY" -> "这首歌暂时没有同步歌词。"
                    else -> "暂时没有这首歌的歌词。"
                },
                actionLabel = "重新匹配",
                onAction = onRetry,
            )
            else -> MeloXSyncedLyrics(
                lyrics = lyrics,
                clock = clock,
                onSeek = onSeek,
                motionEnabled = motionEnabled,
                appearance = appearance,
                linesClickable = linesClickable,
                seekGuard = seekGuard,
                onUserInteraction = onUserInteraction,
                resumeBannerBottom = resumeBannerBottom,
                modifier = Modifier.fillMaxSize(),
                previewMs = previewMs,
                bottomFadeOverlap = bottomFadeOverlap,
            )
        }
    }
}

@Composable
private fun MeloXLyricMessage(title: String, message: String, actionLabel: String, onAction: () -> Unit) {
    val white = MeloXStage.white
    Column(modifier = Modifier.padding(horizontal = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CtText(title, style = AppleType.section.copy(fontSize = 21.sp), color = white)
        Spacer(Modifier.height(6.dp))
        CtText(
            message,
            style = AppleType.body.copy(lineHeight = 22.sp),
            color = white.copy(alpha = 0.62f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        ui.feice.mochi.basic.MochiButton(
            onClick = onAction,
            style = ui.feice.mochi.basic.MochiButtonStyle.Tonal,
            colors = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Tonal).copy(
                container = white.copy(alpha = 0.14f),
                content = white,
                pressedContainer = white.copy(alpha = 0.24f),
            ),
            cornerRadius = 100.dp,
            minHeight = 42.dp,
            contentPadding = PaddingValues(horizontal = 22.dp),
        ) {
            CtText(actionLabel, style = AppleType.button.copy(fontSize = 14.sp), color = white)
        }
    }
}

private const val LYRIC_AUTO_RESUME_DELAY_MS = 2_500L

@Composable
private fun MeloXSyncedLyrics(
    lyrics: LyricsUi,
    clock: State<Long>,
    onSeek: (Long) -> Unit,
    motionEnabled: Boolean,
    appearance: LyricAppearance,
    linesClickable: Boolean,
    seekGuard: () -> Boolean,
    onUserInteraction: () -> Unit,
    resumeBannerBottom: Dp,
    modifier: Modifier = Modifier,
    previewMs: Long? = null,
    bottomFadeOverlap: Dp = 0.dp,
) {
    val white = MeloXStage.white
    val listState = rememberLazyListState()
    val activeIndex by remember(lyrics.lines, previewMs) {
        derivedStateOf {
            val now = previewMs ?: clock.value
            lyrics.lines.indexOfLast { it.timeMs <= now + 120L }
        }
    }
    val scaled = appearance.scale.coerceIn(0.82f, 1.30f)
    val activeSize = 34f * scaled
    val restingSize = 29f * scaled
    val lineAlign = if (appearance.alignStart) TextAlign.Start else TextAlign.Center
    var followEnabled by remember(lyrics.lines) { mutableStateOf(true) }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    val browsingManually = isDragged || !followEnabled || previewMs != null
    val density = LocalDensity.current
    val focusShiftPx = with(density) { LyricFocusShift.toPx() }
    val topFadePx = with(density) { LyricTopFade.toPx() }
    val bottomBandPx = with(density) { LyricBottomBand.toPx() }
    val bottomInsetPx = with(density) {
        (bottomFadeOverlap - LyricFocusShift).coerceAtLeast(0.dp).toPx()
    }
    val seekAndFollow: (Long) -> Unit = { timeMs ->
        followEnabled = true
        onUserInteraction()
        onSeek(timeMs)
    }

    LaunchedEffect(listState, lyrics.lines, isDragged) {
        if (isDragged) {
            followEnabled = false
            onUserInteraction()
            while (listState.isScrollInProgress) {
                onUserInteraction()
                delay(350)
            }
        } else if (!followEnabled) {
            // Wait once for the release fling to settle, then resume follow.
            // Do not keep observing scroll state afterwards: follow animations
            // are programmatic scrolls and must not wake the chrome again.
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(LYRIC_AUTO_RESUME_DELAY_MS)
            followEnabled = true
        }
    }

    // The list is lifted by LyricFocusShift via graphicsLayer; without clipping
    // that layer's hit region would reach up into the header Row and swallow
    // taps on Aa / favorite / more as lyric seeks.
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportHeight = maxHeight
        val halfActive = (23f * scaled + 14f).dp
        val edge = (viewportHeight / 2f - halfActive).coerceAtLeast(0.dp)
        val edgePx = with(LocalDensity.current) { edge.toPx() }
        // On short landscape viewports the control shelf overlays the lower
        // part of the lyric field; lift the focused line enough that it stays
        // fully above the shelf's fade instead of sliding under it. Tall
        // portrait fields already have plenty of room and keep the base shift.
        val overlapPx = with(LocalDensity.current) { bottomFadeOverlap.coerceAtLeast(0.dp).toPx() }
        val viewportPx = with(LocalDensity.current) { viewportHeight.toPx() }
        val halfActivePx = with(LocalDensity.current) { halfActive.toPx() }
        val safeMarginPx = with(LocalDensity.current) { 16.dp.toPx() }
        val baseCenterPx = viewportPx / 2f - focusShiftPx
        val maxCenterPx = (viewportPx - overlapPx - halfActivePx - safeMarginPx).coerceAtLeast(0f)
        val effectiveFocusShiftPx = focusShiftPx + (baseCenterPx - maxCenterPx).coerceAtLeast(0f)
        LaunchedEffect(activeIndex, lyrics.lines, followEnabled, isDragged, viewportHeight, edgePx, motionEnabled, previewMs) {
            if (!followEnabled || isDragged) return@LaunchedEffect
            if (lyrics.lines.isEmpty() || activeIndex !in lyrics.lines.indices) return@LaunchedEffect
            val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
            val viewport = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }
            if (!motionEnabled) {
                listState.scrollToItem(activeIndex, 0)
                return@LaunchedEffect
            }
            if (visible != null && viewport != null) {
                val desiredOffset = (viewport - visible.size) / 2f - edgePx
                val delta = visible.offset - desiredOffset
                if (abs(delta) > 1f) {
                    // Scrubbing previews track the finger with a snappier spring
                    // so the focused line does not lag behind the progress draft.
                    val followSpec = if (previewMs != null) {
                        spring(dampingRatio = 0.92f, stiffness = 480f, visibilityThreshold = 0.5f)
                    } else {
                        spring(dampingRatio = 0.88f, stiffness = 172f, visibilityThreshold = 0.5f)
                    }
                    listState.animateScrollBy(value = delta, animationSpec = followSpec)
                }
            } else {
                listState.scrollToItem(activeIndex, 0)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .height(viewportHeight)
                // MeloX keeps the sung line in the upper optical third so the
                // next phrases stay visible above the glass control shelf.
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationY = -effectiveFocusShiftPx
                }
                .lyricEdgeFade(
                    topFadePx = topFadePx,
                    bottomInsetPx = bottomInsetPx,
                    bottomBandPx = bottomBandPx,
                ),
            contentPadding = PaddingValues(top = edge, bottom = edge),
            horizontalAlignment = Alignment.Start,
        ) {
            itemsIndexed(lyrics.lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                val active = index == activeIndex
                val depth = meloXLyricDepth(index, activeIndex, browsing = browsingManually)
                val alpha by animateFloatAsState(
                    targetValue = depth.alpha,
                    animationSpec = if (motionEnabled) spring(dampingRatio = 0.88f, stiffness = 190f) else snap(),
                    label = "meloxLyricAlpha",
                )
                val blurRadius by animateFloatAsState(
                    targetValue = depth.blurDp,
                    animationSpec = when {
                        !motionEnabled -> snap()
                        browsingManually -> tween(durationMillis = 120)
                        else -> tween(durationMillis = 390)
                    },
                    label = "meloxLyricBlur",
                )
                val fontSize by animateFloatAsState(
                    targetValue = if (active) activeSize else restingSize,
                    animationSpec = if (motionEnabled) spring(dampingRatio = 0.86f, stiffness = 290f) else snap(),
                    label = "meloxLyricSize",
                )
                val style = AppleType.section.copy(
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.34f).sp,
                    fontWeight = if (active) {
                        if (appearance.bold) FontWeight.ExtraBold else FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                    letterSpacing = if (active) (-0.45).sp else (-0.1).sp,
                )
                val translation = line.translation?.takeIf { appearance.showTranslation && it.isNotBlank() }
                val interactive = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .blur(blurRadius.dp, BlurredEdgeTreatment.Unbounded)
                    .clip(MochiRoundedRectangle(14.dp))
                    .clickable(enabled = linesClickable) {
                        if (seekGuard()) seekAndFollow(line.timeMs)
                    }
                    .clearAndSetSemantics {
                        contentDescription = if (translation != null) "${line.text}\n$translation" else line.text
                        if (linesClickable) {
                            role = Role.Button
                            onClick(label = "跳转到 ${formatTime(line.timeMs)}") {
                                if (seekGuard()) {
                                    seekAndFollow(line.timeMs)
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    }
                    .padding(horizontal = 32.dp, vertical = 14.dp)
                val reveal = if (active) meloXLineReveal(appearance.lineReveal, line.words.isNotEmpty()) else null
                Column(
                    modifier = interactive,
                    horizontalAlignment = if (appearance.alignStart) Alignment.Start else Alignment.CenterHorizontally,
                ) {
                    val lineModifier = Modifier.fillMaxWidth()
                    if (reveal == MeloXLineReveal.WORD_TOKENS) {
                        MeloXWordLine(
                            line = line,
                            nowMs = previewMs ?: clock.value,
                            style = style,
                            weight = style.fontWeight ?: FontWeight.Bold,
                            centered = !appearance.alignStart,
                            animated = motionEnabled,
                            active = true,
                            modifier = lineModifier,
                        )
                    } else if (reveal == MeloXLineReveal.WHOLE_LINE) {
                        // 「整行」: the current line is lit in full; the activation
                        // spring (size, alpha, blur, weight) carries the motion.
                        CtText(text = line.text, style = style, color = white, textAlign = lineAlign, modifier = lineModifier)
                    } else if (active) {
                        val now = previewMs ?: clock.value
                        val end = line.endMs.takeIf { it > line.timeMs }
                            ?: lyrics.lines.getOrNull(index + 1)?.timeMs
                            ?: (line.timeMs + 4_000L)
                        val progress = ((now - line.timeMs).toFloat() / (end - line.timeMs).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                        val unsung = white.copy(alpha = 0.50f)
                        val feather = 0.085f
                        val brush = when {
                            progress <= 0f -> Brush.horizontalGradient(listOf(unsung, unsung))
                            progress >= 1f -> Brush.horizontalGradient(listOf(white, white))
                            else -> {
                                val head = (progress - feather).coerceIn(0.001f, 0.997f)
                                val tail = (progress + feather).coerceIn(head + 0.001f, 0.999f)
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(0f to white, head to white, tail to unsung, 1f to unsung),
                                )
                            }
                        }
                        CtText(text = line.text, style = style.copy(brush = brush), textAlign = lineAlign, modifier = lineModifier)
                    } else {
                        CtText(text = line.text, style = style, color = white, textAlign = lineAlign, modifier = lineModifier)
                    }
                    if (translation != null) {
                        val translationSize = (fontSize * 0.48f).coerceAtLeast(12f)
                        Spacer(Modifier.height(4.dp))
                        CtText(
                            text = translation,
                            style = AppleType.section.copy(
                                fontSize = translationSize.sp,
                                lineHeight = (translationSize * 1.36f).sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.sp,
                            ),
                            color = white.copy(alpha = if (active) 0.78f else 0.62f),
                            textAlign = lineAlign,
                            modifier = lineModifier,
                        )
                    }
                }
            }
        }
        if (browsingManually) {
            ui.feice.mochi.basic.MochiButton(
                onClick = {
                    followEnabled = true
                    onUserInteraction()
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = resumeBannerBottom),
                style = ui.feice.mochi.basic.MochiButtonStyle.Tonal,
                colors = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Tonal).copy(
                    container = Color(0xB3182430),
                    content = white,
                    pressedContainer = white.copy(alpha = 0.18f),
                ),
                cornerRadius = 100.dp,
                minHeight = 40.dp,
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                CtIcon("locate-fixed", contentDescription = null, tint = white, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                CtText("回到当前", style = AppleType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp), color = white)
            }
        }
    }
}

/**
 * Word-timed KRC arrives as real tokens. Each token warms from translucent
 * pearl to solid white on its own interval and lifts into place with a small
 * swell (MeloX word lighting + Folia-style fine grained interpolation). LRC
 * lines without token timings take the feathered sentence path instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeloXWordLine(
    line: LyricLine,
    nowMs: Long,
    style: TextStyle,
    weight: FontWeight,
    centered: Boolean,
    animated: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val white = MeloXStage.white
    val unsung = white.copy(alpha = if (active) 0.46f else 0.92f)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        line.words.forEach { word ->
            val pieces = remember(word.text) { splitLyricGraphemes(word.text) }
            val progress = meloXWordFraction(nowMs, word.startMs, word.endMs)
            val arrival = stageSoftStep(0f, 0.64f, progress)
            val swell = if (animated) sin(arrival * PI.toFloat()).coerceIn(0f, 1f) else 0f
            val lift = if (animated) (1f - arrival) * 4.6f else 0f
            val wordWeight = if (arrival > 0.18f) weight else FontWeight.SemiBold
            val wordMotion = Modifier.graphicsLayer {
                translationY = lift.dp.toPx()
                val s = 1f + 0.024f * swell
                scaleX = s
                scaleY = s
            }
            if (pieces.size <= 1) {
                CtText(
                    text = word.text,
                    style = style.copy(fontWeight = wordWeight),
                    color = lerp(unsung, white, arrival),
                    softWrap = false,
                    modifier = wordMotion,
                )
            } else {
                // Word time stays authoritative: each grapheme only receives a
                // slice of this word's own real interval, so Latin words sweep
                // smoothly instead of flashing whole at once.
                val spans = remember(word.startMs, word.endMs, pieces.size) {
                    lyricGraphemeSpans(word.startMs, word.endMs, pieces.size)
                }
                Row(modifier = wordMotion) {
                    pieces.forEachIndexed { index, piece ->
                        val span = spans[index]
                        val pieceArrival = stageSoftStep(0f, 0.64f, meloXWordFraction(nowMs, span.startMs, span.endMs))
                        CtText(
                            text = piece,
                            style = style.copy(fontWeight = wordWeight),
                            color = lerp(unsung, white, pieceArrival),
                            softWrap = false,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
        }
    }
}

private fun stageSoftStep(edge0: Float, edge1: Float, value: Float): Float {
    if (edge1 <= edge0) return if (value >= edge1) 1f else 0f
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
