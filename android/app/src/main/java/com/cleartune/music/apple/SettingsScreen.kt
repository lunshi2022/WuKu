package com.cleartune.music.apple

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cleartune.music.BuildConfig
import com.cleartune.music.R
import com.cleartune.music.designsystem.CtDefaults
import com.cleartune.music.designsystem.CtShapes
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBarBackdrop
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiHorizontalDivider
import ui.feice.mochi.basic.MochiRadioButton
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiSwitchDefaults
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListStatusChip
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiTitleBar
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

private enum class SettingsCategory(val label: String) {
    PLAYBACK("播放"),
    EFFECTS("音效"),
    APPEARANCE("外观"),
    LYRICS("歌词"),
    ACCOUNT("同步"),
    STORAGE("存储"),
    ABOUT("关于"),
}

private enum class AboutDocument(val title: String) {
    CHANGELOG("更新日志"),
    DISCLAIMER("免责声明"),
    LICENSES("开源组件"),
}

/**
 * 设置——Mochi 页面骨架：
 *  - 顶部 MochiTitleBar（居中标题 + MochiBackButton）
 *  - 分类页签 MochiTabRow（点击即时高亮，横向 pager 跟随）
 *  - 每一页由 MochiListSection / MochiListCard / MochiListRow 组成：
 *    标题行、说明脚注、分组卡片圆角、分隔线、按压高亮、开关/单选/分段都来自 Mochi
 */
@Composable
fun SettingsOverlay(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val tabs = SettingsCategory.entries
    val update by vm.update.collectAsStateWithLifecycle()
    var aboutDocument by remember { mutableStateOf<AboutDocument?>(null) }
    val tabScope = rememberCoroutineScope()
    val initialTab = state.settingsTab.coerceIn(0, tabs.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = initialTab,
        pageCount = { tabs.size },
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect {
            selectedTab = it
            vm.selectSettingsTab(it)
        }
    }
    val barBackdrop = rememberMochiBarBackdrop(rememberCtBarBackground())
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().mochiBackdropSource(barBackdrop)) {
            CtFluidBackdrop(state)
        }
        Column(Modifier.fillMaxSize()) {
            MochiTitleBar(
                title = "设置",
                navigationIcon = { MochiBackButton(onClick = vm::closeSettings) },
                background = rememberCtBarBackground(),
                backgroundProgress = { 0f },
                backdrop = barBackdrop,
            )
            CtMochiTabRow(
                labels = tabs.map { it.label },
                selectedIndex = selectedTab,
                scrollable = tabs.size > 6,
                onSelect = { index ->
                    if (index != selectedTab) {
                        selectedTab = index
                        tabScope.launch { pagerState.animateScrollToPage(index) }
                    }
                },
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                beyondViewportPageCount = 1,
                key = { tabs[it].name },
            ) { page ->
                SettingsPageContainer {
                    when (tabs[page]) {
                        SettingsCategory.PLAYBACK -> PlaybackSettingsPage(state, vm)
                        SettingsCategory.EFFECTS -> EffectsSettingsPage(state, vm)
                        SettingsCategory.APPEARANCE -> AppearanceSettingsPage(state, vm)
                        SettingsCategory.LYRICS -> LyricsSettingsPage(state, vm)
                        SettingsCategory.ACCOUNT -> AccountSettingsPage(state, vm)
                        SettingsCategory.STORAGE -> StorageSettingsPage(state, vm)
                        SettingsCategory.ABOUT -> AboutSettingsPage(
                            update = update,
                            vm = vm,
                            onOpenDocument = { aboutDocument = it },
                        )
                    }
                }
            }
        }
        aboutDocument?.let { document ->
            AboutDocumentDialog(document = document, onDismiss = { aboutDocument = null })
        }
    }
}

@Composable
private fun SettingsPageContainer(content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = CtDefaults.maxContentWidth)
                .fillMaxSize()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/** 卡片内说明：放在卡片末尾，避免外置脚注撑大卡片间距。 */
@Composable
private fun SettingsSectionNote(text: String) {
    val colors = LocalAppleColors.current
    CtText(
        text = text,
        style = MochiTheme.textStyles.footnote,
        color = colors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** Generic icon + title + body info row inside a MochiListCard (long text can wrap freely). */
@Composable
private fun InfoRow(icon: String, title: String, body: String) {
    val colors = LocalAppleColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        CtIcon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            CtText(title, style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Spacer(Modifier.height(3.dp))
            CtText(body, style = MochiTheme.textStyles.footnote, color = colors.textSecondary)
        }
    }
}

// ---------------------------------------------------------------------------
// Playback
// ---------------------------------------------------------------------------

@Composable
private fun PlaybackSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    MochiListSection(header = "默认音质") {
        PlaybackQuality.entries.forEach { quality ->
            QualityOptionRow(
                quality = quality,
                selected = state.settings.quality == quality,
                onClick = { vm.setQuality(quality) },
            )
        }
        SettingsSectionNote("切换后需重新播放当前歌曲才生效；无损需账号权益。")
    }
    MochiListSection(header = "播放行为") {
        SettingsToggleRow(
            icon = "presentation",
            title = "与其他应用同时播放",
            subtitle = if (state.settings.playWithOtherApps) {
                "不抢占音频焦点，可与其他应用同时出声"
            } else {
                "播放时暂停其他应用声音"
            },
            checked = state.settings.playWithOtherApps,
            onCheckedChange = vm::setPlayWithOtherApps,
        )
        SettingsToggleRow(
            icon = "smartphone",
            title = "播放页保持常亮",
            subtitle = if (state.settings.keepScreenOn) {
                "播放或缓冲时屏幕保持常亮"
            } else {
                "已关闭 · 遵循系统息屏设置"
            },
            checked = state.settings.keepScreenOn,
            onCheckedChange = vm::setKeepScreenOn,
        )
        SettingsToggleRow(
            icon = "volume-2",
            title = "淡入淡出",
            subtitle = if (state.settings.audioFade) {
                "播放、暂停与切歌时平滑过渡"
            } else {
                "已关闭 · 音量即时切换"
            },
            checked = state.settings.audioFade,
            onCheckedChange = vm::setAudioFade,
        )
        SettingsToggleRow(
            icon = "gem",
            title = "显示音质角标",
            subtitle = if (state.settings.showQualityBadge) {
                "进度条旁显示实际档位，点按可切换"
            } else {
                "已隐藏 · 仍可在「默认音质」切换档位"
            },
            checked = state.settings.showQualityBadge,
            onCheckedChange = vm::setShowQualityBadge,
        )
        SettingsSectionNote("仅调节播放器音量，不改变系统媒体音量。")
    }
}

@Composable
private fun QualityOptionRow(quality: PlaybackQuality, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppleColors.current
    val icon = when (quality) {
        PlaybackQuality.STANDARD -> "headphones"
        PlaybackQuality.HIGH -> "audio-lines"
        PlaybackQuality.LOSSLESS -> "crown"
    }
    MochiListRow(
        title = quality.label,
        subtitle = quality.detail,
        leading = { CtIcon(icon, contentDescription = null, tint = if (selected) colors.accent else colors.textSecondary, modifier = Modifier.size(22.dp)) },
        onClick = onClick,
        selected = selected,
        role = androidx.compose.ui.semantics.Role.RadioButton,
        trailing = {
            MochiRadioButton(selected = selected, onClick = null)
        },
    )
}

// ---------------------------------------------------------------------------
// Effects
// ---------------------------------------------------------------------------

@Composable
private fun EffectsSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val settings = state.settings
    val preset = settings.equalizerPreset
    val gains = EqualizerCurve.effectiveGains(settings)
    MochiListSection(header = "均衡器") {
        EqualizerPreset.entries.forEach { option ->
            MochiListRow(
                title = option.label,
                subtitle = option.detail,
                leading = {
                    CtIcon(
                        "audio-lines",
                        contentDescription = null,
                        tint = if (preset == option) colors.accent else colors.textSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                },
                trailing = { MochiRadioButton(selected = preset == option, onClick = null) },
                selected = preset == option,
                role = androidx.compose.ui.semantics.Role.RadioButton,
                onClick = { vm.setEqualizerPreset(option) },
            )
        }
        SettingsSectionNote("本机十段均衡器，选择「原声」即关闭并保持原声。")
    }
    MochiListSection(header = "自定义十段") {
        EQUALIZER_BAND_FREQUENCIES_HZ.forEachIndexed { index, frequency ->
            EqualizerBandRow(
                label = equalizerFrequencyLabel(frequency),
                gainDb = gains.getOrElse(index) { 0f },
                onValueChange = { vm.setEqualizerBand(index, it) },
            )
        }
        MochiHorizontalDivider()
        MochiListRow(
            title = "重置自定义频段",
            subtitle = "十个频段恢复 0 dB",
            leading = { CtIcon("rotate-ccw", contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp)) },
            chevron = true,
            onClick = vm::resetEqualizerBands,
        )
        SettingsSectionNote("拖动任一频段会切换到「自定义」并开启均衡器；调节范围 ±12 dB。")
    }
}

@Composable
private fun EqualizerBandRow(
    label: String,
    gainDb: Float,
    onValueChange: (Float) -> Unit,
) {
    val colors = LocalAppleColors.current
    val fraction = ((gainDb + EQUALIZER_MAX_GAIN_DB) / (EQUALIZER_MAX_GAIN_DB * 2f)).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtText(
            text = label,
            style = MochiTheme.textStyles.subhead,
            color = colors.textPrimary,
            modifier = Modifier.width(58.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            CtCapsuleSlider(
                fraction = fraction,
                onValueChange = { value ->
                    onValueChange(value * EQUALIZER_MAX_GAIN_DB * 2f - EQUALIZER_MAX_GAIN_DB)
                },
                modifier = Modifier.fillMaxWidth(),
                semanticsLabel = "$label 增益",
            )
        }
        Spacer(Modifier.width(12.dp))
        CtText(
            text = formatEqualizerGain(gainDb),
            style = MochiTheme.textStyles.footnote.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = if (abs(gainDb) < 0.05f) colors.textTertiary else colors.accent,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(66.dp),
        )
    }
}

private fun equalizerFrequencyLabel(frequencyHz: Float): String =
    if (frequencyHz >= 1000f) "${(frequencyHz / 1000f).roundToInt()} kHz" else "${frequencyHz.roundToInt()} Hz"

private fun formatEqualizerGain(gainDb: Float): String =
    if (abs(gainDb) < 0.05f) "0 dB" else String.format(Locale.US, "%+.1f dB", gainDb)

// ---------------------------------------------------------------------------
// Appearance
// ---------------------------------------------------------------------------

@Composable
private fun AppearanceSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    val glassSupported = GlassPolicy.realtimeBlurEnabled(enabled = true, sdkInt = Build.VERSION.SDK_INT)
    val motionSuppressed = LocalSystemAnimationScale.current <= 0f
    MochiListSection(header = "外观模式") {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppleAppearance.entries.forEach { appearance ->
                AppearanceModeCard(
                    appearance = appearance,
                    selected = state.settings.appearance == appearance,
                    onClick = { vm.setAppearance(appearance) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    MochiListSection(header = "氛围与玻璃") {
        SettingsToggleRow(
            icon = "sparkles",
            title = "动态氛围",
            subtitle = when {
                motionSuppressed -> "系统已移除动画 · 当前静态，设置已保留"
                state.settings.liveMotion -> "封面、歌词与背景随音乐流动"
                else -> "已关闭 · 静态封面取色"
            },
            checked = state.settings.liveMotion,
            onCheckedChange = vm::setLiveMotion,
        )
        SettingsToggleRow(
            icon = "blend",
            title = "液态玻璃",
            subtitle = when {
                !glassSupported -> "当前系统以静态半透明呈现"
                state.settings.glassBlur -> "底栏、迷你与播放页控件实时折射"
                else -> "已关闭 · 静态半透明"
            },
            checked = glassSupported && state.settings.glassBlur,
            onCheckedChange = { if (glassSupported) vm.setGlassBlur(it) },
            enabled = glassSupported,
        )
        AmbientIntensitySettingRow(
            icon = "droplet",
            title = "氛围流动强度",
            subtitle = when {
                motionSuppressed -> "系统已移除动画 · 保持静态，强度设置已保留"
                !state.settings.liveMotion -> "动态氛围已关闭 · 开启后生效"
                else -> "调整背景漂移、呼吸与旋转幅度"
            },
            value = state.settings.ambientIntensity,
            enabled = state.settings.liveMotion && !motionSuppressed,
            onValueChange = vm::setAmbientIntensity,
        )
        SettingsSectionNote("动效遵循系统「移除动画」设置；强度只调整漂移与旋转幅度，不改变配色。")
    }
}

@Composable
private fun AppearanceModeCard(appearance: AppleAppearance, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    CtSelectFrame(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        cornerRadius = 20.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (selected) colors.accent.copy(alpha = if (colors.dark) 0.20f else 0.12f) else colors.surface)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val previewShape = CtShapes.rounded(12.dp)
            Box(Modifier.fillMaxWidth().height(54.dp).clip(previewShape).border(1.dp, colors.glassBorder, previewShape)) {
                when (appearance) {
                    AppleAppearance.FLUID -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(LightAppleColors.washTop, LightAppleColors.washBottom)))) {
                        Box(Modifier.align(Alignment.CenterStart).padding(start = 9.dp).size(22.dp).clip(MochiRoundedRectangle(7.dp)).background(LightAppleColors.surface.copy(alpha = 0.9f)))
                        Box(Modifier.align(Alignment.CenterEnd).padding(end = 9.dp).size(11.dp).clip(CircleShape).background(LightAppleColors.accent))
                    }
                    AppleAppearance.DUSK -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(DarkAppleColors.washTop, DarkAppleColors.washBottom)))) {
                        Box(Modifier.align(Alignment.CenterStart).padding(start = 9.dp).size(22.dp).clip(MochiRoundedRectangle(7.dp)).background(DarkAppleColors.surface2))
                        Box(Modifier.align(Alignment.CenterEnd).padding(end = 9.dp).size(11.dp).clip(CircleShape).background(DarkAppleColors.accent))
                    }
                    AppleAppearance.SYSTEM -> Box(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(LightAppleColors.washTop, LightAppleColors.washBottom))))
                            Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(DarkAppleColors.washTop, DarkAppleColors.washBottom))))
                        }
                        Box(Modifier.align(Alignment.Center).size(17.dp).clip(CircleShape).background(colors.surface3).border(1.dp, colors.glassBorder, CircleShape))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CtText(
                    appearance.label,
                    style = AppleType.caption.copy(fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                    color = if (selected) colors.accent else colors.textPrimary,
                    maxLines = 1,
                )
                ui.feice.mochi.basic.MochiSelectionCheck(selected = selected)
            }
            Spacer(Modifier.height(1.dp))
            CtText(
                when (appearance) {
                    AppleAppearance.FLUID -> "暖色浅底"
                    AppleAppearance.DUSK -> "深色沉浸"
                    AppleAppearance.SYSTEM -> "随系统切换"
                },
                style = AppleType.caption.copy(fontSize = 10.sp),
                color = colors.textTertiary,
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Lyrics
// ---------------------------------------------------------------------------

@Composable
private fun LyricsSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val settings = state.settings
    MochiListSection(header = "播放页歌词") {
        MochiListRow(
            title = "歌词外观",
            subtitle = "调整字号、字重、对齐与动效，即时生效",
            leading = {
                MochiListIconTile(
                    containerColor = colors.accent.copy(alpha = if (colors.dark) 0.22f else 0.14f),
                    contentColor = colors.accent,
                    size = 46.dp,
                    cornerRadius = 15.dp,
                ) {
                    CtText("Aa", style = AppleType.cardTitle.copy(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp), color = colors.accent)
                }
            },
            leadingStyle = MochiListLeadingStyle.Tile,
            leadingSize = 46.dp,
        )
        MochiHorizontalDivider()
        LyricOptionRow("字号", LyricSize.entries.map { it to it.label }, settings.lyricSize, vm::setLyricSize)
        MochiHorizontalDivider()
        LyricOptionRow("字重", LyricWeight.entries.map { it to it.label }, settings.lyricWeight, vm::setLyricWeight)
        MochiHorizontalDivider()
        LyricOptionRow("对齐", LyricAlignment.entries.map { it to it.label }, settings.lyricAlignment, vm::setLyricAlignment)
        MochiHorizontalDivider()
        LyricOptionRow("动效", LyricMotionStyle.entries.map { it to it.label }, settings.lyricMotionStyle, vm::setLyricMotionStyle)
        MochiHorizontalDivider()
        LyricOptionRow("翻译", listOf(true to "显示", false to "隐藏"), settings.lyricTranslation, vm::setLyricTranslation)
        MochiHorizontalDivider()
        LyricOptionRow(
            "偏移",
            listOf(-1000L to "-1.0", -500L to "-0.5", 0L to "0", 500L to "+0.5", 1000L to "+1.0"),
            settings.lyricOffsetMs,
            vm::setLyricOffsetMs,
        )
        MochiHorizontalDivider()
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            MochiButton(
                onClick = vm::resetLyricAppearance,
                style = MochiButtonStyle.Tonal,
                minHeight = 44.dp,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            ) {
                CtText("恢复默认", style = AppleType.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary)
            }
        }
        SettingsSectionNote("动效只改变点亮方式，不改变歌词时间轴；译文取自官方歌词，无译文时不显示。偏移仅调整本机歌词显示时间（秒，正值延后），不改官方时间轴。")
    }
}

@Composable
private fun <T> LyricOptionRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CtText(
            text = title,
            style = MochiTheme.textStyles.subhead,
            color = colors.textSecondary,
            modifier = Modifier.width(38.dp),
        )
        MochiSegmented(
            options = options,
            selected = selected,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------------------
// Account & sync
// ---------------------------------------------------------------------------

@Composable
private fun AccountSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    MochiListSection(header = "同步") {
        SettingsToggleRow(
            icon = "cloud-sync",
            title = "播放历史云同步",
            subtitle = if (state.settings.cloudSync) "同步至酷狗账号 · 本机档案独立记录" else "已关闭 · 仅在本机记录，不再上报",
            checked = state.settings.cloudSync,
            onCheckedChange = vm::setCloudSync,
        )
    }
}

// ---------------------------------------------------------------------------
// Storage
// ---------------------------------------------------------------------------

@Composable
private fun StorageSettingsPage(state: AppleUiState, vm: AppleViewModel) {
    val cache = state.artworkCache
    LaunchedEffect(Unit) { vm.refreshArtworkCacheStats() }
    MochiListSection(header = "存储空间") {
        MochiListRow(
            title = "封面缓存",
            subtitle = "封面与背景图片",
            leading = { CtIcon("database", contentDescription = null, tint = LocalAppleColors.current.accent, modifier = Modifier.size(24.dp)) },
            value = when {
                cache.clearing -> "正在清除…"
                cache.loaded -> formatCacheUsage(cache.diskBytes, cache.maxBytes)
                else -> "计算中…"
            },
        )
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            MochiButton(
                onClick = vm::clearArtworkCache,
                enabled = !cache.clearing && cache.loaded,
                modifier = Modifier.fillMaxWidth(),
                style = MochiButtonStyle.Filled,
                minHeight = 46.dp,
            ) {
                CtIcon("database", contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                CtText(
                    if (cache.clearing) "正在清除…" else "清除封面缓存",
                    style = AppleType.caption.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
        SettingsSectionNote("仅清除本机封面缓存，不影响登录、收藏与听歌记录；歌曲边播边加载，不缓存音频文件。")
    }
}

@Composable
private fun AmbientIntensitySettingRow(
    icon: String,
    title: String,
    subtitle: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
) {
    val colors = LocalAppleColors.current
    val snapped = snapAmbientIntensity(value)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                CtIcon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) colors.accent else colors.textTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                CtText(
                    title,
                    style = MochiTheme.textStyles.body,
                    color = if (enabled) colors.textPrimary else colors.textTertiary,
                )
                Spacer(Modifier.height(2.dp))
                ui.feice.mochi.effect.content.MochiBlurText(
                    text = subtitle,
                    style = MochiTheme.textStyles.subhead,
                    color = if (enabled) colors.textSecondary else colors.textTertiary,
                    maxLines = 2,
                )
            }
        }
        val gears = remember { listOf(AMBIENT_GEAR_STANDARD to "标准", AMBIENT_GEAR_STRONG to "强烈") }
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        ) {
            MochiSegmented(
                options = gears,
                selected = snapped,
                onSelect = { if (enabled) onValueChange(it) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!enabled) {
                // Swallow touches on the dimmed control so it cannot change the gear.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                    if (event.changes.none { it.pressed }) break
                                }
                            }
                        },
                )
            }
        }
    }
}

/** MochiListRow switch row: whole row toggles, MochiSwitch renders state, divider/press come from the list card. */
@Composable
private fun SettingsToggleRow(
    icon: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalAppleColors.current
    MochiListRow(
        title = title,
        subtitle = subtitle,
        leading = {
            CtIcon(
                icon,
                contentDescription = null,
                tint = if (enabled) colors.accent else colors.textTertiary,
                modifier = Modifier.size(22.dp),
            )
        },
        enabled = enabled,
        onClick = { onCheckedChange(!checked) },
        toggleableState = ToggleableState(checked),
        role = androidx.compose.ui.semantics.Role.Switch,
        trailing = {
            MochiSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = MochiSwitchDefaults.colors(
                    checkedTrack = colors.accent,
                    uncheckedTrack = colors.textPrimary.copy(alpha = if (colors.dark) 0.20f else 0.13f),
                    thumb = Color.White,
                    thumbShadow = colors.shadow,
                ),
            )
        },
    )
}

// ---------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------

@Composable
private fun AboutSettingsPage(
    update: AppUpdateUi,
    vm: AppleViewModel,
    onOpenDocument: (AboutDocument) -> Unit,
) {
    val colors = LocalAppleColors.current
    val updateInfo = update.info
    val hasNewVersion = updateInfo != null &&
        isNewerUpdate(updateInfo, BuildConfig.VERSION_CODE.toLong(), BuildConfig.VERSION_NAME)
    val updateSubtitle = when {
        update.checking -> "正在检查更新…"
        update.downloadState == UpdateDownloadState.READY -> "新版本 v${updateInfo?.versionName} 已下载，点击安装"
        update.downloadState == UpdateDownloadState.DOWNLOADING -> "正在下载新版本 v${updateInfo?.versionName}…"
        hasNewVersion -> "发现新版本 v${updateInfo?.versionName} · 点击查看"
        else -> "当前版本 v${BuildConfig.VERSION_NAME} · 检查是否有新版本"
    }
    MochiListSection {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_icon),
                contentDescription = "无酷图标",
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                CtText("无酷", style = AppleType.cardTitle.copy(fontSize = 19.sp), color = colors.textPrimary)
                Spacer(Modifier.height(3.dp))
                CtText(
                    "版本 ${BuildConfig.VERSION_NAME} · 开发者：论世先生",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(2.dp))
                CtText(
                    "非官方酷狗音乐客户端",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.textSecondary,
                )
            }
        }
    }
    MochiListSection(header = "产品说明") {
        InfoRow(
            icon = "mic-vocal",
            title = "无酷",
            body = "采用液态玻璃、动态取色与沉浸歌词；内容与授权来自酷狗服务，与酷狗无隶属关系。",
        )
        InfoRow(
            icon = "user",
            title = "论世先生",
            body = "开发者 · 设计、开发与维护",
        )
        InfoRow(
            icon = "download",
            title = "GitHub 仓库",
            body = "github.com/$WUKU_UPDATE_REPOSITORY",
        )
    }
    MochiListSection(header = "更新与说明") {
        MochiListRow(
            title = "检查更新",
            subtitle = updateSubtitle,
            leading = {
                CtIcon(
                    "refresh-cw",
                    contentDescription = null,
                    tint = if (hasNewVersion) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
            },
            trailing = if (update.checking) {
                {
                    ui.feice.mochi.basic.MochiActivityIndicator(
                        color = colors.accent,
                        size = 18.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                null
            },
            chevron = !update.checking,
            onClick = vm::openUpdateEntry,
        )
        MochiListRow(
            title = "更新日志",
            subtitle = "${BuildConfig.VERSION_NAME} · 版本更新与主要改动",
            leading = { CtIcon("history", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
            chevron = true,
            onClick = { onOpenDocument(AboutDocument.CHANGELOG) },
        )
        MochiListRow(
            title = "免责声明",
            subtitle = "使用范围与权利声明",
            leading = { CtIcon("gavel", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
            chevron = true,
            onClick = { onOpenDocument(AboutDocument.DISCLAIMER) },
        )
        MochiListRow(
            title = "开源组件",
            subtitle = "Compose、Media3、Coil、Mochi 等组件许可",
            leading = { CtIcon("code", contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
            chevron = true,
            onClick = { onOpenDocument(AboutDocument.LICENSES) },
        )
    }
}

@Composable
private fun AboutDocumentDialog(document: AboutDocument, onDismiss: () -> Unit) {
    if (document == AboutDocument.DISCLAIMER) {
        DisclaimerDocumentDialog(onDismiss = onDismiss)
        return
    }
    // Native MochiDialog: 320dp card, 24dp body padding, 48dp/14dp-inset capsule
    // button via actions, and MochiDialogScrollContent for the long document
    // with its scroll-edge fade mask.
    AppleDialog(
        onDismiss = onDismiss,
        title = document.title,
        actions = listOf(AppleDialogActionSpec(text = "关闭", tone = AppleDialogActionTone.Cancel)),
    ) {
        ui.feice.mochi.basic.MochiDialogScrollContent {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (document) {
                    AboutDocument.CHANGELOG -> ChangelogContent()
                    AboutDocument.DISCLAIMER -> DisclaimerDocumentBody()
                    AboutDocument.LICENSES -> LicensesContent()
                }
            }
        }
    }
}

@Composable
private fun DocHeading(text: String) {
    val cs = MochiTheme.colorScheme
    CtText(
        text,
        style = MochiTheme.textStyles.navTitle,
        color = cs.onSurface,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun DocBody(text: String) {
    CtText(
        text,
        style = MochiTheme.textStyles.footnote,
        color = MochiTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DocBullet(text: String) {
    val cs = MochiTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        CtText("·", style = MochiTheme.textStyles.footnote, color = cs.primary)
        Spacer(Modifier.width(7.dp))
        CtText(
            text,
            style = MochiTheme.textStyles.footnote,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

private data class ChangelogEntry(val version: String, val date: String, val highlights: List<String>)

private val WUKU_CHANGELOG = listOf(
    ChangelogEntry(
        version = "2.8.1",
        date = "2027-01",
        highlights = listOf(
            "全新桌面图标与暖色启动页，品牌层按日推就绪事件退出。",
            "详情多选改版为单行紧凑胶囊，批量收藏支持收藏与取消收藏切换。",
            "主页 / 浏览子源独立容错与整页骨架；每日推荐收藏对齐官方命名。",
            "本机常听支持点播与收藏；修复喜爱歌曲重复条目与红心状态不一致。",
            "播放页状态图标接入 Mochi 动效，统一玻璃质感与迷你播放条。",
        ),
    ),
    ChangelogEntry(
        version = "2.8.0",
        date = "2027-01",
        highlights = listOf(
            "应用更名为「无酷」，开发者：论世先生。",
            "新增应用内检查更新：自动检查 GitHub Releases，支持版本说明、下载进度、完整性校验与安装。",
            "新增十段均衡器、歌词官方翻译、歌词页内快速调节与评论只读浏览。",
            "新增通知栏媒体控制与队列编辑、最近播放管理、详情多选等本地增强。",
            "主页暖色流体、液态玻璃底栏与迷你播放器、沉浸逐词歌词继续保持。",
        ),
    ),
    ChangelogEntry(
        version = "2.7.0",
        date = "2026-12",
        highlights = listOf(
            "底栏与迷你播放器升级液态玻璃，保留暖色动态背景。",
            "四栏统一透明页头；主页保留日推与官方「热门好歌精选」。",
            "榜单、歌单、艺人、专辑与搜索统一续页去重；播放页支持沉浸逐词歌词。",
            "设置新增存储缓存、同时播放、常亮、淡入淡出、音质角标、氛围强度与歌词页内直调。",
        ),
    ),
    ChangelogEntry("2.5.1", "2026-12", listOf("冷启动恢复一律暂停，点击播放后才重新取流。")),
    ChangelogEntry("2.5.0", "2026-12", listOf("新增本机听歌档案与个人中心；酷狗账号资料、权益、收藏与云歌单同步。")),
    ChangelogEntry("2.4.0", "2026-12", listOf("重启恢复上次播放队列与进度；逐词歌词支持拖动浏览与标题卡过滤。")),
)

@Composable
private fun ChangelogContent() {
    val cs = MochiTheme.colorScheme
    WUKU_CHANGELOG.forEachIndexed { index, entry ->
        if (index > 0) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(cs.outlineVariant))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CtText(
                    "v${entry.version}",
                    style = MochiTheme.textStyles.navTitle,
                    color = cs.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                CtText(
                    entry.date,
                    style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurfaceVariant,
                )
            }
            entry.highlights.forEach { DocBullet(it) }
        }
    }
}

private val WUKU_LICENSES = listOf(
    "无酷新增代码" to "MIT",
    "Kotlin 2.4.21" to "Apache-2.0",
    "Jetpack Compose · AndroidX" to "Apache-2.0",
    "AndroidX Media3 1.8.0" to "Apache-2.0",
    "Coil 3.6.3" to "Apache-2.0",
    "OkHttp 4.12.0" to "Apache-2.0",
    "Backdrop 2.0.2" to "Apache-2.0",
    "Capsule 2.1.3" to "Apache-2.0",
    "Mochi Compose 0.7.0" to "Apache-2.0",
    "Mochi Icons 0.7.0" to "Apache-2.0 / ISC",
    "kotlinx.coroutines · immutable" to "Apache-2.0",
)

@Composable
private fun LicensesContent() {
    val cs = MochiTheme.colorScheme
    WUKU_LICENSES.forEachIndexed { index, (name, license) ->
        if (index > 0) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(cs.outlineVariant))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CtText(
                name,
                modifier = Modifier.weight(1f),
                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CtText(
                license,
                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = cs.primary,
                maxLines = 1,
            )
        }
    }
    DocBody("完整许可文本随各组件发布物提供。")
}
