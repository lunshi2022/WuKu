package com.cleartune.music.apple

import com.cleartune.music.designsystem.CtBlurText
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

internal enum class PlayerPanel { NONE, COMMENTS }

/** Bare, high-contrast player action. Only the main play key and collapse stay glass/solid. */
@Composable
internal fun PlayerBareAction(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    expandWidth: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = LocalAppleColors.current
    val base = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Text)
    val buttonColors = base.copy(
        container = if (active && enabled) colors.accent.copy(alpha = if (colors.dark) 0.16f else 0.11f) else Color.Transparent,
        content = if (enabled) colors.textPrimary else colors.textTertiary,
        pressedContainer = colors.textPrimary.copy(alpha = 0.08f),
        glow = colors.textPrimary.copy(alpha = 0.10f),
        disabledContent = colors.textTertiary,
    )
    ui.feice.mochi.basic.MochiIconButton(
        onClick = onClick,
        modifier = modifier
            .then(if (expandWidth) Modifier.height(48.dp).widthIn(min = 48.dp) else Modifier.size(48.dp))
            .semantics { this.contentDescription = contentDescription },
        enabled = enabled,
        style = ui.feice.mochi.basic.MochiButtonStyle.Text,
        colors = buttonColors,
        size = 48.dp,
        content = content,
    )
}

/**
 * Real-time media volume / gain slider. With [showThumb] = true it uses Mochi's
 * [ui.feice.mochi.basic.MochiSlider] (6dp track + 38x24 white capsule thumb,
 * press glow, jelly stretch, rubber-band ends and haptics). With
 * [showThumb] = false the thumb is omitted and 无酷 draws a bare 6dp
 * capsule track: tapping or dragging anywhere on the rail seeks directly.
 * Either way, every value change is forwarded straight to [onValueChange];
 * [onDragStart] fires on the first change of a gesture and [onDragEnd] when
 * the gesture finishes.
 */
@Composable
internal fun CtCapsuleSlider(
    fraction: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    onTap: ((Float) -> Unit)? = null,
    semanticsLabel: String = "媒体音量",
    showThumb: Boolean = true,
    activeColor: Color? = null,
    inactiveColor: Color? = null,
) {
    val colors = LocalAppleColors.current
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    var gestureActive by remember { mutableStateOf(false) }
    val safeFraction = fraction.coerceIn(0f, 1f)
    val resolvedActive = activeColor ?: colors.accent
    val resolvedInactive = inactiveColor ?: colors.textPrimary.copy(alpha = if (colors.dark) 0.20f else 0.14f)
    val semanticsModifier = modifier.semantics {
        contentDescription = "$semanticsLabel ${(safeFraction * 100f).roundToInt()}%"
    }
    val handleChange: (Float) -> Unit = { value ->
        if (!gestureActive) {
            gestureActive = true
            latestOnDragStart()
        }
        latestOnChange(value)
    }
    val handleFinished: () -> Unit = {
        if (gestureActive) {
            gestureActive = false
            latestOnDragEnd()
        }
    }
    if (showThumb) {
        val sliderColors = ui.feice.mochi.basic.MochiSliderDefaults.colors(
            activeTrack = resolvedActive,
            inactiveTrack = resolvedInactive,
            thumb = Color.White,
        )
        ui.feice.mochi.basic.MochiSlider(
            value = safeFraction,
            onValueChange = handleChange,
            modifier = semanticsModifier,
            enabled = enabled,
            colors = sliderColors,
            onValueChangeFinished = handleFinished,
        )
    } else {
        FlatCapsuleSlider(
            fraction = safeFraction,
            enabled = enabled,
            activeColor = resolvedActive,
            inactiveColor = resolvedInactive,
            onValueChange = handleChange,
            onValueChangeFinished = handleFinished,
            modifier = semanticsModifier,
        )
    }
}

/**
 * Thumb-less variant of the capsule slider: a bare 6dp rail with a rounded
 * accent fill from the left edge to the current fraction. Absolute touch
 * mapping makes the whole rail think of itself as the handle.
 */
@Composable
private fun FlatCapsuleSlider(
    fraction: Float,
    enabled: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val safeFraction = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(safeFraction, 0f..1f)
                if (!enabled) {
                    disabled()
                } else {
                    setProgress { target ->
                        if (!target.isFinite()) return@setProgress false
                        val next = target.coerceIn(0f, 1f)
                        if (next == safeFraction) return@setProgress false
                        latestOnChange(next)
                        latestOnFinished()
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    if (width <= 0f) return@awaitEachGesture
                    fun publish(x: Float) {
                        latestOnChange((x / width).coerceIn(0f, 1f))
                    }
                    publish(down.position.x)
                    down.consume()
                    drag(down.id) { change ->
                        publish(change.position.x)
                        change.consume()
                    }
                    latestOnFinished()
                }
            },
    ) {
        val trackHeight = 6.dp.toPx()
        val cy = size.height / 2f
        val top = cy - trackHeight / 2f
        val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        val trackAlpha = if (enabled) 1f else 0.38f
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(0f, top),
            size = Size(size.width, trackHeight),
            cornerRadius = radius,
            alpha = trackAlpha,
        )
        val activeWidth = size.width * safeFraction
        if (activeWidth > 0f) {
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, top),
                size = Size(activeWidth, trackHeight),
                cornerRadius = radius,
                alpha = trackAlpha,
            )
        }
    }
}

@Composable
internal fun PlayerQualityPanel(
    state: AppleUiState,
    actualQuality: String?,
    vm: AppleViewModel,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val playback = state.playback
    val pending = playback.qualityPendingTarget
    val defaultQuality = state.settings.quality
    val playingMatchesDefault = qualityPlayingMatchesDefault(actualQuality, defaultQuality)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CtText("音质", style = MochiTheme.textStyles.navTitle, color = cs.onSurface, modifier = Modifier.weight(1f))
            if (pending != null) {
                ui.feice.mochi.basic.MochiActivityIndicator(color = cs.primary, size = 14.dp, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                CtText(
                    text = "正在验证 ${pending.label}…",
                    style = MochiTheme.textStyles.footnote,
                    color = cs.primary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QualityStatusChip(
                label = "当前播放",
                value = actualQuality ?: "尚未核验",
                highlighted = playingMatchesDefault,
            )
            QualityStatusChip(
                label = "默认档位",
                value = defaultQuality.label,
                highlighted = pending == null,
            )
        }
        PopoverDivider(Modifier.padding(vertical = 8.dp))
        PlaybackQuality.entries.forEachIndexed { index, quality ->
            if (index > 0) PopoverDivider()
            val row = qualityRowState(quality, defaultQuality, pending, actualQuality)
            PopoverOptionRow(
                title = quality.label,
                description = quality.detail,
                selected = row.selected,
                enabled = pending == null,
                tag = row.tag,
                busy = row.busy,
                onClick = { vm.switchCurrentQuality(quality) },
            )
        }
    }
}

@Composable
private fun PopoverDivider(modifier: Modifier = Modifier) {
    val dark = MochiTheme.colorScheme.isDark
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(ui.feice.mochi.effect.glass.MochiGlassContent.separator(dark)),
    )
}

/**
 * Popover option built from Mochi's list row tokens (body title + footnote
 * detail + [MochiRadioButton]); no horizontal inset of its own because the
 * enclosing [ui.feice.mochi.basic.MochiPopoverBox] already applies the
 * library's 16dp content padding.
 */
@Composable
private fun PopoverOptionRow(
    title: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tag: String? = null,
    busy: Boolean = false,
) {
    val cs = MochiTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MochiRoundedRectangle(12.dp))
            .clickable(enabled = enabled && !busy, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CtText(
                    title,
                    style = MochiTheme.textStyles.body,
                    color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
                    maxLines = 1,
                )
                if (!tag.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    CtText(
                        tag,
                        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                        color = cs.primary,
                        maxLines = 1,
                    )
                }
                if (busy) {
                    Spacer(Modifier.width(6.dp))
                    ui.feice.mochi.basic.MochiActivityIndicator(color = cs.primary, size = 12.dp, modifier = Modifier.size(12.dp))
                }
            }
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                CtText(
                    description,
                    style = MochiTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        ui.feice.mochi.basic.MochiRadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled && !busy,
        )
    }
}

@Composable
private fun QualityStatusChip(
    label: String,
    value: String,
    highlighted: Boolean,
) {
    val cs = MochiTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (highlighted) cs.primary.copy(alpha = 0.18f)
                else cs.onSurface.copy(alpha = 0.10f),
            )
            .padding(horizontal = 8.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CtText(
            text = label,
            style = MochiTheme.textStyles.labelMedium,
            color = if (highlighted) cs.primary.copy(alpha = 0.82f) else cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        CtText(
            text = value,
            style = MochiTheme.textStyles.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlighted) cs.primary else cs.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Real sleep timer: minute modes count down on the wall clock and pause the
 * controller; end-of-track arms Media3's pause-at-end-of-media-item. The
 * timer is transient and never pretends to survive a process restart.
 */
@Composable
internal fun PlayerSleepTimerPanel(
    state: AppleUiState,
    vm: AppleViewModel,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val timer = state.sleepTimer
    val status = sleepTimerStatusLabel(timer.mode, timer.remainingMs)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CtText("睡眠定时器", style = MochiTheme.textStyles.navTitle, color = cs.onSurface, modifier = Modifier.weight(1f))
            if (status != null) {
                ui.feice.mochi.effect.content.MochiBlurText(
                    text = status,
                    style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.primary,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        ui.feice.mochi.effect.content.MochiBlurText(
            text = when (timer.mode) {
                SleepTimerMode.OFF -> "到点自动暂停，不改播放队列"
                SleepTimerMode.END_OF_TRACK -> "播完当前曲目后暂停，不进下一首"
                else -> "剩余 ${formatSleepTimerRemaining(timer.remainingMs)} 后自动暂停"
            },
            style = MochiTheme.textStyles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
        PopoverDivider(Modifier.padding(vertical = 8.dp))
        SleepTimerMode.entries.forEachIndexed { index, mode ->
            if (index > 0) PopoverDivider()
            PopoverOptionRow(
                title = mode.label,
                description = mode.detail,
                selected = timer.mode == mode,
                onClick = { vm.setSleepTimer(mode) },
            )
        }
    }
}
