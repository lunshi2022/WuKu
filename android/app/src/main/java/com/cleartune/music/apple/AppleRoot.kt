package com.cleartune.music.apple

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.content.MochiBlurTransitions
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.cleartune.music.designsystem.CtDefaults
import com.cleartune.music.designsystem.GlassFinish
import com.cleartune.music.designsystem.LiquidGlassPolicy
import com.cleartune.music.designsystem.liquidBackdropSource
import com.cleartune.music.designsystem.rememberLiquidBackdrop

@Composable
fun ClearTuneAppleRoot(vm: AppleViewModel, brandSplash: Boolean = false) {
    val state by vm.state.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val systemAnimationScale = rememberSystemAnimationScale()
    val motionEnabled = MotionPolicy.isMotionEnabled(state.settings.liveMotion, systemAnimationScale)
    val playbackMotionActive = rememberPlaybackMotionActive(motionEnabled, state.playback)
    val dark = when (state.settings.appearance) {
        AppleAppearance.DUSK -> true
        AppleAppearance.FLUID -> false
        AppleAppearance.SYSTEM -> systemDark
    }
    // Cold-start brand overlay: only for a fresh task launch, never replayed
    // on Activity recreation or returning from the background, and skipped
    // entirely when the system asks for no animations.
    var brandSplashFinished by rememberSaveable { mutableStateOf(false) }
    val showBrandSplash = BrandSplashPolicy.shouldShow(
        freshLaunch = brandSplash && !brandSplashFinished,
        animationsOn = systemAnimationScale > 0f,
    )
    // The home is usable once the daily feed settled (data or error); the
    // splash waits on this instead of a fixed timer.
    val homeReady = !state.dailyLoading
    val view = LocalView.current
    SideEffect {
        if (!view.isInEditMode) {
            val window = view.context.findHostActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            window.isNavigationBarContrastEnforced = false
        }
    }

    val context = LocalContext.current
    // Feed refresh without a header button: revalidate when returning to the
    // foreground, and once a minute while visible so a date rollover while the
    // app stays open is picked up shortly after midnight.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, vm) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.onAppForeground()
            while (isActive) {
                delay(RefreshPolicy.FOREGROUND_CHECK_INTERVAL_MS)
                vm.refreshIfStale()
            }
        }
    }
    // Only the full player is rotation-capable (landscape two-pane). Every
    // other surface keeps the manifest's portrait default. FULL_USER follows
    // the device/user rotation preference without forcing a rotation by itself.
    LaunchedEffect(context, state.playback.playerOpen) {
        val host = context.findHostActivity() ?: return@LaunchedEffect
        host.requestedOrientation = if (state.playback.playerOpen) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(state.playback.queue.isNotEmpty()) {
        if (state.playback.queue.isNotEmpty() && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    BackHandler(enabled = state.playback.playerOpen) {
        // Back inside the immersive lyrics page (portrait or landscape) first
        // returns to the ordinary song stage instead of dismissing the whole
        // player from the cascading lyric view.
        if (state.playback.lyricsOpen) vm.closeLyrics() else vm.closePlayer()
    }
    BackHandler(enabled = state.playback.queueOpen && !state.playback.playerOpen) { vm.closeQueue() }
    val personalLayerVisible = state.personal.open || state.personal.officialRankingOpen
    BackHandler(enabled = personalLayerVisible && !state.settingsOpen) {
        when {
            state.personal.officialRankingOpen -> vm.closeOfficialRanking()
            else -> vm.closePersonalCenter()
        }
    }
    BackHandler(enabled = state.settingsOpen) { vm.closeSettings() }
    BackHandler(enabled = state.detailRoute != null && !state.playback.playerOpen && state.qr == null && !state.settingsOpen) { vm.backFromDetail() }
    BackHandler(enabled = state.librarySubPage != null && state.detailRoute == null && !state.playback.playerOpen && state.qr == null && !state.settingsOpen) { vm.closeLibrarySubPage() }
    BackHandler(enabled = state.lyricSheetOpen) { vm.closeLyricAppearance() }

    val ambientUrl = ambientArtUrl(state)
    val fullPlayerVisible = state.playback.playerOpen && state.playback.currentSong != null
    SideEffect {
        view.keepScreenOn = shouldKeepScreenOn(
            enabled = state.settings.keepScreenOn,
            playerVisible = fullPlayerVisible,
            hasSong = state.playback.currentSong != null,
            isPlaying = state.playback.isPlaying,
            isBuffering = state.playback.isBuffering,
        )
    }
    // Shared clock for folding the dock and sinking the live mini player into
    // the compact row. It only follows page-level scroll while the top-level
    // chrome is really visible; navigation, overlays and the full player all
    // return it to the expanded dock (instantly when system animations are off).
    val chromeCollapse = rememberBottomChromeCollapseState()
    // Keeps the search category and list position while a detail page is on
    // top, so Back returns to the same tab and scroll offset.
    val searchPageState = rememberSaveableStateHolder()
    val collapseAllowed = state.detailRoute == null && state.librarySubPage == null && state.playback.currentSong != null &&
        !fullPlayerVisible && !personalLayerVisible && !state.settingsOpen &&
        !state.playback.queueOpen && !state.lyricSheetOpen &&
        state.qr == null
    LaunchedEffect(state.tab, state.detailRoute) {
        chromeCollapse.setCollapsed(false, systemAnimationScale > 0f)
    }
    LaunchedEffect(collapseAllowed) {
        if (!collapseAllowed) chromeCollapse.setCollapsed(false, systemAnimationScale > 0f)
    }
    val heroGeometry = remember { PlayerHeroGeometry() }
    val playerDismiss = remember { PlayerDismissState() }
    val morphSpec: androidx.compose.animation.core.FiniteAnimationSpec<Float> = if (systemAnimationScale > 0f) {
        // One spring carries the capsule open and reverses from its live value
        // when the user goes back mid-flight; geometry itself is clamped.
        spring(dampingRatio = 0.88f, stiffness = 300f, visibilityThreshold = 0.0005f)
    } else {
        snap()
    }
    val morphProgress = animateFloatAsState(
        targetValue = if (fullPlayerVisible) 1f else 0f,
        animationSpec = morphSpec,
        label = "playerMorphProgress",
    )
    // Keep Now Playing composed until a closing spring has actually reached the
    // dock. An open-then-close within one frame never starts a stale overlay.
    // This derived boolean changes only at the endpoints, so the whole root
    // does not recompose on every morph frame; the hero owns that clock.
    val activeSongId = state.playback.currentSong?.id
    val playerScenePresent by remember(activeSongId, fullPlayerVisible) {
        derivedStateOf {
            activeSongId != null && (fullPlayerVisible || morphProgress.value > 0.0005f)
        }
    }
    // The drag offset only exists while the full player is on screen. Once a
    // close morph lands (including an instant close with motion disabled),
    // the next open must start from zero.
    LaunchedEffect(playerScenePresent) {
        if (!playerScenePresent) {
            playerDismiss.offsetPx = 0f
            playerDismiss.immersiveChromeHidden = false
            playerDismiss.floatingPanelOpen = false
        }
    }
    // Keep sampling the page for the floating dock/mini player until Now
    // Playing is actually opaque over them, and begin sampling again as soon
    // as a close starts. Otherwise the mini player and dock fall back to their
    // opaque static paint under the fading player, then visibly snap to live
    // glass once playerScenePresent finally flips at the end of the morph.
    val playerChromeOpaque by remember(fullPlayerVisible, morphProgress) {
        derivedStateOf {
            isPlayerChromeOpaque(fullPlayerVisible, morphProgress.value)
        }
    }
    CompositionLocalProvider(
        LocalSystemAnimationScale provides systemAnimationScale,
        com.cleartune.music.designsystem.LocalCtMotionEnabled provides (systemAnimationScale > 0f),
        com.cleartune.music.designsystem.LocalCtBlurEnabled provides state.settings.glassBlur,
    ) {
        ClearTuneAppleTheme(state.settings, ambientUrl) {
            val colors = LocalAppleColors.current
            // 无酷 samples the page for the floating dock/mini player
            // through its own Backdrop liquid optics (vibrancy + light blur +
            // lens refraction + highlight). 无酷 is Android 14+, so an
            // enabled preference is always real refraction; switched off it
            // falls back to the static frosted panel.
            val finish = LiquidGlassPolicy.finishFor(state.settings.glassBlur, Build.VERSION.SDK_INT)
            val canGlass = isLiveBackdropRequested(finish, playerChromeOpaque)
            val rawBackdrop = rememberLiquidBackdrop()
            val backdrop = rawBackdrop.takeIf { canGlass }
            var glassOverlayHeightPx by remember { mutableIntStateOf(0) }
            val glassBottomInset = with(LocalDensity.current) { glassOverlayHeightPx.toDp() }

            CompositionLocalProvider(LocalGlassBottomInset provides glassBottomInset) {
                ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll {
                Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
                    // One unblurred recording of the atmosphere and page for the
                    // floating dock surfaces; the home page and its dynamic
                    // FluidBackdrop wash are unchanged.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidBackdropSource(rawBackdrop, enabled = canGlass),
                    ) {
                        // Never remove this wash for the full player: its frame
                        // clock keeps painting beneath the lightening chrome so
                        // the way back to the dock cannot flash a black root.
                        FluidBackdrop(
                            url = ambientUrl,
                            colors = colors,
                            motion = motionEnabled,
                            playing = playbackMotionActive,
                            intensity = snapAmbientIntensity(state.settings.ambientIntensity),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .bottomChromeCollapseSource(
                                    state = chromeCollapse,
                                    enabled = collapseAllowed,
                                    animationsOn = systemAnimationScale > 0f,
                                ),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = CtDefaults.maxContentWidth)
                                        .fillMaxWidth()
                                        .fillMaxHeight(),
                                ) {
                                    if (state.detailRoute != null) {
                                        DetailScreen(state, vm)
                                    } else if (state.librarySubPage != null) {
                                        LibrarySubPageScreen(state, vm)
                                    } else {
                                        // Top-level tab content used to hard-swap while
                                        // the dock pill sprang, which read as a flash.
                                        MochiBlurCrossfade(
                                            targetState = state.tab,
                                            modifier = Modifier.fillMaxSize(),
                                            transition = MochiBlurTransitions.Replace,
                                            contentAlignment = Alignment.Center,
                                        ) { tab ->
                                            when (tab) {
                                                AppleTab.LISTEN_NOW -> ListenNowScreen(state, vm)
                                                AppleTab.BROWSE -> BrowseScreen(state, vm)
                                                AppleTab.LIBRARY -> LibraryScreen(state, vm)
                                                AppleTab.SEARCH -> searchPageState.SaveableStateProvider("search") {
                                                    SearchScreen(state, vm)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // The mini player and dock float over the full-height page, so
                    // scrolled rows really pass beneath their local glass bounds.
                    Box(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .onSizeChanged { glassOverlayHeightPx = it.height },
                    ) {
                        LiquidFloatingChrome(
                            state = state,
                            vm = vm,
                            geometry = heroGeometry,
                            motionEnabled = motionEnabled,
                            collapseState = chromeCollapse,
                            backdrop = backdrop,
                            finish = finish,
                        )
                    }
                    if (playerScenePresent) {
                        // Vivid wash and controls lighten in over the still
                        // running root wash. The cover/title are intentionally
                        // absent here: PlayerHeroLayer is their only live owner.
                        FullPlayerChrome(morphProgress) {
                            NowPlayingScreenNext(
                                state = state,
                                vm = vm,
                                geometry = heroGeometry,
                                dismiss = playerDismiss,
                                contentAlpha = {
                                    ((morphProgress.value - 0.68f) / 0.27f).coerceIn(0f, 1f)
                                },
                            )
                        }
                    }
                    if (state.playback.currentSong != null) {
                        PlayerHeroLayer(state, heroGeometry, morphProgress, motionEnabled, playerDismiss)
                    }
                    // "我的" is an overlay above the current tab (including the full
                    // official listening board opened from it).
                    if (state.personal.open || state.personal.officialRankingOpen) {
                        PersonalCenterOverlay(state, vm)
                    }
                    AppleOverlays(state = state, vm = vm)
                    if (showBrandSplash) {
                        CtBrandSplash(
                            homeReady = homeReady,
                            onFinished = { brandSplashFinished = true },
                        )
                    }
                }
                }
            }
        }
    }
}

/** Cover-derived artwork that drives the shared warm fluid wash. */
internal fun ambientArtUrl(state: AppleUiState): String =
    state.playback.currentSong?.coverUrl?.takeIf { it.isNotBlank() }
        ?: when (val route = state.detailRoute) {
            is DetailRoute.Chart -> route.coverUrl
            is DetailRoute.RemotePlaylist -> state.detailMeta?.coverUrl?.takeIf { it.startsWith("http") }
                ?: route.playlist.coverUrl.takeIf { it.startsWith("http") }
                ?: state.detailSongs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl
            is DetailRoute.CollectedPlaylist -> route.playlist.coverUrl.takeIf { it.startsWith("http") }
                ?: state.detailSongs.firstOrNull { it.coverUrl.startsWith("http") }?.coverUrl
            is DetailRoute.PopularPicks -> state.detailSongs.firstOrNull()?.coverUrl
            is DetailRoute.Artist -> state.detailArtist?.avatarUrl ?: route.avatarUrl
            is DetailRoute.Album -> state.detailAlbum?.coverUrl ?: route.coverUrl
            else -> null
        }?.takeIf { it.isNotBlank() }
        ?: state.daily?.items?.firstOrNull()?.coverUrl.orEmpty()

/** Applies the opening/closing chrome alpha in the draw phase only. */
@Composable
private fun FullPlayerChrome(progress: State<Float>, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().graphicsLayer {
            alpha = ((progress.value - PLAYER_CHROME_FADE_IN_START) /
                (PLAYER_CHROME_OPAQUE_PROGRESS - PLAYER_CHROME_FADE_IN_START)).coerceIn(0f, 1f)
        },
    ) {
        content()
    }
}

internal const val PLAYER_CHROME_FADE_IN_START = 0.025f
internal const val PLAYER_CHROME_OPAQUE_PROGRESS = 0.325f

/** True only while the full player chrome is fully opaque over the home chrome. */
internal fun isPlayerChromeOpaque(fullPlayerVisible: Boolean, progress: Float): Boolean =
    fullPlayerVisible && progress >= PLAYER_CHROME_OPAQUE_PROGRESS

/**
 * The dock/mini player should stay on live glass whenever they can be seen:
 * at rest on home, during the opening fade-in before the player is opaque,
 * and for the whole closing morph. Turning sampling off exactly when the
 * player becomes opaque (and back on when a close starts) is what prevents
 * the static-fallback paint from flashing into real glass at the end.
 */
internal fun isLiveBackdropRequested(finish: GlassFinish, chromeOpaque: Boolean): Boolean =
    finish != GlassFinish.STATIC && !chromeOpaque

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
