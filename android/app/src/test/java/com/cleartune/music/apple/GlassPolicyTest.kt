package com.cleartune.music.apple

import androidx.compose.ui.graphics.Color
import com.cleartune.music.designsystem.GlassFinish
import com.cleartune.music.designsystem.GlassPalette
import com.cleartune.music.designsystem.liquidBodyTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassPolicyTest {
    @Test
    fun android8Through11NeverRequestRealtimeBlur() {
        for (sdk in 26..30) {
            assertFalse(GlassPolicy.realtimeBlurEnabled(enabled = true, sdkInt = sdk))
            assertFalse(GlassPolicy.realtimeBlurEnabled(enabled = false, sdkInt = sdk))
        }
    }

    @Test
    fun android12AndUpUseBlurOnlyWhenThePreferenceIsOn() {
        for (sdk in 31..37) {
            assertTrue(GlassPolicy.realtimeBlurEnabled(enabled = true, sdkInt = sdk))
            assertFalse(GlassPolicy.realtimeBlurEnabled(enabled = false, sdkInt = sdk))
        }
    }

    @Test
    fun floatingMiniAndDockShareOneBodyTint() {
        val light = GlassPalette(
            dark = false,
            background = Color(0xFFF5F0E6),
            backgroundElevated = Color.White,
            shadow = Color.Black.copy(alpha = 0.16f),
            accent = Color(0xFF5B6BB5),
        )
        val dark = GlassPalette(
            dark = true,
            background = Color(0xFF1B1D2B),
            backgroundElevated = Color(0xFF2B2D3D),
            shadow = Color.Black.copy(alpha = 0.38f),
            accent = Color(0xFF9AA6FF),
        )
        // Mini capsule, dock capsule and detached search key all use this one
        // tint; nothing layers a denser veil over the mini player.
        assertEquals(0.34f, liquidBodyTint(light, GlassFinish.LIQUID).alpha, 0.01f)
        assertEquals(0.085f, liquidBodyTint(dark, GlassFinish.LIQUID).alpha, 0.01f)
        assertEquals(0.48f, liquidBodyTint(light, GlassFinish.FROSTED).alpha, 0.01f)
        assertEquals(0.20f, liquidBodyTint(dark, GlassFinish.FROSTED).alpha, 0.01f)
        // The static fallback already draws its own near-opaque panel.
        assertEquals(Color.Transparent, liquidBodyTint(light, GlassFinish.STATIC))
    }
}
