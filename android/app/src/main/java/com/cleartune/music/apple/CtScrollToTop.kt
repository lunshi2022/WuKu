package com.cleartune.music.apple

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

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
        GlassCircleButton(
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            size = MIN_TOUCH_TARGET,
            primary = true,
            pressedScale = 0.9f,
        ) {
            CtIcon(
                name = "arrow-up",
                contentDescription = "回到顶部",
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
