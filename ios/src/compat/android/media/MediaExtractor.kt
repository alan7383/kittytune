@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.media

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.copyInto
import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPCMBuffer
import platform.Foundation.NSURL

class AudioFormat internal constructor(val sampleRate: Int, val encoding: Int) { companion object {
    const val ENCODING_INVALID = 0; const val ENCODING_PCM_16BIT = 2; const val ENCODING_PCM_8BIT = 3; const val ENCODING_PCM_FLOAT = 4; const val ENCODING_PCM_24BIT_PACKED = 21; const val ENCODING_PCM_32BIT = 22
    const val CHANNEL_OUT_MONO = 4; const val CHANNEL_OUT_STEREO = 12
} }

class MediaFormat internal constructor(values: Map<String, Any>) {
    private val values = values.toMutableMap()
    fun setInteger(key: String, value: Int) { values[key] = value }
    internal fun inShorts() = MediaFormat(values + (KEY_PCM_ENCODING to AudioFormat.ENCODING_PCM_16BIT))
    fun containsKey(key: String) = key in values
    fun getString(key: String): String? = values[key] as? String
    fun getInteger(key: String): Int = values[key] as? Int ?: throw NullPointerException(key)
    fun getInteger(key: String, fallback: Int): Int = values[key] as? Int ?: fallback
    fun getLong(key: String): Long = values[key] as? Long ?: throw NullPointerException(key)
    companion object { const val KEY_MIME = "mime"; const val KEY_SAMPLE_RATE = "sample-rate"; const val KEY_CHANNEL_COUNT = "channel-count"; const val KEY_DURATION = "durationUs"; const val KEY_PCM_ENCODING = "pcm-encoding"; const val KEY_BIT_RATE = "bitrate" }
}

/** The system decodes while it reads, so what comes out is already PCM and [MediaCodec] only hands it on. */
class MediaExtractor {
    private var file: AVAudioFile? = null
    private var block: AVAudioPCMBuffer? = null
    private var at = 0L
    private var frames = 0
    private var rate = 0.0
    private var line = FloatArray(0)
    private var out = ByteArray(0)

    fun setDataSource(context: Context, uri: Uri, headers: Map<String, String>?) {
        if (uri.scheme == "http" || uri.scheme == "https") throw IOException("Only files can be read")
        setDataSource(uri.path ?: throw IOException("No file: $uri"))
    }
    fun setDataSource(path: String, headers: Map<String, String>?) { if (path.startsWith("http")) throw IOException("Only files can be read"); setDataSource(path) }
    fun setDataSource(path: String) {
        val opened = AVAudioFile(forReading = NSURL.fileURLWithPath(path.removePrefix("file://")), error = null)
        if (opened.length <= 0) throw IOException("No audio in $path")
        file = opened; rate = opened.processingFormat.sampleRate
        block = AVAudioPCMBuffer(opened.processingFormat, FRAMES.toUInt())
        load()
    }
    private fun load() {
        val f = file ?: return; val b = block ?: return
        at = f.framePosition; b.frameLength = 0u
        frames = if (at < f.length && f.readIntoBuffer(b, null)) b.frameLength.toInt() else 0
    }
    val trackCount get() = if (file != null) 1 else 0
    fun getTrackFormat(index: Int): MediaFormat { val f = file ?: throw IllegalStateException("No source")
        return MediaFormat(mapOf(MediaFormat.KEY_MIME to "audio/raw", MediaFormat.KEY_SAMPLE_RATE to rate.toInt(), MediaFormat.KEY_CHANNEL_COUNT to f.processingFormat.channelCount.toInt(),
            MediaFormat.KEY_DURATION to (f.length * 1_000_000.0 / rate).toLong(), MediaFormat.KEY_PCM_ENCODING to AudioFormat.ENCODING_PCM_16BIT)) }
    fun selectTrack(index: Int) = Unit
    val sampleTime: Long get() = if (frames == 0) -1 else (at * 1_000_000.0 / rate).toLong()
    fun seekTo(timeUs: Long, mode: Int) { val f = file ?: return; f.framePosition = (timeUs * rate / 1_000_000).toLong().coerceIn(0, f.length); load() }
    fun advance(): Boolean { load(); return frames > 0 }
    fun readSampleData(buffer: ByteBuffer, offset: Int): Int {
        if (frames == 0) return -1
        val b = block!!; val channels = b.format.channelCount.toInt(); val data = b.floatChannelData ?: return -1
        val order = buffer.order(); buffer.order(ByteOrder.LITTLE_ENDIAN); buffer.position(offset)
        val size = frames * channels * 2
        if (out.size < size) out = ByteArray(size)
        if (line.size < frames) line = FloatArray(frames)
        val out = out; val line = line
        for (c in 0 until channels) {
            data[c]!!.copyInto(line, frames); var i = c * 2
            for (n in 0 until frames) { val v = (line[n] * 32767f).toInt().coerceIn(-32768, 32767); out[i] = v.toByte(); out[i + 1] = (v shr 8).toByte(); i += channels * 2 }
        }
        buffer.put(out, 0, size); buffer.position(offset); buffer.order(order)
        return size
    }
    fun release() { file = null; block = null; frames = 0 }
    companion object { const val SEEK_TO_PREVIOUS_SYNC = 0; const val SEEK_TO_CLOSEST_SYNC = 2; internal const val FRAMES = 4096 }
}

class MediaCodec private constructor() {
    class BufferInfo { var offset = 0; var size = 0; var presentationTimeUs = 0L; var flags = 0 }
    private val buffer = ByteBuffer.allocateDirect(MediaExtractor.FRAMES * 2 * 8)
    private var pending: BufferInfo? = null
    private var format: MediaFormat? = null
    val outputFormat: MediaFormat get() = format ?: throw IllegalStateException("Not configured")
    fun configure(format: MediaFormat, surface: Any?, crypto: Any?, flags: Int) { this.format = format.inShorts() }  /* whatever was asked for, this is what comes out */
    fun start() = Unit
    fun dequeueInputBuffer(timeoutUs: Long) = if (pending == null) 0 else -1
    fun getInputBuffer(index: Int): ByteBuffer? = buffer.also { it.clear() }
    fun queueInputBuffer(index: Int, offset: Int, size: Int, timeUs: Long, flags: Int) { pending = BufferInfo().also { it.offset = offset; it.size = size; it.presentationTimeUs = timeUs; it.flags = flags } }
    fun dequeueOutputBuffer(info: BufferInfo, timeoutUs: Long): Int { val p = pending ?: return INFO_TRY_AGAIN_LATER; info.offset = p.offset; info.size = p.size; info.presentationTimeUs = p.presentationTimeUs; info.flags = p.flags; return 0 }
    fun getOutputBuffer(index: Int): ByteBuffer? = buffer.also { it.clear() }
    fun releaseOutputBuffer(index: Int, render: Boolean) { pending = null }
    fun flush() { pending = null }
    fun stop() = Unit
    fun release() = Unit
    companion object { const val BUFFER_FLAG_END_OF_STREAM = 4; const val INFO_TRY_AGAIN_LATER = -1; const val INFO_OUTPUT_FORMAT_CHANGED = -2; fun createDecoderByType(mime: String) = MediaCodec() }
}
