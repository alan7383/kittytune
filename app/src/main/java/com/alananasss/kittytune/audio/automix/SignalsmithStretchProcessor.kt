package com.alananasss.kittytune.audio.automix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.alananasss.kittytune.audio.AudioRoutingMatrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

@UnstableApi
class SignalsmithStretchProcessor : BaseAudioProcessor() {

    @Volatile private var speed: Float = 1f
    @Volatile private var pitch: Float = 1f
    @Volatile private var pendingPitchUpdate: Boolean = false
    @Volatile private var stretchLatched: Boolean = false

    @Volatile private var glideActive: Boolean = false
    @Volatile private var releaseOverrideActive: Boolean = false
    @Volatile private var releaseSourceSpeed: Float = 1f
    @Volatile private var releaseSourcePitch: Float = 1f
    @Volatile private var glideStartSpeed: Float = 1f
    @Volatile private var glideTargetSpeed: Float = 1f
    @Volatile private var glideStartPitch: Float = 1f
    @Volatile private var glideTargetPitch: Float = 1f
    @Volatile private var glideTotalFrames: Int = 0
    @Volatile private var glideDoneFrames: Int = 0

    private var nativeHandle: Long = 0L
    private var nativeChannels: Int = 0
    private var nativeSampleRate: Int = 0
    private var fractionalOut: Double = 0.0
    private var wasStretching: Boolean = false
    private var seekFramesNeeded: Int = 0
    private var outputLatencyFrames: Int = 0
    private var totalLatencyFrames: Int = 0
    @Volatile private var cachedTotalLatencyMs: Double = 0.0

    private var xfadeTotalFrames: Int = 0
    private var exitFadeTotalFrames: Int = 0
    private var coldFadeTotalFrames: Int = 0
    private var coldFadePos: Int = 0
    private var entryFadePos: Int = 0
    private var exitFadeLeft: Int = 0

    private var ringBuffer = FloatArray(0)
    private var ringCapacityFrames = 0
    private var ringWriteFrame = 0
    private var ringFilledFrames = 0
    private var seekScratch = FloatArray(0)

    private var dryDelayBuffer = FloatArray(0)
    private var dryDelayCapacityFrames = 0
    private var dryDelayPos = 0
    private var dryDelayFilledFrames = 0
    private var dryDelayActive = false
    private var dryScratch = FloatArray(0)

    private var inScratch = FloatArray(0)
    private var outScratch = FloatArray(0)

    fun setSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.25f, 4.0f)
        if (releaseOverrideActive && abs(clamped - releaseSourceSpeed) < 0.002f) {
            return
        }
        glideActive = false
        releaseOverrideActive = false
        if (abs(clamped - speed) > 1e-5f) {
            speed = clamped
            updateStretchLatch()
        }
    }

    fun setPitch(newPitch: Float) {
        val clamped = newPitch.coerceIn(0.5f, 2.0f)
        if (releaseOverrideActive && abs(clamped - releaseSourcePitch) < 0.002f) {
            return
        }
        glideActive = false
        releaseOverrideActive = false
        if (abs(clamped - pitch) > 1e-5f) {
            pitch = clamped
            pendingPitchUpdate = true
            updateStretchLatch()
        }
    }

    fun applyPlaybackParameters(newSpeed: Float, newPitch: Float) {
        val clampedSpeed = newSpeed.coerceIn(0.25f, 4.0f)
        val clampedPitch = newPitch.coerceIn(0.5f, 2.0f)
        if (releaseOverrideActive &&
            abs(clampedSpeed - releaseSourceSpeed) < 0.002f &&
            abs(clampedPitch - releaseSourcePitch) < 0.002f
        ) {
            return
        }
        glideActive = false
        releaseOverrideActive = false
        var changed = false
        if (abs(clampedSpeed - speed) > 1e-5f) {
            speed = clampedSpeed
            changed = true
        }
        if (abs(clampedPitch - pitch) > 1e-5f) {
            pitch = clampedPitch
            pendingPitchUpdate = true
            changed = true
        }
        if (changed) updateStretchLatch()
    }

    fun startReleaseGlide(targetSpeed: Float, targetPitch: Float, durationMs: Long = 1_800L) {
        val sr = nativeSampleRate.takeIf { it > 0 } ?: 44100
        val frames = ((sr * durationMs) / 1000L).toInt().coerceIn(sr / 4, sr * 6)
        releaseSourceSpeed = speed
        releaseSourcePitch = pitch
        glideStartSpeed = speed
        glideTargetSpeed = targetSpeed.coerceIn(0.25f, 4.0f)
        glideStartPitch = pitch
        glideTargetPitch = targetPitch.coerceIn(0.5f, 2.0f)
        glideTotalFrames = frames
        glideDoneFrames = 0
        releaseOverrideActive = true
        glideActive = true
    }

    fun clearReleaseOverride() {
        glideActive = false
        releaseOverrideActive = false
    }

    fun cancelReleaseGlide() {
        glideActive = false
    }

    fun currentEffectiveSpeed(): Float = speed

    private fun updateStretchLatch() {
        val ds = abs(speed - 1f)
        val dp = abs(pitch - 1f)
        stretchLatched = if (stretchLatched) {
            ds >= SPEED_EXIT_THRESHOLD || dp >= PITCH_EXIT_THRESHOLD
        } else {
            ds >= SPEED_ENTER_THRESHOLD || dp >= PITCH_ENTER_THRESHOLD
        }
    }

    fun isStretching(): Boolean =
        AutomixNative.available &&
            !AudioRoutingMatrix.isBitPerfectActive() &&
            stretchLatched

    fun activeLatencyMs(): Double = if (isStretching()) cachedTotalLatencyMs else 0.0

    fun getMediaDuration(playoutDuration: Long): Long {
        if (!isStretching()) return playoutDuration
        return (playoutDuration.toDouble() * speed.toDouble()).toLong()
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (!AutomixNative.available || AudioRoutingMatrix.isBitPerfectActive()) {
            return inputAudioFormat
        }
        val supported = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount in 1..2 &&
            inputAudioFormat.sampleRate > 0
        return if (supported) inputAudioFormat else AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        if (releaseOverrideActive) {
            glideActive = false
            speed = glideTargetSpeed
            pitch = glideTargetPitch
            pendingPitchUpdate = true
        } else {
            glideActive = false
        }
        fractionalOut = 0.0
        wasStretching = false
        entryFadePos = 0
        coldFadePos = 0
        exitFadeLeft = 0
        ringWriteFrame = 0
        ringFilledFrames = 0
        dryDelayPos = 0
        dryDelayFilledFrames = 0
        dryDelayActive = false
        updateStretchLatch()
        val fmt = inputAudioFormat
        val encSupported = fmt.encoding == C.ENCODING_PCM_16BIT || fmt.encoding == C.ENCODING_PCM_FLOAT
        if (AutomixNative.available && !AudioRoutingMatrix.isBitPerfectActive() && encSupported && fmt != AudioFormat.NOT_SET && fmt.channelCount in 1..2 && fmt.sampleRate > 0) {
            xfadeTotalFrames = (fmt.sampleRate * XFADE_MS / 1000).coerceIn(256, 2048)
            exitFadeTotalFrames = (fmt.sampleRate * EXIT_XFADE_MS / 1000).coerceIn(512, 4096)
            coldFadeTotalFrames = (fmt.sampleRate * COLD_FADE_MS / 1000).coerceIn(128, 1024)
            if (nativeHandle != 0L &&
                (nativeChannels != fmt.channelCount || nativeSampleRate != fmt.sampleRate)
            ) {
                releaseNative()
            }
            if (nativeHandle == 0L) {
                nativeHandle = nativeCreate(fmt.channelCount, fmt.sampleRate)
                nativeChannels = fmt.channelCount
                nativeSampleRate = fmt.sampleRate
            } else {
                nativeReset(nativeHandle)
            }
            if (nativeHandle != 0L) {
                nativeSetTranspose(nativeHandle, pitch)
                pendingPitchUpdate = false
                val inLat = nativeInputLatency(nativeHandle).coerceAtLeast(0)
                outputLatencyFrames = nativeOutputLatency(nativeHandle).coerceAtLeast(0)
                totalLatencyFrames = (inLat + outputLatencyFrames).coerceIn(0, MAX_RING_FRAMES)
                cachedTotalLatencyMs = if (fmt.sampleRate > 0) {
                    (totalLatencyFrames * 1000.0) / fmt.sampleRate.toDouble()
                } else 0.0
                seekFramesNeeded = nativeSeekLength(nativeHandle).coerceIn(1024, MAX_RING_FRAMES)
                ringCapacityFrames = (seekFramesNeeded + outputLatencyFrames).coerceIn(2048, MAX_RING_FRAMES)
                val capSamples = ringCapacityFrames * fmt.channelCount
                if (ringBuffer.size != capSamples) ringBuffer = FloatArray(capSamples)

                dryDelayCapacityFrames = totalLatencyFrames
                val delaySamples = dryDelayCapacityFrames * fmt.channelCount
                if (dryDelayBuffer.size != delaySamples) {
                    dryDelayBuffer = FloatArray(delaySamples)
                } else {
                    dryDelayBuffer.fill(0f)
                }
            }
        }
    }

    override fun onReset() {
        releaseNative()
        glideActive = false
        releaseOverrideActive = false
        fractionalOut = 0.0
        wasStretching = false
        stretchLatched = false
        entryFadePos = 0
        coldFadePos = 0
        exitFadeLeft = 0
        ringWriteFrame = 0
        ringFilledFrames = 0
        ringCapacityFrames = 0
        outputLatencyFrames = 0
        totalLatencyFrames = 0
        cachedTotalLatencyMs = 0.0
        dryDelayCapacityFrames = 0
        dryDelayPos = 0
        dryDelayFilledFrames = 0
        dryDelayActive = false
        ringBuffer = FloatArray(0)
        dryDelayBuffer = FloatArray(0)
        dryScratch = FloatArray(0)
        seekScratch = FloatArray(0)
        inScratch = FloatArray(0)
        outScratch = FloatArray(0)
    }

    fun releaseNative() {
        val h = nativeHandle
        nativeHandle = 0L
        nativeChannels = 0
        nativeSampleRate = 0
        if (h != 0L && AutomixNative.available) {
            nativeDestroy(h)
        }
    }

    private fun pushToRing(samples: FloatArray, frames: Int, channels: Int) {
        val cap = ringCapacityFrames
        if (cap <= 0 || frames <= 0) return
        val startFrame = if (frames >= cap) frames - cap else 0
        val count = frames - startFrame
        if (count >= cap) {
            System.arraycopy(samples, startFrame * channels, ringBuffer, 0, cap * channels)
            ringWriteFrame = 0
            ringFilledFrames = cap
            return
        }
        val firstPart = min(count, cap - ringWriteFrame)
        System.arraycopy(samples, startFrame * channels, ringBuffer, ringWriteFrame * channels, firstPart * channels)
        val remain = count - firstPart
        if (remain > 0) {
            System.arraycopy(samples, (startFrame + firstPart) * channels, ringBuffer, 0, remain * channels)
        }
        ringWriteFrame = (ringWriteFrame + count) % cap
        ringFilledFrames = min(cap, ringFilledFrames + count)
    }

    private fun stepDryDelay(input: FloatArray, delayedOut: FloatArray?, frames: Int, channels: Int) {
        val cap = dryDelayCapacityFrames
        if (cap <= 0 || frames <= 0) {
            if (delayedOut != null) {
                System.arraycopy(input, 0, delayedOut, 0, frames * channels)
            }
            return
        }
        var pos = dryDelayPos
        var filled = dryDelayFilledFrames
        val buf = dryDelayBuffer
        for (f in 0 until frames) {
            val inBase = f * channels
            val dBase = pos * channels
            if (delayedOut != null) {
                if (filled >= cap) {
                    for (c in 0 until channels) delayedOut[inBase + c] = buf[dBase + c]
                } else {
                    for (c in 0 until channels) delayedOut[inBase + c] = 0f
                }
            }
            for (c in 0 until channels) buf[dBase + c] = input[inBase + c]
            pos++
            if (pos == cap) pos = 0
            if (filled < cap) filled++
        }
        dryDelayPos = pos
        dryDelayFilledFrames = filled
    }

    private fun primeFromRing(handle: Long, channels: Int, rate: Double): Boolean {
        val avail = ringFilledFrames
        val cap = ringCapacityFrames
        if (avail <= 0 || cap <= 0) return false
        val samplesNeeded = avail * channels
        if (seekScratch.size < samplesNeeded) seekScratch = FloatArray(samplesNeeded)
        val oldestFrame = (ringWriteFrame - avail + cap) % cap
        val firstPart = min(avail, cap - oldestFrame)
        System.arraycopy(ringBuffer, oldestFrame * channels, seekScratch, 0, firstPart * channels)
        val remain = avail - firstPart
        if (remain > 0) {
            System.arraycopy(ringBuffer, 0, seekScratch, firstPart * channels, remain * channels)
        }
        nativeSeek(handle, seekScratch, avail, rate)
        return true
    }

    private fun softLimit(v: Float): Float {
        if (!v.isFinite()) return 0f
        val a = abs(v)
        if (a <= LIMIT_KNEE) return v
        val room = LIMIT_CEIL - LIMIT_KNEE
        return sign(v) * (LIMIT_KNEE + room * tanh(((a - LIMIT_KNEE) / room).toDouble()).toFloat())
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val fmt = inputAudioFormat
        if (AudioRoutingMatrix.isBitPerfectActive() ||
            (fmt.encoding != C.ENCODING_PCM_16BIT && fmt.encoding != C.ENCODING_PCM_FLOAT)
        ) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val handle = nativeHandle
        val channels = fmt.channelCount
        val isFloat = fmt.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val bytesPerFrame = channels * bytesPerSample
        val inFrames = if (bytesPerFrame > 0) remaining / bytesPerFrame else 0

        if (handle == 0L || channels !in 1..2 || inFrames <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val inSamples = inFrames * channels
        if (inScratch.size < inSamples) inScratch = FloatArray(inSamples)

        if (glideActive) {
            val total = glideTotalFrames.coerceAtLeast(1)
            val nextDone = (glideDoneFrames + inFrames).coerceAtMost(total)
            glideDoneFrames = nextDone
            val t = nextDone.toFloat() / total.toFloat()
            val eased = t * t * (3f - 2f * t)
            speed = glideStartSpeed + (glideTargetSpeed - glideStartSpeed) * eased
            val nextPitch = glideStartPitch + (glideTargetPitch - glideStartPitch) * eased
            if (abs(nextPitch - pitch) > 1e-4f) {
                pitch = nextPitch
                pendingPitchUpdate = true
            }
            if (nextDone >= total) {
                speed = glideTargetSpeed
                if (abs(glideTargetPitch - pitch) > 1e-5f) {
                    pitch = glideTargetPitch
                    pendingPitchUpdate = true
                }
                glideActive = false
            }
            updateStretchLatch()
        }

        val stretchingNow = isStretching()

        if (!stretchingNow && !wasStretching && exitFadeLeft <= 0) {
            if (!dryDelayActive) {
                if (ringCapacityFrames > 0 || dryDelayCapacityFrames > 0) {
                    val peek = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
                    if (isFloat) {
                        peek.asFloatBuffer().get(inScratch, 0, inSamples)
                    } else {
                        val shorts = peek.asShortBuffer()
                        for (i in 0 until inSamples) inScratch[i] = shorts.get(i) / 32768f
                    }
                    pushToRing(inScratch, inFrames, channels)
                    stepDryDelay(inScratch, null, inFrames, channels)
                }
                fractionalOut = 0.0
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
                return
            }
            val inp = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
            if (isFloat) {
                inp.asFloatBuffer().get(inScratch, 0, inSamples)
            } else {
                val shorts = inp.asShortBuffer()
                for (i in 0 until inSamples) inScratch[i] = shorts.get(i) / 32768f
            }
            inputBuffer.position(inputBuffer.position() + inFrames * bytesPerFrame)
            if (outScratch.size < inSamples) outScratch = FloatArray(inSamples)
            pushToRing(inScratch, inFrames, channels)
            stepDryDelay(inScratch, outScratch, inFrames, channels)
            fractionalOut = 0.0
            writeOutputBuffer(outScratch, inFrames, channels, isFloat, bytesPerFrame)
            return
        }

        val inp = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        if (isFloat) {
            inp.asFloatBuffer().get(inScratch, 0, inSamples)
        } else {
            val shorts = inp.asShortBuffer()
            for (i in 0 until inSamples) inScratch[i] = shorts.get(i) / 32768f
        }
        inputBuffer.position(inputBuffer.position() + inFrames * bytesPerFrame)

        if (!stretchingNow) {
            if (wasStretching) {
                wasStretching = false
                exitFadeLeft = exitFadeTotalFrames.coerceAtLeast(512)
                nativeSetTranspose(handle, 1f)
                pendingPitchUpdate = false
                fractionalOut = 0.0
                if (dryDelayCapacityFrames > 0 && dryDelayFilledFrames >= dryDelayCapacityFrames) {
                    dryDelayActive = true
                }
            }
            val outFrames = inFrames
            val outSamples = outFrames * channels
            if (outScratch.size < outSamples) outScratch = FloatArray(outSamples)
            if (dryScratch.size < outSamples) dryScratch = FloatArray(outSamples)
            nativeProcess(handle, inScratch, inFrames, outScratch, outFrames)
            pushToRing(inScratch, inFrames, channels)
            val dryRef = if (dryDelayActive) {
                stepDryDelay(inScratch, dryScratch, inFrames, channels)
                dryScratch
            } else {
                stepDryDelay(inScratch, null, inFrames, channels)
                inScratch
            }

            val totalFade = exitFadeTotalFrames.coerceAtLeast(1).toDouble()
            for (f in 0 until outFrames) {
                val wetGain: Float
                val dryGain: Float
                if (exitFadeLeft > 0) {
                    val fracDone = 1.0 - (exitFadeLeft / totalFade)
                    exitFadeLeft--
                    wetGain = cos(fracDone * (PI * 0.5)).toFloat()
                    dryGain = sin(fracDone * (PI * 0.5)).toFloat()
                } else {
                    wetGain = 0f
                    dryGain = 1f
                }
                val base = f * channels
                for (c in 0 until channels) {
                    val blended = outScratch[base + c] * wetGain + dryRef[base + c] * dryGain
                    outScratch[base + c] = softLimit(blended)
                }
            }
            writeOutputBuffer(outScratch, outFrames, channels, isFloat, bytesPerFrame)
            return
        }

        val curSpeed = speed.toDouble().coerceIn(0.25, 4.0)
        val fadeTotal = xfadeTotalFrames.coerceAtLeast(1)
        if (!wasStretching) {
            val primed = primeFromRing(handle, channels, curSpeed)
            nativeSetTranspose(handle, pitch)
            pendingPitchUpdate = false
            wasStretching = true
            exitFadeLeft = 0
            entryFadePos = if (primed) 0 else fadeTotal
            coldFadePos = if (primed) coldFadeTotalFrames else 0
        } else if (pendingPitchUpdate) {
            nativeSetTranspose(handle, pitch)
            pendingPitchUpdate = false
        }

        val exactOut = inFrames.toDouble() / curSpeed + fractionalOut
        val outFrames = exactOut.toInt().coerceAtLeast(1)
        fractionalOut = exactOut - outFrames

        val outSamples = outFrames * channels
        if (outScratch.size < outSamples) outScratch = FloatArray(outSamples)

        nativeProcess(handle, inScratch, inFrames, outScratch, outFrames)
        pushToRing(inScratch, inFrames, channels)

        val needDryBlend = entryFadePos < fadeTotal
        val entryDryRef = if (needDryBlend && dryDelayActive && dryDelayCapacityFrames > 0) {
            if (dryScratch.size < inSamples) dryScratch = FloatArray(inSamples)
            stepDryDelay(inScratch, dryScratch, inFrames, channels)
            dryScratch
        } else {
            stepDryDelay(inScratch, null, inFrames, channels)
            inScratch
        }

        for (f in 0 until outFrames) {
            val base = f * channels
            if (entryFadePos < fadeTotal) {
                val fracDone = (entryFadePos + 1).toDouble() / fadeTotal.toDouble()
                val wetGain = sin(fracDone * (PI * 0.5)).toFloat()
                val dryGain = cos(fracDone * (PI * 0.5)).toFloat()
                val inIdx = min(inFrames - 1, (f * inFrames) / outFrames) * channels
                for (c in 0 until channels) {
                    val blended = outScratch[base + c] * wetGain + entryDryRef[inIdx + c] * dryGain
                    outScratch[base + c] = softLimit(blended)
                }
                entryFadePos++
            } else if (coldFadePos < coldFadeTotalFrames) {
                val g = (coldFadePos + 1).toFloat() / coldFadeTotalFrames.coerceAtLeast(1).toFloat()
                for (c in 0 until channels) {
                    outScratch[base + c] = softLimit(outScratch[base + c] * g)
                }
                coldFadePos++
            } else {
                for (c in 0 until channels) {
                    outScratch[base + c] = softLimit(outScratch[base + c])
                }
            }
        }
        writeOutputBuffer(outScratch, outFrames, channels, isFloat, bytesPerFrame)
    }

    private fun writeOutputBuffer(
        samples: FloatArray,
        outFrames: Int,
        channels: Int,
        isFloat: Boolean,
        bytesPerFrame: Int,
    ) {
        val outSamples = outFrames * channels
        val out = replaceOutputBuffer(outFrames * bytesPerFrame).order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until outSamples) {
                out.putFloat(samples[i].coerceIn(-1f, 1f))
            }
        } else {
            for (i in 0 until outSamples) {
                out.putShort(
                    (samples[i] * 32768f).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort(),
                )
            }
        }
        out.flip()
    }

    companion object {
        private const val MAX_RING_FRAMES = 16384
        private const val XFADE_MS = 35
        private const val EXIT_XFADE_MS = 80
        private const val COLD_FADE_MS = 15
        private const val LIMIT_KNEE = 0.95f
        private const val LIMIT_CEIL = 0.999f
        private const val SPEED_ENTER_THRESHOLD = 0.0015f
        private const val SPEED_EXIT_THRESHOLD = 0.0008f
        private const val PITCH_ENTER_THRESHOLD = 0.001f
        private const val PITCH_EXIT_THRESHOLD = 0.0005f

        val available: Boolean get() = AutomixNative.available

        @JvmStatic private external fun nativeCreate(channels: Int, sampleRate: Int): Long
        @JvmStatic private external fun nativeDestroy(handle: Long)
        @JvmStatic private external fun nativeReset(handle: Long)
        @JvmStatic private external fun nativeSetTranspose(handle: Long, pitchFactor: Float)
        @JvmStatic private external fun nativeInputLatency(handle: Long): Int
        @JvmStatic private external fun nativeOutputLatency(handle: Long): Int
        @JvmStatic private external fun nativeSeekLength(handle: Long): Int
        @JvmStatic private external fun nativeSeek(
            handle: Long,
            input: FloatArray,
            inFrames: Int,
            playbackRate: Double,
        )
        @JvmStatic private external fun nativeProcess(
            handle: Long,
            input: FloatArray,
            inFrames: Int,
            output: FloatArray,
            outFrames: Int,
        )
    }
}
