package com.cleartune.music.apple

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole

/**
 * Dialog shell backed by Mochi's [MochiDialog]: pop/settle scale, spring
 * settle, scrim, glass card, predictive back, the 48dp/14dp-inset capsule
 * button row (with slide-to-select) and the 24dp content padding all come from
 * the library. Callers pass the native [title], optional [message]/[icon],
 * native action roles and optional custom [content] instead of drawing their
 * own inset header and buttons inside the card.
 */
@Composable
internal fun AppleDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    message: String? = null,
    icon: (@Composable () -> Unit)? = null,
    actions: List<AppleDialogActionSpec> = emptyList(),
    dismissOnOutsideTap: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val mochiActions = remember(actions) {
        persistentListOf(
            *actions.map { spec ->
                MochiDialogAction(
                    label = spec.text,
                    role = when (spec.tone) {
                        AppleDialogActionTone.Primary -> MochiDialogActionRole.Primary
                        AppleDialogActionTone.Neutral -> MochiDialogActionRole.Default
                        AppleDialogActionTone.Cancel -> MochiDialogActionRole.Cancel
                        AppleDialogActionTone.Destructive -> MochiDialogActionRole.Destructive
                    },
                    onClick = spec.onClick,
                    holdToConfirm = spec.holdToConfirm,
                )
            }.toTypedArray(),
        )
    }
    MochiDialog(
        visible = true,
        onDismissRequest = onDismiss,
        title = title,
        actions = mochiActions,
        modifier = modifier,
        message = message,
        icon = icon,
        dismissOnOutsideTap = dismissOnOutsideTap,
        content = content,
    )
}

internal enum class AppleDialogActionTone { Primary, Neutral, Cancel, Destructive }

/** A dialog action mirrored one-to-one onto Mochi's native [MochiDialogAction]. */
internal class AppleDialogActionSpec(
    val text: String,
    val onClick: () -> Unit = {},
    val tone: AppleDialogActionTone = AppleDialogActionTone.Neutral,
    val holdToConfirm: Boolean = false,
)
