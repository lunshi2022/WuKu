package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioEqualizerTest {
    @Test
    fun bandTableAndPresetsMatchTheTenBandContract() {
        assertEquals(EQUALIZER_BAND_COUNT, EQUALIZER_BAND_FREQUENCIES_HZ.size)
        EqualizerPreset.entries.forEach { preset ->
            val gains = EqualizerCurve.presetGains(preset)
            assertEquals(preset.name, EQUALIZER_BAND_COUNT, gains.size)
            assertTrue(preset.name, gains.all { it in -EQUALIZER_MAX_GAIN_DB..EQUALIZER_MAX_GAIN_DB })
        }
    }

    @Test
    fun disabledOrFlatConfigurationPassesSamplesThroughUnchanged() {
        val disabled = EqualizerDsp(44100, 2)
        disabled.configure(EqualizerConfig(enabled = false, gainsDb = EqualizerCurve.presetGains(EqualizerPreset.BASS)))
        assertEquals(0.5f, disabled.processSample(0.5f, 0), 0.0001f)
        assertEquals(-0.25f, disabled.processSample(-0.25f, 1), 0.0001f)

        val flat = EqualizerDsp(44100, 2)
        flat.configure(EqualizerConfig(enabled = true, gainsDb = EqualizerCurve.presetGains(EqualizerPreset.FLAT)))
        assertEquals(0.5f, flat.processSample(0.5f, 0), 0.0001f)
    }

    @Test
    fun peakingBandChangesOnlyItsOwnToneAndStaysBounded() {
        val boosted = rmsGain(EqualizerDsp(44100, 1), frequency = 1000f, gainDb = 6f)
        assertTrue("1 kHz boost should raise 1 kHz level, got $boosted", boosted > 1.15f)

        val cut = rmsGain(EqualizerDsp(44100, 1), frequency = 1000f, gainDb = -6f)
        assertTrue("1 kHz cut should lower 1 kHz level, got $cut", cut < 0.75f)

        val untouched = EqualizerDsp(44100, 1)
        untouched.configure(EqualizerConfig(true, listOf(0f, 0f, 0f, 0f, 0f, 6f, 0f, 0f, 0f, 0f)))
        var peak = 0f
        for (i in 0 until 4410) {
            val value = untouched.processSample(if (i % 2 == 0) 1f else -1f, 0)
            assertTrue(value in -1f..1f)
            peak = maxOf(peak, abs(value))
        }
        assertTrue("output must stay inside PCM range", peak <= 1f)
    }

    @Test
    fun resetClearsFilterMemoryBetweenSongs() {
        val dsp = EqualizerDsp(48000, 2)
        dsp.configure(EqualizerConfig(true, EqualizerCurve.presetGains(EqualizerPreset.BASS)))
        repeat(200) { dsp.processSample(0.8f, 0) }
        dsp.reset()
        val afterReset = dsp.processSample(0f, 0)
        assertEquals(0f, afterReset, 0.0001f)
    }

    private fun rmsGain(dsp: EqualizerDsp, frequency: Float, gainDb: Float): Float {
        val gains = MutableList(EQUALIZER_BAND_COUNT) { 0f }
        val band = EQUALIZER_BAND_FREQUENCIES_HZ.indexOfFirst { it == frequency }
        require(band >= 0)
        gains[band] = gainDb
        dsp.configure(EqualizerConfig(enabled = true, gainsDb = gains))
        val sampleRate = dsp.sampleRate
        val total = 44100
        val settle = 11025
        var inputSq = 0.0
        var outputSq = 0.0
        for (i in 0 until total) {
            val input = sin(2.0 * PI * frequency * i / sampleRate).toFloat() * 0.5f
            val output = dsp.processSample(input, 0)
            if (i >= settle) {
                inputSq += input.toDouble() * input
                outputSq += output.toDouble() * output
            }
        }
        return sqrt(outputSq / inputSq).toFloat()
    }
}
