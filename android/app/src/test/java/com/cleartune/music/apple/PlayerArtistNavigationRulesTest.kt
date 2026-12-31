package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerArtistNavigationRulesTest {
    @Test
    fun PrimaryArtistNameKeepsOnlyTheFirstJoinedArtist() {
        assertEquals("周杰伦", primaryArtistName("周杰伦 / 费玉清"))
        assertEquals("周杰伦", primaryArtistName("  周杰伦 / 费玉清 / 第三人 "))
        assertEquals("A-Lin", primaryArtistName("A-Lin"))
        assertEquals("", primaryArtistName("   "))
    }

    @Test
    fun ArtistIdIsAcceptedOnlyWhenItIsAPositiveNumericUpstreamId() {
        assertTrue(isNumericArtistId("1574"))
        assertTrue(isNumericArtistId("12345678901234567890"))
        assertFalse(isNumericArtistId(""))
        assertFalse(isNumericArtistId("0"))
        assertFalse(isNumericArtistId("000"))
        assertFalse(isNumericArtistId("-1"))
        assertFalse(isNumericArtistId("12a"))
        assertFalse(isNumericArtistId("123456789012345678901"))
    }
}
