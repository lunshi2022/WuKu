package com.cleartune.music.apple

import com.cleartune.music.data.Song

/**
 * A collected daily recommendation becomes an ordinary private playlist.
 * Including the full real date keeps different years/days distinct.
 */
internal fun dailyCollectionTitle(date: String): String {
    val digits = date.trim()
    val label = if (digits.length == 8 && digits.all { it.isDigit() }) {
        val year = digits.substring(0, 4)
        val month = digits.substring(4, 6).trimStart('0').ifBlank { "0" }
        val day = digits.substring(6, 8).trimStart('0').ifBlank { "0" }
        "${year}年${month}月${day}日"
    } else {
        "今日"
    }
    return "每日推荐 · $label"
}

/** Complete only when every real song in this fetched daily batch is in the saved playlist mirror. */
internal fun dailyCollectionComplete(songs: List<Song>, playlist: LocalPlaylist?): Boolean {
    if (playlist == null || songs.isEmpty()) return false
    val savedIds = playlist.songs.mapTo(HashSet()) { it.id }
    return songs.all { it.id in savedIds }
}
