package com.cleartune.music.apple

import androidx.compose.ui.graphics.Color

/**
 * MeloX-style Apple Music shell for the two 无酷 playback pages.
 * Independent Kotlin/Compose implementation of the observable layout and
 * motion language: a quiet flowing-light room, white type, raw
 * Cupertino-weight transport and translucent circular actions.
 *
 * The room's living wash itself is [FluidBackdrop] — the same cover-derived
 * rotating atmosphere the home page uses, in its dark cover-hue variant — so
 * the player never paints a flat synthetic field, banding dither tile or
 * fixed plate behind the controls.
 *
 * No MeloX source, shaders, fonts or drawable assets are bundled here.
 */
internal object MeloXStage {
    val white = Color.White
    val ink = Color(0xFF101821)
    val clear = Color.Transparent

    /**
     * Translucent action material shared by the player's heart/⋯ circle
     * buttons and the anchored player popovers that unfold from them (⋯
     * song menu, queue, sleep timer, quality, Aa). The panels keep the same
     * white glass fill but near-opaque so lyrics behind never ghost through.
     */
    const val actionFillAlpha = 0.125f
    const val actionBorderAlpha = 0.16f
    const val actionPanelFillAlpha = 0.95f

    fun whiteAlpha(alpha: Float): Color = Color.White.copy(alpha = alpha.coerceIn(0f, 1f))
    fun inkAlpha(alpha: Float): Color = ink.copy(alpha = alpha.coerceIn(0f, 1f))
}
