package com.cleartune.music.apple

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle

/**
 * Action controls now delegate to Mochi's [MochiButton] (Filled for primary,
 * Tonal for secondary): liquid press squash/grow, tap haptic, glow and the
 * theme-driven warm colours all come from the library instead of a local copy.
 * The wrapper keeps WuKu's call signatures so every screen shares the
 * same button implementation.
 */
@Composable
internal fun GlassButtonSurface(
    shape: Shape,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    elevation: Dp = 9.dp,
    contentAlignment: Alignment = Alignment.Center,
    interactionSource: MutableInteractionSource? = null,
    handleClick: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAppleColors.current
    // Primary orbs stay accent-tinted glass (accent glyph on a soft accent
    // container) rather than Mochi's solid Filled fill: callers draw accent-
    // coloured glyphs inside circular buttons, which would vanish on a solid
    // accent disc.
    val base = MochiButtonDefaults.colors(MochiButtonStyle.Tonal)
    val tinted = if (primary) base.copy(container = base.container, content = colors.accent) else base
    MochiButton(
        onClick = { if (handleClick) onClick() },
        modifier = modifier,
        enabled = enabled,
        style = MochiButtonStyle.Tonal,
        colors = tinted,
        cornerRadius = 100.dp,
        contentPadding = PaddingValues(0.dp),
        minHeight = 0.dp,
    ) {
        Box(Modifier.weight(1f), contentAlignment = contentAlignment, content = content)
    }
}

/** Circular action used for play orbs and round icon buttons (Mochi Filled/Tonal circle). */
@Composable
internal fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    primary: Boolean = true,
    enabled: Boolean = true,
    pressedScale: Float = 0.92f,
    elevation: Dp = 9.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    if (size >= MIN_TOUCH_TARGET) {
        GlassButtonSurface(
            shape = androidx.compose.foundation.shape.CircleShape,
            primary = primary,
            onClick = onClick,
            modifier = modifier.size(size),
            enabled = enabled,
            pressedScale = pressedScale,
            elevation = elevation,
            content = content,
        )
        return
    }
    // Small visual dot: keep the circle compact but give the whole 44dp slot the tap target.
    // The inner MochiButton owns the visible 34dp circle, so it must run the
    // real onClick: an empty handler there swallowed every tap on the glyph
    // itself and only the narrow ring outside it reached the outer Box.
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(MIN_TOUCH_TARGET)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassButtonSurface(
            shape = androidx.compose.foundation.shape.CircleShape,
            primary = primary,
            onClick = onClick,
            modifier = Modifier.size(size),
            enabled = enabled,
            pressedScale = pressedScale,
            elevation = elevation,
            interactionSource = interaction,
            handleClick = true,
            content = content,
        )
    }
}

internal val MIN_TOUCH_TARGET = 44.dp

/** Capsule action with a label and optional leading icon, built on [MochiButton]. */
@Composable
internal fun GlassPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    horizontalPadding: Dp = 18.dp,
    leadingIcon: String? = null,
    leadingIconStyle: ui.feice.mochi.icons.MochiIconStyle = ui.feice.mochi.icons.MochiIconStyle.Outline,
    leadingIconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconSize: Dp = 20.dp,
    iconTint: Color? = null,
    textColor: Color? = null,
    textStyle: TextStyle = AppleType.button,
    accessibilityLabel: String? = null,
    pressedScale: Float = 0.95f,
    elevation: Dp = 9.dp,
    loading: Boolean = false,
) {
    val colors = LocalAppleColors.current
    val style = if (primary) MochiButtonStyle.Filled else MochiButtonStyle.Tonal
    val base = MochiButtonDefaults.colors(style)
    val ink = textColor ?: if (primary) colors.onAccent else colors.textPrimary
    val tinted = base.copy(
        container = if (primary) colors.accent else base.container,
        content = ink,
    )
    val resolvedIconTint = iconTint ?: ink
    val buttonModifier = if (accessibilityLabel != null) {
        modifier.semantics { contentDescription = accessibilityLabel }
    } else {
        modifier
    }
    MochiButton(
        onClick = onClick,
        modifier = buttonModifier,
        enabled = enabled && !loading,
        style = style,
        colors = tinted,
        cornerRadius = 100.dp,
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        minHeight = height,
    ) {
        if (leadingIconVector != null) {
            // Morph icon stays mounted under the loading spinner so a state
            // change on the same slot (heart outline↔filled, follow outline↔
            // filled) still plays the magic-replace morph once it clears.
            Box(modifier = Modifier.size(iconSize), contentAlignment = Alignment.Center) {
                ui.feice.mochi.effect.content.MochiMorphIcon(
                    icon = leadingIconVector,
                    tint = resolvedIconTint,
                    size = iconSize,
                    modifier = Modifier.graphicsLayer { alpha = if (loading) 0f else 1f },
                )
                if (loading) {
                    ui.feice.mochi.basic.MochiActivityIndicator(
                        color = resolvedIconTint,
                        size = iconSize,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        } else if (loading) {
            ui.feice.mochi.basic.MochiActivityIndicator(
                color = resolvedIconTint,
                size = iconSize,
                modifier = Modifier.size(iconSize),
            )
        } else if (leadingIcon != null) {
            // MochiButton content row inserts its own 8dp horizontal spacing between
            // the icon and label. Keep exactly one gap owned by the library.
            CtIcon(
                name = leadingIcon,
                contentDescription = null,
                tint = resolvedIconTint,
                modifier = Modifier.size(iconSize),
                style = leadingIconStyle,
            )
        }
        CtText(
            label,
            style = textStyle,
            color = ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}
