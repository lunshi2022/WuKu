package com.cleartune.music.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cleartune.music.data.Song
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDropdownColors
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiIconDropdown
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.LocalContentColor
import ui.feice.mochi.theme.MochiTheme

/**
 * The single song "⋯" menu for the whole app, built on Mochi's
 * [MochiIconDropdown] (io.github.feice11:mochi-compose, Apache-2.0). Every place
 * that needs per-song actions renders this button next to the row instead of
 * keeping a private popup, bottom sheet or morph overlay: the trigger press,
 * the menu unfold/fold, slide-to-select highlight, haptics and glass material
 * are therefore identical everywhere (detail pages, search, library, player).
 *
 * The trigger surface defaults to the same container as Mochi's Tonal icon
 * button ([MochiButtonDefaults.colors] Tonal), so a neighbouring heart/action
 * circle and this "⋯" circle share one background colour instead of mixing
 * Tonal lavender with the dropdown's default white.
 */
@Composable
internal fun SongMenuButton(
    song: Song,
    state: AppleUiState,
    vm: AppleViewModel,
    modifier: Modifier = Modifier,
    fromPlaylistId: String? = null,
    fromRecents: Boolean = false,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    iconName: String = "ellipsis",
    iconTint: Color? = null,
    buttonColor: Color? = null,
    menuWidth: Dp = MochiDropdownDefaults.IconMenuWidth,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalAppleColors.current
    var expanded by remember { mutableStateOf(false) }
    val isFavorite = isFavoriteSong(state.library.favorites, song)
    val favoritePending = favoriteSongKey(song) in state.favoritePendingIds
    val isCurrent = state.playback.currentSong?.id == song.id
    val sourcePlaylist = fromPlaylistId?.let { id -> state.library.playlists.firstOrNull { it.id == id } }
    val canReorder = sourcePlaylist != null
    val items: ImmutableList<ui.feice.mochi.basic.MochiItem> = remember(song, isCurrent, isFavorite, favoritePending, fromPlaylistId, fromRecents, colors.favorite, canReorder) {
        buildList {
            add(
                ui.feice.mochi.basic.MochiItem(
                    label = if (isCurrent) "从头播放这首歌" else "立即播放",
                    icon = { tint -> MochiLucideIcon("play", style = MochiIconStyle.Filled, contentDescription = null, tint = tint, size = 20.dp) },
                    onClick = { vm.playSingle(song) },
                ),
            )
            add(
                ui.feice.mochi.basic.MochiItem(
                    label = "下一首播放",
                    icon = { tint -> MochiLucideIcon("skip-forward", style = MochiIconStyle.Filled, contentDescription = null, tint = tint, size = 20.dp) },
                    onClick = { vm.playNext(song) },
                ),
            )
            add(
                ui.feice.mochi.basic.MochiItem(
                    label = when {
                        favoritePending -> "正在同步喜爱状态…"
                        isFavorite -> "取消喜爱"
                        else -> "添加到喜爱的歌曲"
                    },
                    icon = { _ ->
                        CtHeartIcon(filled = isFavorite, tint = colors.favorite, size = 20.dp)
                    },
                    onClick = { if (!favoritePending) vm.toggleFavorite(song) },
                ),
            )
            add(
                ui.feice.mochi.basic.MochiItem(
                    label = "添加到歌单",
                    icon = { tint -> MochiLucideIcon("list-plus", contentDescription = null, tint = tint, size = 20.dp) },
                    onClick = { vm.requestAddToPlaylist(song) },
                ),
            )
            if (fromPlaylistId != null) {
                add(
                    ui.feice.mochi.basic.MochiItem(
                        label = "从这张歌单中移除",
                        destructive = true,
                        divider = true,
                        icon = { tint -> MochiLucideIcon("trash", contentDescription = null, tint = tint, size = 20.dp) },
                        onClick = { vm.removeSongFromPlaylist(fromPlaylistId, song) },
                    ),
                )
            }
            if (fromPlaylistId != null && canReorder) {
                add(
                    ui.feice.mochi.basic.MochiItem(
                        label = "上移",
                        icon = { tint -> MochiLucideIcon("arrow-up", contentDescription = null, tint = tint, size = 20.dp) },
                        onClick = { vm.moveSongInPlaylist(fromPlaylistId, song, "up") },
                    ),
                )
                add(
                    ui.feice.mochi.basic.MochiItem(
                        label = "下移",
                        icon = { tint -> MochiLucideIcon("arrow-down", contentDescription = null, tint = tint, size = 20.dp) },
                        onClick = { vm.moveSongInPlaylist(fromPlaylistId, song, "down") },
                    ),
                )
                add(
                    ui.feice.mochi.basic.MochiItem(
                        label = "置顶",
                        icon = { tint -> MochiLucideIcon("arrow-up-to-line", contentDescription = null, tint = tint, size = 20.dp) },
                        onClick = { vm.moveSongInPlaylist(fromPlaylistId, song, "top") },
                    ),
                )
            }
            if (fromRecents) {
                add(
                    ui.feice.mochi.basic.MochiItem(
                        label = "从最近播放中移除",
                        destructive = true,
                        divider = true,
                        icon = { tint -> MochiLucideIcon("trash", contentDescription = null, tint = tint, size = 20.dp) },
                        onClick = { vm.removeRecent(song) },
                    ),
                )
            }
        }.toPersistentList()
    }
    val triggerColor = buttonColor ?: MochiButtonDefaults.colors(MochiButtonStyle.Tonal).container
    // MochiDropdown composites a semi-transparent button colour onto its panel
    // colour to keep the drop-shadow/overlay morph opaque. On the player the
    // trigger is meant to stay 13% translucent white over the live backdrop
    // (same as the neighbouring heart/Aa buttons), so draw that circle here
    // and let the dropdown own only the glyph + menu.
    val translucentTrigger = triggerColor.alpha > 0f && triggerColor.alpha < 1f
    val dropdownColors: MochiDropdownColors = MochiDropdownDefaults.iconDropdownColors(
        buttonColor = if (translucentTrigger) Color.Transparent else triggerColor,
        buttonContentColor = iconTint ?: MochiTheme.colorScheme.onSurface,
    )
    val dropdown: @Composable (Modifier) -> Unit = { dropdownModifier ->
        MochiIconDropdown(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            items = items,
            onItemClick = { },
            modifier = dropdownModifier,
            enabled = enabled,
            selectedIndex = -1,
            colors = dropdownColors,
            behavior = MochiDropdownDefaults.iconBehavior(),
            physics = MochiDropdownDefaults.physics(),
            menuWidth = menuWidth,
            size = buttonSize,
            onClick = onClick,
            icon = {
                MochiLucideIcon(
                    name = iconName,
                    contentDescription = "更多操作",
                    tint = iconTint ?: LocalContentColor.current,
                    modifier = Modifier.size(iconSize),
                )
            },
        )
    }
    if (translucentTrigger) {
        Box(modifier = modifier.size(buttonSize), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(triggerColor, CircleShape),
            )
            dropdown(Modifier)
        }
    } else {
        dropdown(modifier)
    }
}

private fun List<ui.feice.mochi.basic.MochiItem>.toPersistentList(): ImmutableList<ui.feice.mochi.basic.MochiItem> = persistentListOf(*toTypedArray())
