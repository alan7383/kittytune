package com.alananasss.kittytune.audio.automix

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

@UnstableApi
class FastCaptureAudioSink(
    private val targetDurationUs: Long,
    private val shouldCancel: () -> Boolean = { false },
    private val onComplete: () -> Unit = {},
    private val keepStereo: Boolean = false,
) : AudioSink {

    class CapturedPcm(
        val samples: FloatArray,
        val sampleRate: Int,
        val firstSampleTimeUs: Long,
        val channels: Int = 1,
    )

    private var listener: AudioSink.Listener? = null
    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    private val chunks = ArrayList<FloatArray>()
    private var totalFrames = 0
    private var capturedDurationUs: Long = 0L
    private var lastPositionUs: Long = 0L
    private var firstSampleTimeUs: Long = -1L
    private var isEndedFlag: Boolean = false
    @Volatile private var streamOffsetUs: Long = 0L
    private val completed = java.util.concurrent.atomic.AtomicBoolean(false)

    private var cachedPcm: CapturedPcm? = null

    private fun fireCompleteOnce() {
        if (completed.compareAndSet(false, true)) {
            onComplete()
        }
    }

    @Synchronized
    fun getPcm(): CapturedPcm? {
        if (cachedPcm != null) return cachedPcm
        if (chunks.isEmpty() || sampleRate <= 0) return null
        val total = chunks.sumOf { it.size }
        val all = FloatArray(total)
        var pos = 0
        for (c in chunks) {
            c.copyInto(all, pos)
            pos += c.size
        }
        val result = CapturedPcm(
            all, sampleRate, if (firstSampleTimeUs >= 0L) firstSampleTimeUs else 0L,
            channels = if (keepStereo) 2 else 1,
        )
        cachedPcm = result
        return result
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
    }

    override fun supportsFormat(format: Format): Boolean =
        MimeTypes.AUDIO_RAW == format.sampleMimeType && (
            format.pcmEncoding == C.ENCODING_PCM_16BIT ||
                format.pcmEncoding == C.ENCODING_PCM_24BIT ||
                format.pcmEncoding == C.ENCODING_PCM_32BIT ||
                format.pcmEncoding == C.ENCODING_PCM_FLOAT
        )

    override fun getFormatSupport(format: Format): Int =
        if (supportsFormat(format)) {
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        } else {
            AudioSink.SINK_FORMAT_UNSUPPORTED
        }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = lastPositionUs

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?
    ) {
        val newRate = if (inputFormat.sampleRate > 0) inputFormat.sampleRate else 44100
        val newChannels = if (inputFormat.channelCount > 0) inputFormat.channelCount else 2
        val newEncoding = if (inputFormat.pcmEncoding != C.ENCODING_INVALID) inputFormat.pcmEncoding else C.ENCODING_PCM_16BIT
        synchronized(this) {
            if (chunks.isNotEmpty() && (newRate != sampleRate || newChannels != channelCount || newEncoding != pcmEncoding)) {
                chunks.clear()
                totalFrames = 0
                capturedDurationUs = 0L
                firstSampleTimeUs = -1L
                cachedPcm = null
            }
            sampleRate = newRate
            channelCount = newChannels
            pcmEncoding = newEncoding
        }
        android.util.Log.d("FastCaptureAudioSink", "configure: rate=$sampleRate, channels=$channelCount, encoding=$pcmEncoding, inputFormat=$inputFormat")
    }

    override fun play() {
        android.util.Log.d("FastCaptureAudioSink", "play() called")
    }

    override fun pause() {
        android.util.Log.d("FastCaptureAudioSink", "pause() called")
    }

    override fun flush() {
        android.util.Log.d("FastCaptureAudioSink", "flush() called (completed=${completed.get()})")
        if (!completed.get()) {
            synchronized(this) {
                chunks.clear()
                totalFrames = 0
                capturedDurationUs = 0L
                lastPositionUs = 0L
                firstSampleTimeUs = -1L
                cachedPcm = null
            }
        }
    }

    override fun reset() {
        android.util.Log.d("FastCaptureAudioSink", "reset() called (hasCached=${cachedPcm != null})")
        synchronized(this) {
            if (cachedPcm == null && chunks.isNotEmpty()) {
                cachedPcm = getPcm()
            }
            chunks.clear()
            totalFrames = 0
            capturedDurationUs = 0L
            lastPositionUs = 0L
            firstSampleTimeUs = -1L
            isEndedFlag = false
            completed.set(false)
        }
    }

    override fun release() {}

    override fun handleDiscontinuity() {
        android.util.Log.d("FastCaptureAudioSink", "handleDiscontinuity() called")
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val alreadyDone = synchronized(this) { capturedDurationUs >= targetDurationUs }
        if (shouldCancel() || alreadyDone) {
            buffer.position(buffer.limit())
            isEndedFlag = true
            fireCompleteOnce()
            return true
        }

        val normalizedPtsUs = (presentationTimeUs - streamOffsetUs).coerceAtLeast(0L)

        val remainingBytes = buffer.remaining()
        if (remainingBytes <= 0) return true

        val channels = max(1, channelCount)
        val rate = max(1, sampleRate)
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)

        val mono: FloatArray
        var framesInBuffer = 0
        when (pcmEncoding) {
            C.ENCODING_PCM_FLOAT -> {
                val fb = dup.asFloatBuffer()
                val frames = fb.remaining() / channels
                framesInBuffer = frames
                if (keepStereo) {
                    mono = FloatArray(frames * 2)
                    for (f in 0 until frames) {
                        val l = fb.get(f * channels)
                        val r = if (channels > 1) fb.get(f * channels + 1) else l
                        mono[2 * f] = l
                        mono[2 * f + 1] = r
                    }
                } else {
                    mono = FloatArray(frames)
                    for (f in 0 until frames) {
                        var acc = 0f
                        for (c in 0 until channels) acc += fb.get(f * channels + c)
                        mono[f] = acc / channels
                    }
                }
            }
            C.ENCODING_PCM_24BIT -> {
                val frameBytes = channels * 3
                val frames = remainingBytes / frameBytes
                framesInBuffer = frames
                val startPos = dup.position()
                val inv = 1f / 8388608f
                if (keepStereo) {
                    mono = FloatArray(frames * 2)
                    for (f in 0 until frames) {
                        val fOff = startPos + f * frameBytes
                        val lInt = (dup.get(fOff).toInt() and 0xFF) or
                            ((dup.get(fOff + 1).toInt() and 0xFF) shl 8) or
                            (dup.get(fOff + 2).toInt() shl 16)
                        val l = lInt * inv
                        val r = if (channels > 1) {
                            val rOff = fOff + 3
                            val rInt = (dup.get(rOff).toInt() and 0xFF) or
                                ((dup.get(rOff + 1).toInt() and 0xFF) shl 8) or
                                (dup.get(rOff + 2).toInt() shl 16)
                            rInt * inv
                        } else l
                        mono[2 * f] = l
                        mono[2 * f + 1] = r
                    }
                } else {
                    mono = FloatArray(frames)
                    for (f in 0 until frames) {
                        val fOff = startPos + f * frameBytes
                        var acc = 0f
                        for (c in 0 until channels) {
                            val cOff = fOff + c * 3
                            val vInt = (dup.get(cOff).toInt() and 0xFF) or
                                ((dup.get(cOff + 1).toInt() and 0xFF) shl 8) or
                                (dup.get(cOff + 2).toInt() shl 16)
                            acc += vInt * inv
                        }
                        mono[f] = acc / channels
                    }
                }
            }
            C.ENCODING_PCM_32BIT -> {
                val ib = dup.asIntBuffer()
                val frames = ib.remaining() / channels
                framesInBuffer = frames
                val inv = 1f / 2147483648f
                if (keepStereo) {
                    mono = FloatArray(frames * 2)
                    for (f in 0 until frames) {
                        val l = ib.get(f * channels) * inv
                        val r = if (channels > 1) ib.get(f * channels + 1) * inv else l
                        mono[2 * f] = l
                        mono[2 * f + 1] = r
                    }
                } else {
                    mono = FloatArray(frames)
                    for (f in 0 until frames) {
                        var acc = 0f
                        for (c in 0 until channels) acc += ib.get(f * channels + c) * inv
                        mono[f] = acc / channels
                    }
                }
            }
            C.ENCODING_PCM_16BIT -> {
                val sb = dup.asShortBuffer()
                val frames = sb.remaining() / channels
                framesInBuffer = frames
                val inv = 1f / 32768f
                if (keepStereo) {
                    mono = FloatArray(frames * 2)
                    for (f in 0 until frames) {
                        val l = sb.get(f * channels) * inv
                        val r = if (channels > 1) sb.get(f * channels + 1) * inv else l
                        mono[2 * f] = l
                        mono[2 * f + 1] = r
                    }
                } else {
                    mono = FloatArray(frames)
                    for (f in 0 until frames) {
                        var acc = 0f
                        for (c in 0 until channels) acc += sb.get(f * channels + c) * inv
                        mono[f] = acc / channels
                    }
                }
            }
            else -> {
                mono = FloatArray(0)
                framesInBuffer = 0
            }
        }

        val reachedTarget = if (mono.isNotEmpty() && framesInBuffer > 0) {
            val addedUs = framesInBuffer * 1_000_000L / rate
            synchronized(this) {
                if (firstSampleTimeUs < 0L) {
                    firstSampleTimeUs = normalizedPtsUs
                }
                chunks.add(mono)
                totalFrames += framesInBuffer
                capturedDurationUs += addedUs
                lastPositionUs = normalizedPtsUs + addedUs
                capturedDurationUs >= targetDurationUs
            }
        } else {
            synchronized(this) { capturedDurationUs >= targetDurationUs }
        }

        buffer.position(buffer.limit())

        if (reachedTarget) {
            isEndedFlag = true
            fireCompleteOnce()
        }

        return true
    }

    override fun playToEndOfStream() {
        android.util.Log.d("FastCaptureAudioSink", "playToEndOfStream() called -> onComplete()")
        isEndedFlag = true
        fireCompleteOnce()
    }

    override fun isEnded(): Boolean = isEndedFlag

    override fun hasPendingData(): Boolean = false

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {}

    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {}

    override fun getSkipSilenceEnabled(): Boolean = false

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {}

    override fun getAudioAttributes(): AudioAttributes? = null

    override fun setAudioSessionId(audioSessionId: Int) {}

    override fun setAuxEffectInfo(auxEffectInfo: androidx.media3.common.AuxEffectInfo) {}

    override fun enableTunnelingV21() {}

    override fun disableTunneling() {}

    override fun setVolume(volume: Float) {}

    override fun getAudioTrackBufferSizeUs(): Long = 0L
}
