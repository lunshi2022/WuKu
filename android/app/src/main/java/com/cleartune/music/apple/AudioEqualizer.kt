package com.cleartune.music.apple

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Local ten-band software equalizer.
 *
 * KuGou's 蝰蛇音效 / earphone effects are served as proprietary `.irs` and
 * `.vpf` assets for KuGou's own DSP engine; 无酷 does not download or
 * imitate those files. This module processes the decoded PCM stream on-device
 * with standard peaking biquads, so it runs offline, needs no upstream
 * permission, and never changes the official source quality or entitlement.
 */
internal val EQUALIZER_BAND_FREQUENCIES_HZ = floatArrayOf(
    31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
)

private const val EQUALIZER_Q = 1.41f
private const val EQUALIZER_FLAT_EPSILON_DB = 0.05f

internal data class EqualizerConfig(
    val enabled: Boolean,
    val gainsDb: List<Float>,
)

internal object EqualizerCurve {
    fun presetGains(preset: EqualizerPreset): List<Float> = when (preset) {
        EqualizerPreset.FLAT -> flat()
        EqualizerPreset.POP -> listOf(2f, 2f, 1f, 0f, -1f, 1f, 3f, 3f, 2f, 1f)
        EqualizerPreset.ROCK -> listOf(4f, 3f, 2f, 0f, -1f, -1f, 1f, 2f, 3f, 4f)
        EqualizerPreset.CLASSICAL -> listOf(2f, 2f, 1f, 0f, 0f, 0f, 1f, 2f, 3f, 3f)
        EqualizerPreset.VOCAL -> listOf(-2f, -1f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f)
        EqualizerPreset.ELECTRONIC -> listOf(4f, 4f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 4f)
        EqualizerPreset.BASS -> listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)
        EqualizerPreset.TREBLE -> listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f)
        EqualizerPreset.CUSTOM -> flat()
    }

    fun effectiveGains(settings: AppleSettings): List<Float> = when (settings.equalizerPreset) {
        EqualizerPreset.CUSTOM -> sanitizeEqualizerBands(settings.equalizerBands)
        else -> presetGains(settings.equalizerPreset)
    }

    fun toConfig(settings: AppleSettings): EqualizerConfig =
        EqualizerConfig(settings.equalizerEnabled, effectiveGains(settings))

    /** Half of the largest boost is automatically offset to reduce clipping. */
    fun preampGain(gainsDb: List<Float>): Float {
        val maxBoost = gainsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        return 10.0.pow(-(maxBoost * 0.5) / 20.0).toFloat()
    }

    private fun flat(): List<Float> = List(EQUALIZER_BAND_COUNT) { 0f }
}

/** Process-wide live settings shared by the settings UI and the playback thread. */
internal object PlaybackEqualizer {
    @Volatile
    var config: EqualizerConfig = EqualizerConfig(false, List(EQUALIZER_BAND_COUNT) { 0f })
        private set

    fun apply(settings: AppleSettings) {
        config = EqualizerCurve.toConfig(settings)
    }
}

/**
 * Pure PCM sample processor kept free of Android types so the response and
 * bypass rules can be verified with JVM unit tests.
 */
internal class EqualizerDsp(
    sampleRate: Int,
    channelCount: Int,
) {
    val sampleRate: Int = sampleRate.coerceAtLeast(8000)
    val channelCount: Int = channelCount.coerceAtLeast(1)

    private val b0 = FloatArray(EQUALIZER_BAND_COUNT)
    private val b1 = FloatArray(EQUALIZER_BAND_COUNT)
    private val b2 = FloatArray(EQUALIZER_BAND_COUNT)
    private val a1 = FloatArray(EQUALIZER_BAND_COUNT)
    private val a2 = FloatArray(EQUALIZER_BAND_COUNT)
    private val active = BooleanArray(EQUALIZER_BAND_COUNT)
    private val z1 = FloatArray(EQUALIZER_BAND_COUNT * this.channelCount)
    private val z2 = FloatArray(EQUALIZER_BAND_COUNT * this.channelCount)
    private var preamp = 1f
    private var bypass = true
    private var applied: EqualizerConfig? = null

    fun configure(config: EqualizerConfig) {
        if (config === applied) return
        val gains = sanitizeEqualizerBands(config.gainsDb)
        val hasBand = gains.any { abs(it) >= EQUALIZER_FLAT_EPSILON_DB }
        if (!config.enabled || !hasBand) {
            applied = config
            bypass = true
            preamp = 1f
            active.fill(false)
            reset()
            return
        }
        val wasBypass = bypass
        applied = config
        bypass = false
        preamp = EqualizerCurve.preampGain(gains)
        for (index in 0 until EQUALIZER_BAND_COUNT) {
            val gainDb = gains[index]
            if (abs(gainDb) < EQUALIZER_FLAT_EPSILON_DB) {
                active[index] = false
                continue
            }
            active[index] = true
            val amplitude = 10.0.pow(gainDb / 40.0)
            val frequency = min(EQUALIZER_BAND_FREQUENCIES_HZ[index], sampleRate * 0.45f)
            val w0 = 2.0 * PI * frequency / sampleRate
            val alpha = sin(w0) / (2.0 * EQUALIZER_Q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha / amplitude
            b0[index] = ((1.0 + alpha * amplitude) / a0).toFloat()
            b1[index] = ((-2.0 * cosW0) / a0).toFloat()
            b2[index] = ((1.0 - alpha * amplitude) / a0).toFloat()
            a1[index] = ((-2.0 * cosW0) / a0).toFloat()
            a2[index] = ((1.0 - alpha / amplitude) / a0).toFloat()
        }
        if (wasBypass) reset()
    }

    fun reset() {
        z1.fill(0f)
        z2.fill(0f)
    }

    fun processSample(sample: Float, channel: Int): Float {
        if (bypass) return sample
        val ch = if (channel in 0 until channelCount) channel else 0
        var value = if (sample.isFinite()) sample * preamp else 0f
        for (band in 0 until EQUALIZER_BAND_COUNT) {
            if (!active[band]) continue
            val stateIndex = band * channelCount + ch
            val output = b0[band] * value + z1[stateIndex]
            z1[stateIndex] = b1[band] * value - a1[band] * output + z2[stateIndex]
            z2[stateIndex] = b2[band] * value - a2[band] * output
            value = output
        }
        return value.coerceIn(-1f, 1f)
    }
}

/**
 * Media3 processor attached to the main audio sink. It stays active for
 * 16-bit mono/stereo PCM and bypasses internally when the user turns the EQ
 * off, so changing presets never rebuilds the playback pipeline mid-song.
 * Unsupported formats are returned as NOT_SET (passthrough) instead of
 * failing playback.
 */
@OptIn(UnstableApi::class)
internal class EqualizerAudioProcessor : BaseAudioProcessor() {
    private var dsp: EqualizerDsp? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount !in 1..2
        ) {
            dsp = null
            return AudioProcessor.AudioFormat.NOT_SET
        }
        dsp = EqualizerDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        dsp?.configure(PlaybackEqualizer.config)
        dsp?.reset()
    }

    override fun onReset() {
        dsp = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val processor = dsp
        val channels = inputAudioFormat.channelCount
        if (processor == null || channels <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        processor.configure(PlaybackEqualizer.config)
        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = channels * 2
        val frames = remaining / frameBytes
        for (frame in 0 until frames) {
            for (channel in 0 until channels) {
                val input = inputBuffer.short.toFloat() / 32768f
                val processed = processor.processSample(input, channel)
                val pcm = (processed * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                out.putShort(pcm)
            }
        }
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }
}

@OptIn(UnstableApi::class)
internal class EqualizerRenderersFactory(
    context: Context,
    private val processor: AudioProcessor,
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(processor))
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }
}
