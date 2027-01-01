package com.cleartune.music.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.data.DailyPayload
import kotlinx.coroutines.flow.first
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiSkeleton
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.effect.content.MochiMarqueeText
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

/**
 * 主页（聆听）——Mochi 大标题懒加载页：
 * - 大标题「主页」随内容滚出，滚到顶栏下收起成紧凑小标题（MochiLazyLargeTitleScaffold）
 * - 下拉刷新由 Mochi 的 refresh 状态机接管（refreshDaily 结束后收起指示器）
 * - 页面自带 16dp 统一水平边距、状态栏/底部安全区与回弹
 * - 卡片/提示卡/骨架屏/文字滚动全部使用 Mochi 组件
 */
@Composable
fun ListenNowScreen(state: AppleUiState, vm: AppleViewModel) {
    val daily = state.daily
    val glassInset = LocalGlassBottomInset.current
    val listState = rememberLazyListState()
    CtLargeTitlePageScaffold(
        title = "主页",
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        onRefresh = if (daily != null && !state.dailyLoading) {
            {
                vm.refreshDaily()
                vm.state.first { !it.dailyLoading && !it.dailyRefreshing }
            }
        } else {
            null
        },
    ) {
        if (daily != null) {
            item(key = "home_head", contentType = "home_head") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HomeGreeting(state)
                    Spacer(Modifier.height(14.dp))
                    HomeFeatureRow(homeFeed(daily, state), state, vm)
                    if (state.account?.authenticated != true) {
                        Spacer(Modifier.height(20.dp))
                        FluidLoginHint(onLogin = vm::openQrLogin)
                    }
                }
            }
            val exclusiveRows = homeFeed(daily, state).exclusivePlaylists.chunked(2)
            if (exclusiveRows.isNotEmpty()) {
                item(key = "exclusive_header") {
                    SectionHeader(title = "专属推荐", inset = 0.dp)
                }
                item(key = "exclusive_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                        exclusiveRows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                pair.forEach { playlist ->
                                    PlaylistGridCard(
                                        playlist = playlist,
                                        modifier = Modifier.weight(1f),
                                        onClick = { vm.openRemotePlaylist(playlist) },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                val browse = state.browse
                val loading = state.browseLoading || state.browseRefreshing ||
                    (browse == null && state.browseError == null)
                val playlistsFailed = BrowseFeedRules.playlistsFailed(browse)
                when {
                    loading -> {
                        item(key = "exclusive_header") {
                            SectionHeader(title = "专属推荐", inset = 0.dp)
                        }
                        item(key = "exclusive_loading") {
                            PlaylistGridSkeleton()
                        }
                    }
                    playlistsFailed -> {
                        item(key = "exclusive_header") {
                            SectionHeader(title = "专属推荐", inset = 0.dp)
                        }
                        item(key = "exclusive_error") {
                            AppleErrorState(
                                state.browseError ?: "专属推荐加载失败，请检查网络后重试。",
                                onRetry = vm::refreshBrowse,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    // Upstream genuinely returned no recommended playlists: keep the section hidden.
                    else -> Unit
                }
            }
        } else {
            item(key = "home_status") {
                when {
                    state.dailyLoading -> HomeLoadingSkeleton()
                    state.dailyError != null -> AppleErrorState(
                        state.dailyError.orEmpty(),
                        onRetry = { vm.refreshDaily() },
                        modifier = Modifier.padding(top = 36.dp),
                    )
                    else -> HomeLoadingSkeleton()
                }
            }
        }
        item(key = "home_bottom_spacer") {
            Spacer(Modifier.height(30.dp + glassInset))
        }
    }
}

private fun homeFeed(daily: DailyPayload, state: AppleUiState) = HomeFeedRules.plan(
    daily = daily,
    browse = state.browse,
    browseLoading = state.browseLoading,
    popularPicks = state.popularPicks,
)

@Composable
private fun HomeGreeting(state: AppleUiState) {
    val colors = LocalAppleColors.current
    CtText(
        text = greetingLine(state),
        style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        color = colors.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun HomeFeatureRow(
    feed: HomeFeedPlan,
    state: AppleUiState,
    vm: AppleViewModel,
) {
    val dailyFeature = feed.daily
    // Start the near-live home artwork as soon as the feed is planned, in
    // on-screen order. Cards joining later share the same in-flight tasks.
    LaunchedEffect(feed) {
        AppleArtLoader.prefetch(buildList {
            feed.daily?.coverUrl?.takeIf { it.isNotBlank() }?.let(::add)
            when (val secondary = feed.secondary) {
                is HomeSecondaryFeature.TopPicksFeature -> secondary.songs.firstOrNull()?.coverUrl
                is HomeSecondaryFeature.PlaylistFeature -> secondary.playlist.coverUrl
                else -> null
            }?.takeIf { it.isNotBlank() }?.let(::add)
            feed.exclusivePlaylists.take(6).forEach { add(it.coverUrl) }
        })
    }
    if (dailyFeature == null) {
        HomeFeatureTilesSkeleton()
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FeatureTile(
            label = "今日精选",
            title = "每日推荐",
            coverUrl = dailyFeature.coverUrl,
            artKey = dailyFeature.artKey,
            playContentDescription = "播放每日推荐，共 ${dailyFeature.queue.size} 首",
            modifier = Modifier.weight(1f),
            onClick = vm::openDaily,
            onPlay = { vm.playQueue(dailyFeature.queue, 0, "每日推荐") },
        )
        when (val secondary = feed.secondary) {
            is HomeSecondaryFeature.TopPicksFeature -> {
                val first = secondary.songs.first()
                FeatureTile(
                    label = "热门好歌精选",
                    title = first.title,
                    coverUrl = first.coverUrl,
                    artKey = "popular_picks_${first.id}",
                    playContentDescription = "播放热门好歌精选，共 ${secondary.songs.size} 首",
                    modifier = Modifier.weight(1f),
                    onClick = vm::openPopularPicks,
                    onPlay = { vm.playQueue(secondary.songs, 0, "热门好歌精选") },
                )
            }
            is HomeSecondaryFeature.PlaylistFeature -> {
                val playlist = secondary.playlist
                FeatureTile(
                    label = "专属推荐",
                    title = playlist.title,
                    coverUrl = playlist.coverUrl,
                    artKey = playlist.id,
                    badge = playlist.playCount.takeIf { it > 0 }?.let(::formatCount),
                    playContentDescription = "播放${playlist.title}",
                    modifier = Modifier.weight(1f),
                    onClick = { vm.openRemotePlaylist(playlist) },
                    onPlay = { vm.playRemotePlaylist(playlist) },
                )
            }
            null -> Unit
            HomeSecondaryFeature.TopPicksLoading -> FeatureTileLoading(Modifier.weight(1f), label = "热门好歌精选")
            HomeSecondaryFeature.PlaylistLoading -> FeatureTileLoading(Modifier.weight(1f), label = "专属推荐")
        }
    }
}

/**
 * 主页/榜单共用的大卡：MochiSurface（连续曲率圆角 + Mochi 按压反馈）承载，
 * 封面用 G2 圆角，播放键走 Mochi Tonal 圆钮，长标题交给 MochiMarqueeText（仅溢出时滚动，带边缘渐隐）。
 */
@Composable
internal fun FeatureTile(
    title: String,
    coverUrl: String,
    artKey: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    badge: String? = null,
    playContentDescription: String = "播放$title",
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val artShape = MochiRoundedRectangle(21.dp)
    MochiSurface(
        onClick = onClick,
        modifier = modifier,
        shape = MochiRoundedRectangle(28.dp),
        color = colors.surface,
        contentColor = colors.textPrimary,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(artShape)) {
                AppleArt(
                    coverUrl,
                    Modifier.fillMaxSize(),
                    cornerRadius = 21.dp,
                    key = artKey,
                    contentDescription = title,
                    cacheSize = 160.dp,
                )
                if (!badge.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.align(Alignment.BottomStart).padding(9.dp).clip(MochiCapsule)
                            .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CtIcon("play", contentDescription = null, tint = Color.White, style = ui.feice.mochi.icons.MochiIconStyle.Filled, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(2.dp))
                        CtText(badge, style = AppleType.micro, color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 5.dp, end = 1.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (!label.isNullOrBlank()) {
                        CtText(
                            label,
                            style = AppleType.caption.copy(fontSize = 12.sp),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    FeatureTileTitle(title, colors.textPrimary)
                }
                GlassCircleButton(
                    onClick = onPlay,
                    size = 39.dp,
                    elevation = 6.dp,
                ) {
                    CtIcon(
                        name = "play",
                        contentDescription = playContentDescription,
                        tint = colors.accent,
                        modifier = Modifier.size(25.dp),
                        style = ui.feice.mochi.icons.MochiIconStyle.Filled,
                    )
                }
            }
        }
    }
}

/** Same geometry as the Mochi card while its labelled source is still loading (MochiSkeleton sweep). */
@Composable
private fun FeatureTileLoading(modifier: Modifier = Modifier, label: String) {
    val colors = LocalAppleColors.current
    Column(
        modifier = modifier.clip(MochiRoundedRectangle(28.dp)).background(colors.surface).padding(10.dp),
    ) {
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = MochiRoundedRectangle(21.dp),
        ) {}
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 5.dp, end = 1.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CtText(label, style = AppleType.caption.copy(fontSize = 12.sp), color = colors.textSecondary, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                MochiSkeleton(
                    loading = true,
                    modifier = Modifier.fillMaxWidth().height(20.dp),
                    shape = MochiRoundedRectangle(8.dp),
                ) {
                    CtText("正在同步…", style = AppleType.cardTitle.copy(fontSize = 19.sp, lineHeight = 23.sp), maxLines = 1)
                }
            }
            Spacer(Modifier.size(39.dp))
        }
    }
}

/** Home loading placeholder mirroring the whole real layout: greeting, feature tiles, section header and playlist grid. */
@Composable
private fun HomeLoadingSkeleton() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MochiSkeleton(
            loading = true,
            modifier = Modifier.width(148.dp).height(16.dp),
            shape = MochiRoundedRectangle(8.dp),
        ) {}
        HomeFeatureTilesSkeleton()
        Spacer(Modifier.height(6.dp))
        MochiSkeleton(
            loading = true,
            modifier = Modifier.width(96.dp).height(24.dp),
            shape = MochiRoundedRectangle(10.dp),
        ) {}
        PlaylistGridSkeleton()
    }
}

@Composable
private fun PlaylistGridSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(2) {
                    PlaylistGridCardSkeleton(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HomeFeatureTilesSkeleton() {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(2) {
            HomeFeatureTileSkeleton(Modifier.weight(1f))
        }
    }
}

/** Same geometry as [FeatureTile] while the daily batch is still loading. */
@Composable
private fun HomeFeatureTileSkeleton(modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    Column(
        modifier = modifier.clip(MochiRoundedRectangle(28.dp)).background(colors.surface).padding(10.dp),
    ) {
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = MochiRoundedRectangle(21.dp),
        ) {}
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 5.dp, end = 1.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MochiSkeleton(
                    loading = true,
                    modifier = Modifier.width(64.dp).height(12.dp),
                    shape = MochiRoundedRectangle(6.dp),
                ) {}
                Spacer(Modifier.height(6.dp))
                MochiSkeleton(
                    loading = true,
                    modifier = Modifier.fillMaxWidth().height(20.dp),
                    shape = MochiRoundedRectangle(8.dp),
                ) {}
            }
            Spacer(Modifier.size(39.dp))
        }
    }
}

/** Same geometry as [PlaylistGridCard] while the exclusive-recommendation grid is loading. */
@Composable
private fun PlaylistGridCardSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = MochiRoundedRectangle(20.dp),
        ) {}
        Spacer(Modifier.height(9.dp))
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth(0.82f).height(15.dp),
            shape = MochiRoundedRectangle(7.dp),
        ) {}
        Spacer(Modifier.height(6.dp))
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth(0.55f).height(15.dp),
            shape = MochiRoundedRectangle(7.dp),
        ) {}
    }
}

/**
 * Home card title through MochiMarqueeText: only overflows scroll horizontally,
 * with real edge fade; reduced-motion / system scale 0 falls back to two lines.
 */
@Composable
private fun FeatureTileTitle(text: String, color: Color) {
    val style = AppleType.cardTitle.copy(fontSize = 19.sp, lineHeight = 23.sp)
    if (LocalSystemAnimationScale.current > 0f) {
        MochiMarqueeText(
            text = text,
            style = style,
            color = color,
            iterations = Int.MAX_VALUE,
            velocity = 30.dp,
            pauseMillis = 1200,
            fadeLength = 24.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        CtText(text, style = style, color = color, maxLines = 2, overflow = TextOverflow.Clip)
    }
}

/** 未登录提示：MochiListSection 单行（标题 + 副标题 + 扫码登录按钮）。 */
@Composable
private fun FluidLoginHint(onLogin: () -> Unit) {
    val colors = LocalAppleColors.current
    MochiListCard {
        MochiListRow(
            title = "登录酷狗音乐",
            subtitle = "同步每日推荐、会员权益与云歌单",
            leading = {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CtIcon("user", contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                }
            },
            leadingStyle = ui.feice.mochi.list.MochiListLeadingStyle.Tile,
            trailing = {
                MochiButton(
                    onClick = onLogin,
                    style = ui.feice.mochi.basic.MochiButtonStyle.Filled,
                    minHeight = 36.dp,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                ) {
                    CtText("扫码登录", style = AppleType.caption.copy(fontWeight = FontWeight.SemiBold))
                }
            },
        )
    }
}

private fun greetingLine(state: AppleUiState): String {
    val hour = java.time.LocalTime.now().hour
    val hello = when (hour) {
        in 5..10 -> "早上好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }
    val name = state.account?.takeIf { it.authenticated }?.nickname?.takeIf { it.isNotBlank() }
    return if (name != null) "$hello，$name" else "$hello，欢迎回来"
}
