package com.cleartune.music.apple

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSegmentedDefaults
import ui.feice.mochi.basic.MochiTabBarColors
import ui.feice.mochi.basic.MochiTabRow
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.theme.MochiColorScheme
import ui.feice.mochi.theme.darkColorScheme
import ui.feice.mochi.theme.lightColorScheme

/**
 * Bridges WuKu's warm runtime palette into the Mochi component library
 * (Apache-2.0, io.github.feice11:mochi-compose). Mochi components read their
 * colour roles from MochiTheme, so mapping every role onto [AppleColors] keeps
 * imported menus/controls on the same warm surfaces as the rest of the app
 * while their motion comes straight from Mochi itself.
 */
@Composable
internal fun rememberMochiColorScheme(colors: AppleColors): MochiColorScheme = remember(colors) {
    val base = if (colors.dark) {
        darkColorScheme(keyColor = colors.accent)
    } else {
        lightColorScheme(keyColor = colors.accent)
    }
    val elevated = colors.backgroundElevated
    fun opaque(c: Color): Color = c.compositeOver(elevated)
    // Mochi's light surface ladder is bright-to-dim (Lowest = white cards and
    // segmented thumbs, Container = grouped canvas, Highest = pressed fills).
    // Derive the same monotonic ladder from the warm runtime palette so cards,
    // bar buttons and segmented thumbs read as near-white warm surfaces instead
    // of inheriting the cover-tinted page wash.
    val lightLowest = mixColors(Color.White, elevated, 0.35f)
    val lightLow = mixColors(lightLowest, colors.background, 0.14f)
    val lightContainer = mixColors(lightLowest, colors.background, 0.30f)
    val lightHigh = mixColors(lightLowest, colors.background, 0.48f)
    val lightHighest = mixColors(lightLowest, colors.background, 0.66f)
    val darkLow = mixColors(colors.background, elevated, 0.55f)
    val lowest = if (colors.dark) colors.background else lightLowest
    val low = if (colors.dark) darkLow else lightLow
    val container = if (colors.dark) elevated else lightContainer
    val high = if (colors.dark) opaque(colors.surface2) else lightHigh
    val highest = if (colors.dark) opaque(colors.surface3) else lightHighest
    val bright = if (colors.dark) opaque(colors.surface3) else lightLowest
    val dim = colors.background
    val onAccent = if (colors.dark) colors.onAccent else Color.White
    val accentContainer = colors.accent.copy(alpha = if (colors.dark) 0.22f else 0.14f).compositeOver(elevated)
    base.copy(
        primary = colors.accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = colors.accent,
        secondary = colors.accentSecondary,
        onSecondary = onAccent,
        secondaryContainer = accentContainer,
        onSecondaryContainer = colors.textPrimary,
        tertiary = colors.gold,
        onTertiary = onAccent,
        background = colors.background,
        onBackground = colors.textPrimary,
        surface = elevated,
        onSurface = colors.textPrimary,
        surfaceVariant = opaque(colors.surface),
        onSurfaceVariant = colors.textSecondary,
        surfaceContainerLowest = lowest,
        surfaceContainerLow = low,
        surfaceContainer = container,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
        surfaceBright = bright,
        surfaceDim = dim,
        surfaceTint = colors.accent,
        outline = opaque(colors.divider),
        outlineVariant = opaque(colors.divider),
        error = colors.favorite,
        onError = Color.White,
        errorContainer = colors.warningSurface,
        onErrorContainer = colors.warningText,
        inverseSurface = if (colors.dark) opaque(colors.surface3) else colors.textPrimary,
        inverseOnSurface = if (colors.dark) colors.textPrimary else Color.White,
        scrim = Color.Black,
        shadow = Color.Black,
    )
}

/**
 * Bridges WuKu's [AppleToast] state onto Mochi's window-level toast host
 * (top capsule, in-place morph when replaced, hold to pause, swipe-up dismiss,
 * undo ring). Mochi owns the on-screen countdown and dismissal so the ring
 * always reaches its end; the ViewModel only publishes the toast and the undo
 * action, and is told when a re-created bridge finds the toast expired.
 */
@Composable
internal fun MochiToastBridge(toast: AppleToast?, onAction: () -> Unit, onExpired: () -> Unit) {
    val state = rememberMochiToastState()
    val currentOnAction by rememberUpdatedState(onAction)
    val currentOnExpired by rememberUpdatedState(onExpired)
    val shownIds = remember { mutableSetOf<Long>() }
    LaunchedEffect(toast?.id) {
        val t = toast
        when {
            t == null -> state.dismiss()
            else -> {
                val firstShow = shownIds.add(t.id)
                val remaining = remainingToastMillis(t, SystemClock.elapsedRealtime(), firstShow)
                if (remaining <= 0L) {
                    state.dismiss()
                    currentOnExpired()
                } else if (!t.actionLabel.isNullOrBlank()) {
                    state.showUndo(
                        title = t.title,
                        actionLabel = t.actionLabel!!,
                        durationMillis = remaining,
                    ) { currentOnAction() }
                } else {
                    state.show(title = t.title, durationMillis = remaining)
                }
            }
        }
    }
    MochiToastHost(state = state)
}

/** Full duration on first display; remaining time when a rebuilt bridge resumes an existing toast. */
internal fun remainingToastMillis(toast: AppleToast, nowElapsedMs: Long, firstShow: Boolean): Long {
    val duration = toast.durationMillis.coerceAtLeast(0L)
    if (firstShow || toast.createdAtMs <= 0L) return duration
    val elapsed = (nowElapsedMs - toast.createdAtMs).coerceAtLeast(0L)
    return (duration - elapsed).coerceAtLeast(0L)
}

/**
 * Mochi's segmented control with the same `(value, label)` option list shape
 * used across 无酷. Fills the available width when given one; equal-width
 * segments, drag-to-scrub, gel stretch, rubber-band overscroll and press glow
 * all come from the Mochi library.
 */
@Composable
internal fun <T> MochiSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    if (options.isEmpty()) return
    val items = remember(options) { persistentListOf(*options.map { it.second }.toTypedArray()) }
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val behavior = remember(compact) {
        if (compact) {
            MochiSegmentedDefaults.behavior(height = 32.dp, segmentPadding = 12.dp, pressScale = 1.10f)
        } else {
            MochiSegmentedDefaults.behavior()
        }
    }
    // iOS-like neutral track with a clearly raised bright thumb. In dark mode
    // Mochi's default track (onSurface 24% over the container) ended up lighter
    // than the default surfaceBright thumb, inverting the selected state, so
    // both modes derive an explicit track/thumb contrast from the warm scheme.
    val scheme = ui.feice.mochi.theme.MochiTheme.colorScheme
    val colors = if (scheme.isDark) {
        MochiSegmentedDefaults.colors(
            track = mixColors(scheme.surfaceContainer, scheme.onSurface, 0.08f),
            thumb = mixColors(scheme.surfaceContainer, Color.White, 0.34f),
            selectedContent = Color.White,
            content = scheme.onSurface.copy(alpha = 0.72f),
        )
    } else {
        MochiSegmentedDefaults.colors(
            track = mixColors(scheme.surfaceContainer, scheme.onSurface, 0.10f),
            thumb = Color.White,
            selectedContent = scheme.onSurface,
            content = scheme.onSurface.copy(alpha = 0.62f),
        )
    }
    MochiSegmentedControl(
        selectedIndex = selectedIndex,
        onSelect = { index -> options.getOrNull(index)?.let { onSelect(it.first) } },
        items = items,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        behavior = behavior,
    )
}

/** Mochi's underlined page tabs (settings categories etc.). */
@Composable
internal fun CtMochiTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    colors: MochiTabBarColors? = null,
) {
    val tabs = remember(labels) { persistentListOf(*labels.toTypedArray()) }
    if (colors != null) {
        MochiTabRow(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier.fillMaxWidth(),
            scrollable = scrollable,
            colors = colors,
        )
    } else {
        MochiTabRow(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier.fillMaxWidth(),
            scrollable = scrollable,
        )
    }
}
