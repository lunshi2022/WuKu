package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import ui.feice.mochi.list.mochiListDivider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import ui.feice.mochi.icons.MochiIconStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.cleartune.music.data.Account
import com.cleartune.music.data.Song
import java.util.Locale
import kotlin.math.abs

private val artPalettes = listOf(
    listOf(Color(0xFFFF375F), Color(0xFF8F1D46)),
    listOf(Color(0xFF5E5CE6), Color(0xFF241B72)),
    listOf(Color(0xFFFF9F0A), Color(0xFFB03A1A)),
    listOf(Color(0xFF30D158), Color(0xFF155D3A)),
    listOf(Color(0xFF64D2FF), Color(0xFF125B94)),
    listOf(Color(0xFFBF5AF2), Color(0xFF4B1E7A)),
)

fun artPalette(key: String): List<Color> = artPalettes[abs(key.hashCode()) % artPalettes.size]

/**
 * Four quiet equalizer strokes. This is deliberately decorative rather than
 * audio-driven: the rows only need a warm "currently sounding" cue, and the
 * bars stop as soon as playback stops.
 */
@Composable
fun PlayingBars(color: Color, modifier: Modifier = Modifier) {
    if (LocalSystemAnimationScale.current <= 0f) {
        StaticPlayingBars(color = color, modifier = modifier)
        return
    }
    val transition = rememberInfiniteTransition(label = "playingBars")
    val first = transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "barFirst",
    )
    val second = transition.animateFloat(
        initialValue = 0.52f,
        targetValue = 0.96f,
        animationSpec = infiniteRepeatable(tween(510, easing = LinearEasing), RepeatMode.Reverse),
        label = "barSecond",
    )
    val third = transition.animateFloat(
        initialValue = 0.34f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(430, easing = LinearEasing), RepeatMode.Reverse),
        label = "barThird",
    )
    val fourth = transition.animateFloat(
        initialValue = 0.46f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse),
        label = "barFourth",
    )
    Canvas(modifier = modifier) {
        val gap = size.width * 0.13f
        val barWidth = (size.width - gap * 3f) / 4f
        val bars = floatArrayOf(first.value, second.value, third.value, fourth.value)
        bars.forEachIndexed { index, level ->
            val height = (size.height * level).coerceAtLeast(barWidth)
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

/** A settled silhouette used when the system's animation scale removes motion. */
@Composable
private fun StaticPlayingBars(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val gap = size.width * 0.13f
        val barWidth = (size.width - gap * 3f) / 4f
        val bars = floatArrayOf(0.46f, 0.78f, 0.56f, 0.88f)
        bars.forEachIndexed { index, level ->
            val height = (size.height * level).coerceAtLeast(barWidth)
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
fun AppleArt(
    url: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    contentScale: ContentScale = ContentScale.Crop,
    key: String = url,
    contentDescription: String? = null,
    cacheSize: Dp? = null,
    /** Shown under the gradient when the URL is missing/loading/failed; artists use a person glyph. */
    placeholderIcon: String = "music",
) {
    val shape = MochiRoundedRectangle(cornerRadius)
    val colors = LocalAppleColors.current
    val palette = artPalette(key.ifBlank { url })
    val context = LocalContext.current
    val density = LocalDensity.current
    // Surfaces that know their display size (detail heroes, search rows) can
    // paint an already-decoded prefetch on the very first frame. AsyncImage
    // still owns the request/crossfade for cache misses and sharper variants.
    val requestedPx = cacheSize?.let { with(density) { it.roundToPx() } }
    // Pick the CDN variant up front when the surface size is known so the
    // request's memory/disk cache key matches the prefetched variant instead
    // of sharing one key between 150px rows and 400px heroes.
    val variantUrl = remember(url, requestedPx) {
        if (requestedPx == null) url else KugouArtworkSizePolicy.rewrite(url, requestedPx) ?: url
    }
    val cachedBitmap = remember(url, cacheSize, density) {
        val size = cacheSize ?: return@remember null
        AppleArtLoader.cachedBitmap(context, url, with(density) { size.roundToPx() })
    }
    Box(
        modifier = modifier.clip(shape).background(Brush.linearGradient(listOf(palette[0].copy(alpha = if (colors.dark) 0.92f else 0.9f), palette[1].copy(alpha = 0.95f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (cachedBitmap != null) {
            Image(
                bitmap = cachedBitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            // Honest gradient + glyph stays underneath while loading or on failure.
            CtIcon(
                name = placeholderIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.82f),
                modifier = Modifier.fillMaxSize(0.42f),
            )
        }
        if (url.startsWith("http")) {
            val motionEnabled = LocalSystemAnimationScale.current > 0f
            val hasCachedBitmap = cachedBitmap != null
            val request = remember(url, variantUrl, motionEnabled, hasCachedBitmap) {
                val builder = ImageRequest.Builder(context.applicationContext).data(url)
                if (variantUrl != url) {
                    // Keys stay per-variant; the size interceptor still fetches
                    // the CDN thumbnail and can fall back to the original URL.
                    builder.memoryCacheKey(variantUrl)
                    builder.diskCacheKey(variantUrl)
                }
                if (motionEnabled && !hasCachedBitmap) builder.crossfade(180) else builder.crossfade(false)
                builder.build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun ProfileAvatar(account: Account?, size: Dp = 36.dp, onClick: (() -> Unit)? = null) {
    val shape = CircleShape
    val colors = LocalAppleColors.current
    val modifier = Modifier
        .size(size)
        .clip(shape)
        .background(Brush.linearGradient(listOf(colors.accent, colors.accentSecondary)))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (account?.avatarUrl?.startsWith("http") == true) {
            AppleArt(account.avatarUrl, Modifier.matchParentSize(), cornerRadius = size / 2, contentDescription = "个人头像", cacheSize = size)
        } else if (account?.authenticated == true) {
            CtText(
                text = account.nickname.trim().take(1).ifBlank { "音" },
                color = Color.White,
                style = TextStyle(fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold),
            )
        } else {
            CtIcon("user", contentDescription = "账号与设置", tint = Color.White, modifier = Modifier.size(size * 0.58f))
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    inset: Dp = 16.dp,
) {
    val colors = LocalAppleColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = 10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CtText(title, style = AppleType.section, color = colors.textPrimary)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                CtText(subtitle, style = AppleType.caption, color = colors.textSecondary)
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            GlassPillButton(
                label = actionLabel,
                onClick = onAction,
                primary = false,
                height = MIN_TOUCH_TARGET,
                horizontalPadding = 14.dp,
                textColor = colors.accent,
                textStyle = AppleType.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                elevation = 6.dp,
            )
        }
    }
}

/** Shared divider inset for the compact 44dp-artwork media rows (16 start + 44 art + 12 gap). */
internal val CompactRowDividerInset = 72.dp

/**
 * Unified track row used by every playable song list (daily, playlist, chart,
 * album, artist, search). Compact 60dp height with a 44dp cover, one-line
 * title/artist, a real favourite toggle and the shared "⋯" menu slot. Rows
 * keep the same layout whether or not the upstream gives a duration, instead
 * of leaving a ragged gap where some rows lack one.
 */
@Composable
fun AppleSongRow(
    song: Song,
    onClick: () -> Unit,
    more: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    showArtwork: Boolean = true,
) {
    val colors = LocalAppleColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight = if (pressed) colors.textPrimary.copy(alpha = if (colors.dark) 0.10f else 0.07f) else Color.Transparent
    Row(
        modifier = modifier
            .mochiListDivider(CompactRowDividerInset)
            .fillMaxWidth()
            .background(highlight)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArtwork) {
            Box(modifier = Modifier.size(44.dp)) {
                AppleArt(
                    song.coverUrl,
                    Modifier.fillMaxSize(),
                    cornerRadius = 7.dp,
                    key = song.id.ifBlank { song.title },
                    cacheSize = 44.dp,
                )
                if (isCurrent) {
                    Box(
                        Modifier.matchParentSize().clip(MochiRoundedRectangle(7.dp)).background(Color.Black.copy(alpha = 0.40f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isPlaying) {
                            PlayingBars(color = Color.White, modifier = Modifier.size(width = 20.dp, height = 18.dp))
                        } else {
                            CtIcon("audio-lines", contentDescription = "当前歌曲", tint = Color.White, modifier = Modifier.size(23.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CtText(
                song.title,
                style = AppleType.songTitle,
                color = if (isCurrent) colors.accent else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CtText(
                song.artist,
                style = AppleType.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (onFavorite != null) {
            Box(modifier = Modifier.size(MIN_TOUCH_TARGET), contentAlignment = Alignment.Center) {
                GlassCircleButton(
                    onClick = onFavorite,
                    size = 34.dp,
                    primary = false,
                    elevation = 4.dp,
                ) {
                    CtHeartIcon(
                        filled = isFavorite,
                        tint = colors.favorite,
                        size = 19.dp,
                        contentDescription = if (isFavorite) "取消喜爱 ${song.title}" else "喜爱 ${song.title}",
                    )
                }
            }
        }
        if (more != null) {
            Box(modifier = Modifier.size(MIN_TOUCH_TARGET), contentAlignment = Alignment.Center) {
                more()
            }
        }
    }
}

@Composable
fun AppleEmptyState(
    icon: @Composable () -> Unit,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    ui.feice.mochi.basic.MochiEmptyState(
        title = title,
        modifier = modifier,
        message = message,
        icon = icon,
        action = if (actionLabel != null && onAction != null) {
            {
                ui.feice.mochi.basic.MochiButton(onClick = onAction) { CtText(actionLabel) }
            }
        } else null,
    )
}

@Composable
fun AppleLoadingState(message: String, modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ui.feice.mochi.basic.MochiActivityIndicator(size = 28.dp, color = colors.accent)
        Spacer(Modifier.height(14.dp))
        CtText(message, style = AppleType.caption, color = colors.textSecondary)
    }
}

@Composable
fun AppleErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    AppleEmptyState(
        icon = { CtIcon("circle-alert", contentDescription = null, tint = colors.accent, modifier = Modifier.size(30.dp)) },
        title = "暂时没有加载出来",
        message = message,
        modifier = modifier,
        actionLabel = "重试",
        onAction = onRetry,
    )
}

@Composable
fun RetryPill(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "重试") {
    GlassPillButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        primary = false,
        height = 44.dp,
        horizontalPadding = 14.dp,
        leadingIcon = "refresh-cw",
        iconSize = 16.dp,
        textStyle = AppleType.caption.copy(fontWeight = FontWeight.SemiBold),
        elevation = 6.dp,
    )
}

fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/** Official exclusive-recommendation playlist card, shared by the Home grid. */
@Composable
fun PlaylistGridCard(playlist: Playlist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    Column(modifier = modifier) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MochiRoundedRectangle(20.dp)).clickable(onClick = onClick)) {
            AppleArt(playlist.coverUrl, Modifier.fillMaxSize(), cornerRadius = 20.dp, key = playlist.id, contentDescription = playlist.title, cacheSize = 200.dp)
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(9.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CtIcon("play", contentDescription = null, tint = Color.White, style = MochiIconStyle.Filled, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(2.dp))
                CtText(formatCount(playlist.playCount), style = AppleType.micro, color = Color.White)
            }
        }
        Spacer(Modifier.height(9.dp))
        CtText(
            playlist.title,
            style = AppleType.songTitle.copy(fontSize = 15.sp, lineHeight = 20.sp),
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun formatCount(value: Long): String = when {
    value >= 100_000_000L -> String.format(Locale.CHINA, "%.1f亿", value / 100_000_000.0)
    value >= 10_000L -> String.format(Locale.CHINA, "%.1f万", value / 10_000.0)
    else -> value.toString()
}

fun displayDate(date: String): String {
    if (date.length != 8) return "今日"
    val month = date.substring(4, 6).trimStart('0').ifBlank { "0" }
    val day = date.substring(6, 8).trimStart('0').ifBlank { "0" }
    return "${month}月${day}日"
}

fun displayFetchedAt(iso: String): String = runCatching {
    java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
}.getOrDefault("刚刚")

/**
 * A compact capsule tab bar with a glass track and a sliding glass indicator,
 * matching the shared [CtSegmented] material. The indicator snaps when the
 * system has animations removed and ink follows the capsule position; each
 * tab keeps Tab/selected semantics for TalkBack.
 */
