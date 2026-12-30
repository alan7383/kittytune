package com.alananasss.kittytune.audio.automix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.pow

@UnstableApi
class AutomixDuckAudioProcessor(
    private val shelfFrequencyHz: Double = 150.0,
    private val maxDuckDb: Double = -26.0,
) : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channelCount = 0

    @Volatile
    private var targetMix: Float = 0f

    private var currentMix: Float = 0f
    private var wetBlend: Float = 0f

    private var crossoverL: LinkwitzRiley4? = null
    private var crossoverR: LinkwitzRiley4? = null
    private val minLowGain: Float = 10.0.pow(maxDuckDb / 20.0).toFloat().coerceIn(0f, 1f)

    companion object {
        private const val MIX_EASE_MS = 15.0
        private const val BYPASS_XFADE_MS = 2.5
    }

    fun setMix(fraction: Float) {
        targetMix = fraction.coerceIn(0f, 1f)
    }

    fun resetGain() {
        targetMix = 0f
    }

    private fun computeShelfCoefficients() {
        if (sampleRate <= 0) return
        crossoverL = LinkwitzRiley4(sampleRate, shelfFrequencyHz)
        crossoverR = LinkwitzRiley4(sampleRate, shelfFrequencyHz)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        computeShelfCoefficients()

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.AUTOMIX_DUCK)) {
            return inputAudioFormat
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount > 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.AUTOMIX_DUCK) ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount !in 1..2
        ) {
            val passthrough = replaceOutputBuffer(remaining)
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        if (targetMix <= 0f && currentMix < 1e-4f && wetBlend <= 0f) {
            currentMix = 0f
            wetBlend = 0f
            clearDelayLines()
            val outputBuffer = replaceOutputBuffer(remaining)
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val outputBuffer = replaceOutputBuffer(remaining)

        val easePerSample = if (sampleRate > 0) (1000.0 / (MIX_EASE_MS * sampleRate)).toFloat().coerceIn(0f, 1f) else 1f
        val xfadeStep = if (sampleRate > 0) (1000.0 / (BYPASS_XFADE_MS * sampleRate)).toFloat().coerceIn(0.001f, 1f) else 1f

        val sampleCount = remaining / 2
        val xL = crossoverL
        val xR = crossoverR
        when {
            channelCount == 1 && xL != null -> repeat(sampleCount) {
                currentMix += (targetMix - currentMix) * easePerSample
                val wantWet = targetMix > 0f || currentMix >= 1e-4f
                wetBlend = if (wantWet) (wetBlend + xfadeStep).coerceAtMost(1f) else (wetBlend - xfadeStep).coerceAtLeast(0f)
                val input = inputBuffer.short.toFloat() / 32768f
                val low = xL.low(input)
                val high = xL.high(input)
                val lowGain = 1f - currentMix * (1f - minLowGain)
                val wetOut = high + low * lowGain
                val output = input + (wetOut - input) * wetBlend
                outputBuffer.putShort((output * 32768f).coerceIn(-32768f, 32767f).toInt().toShort())
            }
            channelCount == 2 && xL != null && xR != null -> repeat(sampleCount / 2) {
                currentMix += (targetMix - currentMix) * easePerSample
                val wantWet = targetMix > 0f || currentMix >= 1e-4f
                wetBlend = if (wantWet) (wetBlend + xfadeStep).coerceAtMost(1f) else (wetBlend - xfadeStep).coerceAtLeast(0f)
                val inL = inputBuffer.short.toFloat() / 32768f
                val inR = inputBuffer.short.toFloat() / 32768f
                val lowGain = 1f - currentMix * (1f - minLowGain)

                val wetL = xL.high(inL) + xL.low(inL) * lowGain
                val wetR = xR.high(inR) + xR.low(inR) * lowGain
                val outL = inL + (wetL - inL) * wetBlend
                val outR = inR + (wetR - inR) * wetBlend

                outputBuffer.putShort((outL * 32768f).coerceIn(-32768f, 32767f).toInt().toShort())
                outputBuffer.putShort((outR * 32768f).coerceIn(-32768f, 32767f).toInt().toShort())
            }
            else -> {
                outputBuffer.put(inputBuffer)
            }
        }

        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }

        outputBuffer.flip()
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        if (targetMix <= 0f) {
            clearDelayLines()
        }
    }

    override fun onReset() {
        targetMix = 0f
        currentMix = 0f
        wetBlend = 0f
        clearDelayLines()
        sampleRate = 0
        channelCount = 0
    }

    private fun clearDelayLines() {
        crossoverL?.reset()
        crossoverR?.reset()
    }
}
