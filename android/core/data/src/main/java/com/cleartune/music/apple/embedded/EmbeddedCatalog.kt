package com.cleartune.music.apple.embedded

import com.cleartune.music.data.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Catalogue, search, detail and lyric operations of the embedded backend.
 * They follow the same upstream routes and data normalisation as the former
 * Node gateway; see EmbeddedBackend.kt for the transport and session parts.
 */

private fun JSONArray.toJsonObjects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

// ----------------------------------------------------------------------
// Search
// ----------------------------------------------------------------------

private fun EmbeddedBackend.searchRaw(keyword: String, type: String, page: Int, pagesize: Int): JSONObject {
    val cookie = requestCookie()
    val response = when (type) {
        "song" -> {
            val params = linkedMapOf<String, Any?>(
                "keyword" to keyword,
                "page" to page,
                "pagesize" to pagesize,
                "platform" to "AndroidFilter",
                "iscorrection" to 1,
                "privilegefilter" to 0,
                "area_code" to 1,
                "dopicfull" to 1,
            )
            call(
                KugouRequest(
                    path = "/v2/search/song",
                    params = params,
                    cookie = cookie,
                    headers = linkedMapOf("x-router" to "complexsearch.kugou.com"),
                ),
            )
        }
        "album" -> {
            val params = linkedMapOf<String, Any?>(
                "keyword" to keyword,
                "page" to page,
                "pagesize" to pagesize,
                "platform" to "AndroidFilter",
                "iscorrection" to 1,
                "category" to "1",
                "sorttype" to 0,
                "searchsong" to 0,
            )
            call(
                KugouRequest(
                    path = "/v1/search/album",
                    params = params,
                    cookie = cookie,
                    headers = linkedMapOf("x-router" to "complexsearch.kugou.com"),
                ),
            )
        }
        else -> {
            val params = linkedMapOf<String, Any?>(
                "albumhide" to 0,
                "iscorrection" to 1,
                "keyword" to keyword,
                "nocollect" to 0,
                "page" to page,
                "pagesize" to pagesize,
                "platform" to "AndroidFilter",
            )
            call(
                KugouRequest(
                    path = "/v1/search/$type",
                    params = params,
                    cookie = cookie,
                    headers = linkedMapOf("x-router" to "complexsearch.kugou.com"),
                ),
            )
        }
    }
    return assertOk(response.body, "Search ($type)")
}

private data class SearchSongBatch(val songs: List<JSONObject>, val total: Int)

/** One upstream song-search page; callers page until the reported total is covered. */
internal const val SEARCH_SONG_PAGE_SIZE = 30

private fun EmbeddedBackend.searchSongs(keyword: String, page: Int = 1, pagesize: Int = SEARCH_SONG_PAGE_SIZE): SearchSongBatch {
    val body = searchRaw(keyword, "song", page, pagesize)
    val data = body.optJSONObject("data") ?: JSONObject()
    var list: JSONArray? = null
    for (key in listOf("info", "lists", "song_list", "list")) {
        val value = data.opt(key)
        if (value is JSONArray) {
            list = value
            break
        }
    }
    if (list == null) return SearchSongBatch(emptyList(), 0)
    val songs = list.toJsonObjects()
        .map { KugouNormalize.normalizeSong(it) }
        .filter { it.optString("hash").isNotEmpty() }
    // `data.total` is the full upstream match count; [songs] is only this page.
    val total = maxOf(KugouNormalize.toSafeInt(data.opt("total"), songs.size), songs.size)
    return SearchSongBatch(songs, total)
}

private val coverSearchCache = ConcurrentHashMap<String, String>()

/**
 * Fills a missing cover from the official song search only when a result is
 * the same recording (exact title, matching artist, duration within 5s).
 * Results, including misses, are cached in memory for this process only.
 */
internal fun EmbeddedBackend.resolveCoverBySearch(title: String, artist: String, durationMs: Long): String {
    val cleanTitle = KugouNormalize.cleanText(title)
    val cleanArtist = KugouNormalize.cleanText(artist)
    if (cleanTitle.isEmpty() || cleanArtist.isEmpty() || cleanArtist == "未知歌手") return ""
    val key = "${cleanTitle.lowercase(Locale.ROOT)}|${cleanArtist.lowercase(Locale.ROOT)}|$durationMs"
    coverSearchCache[key]?.let { return it }
    if (coverSearchCache.size > 512) coverSearchCache.clear()
    val resolved = runCatching {
        val body = searchRaw("$cleanTitle $cleanArtist".take(80), "song", 1, 8)
        val data = body.optJSONObject("data")
        val list = data?.let { payload ->
            listOf("info", "lists", "song_list", "list").firstNotNullOfOrNull { payload.optJSONArray(it) }
        }
        if (list == null) "" else KugouNormalize.matchSearchCover(cleanTitle, cleanArtist, durationMs, list.toJsonObjects())
    }.getOrDefault("")
    coverSearchCache[key] = resolved
    return resolved
}

/** A single paged song search request (`/v2/search/song`), used for infinite scroll and 播放全部. */
internal fun EmbeddedBackend.searchSongPage(keyword: String, page: Int, pagesize: Int = SEARCH_SONG_PAGE_SIZE): JSONObject {
    val query = keyword.trim().take(80)
    if (query.isEmpty() || page < 1) return JSONObject().apply {
        put("ok", true)
        put("query", query)
        put("page", page)
        put("songs", JSONArray())
        put("total", 0)
    }
    val batch = searchSongs(query, page, pagesize.coerceIn(1, 100))
    return JSONObject().apply {
        put("ok", true)
        put("query", query)
        put("page", page)
        put("songs", JSONArray(batch.songs))
        put("total", batch.total)
    }
}

internal fun EmbeddedBackend.searchExplore(keyword: String): JSONObject {
    val query = keyword.trim().take(80)
    if (query.isEmpty()) return JSONObject().apply {
        put("songs", JSONArray())
        put("songTotal", 0)
        put("artists", JSONArray())
        put("albums", JSONArray())
        put("partialFailures", JSONArray())
    }
    val (songsResult, artistsResult, albumsResult) = runBlocking {
        coroutineScope {
            val songs = async(Dispatchers.IO) { runCatching { searchSongs(query) } }
            val artists = async(Dispatchers.IO) { runCatching { searchRaw(query, "author", 1, 8) } }
            val albums = async(Dispatchers.IO) { runCatching { searchRaw(query, "album", 1, 8) } }
            Triple(songs.await(), artists.await(), albums.await())
        }
    }
    if (songsResult.isFailure && artistsResult.isFailure && albumsResult.isFailure) {
        val first = songsResult.exceptionOrNull()
        throw (first as? ApiException) ?: artistsResult.exceptionOrNull() as? ApiException
            ?: ApiException("搜索暂时不可用，请稍后重试。", "SEARCH_UNAVAILABLE", 502)
    }
    val partialFailures = JSONArray()

    val songBatch = songsResult.getOrElse { SearchSongBatch(emptyList(), 0) }
    val songs = songBatch.songs
    if (songsResult.isFailure) partialFailures.put("songs")

    val artists = mutableListOf<JSONObject>()
    if (artistsResult.isSuccess) {
        runCatching {
            val body = assertOk(artistsResult.getOrThrow(), "Artist search")
            val lists = body.optJSONObject("data")?.optJSONArray("lists")
            if (lists != null) {
                for (raw in lists.toJsonObjects()) {
                    val artist = KugouNormalize.normalizeArtist(raw)
                    if (artist.optString("id").isNotEmpty() && artist.optString("name") != "未知歌手") artists += artist
                }
            }
        }.onFailure { partialFailures.put("artists") }
    } else {
        partialFailures.put("artists")
    }

    val albums = mutableListOf<JSONObject>()
    if (albumsResult.isSuccess) {
        runCatching {
            val body = assertOk(albumsResult.getOrThrow(), "Album search")
            val lists = body.optJSONObject("data")?.optJSONArray("lists")
            if (lists != null) {
                for (raw in lists.toJsonObjects()) {
                    val album = KugouNormalize.normalizeAlbum(raw)
                    if (album.optString("id").isNotEmpty() && album.optString("title") != "未知专辑") albums += album
                }
            }
        }.onFailure { partialFailures.put("albums") }
    } else {
        partialFailures.put("albums")
    }

    // The gateway reported a rejected artist/album call in partialFailures even
    // though its container returned a fulfilled promise; normalise that here.
    if (artistsResult.isSuccess && artists.isEmpty() && !artistsResult.getOrThrow().has("data")) partialFailures.put("artists")
    if (albumsResult.isSuccess && albums.isEmpty() && !albumsResult.getOrThrow().has("data")) partialFailures.put("albums")

    return JSONObject().apply {
        put("ok", true)
        put("query", query)
        put("songs", JSONArray(songs))
        put("songTotal", songBatch.total)
        put("artists", JSONArray(artists.take(8)))
        put("albums", JSONArray(albums.take(8)))
        put("partialFailures", partialFailures)
    }
}

/**
 * Resolves one artist profile by exact official name through the public
 * author search (`/v1/search/author`). Only an exact name match is
 * returned, so a cover or similarly named artist is never substituted.
 */
internal fun EmbeddedBackend.artistByName(name: String): JSONObject {
    val query = KugouNormalize.cleanText(name).take(60)
    if (query.isEmpty()) return JSONObject().put("found", false)
    val body = assertOk(searchRaw(query, "author", 1, 10), "Artist search")
    val rows = body.optJSONObject("data")?.optJSONArray("lists")?.toJsonObjects().orEmpty()
    val artist = KugouNormalize.pickExactArtist(rows, query)
    return JSONObject().apply {
        put("found", artist != null)
        artist?.let { put("artist", it) }
    }
}

// ----------------------------------------------------------------------
// Search suggestions (public search-tip service)
// ----------------------------------------------------------------------

/**
 * Real input suggestions from the public search-tip service
 * (`/v2/getSearchTip`). Only hints returned by upstream are surfaced; local
 * history matching remains a separate fallback in the search page.
 */
internal fun EmbeddedBackend.searchSuggest(keyword: String): JSONObject {
    val query = keyword.trim().take(80)
    if (query.isEmpty()) return JSONObject().apply {
        put("query", query)
        put("suggestions", JSONArray())
    }
    val params = linkedMapOf<String, Any?>(
        "keyword" to query,
        "AlbumTipCount" to 10,
        "CorrectTipCount" to 10,
        "MVTipCount" to 10,
        "MusicTipCount" to 10,
        "radiotip" to 1,
    )
    val body = assertOk(
        call(
            KugouRequest(
                path = "/v2/getSearchTip",
                params = params,
                cookie = requestCookie(),
                headers = linkedMapOf("x-router" to "searchtip.kugou.com"),
            ),
        ).body,
        "Search suggest",
    )
    val seen = LinkedHashSet<String>()

    fun addHint(value: Any?) {
        val text = KugouNormalize.cleanText(value)
        if (text.isNotEmpty() && text.length <= 60) seen.add(text)
    }

    fun hintsFromRows(rows: JSONArray?): List<String> {
        if (rows == null) return emptyList()
        val result = mutableListOf<String>()
        for (item in rows.toJsonObjects()) {
            val hint = KugouNormalize.cleanText(
                KugouNormalize.pick(item, "HintInfo", "hintInfo", "hint", "keyword", "Keyword", "name", "Name"),
            )
            if (hint.isNotEmpty()) result += hint
        }
        return result
    }

    fun hintsFromGroup(group: JSONObject): List<String> {
        val rows = group.optJSONArray("RecordDatas")
            ?: group.optJSONArray("recordDatas")
            ?: group.optJSONArray("list")
            ?: group.optJSONArray("info")
        return hintsFromRows(rows).ifEmpty {
            val direct = KugouNormalize.cleanText(KugouNormalize.pick(group, "HintInfo", "hint", "keyword", "Keyword", "name"))
            if (direct.isNotEmpty()) listOf(direct) else emptyList()
        }
    }

    val dataValue = body.opt("data")
    if (dataValue is JSONArray) {
        val groups = dataValue.toJsonObjects()
        val primary = groups.firstOrNull()?.let(::hintsFromGroup).orEmpty()
        val source = if (primary.isNotEmpty()) primary else groups.drop(1).flatMap(::hintsFromGroup)
        source.forEach(::addHint)
    }
    if (seen.isEmpty()) {
        val containers = listOfNotNull(dataValue as? JSONObject, body)
        for (container in containers) {
            for (key in listOf("music", "songs", "correct", "suggest", "tips", "lists", "info", "records")) {
                val array = container.optJSONArray(key) ?: continue
                hintsFromRows(array).forEach(::addHint)
                if (seen.isNotEmpty()) break
            }
            if (seen.isNotEmpty()) break
        }
    }
    if (seen.isEmpty()) {
        val groups = (dataValue as? JSONObject)?.let { obj ->
            val direct = hintsFromRows(obj.optJSONArray("RecordDatas"))
            if (direct.isNotEmpty()) listOf(obj) else emptyList()
        }.orEmpty()
        groups.forEach { group -> hintsFromGroup(group).forEach(::addHint) }
    }
    return JSONObject().apply {
        put("query", query)
        put("suggestions", JSONArray(seen.take(10)))
    }
}

// ----------------------------------------------------------------------
// Artist / album detail pages
// ----------------------------------------------------------------------

private val NUMERIC_ID = Regex("^\\d{1,20}$")

/** `/kmr/v1/audio_group/author` accepts up to 100 rows per page. */
internal const val ARTIST_SONGS_PAGE_SIZE = 100

/** `/kmr/v1/author/albums` returns up to 30 albums per page in the reference module. */
internal const val ARTIST_ALBUMS_PAGE_SIZE = 30

/** `/v1/album_audio/lite` accepts up to 50 rows per page; larger values are rejected upstream. */
internal const val ALBUM_TRACKS_PAGE_SIZE = 50

private const val MAX_CATALOG_PAGE = 1000

private fun JSONObject.optionalArray(key: String): JSONArray? = opt(key) as? JSONArray

private fun safeTotal(primary: Any?, fallback: Any?, loaded: Int): Int {
    val first = KugouNormalize.toSafeInt(primary, -1)
    if (first >= 0) return maxOf(first, loaded)
    val second = KugouNormalize.toSafeInt(fallback, -1)
    return if (second >= 0) maxOf(second, loaded) else loaded
}

private fun reportedTotal(primary: Any?, fallback: Any?): Int? {
    val first = KugouNormalize.toSafeInt(primary, -1)
    if (first >= 0) return first
    val second = KugouNormalize.toSafeInt(fallback, -1)
    return second.takeIf { it >= 0 }
}

private fun EmbeddedBackend.requireCatalogPage(page: Int) {
    if (page !in 1..MAX_CATALOG_PAGE) badRequest("页码无效。", "INVALID_PAGE")
}

/**
 * One page of an artist's hot songs. The public upstream caps `pagesize` at
 * 100; `total` is the full upstream count and `hasMore` follows the raw page
 * size (before unplayable rows are filtered), so a short last page ends the
 * list instead of letting a filtered row hide the real end.
 */
internal fun EmbeddedBackend.artistSongsPage(
    authorId: String,
    page: Int,
    pageSize: Int = ARTIST_SONGS_PAGE_SIZE,
): JSONObject {
    val id = authorId.trim()
    if (!NUMERIC_ID.matches(id)) badRequest("艺人标识无效。", "INVALID_ARTIST_ID")
    requireCatalogPage(page)
    if (pageSize !in 1..ARTIST_SONGS_PAGE_SIZE) badRequest("每页数量无效。", "INVALID_PAGE_SIZE")
    val cookie = requestCookie()
    val mid = cookie["KUGOU_API_MID"].orEmpty()
    val clienttime = (System.currentTimeMillis() / 1000L).toString()

    val songBody = assertOk(
        call(
            KugouRequest(
                baseUrl = "https://openapi.kugou.com",
                path = "/kmr/v1/audio_group/author",
                method = "POST",
                params = linkedMapOf("clienttime" to clienttime),
                data = JSONObject().apply {
                    put("appid", KugouCrypto.APP_ID)
                    put("clientver", KugouCrypto.CLIENT_VER)
                    put("mid", mid)
                    put("clienttime", clienttime)
                    put("key", KugouCrypto.paramsKey(clienttime))
                    put("author_id", id)
                    put("pagesize", pageSize)
                    put("page", page)
                    put("sort", 1)
                    put("area_code", "all")
                },
                cookie = cookie,
                headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "220"),
            ),
        ).body,
        "Artist songs",
    )
    val songData = songBody.opt("data")
    val rows: List<JSONObject> = when (songData) {
        is JSONArray -> songData.toJsonObjects()
        is JSONObject -> songData.optJSONArray("songs")?.toJsonObjects()
            ?: songData.optJSONArray("lists")?.toJsonObjects()
            ?: emptyList()
        else -> emptyList()
    }
    val songs = JSONArray()
    for (raw in rows) {
        val song = KugouNormalize.normalizeSong(raw)
        if (song.optString("hash").isNotEmpty()) songs.put(song)
    }
    val dataTotal = (songData as? JSONObject)?.opt("total")
    val reported = reportedTotal(songBody.opt("total"), dataTotal)
    val total = safeTotal(songBody.opt("total"), dataTotal, songs.length())
    val hasMore = catalogPageHasMore(page, pageSize, reported, rows.size)
    return JSONObject().apply {
        put("ok", true)
        put("songs", songs)
        put("total", total)
        put("page", page)
        put("pageSize", pageSize)
        put("hasMore", hasMore)
    }
}

/**
 * Artist profile (`/kmr/v3/author`) and the first page of hot songs
 * (`/kmr/v1/audio_group/author`). Both are public catalogue reads; the
 * returned counts are the upstream's real totals and the paging flags are
 * carried through to the detail page.
 */
internal fun EmbeddedBackend.artistCatalog(authorId: String): JSONObject {
    val id = authorId.trim()
    if (!NUMERIC_ID.matches(id)) badRequest("艺人标识无效。", "INVALID_ARTIST_ID")
    val cookie = requestCookie()

    val (detailResult, firstPageResult, albumsResult) = runBlocking {
        coroutineScope {
            val detail = async(Dispatchers.IO) {
                runCatching {
                    assertOk(
                        call(
                            KugouRequest(
                                path = "/kmr/v3/author",
                                method = "POST",
                                data = JSONObject().apply { put("author_id", id) },
                                cookie = cookie,
                                headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "36"),
                            ),
                        ).body,
                        "Artist detail",
                    )
                }
            }
            val firstPage = async(Dispatchers.IO) {
                runCatching { artistSongsPage(id, page = 1, pageSize = ARTIST_SONGS_PAGE_SIZE) }
            }
            val albums = async(Dispatchers.IO) {
                runCatching { artistAlbumsPage(id, page = 1, pageSize = ARTIST_ALBUMS_PAGE_SIZE) }
            }
            Triple(detail.await(), firstPage.await(), albums.await())
        }
    }
    val detailBody = detailResult.getOrThrow()
    val rawArtist = detailBody.optJSONObject("data")
        ?: throw ApiException("歌手资料暂时不可用，请稍后重试。", "ARTIST_DETAIL_UNAVAILABLE", 502)
    val artist = KugouNormalize.normalizeArtist(rawArtist)
    val firstPage = firstPageResult.getOrThrow()
    val firstAlbums = albumsResult.getOrNull()
    return JSONObject().apply {
        put("ok", true)
        put("artist", artist)
        put("songs", firstPage.getJSONArray("songs"))
        put("total", firstPage.getInt("total"))
        put("page", 1)
        put("pageSize", ARTIST_SONGS_PAGE_SIZE)
        put("hasMore", firstPage.getBoolean("hasMore"))
        put("albums", firstAlbums?.optJSONArray("albums") ?: JSONArray())
        put("albumTotal", firstAlbums?.optInt("total", 0) ?: 0)
        put("albumsHasMore", firstAlbums?.optBoolean("hasMore", false) ?: false)
        put("albumsFailed", albumsResult.isFailure)
    }
}

/**
 * One page of an artist's albums (`/kmr/v1/author/albums`, newest first).
 * The response carries upstream's album list and total; rows are mapped by
 * [KugouNormalize.normalizeAlbum] so `cover` (a bare filename upstream) never
 * replaces the real `sizable_cover` URL.
 */
internal fun EmbeddedBackend.artistAlbumsPage(
    authorId: String,
    page: Int,
    pageSize: Int = ARTIST_ALBUMS_PAGE_SIZE,
): JSONObject {
    val id = authorId.trim()
    if (!NUMERIC_ID.matches(id)) badRequest("艺人标识无效。", "INVALID_ARTIST_ID")
    requireCatalogPage(page)
    if (pageSize !in 1..ARTIST_ALBUMS_PAGE_SIZE) badRequest("每页数量无效。", "INVALID_PAGE_SIZE")
    val body = assertOk(
        call(
            KugouRequest(
                path = "/kmr/v1/author/albums",
                method = "POST",
                data = JSONObject().apply {
                    put("author_id", id)
                    put("pagesize", pageSize)
                    put("page", page)
                    put("sort", 1)
                    put("category", 1)
                    put("area_code", "all")
                },
                cookie = requestCookie(),
                headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "36"),
            ),
        ).body,
        "Artist albums",
    )
    val payload = body.opt("data")
    val rows: List<JSONObject> = when (payload) {
        is JSONArray -> payload.toJsonObjects()
        is JSONObject -> (payload.optJSONArray("lists")
            ?: payload.optJSONArray("albums")
            ?: payload.optJSONArray("info")
            ?: JSONArray()).toJsonObjects()
        else -> emptyList()
    }
    val albums = JSONArray()
    for (raw in rows) {
        val album = KugouNormalize.normalizeAlbum(raw)
        if (album.optString("id").isNotEmpty() && album.optString("title") != "未知专辑") albums.put(album)
    }
    val payloadObject = payload as? JSONObject
    val reported = reportedTotal(payloadObject?.opt("total"), body.opt("total"))
    val total = safeTotal(payloadObject?.opt("total"), body.opt("total"), albums.length())
    return JSONObject().apply {
        put("ok", true)
        put("albums", albums)
        put("total", total)
        put("page", page)
        put("pageSize", pageSize)
        put("hasMore", catalogPageHasMore(page, pageSize, reported, rows.size))
    }
}

/**
 * One ordered page of an album's tracks. The upstream rejects page sizes
 * above 50, so this layer enforces that real limit before the request.
 */
internal fun EmbeddedBackend.albumTracksPage(
    albumId: String,
    page: Int,
    pageSize: Int = ALBUM_TRACKS_PAGE_SIZE,
): JSONObject {
    val id = albumId.trim()
    if (!NUMERIC_ID.matches(id)) badRequest("专辑标识无效。", "INVALID_ALBUM_ID")
    requireCatalogPage(page)
    if (pageSize !in 1..ALBUM_TRACKS_PAGE_SIZE) badRequest("每页数量无效。", "INVALID_PAGE_SIZE")
    val cookie = requestCookie()
    val trackBody = assertOk(
        call(
            KugouRequest(
                path = "/v1/album_audio/lite",
                method = "POST",
                data = JSONObject().apply {
                    put("album_id", id)
                    put("is_buy", "")
                    put("page", page)
                    put("pagesize", pageSize)
                },
                cookie = cookie,
                headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "255"),
            ),
        ).body,
        "Album songs",
    )
    val payload = trackBody.optJSONObject("data")
    val rows = payload?.optionalArray("songs") ?: trackBody.optionalArray("songs") ?: JSONArray()
    val songs = JSONArray()
    for (raw in rows.toJsonObjects()) {
        val song = KugouNormalize.normalizeSong(raw)
        if (song.optString("hash").isNotEmpty()) songs.put(song)
    }
    val reported = reportedTotal(payload?.opt("total"), trackBody.opt("total"))
    val total = safeTotal(payload?.opt("total"), trackBody.opt("total"), songs.length())
    val hasMore = catalogPageHasMore(page, pageSize, reported, rows.length())
    return JSONObject().apply {
        put("ok", true)
        put("songs", songs)
        put("total", total)
        put("page", page)
        put("pageSize", pageSize)
        put("hasMore", hasMore)
    }
}

/**
 * Album metadata (`/kmr/v2/albums`) and its ordered track page
 * (`/v1/album_audio/lite`). A successful response with no album record is
 * surfaced as an unavailable-detail error rather than inventing a page.
 */
internal fun EmbeddedBackend.albumCatalog(albumId: String): JSONObject {
    val id = albumId.trim()
    if (!NUMERIC_ID.matches(id)) badRequest("专辑标识无效。", "INVALID_ALBUM_ID")

    val (detailResult, firstPageResult) = runBlocking {
        coroutineScope {
            val detail = async(Dispatchers.IO) {
                runCatching {
                    assertOk(
                        call(
                            KugouRequest(
                                path = "/kmr/v2/albums",
                                method = "POST",
                                data = JSONObject().apply {
                                    put("data", JSONArray().put(JSONObject().put("album_id", id)))
                                    put("is_buy", 0)
                                    put(
                                        "fields",
                                        "album_id,album_name,publish_date,sizable_cover,intro,language,is_publish,heat,type,quality,authors,exclusive,author_name,trans_param",
                                    )
                                },
                                cookie = requestCookie(),
                                headers = linkedMapOf("x-router" to "openapi.kugou.com", "kg-tid" to "255"),
                            ),
                        ).body,
                        "Album detail",
                    )
                }
            }
            val firstPage = async(Dispatchers.IO) {
                runCatching { albumTracksPage(id, page = 1, pageSize = ALBUM_TRACKS_PAGE_SIZE) }
            }
            detail.await() to firstPage.await()
        }
    }
    val detailBody = detailResult.getOrThrow()
    val rawAlbum = when (val payload = detailBody.opt("data")) {
        is JSONArray -> payload.optJSONObject(0)
        is JSONObject -> payload
        else -> null
    } ?: throw ApiException("专辑资料暂时不可用，请稍后重试。", "ALBUM_DETAIL_UNAVAILABLE", 502)
    val album = KugouNormalize.normalizeAlbum(rawAlbum)
    val firstPage = firstPageResult.getOrThrow()
    album.put("songCount", firstPage.getInt("total"))
    return JSONObject().apply {
        put("ok", true)
        put("album", album)
        put("songs", firstPage.getJSONArray("songs"))
        put("total", firstPage.getInt("total"))
        put("page", 1)
        put("pageSize", ALBUM_TRACKS_PAGE_SIZE)
        put("hasMore", firstPage.getBoolean("hasMore"))
    }
}

// ----------------------------------------------------------------------
// 新发现 → 排行榜: the live KuGou rank page feed, plus hot searches that
// remain the data source of the separate Search tab's trend list.
// ----------------------------------------------------------------------

private fun EmbeddedBackend.charts(): JSONArray {
    val response = call(
        KugouRequest(
            path = "/ocean/v6/rank/list",
            params = linkedMapOf("plat" to 2, "withsong" to 1, "parentid" to 0),
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "Charts")
    val info = body.optJSONObject("data")?.optJSONArray("info") ?: JSONArray()
    val result = JSONArray()
    for (raw in info.toJsonObjects()) {
        val chart = KugouNormalize.normalizeChart(raw)
        if (Regex("^\\d+$").matches(chart.optString("id")) && chart.optString("title").isNotEmpty()) result.put(chart)
    }
    return result
}

// Home's 「专属推荐」 section still needs the official recommended playlists. The rank page stopped
// consuming them, but clearing this feed also erased the home section, so keep it as its own read.
private fun EmbeddedBackend.featuredPlaylists(): JSONArray {
    val cookie = requestCookie()
    val dateTime = (System.currentTimeMillis() / 1000L).toString()
    val specialRecommend = JSONObject().apply {
        put("withtag", 1)
        put("withsong", 1)
        put("sort", 1)
        put("ugc", 1)
        put("is_selected", 0)
        put("withrecommend", 1)
        put("area_code", 1)
        put("categoryid", 0)
    }
    val userId: Any = cookie["userid"]?.takeIf { it.isNotEmpty() } ?: 0
    val data = JSONObject().apply {
        put("appid", KugouCrypto.APP_ID)
        put("mid", cookie["KUGOU_API_MID"].orEmpty())
        put("clientver", KugouCrypto.CLIENT_VER)
        put("platform", "android")
        put("clienttime", dateTime)
        put("userid", userId)
        put("module_id", 1)
        put("page", 1)
        put("pagesize", 12)
        put("key", KugouCrypto.paramsKey(dateTime))
        put("special_recommend", specialRecommend)
        put("req_multi", 1)
        put("retrun_min", 5)
        put("return_special_falg", 1)
    }
    val response = call(
        KugouRequest(
            path = "/v2/special_recommend",
            method = "POST",
            data = data,
            cookie = cookie,
            headers = linkedMapOf("x-router" to "specialrec.service.kugou.com"),
        ),
    )
    val body = assertOk(response.body, "Featured playlists")
    val list = body.optJSONObject("data")?.optJSONArray("special_list") ?: JSONArray()
    val result = JSONArray()
    for (raw in list.toJsonObjects()) {
        // `special_list.pic` is the creator's avatar, not the playlist cover.
        val playlist = KugouNormalize.normalizePlaylist(raw, includePicFallback = false)
        if (playlist.optString("id").isNotEmpty()) result.put(playlist)
    }
    return result
}

private fun EmbeddedBackend.hotSearches(): JSONArray {
    val response = call(
        KugouRequest(
            path = "/api/v3/search/hot_tab",
            params = linkedMapOf("navid" to 1, "plat" to 2),
            cookie = requestCookie(),
            headers = linkedMapOf("x-router" to "msearch.kugou.com"),
        ),
    )
    val body = assertOk(response.body, "Hot searches")
    return KugouNormalize.normalizeHotGroups(body)
}

internal fun EmbeddedBackend.browse(): JSONObject {
    val results = runBlocking {
        coroutineScope {
            val chartsJob = async(Dispatchers.IO) { runCatching { charts() } }
            val playlistsJob = async(Dispatchers.IO) { runCatching { featuredPlaylists() } }
            val hotGroupsJob = async(Dispatchers.IO) { runCatching { hotSearches() } }
            Triple(chartsJob.await(), playlistsJob.await(), hotGroupsJob.await())
        }
    }
    val charts = results.first.getOrNull()
    val playlists = results.second.getOrNull()
    val hotGroups = results.third.getOrNull()
    val failed = listOfNotNull(
        "charts".takeIf { results.first.isFailure },
        "playlists".takeIf { results.second.isFailure },
        "hotGroups".takeIf { results.third.isFailure },
    )
    val firstError = (results.first.exceptionOrNull() ?: results.second.exceptionOrNull() ?: results.third.exceptionOrNull())
    if (charts == null && hotGroups == null) {
        throw (firstError as? ApiException) ?: ApiException("排行榜暂时不可用，请稍后重试。", "BROWSE_UNAVAILABLE", 502)
    }
    return JSONObject().apply {
        put("ok", true)
        put("source", "kugou-upstream")
        put("charts", charts ?: JSONArray())
        put("playlists", playlists ?: JSONArray())
        put("hotGroups", hotGroups ?: JSONArray())
        put("partialFailures", KugouNormalize.jsonArrayOfStrings(failed))
    }
}

// ----------------------------------------------------------------------
// Chart and playlist details
// ----------------------------------------------------------------------

/** `/openapi/kmr/v2/rank/audio` returns up to 100 ranked rows per page. */
internal const val CHART_SONGS_PAGE_SIZE = 100

/** `/pubsongs/v2/get_other_list_file_nofilt` returns at most 300 rows; 200 keeps pages comfortably bounded. */
internal const val PLAYLIST_TRACKS_PAGE_SIZE = 200

internal fun EmbeddedBackend.chart(
    rankid: String,
    page: Int,
    pageSize: Int = CHART_SONGS_PAGE_SIZE,
): JSONObject {
    val id = rankid.trim()
    if (!Regex("^\\d{1,12}$").matches(id)) badRequest("排行榜标识无效。", "INVALID_CHART_ID")
    requireCatalogPage(page)
    if (pageSize !in 1..CHART_SONGS_PAGE_SIZE) badRequest("每页数量无效。", "INVALID_PAGE_SIZE")
    val data = JSONObject().apply {
        put("show_portrait_mv", 1)
        put("show_type_total", 1)
        put("filter_original_remarks", 1)
        put("area_code", 1)
        put("pagesize", pageSize)
        put("rank_cid", 0)
        put("type", 1)
        put("page", page)
        put("rank_id", id.toLong())
    }
    val response = call(
        KugouRequest(
            path = "/openapi/kmr/v2/rank/audio",
            method = "POST",
            data = data,
            cookie = requestCookie(),
            headers = linkedMapOf("kg-tid" to "369"),
        ),
    )
    val body = assertOk(response.body, "Chart songs")
    val payload = body.optJSONObject("data") ?: JSONObject()
    val list = when {
        payload.opt("songlist") is JSONArray -> payload.getJSONArray("songlist")
        payload.opt("songs") is JSONArray -> payload.getJSONArray("songs")
        else -> JSONArray()
    }
    val reported = reportedTotal(payload.opt("total"), body.opt("total"))
    val total = safeTotal(payload.opt("total"), body.opt("total"), list.length())
    val songs = JSONArray()
    for (raw in list.toJsonObjects()) {
        val song = KugouNormalize.normalizeSong(raw)
        if (song.optString("hash").isNotEmpty()) songs.put(song)
    }
    return JSONObject().apply {
        put("ok", true)
        put("id", id)
        put("total", total)
        put("songs", songs)
        put("page", page)
        put("pageSize", pageSize)
        put("hasMore", catalogPageHasMore(page, pageSize, reported, list.length()))
    }
}

internal fun EmbeddedBackend.playlist(
    globalCollectionId: String,
    page: Int,
    pageSize: Int = PLAYLIST_TRACKS_PAGE_SIZE,
): JSONObject {
    val id = globalCollectionId.trim()
    if (!Regex("^collection_\\d+_\\d+_\\d+_\\d+$").matches(id)) badRequest("歌单标识无效。", "INVALID_PLAYLIST_ID")
    requireCatalogPage(page)
    if (pageSize !in 1..PLAYLIST_TRACKS_PAGE_SIZE) badRequest("每页数量无效。", "INVALID_PAGE_SIZE")
    val beginIndex = (page - 1).toLong() * pageSize.toLong()
    val params = linkedMapOf<String, Any?>(
        "area_code" to 1,
        "begin_idx" to beginIndex,
        "plat" to 1,
        "type" to 1,
        "mode" to 1,
        "personal_switch" to 1,
        "extend_fields" to "abtags,hot_cmt,popularization",
        "pagesize" to pageSize,
        "global_collection_id" to id,
    )
    val response = call(
        KugouRequest(
            path = "/pubsongs/v2/get_other_list_file_nofilt",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "Playlist tracks")
    val payload = body.optJSONObject("data") ?: JSONObject()
    val list = when {
        payload.opt("songs") is JSONArray -> payload.getJSONArray("songs")
        payload.opt("songlist") is JSONArray -> payload.getJSONArray("songlist")
        else -> JSONArray()
    }
    val reported = reportedTotal(payload.opt("count"), payload.opt("total") ?: body.opt("total"))
    val total = safeTotal(payload.opt("count"), payload.opt("total") ?: body.opt("total"), list.length())
    val songs = JSONArray()
    for (raw in list.toJsonObjects()) {
        val song = KugouNormalize.normalizeSong(raw)
        if (song.optString("hash").isNotEmpty()) songs.put(song)
    }
    val playlist = payload.optJSONObject("list_info")?.let { KugouNormalize.normalizePlaylist(it) }
    return JSONObject().apply {
        put("ok", true)
        put("id", id)
        put("total", total)
        put("songs", songs)
        put("page", page)
        put("pageSize", pageSize)
        put("hasMore", catalogPageHasMore(page, pageSize, reported, list.length()))
        if (playlist != null) put("playlist", playlist)
    }
}

// ----------------------------------------------------------------------
// KRC / LRC lyrics
// ----------------------------------------------------------------------

private fun normalizeForMatch(value: String?): String =
    (value ?: "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/**
 * Ranks plausible lyric candidates best-first instead of committing to a
 * single one: an artist-exact match can still turn out to be an untimed
 * plain-text lyric, so the caller tries candidates in order until one yields
 * displayable timed lines. Ties keep the upstream order.
 */
internal fun rankLyricCandidates(
    candidates: List<JSONObject>,
    title: String,
    artist: String,
    durationMs: Long,
): List<JSONObject> {
    val wantedTitle = normalizeForMatch(title)
    val wantedArtist = normalizeForMatch(artist)
    val scored = mutableListOf<Pair<JSONObject, Int>>()
    for (raw in candidates) {
        if (!KugouNormalize.truthy(raw.opt("id")) || !KugouNormalize.truthy(raw.opt("accesskey"))) continue
        val candidateTitle = normalizeForMatch(KugouNormalize.cleanText(raw.opt("song")))
        val candidateArtist = normalizeForMatch(KugouNormalize.cleanText(raw.opt("singer")))
        if (candidateTitle.isEmpty() || wantedTitle.isEmpty()) continue
        var titleScore = 0
        if (candidateTitle == wantedTitle) {
            titleScore = 55
        } else if (candidateTitle.contains(wantedTitle) || wantedTitle.contains(candidateTitle)) {
            titleScore = 40
        } else {
            val wantedTokens = wantedTitle.split(" ").filter { it.isNotEmpty() }.toSet()
            val candidateTokens = candidateTitle.split(" ").filter { it.isNotEmpty() }.toSet()
            val shared = wantedTokens.count { it in candidateTokens }
            if (shared > 0) titleScore = (30.0 * shared / maxOf(wantedTokens.size, candidateTokens.size)).roundToInt()
        }
        if (titleScore == 0) continue
        var artistScore = 0
        if (wantedArtist.isNotEmpty() && candidateArtist.isNotEmpty()) {
            if (candidateArtist == wantedArtist || candidateArtist.contains(wantedArtist) || wantedArtist.contains(candidateArtist)) {
                artistScore = 25
            } else {
                val wantedTokens = wantedArtist.split(" ").filter { it.isNotEmpty() }
                val candidateTokens = candidateArtist.split(" ").filter { it.isNotEmpty() }
                if (wantedTokens.any { it in candidateTokens }) artistScore = 12
            }
        }
        var durationScore = 0
        val candidateDuration = KugouNormalize.numberValue(raw.opt("duration"))?.takeIf { it.isFinite() }?.toLong() ?: 0L
        if (durationMs > 0 && candidateDuration > 0) {
            val diff = abs(candidateDuration - durationMs)
            durationScore = when {
                diff <= 3000 -> 25
                diff <= 10000 -> 12
                diff <= 25000 -> 4
                else -> -8
            }
        }
        val score = titleScore + artistScore + durationScore
        if (score >= 45) scored += raw to score
    }
    return scored.sortedByDescending { it.second }.map { it.first }
}

private fun EmbeddedBackend.isValidPayload(body: JSONObject): Boolean {
    if (body.length() == 0) return false
    val status = KugouNormalize.numberValue(body.opt("status"))
    val errorCode = KugouNormalize.toSafeLong(body.opt("error_code"), 0L)
    return !((status != null && status == 0.0) || errorCode != 0L)
}

private fun EmbeddedBackend.fetchLyricBody(candidate: JSONObject, format: String): JSONObject? {
    val params = linkedMapOf<String, Any?>(
        "ver" to 1,
        "client" to "android",
        "id" to candidate.opt("id"),
        "accesskey" to candidate.opt("accesskey"),
        "fmt" to format,
        "charset" to "utf8",
    )
    val response = call(
        KugouRequest(
            baseUrl = "https://lyrics.kugou.com",
            path = "/download",
            params = params,
            cookie = requestCookie(),
        ),
    )
    if (!isValidPayload(response.body)) return null
    return response.body
}

private fun decodeLyricContent(body: JSONObject, format: String): String {
    val content = KugouNormalize.truthy(body.opt("content"))?.let { KugouNormalize.cleanText(body.opt("content")) }.orEmpty()
    if (content.isEmpty()) return ""
    val contentType = KugouNormalize.numberValue(body.opt("contenttype"))
    return if (format == "lrc" || contentType == null || contentType != 0.0) {
        KugouCrypto.base64DecodeUtf8(content)
    } else {
        KugouCrypto.decodeKrcBase64(content)
    }
}

private fun lyricsJson(
    available: Boolean,
    lines: List<TimedLine>,
    reason: String = "",
    lyricId: String = "",
    format: String = "",
): JSONObject {
    val array = JSONArray()
    for (line in lines) array.put(KugouLyrics.lineToJson(line))
    return JSONObject().apply {
        put("ok", true)
        put("available", available)
        put("lines", array)
        put("reason", reason)
        put("lyricId", lyricId)
        put("format", format)
    }
}

private const val MAX_LYRIC_CANDIDATES = 5

/** Tries word-timed KRC first, then LRC, for one ranked search candidate. */
private fun EmbeddedBackend.fetchLyricsForCandidate(
    candidate: JSONObject,
    title: String,
    artist: String,
): JSONObject {
    val krcResult = runCatching {
        val body = fetchLyricBody(candidate, "krc") ?: return@runCatching null
        val decoded = decodeLyricContent(body, "krc")
        val lines = KugouLyrics.displayableForTrack(KugouLyrics.parseKrc(decoded), title, artist)
        if (lines.isEmpty()) {
            null
        } else {
            lyricsJson(
                available = true,
                lines = lines,
                lyricId = KugouCrypto.jsString(candidate.opt("id")),
                format = "krc",
            )
        }
    }.getOrNull()
    if (krcResult != null) return krcResult

    return runCatching {
        val body = fetchLyricBody(candidate, "lrc") ?: return@runCatching null
        val decoded = decodeLyricContent(body, "lrc")
        val parsed = KugouLyrics.parseLrc(decoded)
        if (parsed.isEmpty()) {
            return@runCatching lyricsJson(false, emptyList(), reason = "EMPTY")
        }
        val lines = KugouLyrics.displayableForTrack(parsed, title, artist)
        if (lines.isEmpty()) {
            return@runCatching lyricsJson(false, emptyList(), reason = "CREDITS_ONLY")
        }
        lyricsJson(
            available = true,
            lines = lines,
            lyricId = KugouCrypto.jsString(candidate.opt("id")),
            format = "lrc",
        )
    }.getOrNull() ?: lyricsJson(false, emptyList(), reason = "FETCH_FAILED")
}

internal fun EmbeddedBackend.lyricsFor(
    titleInput: String,
    artistInput: String,
    hash: String,
    albumAudioId: String,
    durationMs: Long,
): JSONObject {
    val title = titleInput.trim()
    if (title.isEmpty()) return lyricsJson(false, emptyList(), reason = "NOT_REQUESTED")
    val artist = artistInput.trim()
    val queries = listOf("$title $artist".trim(), title).distinct()
    var fallbackReason: String? = null
    for (keywords in queries) {
        val ranked = runCatching {
            val params = linkedMapOf<String, Any?>(
                "album_audio_id" to (KugouNormalize.numberValue(albumAudioId)?.takeIf { it.isFinite() }?.toLong() ?: 0L),
                "appid" to KugouCrypto.APP_ID,
                "clientver" to KugouCrypto.CLIENT_VER,
                "duration" to durationMs,
                "hash" to hash,
                "keyword" to keywords,
                "lrctxt" to 1,
                "man" to "yes",
            )
            val response = call(
                KugouRequest(
                    baseUrl = "https://lyrics.kugou.com",
                    path = "/v1/search",
                    params = params,
                    cookie = requestCookie(),
                    clearDefaultParams = true,
                ),
            )
            if (!isValidPayload(response.body)) return@runCatching emptyList()
            val body = response.body
            val all = mutableListOf<JSONObject>()
            body.optJSONArray("candidates")?.toJsonObjects()?.let { all += it }
            body.optJSONArray("ai_candidates")?.toJsonObjects()?.let { all += it }
            rankLyricCandidates(all, title, artist, durationMs)
        }.getOrDefault(emptyList())
        for (selected in ranked.take(MAX_LYRIC_CANDIDATES)) {
            val result = fetchLyricsForCandidate(selected, title, artist)
            if (result.optBoolean("available", false)) return result
            val reason = result.optString("reason")
            if (fallbackReason == null && reason.isNotEmpty()) fallbackReason = reason
        }
    }
    return lyricsJson(false, emptyList(), reason = fallbackReason ?: "NOT_FOUND")
}
