package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBarBackdrop
import ui.feice.mochi.theme.MochiTheme
import com.cleartune.music.designsystem.CtDefaults
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cleartune.music.data.Account
import com.cleartune.music.data.Song
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first

private const val OFFICIAL_RANKING_QUEUE_TITLE = "酷狗累计听歌榜"

private enum class MeTab(val label: String) {
    OFFICIAL("官方账号"),
    LOCAL("本机档案"),
}

@Composable
fun PersonalCenterOverlay(state: AppleUiState, vm: AppleViewModel) {
    // This overlay covers the current tab, so it paints the same opaque fluid
    // wash as the root atmosphere instead of letting the page underneath bleed
    // through the glass cards. The wash is also recorded as the bar/header
    // backdrop so the Mochi bar buttons and pinned tab strip sample the real
    // fluid atmosphere instead of falling back to a flat washTop circle.
    val barBackdrop = rememberMochiBarBackdrop(rememberCtBarBackground())
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().mochiBackdropSource(barBackdrop)) {
            CtFluidBackdrop(state)
        }
        when {
            state.personal.officialRankingOpen -> OfficialRankingView(state, vm)
            else -> PersonalCenterMain(state, vm, barBackdrop)
        }
    }
}

@Composable
private fun MeTopBar(vm: AppleViewModel, backdrop: MochiBackdrop?) {
    ui.feice.mochi.navigation.MochiTitleBar(
        title = "我的",
        subtitle = "账号与声音档案",
        navigationIcon = { ui.feice.mochi.navigation.MochiBackButton(onClick = vm::closePersonalCenter) },
        actions = {
            ui.feice.mochi.basic.MochiBarIconButton(
                onClick = vm::openSettings,
                contentKey = "settings",
            ) {
                CtIcon("settings", contentDescription = "设置", modifier = Modifier.size(20.dp))
            }
        },
        background = rememberCtBarBackground(),
        backgroundProgress = { 0f },
        backdrop = backdrop,
    )
}

/** Quiet one-line entitlement summary shared by the hero card and settings. */
internal fun accountEntitlementStatus(account: Account): String = when {
    account.vip.active -> {
        val expiry = vipExpiryDate(account.vip.expiresAt)
        if (expiry != null) "有效会员 · 有效期至 $expiry" else "账号已连接 · 有效会员"
    }
    !account.vip.checked -> "账号已连接 · 权益待核验"
    account.vip.error != null -> "账号已连接 · 权益核验暂不可用"
    else -> "账号已连接 · 未核验到有效会员"
}

@Composable
private fun MeHeroCard(state: AppleUiState, vm: AppleViewModel, onLogoutClick: () -> Unit) {
    val colors = LocalAppleColors.current
    val account = state.account
    val authenticated = account?.authenticated == true
    ui.feice.mochi.list.MochiListCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        if (account != null && authenticated) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(account, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CtText(
                            text = account.nickname.trim().ifBlank { "酷狗用户" },
                            style = AppleType.cardTitle,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (account.vip.active) {
                            Spacer(Modifier.width(8.dp))
                            CtVipStatusChip(account.vip.labels.joinToString(" / ").ifBlank { "VIP" })
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    CtText(
                        text = accountEntitlementStatus(account),
                        style = AppleType.bodyMedium.copy(fontWeight = FontWeight.Normal),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CtGroupDivider()
            ui.feice.mochi.list.MochiListRow(
                title = "退出登录",
                subtitle = "切回游客模式，本机听歌记录保留",
                leading = { CtIcon("log-out", contentDescription = null, tint = colors.warningText, modifier = Modifier.size(22.dp)) },
                destructive = true,
                role = Role.Button,
                onClick = onLogoutClick,
            )
        } else {
            val sessionExpired = state.personal.sessionExpired
            ui.feice.mochi.list.MochiListRow(
                title = if (sessionExpired) "酷狗登录已过期" else "未登录酷狗账号",
                subtitle = if (sessionExpired) "登录状态已失效，点击重新扫码登录"
                else "点击扫码登录，同步官方每日推荐、会员权益与云歌单",
                leading = {
                    CtIcon(
                        if (sessionExpired) "circle-alert" else "user",
                        contentDescription = null,
                        tint = if (sessionExpired) colors.warningText else colors.accent,
                        modifier = Modifier.size(26.dp),
                    )
                },
                chevron = true,
                onClick = vm::openQrLogin,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PersonalCenterMain(state: AppleUiState, vm: AppleViewModel, backdrop: MochiBackdrop?) {
    val colors = LocalAppleColors.current
    val tabs = MeTab.entries
    var tab by remember { mutableStateOf(MeTab.OFFICIAL) }
    var confirmLogout by remember { mutableStateOf(false) }
    var localCleared by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // A new real playback ends the transient 「已清空」 confirmation state.
    LaunchedEffect(state.personal.local.totalMs > 0L) {
        if (state.personal.local.totalMs > 0L) localCleared = false
    }
    // Only the compact top bar stays fixed. The hero card scrolls away with the page and
    // the tab bar sticks beneath the top bar, so most of the screen is never pinned chrome.
    val tabsPinned by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val pinAlpha by animateFloatAsState(
        targetValue = if (tabsPinned) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "meTabsPinBackground",
    )
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .widthIn(max = CtDefaults.maxContentWidth)
            .fillMaxSize(),
    ) {
        MeTopBar(vm, backdrop)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().mochiScrollIndicator(listState).navigationBarsPadding(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
        ) {
            item(key = "me_hero") {
                MeHeroCard(state, vm, onLogoutClick = { confirmLogout = true })
            }
            stickyHeader(key = "me_tabs") {
                val glassMaterial = MochiTheme.materials.controlGlass?.copy(
                    adaptive = false,
                    tint = colors.washTop.copy(alpha = if (colors.dark) 0.38f else 0.48f),
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (pinAlpha > 0f) {
                        val pinnedSurface = Modifier.matchParentSize().graphicsLayer { alpha = pinAlpha }
                        if (glassMaterial != null && backdrop != null) {
                            MochiGlassSurface(
                                modifier = pinnedSurface,
                                material = glassMaterial,
                                backdrop = backdrop,
                                cornerRadius = 0.dp,
                            ) {}
                        } else {
                            Box(pinnedSurface.background(colors.washTop))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
                    ) {
                        MochiSegmented(
                            options = tabs.map { it to it.label },
                            selected = tab,
                            onSelect = { tab = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            when (tab) {
                MeTab.OFFICIAL -> officialItems(state, vm)
                MeTab.LOCAL -> localItems(
                    state = state,
                    vm = vm,
                    cleared = localCleared,
                    onClear = {
                        vm.clearLocalListeningArchive()
                        localCleared = true
                    },
                )
            }
        }
        ScrollToTopOverlay(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = ScrollToTopEndInset, bottom = 16.dp),
        )
        }
    }
    }
    if (confirmLogout) {
        ConfirmDialog(
            title = "退出登录？",
            message = "退出后会清除本机登录凭证并切回游客模式，需要重新扫码才能登录；本机听歌记录会保留。",
            confirmLabel = "退出登录",
            destructive = true,
            onDismiss = { confirmLogout = false },
            onConfirm = {
                confirmLogout = false
                vm.logout()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Official account tab
// ---------------------------------------------------------------------------

@Composable
private fun OfficialLoginGate(expired: Boolean, onLogin: () -> Unit) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(
                    if (expired) colors.warningSurface else colors.accent.copy(alpha = 0.14f),
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (expired) {
                    CtIcon("circle-alert", contentDescription = null, tint = colors.warningText, modifier = Modifier.size(28.dp))
                } else {
                    CtIcon("crown", contentDescription = null, tint = colors.accent, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            CtText(
                if (expired) "重新登录后查看官方听歌数据" else "登录后查看官方听歌数据",
                style = AppleType.cardTitle.copy(fontSize = 18.sp),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            CtText(
                if (expired) "当前酷狗登录状态已失效，请重新扫码登录。本机的真实收听记录不受影响，可在「本机档案」查看。"
                else "官方时长、等级、常听歌曲与排行来自你的酷狗账号。本机的真实收听记录不受影响，可在「本机档案」查看。",
                style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            AccentPillButton(
                if (expired) "重新扫码登录" else "使用酷狗 App 扫码登录",
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun LazyListScope.officialItems(
    state: AppleUiState,
    vm: AppleViewModel,
) {
    val account = state.account
    val authenticated = account?.authenticated == true
    val official = state.personal.official
    if (!authenticated) {
        item(key = "official_gate") {
            OfficialLoginGate(expired = state.personal.sessionExpired, onLogin = vm::openQrLogin)
            Spacer(Modifier.height(14.dp))
        }
        return
    }
    if (official == null) {
        item(key = "official_loading") {
            AppleLoadingState("正在读取官方听歌数据…", Modifier.padding(vertical = 30.dp))
        }
    } else {
        item(key = "official_grade") {
            OfficialGradeCard(official)
            Spacer(Modifier.height(12.dp))
        }
        val ranking = official.allTime ?: official.weekly
        if (ranking != null) {
            item(key = "official_counts") {
                OfficialCountsRow(ranking)
                Spacer(Modifier.height(12.dp))
            }
            val all = official.allTime
            if (all != null && all.songs.isNotEmpty()) {
                item(key = "official_top_songs") {
                    OfficialTopSongsCard(all, state, vm)
                    Spacer(Modifier.height(12.dp))
                }
            }
        } else if (!official.rankingError.isNullOrBlank()) {
            item(key = "official_rank_error") {
                OfficialErrorCard(official.rankingError.orEmpty(), onRetry = vm::refreshPersonalCenter)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun OfficialGradeCard(official: OfficialListening) {
    val colors = LocalAppleColors.current
    val grade = official.grade
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CtText("官方累计听歌时长", style = ui.feice.mochi.theme.MochiTheme.textStyles.footnote, color = colors.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    if (grade != null) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            CtCounterText(
                                text = formatNumber(grade.durationMinutes),
                                style = AppleType.number.copy(fontSize = 34.sp, lineHeight = 40.sp),
                                color = colors.textPrimary,
                            )
                            Spacer(Modifier.width(6.dp))
                            CtText(
                                "分钟",
                                style = AppleType.bodyMedium.copy(fontSize = 15.sp),
                                color = colors.textSecondary,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        CtText(
                            "折合 ${formatOfficialDuration(grade.dSec)}",
                            style = AppleType.caption.copy(fontSize = 13.sp),
                            color = colors.textSecondary,
                        )
                    } else {
                        CtCounterText(
                            text = "暂不可用",
                            style = AppleType.number.copy(fontSize = 32.sp, lineHeight = 38.sp),
                            color = colors.textPrimary,
                        )
                    }
                }
                Box(
                    Modifier.size(56.dp).clip(MochiRoundedRectangle(18.dp)).background(colors.gold.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CtText("LV", style = AppleType.badge, color = colors.gold)
                        CtCounterText(
                            text = grade?.level?.toString() ?: "—",
                            style = AppleType.cardTitle.copy(fontSize = 18.sp, lineHeight = 20.sp),
                            color = colors.gold,
                        )
                    }
                }
            }
            if (grade == null && !official.gradeError.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                CtText(official.gradeError.orEmpty(), style = AppleType.caption.copy(fontSize = 12.sp), color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun OfficialCountsRow(ranking: OfficialRanking) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        ui.feice.mochi.list.MochiListRow(
            title = "本周播放",
            value = "${formatNumber(ranking.totalWeek)} 次",
            leading = { CtIcon("trending-up", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
        )
        ui.feice.mochi.list.MochiListRow(
            title = "累计播放",
            value = "${formatNumber(ranking.totalHistory)} 次",
            leading = { CtIcon("headphones", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
        )
    }
}

@Composable
private fun OfficialTopSongsCard(ranking: OfficialRanking, state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CtText("官方常听歌曲", style = AppleType.cardTitle, color = colors.textPrimary)
            }
            Spacer(Modifier.width(8.dp))
            ActionPill("播放榜单", onDark = true) {
                vm.playCollectedPlaylist("酷狗累计听歌榜", ranking.songs.map { it.song })
            }
        }
        Spacer(Modifier.height(8.dp))
        ranking.songs.take(6).forEachIndexed { index, item ->
            OfficialSongLine(
                rank = index + 1,
                entry = item,
                isFavorite = state.library.favorites.any { it.id == item.song.id },
                onClick = { vm.playQueue(ranking.songs.map { it.song }, index, "酷狗累计听歌榜") },
                onFavoriteToggle = { vm.toggleFavorite(item.song) },
            )
        }
        GlassButtonSurface(
            shape = CircleShape,
            primary = false,
            onClick = vm::openOfficialRanking,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(44.dp),
            elevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CtText("查看完整榜单", style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.accent, modifier = Modifier.weight(1f))
                CtText("全部 ${formatNumber(ranking.songs.size.toLong())} 首", style = AppleType.caption.copy(fontSize = 12.sp), color = colors.textSecondary)
                Spacer(Modifier.width(2.dp))
                CtIcon("chevron-right", contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun OfficialErrorCard(message: String, onRetry: () -> Unit) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CtIcon("circle-alert", contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            CtText(message, style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = colors.textSecondary, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            RetryPill(onClick = onRetry)
        }
    }
}


@Composable
private fun OfficialSongLine(
    rank: Int,
    entry: OfficialRankedSong,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MochiRoundedRectangle(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
            CtText(
                text = "$rank",
                style = AppleType.caption.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (rank <= 3) colors.accent else colors.textTertiary,
            )
        }
        Spacer(Modifier.width(4.dp))
        AppleArt(
            entry.song.coverUrl,
            Modifier.size(44.dp),
            cornerRadius = 10.dp,
            key = "personal_${entry.song.id}",
            contentDescription = entry.song.title,
            cacheSize = 44.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            CtText(
                text = entry.song.title,
                style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            CtText(
                text = entry.song.artist,
                style = AppleType.caption.copy(fontSize = 12.sp),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        CtText(
            text = "${formatNumber(entry.listenCount.toLong())} 次",
            style = AppleType.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
            color = colors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            GlassCircleButton(
                onClick = onFavoriteToggle,
                size = 32.dp,
                primary = false,
                elevation = 3.dp,
            ) {
                CtHeartIcon(
                    filled = isFavorite,
                    tint = colors.favorite,
                    size = 17.dp,
                    contentDescription = if (isFavorite) "取消喜欢 ${entry.song.title}" else "喜欢 ${entry.song.title}",
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Local listening archive tab
// ---------------------------------------------------------------------------

private fun LazyListScope.localItems(
    state: AppleUiState,
    vm: AppleViewModel,
    cleared: Boolean,
    onClear: () -> Unit,
) {
    val local = state.personal.local
    if (local.totalMs <= 0L) {
        item(key = "local_empty") {
            LocalEmptyCard(justCleared = cleared)
            Spacer(Modifier.height(12.dp))
        }
        if (cleared) {
            item(key = "local_clear") {
                ClearLocalButton(
                    cleared = true,
                    onHint = {},
                    onClear = {},
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    } else {
        item(key = "local_summary") {
            LocalSummaryCard(local)
            Spacer(Modifier.height(12.dp))
        }
        item(key = "local_periods") {
            LocalPeriodsCard(local)
            Spacer(Modifier.height(12.dp))
        }
        if (local.topSongs.isNotEmpty()) {
            item(key = "local_top_songs") {
                val playable = remember(local.topSongs) {
                    local.topSongs.mapIndexedNotNull { index, stat ->
                        localArchivePlayableSong(stat)?.let { index to it }
                    }
                }
                val librarySongs = remember(state.library.favorites, state.library.recents, state.library.playlists) {
                    buildList {
                        addAll(state.library.favorites)
                        state.library.recents.forEach { add(it.song) }
                        state.library.playlists.forEach { addAll(it.songs) }
                    }
                }
                LocalTopSongsCard(
                    songs = local.topSongs,
                    playable = playable,
                    favorites = state.library.favorites,
                    librarySongs = librarySongs,
                    onPlay = { displayIndex ->
                        val start = playable.indexOfFirst { it.first == displayIndex }
                        if (start >= 0) {
                            vm.playCollectedPlaylist(LOCAL_TOP_SONGS_QUEUE_TITLE, playable.map { it.second }, start)
                        }
                    },
                    onFavoriteToggle = { stat ->
                        vm.toggleFavorite(localArchiveFavoriteSong(stat, librarySongs))
                    },
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        item(key = "local_clear") {
            ClearLocalButton(
                cleared = false,
                onHint = vm::remindClearLocalLongPress,
                onClear = onClear,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

private const val LOCAL_TOP_SONGS_QUEUE_TITLE = "本机常听歌曲"

@Composable
private fun LocalEmptyCard(justCleared: Boolean = false) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                CtIcon(
                    if (justCleared) "circle-check" else "headphones",
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(29.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            CtText(
                if (justCleared) "已清空本机收听记录" else "还没有本机收听记录",
                style = AppleType.cardTitle.copy(fontSize = 18.sp),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            CtText(
                if (justCleared) "本机真实收听统计已全部清除，之后播放歌曲会从零重新记录；不影响酷狗账号数据与已收藏内容。"
                else "播放任意一首歌后，真实出声的时长与有效播放次数就会开始记录；暂停、缓冲与离线不会计入。",
                style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LocalSummaryCard(local: LocalArchiveSummary) {
    val colors = LocalAppleColors.current
    val minutes = local.totalMs / 60_000L
    val headline = if (minutes > 0L) {
        formatNumber(minutes) to "分钟"
    } else {
        (local.totalMs / 1000L).coerceAtLeast(1L).toString() to "秒"
    }
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CtText(
                        "本机累计听歌时长",
                        style = ui.feice.mochi.theme.MochiTheme.textStyles.footnote,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        CtCounterText(
                            text = headline.first,
                            style = AppleType.number.copy(fontSize = 34.sp, lineHeight = 40.sp),
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.width(6.dp))
                        CtText(
                            headline.second,
                            style = AppleType.bodyMedium.copy(fontSize = 15.sp),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    CtText(
                        "折合 ${formatLocalDuration(local.totalMs)}",
                        style = AppleType.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                    )
                }
                Box(
                    Modifier.size(56.dp).clip(MochiRoundedRectangle(18.dp)).background(colors.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CtIcon("headphones", contentDescription = null, tint = colors.accent, modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            CtText(
                "有效播放 ${formatNumber(local.totalPlays.toLong())} 次 · 活跃 ${local.activeDays} 天 · 自 ${formatRecordDate(local.recordedSince)} 起在本机记录",
                style = AppleType.caption.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = colors.textTertiary,
            )
        }
    }
}

@Composable
private fun LocalPeriodsCard(local: LocalArchiveSummary) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        ui.feice.mochi.list.MochiListRow(
            title = "今日播放",
            value = "${formatNumber(local.todayPlays.toLong())} 次",
            leading = { CtIcon("clock", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
        )
        ui.feice.mochi.list.MochiListRow(
            title = "本周播放",
            value = "${formatNumber(local.weekPlays.toLong())} 次",
            leading = { CtIcon("trending-up", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
        )
        ui.feice.mochi.list.MochiListRow(
            title = "本月播放",
            value = "${formatNumber(local.monthPlays.toLong())} 次",
            leading = { CtIcon("calendar-days", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
        )
    }
}

@Composable
private fun LocalTopSongsCard(
    songs: List<LocalSongStat>,
    playable: List<Pair<Int, Song>>,
    favorites: List<Song>,
    librarySongs: List<Song>,
    onPlay: (Int) -> Unit,
    onFavoriteToggle: (LocalSongStat) -> Unit,
) {
    val colors = LocalAppleColors.current
    MeCard(modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                CtText("本机常听歌曲", style = AppleType.cardTitle, color = colors.textPrimary)
            }
            if (playable.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                ActionPill("播放常听", onDark = true) {
                    onPlay(playable.first().first)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        songs.forEachIndexed { index, stat ->
            val favoriteSong = localArchiveFavoriteSong(stat, librarySongs)
            val isFavorite = favorites.any {
                it.id == favoriteSong.id || (stat.hash.isNotBlank() && it.hash.equals(stat.hash, ignoreCase = true))
            }
            LocalSongLine(
                rank = index + 1,
                stat = stat,
                playable = playable.any { it.first == index },
                isFavorite = isFavorite,
                onClick = { onPlay(index) },
                onFavoriteToggle = { onFavoriteToggle(stat) },
            )
        }
    }
}

@Composable
private fun LocalSongLine(
    rank: Int,
    stat: LocalSongStat,
    playable: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val rowBase = Modifier.fillMaxWidth().clip(MochiRoundedRectangle(14.dp))
    val rowModifier = if (playable) rowBase.clickable(role = Role.Button, onClick = onClick) else rowBase
    Row(
        modifier = rowModifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
            CtText(
                text = "$rank",
                style = AppleType.caption.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (rank <= 3) colors.accent else colors.textTertiary,
            )
        }
        Spacer(Modifier.width(4.dp))
        if (stat.coverUrl.startsWith("http")) {
            AppleArt(
                stat.coverUrl,
                Modifier.size(44.dp),
                cornerRadius = 10.dp,
                key = "local_${stat.songId}",
                contentDescription = stat.title,
                cacheSize = 44.dp,
            )
        } else {
            Box(
                Modifier.size(44.dp).clip(MochiRoundedRectangle(10.dp)).background(Brush.linearGradient(artPalette(stat.songId.ifBlank { stat.title }))),
                contentAlignment = Alignment.Center,
            ) {
                CtIcon("music", contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            CtText(
                text = stat.title,
                style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            CtText(
                text = stat.artist,
                style = AppleType.caption.copy(fontSize = 12.sp),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        CtText(
            text = "${formatNumber(stat.playCount.toLong())} 次",
            style = AppleType.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
            color = colors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            GlassCircleButton(
                onClick = onFavoriteToggle,
                size = 32.dp,
                primary = false,
                elevation = 3.dp,
            ) {
                CtHeartIcon(
                    filled = isFavorite,
                    tint = colors.favorite,
                    size = 17.dp,
                    contentDescription = if (isFavorite) "取消喜欢 ${stat.title}" else "喜欢 ${stat.title}",
                )
            }
        }
    }
}

private const val CLEAR_LOCAL_HOLD_MS = 5_000

@Composable
private fun ClearLocalButton(
    cleared: Boolean,
    onHint: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val haptic = LocalHapticFeedback.current
    var pressing by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val scale by animateFloatAsState(
        targetValue = if (pressing && !cleared) 0.97f else 1f,
        label = "clearLocalScale",
    )
    LaunchedEffect(pressing) {
        if (pressing) {
            val result = progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = CLEAR_LOCAL_HOLD_MS, easing = LinearEasing),
            )
            if (result.endReason == AnimationEndReason.Finished) {
                pressing = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClear()
            }
        } else {
            progress.snapTo(0f)
        }
    }
    Box(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(colors.surface2)
            .border(
                0.8.dp,
                if (pressing && !cleared) colors.warningText.copy(alpha = 0.55f) else colors.divider,
                CircleShape,
            )
            .then(
                if (cleared) {
                    Modifier.semantics { role = Role.Button }
                } else {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    pressing = true
                                    tryAwaitRelease()
                                    pressing = false
                                },
                                onTap = { onHint() },
                            )
                        }
                        .semantics { role = Role.Button }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!cleared) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = progress.value
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        alpha = if (progress.value > 0f) 1f else 0f
                    }
                    .background(colors.warningText.copy(alpha = 0.22f)),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CtIcon(
                if (cleared) "circle-check" else "trash",
                contentDescription = null,
                tint = if (cleared) colors.textSecondary else colors.warningText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            CtText(
                if (cleared) "已清空" else "长按 5 秒清空本机记录",
                style = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (cleared) colors.textSecondary else colors.warningText,
            )
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    destructive: Boolean = false,
) {
    AppleDialog(
        onDismiss = onDismiss,
        title = title,
        message = message,
        actions = listOf(
            AppleDialogActionSpec(text = "取消", tone = AppleDialogActionTone.Cancel),
            AppleDialogActionSpec(
                text = confirmLabel,
                onClick = onConfirm,
                tone = if (destructive) AppleDialogActionTone.Destructive else AppleDialogActionTone.Primary,
            ),
        ),
    )
}

// ---------------------------------------------------------------------------
// Shared surfaces
// ---------------------------------------------------------------------------

@Composable
private fun MeCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    ui.feice.mochi.list.MochiListCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), content = content)
    }
}

@Composable
private fun ActionPill(label: String, onDark: Boolean = false, onClick: () -> Unit) {
    GlassPillButton(
        label = label,
        onClick = onClick,
        primary = onDark,
        height = MIN_TOUCH_TARGET,
        horizontalPadding = 14.dp,
        textStyle = AppleType.caption.copy(fontWeight = FontWeight.SemiBold),
        elevation = 7.dp,
    )
}

private fun formatOfficialDuration(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> "${days}天${hours}小时"
        hours > 0 -> "${hours}小时${minutes}分"
        else -> "${minutes}分钟"
    }
}

private fun formatLocalDuration(ms: Long): String {
    if (ms <= 0L) return "0 秒"
    val totalSec = ms / 1000
    val days = totalSec / 86400
    val hours = (totalSec % 86400) / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return when {
        days > 0 -> "${days}天${hours}小时"
        hours > 0 -> "${hours}小时${minutes}分"
        minutes > 0 -> "${minutes}分${seconds}秒"
        else -> "${seconds}秒"
    }
}

private fun formatNumber(value: Long): String = String.format(Locale.US, "%,d", value)

private fun formatRecordDate(timestamp: Long): String {
    if (timestamp <= 0L) return "今天"
    return runCatching {
        DateTimeFormatter.ofPattern("yyyy-MM-dd").format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }.getOrDefault("今天")
}

/** Full cumulative board pushed over the profile; every row is a real upstream entry. */
@Composable
private fun OfficialRankingView(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val personal = state.personal
    val all = personal.official?.allTime
    val songs = all?.songs.orEmpty()
    val entries = remember(songs) { songs.map { it.song } }
    val favoriteIds = remember(state.library.favorites) { state.library.favorites.map { it.id }.toSet() }
    CtCompactPageScaffold(
        title = OFFICIAL_RANKING_QUEUE_TITLE,
        modifier = Modifier.fillMaxSize(),
        navigationIcon = { ui.feice.mochi.navigation.MochiBackButton(onClick = vm::closeOfficialRanking) },
        onRefresh = if (all != null && songs.isNotEmpty() && !personal.officialLoading) {
            {
                vm.refreshOfficialListening()
                vm.state.first { !it.personal.officialLoading }
            }
        } else {
            null
        },
    ) {
        if (songs.isEmpty()) {
            item(key = "official_rank_status") {
                val error = personal.official?.rankingError?.takeIf { it.isNotBlank() }
                if (error != null && !personal.officialLoading) {
                    AppleErrorState(error, onRetry = vm::refreshOfficialListening, modifier = Modifier.padding(top = 24.dp))
                } else {
                    AppleLoadingState("正在读取官方听歌数据…", Modifier.padding(top = 30.dp))
                }
            }
        } else {
            item(key = "official_rank_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        CtText("酷狗官方 · 共 ${formatNumber(songs.size.toLong())} 首", style = AppleType.bodyMedium, color = colors.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        CtText("按播放次数排序 · 点歌曲从该首起播", style = AppleType.caption.copy(fontSize = 12.sp), color = colors.textSecondary)
                    }
                    Spacer(Modifier.width(10.dp))
                    ActionPill("播放全部", onDark = true) {
                        vm.playCollectedPlaylist(OFFICIAL_RANKING_QUEUE_TITLE, entries)
                    }
                }
            }
            item(key = "official_rank_songs") {
                ui.feice.mochi.list.MochiListCard {
                    songs.forEachIndexed { index, entry ->
                        OfficialSongLine(
                            rank = index + 1,
                            entry = entry,
                            isFavorite = favoriteIds.contains(entry.song.id),
                            onClick = { vm.playCollectedPlaylist(OFFICIAL_RANKING_QUEUE_TITLE, entries, index) },
                            onFavoriteToggle = { vm.toggleFavorite(entry.song) },
                        )
                    }
                }
            }
        }
        item(key = "official_rank_bottom_spacer") { Spacer(Modifier.height(48.dp)) }
    }
}
