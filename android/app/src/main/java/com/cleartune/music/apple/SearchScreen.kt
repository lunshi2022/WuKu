package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.data.Song
import java.util.Locale

@Composable
fun SearchScreen(state: AppleUiState, vm: AppleViewModel) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val result = state.searchResult
    val error = state.searchError
    // Typing only starts a 450ms debounce; keep the discovery page mounted
    // until a real request is in flight, and show the activity in the field.
    val pendingDebounce = state.searchQuery.isNotBlank() && !state.searching && result == null && error == null
    val busy = state.searching || pendingDebounce
    Column(modifier = Modifier.fillMaxSize()) {
        ui.feice.mochi.navigation.MochiTitleBar(
            title = "搜索",
            background = rememberCtBarBackground(),
            backgroundProgress = { 0f },
        )
        CtSearchField(
            value = state.searchQuery,
            busy = busy,
            onValueChange = vm::updateSearchQuery,
            onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
                vm.submitSearch()
            },
            onClear = vm::clearSearch,
            onCancel = vm::clearSearch,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.searching -> AppleLoadingState("正在搜索酷狗曲库…", Modifier.padding(top = 44.dp))
                error != null -> AppleErrorState(error, onRetry = { vm.submitSearch() }, modifier = Modifier.padding(top = 8.dp))
                result != null -> SearchResults(state, result, vm, keyboard)
                else -> SearchDiscovery(
                    state = state,
                    vm = vm,
                    pendingQuery = pendingDebounce,
                ) { term ->
                    keyboard?.hide()
                    focusManager.clearFocus()
                    vm.submitSearch(term)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchDiscovery(
    state: AppleUiState,
    vm: AppleViewModel,
    pendingQuery: Boolean,
    onTerm: (String) -> Unit,
) {
    val colors = LocalAppleColors.current
    val glassInset = LocalGlassBottomInset.current
    val recent = state.library.searches
    var editingHistory by rememberSaveable { mutableStateOf(false) }
    val pendingTerm = state.searchQuery.trim()
    val allHot = remember(state.browse?.hotGroups) {
        state.browse?.hotGroups.orEmpty().flatMap { SearchRules.trendKeywords(it, 10) }.distinct()
    }
    val suggestions = remember(pendingTerm, state.searchSuggestions, recent, allHot) {
        if (pendingTerm.isBlank()) {
            emptyList()
        } else {
            // Real upstream suggestions lead; local history and hot words that
            // match the input fill in only when upstream has no more hints.
            val remote = state.searchSuggestions
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(pendingTerm, ignoreCase = true) }
            val local = (recent + allHot).distinct()
                .filter { it.contains(pendingTerm, ignoreCase = true) && !it.equals(pendingTerm, ignoreCase = true) }
            (remote + local)
                .distinctBy { it.lowercase(Locale.ROOT) }
                .take(8)
        }
    }
    LaunchedEffect(recent) { if (recent.isEmpty()) editingHistory = false }
    val groups = remember(state.browse?.hotGroups) {
        SearchRules.trendGroups(state.browse?.hotGroups.orEmpty())
    }
    var selectedGroupName by rememberSaveable(groups.joinToString("|") { it.name }) {
        mutableStateOf(groups.firstOrNull()?.name.orEmpty())
    }
    val activeGroup = groups.firstOrNull { it.name == selectedGroupName } ?: groups.firstOrNull()
    val trends = remember(activeGroup) { SearchRules.trendKeywords(activeGroup, 10) }
    val trendMotion = MotionPolicy.isMotionEnabled(state.settings.liveMotion, LocalSystemAnimationScale.current)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Inserting search suggestions above the discovery feed must not keep the
    // old "最近搜索"/trends anchor: without returning to item 0, LazyColumn
    // preserves that anchor and clips the new suggestions under the search bar.
    LaunchedEffect(pendingTerm, state.searchSuggestions.isNotEmpty()) {
        if (pendingTerm.isNotEmpty()) listState.scrollToItem(0)
    }
    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(modifier = Modifier.fillMaxSize().mochiScrollIndicator(listState), contentPadding = PaddingValues(bottom = 28.dp + glassInset)) {
        if (pendingQuery) {
            item(key = "submit_hint") {
                SearchSubmitHint(query = pendingTerm, onClick = { onTerm(pendingTerm) })
            }
        }
        if (pendingQuery && suggestions.isNotEmpty()) {
            item(key = "suggestions_header") {
                CtText(
                    "搜索建议",
                    style = AppleType.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 22.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
                )
            }
            items(suggestions, key = { term -> "suggestion_$term" }) { term ->
                SearchSuggestionRow(term = term, query = pendingTerm, onClick = { onTerm(term) })
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = if (pendingQuery) 6.dp else 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtText(
                        "最近搜索",
                        style = AppleType.section.copy(fontSize = 20.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassPillButton(
                            label = if (editingHistory) "完成" else "编辑",
                            onClick = { editingHistory = !editingHistory },
                            primary = false,
                            height = 32.dp,
                            horizontalPadding = 10.dp,
                            textColor = colors.accent,
                            textStyle = AppleType.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            elevation = 3.dp,
                        )
                        GlassPillButton(
                            label = "全部清除",
                            onClick = {
                                editingHistory = false
                                vm.clearSearchHistory()
                            },
                            primary = false,
                            height = 32.dp,
                            horizontalPadding = 10.dp,
                            textColor = colors.accent,
                            textStyle = AppleType.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            elevation = 3.dp,
                        )
                    }
                }
            }
            item(key = "recent_chips") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recent.forEach { term ->
                        if (editingHistory) {
                            CtChip(
                                label = term,
                                onClick = { vm.removeSearchHistory(term) },
                                removable = true,
                            )
                        } else {
                            CtChip(
                                label = term,
                                onClick = { onTerm(term) },
                                leadingIcon = "history",
                            )
                        }
                    }
                }
            }
        }
        when {
            trends.isNotEmpty() -> {
                item(key = "trends_header") {
                    Spacer(Modifier.height(if (recent.isEmpty()) 8.dp else 18.dp))
                    SectionHeader(
                        title = "搜索趋势",
                        subtitle = if (groups.size > 1) "酷狗实时热搜" else activeGroup?.name?.ifBlank { null } ?: "实时热搜",
                    )
                }
                if (groups.size > 1) {
                    item(key = "trend_groups") {
                        HotGroupTabs(
                            groups = groups,
                            selected = activeGroup?.name.orEmpty(),
                            onSelect = { selectedGroupName = it },
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
                item(key = "trends_card") {
                    HotSearchCard(trends = trends, onTerm = onTerm)
                }
            }
            state.browseLoading || (state.browse == null && state.browseError == null) -> {
                item(key = "trends_loading_header") {
                    Spacer(Modifier.height(if (recent.isEmpty()) 8.dp else 18.dp))
                    SectionHeader(title = "搜索趋势", subtitle = "酷狗实时热搜")
                }
                item(key = "trends_loading") {
                    HotSearchSkeleton(motionEnabled = trendMotion)
                }
            }
            else -> {
                if (recent.isEmpty()) {
                    item(key = "trends_empty") {
                        AppleErrorState(
                            state.browseError ?: "暂时没有搜索趋势，直接输入关键词试试。",
                            onRetry = vm::refreshBrowse,
                            modifier = Modifier.padding(top = 32.dp),
                        )
                    }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "discovery_bottom") {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    ScrollToTopOverlay(
        listState = listState,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = ScrollToTopEndInset, bottom = scrollToTopChromeInset() + ScrollToTopChromeGap),
    )
    }
}

@Composable
private fun SearchSubmitHint(query: String, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MochiRoundedRectangle(16.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.divider, MochiRoundedRectangle(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 10.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtIcon("search", contentDescription = null, tint = colors.accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        CtText(
            "搜索“${query}”",
            style = AppleType.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CtIcon("chevron-right", contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SearchSuggestionRow(term: String, query: String, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(MochiRoundedRectangle(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtIcon(
            name = "search",
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(10.dp))
        CtText(
            text = term,
            style = AppleType.bodyMedium.copy(fontSize = 15.sp),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HotGroupTabs(groups: List<HotGroup>, selected: String, onSelect: (String) -> Unit) {
    ui.feice.mochi.basic.MochiChipGroup(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        spacing = 8.dp,
    ) {
        groups.forEach { group ->
            ui.feice.mochi.basic.MochiChip(
                label = group.name,
                selected = group.name == selected,
                onClick = { onSelect(group.name) },
            )
        }
    }
}

@Composable
private fun HotSearchCard(trends: List<String>, onTerm: (String) -> Unit) {
    val colors = LocalAppleColors.current
    ui.feice.mochi.basic.MochiSurface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = MochiRoundedRectangle(22.dp),
        color = colors.surface,
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
            trends.chunked(2).forEachIndexed { rowIndex, pair ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { column, term ->
                        val rank = rowIndex * 2 + column + 1
                        HotSearchCell(
                            rank = rank,
                            term = term,
                            modifier = Modifier.weight(1f),
                            onClick = { onTerm(term) },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HotSearchCell(
    rank: Int,
    term: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val top = rank <= 3
    ui.feice.mochi.basic.MochiSurface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MochiRoundedRectangle(14.dp),
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtText(
                String.format(Locale.US, "%02d", rank),
                style = AppleType.subhead.copy(
                    fontWeight = if (top) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = 16.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = if (top) colors.accent else colors.textTertiary,
                maxLines = 1,
                modifier = Modifier.width(28.dp),
            )
            Spacer(Modifier.width(4.dp))
            CtText(
                term,
                style = AppleType.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = if (top) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HotSearchSkeleton(motionEnabled: Boolean) {
    val colors = LocalAppleColors.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .semantics { contentDescription = "正在获取搜索趋势" },
    ) {
        ui.feice.mochi.basic.MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth().height(252.dp),
            shape = MochiRoundedRectangle(22.dp),
        ) {
            Column {
                repeat(5) {
                    CtText("正在同步搜索趋势…", style = AppleType.caption, color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun SearchResults(
    state: AppleUiState,
    result: ExploreSearch,
    vm: AppleViewModel,
    keyboard: SoftwareKeyboardController?,
) {
    val colors = LocalAppleColors.current
    val glassInset = LocalGlassBottomInset.current
    val motionEnabled = MotionPolicy.isMotionEnabled(state.settings.liveMotion, LocalSystemAnimationScale.current)
    val songs = result.songs
    val isEmpty = songs.isEmpty() && result.artists.isEmpty() && result.albums.isEmpty()
    LaunchedEffect(result.query) {
        AppleArtLoader.prefetch(
            buildList {
                songs.firstOrNull()?.coverUrl?.let(::add)
                result.artists.take(6).forEach { add(it.avatarUrl) }
                result.albums.take(6).forEach { add(it.coverUrl) }
            },
            AppleArtLoader.PREFETCH_SIZE,
        )
        AppleArtLoader.prefetch(
            songs.drop(1).take(10).map { it.coverUrl },
            AppleArtLoader.PREFETCH_SIZE,
        )
    }
    if (isEmpty) {
        val partial = SearchRules.partialFailure(SearchResultTab.ALL, result.partialFailures)
        if (partial != null) {
            AppleErrorState(
                "搜索没有全部完成：${partial.message}",
                onRetry = { vm.submitSearch() },
                modifier = Modifier.padding(top = 24.dp),
            )
            return
        }
        AppleEmptyState(
            icon = { CtIcon("search", contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(30.dp)) },
            title = "没有找到“${state.searchQuery}”",
            message = "检查一下拼写，或换一个歌手、歌名再试试。",
            modifier = Modifier.padding(top = 34.dp),
            actionLabel = "清空搜索",
            onAction = vm::clearSearch,
        )
        return
    }
    val tabs = remember(result.artists.isNotEmpty(), result.albums.isNotEmpty(), songs.isNotEmpty()) {
        SearchRules.tabs(songs.isNotEmpty(), result.artists.isNotEmpty(), result.albums.isNotEmpty())
    }
    val canLoadMoreSongs = !state.searchPreparingAll && SearchRules.canLoadMore(songs, result.songTotal, state.searchNextPage)
    // Keyed on the query, not the result object: appending later song pages
    // replaces the result but must keep the chosen tab and scroll position.
    // Remembered as saveable so opening an artist/album detail and coming back
    // restores the chosen category instead of dropping the user on 综合.
    var selectedTab by rememberSaveable(result.query) { mutableStateOf(tabs.first()) }
    val tab = if (selectedTab in tabs) selectedTab else tabs.first()
    val scrollKey = SearchRules.scrollKey(result.query, tab)
    val savedPosition = remember(tab, result.query) { vm.searchScrollMemory.get(scrollKey) }
    val listState = remember(tab, result.query) {
        LazyListState(savedPosition?.index ?: 0, savedPosition?.offset ?: 0)
    }
    // Keep the remembered position across tab switches and detail navigation:
    // seed the state for the common case, then snap after the first layout.
    // Returning from a detail page can reset a freshly seeded list during its
    // first measure, so the explicit restore waits a frame; live scroll
    // tracking starts only after it so a transient zero cannot overwrite the
    // saved position.
    LaunchedEffect(listState, scrollKey, savedPosition) {
        if (savedPosition != null) {
            withFrameNanos { }
            withFrameNanos { }
            if (listState.firstVisibleItemIndex != savedPosition.index ||
                listState.firstVisibleItemScrollOffset != savedPosition.offset
            ) {
                listState.scrollToItem(savedPosition.index, savedPosition.offset)
            }
        }
        snapshotFlow {
            SearchScrollMemory.Position(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }.collect { position ->
            vm.searchScrollMemory.put(scrollKey, position.index, position.offset)
        }
    }
    DisposableEffect(listState) {
        onDispose {
            vm.searchScrollMemory.put(scrollKey, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (tabs.size > 1) {
            MochiSegmented(
                options = tabs.map { it to it.label },
                selected = tab,
                onSelect = { selectedTab = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp + glassInset),
        ) {
            val partial = SearchRules.partialFailure(tab, result.partialFailures)
            if (partial != null) {
                item(key = "partial_failure") {
                    PartialFailureNotice(partial.message, onRetry = { vm.submitSearch() })
                }
            }
            when (tab) {
                SearchResultTab.ALL -> {
                    if (songs.isNotEmpty()) {
                        item(key = "top_result") {
                            SectionHeader(title = "最佳匹配")
                            TopResultCard(
                                song = songs.first(),
                                isCurrent = state.playback.currentSong?.id == songs.first().id,
                                onClick = {
                                    vm.rememberCurrentSearch()
                                    vm.playQueue(songs, 0, "搜索：${state.searchQuery}")
                                },
                                more = { SongMenuButton(songs.first(), state, vm, buttonSize = 40.dp, iconSize = 21.dp) },
                            )
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    if (result.artists.isNotEmpty()) {
                        item(key = "artists_header") { SectionHeader(title = "艺人") }
                        item(key = "artists_row") {
                            ArtistRow(
                                artists = result.artists,
                                onOpen = { artist ->
                                    keyboard?.hide()
                                    vm.rememberCurrentSearch()
                                    vm.openArtist(artist)
                                },
                            )
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    if (result.albums.isNotEmpty()) {
                        item(key = "albums_header") { SectionHeader(title = "专辑") }
                        item(key = "albums_row") {
                            AlbumRow(
                                albums = result.albums,
                                onOpen = { album ->
                                    keyboard?.hide()
                                    vm.rememberCurrentSearch()
                                    vm.openAlbum(album)
                                },
                            )
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    val rows = SearchRules.visibleSongs(tab, songs)
                    if (rows.isNotEmpty()) {
                        item(key = "songs_header") {
                            SearchSongsHeader(
                                subtitle = "共 ${result.songTotal} 首相关歌曲",
                                loading = state.searchPreparingAll,
                                onPlayAll = vm::playAllSearch,
                            )
                        }
                        item(key = "songs_all_${result.query}") {
                            ui.feice.mochi.list.MochiListCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                                rows.forEach { row ->
                                    SearchSongItem(state, row.value, songs, row.index, vm)
                                }
                            }
                        }
                        if (canLoadMoreSongs || state.searchLoadingMore || state.searchLoadMoreError != null) {
                            item(key = "songs_footer") {
                                CtLoadMoreFooter(
                                    loading = state.searchLoadingMore,
                                    error = state.searchLoadMoreError,
                                    hasMore = canLoadMoreSongs,
                                    onLoadMore = vm::loadMoreSearchSongs,
                                    idleAutoTrigger = true,
                                )
                            }
                        }
                    }
                }
                SearchResultTab.SONGS -> {
                    val rows = SearchRules.visibleSongs(tab, songs)
                    item(key = "songs_header") {
                        SearchSongsHeader(
                            subtitle = "共 ${result.songTotal} 首相关歌曲",
                            loading = state.searchPreparingAll,
                            onPlayAll = vm::playAllSearch,
                        )
                    }
                    item(key = "songs_only_${result.query}") {
                        ui.feice.mochi.list.MochiListCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                            rows.forEach { row ->
                                SearchSongItem(state, row.value, songs, row.index, vm)
                            }
                        }
                    }
                    if (canLoadMoreSongs || state.searchLoadingMore || state.searchLoadMoreError != null) {
                        item(key = "songs_footer") {
                            CtLoadMoreFooter(
                                    loading = state.searchLoadingMore,
                                    error = state.searchLoadMoreError,
                                    hasMore = canLoadMoreSongs,
                                    onLoadMore = vm::loadMoreSearchSongs,
                                    idleAutoTrigger = true,
                                )
                        }
                    }
                }
                SearchResultTab.ARTISTS -> {
                    item(key = "artists_list_header") {
                        SectionHeader(title = "相关艺人")
                    }
                    itemsIndexed(
                        result.artists,
                        key = { _, artist -> "artist_${artist.id}" },
                    ) { _, artist ->
                        ArtistResultRow(artist) {
                            keyboard?.hide()
                            vm.rememberCurrentSearch()
                            vm.openArtist(artist)
                        }
                    }
                }
                SearchResultTab.ALBUMS -> {
                    item(key = "albums_list_header") {
                        SectionHeader(title = "相关专辑")
                    }
                    itemsIndexed(
                        result.albums,
                        key = { _, album -> "album_${album.id}" },
                    ) { _, album ->
                        AlbumResultRow(album) {
                            keyboard?.hide()
                            vm.rememberCurrentSearch()
                            vm.openAlbum(album)
                        }
                    }
                }
            }
        }
        ScrollToTopOverlay(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = ScrollToTopEndInset, bottom = scrollToTopChromeInset() + ScrollToTopChromeGap),
        )
        }
    }
}

@Composable
private fun SearchSongItem(
    state: AppleUiState,
    song: Song,
    songs: List<Song>,
    index: Int,
    vm: AppleViewModel,
) {
    AppleSongRow(
        song = song,
        isCurrent = state.playback.currentSong?.id == song.id,
        isPlaying = state.playback.isPlaying && state.playback.currentSong?.id == song.id,
        isFavorite = state.library.favorites.any { it.id == song.id },
        onFavorite = { vm.toggleFavorite(song) },
        onClick = {
            vm.rememberCurrentSearch()
            vm.playQueue(songs, index, "搜索：${state.searchQuery}")
        },
        more = { SongMenuButton(song, state, vm, buttonSize = 36.dp, iconSize = 18.dp) },
    )
}

@Composable
private fun SearchSongsHeader(subtitle: String, loading: Boolean, onPlayAll: () -> Unit) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CtText("歌曲", style = AppleType.section, color = colors.textPrimary)
            Spacer(Modifier.height(3.dp))
            CtText(subtitle, style = AppleType.caption, color = colors.textSecondary)
        }
        ui.feice.mochi.basic.MochiButton(
            onClick = onPlayAll,
            enabled = !loading,
            style = ui.feice.mochi.basic.MochiButtonStyle.ProminentGlass,
            minHeight = 42.dp,
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            // Keep the pill width and label stable while the queue is being
            // prepared: the leading icon slot simply swaps to a small spinner.
            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                if (loading) {
                    ui.feice.mochi.basic.MochiActivityIndicator(
                        color = ui.feice.mochi.theme.LocalContentColor.current,
                        size = 16.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    CtIcon(
                        name = "play",
                        contentDescription = null,
                        style = ui.feice.mochi.icons.MochiIconStyle.Filled,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            CtText(
                "播放全部",
                style = AppleType.bodyMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PartialFailureNotice(message: String, onRetry: () -> Unit) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MochiRoundedRectangle(16.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.divider, MochiRoundedRectangle(16.dp))
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtIcon("circle-alert", contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        CtText(
            message,
            style = AppleType.caption.copy(fontSize = 13.sp),
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        RetryPill(onClick = onRetry)
    }
}

@Composable
private fun ArtistRow(artists: List<ArtistSummary>, onOpen: (ArtistSummary) -> Unit) {
    val colors = LocalAppleColors.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        itemsIndexed(artists, key = { _, artist -> "artist_${artist.id}" }) { _, artist ->
            Column(
                modifier = Modifier.width(86.dp).clip(MochiRoundedRectangle(14.dp)).clickable { onOpen(artist) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(82.dp).clip(CircleShape)) {
                    AppleArt(artist.avatarUrl, Modifier.fillMaxSize(), cornerRadius = 41.dp, key = artist.id, contentDescription = artist.name, cacheSize = 82.dp, placeholderIcon = "user")
                }
                Spacer(Modifier.height(7.dp))
                CtText(artist.name, style = AppleType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (artist.songCount > 0) CtText("${artist.songCount} 首歌曲", style = AppleType.micro.copy(fontWeight = FontWeight.Normal), color = colors.textTertiary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AlbumRow(albums: List<AlbumSummary>, onOpen: (AlbumSummary) -> Unit) {
    val colors = LocalAppleColors.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(albums, key = { _, album -> "album_${album.id}" }) { _, album ->
            Column(
                modifier = Modifier.width(134.dp).clip(MochiRoundedRectangle(12.dp)).clickable { onOpen(album) },
            ) {
                Box(modifier = Modifier.size(134.dp).clip(MochiRoundedRectangle(12.dp))) {
                    AppleArt(album.coverUrl, Modifier.fillMaxSize(), cornerRadius = 12.dp, key = album.id, contentDescription = album.title, cacheSize = 134.dp)
                }
                Spacer(Modifier.height(8.dp))
                CtText(album.title, style = AppleType.songTitle.copy(fontSize = 14.sp), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                CtText(album.artist, style = AppleType.caption.copy(fontSize = 12.sp), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ArtistResultRow(artist: ArtistSummary, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    val density = LocalDensity.current
    val heroArtPx = remember(density) { with(density) { 202.dp.roundToPx() } }
    // Warm the exact hero raster size while the row is visible so opening the
    // artist page does not start from the gradient placeholder.
    LaunchedEffect(artist.avatarUrl, heroArtPx) {
        AppleArtLoader.prefetch(listOf(artist.avatarUrl), heroArtPx)
    }
    val meta = buildList {
        if (artist.songCount > 0) add("${artist.songCount} 首歌曲")
        if (artist.albumCount > 0) add("${artist.albumCount} 张专辑")
    }.joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MochiRoundedRectangle(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(54.dp).clip(CircleShape)) {
            AppleArt(artist.avatarUrl, Modifier.fillMaxSize(), cornerRadius = 27.dp, key = "list_artist_${artist.id}", contentDescription = artist.name, cacheSize = 54.dp, placeholderIcon = "user")
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            CtText(artist.name, style = AppleType.songTitle, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                CtText(meta, style = AppleType.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CtIcon("chevron-right", contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AlbumResultRow(album: AlbumSummary, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    val density = LocalDensity.current
    val heroArtPx = remember(density) { with(density) { 202.dp.roundToPx() } }
    LaunchedEffect(album.coverUrl, heroArtPx) {
        AppleArtLoader.prefetch(listOf(album.coverUrl), heroArtPx)
    }
    val meta = buildList {
        if (album.artist.isNotBlank()) add(album.artist)
        if (album.songCount > 0) add("${album.songCount} 首歌曲")
    }.joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MochiRoundedRectangle(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(54.dp).clip(MochiRoundedRectangle(13.dp))) {
            AppleArt(album.coverUrl, Modifier.fillMaxSize(), cornerRadius = 13.dp, key = "list_album_${album.id}", contentDescription = album.title, cacheSize = 54.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            CtText(album.title, style = AppleType.songTitle, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                CtText(meta, style = AppleType.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CtIcon("chevron-right", contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TopResultCard(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    more: @Composable () -> Unit,
) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(142.dp).clip(MochiRoundedRectangle(22.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.divider, MochiRoundedRectangle(22.dp))
            .clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleArt(song.coverUrl, Modifier.size(100.dp), cornerRadius = 13.dp, key = song.id.ifBlank { song.title }, contentDescription = song.title, cacheSize = 100.dp)
        Spacer(Modifier.width(15.dp))
        Column(Modifier.weight(1f)) {
            CtText(song.title, style = AppleType.title.copy(fontSize = 22.sp, lineHeight = 26.sp), color = if (isCurrent) colors.accent else colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            CtText(song.artist, style = AppleType.bodyMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            modifier = Modifier.padding(start = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopResultGlassButton(
                contentDescription = "播放${song.title}",
                primary = true,
                onClick = onClick,
            ) {
                CtIcon(
                    name = "play",
                    contentDescription = null,
                    style = ui.feice.mochi.icons.MochiIconStyle.Filled,
                    modifier = Modifier.padding(start = 2.dp).size(27.dp),
                )
            }
            more()
        }
    }
}

/** Circular Mochi glass action used by the best-match card (prominent glass for play, clear glass for overflow). */
@Composable
private fun TopResultGlassButton(
    contentDescription: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    ui.feice.mochi.basic.MochiIconButton(
        onClick = onClick,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        style = if (primary) ui.feice.mochi.basic.MochiButtonStyle.ProminentGlass else ui.feice.mochi.basic.MochiButtonStyle.Glass,
        size = 44.dp,
        content = icon,
    )
}
