@file:OptIn(kotlin.native.runtime.NativeRuntimeApi::class)

package androidx.media3.transformer

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.openReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.copyTo
import kotlin.math.log2
import kotlinx.cinterop.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.*
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.Foundation.NSURL

class Composition internal constructor()
class ExportResult internal constructor()
class ProgressHolder { var progress = 0 }
class Effects(val audioProcessors: List<AudioProcessor>, val videoEffects: List<Any>)
class EditedMediaItem private constructor(val item: MediaItem, val effects: Effects) {
    class Builder(private val item: MediaItem) { private var effects = Effects(emptyList(), emptyList())
        fun setRemoveVideo(v: Boolean) = this
        fun setEffects(v: Effects) = apply { effects = v }
        fun build() = EditedMediaItem(item, effects) }
}
class ExportException internal constructor(message: String?, cause: Throwable?, val errorCode: Int) : Exception(message, cause) {
    companion object { const val ERROR_CODE_UNSPECIFIED = 1000; const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED = 2001; const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002; const val ERROR_CODE_IO_BAD_HTTP_STATUS = 2004; const val ERROR_CODE_IO_FILE_NOT_FOUND = 2005 }
}
class AudioEncoderSettings private constructor(val bitrate: Int) { class Builder { private var bitrate = 256_000; fun setBitrate(v: Int) = apply { bitrate = v }; fun build() = AudioEncoderSettings(bitrate) } }
class DefaultEncoderFactory private constructor(internal val audio: AudioEncoderSettings) {
    class Builder(context: Context) { private var audio = AudioEncoderSettings.Builder().build(); fun setRequestedAudioEncoderSettings(v: AudioEncoderSettings) = apply { audio = v }; fun build() = DefaultEncoderFactory(audio) }
}
class DefaultDecoderFactory private constructor() { class Builder(context: Context) { fun build() = DefaultDecoderFactory() } }
class DefaultAssetLoaderFactory(context: Context, decoders: DefaultDecoderFactory, clock: androidx.media3.common.util.Clock, internal val sources: DefaultMediaSourceFactory, pictures: androidx.media3.datasource.DataSourceBitmapLoader)

/** Reads a song faster than it plays, through the effects and the system's stretcher, into an AAC file. */
class Transformer private constructor(private val sources: DefaultMediaSourceFactory, private val bitrate: Int, private val listener: Listener) {
    interface Listener { fun onCompleted(composition: Composition, exportResult: ExportResult) = Unit; fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) = Unit }
    class Builder(private val context: Context) {
        private var sources = DefaultMediaSourceFactory(context); private var bitrate = 256_000; private var listener: Listener = object : Listener {}
        fun setAudioMimeType(v: String) = this
        fun setEncoderFactory(v: DefaultEncoderFactory) = apply { bitrate = v.audio.bitrate }
        fun setAssetLoaderFactory(v: DefaultAssetLoaderFactory) = apply { sources = v.sources }
        fun addListener(v: Listener) = apply { listener = v }
        fun build() = Transformer(sources, bitrate, listener)
    }
    private var job: Job? = null
    @kotlin.concurrent.Volatile private var percent = 0
    fun getProgress(into: ProgressHolder): Int { into.progress = percent; return PROGRESS_STATE_AVAILABLE }
    fun cancel() { job?.cancel() }
    fun start(item: EditedMediaItem, path: String) {
        job = CoroutineScope(Dispatchers.Main).launch {
            val failure = try { withContext(Dispatchers.Default) { render(item, path) }; null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                ExportException(e.message, e, when {
                    e is PlaybackException -> e.errorCode
                    e is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> ExportException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    e is java.io.FileNotFoundException -> ExportException.ERROR_CODE_IO_FILE_NOT_FOUND
                    e is java.net.SocketTimeoutException -> ExportException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                    e is java.io.IOException -> ExportException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    else -> ExportException.ERROR_CODE_UNSPECIFIED
                })
            }
            if (failure == null) listener.onCompleted(Composition(), ExportResult()) else listener.onError(Composition(), ExportResult(), failure)
        }
    }

    private suspend fun render(item: EditedMediaItem, path: String) {
        val stretch = item.effects.audioProcessors.filterIsInstance<SonicAudioProcessor>().firstOrNull()
        val reader = openReader(sources.data, item.item.localConfiguration?.uri ?: throw java.io.IOException("Nothing to read"), 0) { _, _ -> null } ?: throw java.io.IOException("Protected audio cannot be read")
        val engine = AVAudioEngine()
        try {
            var format = AudioProcessor.AudioFormat(reader.sound.rate, reader.sound.channels, C.ENCODING_PCM_16BIT); val active = ArrayList<AudioProcessor>()
            for (p in item.effects.audioProcessors) if (p !is SonicAudioProcessor) { val out = p.configure(format); p.flush(); if (p.isActive()) { active += p; format = out } }
            val sound = AVAudioFormat(standardFormatWithSampleRate = format.sampleRate.toDouble(), channels = format.channelCount.toUInt())
            val node = AVAudioPlayerNode(); val pitch = AVAudioUnitTimePitch()
            val speed = (stretch?.speed ?: 1f).coerceIn(0.05f, 32f)
            pitch.rate = speed; pitch.pitch = (1200 * log2((stretch?.pitch ?: 1f).coerceIn(0.25f, 4f))).coerceIn(-2400f, 2400f); pitch.bypass = pitch.rate == 1f && pitch.pitch == 0f
            engine.attachNode(node); engine.attachNode(pitch); engine.connect(node, pitch, sound); engine.connect(pitch, engine.mainMixerNode, sound)
            if (!engine.enableManualRenderingMode(0L /* offline */, sound, BLOCK, null) || !engine.startAndReturnError(null)) error("The audio engine did not start")
            node.play()
            var file: AVAudioFile? = AVAudioFile(forWriting = NSURL.fileURLWithPath(path), settings = mapOf<Any?, Any?>(AVFormatIDKey to kAudioFormatMPEG4AAC.toLong(), AVSampleRateKey to sound.sampleRate, AVNumberOfChannelsKey to format.channelCount, AVEncoderBitRateKey to bitrate), error = null)
            val out = AVAudioPCMBuffer(engine.manualRenderingFormat, BLOCK)
            var queued = 0L; var written = 0L
            fun schedule(data: ByteBuffer) {
                val channels = format.channelCount; val frames = data.remaining() / format.bytesPerFrame; if (frames == 0) { data.position(data.limit()); return }
                val made = AVAudioPCMBuffer(sound, frames.toUInt()); val to = made.floatChannelData!!; data.order(ByteOrder.LITTLE_ENDIAN); val at = data.position()
                val line = FloatArray(frames)
                for (c in 0 until channels) { for (i in 0 until frames) line[i] = if (format.encoding == C.ENCODING_PCM_FLOAT) data.getFloat(at + (i * channels + c) * 4) else data.getShort(at + (i * channels + c) * 2) / 32768f; line.copyTo(to[c]!!, frames) }
                data.position(data.limit()); made.frameLength = frames.toUInt(); node.scheduleBuffer(made, completionHandler = null); queued += frames
            }
            fun push(index: Int, data: ByteBuffer) {
                if (index == active.size) return schedule(data)
                while (true) { val before = data.remaining(); if (before > 0) active[index].queueInput(data); val next = active[index].getOutput()
                    if (next.hasRemaining()) push(index + 1, next) else if (data.remaining() == 0 || data.remaining() == before) return }
            }
            // The stretcher holds some sound back, so it is only drained of what surely came in.
            fun pull(until: Long) { while (written < until) {
                val status = engine.renderOffline(minOf(BLOCK.toLong(), until - written).toUInt(), out, null)
                if (status != 0L) error("Rendering stopped: $status")
                if (file?.writeFromBuffer(out, null) != true) throw java.io.IOException("The file cannot be written")
                written += out.frameLength.toLong()
            } }
            while (true) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val next = reader.read() ?: break
                push(0, ByteBuffer.wrap(next.bytes).order(ByteOrder.LITTLE_ENDIAN))
                pull(((queued - format.sampleRate) / speed).toLong())
                if (reader.durationUs > 0) percent = (next.timeUs * 100 / reader.durationUs).toInt().coerceIn(0, 99)
            }
            for (i in active.indices) { active[i].queueEndOfStream(); while (true) { val last = active[i].getOutput(); if (!last.hasRemaining()) break; push(i + 1, last) } }
            pull(((queued + pitch.latency * format.sampleRate) / speed).toLong())
            // Letting go of the file is what completes it.
            file = null; kotlin.native.runtime.GC.collect(); percent = 100
        } finally { reader.close(); engine.stop(); item.effects.audioProcessors.forEach { it.reset() } }
    }
    companion object { const val PROGRESS_STATE_AVAILABLE = 2; private const val BLOCK = 4096u }
}
