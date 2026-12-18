package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * High-performance 16-band fixed-frequency, fixed-Q parametric equalizer (PEQ) & preamp
 * audio processor for ExoPlayer / Media3.
 *
 * Implements 16 RBJ Audio EQ Cookbook peaking biquad filters with fixed center frequencies (f0)
 * and fixed per-band Q factors tailored to each band's octave spacing, in Transposed Direct Form II
 * with per-channel state arrays, lock-free parameter publishing, denormal protection, and
 * smooth hyperbolic tangent soft limiting to eliminate digital clipping.
 */
class EqualizerAudioProcessor : BaseAudioProcessor() {

    companion object {
        const val NUM_BANDS = 16

        /** Fixed center frequencies (Hz) for the 16 parametric bands. */
        val BAND_FREQUENCIES = floatArrayOf(
            32f, 64f, 125f, 200f, 315f, 500f, 800f, 1250f,
            2000f, 3150f, 5000f, 8000f, 10000f, 12500f, 16000f, 20000f
        )

        /**
         * Fixed Q factors per band matched to the logarithmic spacing of [BAND_FREQUENCIES]:
         * - 1-octave low bands (32, 64 Hz): Q = 1.41
         * - ~2/3-octave mid bands (125 Hz .. 8 kHz): Q = 1.80
         * - ~1/3-octave high/air bands (10 kHz .. 20 kHz): Q = 2.40
         */
        val BAND_Q_FACTORS = floatArrayOf(
            1.41f, 1.41f, 1.70f, 1.80f, 1.80f, 1.80f, 1.80f, 1.80f,
            1.80f, 1.80f, 1.80f, 2.00f, 2.40f, 2.40f, 2.40f, 2.40f
        )

        private const val SOFT_LIMIT_THRESHOLD = 28000f
        private const val MAX_PCM_VAL = 32767f
        private const val DENORMAL_THRESHOLD = 1e-15f

        /**
         * Evaluates the exact cascaded RBJ peaking biquad magnitude response (in dB) at [freqHz]
         * for the given 16 band gains, using the fixed [BAND_FREQUENCIES] and [BAND_Q_FACTORS].
         */
        fun computeResponseDbAt(
            freqHz: Float,
            bandGainsDb: List<Float>,
            preampDb: Float = 0f,
            sampleRate: Float = 48000f
        ): Float {
            val fs = sampleRate.coerceAtLeast(1000f).toDouble()
            val nyquist = fs * 0.5
            val f = freqHz.toDouble().coerceIn(20.0, nyquist - 10.0)
            val w = 2.0 * PI * f / fs
            val cosW = cos(w)
            val cos2W = cos(2.0 * w)

            var totalDb = preampDb.toDouble()

            for (i in 0 until NUM_BANDS) {
                val gain = bandGainsDb.getOrElse(i) { 0f }.toDouble()
                if (abs(gain) < 0.05) continue

                val f0 = BAND_FREQUENCIES[i].toDouble()
                if (f0 >= nyquist - 100.0 || f0 <= 0.0) continue

                val q = BAND_Q_FACTORS[i].toDouble()
                val aVal = 10.0.pow(gain / 40.0)
                val w0 = 2.0 * PI * f0 / fs
                val sinW0 = sin(w0)
                val cosW0 = cos(w0)
                val alpha = sinW0 / (2.0 * q)

                val b0 = 1.0 + alpha * aVal
                val b1 = -2.0 * cosW0
                val b2 = 1.0 - alpha * aVal
                val a0 = 1.0 + alpha / aVal
                val a1 = -2.0 * cosW0
                val a2 = 1.0 - alpha / aVal

                val num = b0 * b0 + b1 * b1 + b2 * b2 + 2.0 * (b0 * b1 + b1 * b2) * cosW + 2.0 * b0 * b2 * cos2W
                val den = a0 * a0 + a1 * a1 + a2 * a2 + 2.0 * (a0 * a1 + a1 * a2) * cosW + 2.0 * a0 * a2 * cos2W
                if (num > 0.0 && den > 0.0) {
                    totalDb += 10.0 * log10(num / den)
                }
            }
            return totalDb.toFloat()
        }
    }

    /**
     * Immutable snapshot of filter coefficients and runtime flags for lock-free thread safety.
     */
    private class FilterConfig(
        val isEnabled: Boolean,
        val preampLinear: Float,
        val hasPreamp: Boolean,
        val hasAnyActiveBand: Boolean,
        val isBandActive: BooleanArray,
        val b0: FloatArray,
        val b1: FloatArray,
        val b2: FloatArray,
        val a1: FloatArray,
        val a2: FloatArray
    )

    @Volatile
    private var filterConfig: FilterConfig = FilterConfig(
        isEnabled = false,
        preampLinear = 1f,
        hasPreamp = false,
        hasAnyActiveBand = false,
        isBandActive = BooleanArray(NUM_BANDS),
        b0 = FloatArray(NUM_BANDS),
        b1 = FloatArray(NUM_BANDS),
        b2 = FloatArray(NUM_BANDS),
        a1 = FloatArray(NUM_BANDS),
        a2 = FloatArray(NUM_BANDS)
    )

    // Current settings cached for recalculation on sample rate changes
    private var cachedEnabled = false
    private var cachedPreampDb = 0f
    private val cachedGainsDb = FloatArray(NUM_BANDS)

    // Per-channel Transposed Direct Form II states: s1[channel][band], s2[channel][band]
    private var channelCount = 2
    private var s1 = Array(2) { FloatArray(NUM_BANDS) }
    private var s2 = Array(2) { FloatArray(NUM_BANDS) }

    private var builtRate = 0
    private val builtGains = FloatArray(NUM_BANDS)

    @Synchronized
    fun setParameters(enabled: Boolean, preampDb: Float, gainsDb: FloatArray) {
        val preamp = preampDb.coerceIn(-12f, 12f)
        var changed = cachedEnabled != enabled || cachedPreampDb != preamp
        cachedEnabled = enabled
        cachedPreampDb = preamp
        for (i in cachedGainsDb.indices) {
            val gain = gainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
            if (gain != cachedGainsDb[i]) changed = true
            cachedGainsDb[i] = gain
        }
        if (changed) rebuildFilterConfig(builtRate.takeIf { it > 0 } ?: 44100)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        synchronized(this) {
            channelCount = channels
            s1 = Array(channels) { FloatArray(NUM_BANDS) }
            s2 = Array(channels) { FloatArray(NUM_BANDS) }
            previousS1 = Array(channels) { FloatArray(NUM_BANDS) }
            previousS2 = Array(channels) { FloatArray(NUM_BANDS) }
            rebuildFilterConfig(inputAudioFormat.sampleRate)
        }

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.EQUALIZER)) {
            return inputAudioFormat
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onFlush() {
        resetStates()
    }

    override fun onReset() {
        resetStates()
    }

    private var previousS1 = emptyArray<FloatArray>()
    private var previousS2 = emptyArray<FloatArray>()
    private var audible: FilterConfig? = null
    private var fading: FilterConfig? = null
    private var fadeRemaining = 0

    private val headroom = PeakHeadroom()
    private var frame = FloatArray(2)

    private fun resetStates() {
        headroom.reset(inputAudioFormat.sampleRate)
        if (frame.size != channelCount) frame = FloatArray(channelCount)
        audible = null
        fading = null
        fadeRemaining = 0
        for (ch in 0 until channelCount) {
            if (ch < s1.size) s1[ch].fill(0f)
            if (ch < s2.size) s2[ch].fill(0f)
        }
    }

    private fun rebuildFilterConfig(sampleRate: Int) {
        val fs = if (sampleRate > 0) sampleRate.toFloat() else 44100f
        val nyquist = fs * 0.5f

        val b0 = FloatArray(NUM_BANDS)
        val b1 = FloatArray(NUM_BANDS)
        val b2 = FloatArray(NUM_BANDS)
        val a1 = FloatArray(NUM_BANDS)
        val a2 = FloatArray(NUM_BANDS)
        val isBandActive = BooleanArray(NUM_BANDS)
        var anyActive = false

        for (i in 0 until NUM_BANDS) {
            val gain = cachedGainsDb[i]
            if (builtRate == sampleRate && builtGains[i] == gain) {
                val last = filterConfig
                if (last.isBandActive[i]) {
                    isBandActive[i] = true
                    anyActive = true
                    b0[i] = last.b0[i]; b1[i] = last.b1[i]; b2[i] = last.b2[i]
                    a1[i] = last.a1[i]; a2[i] = last.a2[i]
                }
                continue
            }
            builtGains[i] = gain
            if (abs(gain) < 0.05f) {
                isBandActive[i] = false
                continue
            }

            val f0 = BAND_FREQUENCIES[i]
            if (f0 >= nyquist - 100f || f0 <= 0f) {
                isBandActive[i] = false
                continue
            }

            isBandActive[i] = true
            anyActive = true

            val q = BAND_Q_FACTORS[i].toDouble()
            val aVal = 10.0.pow(gain.toDouble() / 40.0)
            val w0 = 2.0 * PI * f0.toDouble() / fs.toDouble()
            val sinW0 = sin(w0)
            val cosW0 = cos(w0)
            val alpha = sinW0 / (2.0 * q)

            val a0 = 1.0 + alpha / aVal
            b0[i] = ((1.0 + alpha * aVal) / a0).toFloat()
            b1[i] = ((-2.0 * cosW0) / a0).toFloat()
            b2[i] = ((1.0 - alpha * aVal) / a0).toFloat()
            a1[i] = ((-2.0 * cosW0) / a0).toFloat()
            a2[i] = ((1.0 - alpha / aVal) / a0).toFloat()
        }

        builtRate = sampleRate
        val hasPreamp = abs(cachedPreampDb) > 0.05f
        val preampLinear = 10.0.pow(cachedPreampDb.toDouble() / 20.0).toFloat()

        filterConfig = FilterConfig(
            isEnabled = cachedEnabled,
            preampLinear = preampLinear,
            hasPreamp = hasPreamp,
            hasAnyActiveBand = anyActive,
            isBandActive = isBandActive,
            b0 = b0,
            b1 = b1,
            b2 = b2,
            a1 = a1,
            a2 = a2
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val encoding = inputAudioFormat.encoding
        if ((encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) ||
            !com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.EQUALIZER)
        ) {
            val passthrough = replaceOutputBuffer(remaining)
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        val target = filterConfig
        val frames = (inputAudioFormat.sampleRate / 100).coerceAtLeast(1)
        if (audible == null) audible = target
        if (target !== audible && fadeRemaining == 0) {
            // Complete one crossfade before accepting the newest snapshot from a drag.
            fading = audible
            for (ch in s1.indices) {
                s1[ch].copyInto(previousS1[ch])
                s2[ch].copyInto(previousS2[ch])
                for (band in 0 until NUM_BANDS) {
                    if (!target.isEnabled || !target.isBandActive[band]) {
                        s1[ch][band] = 0f
                        s2[ch][band] = 0f
                    }
                }
            }
            audible = target
            fadeRemaining = frames
        }
        val config = audible ?: return
        val buffer = replaceOutputBuffer(remaining)
        if (fadeRemaining == 0 && !config.active()) {
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val floats = encoding == C.ENCODING_PCM_FLOAT
        val bytes = if (floats) 4 else 2
        var ch = 0
        var peak = 0f
        while (inputBuffer.remaining() >= bytes * (channelCount - ch)) {
            val input = if (floats) inputBuffer.float * MAX_PCM_VAL else inputBuffer.short.toFloat()
            var output = processSample(input, config, s1[ch], s2[ch])
            val from = fading
            if (from != null) {
                val earlier = processSample(input, from, previousS1[ch], previousS2[ch])
                output += (earlier - output) * (fadeRemaining.toFloat() / frames)
            }
            frame[ch] = output
            peak = maxOf(peak, abs(output))
            if (++ch == channelCount) {
                val gain = headroom.gain(peak)
                for (channel in 0 until channelCount) {
                    val limited = softLimitFloat(frame[channel] * gain)
                    if (floats) buffer.putFloat(limited / MAX_PCM_VAL) else buffer.putShort(limited.toInt().toShort())
                }
                peak = 0f
                ch = 0
                if (fadeRemaining > 0 && --fadeRemaining == 0) fading = null
            }
        }
        buffer.put(inputBuffer)
        buffer.flip()
    }

    private fun FilterConfig.active() = isEnabled && (hasAnyActiveBand || hasPreamp)

    private fun processSample(sample: Float, config: FilterConfig, z1: FloatArray, z2: FloatArray): Float {
        if (!config.active()) return sample
        var x = sample * config.preampLinear
        if (config.hasAnyActiveBand) {
            for (b in 0 until NUM_BANDS) {
                if (!config.isBandActive[b]) continue
                val y = config.b0[b] * x + z1[b]
                val first = config.b1[b] * x - config.a1[b] * y + z2[b]
                val second = config.b2[b] * x - config.a2[b] * y
                z1[b] = if (abs(first) < DENORMAL_THRESHOLD) 0f else first
                z2[b] = if (abs(second) < DENORMAL_THRESHOLD) 0f else second
                x = y
            }
        }
        return x
    }

    private fun softLimitFloat(sample: Float): Float {
        val absSample = abs(sample)
        if (absSample <= SOFT_LIMIT_THRESHOLD) return sample
        val sign = if (sample >= 0f) 1f else -1f
        val excess = (absSample - SOFT_LIMIT_THRESHOLD) / (MAX_PCM_VAL - SOFT_LIMIT_THRESHOLD)
        val compressed = SOFT_LIMIT_THRESHOLD + (MAX_PCM_VAL - SOFT_LIMIT_THRESHOLD) * tanh(excess.toDouble()).toFloat()
        return (sign * compressed).coerceIn(-32768f, 32767f)
    }

}
