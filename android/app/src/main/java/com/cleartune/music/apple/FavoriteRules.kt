package com.cleartune.music.apple

import com.cleartune.music.data.Song
import java.util.Locale

/**
 * Canonical favorite identity. A song rebuilt from the device listening
 * archive carries a synthetic `local_<HASH>` id while the same track arriving
 * from cloud/local library rows uses the plain uppercase hash as id. Both
 * share the real KuGou audio hash, so the hash is the favorite identity
 * whenever present; blank-hash rows fall back to their own id.
 */
internal fun favoriteSongKey(song: Song): String {
    val hash = song.hash.trim().uppercase(Locale.ROOT)
    if (hash.isNotEmpty()) return "H:$hash"
    val id = song.id.trim()
    return if (id.isEmpty()) "" else "I:$id"
}

/** True when two rows denote the same song for favorite matching. */
internal fun sameFavoriteSong(a: Song, b: Song): Boolean {
    if (a.id.isNotBlank() && a.id == b.id) return true
    val hash = a.hash.trim()
    return hash.isNotEmpty() && hash.equals(b.hash.trim(), ignoreCase = true)
}

internal fun isFavoriteSong(favorites: List<Song>, song: Song): Boolean =
    favorites.any { sameFavoriteSong(it, song) }

/** Prefer the complete cloud/library row over a stripped `local_` rebuild. */
private fun favoriteEntryScore(song: Song): Int {
    var score = if (song.id.startsWith("local_")) 0 else 8
    if (song.audioId.isNotBlank()) score += 4
    if (song.albumId.isNotBlank()) score += 2
    if (song.durationMs > 0L) score += 1
    if (song.coverUrl.isNotBlank()) score += 1
    return score
}

internal fun preferFavoriteEntry(existing: Song, incoming: Song): Song =
    if (favoriteEntryScore(incoming) > favoriteEntryScore(existing)) incoming else existing

/** One entry per real song; keeps the first position and the richest metadata row. */
internal fun dedupeFavoriteSongs(favorites: List<Song>): List<Song> {
    val result = ArrayList<Song>(favorites.size)
    val indexByKey = HashMap<String, Int>()
    for (song in favorites) {
        val key = favoriteSongKey(song)
        if (key.isEmpty()) {
            result += song
            continue
        }
        val existingIndex = indexByKey[key]
        if (existingIndex == null) {
            indexByKey[key] = result.size
            result += song
        } else {
            result[existingIndex] = preferFavoriteEntry(result[existingIndex], song)
        }
    }
    return result
}

/** Cleans persisted favorites (e.g. legacy `local_<HASH>` duplicates) on load. */
internal fun sanitizeFavoriteLibrary(library: LibraryData): LibraryData {
    val cleaned = dedupeFavoriteSongs(library.favorites)
    return if (cleaned == library.favorites) library else library.copy(favorites = cleaned)
}
