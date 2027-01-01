package com.cleartune.music.apple

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.cleartune.music.designsystem.GlassFinish
import com.cleartune.music.designsystem.GlassPalette
import com.cleartune.music.designsystem.liquidBodyTint
import com.cleartune.music.designsystem.liquidGlassSurface
import com.kyant.backdrop.Backdrop
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.collections.immutable.toPersistentList
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/*
 * WuKu's liquid chrome: a floating capsule mini player and a draggable
 * glass dock. The interaction ideas (capsule optics, press deformation and a
 * highlight that follows a horizontal scrub) are learned from QsMusic and the
 * public AndroidLiquidGlass/Backdrop catalogs; this implementation is written
 * for WuKu's own AppleUiState/AppleViewModel and AppleColors.
 */

private val MiniCapsuleHeight = 64.dp
private val MiniCoverSize = 44.dp
private val GlassButtonZone = 104.dp
private val MiniOuterHorizontalPadding = 14.dp
private val MiniOuterVerticalPadding = 6.dp
private val DockGlassHeight = 68.dp
private val DockHorizontalInset = 16.dp
private val DockTopFootprint = 3.dp
private val DockBottomFootprint = 9.dp
private val CompactChromeHeight = 56.dp
private val CompactControlSize = 56.dp
private val CompactMiniGap = 6.dp

/**
 * The mini player stays visually quiet at rest. A horizontal scrub switches
 * tracks, while a held press (only with motion enabled) lets the capsule pull
 * toward the finger and spring back. Cover/title geometry hooks are unchanged
 * so PlayerHeroLayer can still morph between this capsule and the full page.
 */
@Composable
internal fun LiquidMiniPlayer(
    state: AppleUiState,
    vm: AppleViewModel,
    backdrop: Backdrop?,
    finish: GlassFinish,
    geometry: PlayerHeroGeometry,
    motionEnabled: Boolean,
    collapse: () -> Float = { 0f },
) {
    val playback = state.playback
    val song = playback.currentSong ?: return
    val colors = LocalAppleColors.current
    val glassPalette = colors.toGlassPalette()
    val capsuleShape = RoundedCornerShape(50)
    val capsule = Modifier.liquidGlassSurface(
        palette = glassPalette,
        backdrop = backdrop,
        shape = capsuleShape,
        finish = finish,
        // Same body tint as the dock/search glass so every floating surface
        // reads as one material (the old denser mini veil made it look milky).
        tint = liquidBodyTint(glassPalette, finish),
        elevation = 18.dp,
    )
    val duration = maxOf(playback.durationMs, song.durationMs)
    val progress = if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val heroOwnsIdentity = geometry.miniCover != null && geometry.miniTitle != null

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val deformX = remember { Animatable(0f) }
    val deformY = remember { Animatable(0f) }
    val deformScale = remember { Animatable(1f) }
    val swipeX = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }

    val latestOpen by rememberUpdatedState(vm::openPlayer)
    val latestNext by rememberUpdatedState(vm::next)
    val latestPrevious by rememberUpdatedState(vm::previous)
    val latestCanNext by rememberUpdatedState(
        playback.currentIndex in 0 until playback.queue.lastIndex || playback.repeatMode != 0,
    )

    val gesture = Modifier.pointerInput(song.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Play/pause and next live in the right-hand action zone and keep
            // their own click handling. Only the artwork/title area is a scrub zone.
            if (down.position.x >= size.width - GlassButtonZone.toPx()) return@awaitEachGesture

            var mode = 0 // 0 pending tap, 1 horizontal scrub, 2 held deformation, -1 vertical cancel
            var totalDx = 0f
            var totalDy = 0f
            val slop = viewConfiguration.touchSlop

            val holdJob = if (motionEnabled) {
                scope.launch {
                    delay(520L)
                    if (mode == 0) {
                        mode = 2
                        held = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        deformScale.animateTo(1.035f, spring(dampingRatio = 0.62f, stiffness = 360f))
                    }
                }
            } else null

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dx = change.position.x - change.previousPosition.x
                val dy = change.position.y - change.previousPosition.y
                totalDx += dx
                totalDy += dy
                if (mode == 0 && (abs(totalDx) > slop || abs(totalDy) > slop)) {
                    holdJob?.cancel()
                    mode = if (abs(totalDx) > abs(totalDy) * 1.15f) 1 else -1
                }
                when (mode) {
                    1 -> {
                        change.consume()
                        val bounded = totalDx.coerceIn(-size.width * 0.30f, size.width * 0.30f)
                        scope.launch { swipeX.snapTo(bounded) }
                    }
                    2 -> {
                        change.consume()
                        val maxDeform = 7.dp.toPx()
                        val nx = tanh(totalDx / 92f) * maxDeform
                        val ny = tanh(totalDy / 92f) * maxDeform
                        scope.launch {
                            deformX.snapTo(nx)
                            deformY.snapTo(ny)
                        }
                    }
                }
            }
            holdJob?.cancel()

            when (mode) {
                0 -> latestOpen()
                1 -> {
                    val threshold = 54.dp.toPx()
                    if (totalDx < -threshold && latestCanNext) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestNext()
                    } else if (totalDx > threshold) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestPrevious()
                    }
                    if (motionEnabled) {
                        scope.launch { swipeX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) }
                    } else {
                        scope.launch { swipeX.snapTo(0f) }
                    }
                }
                2 -> {
                    held = false
                    if (motionEnabled) {
                        scope.launch { deformX.animateTo(0f, spring(dampingRatio = 0.56f, stiffness = 320f)) }
                        scope.launch { deformY.animateTo(0f, spring(dampingRatio = 0.56f, stiffness = 320f)) }
                        scope.launch { deformScale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 340f)) }
                    } else {
                        scope.launch {
                            deformX.snapTo(0f)
                            deformY.snapTo(0f)
                            deformScale.snapTo(1f)
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    // The parent owns how wide the capsule is; this layout only interpolates
    // its own height and side breathing room. At rest (collapse = 0) it is the
    // original 14dp / 6dp inset capsule, and in the compact row it drops those
    // margins entirely so the cover, title and controls fit a 56dp pill.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val t = collapse().coerceIn(0f, 1f)
                val innerHeight = lerp(MiniCapsuleHeight, CompactChromeHeight, t).roundToPx()
                val vPad = lerp(MiniOuterVerticalPadding, 0.dp, t).roundToPx()
                val hPad = lerp(MiniOuterHorizontalPadding, 0.dp, t).roundToPx()
                val width = constraints.maxWidth
                val childWidth = (width - hPad * 2).coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(childWidth, innerHeight))
                layout(width, innerHeight + vPad * 2) {
                    placeable.place(hPad, vPad)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val sway = deformX.value
                    val lift = deformY.value
                    translationX = sway + swipeX.value * 0.14f
                    translationY = lift
                    val sx = deformScale.value * (1f + abs(sway) * 0.0018f).coerceAtMost(1.032f)
                    val sy = deformScale.value * (1f + abs(lift) * 0.0020f).coerceAtMost(1.036f)
                    scaleX = sx
                    scaleY = sy
                }
                .then(capsule)
                .semantics {
                    role = Role.Button
                    onClick(label = "打开播放页") {
                        latestOpen()
                        true
                    }
                }
                .then(gesture),
        ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (heroOwnsIdentity) {
                // PlayerHeroLayer paints the live cover at this measured slot.
                Box(Modifier.size(MiniCoverSize).onGloballyPositioned { geometry.miniCover = it.boundsInRoot() })
            } else {
                AppleArt(
                    song.coverUrl,
                    Modifier.size(MiniCoverSize).onGloballyPositioned { geometry.miniCover = it.boundsInRoot() },
                    cornerRadius = 13.dp,
                    key = song.id.ifBlank { song.title },
                    contentDescription = song.title,
                    cacheSize = MiniCoverSize,
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                if (heroOwnsIdentity) {
                    HeroTitlePlaceholder(
                        text = song.title,
                        style = AppleType.songTitle.copy(fontSize = 15.sp),
                        onBounds = { geometry.miniTitle = it },
                    )
                } else {
                    ui.feice.mochi.effect.content.MochiBlurText(
                        text = song.title,
                        style = AppleType.songTitle.copy(fontSize = 15.sp),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.onGloballyPositioned { geometry.miniTitle = it.boundsInRoot() },
                        contentAlignment = Alignment.CenterStart,
                    )
                }
                Spacer(Modifier.height(1.dp))
                ui.feice.mochi.effect.content.MochiBlurText(
                    text = song.artist,
                    style = AppleType.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = lerp(colors.textSecondary, colors.textPrimary, 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    contentAlignment = Alignment.CenterStart,
                )
            }
            MiniPlayPauseButton(playback, vm)
            TactileGlassIcon(
                iconName = "skip-forward",
                description = "下一首",
                tint = colors.textPrimary,
                onClick = vm::next,
                iconSize = 25.dp,
            )
        }

        Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 34.dp, vertical = 5.dp)
                .fillMaxWidth().height(2.dp).clip(CircleShape)
                .background(colors.textPrimary.copy(alpha = 0.11f)),
        ) {
            if (progress > 0f) {
                Box(Modifier.fillMaxWidth(progress).height(2.dp).clip(CircleShape).background(colors.accent))
            }
        }
        if (playback.error != null) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 8.dp).size(5.dp)
                    .clip(CircleShape).background(colors.warningText),
            )
        }
        }
    }
}

/**
 * Mini-player transport key: same magic-replace play↔pause morph as the full
 * player ([MochiMorphIcon]), kept composed while buffering paints the spinner
 * on top so resuming still morphs play→pause instead of popping. No press
 * grow / spring-back on the glyph.
 */
@Composable
private fun MiniPlayPauseButton(playback: PlaybackUi, vm: AppleViewModel) {
    val colors = LocalAppleColors.current
    val isPlaying = playback.isPlaying
    val buffering = playback.isBuffering && playback.error == null
    var spinnerLatched by remember { mutableStateOf(buffering) }
    LaunchedEffect(buffering, isPlaying, playback.error != null) {
        when {
            buffering -> spinnerLatched = true
            isPlaying || playback.error != null -> spinnerLatched = false
            spinnerLatched -> {
                delay(160)
                spinnerLatched = false
            }
        }
    }
    val spinnerVisible = (buffering || spinnerLatched) && !isPlaying && playback.error == null
    val playOffset by animateFloatAsState(
        targetValue = if (isPlaying) 0f else 1f,
        animationSpec = ui.feice.mochi.effect.content.MochiMorphIconDefaults.Spring,
        label = "miniPlayGlyphOffset",
    )
    val tint = colors.textPrimary
    val buttonColors = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Text).copy(
        container = Color.Transparent,
        content = tint,
        pressedContainer = tint.copy(alpha = 0.10f),
        glow = tint.copy(alpha = 0.12f),
    )
    val steadyPress = remember { ui.feice.mochi.basic.MochiButtonDefaults.behavior(pressScale = 1f, follow = 0.dp) }
    ui.feice.mochi.basic.MochiIconButton(
        onClick = vm::togglePlayPause,
        modifier = Modifier.semantics {
            contentDescription = when {
                buffering -> "正在缓冲"
                isPlaying -> "暂停"
                else -> "播放"
            }
        },
        style = ui.feice.mochi.basic.MochiButtonStyle.Text,
        colors = buttonColors,
        size = 42.dp,
        behavior = steadyPress,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ui.feice.mochi.effect.content.MochiMorphIcon(
                icon = rememberCtIcon(if (isPlaying) "pause" else "play", ui.feice.mochi.icons.MochiIconStyle.Filled),
                tint = tint,
                size = 27.dp,
                modifier = Modifier.graphicsLayer {
                    translationX = playOffset * 0.7.dp.toPx()
                    alpha = if (spinnerVisible) 0f else 1f
                },
            )
            if (spinnerVisible) {
                ui.feice.mochi.basic.MochiActivityIndicator(
                    color = colors.accent,
                    size = 19.dp,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/** Press feedback for icon-only controls: a small spring without a grey ripple. */
@Composable
private fun TactileGlassIcon(
    iconName: String,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    iconSize: androidx.compose.ui.unit.Dp,
) {
    val buttonColors = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Text).copy(
        container = Color.Transparent,
        content = tint,
        pressedContainer = tint.copy(alpha = 0.10f),
        glow = tint.copy(alpha = 0.12f),
    )
    ui.feice.mochi.basic.MochiIconButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
        style = ui.feice.mochi.basic.MochiButtonStyle.Text,
        colors = buttonColors,
        size = 42.dp,
    ) {
        CtIcon(
            name = iconName,
            contentDescription = null,
            tint = tint,
            style = ui.feice.mochi.icons.MochiIconStyle.Filled,
            modifier = Modifier.size(iconSize),
            size = iconSize,
        )
    }
}

/**
 * Floating glass chrome for the top-level tabs: the mini player and the dock
 * share one [BottomChromeCollapseState]. Expanded (progress 0) they are the
 * original stacked capsule and four-tab dock. Scrolling the page forward
 * folds the dock into a compact row: the main capsule withdraws to the left
 * edge carrying the last non-search tab glyph, the trailing search control
 * detaches on the right, and the same live mini player sinks between them.
 * Its glass, artwork, title, transport buttons and swipe/play gestures are
 * unchanged; only its width, height and position ride the shared spring.
 *
 * The measured height deliberately stays at the expanded footprint while
 * folded, so [LocalGlassBottomInset] never rewrites page padding mid-scroll.
 */
@Composable
internal fun LiquidFloatingChrome(
    state: AppleUiState,
    vm: AppleViewModel,
    geometry: PlayerHeroGeometry,
    motionEnabled: Boolean,
    collapseState: BottomChromeCollapseState,
    backdrop: Backdrop? = null,
    finish: GlassFinish = GlassFinish.STATIC,
) {
    val song = state.playback.currentSong
    val showDock = state.detailRoute == null && state.librarySubPage == null
    if (!showDock && song == null) return
    val colors = LocalAppleColors.current
    val density = LocalDensity.current
    val animationsOn = LocalSystemAnimationScale.current > 0f
    val collapse: () -> Float = remember(collapseState) { { collapseState.progress } }
    val expandedInteractive by remember(collapseState) {
        derivedStateOf { collapseState.progress < 0.5f }
    }
    val searchDetached by remember(collapseState) {
        derivedStateOf { collapseState.progress > 0.002f }
    }
    var originOrdinal by remember { mutableIntStateOf(AppleTab.LISTEN_NOW.ordinal) }
    LaunchedEffect(state.tab) {
        if (state.tab != AppleTab.SEARCH) originOrdinal = state.tab.ordinal
    }
    val originTab = AppleTab.entries[originOrdinal]

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockExtent = DockTopFootprint + DockGlassHeight + DockBottomFootprint
    val miniExtent = MiniCapsuleHeight + MiniOuterVerticalPadding * 2
    val expandedHeight = when {
        showDock && song != null -> navInset + dockExtent + miniExtent
        showDock -> navInset + dockExtent
        else -> miniExtent
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(expandedHeight)) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val dockBottomPx = with(density) {
            if (showDock) (expandedHeight - navInset - DockBottomFootprint).toPx() else 0f
        }
        if (showDock) {
            val expandedGlassWidthPx = with(density) {
                (maxWidth - DockHorizontalInset * 2).toPx()
            }.coerceAtLeast(1f)
            val expandedCellWidthPx = expandedGlassWidthPx / AppleTab.entries.size

            LiquidDockCapsule(
                state = state,
                vm = vm,
                backdrop = backdrop,
                finish = finish,
                expandedWidth = maxWidth - DockHorizontalInset * 2,
                collapse = collapse,
                compactGlyph = originTab,
                expandedInteractive = expandedInteractive,
                onExpandRequest = { collapseState.setCollapsed(false, animationsOn) },
                modifier = Modifier.layout { measurable, _ ->
                    val t = collapse().coerceIn(0f, 1f)
                    val width = chromeLerp(expandedGlassWidthPx, CompactControlSize.toPx(), t).roundToInt().coerceAtLeast(1)
                    val height = chromeLerp(DockGlassHeight.toPx(), CompactChromeHeight.toPx(), t).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) {
                        placeable.place(
                            DockHorizontalInset.toPx().roundToInt(),
                            (dockBottomPx - height).roundToInt(),
                        )
                    }
                },
            )

            if (searchDetached) {
                LiquidDetachedSearchControl(
                    selected = state.tab == AppleTab.SEARCH,
                    backdrop = backdrop,
                    finish = finish,
                    collapse = collapse,
                    interactive = !expandedInteractive,
                    onClick = {
                        collapseState.setCollapsed(false, animationsOn)
                        if (state.tab != AppleTab.SEARCH) vm.selectTab(AppleTab.SEARCH)
                    },
                    modifier = Modifier.layout { measurable, _ ->
                        val t = collapse().coerceIn(0f, 1f)
                        val width = chromeLerp(expandedCellWidthPx, CompactControlSize.toPx(), t).roundToInt().coerceAtLeast(1)
                        val height = chromeLerp(DockGlassHeight.toPx(), CompactChromeHeight.toPx(), t).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) {
                            placeable.place(
                                (fullWidthPx - DockHorizontalInset.toPx() - width).roundToInt(),
                                (dockBottomPx - height).roundToInt(),
                            )
                        }
                    },
                )
            }
        }

        if (song != null) {
            val compactReservePx = with(density) {
                (DockHorizontalInset * 2 + CompactControlSize * 2 + CompactMiniGap * 2).toPx()
            }
            val miniCollapse: () -> Float = remember(showDock, collapse) {
                { if (showDock) collapse().coerceIn(0f, 1f) else 0f }
            }
            Box(
                modifier = Modifier.layout { measurable, _ ->
                    val t = miniCollapse()
                    val width = chromeLerp(fullWidthPx, (fullWidthPx - compactReservePx).coerceAtLeast(1f), t).roundToInt()
                    val drop = if (showDock) (dockBottomPx - CompactChromeHeight.toPx()).coerceAtLeast(0f) * t else 0f
                    val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width))
                    layout(fullWidthPx.roundToInt(), placeable.height) {
                        placeable.place(((fullWidthPx - width) / 2f).roundToInt(), drop.roundToInt())
                    }
                },
            ) {
                LiquidMiniPlayer(state, vm, backdrop, finish, geometry, motionEnabled, collapse = miniCollapse)
            }
        }
    }
}

/**
 * WuKu's dock slot. The expanded face is the real Mochi [MochiTabBar]
 * (glass capsule, sliding indicator with jelly stretch, metaball drip,
 * press lens bubble, continuous scrub and selection colours come from the
 * library). 无酷 still owns the scroll-collapse choreography: the slot
 * shrinks from the expanded bar to a compact glyph and the Mochi bar
 * cross-fades out over the compact glass face.
 */
@Composable
private fun LiquidDockCapsule(
    state: AppleUiState,
    vm: AppleViewModel,
    backdrop: Backdrop?,
    finish: GlassFinish,
    expandedWidth: androidx.compose.ui.unit.Dp,
    collapse: () -> Float,
    compactGlyph: AppleTab,
    expandedInteractive: Boolean,
    onExpandRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val glassPalette = colors.toGlassPalette()
    val tabs = AppleTab.entries
    val selectedIndex = tabs.indexOf(state.tab).coerceAtLeast(0)
    val capsuleShape = RoundedCornerShape(50)
    val expandedAlpha = 1f - chromeSmoothStep(collapse(), 0.04f, 0.48f)
    val compactAlpha = chromeSmoothStep(collapse(), 0.30f, 0.78f)
    val tabVectors = tabs.map { tab -> rememberCtIcon(liquidDockIconName(tab)) }
    val items = remember(tabVectors) {
        tabs.mapIndexed { index, tab ->
            val vector = tabVectors[index]
            ui.feice.mochi.basic.MochiTabItem(label = tab.label, icon = vector, selectedIcon = vector)
        }.toPersistentList()
    }
    // MochiTabBar pads its capsule by 4dp on each side; match the 无酷 dock width exactly.
    val itemWidth = ((expandedWidth - 8.dp) / tabs.size).coerceAtLeast(1.dp)
    val tabBehavior = remember(itemWidth) {
        ui.feice.mochi.basic.MochiTabBarDefaults.behavior(
            height = DockGlassHeight,
            itemWidth = itemWidth,
            gel = 0.6f,
            fuseRadius = 18.dp,
            selectedLabelOnly = false,
            showLabels = true,
        )
    }
    val dockGlass = Modifier.liquidGlassSurface(
        palette = glassPalette,
        backdrop = backdrop,
        shape = capsuleShape,
        finish = finish,
        tint = liquidBodyTint(glassPalette, finish),
        elevation = 22.dp,
    )
    Box(modifier = modifier.then(dockGlass).clip(capsuleShape)) {
        // Expanded face: the MochiTabBar keeps its full expanded width while the
        // slot shrinks, so folding clips it like the strip did before. The bar
        // paints only its tabs and Mochi selected indicator over WuKu's
        // Backdrop glass (transparent container/shadow; material = null).
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .requiredWidth(expandedWidth)
                    .height(DockGlassHeight)
                    .graphicsLayer { alpha = expandedAlpha }
                    .then(if (expandedInteractive) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                ui.feice.mochi.basic.MochiTabBar(
                    selectedIndex = selectedIndex,
                    onSelect = { index -> vm.selectTab(tabs[index]) },
                    items = items,
                    enabled = expandedInteractive,
                    // The Dock capsule is WuKu's Backdrop glass, so the
                    // bar runs without a Mochi glass material. Mirror Mochi's
                    // glass tab bar indicator colour here: a translucent smoke
                    // tint that lets the glass and page show through, instead
                    // of the opaque solid-theme indicator pill.
                    colors = ui.feice.mochi.basic.MochiTabBarDefaults.colors(
                        container = Color.Transparent,
                        indicator = Color.Black.copy(alpha = if (colors.dark) 0.30f else 0.10f),
                        shadow = Color.Transparent,
                    ),
                    behavior = tabBehavior,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    material = null,
                    backdrop = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Compact face: one glyph, no label. The tint follows which side of
        // the split currently owns the selection.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = compactAlpha },
            contentAlignment = Alignment.Center,
        ) {
            CtIcon(
                name = liquidDockIconName(compactGlyph),
                contentDescription = null,
                tint = if (state.tab == compactGlyph) colors.accent else colors.textSecondary,
                modifier = Modifier.size(23.dp),
            )
        }

        if (!expandedInteractive) {
            // Compact left control is the way back to the full tab row.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(capsuleShape)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = onExpandRequest,
                    )
                    .semantics { contentDescription = "${compactGlyph.label}，展开导航栏" },
            )
        }
    }
}

/**
 * Search's cell, detached from the shrinking capsule. It remains right-edge
 * anchored and narrows from an expanded cell width to the compact circle.
 */
@Composable
private fun LiquidDetachedSearchControl(
    selected: Boolean,
    backdrop: Backdrop?,
    finish: GlassFinish,
    collapse: () -> Float,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val glassPalette = colors.toGlassPalette()
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .graphicsLayer { alpha = chromeSmoothStep(collapse(), 0.42f, 0.94f) }
            .then(
                Modifier.liquidGlassSurface(
                    palette = glassPalette,
                    backdrop = backdrop,
                    shape = shape,
                    finish = finish,
                    tint = liquidBodyTint(glassPalette, finish),
                    elevation = 16.dp,
                ),
            )
            .clip(shape)
            .background(if (selected) colors.accent.copy(alpha = 0.19f) else Color.Transparent)
            .then(
                if (interactive) {
                    Modifier
                        .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
                        .semantics {
                            this.selected = selected
                            contentDescription = "搜索"
                        }
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        CtIcon(
            name = "search",
            contentDescription = null,
            tint = if (selected) colors.accent else colors.textPrimary.copy(alpha = 0.90f),
            modifier = Modifier.size(23.dp),
        )
    }
}

/** Soft two-ended fade used by the dock's expanded and compact faces. */
internal fun chromeSmoothStep(value: Float, start: Float, end: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun chromeLerp(from: Float, to: Float, fraction: Float): Float = from + (to - from) * fraction

private fun liquidDockIconName(tab: AppleTab): String = when (tab) {
    AppleTab.LISTEN_NOW -> "house"
    AppleTab.BROWSE -> "layout-grid"
    AppleTab.LIBRARY -> "library"
    AppleTab.SEARCH -> "search"
}

internal fun AppleColors.toGlassPalette(): GlassPalette = GlassPalette(
    dark = dark,
    background = background,
    backgroundElevated = backgroundElevated,
    shadow = shadow,
    accent = accent,
)
