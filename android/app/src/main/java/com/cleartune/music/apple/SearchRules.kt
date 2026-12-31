package com.cleartune.music.apple

import com.cleartune.music.data.Song

/** Result views offered by the 搜索 page; only categories with real rows are shown. */
enum class SearchResultTab(val label: String) {
    ALL("综合"),
    ARTISTS("艺人"),
    ALBUMS("专辑"),
    SONGS("歌曲"),
}

data class SearchPartialFailure(
    val parts: List<String>,
    val message: String,
)

/**
 * Pure presentation rules for the 搜索 page. Everything is derived from what
 * the live upstream response actually returned: no invented trend heat, no
 * invented totals, and no category tab for a section that came back empty.
 */
object SearchRules {
    /** Upper bound on song pages fetched for one query (30 rows each). */
    const val MAX_SEARCH_PAGES = 50

    /** Pacing between sequential page requests (播放全部) so upstream does not reject a burst. */
    const val PREFETCH_PACING_MS = 350L
    const val PREFETCH_RETRIES = 2
    const val PREFETCH_RETRY_BASE_MS = 700L

    /** Transient upstream rejections worth retrying instead of aborting a page sequence. */
    fun shouldRetryPageRequest(code: String): Boolean =
        code == "UPSTREAM_REJECTED" || code == "EMPTY_UPSTREAM_RESPONSE"

    private val failureLabels = linkedMapOf(
        "songs" to "歌曲",
        "artists" to "艺人",
        "albums" to "专辑",
    )

    /** 综合 first, then categories in the same order as 综合: 艺人 → 专辑 → 歌曲. */
    fun tabs(hasSongs: Boolean, hasArtists: Boolean, hasAlbums: Boolean): List<SearchResultTab> = buildList {
        add(SearchResultTab.ALL)
        if (hasArtists) add(SearchResultTab.ARTISTS)
        if (hasAlbums) add(SearchResultTab.ALBUMS)
        if (hasSongs) add(SearchResultTab.SONGS)
    }

    /**
     * Song rows for a tab, paired with their original queue index.
     * 综合 renders the first song as the Top Result card, so the list below
     * skips it instead of showing the same song twice; playback still queues
     * the full [songs] list from the original index.
     */
    fun visibleSongs(tab: SearchResultTab, songs: List<Song>): List<IndexedValue<Song>> = when (tab) {
        SearchResultTab.SONGS -> songs.withIndex().toList()
        SearchResultTab.ALL -> songs.withIndex().drop(1)
        else -> emptyList()
    }

    /** Append a later page, dropping rows already present and keeping upstream order. */
    fun mergeSongs(existing: List<Song>, incoming: List<Song>): List<Song> {
        if (incoming.isEmpty()) return existing
        val seen = existing.mapTo(HashSet()) { songKey(it) }
        val merged = existing.toMutableList()
        for (song in incoming) {
            if (seen.add(songKey(song))) merged += song
        }
        return merged
    }

    private fun songKey(song: Song): String = song.id.ifBlank { song.hash }.ifBlank { "${song.title}|${song.artist}" }

    /** True while more real upstream song pages can still be requested for this result. */
    fun canLoadMore(songs: List<Song>, total: Int, nextPage: Int): Boolean =
        songs.isNotEmpty() && total > songs.size && nextPage in 2..MAX_SEARCH_PAGES

    /** Honest notice for partial source failures relevant to the active tab. */
    fun partialFailure(tab: SearchResultTab, failures: List<String>): SearchPartialFailure? {
        val relevant = failures.distinct().filter { tag ->
            when (tab) {
                SearchResultTab.ALL -> true
                SearchResultTab.SONGS -> tag == "songs"
                SearchResultTab.ARTISTS -> tag == "artists"
                SearchResultTab.ALBUMS -> tag == "albums"
            }
        }
        if (relevant.isEmpty()) return null
        val known = relevant.mapNotNull { failureLabels[it] }.distinct()
        val hasUnknown = relevant.any { it !in failureLabels }
        val parts = if (hasUnknown) known + "其他结果" else known
        val message = when {
            hasUnknown && known.isEmpty() -> "部分搜索结果未完成，结果可能不完整。"
            hasUnknown -> "${known.joinToString("、")}等部分搜索结果未完成，结果可能不完整。"
            else -> "${known.joinToString("、")}搜索未完成，结果可能不完整。"
        }
        return SearchPartialFailure(parts = parts, message = message)
    }

    /** Real upstream hot-search groups, trimmed and de-duplicated, empty groups dropped. */
    fun trendGroups(groups: List<HotGroup>): List<HotGroup> = groups.mapNotNull { group ->
        val keywords = group.keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (keywords.isEmpty()) null else group.copy(keywords = keywords)
    }

    fun trendKeywords(group: HotGroup?, limit: Int = 10): List<String> =
        group?.keywords.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(limit)

    fun scrollKey(query: String, tab: SearchResultTab): String = "$query\u0000${tab.name}"
}

/**
 * Process-memory store for search result scroll positions. SearchResults leaves
 * composition while an artist/album detail page is open, so its LazyListState
 * is disposed; this lets Back return to the row the user left instead of the
 * top of the list. Bounded so long sessions do not keep unbounded state.
 */
internal class SearchScrollMemory(private val maxEntries: Int = 24) {
    data class Position(val index: Int, val offset: Int)

    private val entries = object : LinkedHashMap<String, Position>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Position>?): Boolean = size > maxEntries
    }

    fun get(key: String): Position? = entries[key]

    fun put(key: String, index: Int, offset: Int) {
        entries[key] = Position(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun clear() = entries.clear()
}
