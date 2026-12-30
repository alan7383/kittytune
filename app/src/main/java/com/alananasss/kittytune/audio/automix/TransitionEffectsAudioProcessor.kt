package com.alananasss.kittytune.audio.automix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

@UnstableApi
class TransitionEffectsAudioProcessor : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channelCount = 0


    @Volatile private var latchedIsReverb = false
    @Volatile private var targetWet = 0f
    @Volatile private var targetDelayMs = 0f
    @Volatile private var targetFeedback = 0f
    @Volatile private var targetDry = 1f


    private var wet = 0f
    private var feedback = 0f
    private var dry = 1f
    private var delayFrames = 0
    private var nextDelayFrames = 0
    private var delayFadeLeft = 0
    private var delayFadeTotal = 1

    private var buffer = FloatArray(0)
    private var bufferFrames = 0
    private var writeFrame = 0

    private var damp = FloatArray(0)
    private var tailDirty = false

    private var revBuffersL = Array(4) { FloatArray(0) }
    private var revBuffersR = Array(4) { FloatArray(0) }
    private var revIdxL = IntArray(4)
    private var revIdxR = IntArray(4)
    private var revDampL = FloatArray(4)
    private var revDampR = FloatArray(4)

    private val maxDelayMs = 1_500f

    fun setTail(wetLevel: Float, delayMs: Float, feedbackAmount: Float, dryLevel: Float = 1f) {
        latchedIsReverb = delayMs <= 120f
        targetWet = (wetLevel.coerceIn(0f, 1f) * WET_CEILING)
        targetDelayMs = delayMs.coerceIn(20f, maxDelayMs)
        targetFeedback = feedbackAmount.coerceIn(0f, 0.72f)
        targetDry = dryLevel.coerceIn(0f, 1f)
    }

    fun resetTail() {
        targetWet = 0f
        targetFeedback = 0f
        targetDry = 1f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.TRANSITION_EFFECTS) ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        ) {
            sampleRate = 0
            channelCount = 0
            bufferFrames = 0
            buffer = FloatArray(0)
            damp = FloatArray(0)
            delayFrames = 0
            revBuffersL = Array(4) { FloatArray(0) }
            revBuffersR = Array(4) { FloatArray(0) }
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        bufferFrames = ((maxDelayMs / 1000f) * sampleRate).toInt().coerceAtLeast(1)
        buffer = FloatArray(bufferFrames * channelCount)
        damp = FloatArray(channelCount)
        delayFrames = (targetDelayMs / 1000f * sampleRate).toInt().coerceIn(1, bufferFrames)
        nextDelayFrames = delayFrames
        delayFadeLeft = 0
        for (t in 0 until 4) {
            val lenL = ((REVERB_TAPS_L_MS[t] / 1000f) * sampleRate).toInt().coerceAtLeast(16)
            val lenR = ((REVERB_TAPS_R_MS[t] / 1000f) * sampleRate).toInt().coerceAtLeast(16)
            revBuffersL[t] = FloatArray(lenL)
            revBuffersR[t] = FloatArray(lenR)
            revIdxL[t] = 0
            revIdxR[t] = 0
            revDampL[t] = 0f
            revDampR[t] = 0f
        }
        return inputAudioFormat
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        if (targetWet <= 0f && wet <= 0.001f) {
            clearBuffers()
        }
    }

    private fun clearBuffers() {
        tailDirty = false
        if (buffer.isNotEmpty()) buffer.fill(0f)
        if (damp.isNotEmpty()) damp.fill(0f)
        for (t in 0 until 4) {
            if (revBuffersL[t].isNotEmpty()) revBuffersL[t].fill(0f)
            if (revBuffersR[t].isNotEmpty()) revBuffersR[t].fill(0f)
            revIdxL[t] = 0
            revIdxR[t] = 0
            revDampL[t] = 0f
            revDampR[t] = 0f
        }
    }

    override fun onReset() {
        targetWet = 0f
        targetFeedback = 0f
        targetDry = 1f
        sampleRate = 0
        wet = 0f
        feedback = 0f
        dry = 1f
        delayFadeLeft = 0
        clearBuffers()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.TRANSITION_EFFECTS) ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        ) {
            val passthrough = replaceOutputBuffer(remaining)
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        val output = replaceOutputBuffer(remaining)
        if (remaining == 0) {
            output.flip()
            return
        }

        if (targetWet <= 0f && wet <= 0.001f && targetDry >= 1f && dry >= 0.999f) {
            if (tailDirty) clearBuffers()
            output.put(inputBuffer)
            output.flip()
            return
        }

        val frames = remaining / (2 * channelCount)
        if (frames <= 0 || sampleRate <= 0 || bufferFrames <= 0) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        tailDirty = true
        val perSampleEase = (1f / (EASE_MS / 1000f * sampleRate)).coerceIn(0f, 1f)
        val isReverb = latchedIsReverb

        if (isReverb && channelCount == 2 && revBuffersL[0].isNotEmpty()) {
            var wetV = wet
            var fbV = feedback
            var dryV = dry
            for (f in 0 until frames) {
                wetV += (targetWet - wetV) * perSampleEase
                fbV += (targetFeedback - fbV) * perSampleEase
                dryV += (targetDry - dryV) * perSampleEase
                val fbGain = (0.50f + fbV * 0.56f).coerceAtMost(0.84f)

                val inL = inputBuffer.short.toFloat()
                val inR = inputBuffer.short.toFloat()
                val sendL = dryV * inL
                val sendR = dryV * inR

                var sumL = 0f
                var sumR = 0f
                for (t in 0 until 4) {
                    val bufL = revBuffersL[t]
                    val idxL = revIdxL[t]
                    val rawL = bufL[idxL]
                    val dL = REVERB_DAMP * rawL + (1f - REVERB_DAMP) * revDampL[t]
                    revDampL[t] = dL

                    val bufR = revBuffersR[t]
                    val idxR = revIdxR[t]
                    val rawR = bufR[idxR]
                    val dR = REVERB_DAMP * rawR + (1f - REVERB_DAMP) * revDampR[t]
                    revDampR[t] = dR

                    bufL[idxL] = sendL + fbGain * (0.85f * dL + 0.15f * dR)
                    bufR[idxR] = sendR + fbGain * (0.85f * dR + 0.15f * dL)
                    revIdxL[t] = (idxL + 1) % bufL.size
                    revIdxR[t] = (idxR + 1) % bufR.size

                    val sign = if (t % 2 == 0) 1f else -1f
                    sumL += dL * sign
                    sumR += dR * sign
                }
                val outL = dryV * inL + wetV * (sumL * 0.35f)
                val outR = dryV * inR + wetV * (sumR * 0.35f)
                output.putShort(softClipPcm16(outL))
                output.putShort(softClipPcm16(outR))
            }
            wet = wetV
            feedback = fbV
            dry = dryV
        } else {
            val targetFrames = (targetDelayMs / 1000f * sampleRate).toInt().coerceIn(1, bufferFrames)

            val fadeLen = (sampleRate / 50).coerceAtLeast(1)
            var ch = 0
            var wetV = wet
            var fbV = feedback
            var dryV = dry
            while (inputBuffer.remaining() >= 2) {
                val x = inputBuffer.short.toFloat()

                if (ch == 0) {
                    wetV += (targetWet - wetV) * perSampleEase
                    fbV += (targetFeedback - fbV) * perSampleEase
                    dryV += (targetDry - dryV) * perSampleEase

                    if (wetV <= 0.002f) {
                        delayFrames = targetFrames
                        nextDelayFrames = targetFrames
                        delayFadeLeft = 0
                    } else if (delayFadeLeft == 0 && targetFrames != delayFrames) {
                        nextDelayFrames = targetFrames
                        delayFadeTotal = fadeLen
                        delayFadeLeft = fadeLen
                    }
                }

                val writeIdx = writeFrame * channelCount + ch
                val readFrame = (writeFrame - delayFrames + bufferFrames) % bufferFrames
                var raw = buffer[readFrame * channelCount + ch]
                if (delayFadeLeft > 0) {
                    val nextReadFrame = (writeFrame - nextDelayFrames + bufferFrames) % bufferFrames
                    val blend = 1f - delayFadeLeft.toFloat() / delayFadeTotal.toFloat()
                    raw += blend * (buffer[nextReadFrame * channelCount + ch] - raw)
                }
                val damped = DAMP_COEFF * raw + (1f - DAMP_COEFF) * damp[ch]
                damp[ch] = damped

                buffer[writeIdx] = dryV * x + fbV * damped
                val y = dryV * x + wetV * damped

                output.putShort(softClipPcm16(y))

                ch++
                if (ch == channelCount) {
                    ch = 0
                    writeFrame = (writeFrame + 1) % bufferFrames
                    if (delayFadeLeft > 0) {
                        delayFadeLeft--
                        if (delayFadeLeft == 0) {
                            delayFrames = nextDelayFrames
                        }
                    }
                }
            }
            wet = wetV
            feedback = fbV
            dry = dryV
        }

        if (inputBuffer.hasRemaining()) {
            output.put(inputBuffer)
        }
        output.flip()
    }

    companion object {
        private const val WET_CEILING = 0.60f

        private const val EASE_MS = 15f

        private const val DAMP_COEFF = 0.55f

        private const val REVERB_DAMP = 0.42f
        private val REVERB_TAPS_L_MS = floatArrayOf(29.7f, 37.1f, 43.3f, 53.9f)
        private val REVERB_TAPS_R_MS = floatArrayOf(31.3f, 39.7f, 46.1f, 57.7f)
    }
}
