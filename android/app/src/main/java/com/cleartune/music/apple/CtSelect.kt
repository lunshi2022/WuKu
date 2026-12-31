package com.cleartune.music.apple

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class CtSelectionMarkStyle { Radio, Check, Checkbox }

/**
 * Whole-row selection control backed by Mochi's list row + radio/checkbox.
 * The row owns the selectable semantics.
 */
@Composable
internal fun CtSelectRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    tag: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    style: CtSelectionMarkStyle = CtSelectionMarkStyle.Radio,
    enabled: Boolean = true,
    busy: Boolean = false,
    compact: Boolean = false,
) {
    val isRadio = style == CtSelectionMarkStyle.Radio
    ui.feice.mochi.list.MochiListRow(
        title = title,
        modifier = modifier,
        onClick = if (enabled && !busy) onClick else null,
        subtitle = description,
        leading = leading,
        trailing = trailing ?: {
            if (isRadio) {
                ui.feice.mochi.basic.MochiRadioButton(selected = selected, onClick = null, enabled = enabled && !busy)
            } else {
                ui.feice.mochi.basic.MochiCheckbox(checked = selected, onCheckedChange = null, enabled = enabled && !busy)
            }
        },
        enabled = enabled,
        selected = selected,
        role = if (isRadio) Role.RadioButton else Role.Checkbox,
    )
}

@Composable
internal fun CtMenuRow(
    icon: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    destructive: Boolean = false,
    selected: Boolean? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    compact: Boolean = true,
) {
    val colors = LocalAppleColors.current
    ui.feice.mochi.list.MochiListRow(
        title = label,
        modifier = modifier,
        onClick = if (enabled && !loading) onClick else null,
        leading = {
            CtIcon(
                name = icon,
                contentDescription = null,
                tint = tint ?: if (destructive) colors.accent else colors.textPrimary,
                modifier = Modifier.size(if (compact) 20.dp else 22.dp),
            )
        },
        trailing = if (selected != null) {
            { ui.feice.mochi.basic.MochiSelectionCheck(selected = selected) }
        } else {
            null
        },
        loading = loading,
        enabled = enabled && !loading,
        destructive = destructive,
        selected = selected,
        role = Role.Button,
    )
}

/**
 * Selectable preview card (appearance modes, themes). Thin delegate over
 * Mochi's [ui.feice.mochi.basic.MochiSelectFrame].
 */
@Composable
internal fun CtSelectFrame(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    ui.feice.mochi.basic.MochiSelectFrame(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        cornerRadius = cornerRadius,
    ) {
        Box(content = content)
    }
}

/**
 * Selection chip delegate over Mochi's [ui.feice.mochi.basic.MochiChip]; `removable`
 * maps to [ui.feice.mochi.basic.MochiRemovableChip] (whole-chip tap removes, trailing ✕ hint).
 */
@Composable
internal fun CtChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    removable: Boolean = false,
    leadingIcon: String? = null,
    trailingIcon: String? = null,
    enabled: Boolean = true,
    showCheck: Boolean = false,
) {
    if (removable) {
        ui.feice.mochi.basic.MochiRemovableChip(
            label = label,
            onRemove = onClick,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }
    ui.feice.mochi.basic.MochiChip(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        showCheck = showCheck,
        leadingIcon = leadingIcon?.let { icon -> { CtIcon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) } },
    )
}
