package com.cleartune.music.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class LiquidGlassPolicyTest {
    @Test
    fun belowSupportedApiKeepsStaticFallback() {
        for (sdk in 26..30) {
            assertEquals(GlassFinish.STATIC, LiquidGlassPolicy.finishFor(blurEnabled = true, sdkInt = sdk))
            assertEquals(GlassFinish.STATIC, LiquidGlassPolicy.finishFor(blurEnabled = false, sdkInt = sdk))
        }
    }

    @Test
    fun android12UsesFrostedBlurWithoutRefraction() {
        for (sdk in 31..32) {
            assertEquals(GlassFinish.FROSTED, LiquidGlassPolicy.finishFor(blurEnabled = true, sdkInt = sdk))
            assertEquals(GlassFinish.STATIC, LiquidGlassPolicy.finishFor(blurEnabled = false, sdkInt = sdk))
        }
    }

    @Test
    fun android14AndUpUseLiquidRefractionOnlyWhenPreferenceIsOn() {
        for (sdk in 34..37) {
            assertEquals(GlassFinish.LIQUID, LiquidGlassPolicy.finishFor(blurEnabled = true, sdkInt = sdk))
            assertEquals(GlassFinish.STATIC, LiquidGlassPolicy.finishFor(blurEnabled = false, sdkInt = sdk))
        }
    }
}
