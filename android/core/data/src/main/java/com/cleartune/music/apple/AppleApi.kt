package com.cleartune.music.apple

import com.cleartune.music.apple.embedded.EmbeddedBackend
import com.cleartune.music.apple.embedded.albumCatalog
import com.cleartune.music.apple.embedded.albumTracksPage
import com.cleartune.music.apple.embedded.artistAlbumsPage
import com.cleartune.music.apple.embedded.artistByName
import com.cleartune.music.apple.embedded.artistCatalog
import com.cleartune.music.apple.embedded.searchSuggest
import com.cleartune.music.apple.embedded.resolveCoverBySearch
import com.cleartune.music.apple.embedded.artistSongsPage
import com.cleartune.music.apple.embedded.browse
import com.cleartune.music.apple.embedded.popularPicks
import com.cleartune.music.apple.embedded.chart
import com.cleartune.music.apple.embedded.lyricsFor
import com.cleartune.music.apple.embedded.playlist
import com.cleartune.music.apple.embedded.searchExplore
import com.cleartune.music.apple.embedded.searchSongPage
import com.cleartune.music.apple.embedded.songCommentsRaw
import com.cleartune.music.apple.embedded.songCommentMetaRaw
import com.cleartune.music.apple.embedded.songClassifiedCommentsRaw
import com.cleartune.music.apple.embedded.songHotWordCommentsRaw
import com.cleartune.music.apple.embedded.songRankedCommentsRaw
import com.cleartune.music.apple.embedded.songCommentRepliesRaw
import com.cleartune.music.apple.embedded.songClimax
import com.cleartune.music.apple.embedded.accountAddPlaylist
import com.cleartune.music.apple.embedded.accountCollectAlbum
import com.cleartune.music.apple.embedded.accountFollowedArtists
import com.cleartune.music.apple.embedded.accountModifyPlaylist
import com.cleartune.music.apple.embedded.accountMovePlaylistTrack
import com.cleartune.music.apple.embedded.accountSetArtistFollow
import com.cleartune.music.apple.embedded.accountAddTrack
import com.cleartune.music.apple.embedded.accountResolveTrackIdentity
import com.cleartune.music.apple.embedded.accountDeletePlaylist
import com.cleartune.music.apple.embedded.accountGrade
import com.cleartune.music.apple.embedded.accountListenRanking
import com.cleartune.music.apple.embedded.accountPlaylistTracks
import com.cleartune.music.apple.embedded.accountPlaylists
import com.cleartune.music.apple.embedded.accountRemoveTrack
import com.cleartune.music.data.Account
import com.cleartune.music.data.ApiException
import com.cleartune.music.data.DailyPayload
import com.cleartune.music.data.Entitlement
import com.cleartune.music.data.QrPoll
import com.cleartune.music.data.QrStart
import com.cleartune.music.data.Song
import com.cleartune.music.data.VipStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * App-facing data API. Everything is served by the in-process
 * [EmbeddedBackend]: there is no HTTP gateway, base URL or PC dependency.
 * Network work stays on the IO dispatcher; only parsed models reach Compose.
 */
class AppleApi(private val store: AppleStore) {
    private val backend: EmbeddedBackend get() = EmbeddedBackend.get(store)

    suspend fun getDaily(refresh: Boolean = false): DailyPayload = withContext(Dispatchers.IO) {
        parseDaily(backend.getDaily(forceVipRefresh = refresh))
    }

    /** Official card_id=3 song recommendations; every entry is parsed from this response only. */
    suspend fun popularPicks(): List<Song> = withContext(Dispatchers.IO) {
        parseSongs(backend.popularPicks().optJSONArray("songs"))
    }

    suspend fun getAccount(): Account {
        val json = withContext(Dispatchers.IO) { backend.getDaily(forceVipRefresh = true) }
        return json.optJSONObject("account")?.let(::parseAccount)
            ?: throw ApiException("请先扫码登录。", "UNAUTHENTICATED", 401)
    }

    suspend fun startQr(): QrStart = withContext(Dispatchers.IO) {
        val json = backend.qrStart()
        QrStart(
            qrSessionId = json.getString("qrSessionId"),
            imageDataUri = json.getString("imageDataUri"),
            expiresInSeconds = json.optInt("expiresInSeconds", 600),
        )
    }

    suspend fun pollQr(qrSessionId: String): QrPoll = withContext(Dispatchers.IO) {
        val json = backend.pollQr(qrSessionId)
        QrPoll(
            status = json.optString("status", "unknown"),
            message = json.optString("message", ""),
            sessionToken = json.stringOrNull("sessionToken"),
            account = json.optJSONObject("account")?.let(::parseAccount),
        )
    }

    suspend fun logout() {
        withContext(Dispatchers.IO) { backend.logout() }
    }

    suspend fun browse(): BrowseData = withContext(Dispatchers.IO) {
        val json = backend.browse()
        BrowseData(
            charts = json.optJSONArray("charts").objects().mapNotNull { obj ->
                val id = obj.optString("id")
                if (id.isBlank()) return@mapNotNull null
                Chart(
                    id = id,
                    title = obj.optString("title", "排行榜"),
                    coverUrl = obj.optString("coverUrl"),
                    updateFrequency = obj.optString("updateFrequency"),
                    description = obj.optString("description"),
                    playCount = obj.optLong("playCount", 0L),
                    category = obj.optInt("category", 0),
                    newBadge = obj.optString("newBadge", ""),
                    previewSongs = obj.optJSONArray("previewSongs").objects().mapNotNull { preview ->
                        val title = preview.optString("title").trim()
                        if (title.isEmpty()) return@mapNotNull null
                        ChartPreviewSong(
                            title = title,
                            artist = preview.optString("artist").trim(),
                            coverUrl = preview.optString("coverUrl", ""),
                        )
                    }.take(3),
                )
            },
            playlists = json.optJSONArray("playlists").objects().mapNotNull { obj ->
                val id = obj.optString("id")
                if (id.isBlank()) return@mapNotNull null
                Playlist(
                    id = id,
                    title = obj.optString("title", "精选歌单"),
                    coverUrl = obj.optString("coverUrl"),
                    creator = obj.optString("creator", "酷狗音乐"),
                    description = obj.optString("description"),
                    playCount = obj.optLong("playCount", 0L),
                    trackCount = obj.optInt("trackCount", 0),
                    tags = obj.optJSONArray("tags").strings(),
                )
            },
            hotGroups = json.optJSONArray("hotGroups").objects().map { obj ->
                HotGroup(obj.optString("name", "热门搜索"), obj.optJSONArray("keywords").strings())
            }.filter { it.keywords.isNotEmpty() },
            partialFailures = json.optJSONArray("partialFailures").strings(),
        )
    }

    /** One ranked page (100 rows by default); [ChartDetail.total] is upstream's full rank size. */
    suspend fun chart(id: String, page: Int = 1): ChartDetail = withContext(Dispatchers.IO) {
        val json = backend.chart(id, page)
        ChartDetail(
            id = json.optString("id", id),
            total = json.optInt("total", 0),
            songs = parseSongs(json.optJSONArray("songs")),
            hasMore = json.optBoolean("hasMore", false),
            page = json.optInt("page", 1),
        )
    }

    /** One 200-row playlist page; later pages use upstream's absolute begin_idx offset. */
    suspend fun playlist(id: String, page: Int = 1): PlaylistDetail = withContext(Dispatchers.IO) {
        val json = backend.playlist(id, page)
        val meta = json.optJSONObject("playlist")?.let { obj ->
            Playlist(
                id = obj.optString("id", id),
                title = obj.optString("title", "精选歌单"),
                coverUrl = obj.optString("coverUrl"),
                creator = obj.optString("creator", "酷狗音乐"),
                description = obj.optString("description"),
                playCount = obj.optLong("playCount", 0L),
                trackCount = obj.optInt("trackCount", 0),
                tags = obj.optJSONArray("tags").strings(),
            )
        }
        PlaylistDetail(
            id = json.optString("id", id),
            total = json.optInt("total", 0),
            songs = parseSongs(json.optJSONArray("songs")),
            playlist = meta,
            hasMore = json.optBoolean("hasMore", false),
            page = json.optInt("page", 1),
        )
    }

    /**
     * Resolves real covers for songs whose upstream row carried none, using a
     * strict-title/artist/duration match against official song search. Returns
     * a map keyed by uppercase hash and song id; misses are omitted, never
     * substituted. Only public artwork URLs leave this method.
     */
    suspend fun resolveMissingCovers(songs: List<Song>): Map<String, String> = withContext(Dispatchers.IO) {
        val targets = songs
            .filter {
                it.coverUrl.isBlank() &&
                    (it.hash.isNotBlank() || it.id.isNotBlank()) &&
                    it.title.isNotBlank() &&
                    it.artist.isNotBlank() &&
                    it.artist != "未知歌手"
            }
            .distinctBy { it.hash.uppercase(Locale.ROOT).ifBlank { it.id } }
            .take(16)
        if (targets.isEmpty()) return@withContext emptyMap()
        val resolved = ConcurrentHashMap<String, String>()
        val permits = Semaphore(3)
        coroutineScope {
            targets.map { song ->
                async {
                    permits.withPermit {
                        val cover = runCatching {
                            backend.resolveCoverBySearch(song.title, song.artist, song.durationMs)
                        }.getOrDefault("")
                        if (cover.startsWith("https://")) {
                            song.hash.uppercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { resolved[it] = cover }
                            song.id.takeIf { it.isNotBlank() }?.let { resolved[it] = cover }
                        }
                    }
                }
            }.awaitAll()
        }
        resolved.toMap()
    }

    suspend fun searchExplore(query: String): ExploreSearch = withContext(Dispatchers.IO) {
        val json = backend.searchExplore(query)
        val songs = parseSongs(json.optJSONArray("songs"))
        ExploreSearch(
            query = query.trim(),
            songs = songs,
            artists = json.optJSONArray("artists").objects().map(::parseArtist),
            albums = json.optJSONArray("albums").objects().map(::parseAlbum),
            partialFailures = json.optJSONArray("partialFailures").strings(),
            songTotal = json.optInt("songTotal", songs.size).coerceAtLeast(songs.size),
        )
    }

    /** One later page of song matches for the same query; never touches artist/album results. */
    suspend fun searchSongsPage(query: String, page: Int): SearchSongPage = withContext(Dispatchers.IO) {
        val json = backend.searchSongPage(query, page)
        val songs = parseSongs(json.optJSONArray("songs"))
        SearchSongPage(
            songs = songs,
            total = json.optInt("total", songs.size),
            page = json.optInt("page", page),
        )
    }

    /** Real artist profile and first page of hot songs; total is the upstream full count. */
    suspend fun artist(id: String): ArtistCatalog = withContext(Dispatchers.IO) {
        val json = backend.artistCatalog(id)
        val artist = json.optJSONObject("artist")?.let(::parseArtist)
            ?: throw ApiException("歌手资料暂时不可用，请稍后重试。", "ARTIST_DETAIL_UNAVAILABLE", 502)
        ArtistCatalog(
            artist = artist,
            songs = parseSongs(json.optJSONArray("songs")),
            total = json.optInt("total", 0),
            hasMore = json.optBoolean("hasMore", false),
            albums = parseAlbums(json.optJSONArray("albums")),
            albumTotal = json.optInt("albumTotal", 0),
            albumsHasMore = json.optBoolean("albumsHasMore", false),
            albumsFailed = json.optBoolean("albumsFailed", false),
        )
    }

    /** One upstream page of hot songs for an artist; callers append and deduplicate by song identity. */
    suspend fun artistSongs(id: String, page: Int): CatalogSongPage = withContext(Dispatchers.IO) {
        parseCatalogSongPage(backend.artistSongsPage(id, page))
    }

    /** One upstream page of an artist's albums (newest first); total is upstream's album count. */
    suspend fun artistAlbums(id: String, page: Int): ArtistAlbumsPage = withContext(Dispatchers.IO) {
        val json = backend.artistAlbumsPage(id, page)
        ArtistAlbumsPage(
            albums = parseAlbums(json.optJSONArray("albums")),
            total = json.optInt("total", 0),
            hasMore = json.optBoolean("hasMore", false),
            page = json.optInt("page", page),
        )
    }

    /** Real upstream search suggestions for the current query; empty on blank input. */
    suspend fun searchSuggest(query: String): List<String> = withContext(Dispatchers.IO) {
        val json = backend.searchSuggest(query)
        json.optJSONArray("suggestions").strings()
    }

    /** Exact official artist profile for a displayed artist name; null when upstream has no exact match. */
    suspend fun artistByName(name: String): ArtistSummary? = withContext(Dispatchers.IO) {
        val json = backend.artistByName(name)
        if (!json.optBoolean("found", false)) null else json.optJSONObject("artist")?.let(::parseArtist)
    }

    /** Real album metadata and its first ordered track page. */
    suspend fun album(id: String): AlbumCatalog = withContext(Dispatchers.IO) {
        val json = backend.albumCatalog(id)
        val album = json.optJSONObject("album")?.let(::parseAlbum)
            ?: throw ApiException("专辑资料暂时不可用，请稍后重试。", "ALBUM_DETAIL_UNAVAILABLE", 502)
        AlbumCatalog(
            album = album,
            songs = parseSongs(json.optJSONArray("songs")),
            total = json.optInt("total", 0),
            hasMore = json.optBoolean("hasMore", false),
        )
    }

    /** One upstream page of album tracks, preserving the upstream order. */
    suspend fun albumTracks(id: String, page: Int): CatalogSongPage = withContext(Dispatchers.IO) {
        parseCatalogSongPage(backend.albumTracksPage(id, page))
    }

    private fun parseCatalogSongPage(json: JSONObject): CatalogSongPage = CatalogSongPage(
        songs = parseSongs(json.optJSONArray("songs")),
        total = json.optInt("total", 0),
        hasMore = json.optBoolean("hasMore", false),
        page = json.optInt("page", 1),
    )

    suspend fun lyrics(song: Song): LyricsResponse = withContext(Dispatchers.IO) {
        val json = backend.lyricsFor(
            titleInput = song.title,
            artistInput = song.artist,
            hash = song.hash,
            albumAudioId = song.audioId,
            durationMs = song.durationMs,
        )
        val lines = mutableListOf<LyricLine>()
        val array = json.optJSONArray("lines") ?: JSONArray()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val text = obj.optString("text").trim()
            if (text.isBlank()) continue
            val words = mutableListOf<LyricWord>()
            val wordArray = obj.optJSONArray("words")
            if (wordArray != null) {
                for (wordIndex in 0 until wordArray.length()) {
                    val word = wordArray.optJSONObject(wordIndex) ?: continue
                    val wordText = word.optString("text", "")
                    if (wordText.isEmpty()) continue
                    val start = word.optLong("startMs", 0L).coerceAtLeast(0L)
                    val end = word.optLong("endMs", 0L).coerceAtLeast(start)
                    words += LyricWord(start, end, wordText)
                }
            }
            // Timing is only attached when the token texts reproduce the line
            // exactly; otherwise the renderer safely falls back to plain text.
            val timedWords = if (words.isNotEmpty() && words.joinToString("") { it.text } == text) words else emptyList()
            val translation = obj.optString("translation").trim().takeIf { it.isNotEmpty() }
            lines += LyricLine(obj.optLong("timeMs", 0L), text, endMs = obj.optLong("endMs", 0L), words = timedWords, translation = translation)
        }
        LyricsResponse(
            available = json.optBoolean("available", false) && lines.isNotEmpty(),
            lines = lines,
            reason = json.optString("reason", ""),
            lyricId = json.optString("lyricId", ""),
            format = json.optString("format", ""),
        )
    }

    /** Official chorus range for the track hash; null when upstream has none. */
    suspend fun songClimax(hash: String): SongClimax? = withContext(Dispatchers.IO) {
        backend.songClimax(hash)
    }

    /**
     * Read-only comments. Only rows with a real provider id and visible body are
     * surfaced; an unknown total remains null. No write path exists here yet.
     */
    suspend fun songComments(song: Song, page: Int, pageSize: Int = 20): SongCommentsPage = withContext(Dispatchers.IO) {
        CommentParsing.parsePage(
            json = backend.songCommentsRaw(song, page, pageSize),
            replies = false,
            errorMessage = "评论服务返回了无法识别的数据，请稍后重试。",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
    }

    /** Read-only provider-ranked comments for the 热门 / 最新 tabs. */
    suspend fun songRankedComments(
        song: Song,
        sort: CommentSort,
        page: Int,
        pageSize: Int = 20,
    ): SongCommentsPage = withContext(Dispatchers.IO) {
        CommentParsing.parsePage(
            json = backend.songRankedCommentsRaw(song, sort, page, pageSize),
            replies = false,
            errorMessage = "评论服务返回了无法识别的数据，请稍后重试。",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
    }

    /** Official classify/hot-word chips from the legacy comment list root. */
    suspend fun songCommentMeta(song: Song): SongCommentMetaPage = withContext(Dispatchers.IO) {
        CommentParsing.parseMeta(backend.songCommentMetaRaw(song))
    }

    /** Official classify-filtered comments; 热门/最新 map to sort_method 1/2. */
    suspend fun songClassifiedComments(
        song: Song,
        typeId: String,
        sort: CommentSort,
        page: Int,
        pageSize: Int = 20,
    ): SongCommentsPage = withContext(Dispatchers.IO) {
        CommentParsing.parsePage(
            json = backend.songClassifiedCommentsRaw(song, typeId, sort, page, pageSize),
            replies = false,
            errorMessage = "评论服务返回了无法识别的数据，请稍后重试。",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
    }

    /** Official hot-word filtered comments; success with count=0 is a real empty page. */
    suspend fun songHotWordComments(
        song: Song,
        hotWord: String,
        page: Int,
        pageSize: Int = 20,
    ): SongCommentsPage = withContext(Dispatchers.IO) {
        CommentParsing.parsePage(
            json = backend.songHotWordCommentsRaw(song, hotWord, page, pageSize),
            replies = false,
            errorMessage = "评论服务返回了无法识别的数据，请稍后重试。",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
    }

    /** Read-only floor replies; the provider's comments resource id is required. */
    suspend fun songCommentReplies(
        song: Song,
        resourceId: String,
        parentId: String,
        page: Int,
        pageSize: Int = 20,
    ): SongCommentsPage = withContext(Dispatchers.IO) {
        CommentParsing.parsePage(
            json = backend.songCommentRepliesRaw(song, resourceId, parentId, page, pageSize),
            replies = true,
            errorMessage = "回复服务返回了无法识别的数据，请稍后重试。",
            errorCode = "REPLIES_INVALID_RESPONSE",
            resourceId = resourceId,
        )
    }

    suspend fun songUrl(song: Song, quality: PlaybackQuality): StreamResponse = withContext(Dispatchers.IO) {
        if (song.hash.isBlank()) throw ApiException("这首歌缺少有效的播放标识，无法取流。", "INVALID_TRACK", 400)
        val json = backend.resolveSongUrl(
            hash = song.hash,
            albumAudioId = song.audioId,
            albumId = song.albumId,
            quality = quality.value,
        )
        val url = json.optString("url")
        if (url.isBlank()) throw ApiException("暂时无法取得这首歌的播放地址，请稍后再试。", "PLAYBACK_SOURCE_UNAVAILABLE", 502)
        StreamResponse(
            url = url,
            quality = json.optString("quality", quality.value),
            format = json.stringOrNull("format"),
            source = json.optString("source", "kugou-official-playback"),
        )
    }

    // ------------------------------------------------------------------
    // Official KuGou account library and listening statistics
    // ------------------------------------------------------------------

    suspend fun accountPlaylists(): List<AccountPlaylist> = withContext(Dispatchers.IO) {
        val json = backend.accountPlaylists()
        json.optJSONArray("playlists").objects().map(::parseAccountPlaylist)
    }

    suspend fun accountPlaylistTracks(listId: String): List<Song> = withContext(Dispatchers.IO) {
        parseSongs(backend.accountPlaylistTracks(listId))
    }

    suspend fun officialGrade(): OfficialGrade = withContext(Dispatchers.IO) {
        val json = backend.accountGrade()
        OfficialGrade(
            dSec = json.optLong("dSec", 0L),
            durationMinutes = json.optLong("durationMinutes", 0L),
            level = json.optInt("level", 0),
        )
    }

    suspend fun officialListenRanking(type: Int): OfficialRanking = withContext(Dispatchers.IO) {
        val json = backend.accountListenRanking(type)
        OfficialRanking(
            type = type,
            totalWeek = json.optLong("totalWeek", 0L),
            totalHistory = json.optLong("totalHistory", 0L),
            listenTotal = json.optString("listenTotal", "").toLongOrNull() ?: 0L,
            dataDate = json.optString("dataDate", ""),
            serverTime = json.optString("serverTime", ""),
            songs = json.optJSONArray("songs").objects().mapNotNull { row ->
                val song = parseSongs(JSONArray().put(row)).firstOrNull() ?: return@mapNotNull null
                OfficialRankedSong(song, row.optInt("listenCount", 0).coerceAtLeast(0))
            },
        )
    }

    private fun trackIdentity(song: Song): Triple<String, Long, Long> {
        val hash = song.hash.trim()
        val albumId = song.albumId.trim().toLongOrNull()?.takeIf { it > 0L } ?: 0L
        val mixId = song.audioId.trim().toLongOrNull()?.takeIf { it > 0L } ?: 0L
        if (hash.isNotEmpty() && albumId > 0L && mixId > 0L) return Triple(hash, albumId, mixId)
        // Ranking rows and older local favourites can omit the hash or the ids
        // that cloudlist writes need; resolve the missing fields from official
        // lookups (media-store privilege by hash, /kmr/v2/audio by mix id)
        // instead of inventing identity.
        val json = backend.accountResolveTrackIdentity(hash, albumId, mixId)
        val resolvedHash = json.optString("hash", "").trim().ifEmpty { hash }
        val resolvedAlbum = json.optLong("albumId", 0L).takeIf { it > 0L } ?: albumId
        val resolvedMix = json.optLong("audioId", 0L).takeIf { it > 0L } ?: mixId
        if (resolvedHash.isEmpty() || resolvedAlbum <= 0L || resolvedMix <= 0L) {
            throw ApiException("这首歌缺少完整的酷狗曲目身份，请重新搜索或打开歌曲后再保存到账号。", "TRACK_IDENTITY_INCOMPLETE", 422)
        }
        return Triple(resolvedHash, resolvedAlbum, resolvedMix)
    }

    suspend fun cloudCreatePlaylistOnly(name: String): Unit = withContext(Dispatchers.IO) {
        backend.accountAddPlaylist(name.trim().take(40), type = 0, source = 1, isPrivate = true)
        Unit
    }

    suspend fun cloudAddTrackToPlaylist(listId: String, song: Song): Unit = withContext(Dispatchers.IO) {
        val (hash, albumId, mixId) = trackIdentity(song)
        backend.accountAddTrack(listId, song.title, hash, albumId, mixId)
        Unit
    }

    suspend fun cloudRemoveTrackFromPlaylist(listId: String, song: Song): Unit = withContext(Dispatchers.IO) {
        backend.accountRemoveTrack(listId, song.hash)
        Unit
    }

    suspend fun cloudDeletePlaylist(listId: String, type: Int): Unit = withContext(Dispatchers.IO) {
        backend.accountDeletePlaylist(listId, type)
        Unit
    }

    suspend fun cloudCollectPlaylist(playlist: Playlist): Unit = withContext(Dispatchers.IO) {
        val gid = playlist.id
        val parts = gid.split("_")
        if (parts.size < 5 || parts[0] != "collection") {
            throw ApiException("暂时无法识别这张歌单的来源标识。", "UNSUPPORTED_PLAYLIST_ID", 422)
        }
        val uid = parts[2].takeIf { it.toLongOrNull()?.let { n -> n > 0 } == true }
            ?: throw ApiException("歌单来源信息不完整。", "UNSUPPORTED_PLAYLIST_ID", 422)
        val lid = parts[3].takeIf { it.toLongOrNull()?.let { n -> n > 0 } == true }
            ?: throw ApiException("歌单来源信息不完整。", "UNSUPPORTED_PLAYLIST_ID", 422)
        val currentUser = backend.requestCookie()["userid"].orEmpty()
        if (currentUser.isNotBlank() && currentUser == uid) throw ApiException("这是你自己创建或已收藏的歌单。", "OWN_PLAYLIST", 409)
        backend.accountAddPlaylist(playlist.title, type = 1, source = 1, listCreateUserId = uid, listCreateListId = lid, listCreateGid = gid)
        Unit
    }

    /** Rename an owned cloud playlist; falls back from the v1 envelope to v4 modify_list. */
    suspend fun cloudRenamePlaylist(listId: String, totalVer: Int, name: String): Unit = withContext(Dispatchers.IO) {
        val clean = name.trim().take(40)
        if (clean.isEmpty()) throw ApiException("歌单名称不能为空。", "INVALID_PLAYLIST_NAME", 400)
        try {
            backend.accountModifyPlaylist(listId, type = 0, totalVer = totalVer, name = clean, useV4 = false)
        } catch (_: ApiException) {
            backend.accountModifyPlaylist(listId, type = 0, totalVer = totalVer, name = clean, useV4 = true)
        }
        Unit
    }

    /** Collect one album into the signed-in account. */
    suspend fun cloudCollectAlbum(album: AlbumSummary): Unit = withContext(Dispatchers.IO) {
        backend.accountCollectAlbum(album.title, album.id, album.artistId)
        Unit
    }

    /** Move one cloud-playlist track up/down/to-top; returns the refreshed upstream order. */
    suspend fun cloudMovePlaylistTrack(listId: String, hash: String, move: String, type: Int): List<Song> = withContext(Dispatchers.IO) {
        parseSongs(backend.accountMovePlaylistTrack(listId, hash, move, type).optJSONArray("songs"))
    }

    /** Follow or unfollow an artist on the official account. */
    suspend fun cloudSetArtistFollow(artistId: String, follow: Boolean): Unit = withContext(Dispatchers.IO) {
        backend.accountSetArtistFollow(artistId, follow)
        Unit
    }

    /** Singer ids currently followed by the signed-in account. */
    suspend fun cloudFollowedArtistIds(): Set<String> = withContext(Dispatchers.IO) {
        val raw = backend.accountFollowedArtists().optJSONObject("raw") ?: JSONObject()
        val lists = raw.optJSONObject("data")?.optJSONArray("lists") ?: JSONArray()
        val ids = HashSet<String>()
        for (index in 0 until lists.length()) {
            val row = lists.optJSONObject(index) ?: continue
            val id = row.optString("singerid", "").ifBlank { row.optString("singer_id", "") }.trim()
            if (id.isNotEmpty()) ids += id
        }
        ids
    }

    private fun parseAccountPlaylist(obj: JSONObject): AccountPlaylist = AccountPlaylist(
        listId = obj.optString("listId", ""),
        gid = obj.optString("gid", ""),
        sourceGid = obj.optString("sourceGid", ""),
        name = obj.optString("name", "未命名歌单"),
        coverUrl = obj.optString("coverUrl", ""),
        songCount = obj.optInt("songCount", 0),
        type = obj.optInt("type", 0),
        source = obj.optInt("source", 0),
        isDef = obj.optInt("isDef", 0),
        isPrivate = obj.optBoolean("isPrivate", false),
        sourceUserId = obj.optString("sourceUserId", ""),
        sourceListId = obj.optString("sourceListId", ""),
        listVer = obj.optInt("listVer", 0),
        musiclibId = obj.optString("musiclibId", ""),
    )

    private fun parseDaily(json: JSONObject): DailyPayload {
        val entitlementJson = json.optJSONObject("entitlement") ?: JSONObject()
        return DailyPayload(
            date = json.optString("date", ""),
            coverUrl = json.optString("coverUrl", ""),
            subtitle = json.optString("subtitle", ""),
            declaredCount = json.optInt("declaredCount", 0),
            totalCount = json.optInt("totalCount", 0),
            fetchedAt = json.optString("fetchedAt", ""),
            account = json.optJSONObject("account")?.let(::parseAccount),
            entitlement = Entitlement(
                status = entitlementJson.optString("status", "guest"),
                title = entitlementJson.optString("title", ""),
                detail = entitlementJson.optString("detail", ""),
                verified = entitlementJson.optBoolean("verified", false),
                active = entitlementJson.optBoolean("active", false),
                labels = entitlementJson.optJSONArray("labels").strings(),
                baseQuota = entitlementJson.optInt("baseQuota", 30),
                bonusExpected = entitlementJson.optInt("bonusExpected", 0),
                baseReceived = entitlementJson.optInt("baseReceived", 0),
                bonusReceived = entitlementJson.optInt("bonusReceived", 0),
                totalReceived = entitlementJson.optInt("totalReceived", 0),
            ),
            items = parseSongs(json.optJSONArray("items")),
        )
    }

    private fun parseSongs(array: JSONArray?): List<Song> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val song = Song(
                    id = item.optString("id", ""),
                    title = item.optString("title", "未知歌曲"),
                    artist = item.optString("artist", "未知歌手"),
                    album = item.optString("album", ""),
                    hash = item.optString("hash", ""),
                    coverUrl = item.optString("coverUrl", ""),
                    durationMs = item.optLong("durationMs", 0L),
                    audioId = item.optString("audioId", ""),
                    albumId = item.optString("albumId", ""),
                    artistId = item.optString("artistId", ""),
                )
                if (song.id.isNotBlank()) add(song)
            }
        }
    }

    private fun parseAlbums(array: JSONArray?): List<AlbumSummary> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(parseAlbum(item))
            }
        }
    }

    private fun parseArtist(obj: JSONObject): ArtistSummary = ArtistSummary(
        id = obj.optString("id"),
        name = obj.optString("name", "未知歌手"),
        avatarUrl = obj.optString("avatarUrl"),
        songCount = obj.optInt("songCount", 0),
        albumCount = obj.optInt("albumCount", 0),
        fansCount = obj.optLong("fansCount", 0L),
        description = obj.optString("description", ""),
    )

    private fun parseAlbum(obj: JSONObject): AlbumSummary = AlbumSummary(
        id = obj.optString("id"),
        title = obj.optString("title", "未知专辑"),
        artist = obj.optString("artist", "未知歌手"),
        coverUrl = obj.optString("coverUrl"),
        songCount = obj.optInt("songCount", 0),
        publishDate = obj.optString("publishDate"),
        description = obj.optString("description", ""),
        artistId = obj.optString("artistId", ""),
    )

    private fun parseAccount(json: JSONObject): Account {
        val vipJson = json.optJSONObject("vip") ?: JSONObject()
        return Account(
            authenticated = json.optBoolean("authenticated", false),
            nickname = json.optString("nickname", "酷狗用户"),
            avatarUrl = json.optString("avatarUrl", ""),
            userId = json.optString("userId", ""),
            vip = VipStatus(
                checked = vipJson.optBoolean("checked", false),
                checkedAt = vipJson.stringOrNull("checkedAt"),
                verified = vipJson.optBoolean("verified", false),
                active = vipJson.optBoolean("active", false),
                tier = vipJson.optString("tier", "unknown"),
                labels = vipJson.optJSONArray("labels").strings(),
                expiresAt = vipJson.stringOrNull("expiresAt"),
                error = vipJson.stringOrNull("error"),
            ),
        )
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) optJSONObject(index)?.let(::add)
        }
    }

    private fun JSONArray?.strings(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val text = optString(index, "")
                if (text.isNotBlank()) add(text)
            }
        }
    }

    private fun JSONObject.stringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key, "").takeIf { it.isNotBlank() } else null
}
