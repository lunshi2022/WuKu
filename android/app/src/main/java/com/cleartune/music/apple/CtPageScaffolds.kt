package com.cleartune.music.apple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import ui.feice.mochi.basic.MochiRefreshIndicator
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.mochiRefreshHold
import ui.feice.mochi.basic.rememberMochiRefreshState
import ui.feice.mochi.effect.content.mochiBlurReveal
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBarBackdrop
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur
import ui.feice.mochi.effect.overscroll.MochiScrollDefaults
import ui.feice.mochi.effect.overscroll.rememberMochiOverscrollEffect
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import ui.feice.mochi.list.LocalMochiListItemSpacing
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.withMochiItemAnimation
import ui.feice.mochi.navigation.MochiScrollEdgeDefaults
import ui.feice.mochi.navigation.MochiTabScaffoldDefaults
import ui.feice.mochi.navigation.MochiTitleBar
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme

/**
 * WuKu's page chrome on top of Mochi's public building blocks.
 *
 * Mochi's stock scaffolds paint `background` across the whole page, which is
 * right for an opaque grouped background but would hide WuKu's living
 * warm FluidBackdrop. Here the page stays transparent over that wash while the
 * title chrome uses the same Mochi pieces a custom Mochi list page uses:
 * `MochiTitleBar` with a real warm bar colour, `rememberMochiBarBackdrop`
 * recording the list underneath, Mochi's scroll-edge blur and fade, pull to
 * refresh, overscroll bounce, scroll indicator and item animations.
 *
 * The bar colour is the top of the same warm fluid wash, so the frosted /
 * solid scroll-edge tint and the bar glass buttons sample the backdrop the
 * user actually sees instead of a transparent layer (which previously made
 * the bar fade disappear and the round bar buttons fall back to grey).
 */
@Composable
internal fun rememberCtBarBackground(): Color = LocalAppleColors.current.washTop

/** Same 0 → 8dp edge fade Mochi's title scaffolds use. */
@Composable
internal fun rememberCtScrollEdgeProgress(listState: LazyListState): () -> Float =
    MochiScrollEdgeDefaults.progress(listState, 8.dp)

internal fun ctSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x <= edge0) 0f else 1f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun CtPageShell(
    listState: LazyListState,
    barColor: Color,
    edgeProgress: () -> Float,
    title: String,
    subtitle: String?,
    titleProgress: () -> Float,
    navigationIcon: (@Composable () -> Unit)?,
    actions: (@Composable RowScope.() -> Unit)?,
    onRefresh: (suspend () -> Unit)?,
    contentTop: Dp,
    contentSpacing: Dp,
    modifier: Modifier,
    content: LazyListScope.() -> Unit,
) {
    val backdrop = rememberMochiBarBackdrop(barColor)
    val overscroll = rememberMochiOverscrollEffect()
    val refresh = rememberMochiRefreshState(overscroll, listState, onRefresh = onRefresh)
    val fling = MochiScrollDefaults.flingBehavior()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barBottom = statusTop + MochiTitleBarDefaults.Height
    val bottom = MochiTabScaffoldDefaults.contentBottomPadding()
    CompositionLocalProvider(LocalMochiListItemSpacing provides contentSpacing) {
        Box(modifier.fillMaxSize().imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .mochiBackdropSource(backdrop)
                    .mochiScrollEdgeBlur(top = barBottom, alpha = edgeProgress)
                    .mochiRefreshHold(refresh)
                    .mochiScrollIndicator(
                        state = listState,
                        insets = PaddingValues(top = barBottom, bottom = bottom),
                        overscroll = overscroll,
                    ),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = contentTop,
                    end = 16.dp,
                    bottom = (bottom - contentSpacing).coerceAtLeast(0.dp),
                ),
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
                flingBehavior = fling,
                overscrollEffect = overscroll,
            ) {
                withMochiItemAnimation().content()
            }
            if (onRefresh != null) {
                MochiRefreshIndicator(
                    refresh,
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = MochiTitleBarDefaults.Height),
                )
            }
            // The title bar floats over the scrolling list without its own
            // pointer input, so taps/drags on the bar's empty area used to fall
            // through to whatever card or row had scrolled underneath. A
            // transparent shield matching the bar footprint consumes those
            // touches; the bar's own buttons sit above it and stay clickable.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(barBottom)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    },
            )
            MochiTitleBar(
                title = title,
                subtitle = subtitle,
                navigationIcon = navigationIcon,
                actions = actions,
                background = barColor,
                titleProgress = titleProgress,
                backgroundProgress = edgeProgress,
                backdrop = backdrop,
            )
            ScrollToTopOverlay(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = ScrollToTopEndInset,
                        bottom = scrollToTopChromeInset() + ScrollToTopChromeGap,
                    ),
            )
        }
    }
}

/**
 * Compact title page (detail pages, collected playlists, official ranking):
 * Mochi's compact scaffold geometry — status bar + 50dp bar + 12dp above the
 * first item, 16dp side insets, 28dp section spacing — over the live wash.
 */
@Composable
internal fun CtCompactPageScaffold(
    title: String,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    contentSpacing: Dp = MochiListDefaults.SectionSpacing,
    // Optional scroll-driven title reveal (read in the draw phase); null keeps
    // the historical always-visible bar title for existing compact pages.
    titleProgress: (() -> Float)? = null,
    content: LazyListScope.() -> Unit,
) {
    val barColor = rememberCtBarBackground()
    val edgeProgress = rememberCtScrollEdgeProgress(listState)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    CtPageShell(
        listState = listState,
        barColor = barColor,
        edgeProgress = edgeProgress,
        title = title,
        subtitle = subtitle,
        titleProgress = titleProgress ?: { 1f },
        navigationIcon = navigationIcon,
        actions = actions,
        onRefresh = onRefresh,
        contentTop = statusTop + MochiTitleBarDefaults.Height + 12.dp,
        contentSpacing = contentSpacing,
        modifier = modifier,
        content = content,
    )
}

/**
 * Large title page (home, charts, library): Mochi's large title header rolls
 * away with the list; the bar title fades in at the same 0.5 → 1 title-height
 * range Mochi uses, and the large title blurs/fades out at 0.3 → 1.
 */
@Composable
internal fun CtLargeTitlePageScaffold(
    title: String,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    contentSpacing: Dp = MochiListDefaults.SectionSpacing,
    content: LazyListScope.() -> Unit,
) {
    val barColor = rememberCtBarBackground()
    val edgeProgress = rememberCtScrollEdgeProgress(listState)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barBottom = statusTop + MochiTitleBarDefaults.Height
    val largeTitle = !MochiDefaults.isCompactHeight()
    var titleHeightPx by remember { mutableIntStateOf(0) }
    val scroll: () -> Float = remember(listState) {
        {
            if (listState.firstVisibleItemIndex > 0) Float.MAX_VALUE / 4f
            else listState.firstVisibleItemScrollOffset.toFloat()
        }
    }
    val titleVisible: () -> Float = remember(listState) {
        {
            val t = titleHeightPx.toFloat()
            if (t <= 0f) 1f else 1f - ctSmoothstep(t * 0.3f, t, scroll())
        }
    }
    val titleProgress: () -> Float = remember(listState, largeTitle) {
        {
            if (!largeTitle) {
                1f
            } else {
                val t = titleHeightPx.toFloat()
                if (t <= 0f) 0f else ctSmoothstep(t * 0.5f, t, scroll())
            }
        }
    }
    CtPageShell(
        listState = listState,
        barColor = barColor,
        edgeProgress = edgeProgress,
        title = title,
        subtitle = null,
        titleProgress = titleProgress,
        navigationIcon = navigationIcon,
        actions = actions,
        onRefresh = onRefresh,
        contentTop = if (largeTitle) barBottom else barBottom + 12.dp,
        contentSpacing = contentSpacing,
        modifier = modifier,
    ) {
        if (largeTitle) {
            item(key = "ct_large_title", contentType = "ct_large_title") {
                val style = MochiTheme.textStyles.largeTitle
                val layoutDirection = LocalLayoutDirection.current
                Text(
                    title,
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    minFontScale = 0.7f,
                    modifier = Modifier
                        .onSizeChanged { titleHeightPx = it.height }
                        .mochiBlurReveal(visible = titleVisible, blur = 4.dp)
                        .graphicsLayerOpticalLeading(style.fontSize, layoutDirection),
                )
            }
        }
        content()
    }
}

/** Same optical left offset Mochi applies to its large title. */
private fun Modifier.graphicsLayerOpticalLeading(
    fontSize: TextUnit,
    layoutDirection: LayoutDirection,
): Modifier = this.then(
    Modifier.graphicsLayer {
        if (fontSize.isSpecified) {
            val shift = fontSize.toPx() * 0.04f
            translationX = if (layoutDirection == LayoutDirection.Rtl) shift else -shift
        }
    },
)
