package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import com.cleartune.music.designsystem.CtExpandableText
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.data.Song
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull

private data class DetailVisual(
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val icon: String,
    val gradient: List<Color>,
    val iconFilled: Boolean = false,
    val localPlaylistId: String? = null,
    val circularArt: Boolean = false,
)

@Composable
fun DetailScreen(state: AppleUiState, vm: AppleViewModel) {
    val route = state.detailRoute ?: return
    val colors = LocalAppleColors.current
    val glassInset = LocalGlassBottomInset.current
    val library = state.library
    val songs: List<Song> = when (route) {
        is DetailRoute.Local -> when (route.kind) {
            LocalKind.FAVORITES -> library.favorites
            LocalKind.RECENTS -> library.recents.map { it.song }
            LocalKind.PLAYLIST -> library.playlists.firstOrNull { it.id == route.playlistId }?.songs.orEmpty()
        }
        else -> state.detailSongs
    }
    val localMeta = (route as? DetailRoute.Local)?.let { local ->
        if (local.kind == LocalKind.PLAYLIST) library.playlists.firstOrNull { it.id == local.playlistId } else null
    }
    var selectionMode by remember(route) { mutableStateOf(false) }
    val selectedSongIds = remember(route) { mutableStateListOf<String>() }
    LaunchedEffect(songs) {
        val validIds = songs.map { it.id }.toSet()
        val invalid = selectedSongIds.filterNot { it in validIds }
        if (invalid.isNotEmpty()) selectedSongIds.removeAll(invalid.toSet())
        if (songs.isEmpty()) {
            selectionMode = false
            selectedSongIds.clear()
        }
    }
    val selectedSongs = songs.filter { it.id in selectedSongIds }
    val allSongsSelected = songs.isNotEmpty() && selectedSongs.size == songs.size
    val allSelectedFavorite = selectedSongs.isNotEmpty() && selectedSongs.all { song -> isFavoriteSong(library.favorites, song) }
    val favoritePlan = selectionFavoritePlan(selectedSongs.size, allSelectedFavorite)
    val favoritePending = selectedSongs.any { favoriteSongKey(it) in state.favoritePendingIds }
    val selectionPlaylist = if (route is DetailRoute.Local && route.kind == LocalKind.PLAYLIST) localMeta else null
    val canBatchRemove = selectionPlaylist != null &&
        (selectionPlaylist.remoteListId == null || state.account?.authenticated == true)
    val visual: DetailVisual = when (route) {
        is DetailRoute.Daily -> {
            val daily = state.daily
            DetailVisual(
                title = "每日推荐",
                subtitle = "为你精选 · ${displayDate(daily?.date.orEmpty())}",
                // Keep the real quota detail in the account/entitlement sheet;
                // the listening page stays as quiet as other real song lists.
                coverUrl = daily?.coverUrl?.takeIf { it.startsWith("http") } ?: songs.firstOrNull()?.coverUrl.orEmpty(),
                icon = "star",
                gradient = listOf(colors.accent, colors.accentSecondary, colors.artBackdrop),
            )
        }
        is DetailRoute.Chart -> DetailVisual(
            title = route.title,
            subtitle = route.subtitle,
            coverUrl = route.coverUrl,
            icon = "star",
                gradient = artPalette("chart_${route.id}") + colors.artBackdrop,
        )
        is DetailRoute.RemotePlaylist -> {
            val meta = state.detailMeta
            DetailVisual(
                title = meta?.title?.takeIf { it.isNotBlank() } ?: route.playlist.title,
                subtitle = meta?.creator?.takeIf { it.isNotBlank() } ?: route.playlist.creator,
                coverUrl = meta?.coverUrl?.takeIf { it.startsWith("http") }
                    ?: route.playlist.coverUrl.takeIf { it.startsWith("http") }
                    ?: songs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl.orEmpty(),
                icon = "list-music",
                gradient = artPalette(route.playlist.id) + colors.artBackdrop,
            )
        }
        is DetailRoute.PopularPicks -> DetailVisual(
            title = "热门好歌精选",
            subtitle = "",
            coverUrl = songs.firstOrNull()?.coverUrl.orEmpty(),
            icon = "star",
            gradient = artPalette("popular_picks_${songs.firstOrNull()?.id.orEmpty()}") + colors.artBackdrop,
        )
        is DetailRoute.CollectedPlaylist -> {
            val playlist = route.playlist
            val count = if (playlist.songCount > 0) playlist.songCount else songs.size
            DetailVisual(
                title = playlist.name.ifBlank { "收藏歌单" },
                subtitle = "酷狗收藏歌单 · $count 首",
                coverUrl = playlist.coverUrl.takeIf { it.startsWith("http") }
                    ?: songs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl.orEmpty(),
                icon = "list-music",
                gradient = artPalette("collected_${playlist.listId}") + colors.artBackdrop,
            )
        }
        is DetailRoute.Artist -> {
            val info = state.detailArtist
            val name = info?.name?.takeUnless { it.isBlank() || it == "未知歌手" } ?: route.name
            // Prefer the URL carried by the tapped search row: that exact
            // asset was already shown and prefetched, so the hero does not
            // swap to a second avatar URL (and flash the placeholder) when
            // the profile response arrives.
            val avatar = route.avatarUrl.takeIf { it.startsWith("http") }
                ?: info?.avatarUrl?.takeIf { it.startsWith("http") }
                ?: ""
            val songCount = info?.songCount?.takeIf { it > 0 } ?: route.songCount
            val albumCount = info?.albumCount?.takeIf { it > 0 } ?: route.albumCount
            val subtitle = buildList {
                add("歌手")
                if (songCount > 0) add("$songCount 首歌曲")
                if (albumCount > 0) add("$albumCount 张专辑")
            }.joinToString(" · ")
            DetailVisual(
                title = name,
                subtitle = subtitle,
                coverUrl = avatar,
                icon = "user",
                gradient = artPalette("artist_${route.id}") + colors.artBackdrop,
                circularArt = true,
            )
        }
        is DetailRoute.Album -> {
            val info = state.detailAlbum
            val title = info?.title?.takeUnless { it.isBlank() || it == "未知专辑" } ?: route.title
            val artist = info?.artist?.takeUnless { it.isBlank() || it == "未知歌手" } ?: route.artist
            val cover = route.coverUrl.takeIf { it.startsWith("http") }
                ?: info?.coverUrl?.takeIf { it.startsWith("http") }
                ?: ""
            val publishDate = info?.publishDate?.takeIf { it.isNotBlank() } ?: route.publishDate
            val songCount = info?.songCount?.takeIf { it > 0 } ?: route.songCount
            val subtitle = buildList {
                if (artist.isNotBlank() && artist != "未知歌手") add(artist)
                if (publishDate.isNotBlank()) add(publishDate)
                if (songCount > 0) add("$songCount 首歌曲")
            }.joinToString(" · ")
            DetailVisual(
                title = title,
                subtitle = subtitle,
                coverUrl = cover,
                icon = "star",
                gradient = artPalette("album_${route.id}") + colors.artBackdrop,
            )
        }
        is DetailRoute.Local -> when (route.kind) {
            LocalKind.FAVORITES -> DetailVisual(
                title = "喜爱的歌曲",
                subtitle = if (state.account?.authenticated == true) "酷狗账号「我喜欢」 · ${songs.size} 首" else "我的资料库 · ${songs.size} 首",
                coverUrl = "",
                icon = "heart",
                iconFilled = true,
                gradient = listOf(colors.favorite, mixColors(colors.favorite, colors.accent, 0.45f), colors.artBackdrop),
            )
            LocalKind.RECENTS -> DetailVisual(
                title = "最近播放",
                subtitle = "我的资料库 · ${library.recents.size} 条记录",
                coverUrl = "",
                icon = "history",
                gradient = listOf(colors.accent, colors.accentSecondary, colors.artBackdrop),
            )
            LocalKind.PLAYLIST -> {
                val meta = localMeta
                val cloudMirror = meta?.remoteListId != null
                val count = if (meta != null && cloudMirror) maxOf(meta.remoteSongCount, songs.size) else songs.size
                DetailVisual(
                    title = meta?.name ?: route.title.ifBlank { "我的歌单" },
                    subtitle = if (cloudMirror) "酷狗云歌单 · $count 首" else "我的歌单 · $count 首",
                    coverUrl = meta?.remoteCoverUrl?.takeIf { it.startsWith("http") }
                        ?: songs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl.orEmpty(),
                    icon = "list-music",
                    gradient = artPalette(route.playlistId) + colors.artBackdrop,
                    localPlaylistId = route.playlistId,
                )
            }
        }
    }

    val pagedDetail = route.supportsIncrementalPaging
    val introTitle = when (route) {
        is DetailRoute.Artist -> "歌手简介"
        is DetailRoute.Album -> "专辑简介"
        is DetailRoute.RemotePlaylist -> "歌单简介"
        is DetailRoute.Chart -> "榜单简介"
        else -> ""
    }
    val isRemoteCollected = route is DetailRoute.RemotePlaylist &&
        state.account?.authenticated == true &&
        state.personal.collected.any { it.sourceGid == route.playlist.id || it.gid == route.playlist.id }
    val canCollectRemote = route is DetailRoute.RemotePlaylist &&
        state.account?.authenticated == true && !isRemoteCollected
    val dailyCollection = dailyCollectionPlaylist(state.daily?.date.orEmpty(), state.library.playlists)
    val isDailyCollected = route is DetailRoute.Daily && dailyCollectionComplete(songs, dailyCollection)
    val isAlbumCollected = route is DetailRoute.Album &&
        state.personal.collectedAlbums.any { it.collectedAlbumId == route.id }
    val heroCollected = when (route) {
        is DetailRoute.CollectedPlaylist -> true
        is DetailRoute.Daily -> isDailyCollected
        is DetailRoute.Album -> isAlbumCollected
        else -> isRemoteCollected
    }
    val albumSummaryForAction = if (route is DetailRoute.Album) {
        state.detailAlbum?.takeIf { it.id == route.id } ?: AlbumSummary(
            id = route.id,
            title = route.title,
            artist = route.artist,
            coverUrl = route.coverUrl,
            songCount = route.songCount,
            publishDate = route.publishDate,
        )
    } else {
        null
    }
    val collectAction: (() -> Unit)? = when {
        canCollectRemote -> ({ vm.collectRemotePlaylist(route.playlist) })
        isRemoteCollected && route is DetailRoute.RemotePlaylist -> ({ vm.uncollectRemotePlaylist(route.playlist) })
        route is DetailRoute.CollectedPlaylist -> ({ vm.uncollectCollectedPlaylist(route.playlist) })
        route is DetailRoute.Album && state.account?.authenticated == true && albumSummaryForAction != null -> {
            val loaded = state.detailAlbum?.takeIf { it.id == route.id }
            when {
                isAlbumCollected -> ({ vm.uncollectAlbum(loaded ?: albumSummaryForAction) })
                loaded != null -> ({ vm.collectAlbum(loaded) })
                else -> null
            }
        }
        route is DetailRoute.Daily && songs.isNotEmpty() && !isDailyCollected -> ({ vm.collectDailyPlaylist() })
        route is DetailRoute.Daily && isDailyCollected -> ({ vm.uncollectDailyPlaylist() })
        else -> null
    }
    val collectPending = when (route) {
        is DetailRoute.Daily -> state.dailyCollecting
        is DetailRoute.RemotePlaylist -> route.playlist.id in state.collectPendingGids
        else -> false
    }
    val artistRoute = route as? DetailRoute.Artist
    val canFollowArtist = artistRoute != null &&
        state.account?.authenticated == true && state.followedArtistsLoaded
    val isArtistFollowed = artistRoute != null && artistRoute.id in state.followedArtistIds
    val artistFollowPending = artistRoute != null && artistRoute.id in state.followPendingArtistIds
    // Cloud playlists can be renamed in 无酷 once signed in; local
    // playlists rename on-device without any account.
    val canRenameLocalPlaylist = route is DetailRoute.Local &&
        route.kind == LocalKind.PLAYLIST &&
        localMeta != null && (localMeta.remoteListId == null || state.account?.authenticated == true)
    val canDeleteLocalPlaylist = route is DetailRoute.Local &&
        route.kind == LocalKind.PLAYLIST &&
        localMeta != null
    // Any non-local list whose upstream total exceeds what is loaded plays only
    // the loaded queue. The visible label follows the same truth as the track count.
    val playLabel = if (songs.isNotEmpty() && route !is DetailRoute.Local && state.detailTotal > songs.size) "播放当前列表" else "播放全部"
    val introText = when (route) {
        is DetailRoute.Artist -> state.detailDescription.ifBlank { state.detailArtist?.description.orEmpty() }.trim()
        is DetailRoute.Album -> state.detailDescription.ifBlank { state.detailAlbum?.description.orEmpty() }.trim()
        is DetailRoute.RemotePlaylist, is DetailRoute.Chart -> state.detailDescription.trim()
        else -> ""
    }
    val exitSelectionMode: () -> Unit = {
        selectionMode = false
        selectedSongIds.clear()
    }
    // System back leaves selection mode first; only a second back closes the
    // detail page itself.
    BackHandler(enabled = selectionMode) { exitSelectionMode() }
    val toggleSelectAll: () -> Unit = {
        if (allSongsSelected) {
            selectedSongIds.clear()
        } else {
            selectedSongIds.clear()
            selectedSongIds.addAll(songs.map { it.id })
        }
    }
    val favoriteSelected: () -> Unit = {
        // Keep the selection open after a batch toggle so tapping again can
        // undo it (the plan and label follow the updated favourites state).
        if (selectedSongs.isNotEmpty() && !favoritePending) {
            vm.setFavoriteForSongs(selectedSongs, favorite = favoritePlan.favorite)
        }
    }
    val addSelectedToPlaylist: () -> Unit = {
        if (selectedSongs.isNotEmpty()) {
            vm.requestAddSongsToPlaylist(selectedSongs)
            exitSelectionMode()
        }
    }
    val removeSelectedFromPlaylist: (() -> Unit)? = if (canBatchRemove) ({
        val target = selectionPlaylist
        if (target != null && selectedSongs.isNotEmpty()) {
            vm.removeSongsFromPlaylist(target.id, selectedSongs)
            exitSelectionMode()
        }
    }) else null
    val listState = rememberLazyListState()
    val artDensity = LocalDensity.current
    // Prefetch the hero at its exact 202dp raster size so reopening a detail
    // page hits Coil's memory cache instead of flashing the placeholder.
    val heroArtPx = remember(artDensity) { with(artDensity) { 202.dp.roundToPx() } }
    // The bar repeats the hero title, so keep it hidden until the hero heading
    // scrolls under the bar. Thresholds follow the fixed hero geometry: 12dp
    // content gap + 8dp top pad + 202dp art + 20dp gap puts the title top at
    // the bar edge at 242dp, and up to two 31dp title lines finish passing at
    // 304dp. Mochi reads titleProgress in the draw phase, so this only
    // invalidates drawing, not composition.
    val detailTitleProgress: () -> Float = remember(listState, artDensity) {
        val startPx = with(artDensity) { 242.dp.toPx() }
        val endPx = with(artDensity) { 304.dp.toPx() }
        val progress: () -> Float = {
            val scroll = if (listState.firstVisibleItemIndex > 0) {
                Float.MAX_VALUE / 4f
            } else {
                listState.firstVisibleItemScrollOffset.toFloat()
            }
            ctSmoothstep(startPx, endPx, scroll)
        }
        progress
    }

    LaunchedEffect(visual.coverUrl, songs.take(12), heroArtPx) {
        AppleArtLoader.prefetch(listOf(visual.coverUrl), heroArtPx)
        AppleArtLoader.prefetch(songs.take(12).map { it.coverUrl }, AppleArtLoader.PREFETCH_SMALL_SIZE)
    }

    // Infinite scroll: fetch the next real page only after the footer approaches.
    // Errors stop the automatic trigger; the footer's explicit retry resumes it.
    LaunchedEffect(route, pagedDetail, listState, state.detailHasMore, state.detailLoadingMore, state.detailMoreError) {
        if (!pagedDetail || state.detailLoading || state.detailLoadingMore || !state.detailHasMore || state.detailMoreError != null) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.firstOrNull()
        vm.loadMoreDetail()
    }

    Box(modifier = Modifier.fillMaxSize()) {
    CtCompactPageScaffold(
        title = visual.title,
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        titleProgress = detailTitleProgress,
        navigationIcon = {
            if (selectionMode) {
                ui.feice.mochi.navigation.MochiBackButton(onClick = exitSelectionMode)
            } else {
                ui.feice.mochi.navigation.MochiBackButton(onClick = vm::backFromDetail)
            }
        },
    ) {
        item(key = "detail_hero_${route.hashCode()}") {
            DetailHero(
                visual = visual,
                songCount = songs.size,
                isPlayingContext = state.playback.queueTitle == visual.title && songs.isNotEmpty() && state.playback.currentSong?.id in songs.map { it.id },
                onPlay = {
                    if (songs.isNotEmpty()) vm.playQueue(songs, 0, visual.title) else vm.showEmptyPlaybackMessage()
                },
                onRename = if (canRenameLocalPlaylist) ({ vm.openRenamePlaylistDialog(route.playlistId) }) else null,
                onDelete = if (canDeleteLocalPlaylist) ({ vm.openDeletePlaylistDialog(route.playlistId) }) else null,
                onCollect = collectAction,
                isCollected = heroCollected,
                collectLabel = if (heroCollected) "已收藏" else "收藏",
                collectFilled = heroCollected,
                collectPending = collectPending,
                onFollow = if (canFollowArtist && artistRoute != null && !artistFollowPending) ({ vm.toggleArtistFollow(artistRoute.id) }) else null,
                isFollowed = isArtistFollowed,
                followPending = artistFollowPending,
                playLabel = playLabel,
                onSelect = if (songs.isNotEmpty() && !pagedDetail) ({
                    selectedSongIds.clear()
                    selectionMode = true
                }) else null,
                selectionMode = selectionMode,
                selectedCount = selectedSongs.size,
                allSelected = allSongsSelected,
                favoriteLabel = favoritePlan.label,
                favoritesEnabled = selectedSongs.isNotEmpty() && !favoritePending,
                playlistEnabled = selectedSongs.isNotEmpty(),
                onToggleSelectAll = toggleSelectAll,
                onDoneSelection = exitSelectionMode,
                onFavoriteSelected = favoriteSelected,
                onAddSelectedToPlaylist = addSelectedToPlaylist,
                onRemoveSelectedFromPlaylist = removeSelectedFromPlaylist,
                onClearRecents = if (route is DetailRoute.Local && route.kind == LocalKind.RECENTS && songs.isNotEmpty()) ({
                    vm.clearRecents()
                }) else null,
            )
        }
        if (introTitle.isNotEmpty() && introText.isNotBlank()) {
            item(key = "detail_intro_${route.hashCode()}") {
                ExpandableDetailIntro(
                    stateKey = route.hashCode().toString(),
                    title = introTitle,
                    text = introText,
                    collapsedMaxLines = if (route is DetailRoute.Artist) 3 else 2,
                )
            }
        }
        if (route is DetailRoute.Artist &&
            (state.detailArtistAlbums.isNotEmpty() || state.detailArtistAlbumsHasMore || state.detailArtistAlbumsError != null)
        ) {
            item(key = "detail_artist_albums_header_${route.id}") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtText(
                        "专辑",
                        style = AppleType.section.copy(fontSize = 20.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    CtText(
                        "共 ${state.detailArtistAlbumTotal.takeIf { it > 0 } ?: state.detailArtistAlbums.size} 张",
                        style = AppleType.caption,
                        color = colors.textSecondary,
                    )
                }
            }
            item(key = "detail_artist_albums_${route.id}") {
                ArtistAlbumsRow(
                    albums = state.detailArtistAlbums,
                    total = state.detailArtistAlbumTotal,
                    hasMore = state.detailArtistAlbumsHasMore,
                    loadingMore = state.detailArtistAlbumsLoadingMore,
                    error = state.detailArtistAlbumsError,
                    onOpen = { vm.openAlbum(it) },
                    onLoadMore = { vm.loadMoreArtistAlbums() },
                )
            }
        }
        when {
            state.detailLoading -> item(key = "detail_loading") {
                AppleLoadingState("正在加载曲目…", Modifier.padding(top = 20.dp))
            }
            state.detailError != null -> item(key = "detail_error") {
                AppleErrorState(state.detailError.orEmpty(), onRetry = vm::retryDetail, modifier = Modifier.padding(top = 8.dp))
            }
            songs.isEmpty() -> item(key = "detail_empty") {
                DetailEmpty(route, vm)
            }
            else -> {
                item(key = "tracks_header") {
                    if (route is DetailRoute.Daily) {
                        DailyTrackSectionHeader(count = songs.size)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CtText(if (route is DetailRoute.Artist) "热门歌曲" else "曲目", style = AppleType.section.copy(fontSize = 20.sp), color = colors.textPrimary, modifier = Modifier.weight(1f))
                            CtText(
                                when {
                                    pagedDetail -> "共 ${state.detailTotal.takeIf { it > 0 } ?: songs.size} 首"
                                    else -> "${songs.size} 首"
                                },
                                style = AppleType.caption,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
                mochiListSection(key = "detail_tracks_${visual.title}") {
                    rows(
                        count = songs.size,
                        key = { index -> "detail_track_${songs[index].id}_$index" },
                    ) { index ->
                        val song = songs[index]
                        val isCurrent = state.playback.currentSong?.id == song.id && state.playback.queueTitle == visual.title
                        val row = @Composable {
                            if (selectionMode) {
                                val selected = song.id in selectedSongIds
                                AppleSongRow(
                                    song = song,
                                    isCurrent = isCurrent,
                                    isPlaying = state.playback.isPlaying && isCurrent,
                                    isFavorite = isFavoriteSong(library.favorites, song),
                                    onFavorite = null,
                                    onClick = {
                                        if (selected) selectedSongIds.remove(song.id) else selectedSongIds.add(song.id)
                                    },
                                    more = {
                                        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                            ui.feice.mochi.basic.MochiCheckbox(checked = selected, onCheckedChange = null)
                                        }
                                    },
                                )
                            } else {
                                AppleSongRow(
                                    song = song,
                                    isCurrent = isCurrent,
                                    isPlaying = state.playback.isPlaying && isCurrent,
                                    isFavorite = isFavoriteSong(library.favorites, song),
                                    onFavorite = { vm.toggleFavorite(song) },
                                    onClick = { vm.playQueue(songs, index, visual.title) },
                                    more = {
                                        SongMenuButton(
                                            song = song,
                                            state = state,
                                            vm = vm,
                                            fromPlaylistId = visual.localPlaylistId,
                                            fromRecents = route is DetailRoute.Local && route.kind == LocalKind.RECENTS,
                                            buttonSize = 36.dp,
                                            iconSize = 18.dp,
                                        )
                                    },
                                )
                            }
                        }
                        // Cloud-backed playlists remove through the upstream
                        // API and only change state after success; only local
                        // playlists settle synchronously in place, so only
                        // they get the swipe gesture (cloud uses the menu).
                        val localPlaylist = if (visual.localPlaylistId != null) localMeta else null
                        if (!selectionMode && localPlaylist != null && localPlaylist.remoteListId == null) {
                            CtSwipeRow(
                                onAction = { vm.removeSongFromPlaylist(localPlaylist.id, song) },
                                actionLabel = "移除",
                                dividerInset = CompactRowDividerInset,
                            ) { row() }
                        } else {
                            row()
                        }
                    }
                }
                if (pagedDetail) {
                    item(key = "detail_paging_footer") {
                        val footNoun = if (route is DetailRoute.Album) "曲目" else "歌曲"
                        CtLoadMoreFooter(
                            loading = state.detailLoadingMore,
                            error = state.detailMoreError,
                            hasMore = state.detailHasMore,
                            onLoadMore = vm::loadMoreDetail,
                            loadingText = "正在加载下一页…",
                            errorText = state.detailMoreError?.let { "加载下一页失败：${it}" },
                            loadLabel = "加载更多$footNoun",
                        )
                    }
                }
            }
        }
        item(key = "detail_bottom_spacer") {
            Spacer(Modifier.height(28.dp + glassInset))
        }
    }
    }
}

/**
 * Long upstream introductions stay out of the hero. They collapse to a short
 * preview and only show a disclosure control when the real text overflows.
 */
@Composable
private fun ExpandableDetailIntro(
    stateKey: String,
    title: String,
    text: String,
    collapsedMaxLines: Int,
) {
    val colors = LocalAppleColors.current
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        CtText(
            text = title,
            style = AppleType.micro.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
            color = colors.accent,
        )
        Spacer(Modifier.height(4.dp))
        CtExpandableText(
            text = text,
            style = AppleType.caption.copy(fontSize = 14.sp, lineHeight = 21.sp),
            color = colors.textSecondary,
            collapsedLines = collapsedMaxLines,
            expandLabel = "展开",
            collapseLabel = "收起",
            actionColor = colors.accent,
            expanded = expanded,
            onExpandedChange = { expanded = it },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(
    visual: DetailVisual,
    songCount: Int,
    isPlayingContext: Boolean,
    onPlay: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onCollect: (() -> Unit)? = null,
    isCollected: Boolean = false,
    collectLabel: String = "收藏",
    collectFilled: Boolean = false,
    collectPending: Boolean = false,
    onFollow: (() -> Unit)? = null,
    isFollowed: Boolean = false,
    followPending: Boolean = false,
    playLabel: String = "播放全部",
    onSelect: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    selectedCount: Int = 0,
    allSelected: Boolean = false,
    favoriteLabel: String = "收藏",
    favoritesEnabled: Boolean = false,
    playlistEnabled: Boolean = false,
    onToggleSelectAll: (() -> Unit)? = null,
    onDoneSelection: (() -> Unit)? = null,
    onFavoriteSelected: (() -> Unit)? = null,
    onAddSelectedToPlaylist: (() -> Unit)? = null,
    onRemoveSelectedFromPlaylist: (() -> Unit)? = null,
    onClearRecents: (() -> Unit)? = null,
) {
    val colors = LocalAppleColors.current
    Box(modifier = Modifier.fillMaxWidth()) {
        // The root Fluid atmosphere runs continuously behind the fixed header
        // and hero. A hero-local wash used to create a horizontal colour seam
        // at the bottom of the new masthead, so details add no second plate.
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (visual.coverUrl.startsWith("http")) {
                AppleArt(
                    url = visual.coverUrl,
                    modifier = Modifier.size(202.dp).shadow(
                        24.dp,
                        if (visual.circularArt) CircleShape else MochiRoundedRectangle(16.dp),
                        ambientColor = colors.shadow,
                        spotColor = colors.shadow,
                    ),
                    cornerRadius = if (visual.circularArt) 101.dp else 16.dp,
                    key = visual.coverUrl,
                    contentDescription = visual.title,
                    cacheSize = 202.dp,
                )
            } else {
                val fallbackShape = if (visual.circularArt) CircleShape else MochiRoundedRectangle(24.dp)
                Box(
                    modifier = Modifier.size(202.dp).shadow(24.dp, fallbackShape, ambientColor = colors.shadow, spotColor = colors.shadow)
                        .clip(fallbackShape).background(Brush.linearGradient(visual.gradient)),
                    contentAlignment = Alignment.Center,
                ) {
                    CtIcon(
                        name = visual.icon,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.size(86.dp),
                        style = if (visual.iconFilled) ui.feice.mochi.icons.MochiIconStyle.Filled else ui.feice.mochi.icons.MochiIconStyle.Outline,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            ui.feice.mochi.effect.content.MochiBlurText(
                text = visual.title,
                style = AppleType.title.copy(fontSize = 26.sp, lineHeight = 31.sp, textAlign = TextAlign.Center),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 26.dp),
                contentAlignment = Alignment.Center,
            )
            val heroSubtitle = if (selectionMode) "已选 $selectedCount 首" else visual.subtitle
            if (heroSubtitle.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                ui.feice.mochi.effect.content.MochiBlurText(
                    text = heroSubtitle,
                    style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                )
            }
            Spacer(Modifier.height(18.dp))
            // One unified action row: the primary play capsule followed by the
            // secondary actions of the same 52dp glass height. In selection
            // mode the row becomes exactly 全选 + 完成 (one 52dp line on every
            // width), so longer labels like 取消全选 can never wrap and push
            // the list below.
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                },
                label = "detailHeroActions",
            ) { selecting ->
                if (selecting) {
                    // All selection controls share one compact single row so
                    // longer labels (取消全选/取消收藏) never wrap the layout.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DetailSecondaryAction(
                            icon = null,
                            label = if (allSelected) "取消全选" else "全选",
                            iconTint = colors.textPrimary,
                            onClick = onToggleSelectAll,
                            accessibilityLabel = if (allSelected) "取消全选" else "全选歌曲",
                            horizontalPadding = 14.dp,
                        )
                        DetailSecondaryAction(
                            icon = null,
                            label = favoriteLabel,
                            iconTint = colors.accent,
                            textColor = colors.accent,
                            onClick = if (favoritesEnabled) onFavoriteSelected else null,
                            accessibilityLabel = favoriteLabel,
                            horizontalPadding = 14.dp,
                        )
                        DetailSecondaryAction(
                            icon = null,
                            label = "加入歌单",
                            iconTint = colors.accent,
                            textColor = colors.accent,
                            onClick = if (playlistEnabled) onAddSelectedToPlaylist else null,
                            accessibilityLabel = "加入歌单",
                            horizontalPadding = 14.dp,
                        )
                        if (onRemoveSelectedFromPlaylist != null) {
                            DetailSecondaryAction(
                                icon = null,
                                label = "从歌单移除",
                                iconTint = colors.warningText,
                                textColor = colors.warningText,
                                onClick = if (playlistEnabled) onRemoveSelectedFromPlaylist else null,
                                accessibilityLabel = "从歌单移除",
                                horizontalPadding = 14.dp,
                            )
                        }
                        DetailSecondaryAction(
                            icon = null,
                            label = "完成",
                            iconTint = colors.textPrimary,
                            onClick = onDoneSelection,
                            accessibilityLabel = "完成多选",
                            horizontalPadding = 14.dp,
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DetailPrimaryAction(
                            label = playLabel,
                            accessibilityLabel = if (isPlayingContext) "从头播放" else playLabel,
                            onClick = onPlay,
                        )
                        if (onCollect != null) {
                            DetailSecondaryAction(
                                icon = "heart",
                                label = when {
                                    collectPending && collectFilled -> "取消中…"
                                    collectPending -> "收藏中…"
                                    else -> collectLabel
                                },
                                iconFilled = collectFilled,
                                iconTint = colors.favorite,
                                onClick = onCollect,
                                loading = collectPending,
                                accessibilityLabel = if (collectFilled) "取消收藏" else null,
                            )
                        } else if (isCollected) {
                            DetailSecondaryAction(
                                icon = "heart",
                                iconFilled = true,
                                label = "已收藏",
                                iconTint = colors.favorite,
                                onClick = null,
                            )
                        }
                        if (onFollow != null) {
                            DetailSecondaryAction(
                                icon = "user",
                                iconFilled = isFollowed,
                                label = if (isFollowed) "已关注" else "关注",
                                iconTint = if (isFollowed) colors.accent else colors.textPrimary,
                                onClick = onFollow,
                                accessibilityLabel = if (isFollowed) "取消关注歌手" else "关注歌手",
                            )
                        }
                        if (onRename != null) {
                            DetailSecondaryAction(
                                icon = "pencil",
                                label = "重命名",
                                iconTint = colors.textPrimary,
                                onClick = onRename,
                                accessibilityLabel = "重命名歌单",
                            )
                        }
                        if (onDelete != null) {
                            DetailSecondaryAction(
                                icon = "trash",
                                label = "删除",
                                iconTint = colors.warningText,
                                onClick = onDelete,
                                accessibilityLabel = "删除歌单",
                            )
                        }
                        if (onSelect != null) {
                            DetailSecondaryAction(
                                icon = "list-checks",
                                label = "多选",
                                iconTint = colors.textPrimary,
                                onClick = onSelect,
                                accessibilityLabel = "多选歌曲",
                            )
                        }
                        if (onClearRecents != null) {
                            DetailSecondaryAction(
                                icon = "trash",
                                label = "清空",
                                iconTint = colors.warningText,
                                onClick = onClearRecents,
                                accessibilityLabel = "清空最近播放",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailPrimaryAction(label: String, accessibilityLabel: String, onClick: () -> Unit) {
    GlassPillButton(
        label = label,
        onClick = onClick,
        primary = true,
        height = 52.dp,
        horizontalPadding = 22.dp,
        leadingIcon = "play",
        leadingIconStyle = ui.feice.mochi.icons.MochiIconStyle.Filled,
        iconSize = 24.dp,
        textStyle = AppleType.bodyMedium.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        accessibilityLabel = accessibilityLabel,
    )
}

/** Secondary glass capsule matching the hero's primary and collect pills. */
@Composable
private fun DetailSecondaryAction(
    icon: String?,
    label: String,
    iconTint: Color,
    onClick: (() -> Unit)?,
    iconFilled: Boolean = false,
    accessibilityLabel: String? = null,
    horizontalPadding: Dp = 20.dp,
    textColor: Color? = null,
    loading: Boolean = false,
) {
    // Heart / follow icons toggle outline↔filled in place: use the
    // magic-replace morph so the collect and follow buttons transform like the
    // other stateful glyphs instead of swapping vectors instantly.
    val morphVector = if (icon == "heart" || icon == "user") {
        rememberCtIcon(
            name = icon,
            style = if (iconFilled) ui.feice.mochi.icons.MochiIconStyle.Filled else ui.feice.mochi.icons.MochiIconStyle.Outline,
        )
    } else {
        null
    }
    GlassPillButton(
        label = label,
        onClick = { onClick?.invoke() },
        primary = false,
        enabled = onClick != null,
        height = 52.dp,
        horizontalPadding = horizontalPadding,
        leadingIcon = icon,
        leadingIconStyle = if (iconFilled) ui.feice.mochi.icons.MochiIconStyle.Filled else ui.feice.mochi.icons.MochiIconStyle.Outline,
        leadingIconVector = morphVector,
        iconSize = 18.dp,
        textColor = textColor,
        iconTint = iconTint,
        textStyle = AppleType.bodyMedium,
        accessibilityLabel = accessibilityLabel,
        loading = loading,
    )
}

/** Artist page albums: real upstream rows, newest first, with an explicit paged load-more card. */
@Composable
private fun ArtistAlbumsRow(
    albums: List<AlbumSummary>,
    total: Int,
    hasMore: Boolean,
    loadingMore: Boolean,
    error: String?,
    onOpen: (AlbumSummary) -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = LocalAppleColors.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(albums, key = { _, album -> "artist_album_${album.id}" }) { _, album ->
            Column(
                modifier = Modifier.width(134.dp).clip(MochiRoundedRectangle(12.dp))
                    .clickable(role = Role.Button) { onOpen(album) },
            ) {
                Box(modifier = Modifier.size(134.dp).clip(MochiRoundedRectangle(12.dp))) {
                    AppleArt(
                        url = album.coverUrl,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 12.dp,
                        key = "artist_album_${album.id}",
                        contentDescription = album.title,
                        cacheSize = 134.dp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                CtText(
                    album.title,
                    style = AppleType.songTitle.copy(fontSize = 14.sp),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.publishDate.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    CtText(
                        album.publishDate,
                        style = AppleType.caption.copy(fontSize = 12.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (hasMore || loadingMore || error != null) {
            item(key = "artist_albums_load_more") {
                val shape = MochiRoundedRectangle(12.dp)
                Column(
                    modifier = Modifier.width(116.dp).height(134.dp).clip(shape)
                        .background(colors.surface)
                        .border(0.75.dp, colors.divider, shape)
                        .clickable(enabled = !loadingMore, role = Role.Button, onClick = onLoadMore)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CtText(
                        when {
                            loadingMore -> "加载中…"
                            error != null -> "加载失败"
                            else -> "加载更多"
                        },
                        style = AppleType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accent,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    val loaded = albums.size
                    CtText(
                        when {
                            error != null -> "点击重试"
                            total > loaded -> "已载入 $loaded / $total 张"
                            else -> "点击加载"
                        },
                        style = AppleType.micro,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailEmpty(route: DetailRoute, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    when (route) {
        is DetailRoute.CollectedPlaylist -> AppleEmptyState(
            icon = { CtIcon("list-music", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(30.dp)) },
            title = "这张歌单暂时没有曲目",
            message = "暂时没有可播放的歌曲，请稍后重试。",
            actionLabel = "重试",
            onAction = vm::retryDetail,
        )
        is DetailRoute.Local -> when (route.kind) {
            LocalKind.FAVORITES -> AppleEmptyState(
                icon = { CtHeartIcon(filled = true, tint = colors.favorite, size = 30.dp) },
                title = "还没有喜爱的歌曲",
                message = "点歌曲右侧「⋯」或播放页的 ♡ 即可收藏。",
                actionLabel = "去搜索歌曲",
                onAction = { vm.backFromDetail(); vm.selectTab(AppleTab.SEARCH) },
            )
            LocalKind.RECENTS -> AppleEmptyState(
                icon = { CtIcon("history", contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(30.dp)) },
                title = "还没有播放记录",
                message = "播放歌曲后会自动出现在这里。",
            actionLabel = "回到主页",
                onAction = { vm.backFromDetail(); vm.selectTab(AppleTab.LISTEN_NOW) },
            )
            LocalKind.PLAYLIST -> AppleEmptyState(
                icon = { CtIcon("list-music", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(30.dp)) },
                title = "这张歌单还是空的",
                message = "在歌曲「⋯」菜单中选择「添加到歌单」即可添加。",
                actionLabel = "去搜索歌曲",
                onAction = { vm.backFromDetail(); vm.selectTab(AppleTab.SEARCH) },
            )
        }
        else -> AppleEmptyState(
            icon = { CtIcon("search", contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(30.dp)) },
            title = "暂时没有曲目",
            message = "暂时没有曲目，请稍后重试。",
            actionLabel = "重试",
            onAction = vm::retryDetail,
        )
    }
}
