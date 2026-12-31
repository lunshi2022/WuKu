package com.cleartune.music.apple

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.designsystem.rememberCtHaptics
import kotlinx.coroutines.launch

/**
 * Left-swipe row with a single destructive capsule action.
 *
 * The row never invents its own optimistic state: [onAction] is invoked only
 * after a full swipe (or an explicit tap on the revealed capsule), and the
 * caller's data change drives whether the row actually disappears. A partial
 * drag springs back; a short swipe stops at the revealed action width.
 *
 * TalkBack users get the same action through [CustomAccessibilityAction], so
 * the gesture is never the only way to reach it.
 */
@Composable
internal fun CtSwipeRow(
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = "移除",
    actionIcon: String = "trash",
    actionColor: Color? = null,
    dividerInset: androidx.compose.ui.unit.Dp = 16.dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    val colors = LocalAppleColors.current
    ui.feice.mochi.list.MochiSwipeRow(
        actions = listOf(
            ui.feice.mochi.list.MochiSwipeAction(
                label = actionLabel,
                color = actionColor ?: colors.favorite,
                onClick = onAction,
                contentColor = Color.White,
                icon = { tint ->
                    CtIcon(actionIcon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                },
            ),
        ),
        modifier = modifier,
        dividerInset = dividerInset,
        content = content,
    )
}
