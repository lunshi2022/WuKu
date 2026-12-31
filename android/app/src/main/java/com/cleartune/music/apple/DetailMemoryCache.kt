package com.cleartune.music.apple

import com.cleartune.music.data.Song

/**
 * In-memory snapshot of one already-fetched detail page. Only public catalog
 * metadata is retained; nothing is persisted and signed media URLs never enter
 * this cache.
 */
internal data class DetailSnapshot(
    val songs: List<Song>,
    val total: Int,
    val meta: Playlist? = null,
    val artist: ArtistSummary? = null,
    val album: AlbumSummary? = null,
    val description: String = "",
    val hasMore: Boolean = false,
    val nextPage: Int = 2,
    val artistAlbums: List<AlbumSummary> = emptyList(),
    val artistAlbumTotal: Int = 0,
    val artistAlbumsHasMore: Boolean = false,
    val artistAlbumsNextPage: Int = 2,
)

/**
 * Small LRU cache for detail routes (artist, album, chart, remote playlist) so
 * revisiting a page already fetched in this process shows its real cover,
 * counts, songs and paging position immediately instead of re-requesting and
 * flashing the loading placeholder.
 */
internal class DetailMemoryCache(private val maxEntries: Int = 12) {
    private val entries = object : LinkedHashMap<String, DetailSnapshot>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailSnapshot>?): Boolean =
            size > maxEntries
    }

    fun get(route: DetailRoute): DetailSnapshot? = cacheKey(route)?.let { entries[it] }

    fun put(route: DetailRoute, snapshot: DetailSnapshot) {
        val key = cacheKey(route) ?: return
        // An empty successful response is not cached so a manual retry can
        // still ask upstream again when the list was transiently empty.
        if (snapshot.songs.isEmpty() && snapshot.artistAlbums.isEmpty()) return
        entries[key] = snapshot
    }

    fun remove(route: DetailRoute) {
        cacheKey(route)?.let { entries.remove(it) }
    }

    fun clear() = entries.clear()

    val size: Int get() = entries.size

    companion object {
        fun cacheKey(route: DetailRoute): String? = when (route) {
            is DetailRoute.Artist -> "artist:${route.id}"
            is DetailRoute.Album -> "album:${route.id}"
            is DetailRoute.Chart -> "chart:${route.id}"
            is DetailRoute.RemotePlaylist -> "playlist:${route.playlist.id}"
            is DetailRoute.CollectedPlaylist -> "account_playlist:${route.playlist.listId}"
            is DetailRoute.Daily, is DetailRoute.PopularPicks, is DetailRoute.Local -> null
        }
    }
}
