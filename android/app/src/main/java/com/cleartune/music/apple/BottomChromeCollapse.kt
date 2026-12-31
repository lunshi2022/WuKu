package com.cleartune.music.apple

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Per-gesture direction reader for the collapsing bottom chrome.
 *
 * [dy] is the signed amount the page actually scrolled: positive means the
 * content moved toward its end (the finger travelled upward, which folds the
 * chrome), negative means the content moved back toward its start (which
 * unfolds it). The first movement beyond touch slop locks the primary axis, so
 * a horizontal carousel or a slightly diagonal tap never nudges the chrome.
 * Once a direction is chosen, a reversal is measured from the furthest point
 * reached in the old direction; small pointer jitter therefore cannot flip the
 * state. Only a genuine reverse travel past touch slop does.
 */
internal class BottomChromeScrollIntent(private val touchSlop: Float) {
    private var totalX = 0f
    private var totalY = 0f
    private var horizontal = false
    private var lastIntent: Boolean? = null
    private var extremeY = 0f

    fun addDelta(dx: Float, dy: Float): Boolean? {
        if (horizontal) return null
        totalX += dx
        totalY += dy
        val previous = lastIntent
        if (previous == null) {
            if (totalX * totalX + totalY * totalY <= touchSlop * touchSlop) return null
            if (abs(totalX) >= abs(totalY)) {
                horizontal = true
                return null
            }
            extremeY = totalY
            return (totalY > 0f).also { lastIntent = it }
        }
        if (previous) {
            if (totalY > extremeY) extremeY = totalY
            if (extremeY - totalY > touchSlop) {
                extremeY = totalY
                lastIntent = false
                return false
            }
        } else {
            if (totalY < extremeY) extremeY = totalY
            if (totalY - extremeY > touchSlop) {
                extremeY = totalY
                lastIntent = true
                return true
            }
        }
        return null
    }

    fun reset() {
        totalX = 0f
        totalY = 0f
        horizontal = false
        lastIntent = null
        extremeY = 0f
    }
}

/**
 * One reversible spring for the dock, the detached search control and the
 * mini player. A new intent retargets the same [Animatable] instead of
 * starting a separate clock, so an interrupted collapse can spring straight
 * back without either surface getting out of step.
 */
@Stable
internal class BottomChromeCollapseState(
    private val scope: CoroutineScope,
    touchSlop: Float,
) {
    private val animation = Animatable(0f)
    private val scrollIntent = BottomChromeScrollIntent(touchSlop)
    private var job: Job? = null

    /** What the chrome is heading toward; [progress] is where it is drawn now. */
    var targetCollapsed by mutableStateOf(false)
        private set

    /** 0 = expanded dock, 1 = compact controls around the mini player. */
    val progress: Float get() = animation.value

    fun resetScrollGesture() = scrollIntent.reset()

    fun onPageScroll(dx: Float, dy: Float, animationsOn: Boolean) {
        val decision = scrollIntent.addDelta(dx, dy) ?: return
        setCollapsed(decision, animationsOn)
    }

    fun setCollapsed(collapsed: Boolean, animationsOn: Boolean) {
        if (targetCollapsed == collapsed) return
        targetCollapsed = collapsed
        job?.cancel()
        val target = if (collapsed) 1f else 0f
        job = scope.launch {
            if (animationsOn) {
                animation.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = 380f,
                        visibilityThreshold = 0.001f,
                    ),
                )
            } else {
                animation.snapTo(target)
            }
        }
    }
}

@Composable
internal fun rememberBottomChromeCollapseState(): BottomChromeCollapseState {
    val scope = rememberCoroutineScope()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    return remember(scope, touchSlop) { BottomChromeCollapseState(scope, touchSlop) }
}

/**
 * Feeds only the page's own consumed vertical drag to [state], and clears the
 * direction memory on every new pointer gesture. Nested vertical lists keep
 * their events inside the page; only travel that the page-level scrollable
 * actually consumed reaches this connection. Fling momentum is ignored so a
 * bounce at either edge cannot flip the chrome by itself.
 */
@Composable
internal fun Modifier.bottomChromeCollapseSource(
    state: BottomChromeCollapseState,
    enabled: Boolean,
    animationsOn: Boolean,
): Modifier {
    val latestEnabled = rememberUpdatedState(enabled)
    val latestAnimations = rememberUpdatedState(animationsOn)
    val connection = remember(state) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && latestEnabled.value && consumed.y != 0f) {
                    // Nested-scroll deltas are negative while the finger travels
                    // upward. Flip the sign so the intent reader can use the
                    // more natural "positive = toward the end of the page".
                    state.onPageScroll(consumed.x, -consumed.y, latestAnimations.value)
                }
                return Offset.Zero
            }
        }
    }
    return this
        .nestedScroll(connection)
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.resetScrollGesture()
            }
        }
}
