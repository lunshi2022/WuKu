package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerSettingsTest {
    @Test
    fun defaultsKeepEqualizerOffAndFlat() {
        val defaults = AppleSettings()
        assertFalse(defaults.equalizerEnabled)
        assertEquals(EqualizerPreset.FLAT, defaults.equalizerPreset)
        assertEquals(EQUALIZER_BAND_COUNT, defaults.equalizerBands.size)
        assertTrue(defaults.equalizerBands.all { it == 0f })
    }

    @Test
    fun flatPresetIsTheSingleOffState() {
        val playing = AppleSettings(
            equalizerEnabled = true,
            equalizerPreset = EqualizerPreset.BASS,
            equalizerBands = List(EQUALIZER_BAND_COUNT) { 2f },
        )
        val off = playing.withEqualizerPreset(EqualizerPreset.FLAT)
        assertFalse(off.equalizerEnabled)
        assertEquals(EqualizerPreset.FLAT, off.equalizerPreset)
        assertEquals(playing.equalizerBands, off.equalizerBands)

        val on = off.withEqualizerPreset(EqualizerPreset.ROCK)
        assertTrue(on.equalizerEnabled)
        assertEquals(EqualizerPreset.ROCK, on.equalizerPreset)
    }

    @Test
    fun bandsRoundTrip() {
        val saved = listOf(6f, 5f, 4f, 2f, 0f, -1f, -2f, 0f, 1f, 2f)
        assertEquals(saved, parseEqualizerBands(formatEqualizerBands(saved)))
    }

    @Test
    fun malformedAndOutOfRangeValuesAreClampedToBandCount() {
        val parsed = parseEqualizerBands("99,-99,nope,NaN,,0,0,0,0,0")
        assertEquals(EQUALIZER_BAND_COUNT, parsed.size)
        assertEquals(12f, parsed[0])
        assertEquals(-12f, parsed[1])
        assertTrue(parsed.drop(2).all { it == 0f })
        assertEquals(List(EQUALIZER_BAND_COUNT) { 0f }, parseEqualizerBands(null))
    }
}
