package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import com.cleartune.music.designsystem.rememberCtHaptics
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.symbol.MochiSymbolEffect
import ui.feice.mochi.effect.symbol.mochiSymbolEffect
import com.cleartune.music.designsystem.CtBlurText
import com.cleartune.music.designsystem.CtShapes
import androidx.compose.runtime.mutableIntStateOf
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.designsystem.LiquidGlassPolicy
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cleartune.music.data.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.theme.MochiTheme

@Composable
private fun AppleSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val state = ui.feice.mochi.basic.rememberMochiSheetState(
        detents = listOf(ui.feice.mochi.basic.MochiSheetDetent.Large),
        initial = ui.feice.mochi.basic.MochiSheetDetent.Large,
    )
    LaunchedEffect(Unit) { state.show() }
    ui.feice.mochi.basic.MochiSheet(state = state, onDismiss = onDismiss) {
        content()
    }
}

@Composable
private fun SongHeader(song: Song, label: String? = null, compact: Boolean = false) {
    val colors = LocalAppleColors.current
    val cover = if (compact) 40.dp else 58.dp
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            horizontal = if (compact) 16.dp else 24.dp,
            vertical = if (compact) 8.dp else 10.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleArt(song.coverUrl, Modifier.size(cover), cornerRadius = if (compact) 8.dp else 10.dp, key = song.id.ifBlank { song.title }, contentDescription = song.title, cacheSize = cover)
        Spacer(Modifier.width(if (compact) 10.dp else 13.dp))
        Column(Modifier.weight(1f)) {
            CtText(
                song.title,
                style = if (compact) AppleType.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold) else AppleType.cardTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(if (compact) 2.dp else 3.dp))
            CtText(
                song.artist,
                style = if (compact) AppleType.caption.copy(fontSize = 12.sp) else AppleType.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (label != null) {
                Spacer(Modifier.height(5.dp))
                CtText(label, style = AppleType.badge, color = colors.accent)
            }
        }
    }
}

@Composable
private fun AddToPlaylistSheet(state: AppleUiState, vm: AppleViewModel) {
    val songs = state.addToSongs.ifEmpty { listOfNotNull(state.addToSong) }
    if (songs.isEmpty()) return
    val song = songs.first()
    val colors = LocalAppleColors.current
    AppleSheet(onDismiss = vm::dismissAddToPlaylist) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 30.dp)) {
            ui.feice.mochi.basic.MochiSheetHeader(
                title = "添加到歌单",
                navigationIcon = {
                    ui.feice.mochi.basic.MochiBarIconButton(
                        onClick = vm::dismissAddToPlaylist,
                        contentKey = "close",
                    ) {
                        CtIcon("x", contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                },
            )
            if (songs.size == 1) {
                SongHeader(song, label = "为这首歌选择一张歌单")
            } else {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                    CtText("已选 ${songs.size} 首歌曲", style = AppleType.bodyMedium, color = colors.textPrimary)
                    Spacer(Modifier.height(2.dp))
                    CtText("选择一张歌单添加所选歌曲", style = AppleType.caption, color = colors.textSecondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            ui.feice.mochi.list.MochiListCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                state.library.playlists.forEach { playlist ->
                    val exists = songs.all { item -> playlist.songs.any { it.id == item.id } }
                    val count = if (playlist.remoteListId != null) maxOf(playlist.remoteSongCount, playlist.songs.size) else playlist.songs.size
                    ui.feice.mochi.list.MochiListRow(
                        title = playlist.name,
                        subtitle = "$count 首歌曲${if (playlist.remoteListId != null) " · 酷狗云歌单" else ""}",
                        leading = {
                            Box(
                                Modifier.size(42.dp).clip(CtShapes.rounded(10.dp)).background(Brush.linearGradient(artPalette(playlist.id))),
                                contentAlignment = Alignment.Center,
                            ) {
                                CtIcon(
                                    name = "list-music",
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                        leadingStyle = ui.feice.mochi.list.MochiListLeadingStyle.Tile,
                        leadingSize = 42.dp,
                        checked = exists,
                        onClick = { vm.addSongsToPlaylist(playlist.id, songs) },
                    )
                }
            }
            if (state.library.playlists.isEmpty()) {
                CtText(
                    if (songs.size == 1) "还没有歌单？点下方新建一张，这首歌会自动加入。" else "还没有歌单？点下方新建一张，所选 ${songs.size} 首歌曲会自动加入。",
                    style = AppleType.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            ui.feice.mochi.basic.MochiButton(
                onClick = vm::createPlaylistFromAddSheet,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                style = ui.feice.mochi.basic.MochiButtonStyle.Tonal,
                minHeight = 46.dp,
            ) {
                CtIcon("plus", contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                CtText("新建歌单…", style = AppleType.bodyMedium, color = colors.accent)
            }
        }
    }
}

@Composable
internal fun AccentPillButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassPillButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        primary = true,
        height = 48.dp,
        textStyle = AppleType.button,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: AppleUiState, vm: AppleViewModel) {
    AppleSheet(onDismiss = vm::closeQueue) {
        QueuePanelContent(state, vm, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp))
    }
}

@Composable
internal fun QueuePanelContent(state: AppleUiState, vm: AppleViewModel, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val playback = state.playback
    val mode = queuePlaybackMode(playback.shuffle, playback.repeatMode)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                CtText("播放队列", style = MochiTheme.textStyles.navTitle, color = cs.onSurface)
                Spacer(Modifier.height(2.dp))
                CtText(
                    "${playback.queueTitle.ifBlank { "正在播放" }} · ${playback.queue.size} 首",
                    style = MochiTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QueueToolbarButton(
                    label = mode.label,
                    icon = mode.iconName,
                    accessibilityLabel = "播放模式 · ${mode.label}",
                    onClick = vm::cycleQueuePlaybackMode,
                    iconModifier = Modifier.mochiSymbolEffect(MochiSymbolEffect.Bounce(), trigger = mode),
                )
                if (playback.queue.isNotEmpty()) {
                    QueueToolbarButton(
                        label = "清空",
                        enabled = true,
                        accessibilityLabel = "清空队列",
                        onClick = vm::clearQueue,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        QueueDivider()
        if (playback.queue.isEmpty()) {
            CtText(
                "队列为空",
                style = MochiTheme.textStyles.footnote,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                itemsIndexed(playback.queue, key = { index, song -> "queue_${song.id}_$index" }) { index, song ->
                    QueuePanelRow(
                        index = index,
                        song = song,
                        active = index == playback.currentIndex,
                        showDivider = index < playback.queue.lastIndex,
                        onClick = { vm.jumpToQueueIndex(index) },
                        onRemove = { vm.removeQueueItem(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueDivider(modifier: Modifier = Modifier) {
    val dark = MochiTheme.colorScheme.isDark
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(ui.feice.mochi.effect.glass.MochiGlassContent.separator(dark)),
    )
}

/**
 * Shared compact tonal pill used for the playback-mode switch and the queue
 * actions so every control in the single header row has the same 32dp height,
 * capsule shape, footnote typography and accent ink.
 */
@Composable
private fun QueueToolbarButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    enabled: Boolean = true,
    accessibilityLabel: String? = null,
    iconModifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val tint = if (enabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.45f)
    val buttonModifier = if (accessibilityLabel != null) {
        modifier.clearAndSetSemantics {
            role = Role.Button
            contentDescription = accessibilityLabel
            if (enabled) {
                onClick(label = accessibilityLabel) {
                    onClick()
                    true
                }
            }
        }
    } else modifier
    ui.feice.mochi.basic.MochiButton(
        onClick = onClick,
        modifier = buttonModifier,
        enabled = enabled,
        style = ui.feice.mochi.basic.MochiButtonStyle.Tonal,
        minHeight = 32.dp,
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        if (icon != null) {
            CtIcon(
                name = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp).then(iconModifier),
            )
        }
        CtText(
            label,
            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = tint,
            maxLines = 1,
        )
    }
}

/**
 * Queue row built from Mochi's list tokens (body title, subhead artist/duration,
 * index and hairline separator). The active track swaps its index for the
 * playing glyph so the trailing controls keep the same width on every row.
 */
@Composable
private fun QueuePanelRow(
    index: Int,
    song: Song,
    active: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MochiRoundedRectangle(12.dp))
                .background(if (active) cs.primary.copy(alpha = 0.12f) else Color.Transparent)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                if (active) {
                    CtIcon(
                        name = "audio-lines",
                        contentDescription = "当前播放",
                        tint = cs.primary,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    CtText(
                        text = "${index + 1}",
                        style = MochiTheme.textStyles.footnote.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                CtText(
                    song.title,
                    style = MochiTheme.textStyles.body.copy(
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (active) cs.primary else cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CtText(
                    listOfNotNull(
                        song.artist.takeIf { it.isNotBlank() },
                        song.durationMs.takeIf { it > 0 }?.let(::formatTime),
                    ).joinToString(" · "),
                    style = MochiTheme.textStyles.subhead.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            QueueRowAction(
                icon = "x",
                description = "从队列移除 ${song.title}",
                enabled = true,
                tint = cs.onSurfaceVariant,
                onClick = onRemove,
            )
        }
        if (showDivider) {
            QueueDivider(Modifier.padding(start = 40.dp))
        }
    }
}

@Composable
private fun QueueRowAction(
    icon: String,
    description: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = description
                if (enabled) {
                    onClick(label = description) {
                        onClick()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        CtIcon(
            icon,
            contentDescription = null,
            tint = tint.copy(alpha = if (enabled) 0.9f else 0.25f),
            modifier = Modifier.size(17.dp),
        )
    }
}

private fun decodeQrDataUri(uri: String): androidx.compose.ui.graphics.ImageBitmap? {
    if (uri.isBlank()) return null
    return runCatching {
        val encoded = uri.substringAfter(',', uri)
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

@Composable
private fun QrLoginDialog(qr: AppleQrState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val bitmap = remember(qr.imageDataUri) { decodeQrDataUri(qr.imageDataUri) }
    val statusText = when (qr.status) {
        "waiting" -> "等待扫码，请使用官方酷狗音乐 App。"
        "scanned" -> qr.message.ifBlank { "已扫码，请在手机上确认。" }
        else -> qr.message
    }
    val expired = qr.status == "expired" || qr.status == "error"
    // MochiDialog runs the action's onClick before onDismissRequest; defer the
    // restart until after the current QR sheet has closed so closeQrLogin()
    // cannot cancel the regenerated request.
    var regenerate by remember { mutableStateOf(false) }
    val dismiss: () -> Unit = {
        val restart = regenerate
        regenerate = false
        vm.closeQrLogin()
        if (restart) vm.openQrLogin()
    }
    AppleDialog(
        onDismiss = dismiss,
        title = "扫码登录",
        message = "酷狗官方二维码授权",
        actions = if (expired) {
            listOf(
                AppleDialogActionSpec(
                    text = "重新生成二维码",
                    onClick = { regenerate = true },
                    tone = AppleDialogActionTone.Primary,
                ),
            )
        } else {
            emptyList()
        },
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(232.dp).clip(MochiRoundedRectangle(20.dp)).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    qr.loading -> ui.feice.mochi.basic.MochiActivityIndicator(color = colors.accent, size = 30.dp, modifier = Modifier.size(30.dp))
                    bitmap != null -> {
                        androidx.compose.foundation.Image(bitmap = bitmap, contentDescription = "酷狗登录二维码", modifier = Modifier.size(210.dp))
                        if (expired) {
                            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.62f)), contentAlignment = Alignment.Center) {
                                CtText(if (qr.status == "expired") "二维码已过期" else "生成失败", style = AppleType.bodyMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                            }
                        }
                    }
                    else -> CtIcon("qr-code", contentDescription = null, tint = Color.Black.copy(alpha = 0.45f), modifier = Modifier.size(70.dp))
                }
            }
            when {
                expired -> {
                    Spacer(Modifier.height(12.dp))
                    MochiBlurText(
                        text = qr.message,
                        style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = colors.textSecondary,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!qr.error.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        MochiBlurText(
                            text = qr.error.orEmpty(),
                            style = AppleType.caption.copy(fontSize = 12.sp, lineHeight = 18.sp),
                            color = colors.textTertiary,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                qr.status == "confirmed" -> {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CtIcon("circle-check", contentDescription = null, tint = colors.success, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        MochiBlurText(
                            text = qr.message,
                            style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp),
                            color = colors.textSecondary,
                            maxLines = 3,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                else -> {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (qr.status == "scanned") {
                            CtIcon("badge-check", contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        } else {
                            ui.feice.mochi.basic.MochiActivityIndicator(color = colors.accent, size = 15.dp, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        MochiBlurText(
                            text = statusText,
                            style = AppleType.bodyMedium,
                            color = colors.textPrimary,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackAlertDialog(failure: PlaybackFailure, vm: AppleViewModel) {
    val isLogin = failure.code.contains("RELOGIN") || failure.code.contains("VERIFICATION") || failure.code == "UNAUTHENTICATED"
    val isEntitlement = failure.code == "PLAYBACK_NOT_ENTITLED"
    val title = if (isLogin) "需要登录" else if (isEntitlement) "当前音质需要会员权益" else "这首歌暂时无法播放"
    val primaryLabel = if (isLogin) "去登录" else if (isEntitlement) "打开音质设置" else "重试"
    val primaryAction: () -> Unit = {
        when {
            isLogin -> {
                vm.dismissPlaybackAlert()
                vm.openQrLogin()
            }
            isEntitlement -> {
                vm.dismissPlaybackAlert()
                vm.openSettings()
            }
            else -> vm.retryCurrent()
        }
    }
    AppleDialog(
        onDismiss = vm::dismissPlaybackAlert,
        title = title,
        message = failure.message,
        actions = listOf(
            AppleDialogActionSpec(text = primaryLabel, onClick = primaryAction, tone = AppleDialogActionTone.Primary),
            AppleDialogActionSpec(text = "稍后再说", tone = AppleDialogActionTone.Cancel),
        ),
    )
}

@Composable
private fun LibraryDialogHost(dialog: LibraryDialog, state: AppleUiState, vm: AppleViewModel) {
    val existing = (dialog as? LibraryDialog.Rename)?.let { d -> state.library.playlists.firstOrNull { it.id == d.id } }
    val deleting = (dialog as? LibraryDialog.Delete)?.let { d -> state.library.playlists.firstOrNull { it.id == d.id } }
    val deleteCopy = (dialog as? LibraryDialog.Delete)?.let { d ->
        playlistDeletePresentation(
            name = deleting?.name.orEmpty(),
            isCloudMirror = deleting?.remoteListId != null,
            signedIn = state.account?.authenticated == true,
        )
    }
    var name by remember(dialog) { mutableStateOf(existing?.name.orEmpty()) }
    var attempted by remember(dialog) { mutableStateOf(false) }
    var shakeTrigger by remember(dialog) { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger == 0) return@LaunchedEffect
        for (amp in floatArrayOf(-9f, 9f, -6f, 6f, -3f, 0f)) {
            shake.animateTo(amp, tween(45))
        }
    }
    val trimmedName = name.trim()
    val nameError = if (attempted && trimmedName.isEmpty()) "歌单名称不能为空" else null
    val focusRequester = remember { FocusRequester() }
    val needsInput = dialog !is LibraryDialog.Delete
    LaunchedEffect(dialog) {
        if (needsInput) {
            delay(180)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // MochiDialog runs the tapped action's onClick and then onDismissRequest.
    // When the name is blank the submit action blocks that single follow-up
    // dismiss so the field can show its error and shake instead of closing.
    var blockDismissOnce by remember(dialog) { mutableStateOf(false) }
    val title = when (dialog) {
        is LibraryDialog.Create -> "新建歌单"
        is LibraryDialog.Rename -> "重命名歌单"
        is LibraryDialog.Delete -> deleteCopy?.title ?: "删除歌单？"
    }
    val message = when (dialog) {
        is LibraryDialog.Create -> {
            val createSongs = (listOfNotNull(dialog.addSong) + dialog.addSongs).distinctBy { it.id }
            when {
                createSongs.isEmpty() -> "给歌单起个名字，之后可以随时添加或移除歌曲。"
                createSongs.size == 1 -> "创建后会自动加入《${createSongs.first().title}》"
                else -> "创建后会自动加入所选的 ${createSongs.size} 首歌曲。"
            }
        }
        is LibraryDialog.Rename -> "输入新的歌单名称，最多 40 个字符。"
        is LibraryDialog.Delete -> deleteCopy?.message.orEmpty()
    }
    val submitLabel = when (dialog) {
        is LibraryDialog.Create -> "创建"
        is LibraryDialog.Rename -> "保存"
        is LibraryDialog.Delete -> "删除"
    }
    AppleDialog(
        onDismiss = {
            if (blockDismissOnce) {
                blockDismissOnce = false
            } else {
                vm.dismissLibraryDialog()
            }
        },
        title = title,
        message = message,
        actions = listOf(
            AppleDialogActionSpec(text = "取消", tone = AppleDialogActionTone.Cancel),
            AppleDialogActionSpec(
                text = submitLabel,
                onClick = {
                    when {
                        dialog is LibraryDialog.Delete -> vm.confirmLibraryDialog()
                        trimmedName.isEmpty() -> {
                            attempted = true
                            shakeTrigger++
                            blockDismissOnce = true
                        }
                        else -> vm.confirmLibraryDialog(trimmedName)
                    }
                },
                tone = if (dialog is LibraryDialog.Delete) AppleDialogActionTone.Destructive else AppleDialogActionTone.Primary,
            ),
        ),
    ) {
        if (needsInput) {
            ui.feice.mochi.basic.MochiTextField(
                value = name,
                onValueChange = { next ->
                    if (next.length <= 40) {
                        name = next
                        attempted = false
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = shake.value }
                    .focusRequester(focusRequester),
                placeholder = "歌单名称",
                singleLine = true,
                error = nameError,
                supportingText = "${name.length}/40",
                maxLength = 40,
                clearButton = false,
                textStyle = AppleType.body.copy(fontSize = 16.sp),
            )
        }
    }
}

/**
 * Lyric typography popover content used when the panel unfolds from the
 * player's Aa control through [ui.feice.mochi.basic.MochiPopoverBox]. It
 * uses Mochi's text tokens, segmented control, popover padding and glass
 * separators, and applies every change live to the lyrics behind it without
 * closing.
 */
@Composable
internal fun LyricAppearancePopoverContent(state: AppleUiState, vm: AppleViewModel) {
    val cs = MochiTheme.colorScheme
    val settings = state.settings
    Column(modifier = Modifier.fillMaxWidth()) {
        CtText("歌词外观", style = MochiTheme.textStyles.navTitle, color = cs.onSurface)
        Spacer(Modifier.height(6.dp))
        PopoverSegmentedRow(
            title = "字号",
            options = LyricSize.entries.map { it to it.label },
            selected = settings.lyricSize,
            onSelect = vm::setLyricSize,
        )
        PopoverSegmentedRow(
            title = "字重",
            options = LyricWeight.entries.map { it to it.label },
            selected = settings.lyricWeight,
            onSelect = vm::setLyricWeight,
        )
        PopoverSegmentedRow(
            title = "对齐",
            options = LyricAlignment.entries.map { it to it.label },
            selected = settings.lyricAlignment,
            onSelect = vm::setLyricAlignment,
        )
        PopoverSegmentedRow(
            title = "动效",
            options = LyricMotionStyle.entries.map { it to it.label },
            selected = settings.lyricMotionStyle,
            onSelect = vm::setLyricMotionStyle,
        )
        if (state.lyrics?.hasTranslation == true) {
            PopoverSegmentedRow(
                title = "翻译",
                options = listOf(true to "显示", false to "隐藏"),
                selected = settings.lyricTranslation,
                onSelect = vm::setLyricTranslation,
            )
        }
        PopoverSegmentedRow(
            title = "偏移",
            options = listOf(-1000L to "-1.0", -500L to "-0.5", 0L to "0", 500L to "+0.5", 1000L to "+1.0"),
            selected = settings.lyricOffsetMs,
            onSelect = vm::setLyricOffsetMs,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(ui.feice.mochi.effect.glass.MochiGlassContent.separator(cs.isDark)),
        )
        Spacer(Modifier.height(8.dp))
        ui.feice.mochi.basic.MochiButton(
            onClick = vm::resetLyricAppearance,
            modifier = Modifier.fillMaxWidth(),
            style = ui.feice.mochi.basic.MochiButtonStyle.Tonal,
        ) {
            CtIcon("rotate-ccw", contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
            CtText("恢复默认", style = MochiTheme.textStyles.subhead, color = cs.primary, maxLines = 1)
        }
    }
}

@Composable
private fun <T> PopoverSegmentedRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtText(
            text = title,
            style = MochiTheme.textStyles.subhead,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(36.dp),
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        MochiSegmented(
            options = options,
            selected = selected,
            onSelect = onSelect,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun AppleOverlays(
    state: AppleUiState,
    vm: AppleViewModel,
) {
    val onPlayer = state.playback.playerOpen && state.playback.currentSong != null
    if (state.addToSong != null || state.addToSongs.isNotEmpty()) AddToPlaylistSheet(state, vm)
    if (state.playback.queueOpen && !onPlayer) QueueSheet(state, vm)
    if (state.settingsOpen) SettingsOverlay(state, vm)
    val update by vm.update.collectAsStateWithLifecycle()
    if (update.dialogVisible) AppUpdateDialog(update, vm)
    state.qr?.let { QrLoginDialog(it, vm) }
    state.playback.alert?.let { PlaybackAlertDialog(it, vm) }
    state.libraryDialog?.let { LibraryDialogHost(it, state, vm) }
    MochiToastBridge(toast = state.toast, onAction = vm::performToastAction)
}
