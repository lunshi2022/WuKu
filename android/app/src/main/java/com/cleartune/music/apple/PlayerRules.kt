package com.cleartune.music.apple

import androidx.media3.common.Player
import kotlin.math.atanh
import kotlin.math.abs
import kotlin.math.tanh

internal const val PLAYER_DISMISS_MAX_DP = 148f
internal const val PLAYER_DISMISS_DISTANCE_DP = 72f
internal const val PLAYER_DISMISS_FLING_VELOCITY_DP = 950f
internal const val PLAYER_DISMISS_FLING_MIN_TRAVEL_DP = 24f

internal const val AMBIENT_INTENSITY_MIN = 0.4f
internal const val AMBIENT_INTENSITY_MAX = 1.4f
/** Standard gear keeps the original drift amplitude; strong amplifies it to the ceiling. */
internal const val AMBIENT_GEAR_STANDARD = 1.0f
internal const val AMBIENT_GEAR_STRONG = AMBIENT_INTENSITY_MAX
/** Two selectable gears (标准 / 强烈). */
internal const val AMBIENT_INTENSITY_GEARS = 2
private const val AMBIENT_GEAR_SPLIT = 1.2f

/** Snaps any stored/raw value onto one of the two gears (≤120% → 标准, above → 强烈). */
internal fun snapAmbientIntensity(intensity: Float): Float =
    if (intensity.coerceIn(AMBIENT_INTENSITY_MIN, AMBIENT_INTENSITY_MAX) <= AMBIENT_GEAR_SPLIT) {
        AMBIENT_GEAR_STANDARD
    } else {
        AMBIENT_GEAR_STRONG
    }

/** Gear name for labels and accessibility state. */
internal fun ambientIntensityGearLabel(intensity: Float): String =
    if (snapAmbientIntensity(intensity) == AMBIENT_GEAR_STANDARD) "标准" else "强烈"

/** Screen stays awake only while the full player is visible and really sounding. */
internal fun shouldKeepScreenOn(
    enabled: Boolean,
    playerVisible: Boolean,
    hasSong: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
): Boolean = enabled && playerVisible && hasSong && (isPlaying || isBuffering)

/** Human-readable cache footprint without inventing storage the app did not measure. */
internal fun formatCacheBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    if (value < 1024L) return "$value B"
    val kb = value / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
}

/** Used / limit reading for the cover-cache card, e.g. "159.8 MB / 160.0 MB". */
internal fun formatCacheUsage(usedBytes: Long, maxBytes: Long): String =
    "${formatCacheBytes(usedBytes)} / ${formatCacheBytes(maxBytes)}"

internal data class LyricAppearance(
    val scale: Float = 1f,
    val bold: Boolean = true,
    val alignStart: Boolean = false,
    /** Whole current line lights at once instead of following real word timing. */
    val lineReveal: Boolean = false,
    /** Shows official translation rows when the loaded lyric carries them. */
    val showTranslation: Boolean = true,
)

internal fun lyricAppearanceFor(settings: AppleSettings): LyricAppearance = LyricAppearance(
    scale = settings.lyricSize.scale,
    bold = settings.lyricWeight == LyricWeight.BOLD,
    alignStart = settings.lyricAlignment == LyricAlignment.START,
    lineReveal = settings.lyricMotionStyle == LyricMotionStyle.LINE,
    showTranslation = settings.lyricTranslation,
)

/** Countdown length for the minute modes; 0 for off and end-of-track. */
internal fun sleepTimerDurationMs(mode: SleepTimerMode): Long = when (mode) {
    SleepTimerMode.MIN_15 -> 15L * 60_000L
    SleepTimerMode.MIN_30 -> 30L * 60_000L
    SleepTimerMode.MIN_60 -> 60L * 60_000L
    else -> 0L
}

/** Wall-clock remaining time for the minute sleep-timer modes, rounded up to the next second. */
internal fun formatSleepTimerRemaining(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
}

/** Short status for an active sleep timer; null when the timer is off. */
internal fun sleepTimerStatusLabel(mode: SleepTimerMode, remainingMs: Long): String? = when (mode) {
    SleepTimerMode.OFF -> null
    SleepTimerMode.END_OF_TRACK -> "播完本曲后暂停"
    else -> "剩余 ${formatSleepTimerRemaining(remainingMs)}"
}

/** Accessible label for the player's sleep-timer control. */
internal fun sleepTimerButtonDescription(timer: SleepTimerUi): String {
    val status = sleepTimerStatusLabel(timer.mode, timer.remainingMs) ?: return "睡眠定时器"
    return "睡眠定时器 · $status"
}

/** End-of-track arming completes only when the player paused because the item really ended. */
internal fun sleepTimerEndOfTrackCompleted(mode: SleepTimerMode, pausedAtEndOfItem: Boolean): Boolean =
    mode == SleepTimerMode.END_OF_TRACK && pausedAtEndOfItem

/** The real Media3 pause-at-end-of-media-item flag is armed only for end-of-track mode. */
internal fun sleepTimerArmsPauseAtEnd(mode: SleepTimerMode): Boolean = mode == SleepTimerMode.END_OF_TRACK

/**
 * Only runtime-reported stream quality is shown as "actual". These are the
 * values EmbeddedBackend derives from file size/bitrate; unknown echoes return
 * null instead of being promoted to a made-up tier.
 */
internal fun resolvedQualityLabel(value: String?): String? = when (value?.trim()?.lowercase()) {
    "128" -> "标准"
    "320" -> "高品质"
    "flac" -> "无损"
    "high" -> "高解析"
    else -> null
}

/** Landscape phones/tablets use the two-column player; portrait tablets do not. */
internal fun isWidePlayerLayout(widthDp: Int, heightDp: Int): Boolean =
    widthDp >= 600 && widthDp > heightDp

/** Vertical room reserved under the wide-layout cover for title, artist and actions. */
internal const val WIDE_COVER_INFO_RESERVED_DP = 86f
/** The wide info row may stay wider than a tiny height-limited cover to keep the title legible. */
internal const val WIDE_COVER_INFO_MIN_WIDTH_DP = 220f

/**
 * Cover edge in the two-pane landscape stage: square, limited by the left
 * column width or by the height that remains after the info row, whichever
 * is tighter; never below the 96dp floor used by the artwork slot.
 */
internal fun wideCoverSideDp(columnWidthDp: Float, columnHeightDp: Float): Float =
    minOf(columnWidthDp, columnHeightDp - WIDE_COVER_INFO_RESERVED_DP).coerceAtLeast(96f)

/**
 * Width of the title/artist/actions row under the wide cover. It follows the
 * cover edge so text and buttons line up with the artwork, but on very short
 * landscape windows it keeps a readable minimum (capped by the column width).
 */
internal fun wideInfoRowWidthDp(coverSideDp: Float, columnWidthDp: Float): Float {
    val safeColumn = columnWidthDp.coerceAtLeast(0f)
    val minWidth = minOf(WIDE_COVER_INFO_MIN_WIDTH_DP, safeColumn)
    return coverSideDp.coerceIn(minWidth, safeColumn)
}

/** Damped downward travel of the full player: 1:1 at first, asymptotically capped. */
internal fun playerPullOffset(distancePx: Float, maxDragPx: Float): Float =
    maxDragPx * tanh((distancePx / maxDragPx).coerceAtLeast(0f))

/** Inverse of [playerPullOffset]; keeps a resumed drag continuous with the spring. */
internal fun playerPullDistance(offsetPx: Float, maxDragPx: Float): Float {
    val fraction = (offsetPx / maxDragPx).coerceIn(0f, 0.98f)
    return maxDragPx * atanh(fraction)
}

/**
 * Distance alone can dismiss (deliberate pull); a flick also dismisses, but
 * only after a small real travel so a tap's noisy velocity is never enough.
 */
internal fun shouldDismissPlayer(
    distancePx: Float,
    dismissDistancePx: Float,
    releaseVelocityPxPerSec: Float,
    flingVelocityPxPerSec: Float,
    flingMinTravelPx: Float,
): Boolean = distancePx > dismissDistancePx ||
    (releaseVelocityPxPerSec > flingVelocityPxPerSec && distancePx > flingMinTravelPx)

/** True while the controller still reports a position far from the pending seek target. */
internal fun shouldKeepPendingSeek(
    actualPositionMs: Long,
    pendingSeekMs: Long,
    toleranceMs: Long = 1_200L,
): Boolean = abs(actualPositionMs.coerceAtLeast(0L) - pendingSeekMs.coerceAtLeast(0L)) > toleranceMs

/**
 * Queue playback modes in single-button cycle order. Each entry maps to one
 * real Media3 (shuffle, repeatMode) pair; random playback keeps looping the
 * shuffled queue so long playlists do not stop after one shuffled pass.
 */
enum class QueuePlaybackMode(
    val label: String,
    val shuffle: Boolean,
    val repeatMode: Int,
) {
    ORDER("顺序播放", shuffle = false, repeatMode = Player.REPEAT_MODE_OFF),
    LIST_REPEAT("列表循环", shuffle = false, repeatMode = Player.REPEAT_MODE_ALL),
    SINGLE_REPEAT("单曲循环", shuffle = false, repeatMode = Player.REPEAT_MODE_ONE),
    SHUFFLE("随机播放", shuffle = true, repeatMode = Player.REPEAT_MODE_ALL);

    /** Next mode in tap order: 顺序 → 列表循环 → 单曲循环 → 随机 → 顺序. */
    fun next(): QueuePlaybackMode = entries[(ordinal + 1) % entries.size]
}

/** Picks the mode that best matches the controller's live state. */
internal fun queuePlaybackMode(shuffle: Boolean, repeatMode: Int): QueuePlaybackMode = when {
    shuffle -> QueuePlaybackMode.SHUFFLE
    repeatMode == Player.REPEAT_MODE_ONE -> QueuePlaybackMode.SINGLE_REPEAT
    repeatMode == Player.REPEAT_MODE_ALL -> QueuePlaybackMode.LIST_REPEAT
    else -> QueuePlaybackMode.ORDER
}

/** Shared glyph for the queue mode pill and the player's queue-key badge. */
internal val QueuePlaybackMode.iconName: String
    get() = when (this) {
        QueuePlaybackMode.ORDER -> "list-music"
        QueuePlaybackMode.LIST_REPEAT -> "repeat"
        QueuePlaybackMode.SINGLE_REPEAT -> "repeat-1"
        QueuePlaybackMode.SHUFFLE -> "shuffle"
    }

/** Badge glyph on the player's queue key; null when sequential playback needs none. */
internal val QueuePlaybackMode.badgeIconName: String?
    get() = if (this == QueuePlaybackMode.ORDER) null else iconName

/** Magnet radius around the official climax start when tapping/dragging the rail. */
internal const val CLIMAX_SNAP_TOLERANCE_MS = 3_000L

/**
 * Share of the progress rail where the official climax begins, or null when
 * there is no valid range or the start sits on/beyond the track edges.
 */
internal fun climaxStartFraction(climax: SongClimax?, durationMs: Long): Float? {
    if (climax == null || !climax.isValid || durationMs <= 0L) return null
    val fraction = climax.startMs.toDouble() / durationMs.toDouble()
    if (fraction <= 0.0 || fraction >= 1.0) return null
    return fraction.toFloat()
}

/**
 * Snaps a seek target onto the official climax start when the finger lands
 * inside the magnet zone around the marker. Outside it the original target
 * stays untouched; no estimated climax is ever invented.
 */
internal fun snapToClimaxStart(
    targetMs: Long,
    climax: SongClimax?,
    toleranceMs: Long = CLIMAX_SNAP_TOLERANCE_MS,
): Long {
    if (climax == null || !climax.isValid || toleranceMs <= 0L) return targetMs
    return if (abs(targetMs - climax.startMs) <= toleranceMs) climax.startMs else targetMs
}
