package com.cleartune.music.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiSkeleton
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.mochiListDivider
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle

/**
 * 资料库——Mochi 大标题懒加载页（标题「资料库」+ 顶栏设置圆钮 MochiBarIconButton）：
 *  - 账号条 = MochiListCard + MochiListRow（头像为 52dp Tile，VIP 徽标紧随昵称后，副标题为会员有效期）
 *  - 喜爱/最近 = MochiListSection 两行 (MochiListRow，行尾真实数量 value + chevron)
 *  - 我的歌单 / 收藏的专辑 = 与喜爱/最近同款入口行（图标 + 标题 + 真实数量 + chevron），
 *    分别进入独立列表页；空/错误 = MochiEmptyState；加载占位 = MochiSkeleton
 */
@Composable
fun LibraryScreen(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val glassInset = LocalGlassBottomInset.current
    val library = state.library
    val authenticated = state.account?.authenticated == true
    val collected = state.personal.collected
    val listState = rememberLazyListState()
    CtLargeTitlePageScaffold(
        title = "资料库",
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        actions = {
            MochiBarIconButton(
                onClick = vm::openSettings,
                contentKey = "settings",
            ) {
                CtIcon("settings", contentDescription = "设置", modifier = Modifier.size(20.dp))
            }
        },
    ) {
        item(key = "account_strip") { AccountStrip(state, vm) }

        item(key = "shortcuts") {
            MochiListSection {
                MochiListRow(
                    title = "喜爱的歌曲",
                    value = library.favorites.size.toString(),
                    leading = { CtIcon("heart", contentDescription = null, tint = colors.favorite, modifier = Modifier.size(22.dp)) },
                    chevron = true,
                    onClick = vm::openLocalFavorites,
                )
                MochiListRow(
                    title = "最近播放",
                    value = library.recents.size.toString(),
                    leading = { CtIcon("history", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
                    chevron = true,
                    onClick = vm::openLocalRecents,
                )
                MochiListRow(
                    title = "我的歌单",
                    value = if (authenticated) {
                        (library.playlists.size + collected.size).toString()
                    } else {
                        library.playlists.size.toString()
                    },
                    leading = { CtIcon("list-music", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
                    chevron = true,
                    onClick = vm::openLibraryPlaylists,
                )
                if (authenticated) {
                    MochiListRow(
                        title = "收藏的专辑",
                        value = state.personal.collectedAlbums.size.toString(),
                        leading = { CtIcon("disc-3", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(22.dp)) },
                        chevron = true,
                        onClick = vm::openLibraryAlbums,
                    )
                }
            }
        }

        item(key = "library_bottom_spacer") {
            Spacer(Modifier.height(28.dp + glassInset))
        }
    }
}

@Composable
private fun AccountStrip(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val account = state.account?.takeIf { it.authenticated }
    MochiListCard {
        MochiListRow(
            title = account?.nickname ?: "登录酷狗音乐",
            subtitle = when {
                account != null && account.vip.active -> {
                    val expiry = vipExpiryDate(account.vip.expiresAt)
                    if (expiry != null) "有效会员 · 有效期至 $expiry" else "官方权益已核验"
                }
                account != null -> "酷狗账号已连接 · 点按查看账户详情"
                else -> "使用官方酷狗 App 扫码，同步每日推荐与会员权益"
            },
            leading = {
                if (account != null) {
                    ProfileAvatar(account, 52.dp)
                } else {
                    MochiListIconTile(
                        containerColor = colors.surface3,
                        size = 52.dp,
                        cornerRadius = 16.dp,
                    ) {
                        CtIcon("crown", contentDescription = null, tint = colors.gold, modifier = Modifier.size(28.dp))
                    }
                }
            },
            leadingStyle = MochiListLeadingStyle.Tile,
            leadingSize = 52.dp,
            titleTrailing = if (account != null && account.vip.active) {
                { CtVipStatusChip(account.vip.labels.joinToString(" / ").ifBlank { "VIP" }) }
            } else {
                null
            },
            chevron = true,
            onClick = vm::openAccount,
        )
    }
}

// ---------------------------------------------------------------------------
// Library sub-pages opened from the entry rows
// ---------------------------------------------------------------------------

/** Full-page destinations for「我的歌单」and「收藏的专辑」. */
@Composable
internal fun LibrarySubPageScreen(state: AppleUiState, vm: AppleViewModel) {
    when (state.librarySubPage) {
        LibrarySubPage.PLAYLISTS -> LibraryPlaylistsPage(state, vm)
        LibrarySubPage.COLLECTED_ALBUMS -> LibraryCollectedAlbumsPage(state, vm)
        null -> Unit
    }
}

@Composable
private fun LibraryPlaylistsPage(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val library = state.library
    val authenticated = state.account?.authenticated == true
    val collected = state.personal.collected
    var showCollected by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(library.playlists, collected, showCollected, authenticated) {
        val urls = if (authenticated && showCollected) {
            collected.take(10).map { it.coverUrl }
        } else {
            library.playlists.take(10).map { playlist ->
                playlist.remoteCoverUrl.takeIf { it.startsWith("http") }
                    ?: playlist.songs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl.orEmpty()
            }
        }
        AppleArtLoader.prefetch(urls, AppleArtLoader.PREFETCH_SMALL_SIZE)
    }
    CtCompactPageScaffold(
        title = "我的歌单",
        subtitle = when {
            authenticated -> "我创建 ${library.playlists.size} 张 · 我收藏 ${collected.size} 张"
            library.playlists.isEmpty() -> "创建歌单，收藏你的私人歌单"
            else -> "共 ${library.playlists.size} 张歌单 · 保存在此设备"
        },
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        navigationIcon = {
            MochiBackButton(onClick = vm::closeLibrarySubPage)
        },
        actions = {
            MochiBarIconButton(
                onClick = vm::openCreatePlaylistDialog,
                contentKey = "new_playlist",
            ) {
                CtIcon("plus", contentDescription = "新建歌单", modifier = Modifier.size(20.dp))
            }
        },
    ) {
        if (authenticated) {
            item(key = "playlist_shelf") {
                MochiSegmented(
                    options = listOf(
                        false to "我创建的 ${library.playlists.size}",
                        true to "我收藏的 ${collected.size}",
                    ),
                    selected = showCollected,
                    onSelect = { showCollected = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (!authenticated || !showCollected) {
            if (library.playlists.isEmpty()) {
                item(key = "playlists_empty") {
                    AppleEmptyState(
                        icon = { CtIcon("list-music", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(32.dp)) },
                        title = "还没有自己的歌单",
                        message = "点右上角新建，或在歌曲「⋯」菜单中添加。",
                        actionLabel = "创建第一张歌单",
                        onAction = vm::openCreatePlaylistDialog,
                    )
                }
            } else {
                mochiListSection(key = "local_playlists") {
                    rows(
                        count = library.playlists.size,
                        key = { index -> "local_playlist_${library.playlists[index].id}" },
                    ) { index ->
                        val playlist = library.playlists[index]
                        LocalPlaylistRow(playlist, onClick = { vm.openLocalPlaylist(playlist) })
                    }
                }
            }
        } else {
            val personal = state.personal
            when {
                personal.syncLoading && collected.isEmpty() -> item(key = "collected_loading") {
                    MochiListSection {
                        repeat(4) { index ->
                            MochiSkeleton(
                                loading = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(52.dp),
                                shape = MochiRoundedRectangle(12.dp),
                            ) {
                                CtText("正在读取酷狗账号收藏的歌单…", style = AppleType.caption)
                            }
                        }
                    }
                }
                collected.isEmpty() -> item(key = "collected_empty") {
                    val syncError = personal.syncError
                    AppleEmptyState(
                        icon = { CtIcon("list-music", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(32.dp)) },
                        title = "还没有收藏的歌单",
                        message = if (syncError != null) "同步失败：$syncError" else "在酷狗音乐里收藏的歌单，会同步显示在这里。",
                        actionLabel = if (syncError != null) "重试同步" else null,
                        onAction = if (syncError != null) ({ vm.syncAccountLibrary() }) else null,
                    )
                }
                else -> {
                    if (personal.syncLoading) {
                        item(key = "collected_refreshing") {
                            CtText(
                                "正在刷新收藏的歌单…",
                                style = AppleType.caption.copy(fontSize = 12.sp),
                                color = colors.textTertiary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    mochiListSection(key = "collected_playlists") {
                        rows(
                            count = collected.size,
                            key = { index -> "collected_playlist_${collected[index].listId}_${collected[index].gid}" },
                        ) { index ->
                            val playlist = collected[index]
                            CollectedAccountRow(playlist, onClick = { vm.openCollectedPlaylist(playlist) })
                        }
                    }
                }
            }
        }

        item(key = "playlists_bottom_spacer") {
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun LibraryCollectedAlbumsPage(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val personal = state.personal
    val albums = personal.collectedAlbums
    val listState = rememberLazyListState()
    CtCompactPageScaffold(
        title = "收藏的专辑",
        subtitle = "${albums.size} 张",
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        navigationIcon = {
            MochiBackButton(onClick = vm::closeLibrarySubPage)
        },
    ) {
        when {
            personal.syncLoading && albums.isEmpty() -> item(key = "albums_loading") {
                MochiListSection {
                    repeat(4) { index ->
                        MochiSkeleton(
                            loading = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(52.dp),
                            shape = MochiRoundedRectangle(12.dp),
                        ) {
                            CtText("正在读取酷狗账号收藏的专辑…", style = AppleType.caption)
                        }
                    }
                }
            }
            albums.isEmpty() -> item(key = "albums_empty") {
                val syncError = personal.syncError
                AppleEmptyState(
                    icon = { CtIcon("disc-3", contentDescription = null, tint = colors.accentSecondary, modifier = Modifier.size(32.dp)) },
                    title = "还没有收藏的专辑",
                    message = if (syncError != null) "同步失败：$syncError" else "在酷狗音乐里收藏的专辑，会同步显示在这里。",
                    actionLabel = if (syncError != null) "重试同步" else null,
                    onAction = if (syncError != null) ({ vm.syncAccountLibrary() }) else null,
                )
            }
            else -> {
                if (personal.syncLoading) {
                    item(key = "albums_refreshing") {
                        CtText(
                            "正在刷新收藏的专辑…",
                            style = AppleType.caption.copy(fontSize = 12.sp),
                            color = colors.textTertiary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                mochiListSection(key = "collected_albums") {
                    rows(
                        count = albums.size,
                        key = { index -> "collected_album_${albums[index].listId}" },
                    ) { index ->
                        val album = albums[index]
                        CollectedAlbumRow(album, onClick = { vm.openCollectedAlbum(album) })
                    }
                }
            }
        }

        item(key = "albums_bottom_spacer") {
            Spacer(Modifier.height(32.dp))
        }
    }
}

/**
 * Compact playlist row (44dp cover, 10dp vertical padding -> 64dp tall) matching
 * the 52-66dp playlist density used by the reference players instead of the
 * 80dp Mochi settings row. Dividers start at the text column like other lists.
 */
@Composable
private fun LibraryPlaylistRow(
    title: String,
    subtitle: String,
    coverUrl: String,
    artKey: String,
    onClick: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val palette = artPalette(artKey)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight = if (pressed) colors.textPrimary.copy(alpha = if (colors.dark) 0.10f else 0.07f) else Color.Transparent
    Row(
        modifier = Modifier
            .mochiListDivider(CompactRowDividerInset)
            .fillMaxWidth()
            .background(highlight)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (coverUrl.startsWith("http")) {
            AppleArt(
                coverUrl,
                Modifier.size(44.dp),
                cornerRadius = 10.dp,
                key = artKey,
                contentDescription = title,
                cacheSize = 44.dp,
            )
        } else {
            Box(
                modifier = Modifier.size(44.dp).clip(MochiRoundedRectangle(10.dp)).background(Brush.linearGradient(palette)),
                contentAlignment = Alignment.Center,
            ) {
                CtIcon("list-music", contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CtText(
                title,
                style = AppleType.songTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CtText(
                subtitle,
                style = AppleType.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        CtIcon("chevron-right", contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun LocalPlaylistRow(playlist: LocalPlaylist, onClick: () -> Unit) {
    val count = if (playlist.remoteListId != null) maxOf(playlist.remoteSongCount, playlist.songs.size) else playlist.songs.size
    val subtitle = if (count == 0) "空歌单" else "$count 首歌曲"
    val cover = playlist.remoteCoverUrl.takeIf { it.startsWith("http") }
        ?: playlist.songs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl.orEmpty()
    LibraryPlaylistRow(
        title = playlist.name,
        subtitle = subtitle,
        coverUrl = cover,
        artKey = playlist.id,
        onClick = onClick,
    )
}

@Composable
private fun CollectedAccountRow(playlist: AccountPlaylist, onClick: () -> Unit) {
    LibraryPlaylistRow(
        title = playlist.name,
        subtitle = if (playlist.songCount <= 0) "空歌单" else "${playlist.songCount} 首歌曲",
        coverUrl = playlist.coverUrl,
        artKey = "collected_${playlist.listId}",
        onClick = onClick,
    )
}

@Composable
private fun CollectedAlbumRow(album: AccountPlaylist, onClick: () -> Unit) {
    LibraryPlaylistRow(
        title = album.name,
        subtitle = if (album.songCount <= 0) "空专辑" else "${album.songCount} 首歌曲",
        coverUrl = album.coverUrl,
        artKey = "collected_album_${album.listId}",
        onClick = onClick,
    )
}
