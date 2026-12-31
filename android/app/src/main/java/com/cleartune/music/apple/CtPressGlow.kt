package com.cleartune.music.apple

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.cleartune.music.designsystem.CtGlowDefaults
import com.cleartune.music.designsystem.CtGlowSpec
import com.cleartune.music.designsystem.CtGlowState
import com.cleartune.music.designsystem.rememberCtGlowState

/**
 * Bridges a standard `clickable` / `selectable` interaction source to the
 * shared press glow: pressing anywhere on the surface lights the light at the
 * exact finger position and releasing fades it out. Pair with
 * `Modifier.ctGlow(state, shape)` on the same surface (after its background).
 *
 * [size] is read lazily at press time so the radius follows the actual element.
 */
@Composable
internal fun rememberInteractionGlow(
    interaction: InteractionSource,
    enabled: Boolean,
    spec: CtGlowSpec,
    size: () -> IntSize,
): CtGlowState {
    val glow = rememberCtGlowState(spec)
    val density = LocalDensity.current
    val currentSize by rememberUpdatedState(size)
    LaunchedEffect(interaction, enabled, density) {
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> if (enabled) {
                    val measured = currentSize()
                    glow.press(
                        at = event.pressPosition,
                        radius = CtGlowDefaults.radius(
                            Size(measured.width.toFloat(), measured.height.toFloat()),
                            density,
                        ),
                    )
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> glow.release()
            }
        }
    }
    return glow
}
