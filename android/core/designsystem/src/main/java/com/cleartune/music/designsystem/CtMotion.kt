package com.cleartune.music.designsystem

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.compositionLocalOf
import kotlin.math.PI
import kotlin.math.pow

/**
 * Shared spring tiers. Period (response, seconds) decides speed; damping ratio
 * decides overshoot. Spatial motion may rebound slightly; colour, alpha, blur,
 * clip and radii stay critically damped so they never overshoot.
 */
enum class CtMotionTier(val responseSeconds: Float, val dampingRatio: Float) {
    /** Whole-page moves and surfaces that must not flash the root behind them. */
    Page(0.42f, 1.00f),

    /** Panels, sheets and dialogs presenting over content. */
    Present(0.42f, 0.86f),

    /** Menus, popovers and small floating surfaces. */
    Pop(0.36f, 0.78f),

    /** Segmented thumbs, switches, sliders and controls moving to a new value. */
    Control(0.34f, 0.86f),

    /** Collapse, layout height and exact landing. */
    Settle(0.28f, 1.00f),

    /** Short dismissals and quick menu content settling. */
    QuickSettle(0.16f, 1.00f),

    /** Selection feedback and elastic separation. */
    Bounce(0.34f, 0.55f),

    /** Finger-down press deformation. */
    PressDown(0.22f, 0.62f),

    /** Release recovery after a press. */
    PressRelease(0.38f, 0.62f),
}

object CtMotion {
    /** Stiffness matching an undamped period of [responseSeconds] with mass 1. */
    fun stiffnessFor(responseSeconds: Float): Float {
        val safe = responseSeconds.coerceAtLeast(0.01f)
        val omega = (2.0 * PI / safe).toFloat()
        return omega.pow(2)
    }

    fun <T> spec(tier: CtMotionTier, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = tier.dampingRatio,
            stiffness = stiffnessFor(tier.responseSeconds),
            visibilityThreshold = visibilityThreshold,
        )

    val Page: FiniteAnimationSpec<Float> = spec(CtMotionTier.Page, 0.5f)
    val Present: FiniteAnimationSpec<Float> = spec(CtMotionTier.Present, 0.5f)
    val Pop: FiniteAnimationSpec<Float> = spec(CtMotionTier.Pop, 0.5f)
    val Control: FiniteAnimationSpec<Float> = spec(CtMotionTier.Control, 0.5f)
    val Settle: FiniteAnimationSpec<Float> = spec(CtMotionTier.Settle, 0.5f)
    val QuickSettle: FiniteAnimationSpec<Float> = spec(CtMotionTier.QuickSettle, 0.5f)
    val Bounce: FiniteAnimationSpec<Float> = spec(CtMotionTier.Bounce, 0.5f)
    val PressDown: FiniteAnimationSpec<Float> = spec(CtMotionTier.PressDown, 0.5f)
    val PressRelease: FiniteAnimationSpec<Float> = spec(CtMotionTier.PressRelease, 0.5f)

    /**
     * Restrained fade + slight horizontal drift for swapping large page bodies
     * such as top-level tabs or a category grid. Reduced motion swaps directly.
     */
    fun shortContentSwap(enabled: Boolean): ContentTransform =
        if (enabled) {
            (fadeIn(tween(durationMillis = 160)) +
                slideInHorizontally(tween(durationMillis = 180)) { width -> width / 32 }) togetherWith
                fadeOut(tween(durationMillis = 90))
        } else {
            EnterTransition.None togetherWith ExitTransition.None
        }
}

/** True when system animations are enabled; provided once at the app root. */
val LocalCtMotionEnabled = compositionLocalOf { true }
