package com.cleartune.music.apple

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cleartune.music.designsystem.GlassFinish
import com.cleartune.music.designsystem.liquidGlassSurface
import kotlinx.coroutines.launch

/** Horizontal inset shared by every scroll-to-top overlay so it lines up with the 16dp page margins. */
internal val ScrollToTopEndInset = 16.dp

/** Gap above the floating dock / mini player for the scroll-to-top control. */
internal val ScrollToTopChromeGap = 12.dp

/**
 * True once the list has been scrolled far enough down that jumping back to
 * the top is useful: three whole rows passed, or a large single block (home
 * feed / rank grid / detail hero) scrolled by ~1200px.
 */
internal fun shouldShowScrollToTop(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int): Boolean =
    firstVisibleItemIndex >= 3 || firstVisibleItemScrollOffset >= 1200

/** Extra bottom clearance reserved for the floating Dock / mini player. */
@Composable
internal fun scrollToTopChromeInset(): androidx.compose.ui.unit.Dp {
    val glassInset = LocalGlassBottomInset.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return maxOf(glassInset, navInset)
}

/**
 * Floating "back to top" control for long song / playlist lists. Appears after
 * [shouldShowScrollToTop] and animates the owning [listState] back to item 0.
 *
 * Styled as a small frosted glass disc (same rim/shadow material family as the
 * floating dock, static when no live backdrop is available) with the
 * "arrow-up-to-line" glyph so it reads as "jump to the top" rather than a plain
 * page-up arrow.
 */
@Composable
internal fun ScrollToTopOverlay(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val scope = rememberCoroutineScope()
    val visible by remember(listState) {
        derivedStateOf {
            shouldShowScrollToTop(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
            )
        }
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn() + scaleIn(initialScale = 0.86f),
        exit = fadeOut() + scaleOut(targetScale = 0.86f),
    ) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.92f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
            label = "scrollToTopPress",
        )
        Box(
            modifier = Modifier
                .size(MIN_TOUCH_TARGET)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "回到顶部",
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                )
                .semantics { contentDescription = "回到顶部" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .liquidGlassSurface(
                        palette = colors.toGlassPalette(),
                        backdrop = null,
                        shape = CircleShape,
                        finish = GlassFinish.STATIC,
                        tint = Color.Transparent,
                        elevation = 10.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CtIcon(
                    name = "arrow-up-to-line",
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
