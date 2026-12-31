package com.cleartune.music.apple

import java.util.Locale
import kotlin.math.roundToLong

/** Lyric timing offset is a local display calibration only; official timestamps stay untouched. */
const val LYRIC_OFFSET_STEP_MS = 500L
const val LYRIC_OFFSET_MAX_MS = 1000L

/** Clamps to ±1.0 s and snaps to 0.5 s steps; zero stays exact. */
fun normalizeLyricOffsetMs(value: Long): Long {
    val clamped = value.coerceIn(-LYRIC_OFFSET_MAX_MS, LYRIC_OFFSET_MAX_MS)
    val steps = (clamped / LYRIC_OFFSET_STEP_MS.toDouble()).roundToLong()
    return (steps * LYRIC_OFFSET_STEP_MS).coerceIn(-LYRIC_OFFSET_MAX_MS, LYRIC_OFFSET_MAX_MS)
}

/** A positive offset delays lyric lines: lookup uses a smaller position than the raw audio clock. */
fun lyricDisplayPositionMs(positionMs: Long, offsetMs: Long): Long =
    (positionMs - offsetMs).coerceAtLeast(0L)

/** Tapping a lyric line seeks the real player to the matching audio time, undoing the display offset. */
fun lyricSeekTargetMs(lineTimeMs: Long, offsetMs: Long): Long =
    (lineTimeMs + offsetMs).coerceAtLeast(0L)

fun formatLyricOffsetMs(offsetMs: Long): String {
    val normalized = normalizeLyricOffsetMs(offsetMs)
    return if (normalized == 0L) "0.0s" else String.format(Locale.US, "%+.1fs", normalized / 1000.0)
}
