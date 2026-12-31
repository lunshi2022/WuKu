package com.cleartune.music.apple

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.designsystem.CtMotion
import com.cleartune.music.designsystem.CtMotionTier
import com.cleartune.music.designsystem.CtShapes
import com.cleartune.music.designsystem.LocalCtMotionEnabled
import kotlin.math.roundToInt

/**
 * Capsule search field with Mochi-style orchestration:
 *
 * - Focusing grows a reserved cancel button with a clipped width spring
 *   ([CtMotion.Control]); its opacity is animated separately with a short fade
 *   and its scale follows the width progress (0.6 → 1.0). It stays mounted
 *   until both the width and the fade have fully collapsed.
 * - The clear disc keeps a fixed slot at the end of the capsule and animates
 *   only scale/opacity in place ([CtMotion.Pop] in, [CtMotion.Settle] out), so
 *   text and placeholder never jump sideways when the first character arrives.
 * - The placeholder cross-fades by alpha alone (180ms in, 90ms out) and stays
 *   mounted while fading out.
 * - Pressing anywhere on the capsule emits a press interaction; if the finger
 *   is released inside the capsule the field requests focus even when the tap
 *   landed on the icon or padding rather than the text baseline.
 * - Reduced motion snaps every state instead of animating.
 */
@Composable
internal fun CtSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    placeholder: String = "搜索歌曲、艺人、专辑",
    height: Dp = 48.dp,
) {
    ui.feice.mochi.basic.MochiSearchBar(
        query = value,
        onQueryChange = { next -> if (next.isEmpty() && value.isNotEmpty()) onClear() else onValueChange(next) },
        modifier = modifier,
        placeholder = placeholder,
        onSearch = { onSearch() },
        onCancel = onCancel,
        height = height,
    )
}
