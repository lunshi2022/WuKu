package com.cleartune.music.apple

import androidx.compose.ui.graphics.Color
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Colors for the comment sheet's cover-tinted glass surface. */
internal data class CommentSheetSurface(
    val top: Color,
    val page: Color,
    val bottom: Color,
    val rimTop: Color,
    val rimEdge: Color,
    val sheen: Color,
)

/** Local pure blend so JVM tests do not initialise the Android HSV palette. */
private fun mixSheetColor(first: Color, second: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = first.red + (second.red - first.red) * t,
        green = first.green + (second.green - first.green) * t,
        blue = first.blue + (second.blue - first.blue) * t,
        alpha = 1f,
    )
}

/**
 * Comment sheet surface: opaque ink tinted by the current cover palette so the
 * sheet harmonises with the player's fluid room instead of forcing a fixed
 * warm-brown paper tone. The sheet stays opaque because the player stage
 * beneath it is not blurred: a translucent sheet would ghost lyrics/controls
 * through the list. Disabling glass falls back to a flat neutral ink surface.
 */
internal fun commentSheetSurface(colors: AppleColors, glassEnabled: Boolean): CommentSheetSurface {
    if (colors.dark) {
        if (!glassEnabled) {
            val solid = Color(0xFF111317)
            return CommentSheetSurface(
                top = solid,
                page = solid,
                bottom = Color(0xFF0D0F13),
                rimTop = Color(0xFFEAF2FF).copy(alpha = 0.12f),
                rimEdge = colors.divider.copy(alpha = 0.50f),
                sheen = Color(0xFFEAF2FF).copy(alpha = 0.02f),
            )
        }
        val ink = Color(0xFF101114)
        val top = mixSheetColor(ink, colors.washTop, 0.46f)
        val page = mixSheetColor(ink, colors.washBottom, 0.34f)
        val bottom = mixSheetColor(page, Color(0xFF05070B), 0.42f)
        return CommentSheetSurface(
            top = top,
            page = page,
            bottom = bottom,
            rimTop = Color(0xFFEAF2FF).copy(alpha = 0.22f),
            rimEdge = colors.divider.copy(alpha = 0.50f),
            sheen = Color(0xFFEAF2FF).copy(alpha = 0.055f),
        )
    }
    if (!glassEnabled) {
        val solid = Color(0xFFF7F8FA)
        return CommentSheetSurface(
            top = solid,
            page = solid,
            bottom = Color(0xFFF1F3F7),
            rimTop = Color.White.copy(alpha = 0.95f),
            rimEdge = colors.divider.copy(alpha = 0.70f),
            sheen = Color.White.copy(alpha = 0.20f),
        )
    }
    val ink = Color(0xFFF6F7FA)
    val top = mixSheetColor(ink, colors.washTop, 0.32f)
    val page = mixSheetColor(ink, colors.washMid, 0.24f)
    val bottom = mixSheetColor(page, colors.washBottom, 0.22f)
    return CommentSheetSurface(
        top = top,
        page = page,
        bottom = bottom,
        rimTop = Color.White.copy(alpha = 0.92f),
        rimEdge = colors.divider.copy(alpha = 0.70f),
        sheen = Color.White.copy(alpha = 0.32f),
    )
}

/** Collapsed long comments clamp at four lines, matching the reference studies. */
internal const val COMMENT_COLLAPSED_MAX_LINES = 4

internal const val COMMENT_DISMISS_DISTANCE_DP = 96f
internal const val COMMENT_DISMISS_FLING_VELOCITY_DP = 900f
internal const val COMMENT_DISMISS_FLING_MIN_TRAVEL_DP = 24f

/** Downward panel drag offset: follows the finger and never lifts above rest. */
internal fun commentPanelDragOffset(currentPx: Float, deltaPx: Float): Float =
    (currentPx.coerceAtLeast(0f) + deltaPx).coerceAtLeast(0f)

/**
 * A panel pull dismisses after deliberate downward travel, or after a
 * downward flick that already moved the sheet a little. Upward drags never
 * dismiss.
 */
internal fun shouldDismissCommentPanel(
    distancePx: Float,
    dismissDistancePx: Float,
    releaseVelocityPxPerSec: Float,
    flingVelocityPxPerSec: Float,
    flingMinTravelPx: Float,
): Boolean {
    val travel = distancePx.coerceAtLeast(0f)
    return travel >= dismissDistancePx ||
        (releaseVelocityPxPerSec >= flingVelocityPxPerSec && travel >= flingMinTravelPx)
}

internal fun formatCommentCount(value: Int): String = when {
    value >= 100_000_000 -> String.format(Locale.CHINA, "%.1f亿", value / 100_000_000.0)
    value >= 10_000 -> String.format(Locale.CHINA, "%.1f万", value / 10_000.0)
    else -> value.coerceAtLeast(0).toString()
}

internal fun formatCommentTime(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val seconds = text.toLongOrNull() ?: return text.take(16)
    val millis = if (seconds > 10_000_000_000L) seconds else seconds * 1000L
    return runCatching {
        Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrDefault(text.take(16))
}

private val COMMENT_FULL_PATTERNS = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
)

private fun parseCommentInstant(text: String, zone: ZoneId): Instant? {
    text.toLongOrNull()?.let { numeric ->
        val millis = if (numeric > 10_000_000_000L) numeric else numeric * 1000L
        return runCatching { Instant.ofEpochMilli(millis) }.getOrNull()
    }
    for (pattern in COMMENT_FULL_PATTERNS) {
        val parsed = runCatching { LocalDateTime.parse(text, pattern).atZone(zone).toInstant() }.getOrNull()
        if (parsed != null) return parsed
    }
    return runCatching { Instant.parse(text) }.getOrNull()
}

/**
 * Compact list timestamp: relative for the last two days, date otherwise.
 * Unparseable values fall back to the raw provider text; never fabricated.
 */
internal fun formatCommentListTime(
    raw: String,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val instant = parseCommentInstant(text, zone) ?: return formatCommentTime(text)
    val now = Instant.ofEpochMilli(nowMillis)
    val seconds = Duration.between(instant, now).seconds
    return when {
        seconds in 0 until 60 -> "刚刚"
        seconds in 60 until 3600 -> "${seconds / 60}分钟前"
        seconds in 3600 until 86_400 -> "${seconds / 3600}小时前"
        seconds in 86_400 until 172_800 -> "昨天"
        else -> {
            val date = instant.atZone(zone)
            val today = now.atZone(zone)
            if (date.year == today.year) {
                "${date.monthValue}月${date.dayOfMonth}日"
            } else {
                String.format(Locale.CHINA, "%d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)
            }
        }
    }
}

internal fun commentInitial(authorName: String): String =
    authorName.trim().take(1).ifBlank { "音" }

/** Header count capsule; unknown totals stay hidden rather than showing 0/999+. */
internal fun commentCountBadge(count: Int?): String? =
    count?.let { "${formatCommentCount(it)} 条" }

internal fun commentHeaderCount(
    totalCount: Int?,
    loaded: Boolean,
    error: String?,
    available: Boolean,
): Int? = totalCount?.takeIf { available && loaded && error == null }

/**
 * Replies header count: the parent's real `replyCount` wins; a loaded replies
 * page may supply its own official total, never the loaded subset size.
 */
internal fun replyHeaderCount(
    parentReplyCount: Int?,
    repliesLoaded: Boolean,
    repliesError: String?,
    repliesTotal: Int?,
): Int? {
    parentReplyCount?.takeIf { it > 0 }?.let { return it }
    if (!repliesLoaded || repliesError != null) return null
    return repliesTotal?.takeIf { it >= 0 }
}

internal fun commentSongSubtitle(title: String, artist: String): String =
    listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" · ")

internal fun commentReplyTarget(replyToName: String?): String? =
    replyToName?.trim()?.takeIf { it.isNotEmpty() }?.let { "回复 @$it" }

internal fun commentLikeLabel(likeCount: Int): String? =
    likeCount.takeIf { it > 0 }?.let { "赞 ${formatCommentCount(it)}" }

internal fun commentReplyActionLabel(replyCount: Int): String? =
    replyCount.takeIf { it > 0 }?.let { "回复 ${formatCommentCount(it)}" }

/** Weak author-line meta: compact time plus optional real location; never invents either. */
internal fun commentMetaLine(
    timeText: String,
    location: String?,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val time = formatCommentListTime(timeText, nowMillis, zone).takeIf { it.isNotEmpty() }
    val place = location?.trim()?.takeIf { it.isNotEmpty() }
    return listOfNotNull(time, place).joinToString(" · ")
}

internal fun commentChipLabel(label: String, count: Int): String {
    val text = label.trim()
    if (text.isEmpty()) return ""
    return if (count > 0) "$text ${formatCommentCount(count)}" else text
}

internal fun commentHotWordChipLabel(content: String, count: Int): String {
    val word = content.trim()
    if (word.isEmpty()) return ""
    val tag = if (word.startsWith("#")) word else "#$word"
    return if (count > 0) "$tag ${formatCommentCount(count)}" else tag
}

/** Inline reply preview line: real reply author, real content, target parent/target user. */
internal fun commentReplyPreviewLine(parentAuthorName: String, preview: CommentReplyPreviewUi): String {
    val author = preview.authorName.trim().ifBlank { "酷狗用户" }
    val target = preview.replyToName?.trim()?.takeIf { it.isNotEmpty() }
        ?: parentAuthorName.trim().takeIf { it.isNotEmpty() }
    val content = preview.content.trim()
    return if (target == null) "$author：$content" else "$author 回复 @$target：$content"
}

/** One real image gets a single larger thumb; two use two columns; three or more use three. */
internal fun commentImageColumns(count: Int): Int = when {
    count <= 1 -> 1
    count == 2 -> 2
    else -> 3
}

/** Single-image thumb aspect ratio from real width/height, clamped to a readable card. */
internal fun commentImageAspectRatio(width: Int, height: Int): Float {
    if (width <= 0 || height <= 0) return 1f
    return (width.toFloat() / height.toFloat()).coerceIn(0.8f, 1.6f)
}

internal fun commentEmptyMessage(filter: CommentFilter): String = when (filter) {
    CommentFilter.All -> "这首歌还没有评论内容。"
    is CommentFilter.Classify -> "「${filter.label}」下暂时没有评论。"
    is CommentFilter.HotWord -> "热词「${filter.word}」下暂时没有评论。"
}
