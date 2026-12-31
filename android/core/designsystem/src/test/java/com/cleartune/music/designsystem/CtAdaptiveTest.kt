package com.cleartune.music.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class CtAdaptiveTest {
    @Test
    fun widthClassesFollowBreakpoints() {
        assertEquals(CtWidthClass.Compact, CtWidthClass.fromWidth(360))
        assertEquals(CtWidthClass.Compact, CtWidthClass.fromWidth(599))
        assertEquals(CtWidthClass.Medium, CtWidthClass.fromWidth(600))
        assertEquals(CtWidthClass.Medium, CtWidthClass.fromWidth(839))
        assertEquals(CtWidthClass.Expanded, CtWidthClass.fromWidth(840))
        assertEquals(CtWidthClass.Expanded, CtWidthClass.fromWidth(1280))
    }

    @Test
    fun contentWidthIsBounded() {
        assertEquals(640, CtDefaults.maxContentWidth.value.toInt())
        assertEquals(600, CtDefaults.mediumWidth.value.toInt())
        assertEquals(840, CtDefaults.expandedWidth.value.toInt())
    }
}
