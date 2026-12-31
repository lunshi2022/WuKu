package com.cleartune.music.apple

/**
 * A switch is only a success when the stream report satisfies the requested
 * tier. "high" is the backend's bitrate-derived lossless/high-resolution
 * report, so it is at least lossless for the purpose of a lossless request.
 */
internal fun qualitySatisfies(requested: PlaybackQuality, actual: String?): Boolean {
    val value = actual?.trim()?.lowercase().orEmpty()
    return when (requested) {
        PlaybackQuality.STANDARD -> value == "128"
        PlaybackQuality.HIGH -> value == "320"
        PlaybackQuality.LOSSLESS -> value == "flac" || value == "high"
    }
}
