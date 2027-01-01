package com.cleartune.music.apple

import com.cleartune.music.data.Song

/**
 * A collected daily recommendation becomes an ordinary private playlist.
 * Keep the official KuGou naming format already used by the account's older
 * daily playlists: 每日歌曲推荐YYYYMMDD. The full real date keeps different
 * years/days distinct.
 */
internal fun dailyCollectionTitle(date: String): String {
    val digits = date.trim()
    return if (digits.length == 8 && digits.all { it.isDigit() }) {
        "每日歌曲推荐$digits"
    } else {
        "每日歌曲推荐今日"
    }
}

/**
 * Brief earlier WuKu naming (每日推荐 · YYYY年M月D日) used before the format
 * was aligned with the account's existing daily playlists. Still matched on
 * lookup so a playlist collected with it is not reported as missing.
 */
internal fun dailyLegacyCollectionTitle(date: String): String? {
    val digits = date.trim()
    if (digits.length != 8 || !digits.all { it.isDigit() }) return null
    val year = digits.substring(0, 4)
    val month = digits.substring(4, 6).trimStart('0').ifBlank { "0" }
    val day = digits.substring(6, 8).trimStart('0').ifBlank { "0" }
    return "每日推荐 · ${year}年${month}月${day}日"
}

/** Finds today's (or another day's) collected daily playlist by current or legacy name. */
internal fun dailyCollectionPlaylist(
    date: String,
    playlists: List<LocalPlaylist>,
): LocalPlaylist? {
    val title = dailyCollectionTitle(date)
    val legacy = dailyLegacyCollectionTitle(date)
    return playlists.firstOrNull { it.name == title }
        ?: legacy?.let { name -> playlists.firstOrNull { it.name == name } }
}

/** Complete only when every real song in this fetched daily batch is in the saved playlist mirror. */
internal fun dailyCollectionComplete(songs: List<Song>, playlist: LocalPlaylist?): Boolean {
    if (playlist == null || songs.isEmpty()) return false
    val savedIds = playlist.songs.mapTo(HashSet()) { it.id }
    return songs.all { it.id in savedIds }
}
