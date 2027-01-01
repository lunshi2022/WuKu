package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import com.cleartune.music.designsystem.rememberCtHaptics
import com.cleartune.music.designsystem.ctSymbolEffect
import com.cleartune.music.designsystem.ctBounce
import com.cleartune.music.designsystem.CtSymbolEffect
import com.cleartune.music.designsystem.CtBlurCrossfade
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.semantics
import ui.feice.mochi.basic.MochiButtonColors
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiPopoverBox
import ui.feice.mochi.effect.content.MochiMorphIcon
import ui.feice.mochi.effect.content.MochiMorphIconDefaults
import ui.feice.mochi.effect.symbol.MochiSymbolEffect
import ui.feice.mochi.effect.symbol.mochiSymbolEffect
import ui.feice.mochi.icons.MochiIconStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.data.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun qualityBadgeLabel(
    actualQuality: String?,
    pending: PlaybackQuality?,
    requested: PlaybackQuality,
): String = when {
    pending != null -> "切换中…"
    actualQuality != null && actualQuality == requested.label -> "$actualQuality · 默认"
    actualQuality != null -> actualQuality
    else -> "${requested.label} · 默认"
}

/** Row state for the quality popover: the tier being verified is busy, others stay quiet. */
internal data class QualityRowState(
    val selected: Boolean,
    val busy: Boolean,
    val tag: String?,
)

internal fun qualityRowState(
    quality: PlaybackQuality,
    defaultQuality: PlaybackQuality,
    pending: PlaybackQuality?,
    actualQuality: String?,
): QualityRowState {
    val busy = pending == quality
    return QualityRowState(
        selected = if (pending != null) busy else defaultQuality == quality,
        busy = busy,
        tag = if (actualQuality == quality.label) "正在播放" else null,
    )
}

internal fun qualityPlayingMatchesDefault(
    actualQuality: String?,
    defaultQuality: PlaybackQuality,
): Boolean = actualQuality != null && actualQuality == defaultQuality.label

private val MeloXControlsHeight = 279.dp
/** Compact landscape console: 44+8+56+8+44+44 = 204dp of controls + 2dp slack. */
private val MeloXCompactControlsHeight = 206.dp
private val MeloXWhite = MeloXStage.white
private val MeloXInk = MeloXStage.ink

/**
 * WuKu's MeloX/AppleMusic-shell playback pages.
 *
 * Artwork page: cover-derived fluid room (the home page's dynamic backdrop in
 * its dark cover-hue variant), generous top breathing room,
 * a single rounded cover that springs between 1.0 / 0.74 scale with playback,
 * a unified 20sp title block and a three-line kinetic lyric ticker. Lyrics
 * page: the same living background, a compact 72dp cover/header, and a deep
 * blurred lyric field. Page switching has no dedicated button: tapping the
 * artwork or the three-line ticker opens lyrics, and tapping the compact
 * thumbnail/title header (or system Back) returns to the song stage. One
 * 279dp white control shelf (progress + quality, raw transport, system
 * volume rail, three glass utility keys: comments, queue, sleep timer) is
 * pinned to the bottom and auto-recedes only during quiet immersive listening.
 */
@Composable
internal fun NowPlayingScreenNext(
    state: AppleUiState,
    vm: AppleViewModel,
    geometry: PlayerHeroGeometry,
    contentAlpha: () -> Float = { 1f },
    dismiss: PlayerDismissState = remember { PlayerDismissState() },
) {
    val playback = state.playback
    val song = playback.currentSong ?: return
    // The player room is always dark (white type over the cover-hue Fluid
    // palette), so it owns a dark Mochi theme scope: every Mochi control
    // inside (song menu, glass icon buttons, sliders, dialogs) takes its
    // dark glass / on-dark content colours from the library tokens instead
    // of inheriting a light root theme.
    val colors = rememberMeloXPlayerColors(song.coverUrl.orEmpty())
    val playerMochiScheme = rememberMochiColorScheme(colors)
    val playerMochiMaterials = ui.feice.mochi.theme.MochiTheme.materials
    val motionEnabled = MotionPolicy.isMotionEnabled(state.settings.liveMotion, LocalSystemAnimationScale.current)
    val animationsOn = LocalSystemAnimationScale.current > 0f
    val lyrics = if (state.lyricsSongId == song.id) state.lyrics else null
    val configuration = LocalConfiguration.current
    val wideLayout = isWidePlayerLayout(configuration.screenWidthDp, configuration.screenHeightDp)
    val compactWide = wideLayout && configuration.screenHeightDp < 560
    val lyricAppearance = lyricAppearanceFor(state.settings)
    val favoritePending = favoriteSongKey(song) in state.favoritePendingIds
    val actualQuality = resolvedQualityLabel(
        playback.resolvedQuality?.takeIf { playback.resolvedQualitySongHash == song.hash },
    )
    val clock = rememberPlaybackClock(
        positionMs = playback.positionMs,
        isPlaying = playback.isPlaying && playback.error == null,
    )
    val playbackMotionActive = rememberPlaybackMotionActive(motionEnabled, playback)
    val playerBackdropColors = colors
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxDragPx = with(density) { PLAYER_DISMISS_MAX_DP.dp.toPx() }
    val dismissDistancePx = with(density) { PLAYER_DISMISS_DISTANCE_DP.dp.toPx() }
    val flingVelocityPx = with(density) { PLAYER_DISMISS_FLING_VELOCITY_DP.dp.toPx() }
    val flingMinTravelPx = with(density) { PLAYER_DISMISS_FLING_MIN_TRAVEL_DP.dp.toPx() }
    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var dragSettleJob by remember { mutableStateOf<Job?>(null) }
    var nestedDismissActive by remember { mutableStateOf(false) }
    var playerPanel by remember(song.id) { mutableStateOf(PlayerPanel.NONE) }
    var chromeVisible by remember(song.id) { mutableStateOf(true) }
    // Draft position while the progress rail is being scrubbed; lyrics preview
    // this position without writing or faking real playback.
    var scrubPreviewMs by remember(song.id) { mutableStateOf<Long?>(null) }
    var interactionNonce by remember(song.id) { mutableIntStateOf(0) }
    var pointerDown by remember { mutableStateOf(false) }
    // Latched on the Initial-pass press before wakeChrome() flips chromeVisible:
    // false means the controls were tucked away when the finger went down, so
    // that tap may only bring the chrome back, never fire a header action that
    // fades in under the same finger.
    var chromeActiveAtPress by remember(song.id) { mutableStateOf(true) }
    var consoleHeightPx by remember { mutableIntStateOf(0) }
    val wakeChrome: () -> Unit = {
        chromeVisible = true
        interactionNonce += 1
    }

    // Portrait auto-hides controls only on the immersive lyrics page; the wide
    // stage also tucks controls, title and console away during quiet playback
    // so the large cover + three-line ticker (or the full cascading lyrics
    // page) can breathe for five seconds.
    val autoHideChrome = playback.lyricsOpen || wideLayout
    val immersiveEligible = autoHideChrome && playback.isPlaying &&
        playback.error == null && playerPanel == PlayerPanel.NONE && !state.lyricSheetOpen &&
        !state.playback.queueOpen && state.sleepTimerAnchor == null && state.qualityAnchor == null && !pointerDown
    LaunchedEffect(immersiveEligible, interactionNonce, song.id) {
        if (immersiveEligible) {
            delay(5_000L)
            chromeVisible = false
        } else {
            chromeVisible = true
        }
    }
    LaunchedEffect(playback.lyricsOpen, song.id) {
        chromeVisible = true
        interactionNonce += 1
        if (!playback.lyricsOpen) playerPanel = PlayerPanel.NONE
    }
    // The wide stage no longer switches lyric layouts by tapping the cover or
    // the ticker; the cascading waterfall is the quiet-playback state of the
    // same stage. Drop a stale portrait lyrics-page flag when rotating wide.
    LaunchedEffect(wideLayout) {
        if (wideLayout && playback.lyricsOpen) vm.closeLyrics()
    }
    LaunchedEffect(state.lyricSheetOpen) {
        if (state.lyricSheetOpen) playerPanel = PlayerPanel.NONE
    }
    LaunchedEffect(state.qualityAnchor) {
        if (state.qualityAnchor != null) playerPanel = PlayerPanel.NONE
    }
    LaunchedEffect(chromeVisible, immersiveEligible, autoHideChrome) {
        dismiss.immersiveChromeHidden = autoHideChrome && !chromeVisible && immersiveEligible
    }
    LaunchedEffect(playerPanel) {
        dismiss.floatingPanelOpen = playerPanel != PlayerPanel.NONE
    }
    BackHandler(enabled = playerPanel != PlayerPanel.NONE) { playerPanel = PlayerPanel.NONE }

    fun pulledOffset(distancePx: Float): Float = playerPullOffset(distancePx, maxDragPx)
    fun pullDistance(offsetPx: Float): Float = playerPullDistance(offsetPx, maxDragPx)
    fun dragBy(deltaPx: Float) {
        if (deltaPx <= 0f && rawDragPx <= 0f) return
        dragSettleJob?.cancel()
        dragSettleJob = null
        rawDragPx = (rawDragPx + deltaPx).coerceAtLeast(0f)
        dismiss.offsetPx = pulledOffset(rawDragPx)
    }
    fun settleDismiss(velocityPxPerSec: Float) {
        if (dragSettleJob?.isActive == true) {
            if (rawDragPx <= 0f) return
            dragSettleJob?.cancel()
        }
        nestedDismissActive = false
        val distance = rawDragPx
        val commit = shouldDismissPlayer(
            distancePx = distance,
            dismissDistancePx = dismissDistancePx,
            releaseVelocityPxPerSec = velocityPxPerSec,
            flingVelocityPxPerSec = flingVelocityPx,
            flingMinTravelPx = flingMinTravelPx,
        )
        val start = dismiss.offsetPx
        if (commit) {
            rawDragPx = 0f
            vm.closePlayer()
        } else if (animationsOn) {
            dragSettleJob = scope.launch {
                animate(start, 0f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f)) { value, _ ->
                    dismiss.offsetPx = value
                }
                rawDragPx = 0f
            }
        } else {
            rawDragPx = 0f
            dismiss.offsetPx = 0f
        }
    }
    val dragState = rememberDraggableState { delta -> dragBy(delta) }
    val dismissConnection = remember(animationsOn, playerPanel, playback.lyricsOpen) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || playerPanel != PlayerPanel.NONE) return Offset.Zero
                if (available.y <= 0f && rawDragPx <= 0f) return Offset.Zero
                if (!nestedDismissActive) {
                    dragSettleJob?.cancel()
                    dragSettleJob = null
                    rawDragPx = pullDistance(dismiss.offsetPx)
                    nestedDismissActive = true
                }
                val before = rawDragPx
                dragBy(available.y)
                val used = rawDragPx - before
                return if (used != 0f) Offset(0f, used) else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!nestedDismissActive) return Velocity.Zero
                nestedDismissActive = false
                if (rawDragPx > 0f || available.y > 0f) settleDismiss(available.y)
                return Velocity.Zero
            }
        }
    }

    val wideWaterfall = wideLayout && !chromeVisible
    val pageProgress by animateFloatAsState(
        targetValue = when {
            wideLayout -> if (wideWaterfall) 1f else 0f
            playback.lyricsOpen -> 1f
            else -> 0f
        },
        animationSpec = if (animationsOn) tween(360, easing = FastOutSlowInEasing) else snap(),
        label = "meloxPageProgress",
    )
    val chromeProgress by animateFloatAsState(
        targetValue = if (!autoHideChrome || chromeVisible) 1f else 0f,
        animationSpec = if (animationsOn) tween(if (chromeVisible) 220 else 180) else snap(),
        label = "meloxChromeProgress",
    )
    val consoleHeightDp = with(density) { consoleHeightPx.toDp() }
    val controlsGuardHeight = if (compactWide) MeloXCompactControlsHeight else MeloXControlsHeight

    CompositionLocalProvider(
        LocalAppleColors provides playerBackdropColors,
    ) {
        ui.feice.mochi.theme.MochiTheme(
            colors = playerMochiScheme,
            materials = playerMochiMaterials,
            systemBarAppearance = false,
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(dismissConnection)
                // Keyed by song so the press handler always reads the current
                // song's chrome state delegates after a track change recreates
                // the per-song remembers above.
                .pointerInput(song.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            when (event.type) {
                                PointerEventType.Press -> {
                                    chromeActiveAtPress = chromeVisible
                                    pointerDown = true
                                    wakeChrome()
                                }
                                PointerEventType.Release, PointerEventType.Exit -> {
                                    pointerDown = false
                                    wakeChrome()
                                }
                            }
                        }
                    }
                }
                .draggable(
                    state = dragState,
                    enabled = playerPanel == PlayerPanel.NONE,
                    orientation = Orientation.Vertical,
                    onDragStarted = {
                        dragSettleJob?.cancel()
                        dragSettleJob = null
                        rawDragPx = pullDistance(dismiss.offsetPx)
                    },
                    onDragStopped = { velocity -> settleDismiss(velocity) },
                ),
        ) {
            // The player room is the home page's dynamic FluidBackdrop wash in
            // its dark cover-hue variant: the same softened cover layers drift
            // and breathe behind white player type, with no synthetic banding
            // field and no dither grid painted on top. The bottom console sits
            // directly on this room with no shelf scrim or plate of its own, so
            // the playback panel stays transparent over the live backdrop.
            Box(modifier = Modifier.matchParentSize()) {
                FluidBackdrop(
                    url = song.coverUrl.orEmpty(),
                    colors = playerBackdropColors,
                    motion = motionEnabled,
                    crossfade = true,
                    playing = playbackMotionActive,
                    vivid = true,
                    intensity = snapAmbientIntensity(state.settings.ambientIntensity),
                    modifier = Modifier.matchParentSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = contentAlpha()
                        translationY = dismiss.offsetPx
                    },
            ) {
                if (wideLayout) {
                    WideMeloXStage(
                        state = state,
                        vm = vm,
                        song = song,
                        lyrics = lyrics,
                        clock = clock,
                        actualQuality = actualQuality,
                        geometry = geometry,
                        appearance = lyricAppearance,
                        motionEnabled = motionEnabled,
                        animationsOn = animationsOn,
                        favoritePending = favoritePending,
                        compact = compactWide,
                        pageProgress = pageProgress.coerceIn(0f, 1f),
                        chromeProgress = chromeProgress.coerceIn(0f, 1f),
                        chromeVisible = chromeVisible,
                        chromeActiveAtPress = { chromeActiveAtPress },
                        panel = playerPanel,
                        previewMs = scrubPreviewMs,
                        onPanel = { playerPanel = it },
                        onScrubPreview = { scrubPreviewMs = it },
                        onWake = wakeChrome,
                        onConsoleHeight = { consoleHeightPx = it },
                        onClose = vm::closePlayer,
                    )
                } else {
                    PortraitMeloXStage(
                        state = state,
                        vm = vm,
                        song = song,
                        lyrics = lyrics,
                        clock = clock,
                        actualQuality = actualQuality,
                        requestedQuality = state.settings.quality,
                        geometry = geometry,
                        appearance = lyricAppearance,
                        motionEnabled = motionEnabled,
                        animationsOn = animationsOn,
                        favoritePending = favoritePending,
                        pageProgress = pageProgress.coerceIn(0f, 1f),
                        chromeProgress = chromeProgress.coerceIn(0f, 1f),
                        chromeVisible = chromeVisible,
                        chromeActiveAtPress = { chromeActiveAtPress },
                        panel = playerPanel,
                        previewMs = scrubPreviewMs,
                        onPanel = { playerPanel = it },
                        onScrubPreview = { scrubPreviewMs = it },
                        onWake = wakeChrome,
                        onClose = vm::closePlayer,
                        onConsoleHeight = { consoleHeightPx = it },
                    )
                }
                MeloXPlaybackError(
                    error = playback.error,
                    onRetry = vm::retryCurrent,
                    onLogin = { vm.dismissPlaybackAlert(); vm.openQrLogin() },
                    onSettings = vm::openSettings,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = consoleHeightDp + 10.dp),
                )
                if (playerPanel != PlayerPanel.NONE) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.20f))
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "收起面板",
                                onClick = { playerPanel = PlayerPanel.NONE },
                            ),
                    )
                }
                if (playerPanel == PlayerPanel.COMMENTS) {
                    PlayerCommentsPanel(
                        state = state,
                        vm = vm,
                        song = song,
                        onClose = {
                            vm.closeCommentReplies()
                            playerPanel = PlayerPanel.NONE
                        },
                    )
                }
            }
            // Only the hidden control shelf is blocked while chrome is tucked away:
            // tapping it wakes the chrome instead of hitting invisible transport keys.
            // The lyric field above stays live so manual browsing can start from a
            // tucked state (the root Initial-pass press already wakes the chrome).
            // In the wide stage the shelf is the bottom control band of the lyric
            // column (or the full-width shelf on the cascading lyrics page).
            if (autoHideChrome && !chromeVisible && playerPanel == PlayerPanel.NONE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(controlsGuardHeight)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = "显示播放控件",
                            onClick = wakeChrome,
                        )
                        .clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = "轻点显示播放控件"
                            onClick(label = "显示播放控件") {
                                wakeChrome()
                                true
                            }
                        },
                )
            }
        }
    }
    }
}

@Composable
private fun PortraitMeloXStage(
    state: AppleUiState,
    vm: AppleViewModel,
    song: Song,
    lyrics: LyricsUi?,
    clock: State<Long>,
    actualQuality: String?,
    requestedQuality: PlaybackQuality,
    geometry: PlayerHeroGeometry,
    appearance: LyricAppearance,
    motionEnabled: Boolean,
    animationsOn: Boolean,
    favoritePending: Boolean,
    pageProgress: Float,
    chromeProgress: Float,
    chromeVisible: Boolean,
    chromeActiveAtPress: () -> Boolean,
    panel: PlayerPanel,
    previewMs: Long?,
    onPanel: (PlayerPanel) -> Unit,
    onScrubPreview: (Long?) -> Unit,
    onWake: () -> Unit,
    onClose: () -> Unit,
    onConsoleHeight: (Int) -> Unit,
) {
    val playback = state.playback
    val isFavorite = isFavoriteSong(state.library.favorites, song)
    Box(modifier = Modifier.fillMaxSize()) {
        if (pageProgress < 0.999f) {
            MeloXArtworkPage(
                song = song,
                lyrics = lyrics,
                clock = clock,
                geometry = geometry,
                appearance = appearance,
                motionEnabled = motionEnabled,
                isFavorite = isFavorite,
                favoritePending = favoritePending,
                pageProgress = pageProgress,
                previewMs = previewMs,
                lyricOffsetMs = state.settings.lyricOffsetMs,
                onOpenLyrics = {
                    onPanel(PlayerPanel.NONE)
                    onWake()
                    vm.toggleLyrics()
                },
                onArtistClick = { vm.openArtistFromPlayer(song) },
                onFavorite = { vm.toggleFavorite(song) },
                more = { SongMenuButton(song, state, vm, buttonSize = 36.dp, iconSize = 20.dp, iconTint = MeloXWhite.copy(alpha = 0.96f), buttonColor = MeloXWhite.copy(alpha = MeloXStage.actionFillAlpha)) },
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = (1f - pageProgress).coerceIn(0f, 1f)
                        translationY = (-210).dp.toPx() * pageProgress
                    },
            )
        }
        if (pageProgress > 0.001f) {
            MeloXLyricsPage(
                state = state,
                vm = vm,
                song = song,
                lyrics = lyrics,
                clock = clock,
                geometry = geometry,
                appearance = appearance,
                motionEnabled = motionEnabled,
                favoritePending = favoritePending,
                pageProgress = pageProgress,
                chromeProgress = chromeProgress,
                chromeVisible = chromeVisible,
                chromeActiveAtPress = chromeActiveAtPress,
                previewMs = previewMs,
                onUserInteraction = onWake,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = pageProgress
                        translationY = (1f - pageProgress) * 110.dp.toPx()
                    },
            )
        }
        if (panel == PlayerPanel.NONE) {
            MeloXGrabber(
                onDismiss = { if (chromeActiveAtPress()) onClose() },
                enabled = !(playback.lyricsOpen && !chromeVisible),
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        val controlsAlpha = (1f - pageProgress * (1f - chromeProgress)).coerceIn(0f, 1f)
        MeloXControlsPanel(
            state = state,
            vm = vm,
            actualQuality = actualQuality,
            requestedQuality = requestedQuality,
            clock = clock,
            pageProgress = pageProgress,
            chromeAlpha = chromeProgress,
            panel = panel,
            compact = false,
            animationsOn = animationsOn,
            onPanel = onPanel,
            onScrubPreview = onScrubPreview,
            onWake = onWake,
            onConsoleHeight = onConsoleHeight,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(MeloXControlsHeight)
                .graphicsLayer {
                    alpha = controlsAlpha
                    translationY = (1f - controlsAlpha) * 26.dp.toPx()
                },
        )
    }
}

@Composable
private fun MeloXGrabber(onDismiss: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "meloxGrabber",
    )
    Box(
        modifier = modifier.fillMaxWidth().statusBarsPadding().height(22.dp).clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClickLabel = "收起播放页",
            onClick = onDismiss,
        ).clearAndSetSemantics {
            role = Role.Button
            contentDescription = "收起播放页"
            if (enabled) {
                onClick(label = "收起播放页") {
                    onDismiss()
                    true
                }
            }
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .size(width = 72.dp, height = 4.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(MeloXWhite.copy(alpha = 0.52f)),
        )
    }
}

/**
 * Artist line under the song title. Tapping opens the official artist page
 * for the primary artist; placeholder names stay plain text.
 */
@Composable
private fun MeloXArtistText(
    artist: String,
    style: TextStyle,
    enabled: Boolean = true,
    color: Color = MeloXWhite.copy(alpha = 0.64f),
    onClick: () -> Unit,
) {
    val clickable = enabled && artist.isNotBlank() && artist.trim() != "未知歌手"
    CtText(
        text = artist,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (clickable) {
            Modifier.clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClickLabel = "查看歌手 ${primaryArtistName(artist)}",
                onClick = onClick,
            )
        } else {
            Modifier
        },
    )
}

@Composable
private fun MeloXArtworkPage(
    song: Song,
    lyrics: LyricsUi?,
    clock: State<Long>,
    geometry: PlayerHeroGeometry,
    appearance: LyricAppearance,
    motionEnabled: Boolean,
    isFavorite: Boolean,
    favoritePending: Boolean,
    pageProgress: Float,
    previewMs: Long?,
    lyricOffsetMs: Long,
    onOpenLyrics: () -> Unit,
    onArtistClick: () -> Unit,
    onFavorite: () -> Unit,
    more: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverInteraction = remember { MutableInteractionSource() }
    val colors = LocalAppleColors.current
    val lyricClock = remember(clock, lyricOffsetMs) {
        derivedStateOf { lyricDisplayPositionMs(clock.value, lyricOffsetMs) }
    }
    val lyricPreviewMs = previewMs?.let { lyricDisplayPositionMs(it, lyricOffsetMs) }
    BoxWithConstraints(modifier = modifier.fillMaxSize().systemBarsPadding()) {
        val usableAboveControls = (maxHeight - MeloXControlsHeight).coerceAtLeast(1.dp)
        val artSide = minOf(maxWidth - 48.dp, maxHeight * 0.37f).coerceAtLeast(120.dp)
        val contentAfterArt = 16.dp + 54.dp + 8.dp + meloXThreeLineHeight(lyrics, appearance)
        val free = (usableAboveControls - 22.dp - artSide - contentAfterArt).coerceAtLeast(0.dp)
        val artTop = 22.dp + free * 0.68f
        Column(
            modifier = Modifier.fillMaxSize().padding(top = artTop),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Transparent measured slot: PlayerHeroLayer paints the live cover.
            // Tapping the artwork enters the lyrics page (same observable
            // behaviour as MeloX's artwork-tap switch and the tappable lyric
            // preview in Samoyed / QsMusic).
            Box(
                modifier = Modifier
                    .size(artSide)
                    .onGloballyPositioned { geometry.artCover = it.boundsInRoot() }
                    .clickable(
                        interactionSource = coverInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "打开沉浸歌词",
                        onClick = onOpenLyrics,
                    )
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = "查看歌词：${song.title}"
                        onClick(label = "打开沉浸歌词") {
                            onOpenLyrics()
                            true
                        }
                    },
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    HeroTitlePlaceholder(
                        text = song.title,
                        style = AppleType.songTitle.copy(
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.25).sp,
                        ),
                        maxLines = if (LocalSystemAnimationScale.current > 0f) 1 else 2,
                        onBounds = { geometry.artTitle = it },
                    )
                    Spacer(Modifier.height(1.dp))
                    MeloXArtistText(
                        artist = song.artist,
                        style = AppleType.body.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
                        onClick = onArtistClick,
                    )
                }
                Spacer(Modifier.width(10.dp))
                MeloXCircleActionButton(
                    onClick = onFavorite,
                    contentDescription = when {
                        favoritePending -> "喜爱状态同步中"
                        isFavorite -> "取消喜爱"
                        else -> "喜爱"
                    },
                    enabled = !favoritePending,
                ) {
                    CtHeartIcon(
                        filled = isFavorite,
                        tint = colors.favorite.copy(alpha = 0.96f),
                        size = 19.dp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                more()
            }
            Spacer(Modifier.height(8.dp))
            MeloXThreeLineLyrics(
                lyrics = lyrics,
                clock = lyricClock,
                onOpen = onOpenLyrics,
                appearance = appearance,
                animateRoll = motionEnabled,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                previewMs = lyricPreviewMs,
            )
        }
    }
}

@Composable
private fun MeloXMoreButton(
    song: Song,
    state: AppleUiState,
    vm: AppleViewModel,
    enabled: Boolean = true,
) {
    SongMenuButton(
        song = song,
        state = state,
        vm = vm,
        buttonSize = 36.dp,
        iconSize = 20.dp,
        iconTint = MeloXWhite.copy(alpha = 0.96f),
        buttonColor = MeloXWhite.copy(alpha = MeloXStage.actionFillAlpha),
        enabled = enabled,
    )
}

@Composable
private fun MeloXCircleActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) {
    // Same plain translucent circle as SongMenuButton's "⋯" trigger (Tonal
    // style + MeloXStage.actionFillAlpha white container), so heart / "Aa" /
    // "⋯" read as one family instead of mixing a glass-material rim with a
    // flat fill.
    val buttonColors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
        container = MeloXWhite.copy(alpha = MeloXStage.actionFillAlpha),
        content = MeloXWhite.copy(alpha = 0.96f),
        pressedContainer = MeloXWhite.copy(alpha = 0.20f),
        glow = MeloXWhite.copy(alpha = 0.12f),
    )
    MochiIconButton(
        onClick = onClick,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        enabled = enabled,
        style = MochiButtonStyle.Tonal,
        colors = buttonColors,
        size = size,
        content = content,
    )
}

@Composable
private fun MeloXTextButtonColors(content: Color = MeloXWhite.copy(alpha = 0.96f)): MochiButtonColors =
    MochiButtonDefaults.colors(MochiButtonStyle.Text).copy(
        container = Color.Transparent,
        content = content,
        pressedContainer = MeloXWhite.copy(alpha = 0.14f),
        glow = MeloXWhite.copy(alpha = 0.12f),
    )

@Composable
private fun MeloXLyricsPage(
    state: AppleUiState,
    vm: AppleViewModel,
    song: Song,
    lyrics: LyricsUi?,
    clock: State<Long>,
    geometry: PlayerHeroGeometry,
    appearance: LyricAppearance,
    motionEnabled: Boolean,
    favoritePending: Boolean,
    pageProgress: Float,
    chromeProgress: Float,
    chromeVisible: Boolean,
    chromeActiveAtPress: () -> Boolean,
    previewMs: Long?,
    controlsHeight: Dp = MeloXControlsHeight,
    onUserInteraction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val playback = state.playback
    val isFavorite = isFavoriteSong(state.library.favorites, song)
    val colors = LocalAppleColors.current
    val lyricOffsetMs = state.settings.lyricOffsetMs
    val lyricClock = remember(clock, lyricOffsetMs) {
        derivedStateOf { lyricDisplayPositionMs(clock.value, lyricOffsetMs) }
    }
    val lyricPreviewMs = previewMs?.let { lyricDisplayPositionMs(it, lyricOffsetMs) }
    Column(modifier = modifier.fillMaxSize().systemBarsPadding()) {
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = chromeProgress
                    translationY = (1f - chromeProgress) * (-12).dp.toPx()
                }
                .padding(start = 32.dp, end = 26.dp)
                .height(72.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Compact identity header: the cover thumbnail and title/artist
            // together collapse lyrics and return to the song stage (Samoyed's
            // tappable immersive header / QsMusic's tappable small artwork).
            // While immersive chrome is tucked away the press-latched guard
            // makes the first tap only wake the controls.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        enabled = chromeVisible,
                        role = Role.Button,
                        onClickLabel = "收起歌词，返回歌曲舞台",
                        onClick = {
                            onUserInteraction()
                            if (chromeActiveAtPress()) vm.closeLyrics()
                        },
                    )
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Transparent measured slot: the root hero paints the 72dp cover.
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .onGloballyPositioned { geometry.headerCover = it.boundsInRoot() },
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    HeroTitlePlaceholder(
                        text = song.title,
                        style = AppleType.songTitle.copy(
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                        onBounds = { geometry.headerTitle = it },
                    )
                    Spacer(Modifier.height(2.dp))
                    MeloXArtistText(
                        artist = song.artist,
                        style = AppleType.body.copy(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
                        enabled = chromeVisible,
                        onClick = {
                            onUserInteraction()
                            if (chromeActiveAtPress()) vm.openArtistFromPlayer(song)
                        },
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            MochiPopoverBox(
                expanded = state.lyricSheetOpen,
                onExpandedChange = { expanded -> if (!expanded) vm.closeLyricAppearance() },
                popover = {
                    LyricAppearancePopoverContent(state, vm)
                },
                anchor = {
                    MeloXCircleActionButton(
                        onClick = {
                            if (chromeActiveAtPress()) {
                                if (state.lyricSheetOpen) vm.closeLyricAppearance() else vm.openLyricAppearance()
                            }
                        },
                        contentDescription = "歌词外观",
                        enabled = chromeVisible,
                    ) {
                        CtText(
                            "Aa",
                            style = AppleType.caption.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
                            color = MeloXWhite.copy(alpha = 0.96f),
                        )
                    }
                },
            )
            Spacer(Modifier.width(10.dp))
            MeloXCircleActionButton(
                onClick = { if (chromeActiveAtPress()) vm.toggleFavorite(song) },
                contentDescription = when {
                    favoritePending -> "喜爱状态同步中"
                    isFavorite -> "取消喜爱"
                    else -> "喜爱"
                },
                enabled = chromeVisible && !favoritePending,
            ) {
                CtHeartIcon(
                    filled = isFavorite,
                    tint = colors.favorite.copy(alpha = 0.96f),
                    size = 19.dp,
                )
            }
            Spacer(Modifier.width(10.dp))
            MeloXMoreButton(song, state, vm, enabled = chromeVisible)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MeloXLyricsStageHost(
                lyrics = lyrics,
                clock = lyricClock,
                isPlaying = playback.isPlaying && playback.error == null,
                onSeek = { lineTimeMs -> vm.seekTo(lyricSeekTargetMs(lineTimeMs, lyricOffsetMs)) },
                onRetry = vm::retryLyrics,
                motionEnabled = motionEnabled,
                appearance = appearance,
                linesClickable = chromeProgress > 0.6f && playback.error == null,
                seekGuard = { chromeActiveAtPress() && playback.error == null },
                onUserInteraction = onUserInteraction,
                resumeBannerBottom = if (chromeVisible) controlsHeight + 12.dp else 16.dp,
                modifier = Modifier.fillMaxSize(),
                previewMs = lyricPreviewMs,
                bottomFadeOverlap = controlsHeight * chromeProgress.coerceIn(0f, 1f),
            )
        }
    }
}

@Composable
private fun WideMeloXStage(
    state: AppleUiState,
    vm: AppleViewModel,
    song: Song,
    lyrics: LyricsUi?,
    clock: State<Long>,
    actualQuality: String?,
    geometry: PlayerHeroGeometry,
    appearance: LyricAppearance,
    motionEnabled: Boolean,
    animationsOn: Boolean,
    favoritePending: Boolean,
    compact: Boolean,
    pageProgress: Float,
    chromeProgress: Float,
    chromeVisible: Boolean,
    chromeActiveAtPress: () -> Boolean,
    panel: PlayerPanel,
    previewMs: Long?,
    onPanel: (PlayerPanel) -> Unit,
    onScrubPreview: (Long?) -> Unit,
    onWake: () -> Unit,
    onConsoleHeight: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val playback = state.playback
    val isFavorite = isFavoriteSong(state.library.favorites, song)
    val colors = LocalAppleColors.current
    val controlsHeight = if (compact) MeloXCompactControlsHeight else MeloXControlsHeight
    val tickerAlpha = (1f - pageProgress).coerceIn(0f, 1f)
    val lyricsAlpha = pageProgress.coerceIn(0f, 1f)
    val lyricOffsetMs = state.settings.lyricOffsetMs
    val lyricClock = remember(clock, lyricOffsetMs) {
        derivedStateOf { lyricDisplayPositionMs(clock.value, lyricOffsetMs) }
    }
    val lyricPreviewMs = previewMs?.let { lyricDisplayPositionMs(it, lyricOffsetMs) }
    Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxSize().padding(top = 22.dp, start = 24.dp, end = 24.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left column stays the same large playing cover + info row in both
            // states; only the right pane switches between the three-line ticker
            // and the full cascading lyric field.
            BoxWithConstraints(
                modifier = Modifier.weight(0.42f).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                val side = wideCoverSideDp(maxWidth.value, maxHeight.value).dp
                val infoWidth = wideInfoRowWidthDp(side.value, maxWidth.value).dp
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(side)
                            .onGloballyPositioned { geometry.artCover = it.boundsInRoot() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .width(infoWidth)
                            .graphicsLayer {
                                this.alpha = chromeProgress
                                translationY = (1f - chromeProgress) * (-10).dp.toPx()
                            }
                            .then(if (chromeProgress <= 0.01f) Modifier.clearAndSetSemantics { } else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            HeroTitlePlaceholder(
                                text = song.title,
                                style = AppleType.songTitle.copy(
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.25).sp,
                                ),
                                onBounds = { geometry.artTitle = it },
                            )
                            MeloXArtistText(
                                artist = song.artist,
                                style = AppleType.body.copy(fontSize = 17.sp, lineHeight = 22.sp),
                                enabled = chromeVisible,
                                onClick = {
                                    if (chromeActiveAtPress()) vm.openArtistFromPlayer(song)
                                },
                            )
                        }
                        MeloXCircleActionButton(
                            onClick = { if (chromeActiveAtPress()) vm.toggleFavorite(song) },
                            contentDescription = when {
                                favoritePending -> "喜爱状态同步中"
                                isFavorite -> "取消喜爱"
                                else -> "喜爱"
                            },
                            enabled = chromeVisible && !favoritePending,
                        ) {
                            CtHeartIcon(
                                filled = isFavorite,
                                tint = colors.favorite.copy(alpha = 0.96f),
                                size = 18.dp,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        MeloXMoreButton(song, state, vm, enabled = chromeVisible)
                    }
                }
            }
            // Right column: three-line ticker by default; tapping the cover or
            // the ticker fades in the full cascading lyrics over the whole right
            // pane. The console sits at the bottom right in both states and
            // recedes during quiet listening, leaving the lyric field full-height.
            Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                if (pageProgress < 0.999f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = controlsHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        MeloXThreeLineLyrics(
                            lyrics = lyrics,
                            clock = lyricClock,
                            onOpen = null,
                            appearance = appearance,
                            animateRoll = motionEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = tickerAlpha },
                            previewMs = lyricPreviewMs,
                        )
                    }
                }
                if (pageProgress > 0.001f) {
                    MeloXLyricsStageHost(
                        lyrics = lyrics,
                        clock = lyricClock,
                        isPlaying = playback.isPlaying && playback.error == null,
                        onSeek = { lineTimeMs -> vm.seekTo(lyricSeekTargetMs(lineTimeMs, lyricOffsetMs)) },
                        onRetry = vm::retryLyrics,
                        motionEnabled = motionEnabled,
                        appearance = appearance,
                        linesClickable = chromeProgress > 0.6f && playback.error == null,
                        seekGuard = { chromeActiveAtPress() && playback.error == null },
                        onUserInteraction = onWake,
                        resumeBannerBottom = if (chromeVisible) controlsHeight + 12.dp else 16.dp,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = lyricsAlpha },
                        previewMs = lyricPreviewMs,
                        bottomFadeOverlap = controlsHeight * chromeProgress.coerceIn(0f, 1f),
                    )
                }
                MeloXControlsPanel(
                    state = state,
                    vm = vm,
                    actualQuality = actualQuality,
                    requestedQuality = state.settings.quality,
                    clock = clock,
                    pageProgress = 1f,
                    chromeAlpha = chromeProgress,
                    panel = panel,
                    compact = compact,
                    animationsOn = animationsOn,
                    onPanel = onPanel,
                    onScrubPreview = onScrubPreview,
                    onWake = onWake,
                    onConsoleHeight = onConsoleHeight,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(controlsHeight),
                )
            }
        }
        if (panel == PlayerPanel.NONE) {
            MeloXGrabber(
                onDismiss = { if (chromeActiveAtPress()) onClose() },
                enabled = !(playback.lyricsOpen && !chromeVisible),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = chromeProgress },
            )
        }
    }
}

@Composable
private fun MeloXControlsPanel(
    state: AppleUiState,
    vm: AppleViewModel,
    actualQuality: String?,
    requestedQuality: PlaybackQuality,
    clock: State<Long>,
    pageProgress: Float,
    chromeAlpha: Float,
    panel: PlayerPanel,
    compact: Boolean,
    animationsOn: Boolean,
    onPanel: (PlayerPanel) -> Unit,
    onScrubPreview: (Long?) -> Unit = {},
    onWake: () -> Unit,
    onConsoleHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback = state.playback
    val controlsAlpha = (1f - pageProgress.coerceIn(0f, 1f) * (1f - chromeAlpha.coerceIn(0f, 1f))).coerceIn(0f, 1f)
    val horizontal = if (compact) 14.dp else 32.dp
    Box(
        modifier = modifier
            .onSizeChanged { onConsoleHeight(it.height) }
            .graphicsLayer {
                alpha = controlsAlpha
                translationY = (1f - controlsAlpha) * 28.dp.toPx()
            }
            .then(if (controlsAlpha <= 0.01f) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        // The console draws no plate or scrim of its own; its controls sit
        // directly on the live cover-hue backdrop so the bottom panel is
        // transparent in every layout.
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = horizontal),
            verticalArrangement = Arrangement.Top,
        ) {
            MeloXProgressBlock(
                state = state,
                vm = vm,
                playback = playback,
                song = playback.currentSong,
                actualQuality = actualQuality,
                requestedQuality = requestedQuality,
                clock = clock,
                compact = compact,
                showQualityBadge = state.settings.showQualityBadge,
                onSeek = vm::seekTo,
                onWake = onWake,
                onScrubPreview = onScrubPreview,
            )
            Spacer(Modifier.height(if (compact) 8.dp else 19.dp))
            MeloXTransportRow(
                playback = playback,
                compact = compact,
                animationsOn = animationsOn,
                onPrevious = vm::previous,
                onToggle = vm::togglePlayPause,
                onNext = vm::next,
                onWake = onWake,
            )
            Spacer(Modifier.height(if (compact) 8.dp else 24.dp))
            MeloXVolumeRow(
                state = state,
                vm = vm,
                compact = compact,
                onWake = onWake,
            )
            Spacer(Modifier.height(if (compact) 0.dp else 3.dp))
            MeloXPageSelector(
                state = state,
                vm = vm,
                panel = panel,
                compact = compact,
                onWake = onWake,
                onComments = {
                    onWake()
                    onPanel(if (panel == PlayerPanel.COMMENTS) PlayerPanel.NONE else PlayerPanel.COMMENTS)
                },
                modifier = if (compact) Modifier else Modifier.offset(y = (-4).dp),
            )
        }
    }
}

@Composable
private fun MeloXProgressBlock(
    state: AppleUiState,
    vm: AppleViewModel,
    playback: PlaybackUi,
    song: Song?,
    actualQuality: String?,
    requestedQuality: PlaybackQuality,
    clock: State<Long>,
    compact: Boolean,
    showQualityBadge: Boolean,
    onSeek: (Long) -> Unit,
    onWake: () -> Unit,
    onScrubPreview: (Long?) -> Unit = {},
) {
    val total = maxOf(playback.durationMs, song?.durationMs ?: 0L).coerceAtLeast(1L)
    val hasDuration = playback.durationMs > 0L || (song?.durationMs ?: 0L) > 0L
    val liveFraction = if (hasDuration) (clock.value.coerceIn(0L, total).toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    var scrubFraction by remember(playback.currentSong?.id) { mutableStateOf<Float?>(null) }
    val shown = scrubFraction ?: liveFraction
    val shownMs = (shown * total).toLong().coerceIn(0L, total)
    val activeClimax = playback.climax?.takeIf {
        playback.climaxSongHash == song?.hash && it.isValid && it.startMs < total
    }
    val climaxFraction = if (hasDuration) climaxStartFraction(activeClimax, total) else null
    val pending = playback.qualityPendingTarget
    fun targetMs(fraction: Float): Long = snapToClimaxStart(
        (fraction * total).toLong().coerceIn(0L, total),
        activeClimax,
    ).coerceIn(0L, total)
    fun snappedFraction(fraction: Float): Float = (targetMs(fraction).toFloat() / total).coerceIn(0f, 1f)
    fun publishPreview(fraction: Float?) {
        onScrubPreview(if (fraction != null && hasDuration) targetMs(fraction) else null)
    }
    Column(modifier = Modifier.fillMaxWidth().height(if (compact) 44.dp else 52.dp), verticalArrangement = Arrangement.Center) {
        MeloXMediaRail(
            fraction = shown,
            enabled = hasDuration,
            onValueChange = { raw ->
                val snapped = snappedFraction(raw)
                scrubFraction = snapped
                publishPreview(snapped)
            },
            onDragStart = {
                scrubFraction = liveFraction
                publishPreview(liveFraction)
            },
            onDragEnd = {
                val target = scrubFraction
                scrubFraction = null
                publishPreview(null)
                if (target != null && hasDuration) onSeek(targetMs(target))
            },
            onTap = { value ->
                scrubFraction = null
                publishPreview(null)
                if (hasDuration) onSeek(targetMs(value))
            },
            label = "播放进度",
            climaxFraction = climaxFraction,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(if (compact) 18.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val timeStyle = AppleType.micro.copy(
                fontSize = if (compact) 10.sp else 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.15.sp,
                fontFeatureSettings = "tnum",
            )
            CtText(formatTime(shownMs), style = timeStyle, color = MeloXWhite.copy(alpha = if (scrubFraction != null) 0.92f else 0.52f))
            Spacer(Modifier.weight(1f))
            if (showQualityBadge) {
                val badge = qualityBadgeLabel(actualQuality, pending, requestedQuality)
                val qualityExpanded = state.qualityAnchor != null
                MochiPopoverBox(
                    expanded = qualityExpanded,
                    onExpandedChange = { expanded -> if (!expanded) vm.closeQualityPanel() },
                    popover = {
                        PlayerQualityPanel(state, actualQuality, vm, Modifier.fillMaxWidth())
                    },
                    anchor = {
                        Row(
                            modifier = Modifier
                                .height(if (compact) 18.dp else 20.dp)
                                .clip(MochiRoundedRectangle(8.dp))
                                .background(MeloXWhite.copy(alpha = 0.135f))
                                .border(0.8.dp, MeloXWhite.copy(alpha = 0.20f), MochiRoundedRectangle(8.dp))
                                .clickable(
                                    enabled = pending == null,
                                    role = Role.Button,
                                    onClickLabel = "音质，当前播放${actualQuality ?: "尚未核验"}，默认${requestedQuality.label}",
                                ) {
                                    onWake()
                                    if (qualityExpanded) vm.closeQualityPanel() else vm.toggleQualityPanel()
                                }
                                .padding(horizontal = if (compact) 8.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (pending != null) {
                                ui.feice.mochi.basic.MochiActivityIndicator(color = MeloXWhite.copy(alpha = 0.9f), size = 10.dp, modifier = Modifier.size(10.dp))
                            }
                            CtText(
                                badge,
                                style = AppleType.micro.copy(
                                    fontSize = if (compact) 10.sp else 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.15.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    lineHeightStyle = LineHeightStyle(
                                        alignment = LineHeightStyle.Alignment.Center,
                                        trim = LineHeightStyle.Trim.None,
                                    ),
                                ),
                                color = MeloXWhite.copy(alpha = 0.90f),
                                maxLines = 1,
                            )
                        }
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            CtText(
                "−${formatTime((total - shownMs).coerceAtLeast(0L))}",
                style = timeStyle,
                color = MeloXWhite.copy(alpha = 0.52f),
                textAlign = TextAlign.End,
            )
        }
    }
}

/**
 * White MeloX-style media rail: 6dp at rest, 8dp while pressed, no visible
 * thumb. A press anchors before slop so the bar never jumps under the finger;
 * a quick tap commits the tapped position once on release.
 */
@Composable
private fun MeloXMediaRail(
    fraction: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onTap: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    activeAlpha: Float = 0.98f,
    inactiveAlpha: Float = 0.22f,
    climaxFraction: Float? = null,
) {
    val currentFraction by rememberUpdatedState(fraction.coerceIn(0f, 1f))
    val currentEnabled by rememberUpdatedState(enabled)
    val currentClimaxFraction by rememberUpdatedState(climaxFraction?.takeIf { it > 0f && it < 1f })
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnTap by rememberUpdatedState(onTap)
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val edgePadPx = with(density) { 4.dp.toPx() }
    val usablePx = (widthPx.toFloat() - edgePadPx * 2f).coerceAtLeast(1f)
    fun fractionAt(x: Float): Float = ((x - edgePadPx) / usablePx).coerceIn(0f, 1f)
    val thickness by animateDpAsState(
        targetValue = if (pressed || dragging) 8.dp else 6.dp,
        animationSpec = tween(120),
        label = "meloxRailThickness",
    )
    Canvas(
        modifier = modifier
            .height(if (label == "媒体音量") 26.dp else 24.dp)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    pressed = true
                    val startFraction = currentFraction
                    val startX = down.position.x
                    var moved = false
                    var lastX = startX
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        lastX = change.position.x
                        if (change.pressed) {
                            val dx = change.position.x - startX
                            if (!moved && abs(dx) > viewConfiguration.touchSlop) {
                                moved = true
                                dragging = true
                                currentOnDragStart()
                            }
                            if (moved) {
                                currentOnChange((startFraction + dx / usablePx).coerceIn(0f, 1f))
                                change.consume()
                            }
                        } else {
                            break
                        }
                    }
                    pressed = false
                    if (moved) {
                        dragging = false
                        currentOnDragEnd()
                    } else {
                        currentOnTap(fractionAt(lastX))
                    }
                }
            }
            .clearAndSetSemantics {
                progressBarRangeInfo = ProgressBarRangeInfo(if (enabled) currentFraction else 0f, 0f..1f)
                contentDescription = label
                if (enabled) {
                    setProgress { target ->
                        currentOnTap(target.coerceIn(0f, 1f))
                        true
                    }
                }
            },
    ) {
        val cy = size.height / 2f
        val left = edgePadPx
        val right = size.width - edgePadPx
        val h = thickness.toPx()
        val fractionNow = if (enabled) currentFraction else 0f
        val dim = if (enabled) 1f else 0.38f
        val radius = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = inactiveAlpha * dim),
            topLeft = Offset(left, cy - h / 2f),
            size = Size((right - left).coerceAtLeast(0f), h),
            cornerRadius = radius,
        )
        // Official climax start marker inside the rail; the played segment
        // drawn next naturally covers it once playback passes the point.
        val climaxMark = currentClimaxFraction
        if (enabled && climaxMark != null) {
            val trackWidth = (right - left).coerceAtLeast(0f)
            val markerWidth = (h * 1.6f).coerceIn(6.dp.toPx(), 9.dp.toPx())
            val centerX = (left + trackWidth * climaxMark).coerceIn(
                left + markerWidth / 2f,
                right - markerWidth / 2f,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.62f),
                topLeft = Offset(centerX - markerWidth / 2f, cy - h / 2f),
                size = Size(markerWidth, h),
                cornerRadius = radius,
            )
        }
        if (fractionNow > 0f) {
            val played = (right - left) * fractionNow
            drawRoundRect(
                color = Color.White.copy(alpha = activeAlpha * dim),
                topLeft = Offset(left, cy - h / 2f),
                size = Size(played.coerceAtLeast(h), h),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun MeloXTransportRow(
    playback: PlaybackUi,
    compact: Boolean,
    animationsOn: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onWake: () -> Unit,
) {
    val rowHeight = if (compact) 56.dp else 82.dp
    val buttonSize = if (compact) 48.dp else 64.dp
    val sideGlyph = if (compact) 26.dp else 34.dp
    Row(
        modifier = Modifier.fillMaxWidth().height(rowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        MeloXRawTransportButton(
            onClick = { onWake(); onPrevious() },
            contentDescription = "上一首",
            size = buttonSize,
        ) {
            CtIcon("skip-back", contentDescription = null, tint = MeloXWhite.copy(alpha = 0.96f), modifier = Modifier.size(sideGlyph), size = sideGlyph, style = MochiIconStyle.Filled)
        }
        Spacer(Modifier.weight(1f))
        MeloXPlayPauseButton(
            playback = playback,
            compact = compact,
            animationsOn = animationsOn,
            onClick = { onWake(); onToggle() },
        )
        Spacer(Modifier.weight(1f))
        MeloXRawTransportButton(
            onClick = { onWake(); onNext() },
            contentDescription = "下一首",
            size = buttonSize,
        ) {
            CtIcon("skip-forward", contentDescription = null, tint = MeloXWhite.copy(alpha = 0.96f), modifier = Modifier.size(sideGlyph), size = sideGlyph, style = MochiIconStyle.Filled)
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun MeloXRawTransportButton(
    onClick: () -> Unit,
    contentDescription: String,
    size: Dp,
    content: @Composable () -> Unit,
) {
    MochiIconButton(
        onClick = onClick,
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
        style = MochiButtonStyle.Text,
        colors = MeloXTextButtonColors(),
        size = size,
        content = content,
    )
}

/**
 * Raw white play/pause on a Mochi text-icon button: press grow/follow, haptic
 * and glow come from Mochi; the glyph swap is Mochi's magic-replace morph
 * (contour-paired spring + mid-blur) instead of a local scale dip.
 */
@Composable
private fun MeloXPlayPauseButton(
    playback: PlaybackUi,
    compact: Boolean,
    animationsOn: Boolean,
    onClick: () -> Unit,
) {
    val buttonSize = if (compact) 48.dp else 64.dp
    val glyphSize = if (compact) 36.dp else 48.dp
    val isPlaying = playback.isPlaying
    val buffering = playback.isBuffering && playback.error == null
    val description = when {
        buffering -> "正在缓冲"
        isPlaying -> "暂停"
        else -> "播放"
    }
    // No press grow / follow / spring-back on the transport glyph: Mochi's
    // default 1.08× press scale + 4dp follow + under-damped release makes the
    // icon "弹一下" on every tap, which fights the in-place glyph morph. Keep
    // only the press glow and haptics so play↔pause reads as one continuous
    // change. 44dp+ hit target is unchanged.
    val steadyPress = remember { MochiButtonDefaults.behavior(pressScale = 1f, follow = 0.dp) }
    MochiIconButton(
        onClick = onClick,
        modifier = Modifier.semantics { this.contentDescription = description },
        style = MochiButtonStyle.Text,
        colors = MeloXTextButtonColors(MeloXWhite),
        size = buttonSize,
        behavior = steadyPress,
    ) {
        // The morph stays composed even while buffering paints the spinner on
        // top: unmounting it for a short buffering phase reset the morph state,
        // so resuming from pause popped straight to the pause glyph instead of
        // morphing play→pause. Keep the spinner latched until playback actually
        // starts too, so the Ready→Playing callback pair cannot flash a bare
        // play glyph between spinner and morph.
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
            animationSpec = MochiMorphIconDefaults.Spring,
            label = "meloxPlayGlyphOffset",
        )
        Box(contentAlignment = Alignment.Center) {
            // Same magic-replace icon morph as Mochi's icon demo ("换一个"):
            // play (filled triangle) and pause (two bars) pair their contours
            // and morph in place with a mid-blur. The 1.2dp optical offset for
            // the play glyph rides the same spring so it never jumps at the
            // start of the morph.
            MochiMorphIcon(
                icon = rememberCtIcon(if (isPlaying) "pause" else "play", MochiIconStyle.Filled),
                tint = MeloXWhite,
                size = glyphSize,
                modifier = Modifier.graphicsLayer {
                    translationX = playOffset * 1.2.dp.toPx()
                    alpha = if (spinnerVisible) 0f else 1f
                },
            )
            if (spinnerVisible) {
                ui.feice.mochi.basic.MochiActivityIndicator(
                    size = glyphSize * 0.68f,
                    color = MeloXWhite,
                )
            }
        }
    }
}

@Composable
private fun MeloXVolumeRow(
    state: AppleUiState,
    vm: AppleViewModel,
    compact: Boolean,
    onWake: () -> Unit,
) {
    val volume = state.systemVolume
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = draft ?: volume.fraction
    val enabled = volume.available && !volume.fixed
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiIconButton(
            onClick = { onWake(); vm.toggleSystemMute() },
            modifier = Modifier
                .size(44.dp)
                .semantics { contentDescription = if (volume.audible) "静音" else "恢复音量" },
            enabled = enabled,
            style = MochiButtonStyle.Text,
            colors = MeloXTextButtonColors(MeloXWhite.copy(alpha = if (enabled) 0.60f else 0.30f)),
            size = 44.dp,
        ) {
            CtMorphIcon(
                name = if (volume.audible) "volume-1" else "volume-x",
                tint = MeloXWhite.copy(alpha = if (enabled) 0.60f else 0.30f),
                size = if (compact) 17.dp else 20.dp,
            )
        }
        Spacer(Modifier.width(2.dp))
        CtCapsuleSlider(
            fraction = shown,
            enabled = enabled,
            onValueChange = { value ->
                if (enabled) {
                    draft = value
                    vm.setSystemVolumeFraction(value)
                }
            },
            onDragStart = { draft = volume.fraction },
            onDragEnd = { draft = null },
            modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
            showThumb = false,
            activeColor = MeloXWhite.copy(alpha = 0.96f),
            inactiveColor = MeloXWhite.copy(alpha = 0.22f),
        )
        Spacer(Modifier.width(2.dp))
        MochiIconButton(
            onClick = { onWake(); vm.maximizeSystemVolume() },
            modifier = Modifier
                .size(44.dp)
                .semantics { contentDescription = "调到最大音量" },
            enabled = enabled && volume.currentStep < volume.maxStep,
            style = MochiButtonStyle.Text,
            colors = MeloXTextButtonColors(MeloXWhite.copy(alpha = if (enabled) 0.70f else 0.30f)),
            size = 44.dp,
        ) {
            CtIcon(
                name = "volume-2",
                contentDescription = null,
                tint = MeloXWhite.copy(alpha = if (enabled) 0.70f else 0.30f),
                modifier = Modifier.size(if (compact) 18.dp else 20.dp),
            )
        }
    }
}

@Composable
private fun MeloXPageSelector(
    state: AppleUiState,
    vm: AppleViewModel,
    panel: PlayerPanel,
    compact: Boolean,
    onWake: () -> Unit,
    onComments: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback = state.playback
    val queueExpanded = playback.queueOpen
    val timerExpanded = state.sleepTimerAnchor != null
    val commentSong = playback.currentSong
    LaunchedEffect(commentSong?.id, commentSong?.hash) { vm.ensureCommentCount(commentSong) }
    val commentCount = commentSong?.let { song ->
        state.comments
            .takeIf { it.songId == song.id && it.loaded && it.error == null && it.available }
            ?.totalCount
            ?: state.commentCounts[song.id]
    }
    val commentCountBadge = commentCount?.takeIf { it > 0 }?.let(::formatCommentCount)
    Row(
        modifier = modifier.fillMaxWidth().height(if (compact) 44.dp else 50.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MeloXPageButton(
            selected = panel == PlayerPanel.COMMENTS,
            contentDescription = if (commentCountBadge != null) "评论 · $commentCountBadge 条" else "评论",
            size = if (compact) 44.dp else 48.dp,
            glyph = if (compact) 18.dp else 22.dp,
            textBadge = commentCountBadge,
            onClick = { onWake(); onComments() },
        ) {
            CtIcon("message-circle", contentDescription = null, modifier = Modifier.size(if (compact) 18.dp else 21.dp))
        }
        val playbackMode = queuePlaybackMode(playback.shuffle, playback.repeatMode)
        MochiPopoverBox(
            expanded = queueExpanded,
            onExpandedChange = { expanded -> if (!expanded) vm.closeQueue() },
            popover = {
                QueuePanelContent(state, vm, Modifier.fillMaxWidth())
            },
            anchor = {
                MeloXPageButton(
                    selected = queueExpanded,
                    contentDescription = if (playbackMode == QueuePlaybackMode.ORDER) {
                        "播放队列 · ${playback.queue.size} 首"
                    } else {
                        "播放队列 · ${playback.queue.size} 首 · ${playbackMode.label}"
                    },
                    size = if (compact) 44.dp else 48.dp,
                    glyph = if (compact) 18.dp else 22.dp,
                    badge = playbackMode.badgeIconName,
                    onClick = {
                        onWake()
                        if (queueExpanded) vm.closeQueue() else vm.openQueue()
                    },
                ) {
                    CtIcon("list-music", contentDescription = null, modifier = Modifier.size(if (compact) 18.dp else 21.dp))
                }
            },
        )
        MochiPopoverBox(
            expanded = timerExpanded,
            onExpandedChange = { expanded -> if (!expanded) vm.closeSleepTimerPanel() },
            popover = {
                PlayerSleepTimerPanel(state, vm, Modifier.fillMaxWidth())
            },
            anchor = {
                MeloXPageButton(
                    selected = timerExpanded,
                    contentDescription = sleepTimerButtonDescription(state.sleepTimer),
                    size = if (compact) 44.dp else 48.dp,
                    glyph = if (compact) 18.dp else 22.dp,
                    dot = state.sleepTimer.active,
                    onClick = {
                        onWake()
                        if (timerExpanded) vm.closeSleepTimerPanel() else vm.toggleSleepTimerPanel()
                    },
                ) {
                    CtIcon(
                        name = "timer",
                        contentDescription = null,
                        modifier = Modifier
                            .size(if (compact) 18.dp else 21.dp)
                            .mochiSymbolEffect(MochiSymbolEffect.Pulse, isActive = state.sleepTimer.active),
                    )
                }
            },
        )
    }
}

/**
 * MeloX selector: unselected keys are raw white glyphs; the selected page
 * grows a soft white glass disc (about 80% of the 48dp hit target) and the
 * glyph flips to deep ink. Selection/press both use restrained springs.
 */
@Composable
private fun MeloXPageButton(
    selected: Boolean,
    contentDescription: String,
    size: Dp,
    glyph: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    badge: String? = null,
    textBadge: String? = null,
    dot: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Mochi icon button: unselected keys are transparent text buttons with raw
    // white glyphs; the selected key grows Mochi's soft white container disc
    // with ink glyphs. Selection bounce is Mochi's symbol bounce effect.
    val buttonColors = if (selected) {
        MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
            container = MeloXWhite.copy(alpha = 0.86f),
            content = MeloXInk.copy(alpha = 0.88f),
            pressedContainer = MeloXInk.copy(alpha = 0.08f),
            glow = Color.White.copy(alpha = 0.20f),
        )
    } else {
        MeloXTextButtonColors(MeloXWhite.copy(alpha = 0.90f))
    }
    Box(
        modifier = modifier.size(size).mochiSymbolEffect(MochiSymbolEffect.Bounce(), trigger = selected),
        contentAlignment = Alignment.Center,
    ) {
        MochiIconButton(
            onClick = onClick,
            modifier = Modifier.semantics {
                this.contentDescription = contentDescription
                this.selected = selected
            },
            style = if (selected) MochiButtonStyle.Tonal else MochiButtonStyle.Text,
            colors = buttonColors,
            size = size,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides buttonColors.content,
                androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(color = buttonColors.content),
            ) {
                content()
            }
        }
        badge?.let { badgeName ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (selected) MeloXInk.copy(alpha = 0.85f) else MeloXWhite.copy(alpha = 0.90f))
                    .border(
                        1.dp,
                        if (selected) MeloXWhite.copy(alpha = 0.9f) else MeloXInk.copy(alpha = 0.30f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CtMorphIcon(
                    name = badgeName,
                    tint = if (selected) MeloXWhite.copy(alpha = 0.90f) else MeloXInk.copy(alpha = 0.80f),
                    size = 11.dp,
                )
            }
        }
        textBadge?.let { label ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .heightIn(min = 16.dp)
                    .widthIn(min = 16.dp)
                    .clip(CircleShape)
                    .background(if (selected) MeloXInk.copy(alpha = 0.85f) else MeloXWhite.copy(alpha = 0.90f))
                    .border(
                        1.dp,
                        if (selected) MeloXWhite.copy(alpha = 0.9f) else MeloXInk.copy(alpha = 0.30f),
                        CircleShape,
                    )
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                CtText(
                    text = label,
                    style = AppleType.caption.copy(
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (selected) MeloXWhite.copy(alpha = 0.90f) else MeloXInk.copy(alpha = 0.80f),
                    maxLines = 1,
                )
            }
        }
        if (dot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (selected) MeloXInk.copy(alpha = 0.85f) else MeloXWhite)
                    .border(1.dp, if (selected) MeloXWhite.copy(alpha = 0.9f) else MeloXInk.copy(alpha = 0.30f), CircleShape),
            )
        }
    }
}

@Composable
private fun MeloXPlaybackError(
    error: PlaybackFailure?,
    onRetry: () -> Unit,
    onLogin: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (error == null) return
    val isLogin = error.code.contains("RELOGIN") || error.code.contains("VERIFICATION") || error.code == "UNAUTHENTICATED"
    val isEntitlement = error.code == "PLAYBACK_NOT_ENTITLED"
    val actionLabel = if (isLogin) "去登录" else if (isEntitlement) "音质设置" else "重试"
    val action = when {
        isLogin -> onLogin
        isEntitlement -> onSettings
        else -> onRetry
    }
    val shape = MochiRoundedRectangle(22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xE61B2937))
            .border(1.dp, MeloXWhite.copy(alpha = 0.16f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CtIcon("circle-alert", contentDescription = null, tint = MeloXWhite.copy(alpha = 0.88f), modifier = Modifier.padding(top = 1.dp).size(19.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            CtText(
                if (isLogin) "请先登录酷狗账号" else if (isEntitlement) "当前音质暂不可用" else "这首歌暂时无法播放",
                style = AppleType.caption.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = MeloXWhite,
            )
            Spacer(Modifier.height(3.dp))
            CtText(
                error.message,
                style = AppleType.caption.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = MeloXWhite.copy(alpha = 0.74f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MeloXWhite.copy(alpha = 0.15f))
                .border(0.8.dp, MeloXWhite.copy(alpha = 0.22f), CircleShape)
                .clickable(onClick = action)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            CtText(actionLabel, style = AppleType.micro.copy(fontSize = 12.sp), color = MeloXWhite)
        }
    }
}
