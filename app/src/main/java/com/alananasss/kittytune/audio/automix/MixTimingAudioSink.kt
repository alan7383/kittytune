package com.alananasss.kittytune.audio.automix

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

@UnstableApi
class MixTimingAudioSink(
    sink: AudioSink,
    private val processor: MixDspProcessor,
    private val seamProcessor: PrerenderedSeamAudioProcessor? = null,
) : ForwardingAudioSink(sink) {

    @Volatile
    private var streamOffsetUs: Long = 0L

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val songTimeUs = (presentationTimeUs - streamOffsetUs).coerceAtLeast(0L)
        processor.onBufferTime(songTimeUs)
        seamProcessor?.onBufferTime(songTimeUs)
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }
}
