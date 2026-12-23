package androidx.media3.common.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** media3's audio processor contract, so that every effect of the Android player runs here unchanged. */
interface AudioProcessor {
    data class AudioFormat(val sampleRate: Int, val channelCount: Int, val encoding: Int) {
        val bytesPerFrame: Int = channelCount * when (encoding) {
            C.ENCODING_PCM_16BIT -> 2; C.ENCODING_PCM_24BIT -> 3; C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4; C.ENCODING_PCM_8BIT -> 1; else -> C.LENGTH_UNSET
        }
        companion object { val NOT_SET = AudioFormat(-1, -1, C.ENCODING_INVALID) }
    }

    class UnhandledAudioFormatException(val inputAudioFormat: AudioFormat) : Exception("Unhandled input format: $inputAudioFormat")

    /** What a processor learns about the stream when it is flushed. */
    data class StreamMetadata(val positionOffsetUs: Long = 0) { companion object { val DEFAULT = StreamMetadata() } }

    fun configure(inputAudioFormat: AudioFormat): AudioFormat
    fun isActive(): Boolean
    fun queueInput(inputBuffer: ByteBuffer)
    fun queueEndOfStream()
    fun getOutput(): ByteBuffer
    fun isEnded(): Boolean
    fun flush(streamMetadata: StreamMetadata) { flush() }
    fun flush() { flush(StreamMetadata.DEFAULT) }
    fun reset()
    companion object { val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder()) }
}

abstract class BaseAudioProcessor : AudioProcessor {
    protected var inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
    protected var outputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingInput = AudioProcessor.AudioFormat.NOT_SET
    private var pendingOutput = AudioProcessor.AudioFormat.NOT_SET
    private var buffer = AudioProcessor.EMPTY_BUFFER
    private var output = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        pendingInput = inputAudioFormat
        pendingOutput = onConfigure(inputAudioFormat)
        return if (isActive()) pendingOutput else AudioProcessor.AudioFormat.NOT_SET
    }
    override fun isActive() = pendingOutput != AudioProcessor.AudioFormat.NOT_SET
    override fun queueEndOfStream() { inputEnded = true; onQueueEndOfStream() }
    override fun getOutput(): ByteBuffer = output.also { output = AudioProcessor.EMPTY_BUFFER }
    override fun isEnded() = inputEnded && output === AudioProcessor.EMPTY_BUFFER
    override fun flush() = flush(AudioProcessor.StreamMetadata.DEFAULT)
    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
        output = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        inputAudioFormat = pendingInput
        outputAudioFormat = pendingOutput
        onFlush(streamMetadata)
    }
    override fun reset() {
        flush()
        buffer = AudioProcessor.EMPTY_BUFFER
        pendingInput = AudioProcessor.AudioFormat.NOT_SET; pendingOutput = pendingInput
        inputAudioFormat = pendingInput; outputAudioFormat = pendingInput
        onReset()
    }

    protected fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (buffer.capacity() < size) buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()) else buffer.clear()
        output = buffer
        return buffer
    }
    protected fun hasPendingOutput() = output.hasRemaining()
    protected open fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    protected open fun onQueueEndOfStream() = Unit
    protected open fun onFlush() = Unit
    protected open fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = onFlush()
    protected open fun onReset() = Unit
}
