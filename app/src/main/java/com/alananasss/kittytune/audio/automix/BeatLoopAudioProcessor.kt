package com.alananasss.kittytune.audio.automix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@UnstableApi
class BeatLoopAudioProcessor : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channelCount = 0

    @Volatile
    private var requestedLoopMs: Long = 0L

    private val armGeneration = AtomicInteger(0)

    private var activeGeneration: Int = 0
    private var targetLoopFrames: Int = 0
    private var captureBuf: ShortArray = ShortArray(0)
    private var capturedFrames: Int = 0
    private var playCursor: Int = 0
    private var isLooping: Boolean = false

    fun armLoop(loopDurationMs: Long) {
        val clamped = loopDurationMs.coerceIn(150L, MAX_LOOP_MS)
        requestedLoopMs = clamped
        armGeneration.incrementAndGet()
    }

    fun disarm() {
        requestedLoopMs = 0L
        armGeneration.incrementAndGet()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.TRANSITION_EFFECTS) ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount !in 1..2
        ) {
            sampleRate = 0
            channelCount = 0
            captureBuf = ShortArray(0)
            resetAudioState()
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        resetAudioState()
        return inputAudioFormat
    }

    private fun resetAudioState() {
        capturedFrames = 0
        playCursor = 0
        isLooping = false
        targetLoopFrames = 0
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        resetAudioState()
        activeGeneration = armGeneration.get() - 1
    }

    override fun onReset() {
        requestedLoopMs = 0L
        activeGeneration = armGeneration.incrementAndGet()
        sampleRate = 0
        channelCount = 0
        captureBuf = ShortArray(0)
        resetAudioState()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.TRANSITION_EFFECTS) ||
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            sampleRate <= 0 || channelCount <= 0
        ) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val gen = armGeneration.get()
        val reqMs = requestedLoopMs
        if (gen != activeGeneration) {
            activeGeneration = gen
            if (reqMs <= 0L) {
                resetAudioState()
            } else {
                val frames = ((reqMs.toDouble() / 1000.0) * sampleRate).toInt()
                    .coerceIn(1, (MAX_LOOP_MS * sampleRate / 1000L).toInt())
                val xfade = ((sampleRate * XFADE_MS) / 1000).coerceIn(16, (frames / 4).coerceAtLeast(16))
                val neededShorts = (frames + xfade) * channelCount
                if (captureBuf.size < neededShorts) {
                    captureBuf = ShortArray(neededShorts)
                }
                targetLoopFrames = frames
                capturedFrames = 0
                playCursor = 0
                isLooping = false
            }
        }

        if (targetLoopFrames <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameBytes = 2 * channelCount
        val frameCount = remaining / frameBytes
        if (frameCount <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)

        val xfadeFrames = ((sampleRate * XFADE_MS) / 1000).coerceIn(16, (targetLoopFrames / 4).coerceAtLeast(16))
        val totalCapFrames = targetLoopFrames + xfadeFrames

        for (f in 0 until frameCount) {
            if (!isLooping) {
                val baseIdx = capturedFrames * channelCount
                if (capturedFrames < targetLoopFrames) {
                    for (ch in 0 until channelCount) {
                        val s = inputBuffer.short
                        captureBuf[baseIdx + ch] = s
                        out.putShort(s)
                    }
                } else {
                    val k = capturedFrames - targetLoopFrames
                    val p = ((k + 1).toDouble() / xfadeFrames.toDouble()).coerceIn(0.0, 1.0)
                    val tailGain = cos(p * (PI * 0.5)).toFloat()
                    val headGain = sin(p * (PI * 0.5)).toFloat()
                    val headIdx = k * channelCount
                    for (ch in 0 until channelCount) {
                        val s = inputBuffer.short
                        captureBuf[baseIdx + ch] = s
                        val headS = captureBuf[headIdx + ch].toFloat()
                        val mixed = (s.toFloat() * tailGain + headS * headGain)
                            .coerceIn(-32768f, 32767f).toInt().toShort()
                        out.putShort(mixed)
                    }
                }
                capturedFrames++
                if (capturedFrames >= totalCapFrames) {
                    isLooping = true
                    playCursor = xfadeFrames.coerceAtMost(targetLoopFrames - 1)
                }
            } else {
                for (ch in 0 until channelCount) {
                    inputBuffer.short
                }
                val readIdx = playCursor * channelCount
                if (playCursor >= targetLoopFrames) {
                    val k = playCursor - targetLoopFrames
                    val p = ((k + 1).toDouble() / xfadeFrames.toDouble()).coerceIn(0.0, 1.0)
                    val tailGain = cos(p * (PI * 0.5)).toFloat()
                    val headGain = sin(p * (PI * 0.5)).toFloat()
                    val headIdx = k * channelCount
                    for (ch in 0 until channelCount) {
                        val tailS = captureBuf[readIdx + ch].toFloat()
                        val headS = captureBuf[headIdx + ch].toFloat()
                        val mixed = (tailS * tailGain + headS * headGain)
                            .coerceIn(-32768f, 32767f).toInt().toShort()
                        out.putShort(mixed)
                    }
                } else {
                    for (ch in 0 until channelCount) {
                        out.putShort(captureBuf[readIdx + ch])
                    }
                }
                playCursor++
                if (playCursor >= totalCapFrames) {
                    playCursor = xfadeFrames.coerceAtMost(targetLoopFrames - 1)
                }
            }
        }

        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer)
        }
        out.flip()
    }

    companion object {
        private const val MAX_LOOP_MS = 12_000L
        private const val XFADE_MS = 6
    }
}
