package com.alananasss.kittytune.audio.automix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

@UnstableApi
class MixSweepAudioProcessor : BaseAudioProcessor() {

    enum class FilterMode { BYPASS, HIGH_PASS, LOW_PASS, BAND_PASS }

    private var sampleRate = 0
    private var channelCount = 0

    private data class Target(
        val mode: FilterMode = FilterMode.BYPASS,
        val cutoffHz: Float = 1000f,
        val q: Float = 0.7f,
        val releasing: Boolean = false,
    )

    private val target = AtomicReference(Target())
    private var currentCutoffHz = 1000f
    private var currentQ = 0.7f
    private var currentWet = 0f

    private var s1 = FloatArray(2)
    private var s2 = FloatArray(2)
    private var appliedMode = FilterMode.BYPASS

    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f
    private var a1 = 0f; private var a2 = 0f

    fun setMode(newMode: FilterMode) {
        if (newMode == FilterMode.BYPASS) resetSweep()
        else target.updateAndGet { it.copy(mode = newMode, releasing = false) }
    }

    fun setSweep(cutoffHz: Float, q: Float) {
        if (!cutoffHz.isFinite() || !q.isFinite()) return
        target.updateAndGet {
            it.copy(cutoffHz = cutoffHz.coerceIn(20f, 20_000f), q = q.coerceIn(0.3f, 12f), releasing = false)
        }
    }

    fun resetSweep() {
        target.updateAndGet { if (it.mode == FilterMode.BYPASS || it.releasing) it else it.copy(releasing = true) }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        s1 = FloatArray(channelCount)
        s2 = FloatArray(channelCount)
        recompute(target.get().mode)

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.MIX_SWEEP)) {
            return inputAudioFormat
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        if (target.get().mode == FilterMode.BYPASS) {
            currentWet = 0f
            appliedMode = FilterMode.BYPASS
            s1.fill(0f)
            s2.fill(0f)
        }
    }

    override fun onReset() {
        target.set(Target())
        onFlush()
        sampleRate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val requested = target.get()
        val output = replaceOutputBuffer(remaining)
        if (requested.mode == FilterMode.BYPASS || sampleRate <= 0 || channelCount <= 0 ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            !com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.MIX_SWEEP)
        ) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        val frames = remaining / (2 * channelCount)
        if (frames == 0) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        if (requested.mode != appliedMode) {
            s1.fill(0f)
            s2.fill(0f)
            appliedMode = requested.mode
        }
        val wantedWet = if (requested.releasing) 0f else 1f
        val wetStep = WET_RELEASE_PER_SECOND / sampleRate
        var wet = currentWet
        var done = 0
        while (done < frames) {
            val block = minOf(BLOCK_FRAMES, frames - done)
            if (wet <= 0.001f && !requested.releasing) {
                currentCutoffHz = requested.cutoffHz.coerceIn(20f, 20_000f)
                currentQ = requested.q.coerceIn(0.5f, 10f)
            } else {
                val maxCutoffStep = MAX_CUTOFF_OCTAVES_PER_SECOND * block / sampleRate
                val cutoffStep = (ln(requested.cutoffHz / currentCutoffHz) / LN2).coerceIn(-maxCutoffStep, maxCutoffStep)
                currentCutoffHz = (currentCutoffHz * 2f.pow(cutoffStep)).coerceIn(20f, 20_000f)
                val qStep = Q_MOVE_PER_SECOND * block / sampleRate
                currentQ += (requested.q - currentQ).coerceIn(-qStep, qStep)
            }
            recompute(requested.mode)

            repeat(block) {
                for (channel in 0 until channelCount) {
                    val dry = inputBuffer.short.toFloat()
                    val filtered = b0 * dry + s1[channel]
                    s1[channel] = b1 * dry - a1 * filtered + s2[channel]
                    s2[channel] = b2 * dry - a2 * filtered
                    if (wet <= 0f) {
                        output.putShort(dry.toInt().toShort())
                    } else {
                        output.putShort(softClipPcm16(dry + wet * (filtered - dry)))
                    }
                }
                wet = if (requested.releasing) (wet - wetStep).coerceAtLeast(0f)
                    else (wet + wetStep).coerceAtMost(wantedWet)
            }
            done += block
        }
        currentWet = wet
        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        if (requested.releasing && wet == 0f && target.compareAndSet(requested, Target())) {
            currentCutoffHz = 1000f
            currentQ = 0.7f
            s1.fill(0f)
            s2.fill(0f)
        }
        output.flip()
    }

    private fun recompute(mode: FilterMode) {
        if (sampleRate <= 0) return
        val coeffs = when (mode) {
            FilterMode.HIGH_PASS -> rbjHighPass(sampleRate, currentCutoffHz, currentQ)
            FilterMode.LOW_PASS -> rbjLowPass(sampleRate, currentCutoffHz, currentQ)
            FilterMode.BAND_PASS -> rbjBandPass(sampleRate, currentCutoffHz, currentQ)
            FilterMode.BYPASS -> return
        }
        b0 = coeffs[0]; b1 = coeffs[1]; b2 = coeffs[2]
        a1 = coeffs[3]; a2 = coeffs[4]
    }

    companion object {
        private val LN2 = kotlin.math.ln(2f)

        private const val MAX_CUTOFF_OCTAVES_PER_SECOND = 6f

        private const val WET_RELEASE_PER_SECOND = 5f

        private const val Q_MOVE_PER_SECOND = 2.5f

        private const val BLOCK_FRAMES = 128

        fun rbjHighPass(sampleRate: Int, cutoffHz: Float, q: Float): FloatArray {
            val fs = sampleRate.coerceAtLeast(1).toFloat()
            val w0 = 2.0 * PI * cutoffHz.toDouble().coerceIn(10.0, fs * 0.45) / fs
            val cosW = cos(w0).toFloat()
            val sinW = sin(w0).toFloat()
            val alpha = sinW / (2f * q)
            val a0 = 1f + alpha
            val b0 = ((1f + cosW) / 2f) / a0
            val b1 = (-(1f + cosW)) / a0
            val b2 = ((1f + cosW) / 2f) / a0
            val a1 = (-2f * cosW) / a0
            val a2 = (1f - alpha) / a0
            return floatArrayOf(b0, b1, b2, a1, a2)
        }

        fun rbjLowPass(sampleRate: Int, cutoffHz: Float, q: Float): FloatArray {
            val fs = sampleRate.coerceAtLeast(1).toFloat()
            val w0 = 2.0 * PI * cutoffHz.toDouble().coerceIn(10.0, fs * 0.45) / fs
            val cosW = cos(w0).toFloat()
            val sinW = sin(w0).toFloat()
            val alpha = sinW / (2f * q)
            val a0 = 1f + alpha
            val b0 = ((1f - cosW) / 2f) / a0
            val b1 = (1f - cosW) / a0
            val b2 = ((1f - cosW) / 2f) / a0
            val a1 = (-2f * cosW) / a0
            val a2 = (1f - alpha) / a0
            return floatArrayOf(b0, b1, b2, a1, a2)
        }

        fun rbjBandPass(sampleRate: Int, centerHz: Float, q: Float): FloatArray {
            val fs = sampleRate.coerceAtLeast(1).toFloat()
            val w0 = 2.0 * PI * centerHz.toDouble().coerceIn(10.0, fs * 0.45) / fs
            val cosW = cos(w0).toFloat()
            val sinW = sin(w0).toFloat()
            val alpha = sinW / (2f * q)
            val a0 = 1f + alpha
            val b0 = alpha / a0
            val b1 = 0f
            val b2 = (-alpha) / a0
            val a1 = (-2f * cosW) / a0
            val a2 = (1f - alpha) / a0
            return floatArrayOf(b0, b1, b2, a1, a2)
        }
    }
}
