package com.cleartune.music.apple

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CtScrollToTopTest {
    @Test
    fun hiddenAtTop() {
        assertFalse(shouldShowScrollToTop(0, 0))
    }

    @Test
    fun hiddenUntilLargeFirstBlockIsScrolled() {
        assertFalse(shouldShowScrollToTop(0, 1199))
        assertTrue(shouldShowScrollToTop(0, 1200))
    }

    @Test
    fun shownAfterThreeRowsHavePassed() {
        assertFalse(shouldShowScrollToTop(2, 0))
        assertTrue(shouldShowScrollToTop(3, 0))
    }
}
