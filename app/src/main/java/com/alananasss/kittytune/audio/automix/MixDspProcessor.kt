package com.alananasss.kittytune.audio.automix

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.alananasss.kittytune.audio.AudioRoutingMatrix
import com.alananasss.kittytune.audio.AudioStage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

@UnstableApi
class MixDspProcessor : BaseAudioProcessor() {

    @Volatile var automation: MixDspAutomation? = null
        set(value) {
            field = value
            if (value == null) midDuckGain = 1f
            if (value != null) runCatching { core?.prepareFor(value) }
        }

    @Volatile var midDuckGain: Float = 1f

    @Volatile
    var streamTimeUs: Long = C.TIME_UNSET
        private set

    @Volatile
    var lastInputAtMs: Long = 0L
        private set

    @Volatile
    private var pendingAnchorUs: Long = C.TIME_UNSET
    private var lastReportedUs: Long = C.TIME_UNSET

    @Volatile
    private var core: MixDspCore? = null
    private var coreSampleRate: Int = 0
    private var coreChannelCount: Int = 0
    private var anchorUs: Long = 0L
    private var framesSinceAnchor: Long = 0L
    private var scratch = FloatArray(0)

    fun onBufferTime(songTimeUs: Long) {
        if (songTimeUs == lastReportedUs) return
        lastReportedUs = songTimeUs
        pendingAnchorUs = songTimeUs
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (!AudioRoutingMatrix.isRouted(AudioStage.MIX_SWEEP)) {
            return inputAudioFormat
        }
        val supported = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount in 1..MAX_CHANNELS
        return if (supported) inputAudioFormat else AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        framesSinceAnchor = 0L
        lastReportedUs = C.TIME_UNSET
        pendingAnchorUs = C.TIME_UNSET
        anchorUs = 0L
        streamTimeUs = C.TIME_UNSET
        val format = inputAudioFormat
        if (format != AudioFormat.NOT_SET && format.sampleRate > 0 && format.channelCount > 0) {
            if (core == null || coreSampleRate != format.sampleRate || coreChannelCount != format.channelCount) {
                core = MixDspCore(format.sampleRate, format.channelCount)
                coreSampleRate = format.sampleRate
                coreChannelCount = format.channelCount
            }
        } else {
            core = null
            coreSampleRate = 0
            coreChannelCount = 0
        }
    }

    override fun onReset() {
        core = null
        coreSampleRate = 0
        coreChannelCount = 0
        framesSinceAnchor = 0L
        streamTimeUs = C.TIME_UNSET
        pendingAnchorUs = C.TIME_UNSET
        lastReportedUs = C.TIME_UNSET
        midDuckGain = 1f
        scratch = FloatArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!AudioRoutingMatrix.isRouted(AudioStage.MIX_SWEEP)) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val format = inputAudioFormat
        if (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerFrame = format.channelCount * (if (isFloat) 4 else 2)
        if (bytesPerFrame <= 0 || format.sampleRate <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frames = remaining / bytesPerFrame
        val anchor = pendingAnchorUs
        if (anchor != C.TIME_UNSET) {
            pendingAnchorUs = C.TIME_UNSET
            anchorUs = anchor
            framesSinceAnchor = 0L
        }
        val startUs = anchorUs + framesSinceAnchor * 1_000_000L / format.sampleRate
        framesSinceAnchor += frames
        streamTimeUs = startUs
        lastInputAtMs = SystemClock.elapsedRealtime()

        val out = replaceOutputBuffer(remaining)
        val auto = automation
        val dsp = core ?: MixDspCore(format.sampleRate, format.channelCount).also {
            core = it
            coreSampleRate = format.sampleRate
            coreChannelCount = format.channelCount
        }
        val bufferEndUs = startUs + frames.toLong() * 1_000_000L / format.sampleRate
        if (frames == 0 || dsp.isIdle(auto, bufferEndUs)) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val samples = frames * format.channelCount
        if (scratch.size < samples) scratch = FloatArray(samples)
        val buf = scratch
        val input = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())
        if (isFloat) {
            input.asFloatBuffer().get(buf, 0, samples)
        } else {
            val shorts = input.asShortBuffer()
            for (i in 0 until samples) buf[i] = shorts.get(i) / 32768f
        }
        dsp.process(buf, frames, startUs, auto, midDuckGain)
        if (isFloat) {
            for (i in 0 until samples) out.putFloat(buf[i].coerceIn(-1f, 1f))
        } else {
            for (i in 0 until samples) {
                val s = buf[i]
                val scaled = if (s.isFinite()) (s * 32768f).coerceIn(-32768f, 32767f) else 0f
                out.putShort(scaled.roundToInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.position() + frames * bytesPerFrame)
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }

    private companion object {
        const val MAX_CHANNELS = 8
    }
}
