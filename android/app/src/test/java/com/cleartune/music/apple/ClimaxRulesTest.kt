package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClimaxRulesTest {
    @Test
    fun climaxStartFractionMapsUpstreamStartOntoRail() {
        assertEquals(0.25f, climaxStartFraction(SongClimax(60_000L, 90_000L), 240_000L)!!, 0.0001f)
        assertEquals(0.5f, climaxStartFraction(SongClimax(1_000L, 2_000L), 2_000L)!!, 0.0001f)
    }

    @Test
    fun climaxStartFractionRejectsInvalidOrEdgeRanges() {
        assertNull(climaxStartFraction(null, 240_000L))
        assertNull(climaxStartFraction(SongClimax(60_000L, 60_000L), 240_000L))
        assertNull(climaxStartFraction(SongClimax(0L, 30_000L), 240_000L))
        assertNull(climaxStartFraction(SongClimax(240_000L, 260_000L), 240_000L))
        assertNull(climaxStartFraction(SongClimax(250_000L, 260_000L), 240_000L))
        assertNull(climaxStartFraction(SongClimax(60_000L, 90_000L), 0L))
        assertNull(climaxStartFraction(SongClimax(-1L, 30_000L), 240_000L))
    }

    @Test
    fun snapToClimaxStartPullsTargetsInsideMagnetZoneOnly() {
        val climax = SongClimax(78_700L, 108_800L)

        assertEquals(78_700L, snapToClimaxStart(77_700L, climax))
        assertEquals(78_700L, snapToClimaxStart(79_700L, climax))
        assertEquals(78_700L, snapToClimaxStart(78_700L + CLIMAX_SNAP_TOLERANCE_MS, climax))
        assertEquals(78_700L, snapToClimaxStart(78_700L - CLIMAX_SNAP_TOLERANCE_MS, climax))
        assertEquals(78_700L + CLIMAX_SNAP_TOLERANCE_MS + 1L, snapToClimaxStart(78_700L + CLIMAX_SNAP_TOLERANCE_MS + 1L, climax))
        assertEquals(78_700L - CLIMAX_SNAP_TOLERANCE_MS - 1L, snapToClimaxStart(78_700L - CLIMAX_SNAP_TOLERANCE_MS - 1L, climax))
        assertEquals(12_000L, snapToClimaxStart(12_000L, null))
        assertEquals(12_000L, snapToClimaxStart(12_000L, SongClimax(78_700L, 78_700L)))
        assertEquals(12_000L, snapToClimaxStart(12_000L, climax, toleranceMs = 0L))
    }
}
