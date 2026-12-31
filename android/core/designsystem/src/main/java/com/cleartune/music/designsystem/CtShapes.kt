package com.cleartune.music.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousCapsule
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.capsule.concentricInset

/**
 * G2 continuous-corner shapes for WuKu's cards, pills, sheets and menus.
 *
 * Uses the Apache-2.0 Kyant Capsule geometry so straight edges flow into
 * corners without a visible tangent break. Callers should pick a role token
 * instead of passing ad-hoc radii; [concentric] derives an inner corner from
 * an outer radius and the padding between the two (outer = inner + padding).
 */
@Immutable
object CtShapes {
    val small: Shape = ContinuousRoundedRectangle(8.dp)
    val medium: Shape = ContinuousRoundedRectangle(12.dp)
    val large: Shape = ContinuousRoundedRectangle(16.dp)
    val xLarge: Shape = ContinuousRoundedRectangle(20.dp)
    val xxLarge: Shape = ContinuousRoundedRectangle(24.dp)
    val xxxLarge: Shape = ContinuousRoundedRectangle(28.dp)
    val huge: Shape = ContinuousRoundedRectangle(32.dp)
    val capsule: Shape = ContinuousCapsule

    fun rounded(radius: Dp): Shape = ContinuousRoundedRectangle(radius)

    /** Top-only rounded shape for bottom sheets (bottom corners stay square). */
    fun topRounded(radius: Dp): Shape = ContinuousRoundedRectangle(
        topStart = radius,
        topEnd = radius,
        bottomEnd = 0.dp,
        bottomStart = 0.dp,
    )

    /** Inner shape sharing the same center with [outerRadius] inset by [padding]. */
    fun concentric(outerRadius: Dp, padding: Dp): Shape =
        ContinuousRoundedRectangle(outerRadius).concentricInset(padding)

    /** Radius of the inner corner when an outer corner [outerRadius] wraps [padding]. */
    fun innerRadius(outerRadius: Dp, padding: Dp): Dp =
        (outerRadius - padding).coerceAtLeast(0.dp)
}
