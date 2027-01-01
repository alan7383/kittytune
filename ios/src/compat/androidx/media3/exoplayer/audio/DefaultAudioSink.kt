@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.media3.exoplayer.audio

import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.copyTo
import kotlin.math.log2
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.AVFAudio.*
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter

/** The effects chain, then the system's own engine, which also does speed and pitch. */
class DefaultAudioSink private constructor(private val chain: AudioProcessorChain) : AudioSink {
    interface AudioProcessorChain { fun getAudioProcessors(): Array<AudioProcessor> }
    open class DefaultAudioProcessorChain(vararg processors: AudioProcessor) : AudioProcessorChain {
        private val all: Array<AudioProcessor> = arrayOf(*processors)
        override fun getAudioProcessors(): Array<AudioProcessor> = all
    }
    class Builder(context: android.content.Context?) {
        private var chain: AudioProcessorChain = DefaultAudioProcessorChain()
        fun setAudioProcessorChain(value: AudioProcessorChain) = apply { chain = value }
        fun setAudioProcessors(value: Array<AudioProcessor>) = apply { chain = DefaultAudioProcessorChain(*value) }
        fun setEnableFloatOutput(value: Boolean) = this
        fun setEnableAudioTrackPlaybackParams(value: Boolean) = this
        fun build() = DefaultAudioSink(chain)
    }

    /** What the listener hears from frame [frame] of the output on. */
    private class Mark(val frame: Long, val timeUs: Long, val frames: Long)

    private val lock = Any()
    private var listener: AudioSink.Listener? = null
    internal var engine: AVAudioEngine? = null; private set
    private var node = AVAudioPlayerNode()
    private var pitch = AVAudioUnitTimePitch()
    private var output: AVAudioFormat? = null
    private var observer: Any? = null
    private var active: List<AudioProcessor> = emptyList()
    private var outFormat = AudioProcessor.AudioFormat.NOT_SET
    private var input: AudioProcessor.AudioFormat? = null
    private var parameters = PlaybackParameters.DEFAULT
    private var skipSilence = false
    private var volume = 1f
    private var playing = false
    private var queued = 0L
    private var played = 0L
    private var ended = false
    private val marks = ArrayDeque<Mark>()
    private var turning = false
    /** What was heard when the engine was last looked at. The screen asks for every picture it draws and must not wait for [lock]. */
    private class Look(val timeUs: Long, val leftUs: Long, val speed: Float, val moving: Boolean) {
        private val at = System.nanoTime()
        private val sinceUs get() = if (moving) ((System.nanoTime() - at) / 1000 * speed).toLong() else 0L
        val nowUs get() = timeUs + sinceUs.coerceAtMost(leftUs)
        val pending get() = leftUs > sinceUs
    }
    @kotlin.concurrent.Volatile private var look: Look? = null
    private fun look() {
        val now = clock(); val rate = input?.sampleRate; val mark = marks.lastOrNull { it.frame <= now } ?: marks.firstOrNull()
        if (rate == null || mark == null) { look = null; return }
        val real = mark.timeUs + (now - mark.frame).coerceIn(0, mark.frames) * 1_000_000 / rate
        // The engine's clock moves a buffer at a time; between two of them time has gone on.
        val told = look?.nowUs?.takeIf { it > real && it - real < STEP_US } ?: real
        look = Look(told, (queued - now).coerceAtLeast(0) * 1_000_000 / outFormat.sampleRate, parameters.speed, playing && turning)
    }
    private var quiet = 0L

    override fun setListener(listener: AudioSink.Listener) { this.listener = listener }
    override fun supportsFormat(format: Format) = format.pcmEncoding == C.ENCODING_PCM_16BIT || format.pcmEncoding == Format.NO_VALUE
    override fun getFormatSupport(format: Format) = if (supportsFormat(format)) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) = synchronized(lock) {
        val wanted = AudioProcessor.AudioFormat(inputFormat.sampleRate, inputFormat.channelCount, C.ENCODING_PCM_16BIT)
        // The next song in the same format goes on in the same chain, so an echo's tail is not cut.
        if (wanted == input && engine != null) return@synchronized
        if (input != null) drain()
        input = wanted
        var format = wanted; val on = ArrayList<AudioProcessor>()
        for (p in chain.getAudioProcessors()) { val out = p.configure(format); p.flush(); if (p.isActive()) { on += p; format = out } }
        active = on
        if (engine == null || format != outFormat) { outFormat = format; connect(AVAudioFormat(standardFormatWithSampleRate = format.sampleRate.toDouble(), channels = format.channelCount.toUInt())) }
    }

    private fun connect(format: AVAudioFormat) {
        // What is still queued in the old format cannot follow: it is the last quarter second at most.
        disconnect()
        val made = AVAudioEngine(); node = AVAudioPlayerNode(); pitch = AVAudioUnitTimePitch()
        made.attachNode(node); made.attachNode(pitch)
        made.connect(node, pitch, format); made.connect(pitch, made.mainMixerNode, format)
        engine = made; output = format; queued = 0; played = 0; marks.clear()
        node.volume = volume; tune()
        observer = NSNotificationCenter.defaultCenter.addObserverForName(AVAudioEngineConfigurationChangeNotification, made, null) { listener?.onOutputLost() }
        listener?.onAudioTrackInitialized(AudioSink.AudioTrackConfig(C.ENCODING_PCM_FLOAT, outFormat.sampleRate, if (outFormat.channelCount == 1) 4 else 12))
        if (playing) run()
    }
    private fun disconnect() { observer?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }; observer = null; engine?.let { node.stop(); it.stop() }; engine = null }
    private fun tune() {
        pitch.rate = parameters.speed.coerceIn(0.05f, 32f); pitch.pitch = (1200 * log2(parameters.pitch.coerceIn(0.25f, 4f))).coerceIn(-2400f, 2400f)
        // At rest the stretcher would still colour the sound.
        pitch.bypass = parameters.speed == 1f && parameters.pitch == 1f
    }
    private fun run() { val e = engine ?: return; if (!e.running) { e.prepare(); if (!start(e)) return }; node.play() }
    private fun start(e: AVAudioEngine): Boolean = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        e.startAndReturnError(error.ptr).also { if (!it) Log.w("AudioSink", "The audio engine does not start: ${error.value?.localizedDescription}") }
    }

    /** Frames of the queue already heard. The node's clock runs on when the queue is empty, hence the clamp. */
    private fun clock(): Long {
        turning = false
        if (playing) node.lastRenderTime?.let { node.playerTimeForNodeTime(it) }?.let { if (it.sampleTimeValid) { played = maxOf(played, it.sampleTime); turning = true } }
        return played
    }

    override fun play() = synchronized(lock) { playing = true; run(); look() }
    override fun pause() = synchronized(lock) { clock(); playing = false; look(); node.pause(); engine?.pause(); Unit }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean = synchronized(lock) {
        val format = input ?: return@synchronized true
        if (queued - clock() > outFormat.sampleRate * aheadMs() / 1000) { look(); return@synchronized false }
        ended = false
        val frames = (buffer.remaining() / format.bytesPerFrame).toLong(); val from = maxOf(queued, played)
        val first = queued
        push(0, buffer)
        if (queued > first) marks += Mark(from, presentationTimeUs, frames)
        while (marks.size > 2 && marks[1].frame <= played) marks.removeFirst()
        look()
        true
    }
    private fun push(index: Int, data: ByteBuffer) {
        if (index == active.size) return schedule(data)
        val p = active[index]
        while (true) {
            val before = data.remaining()
            if (before > 0) p.queueInput(data)
            val out = p.getOutput()
            if (out.hasRemaining()) push(index + 1, out) else if (data.remaining() == 0 || data.remaining() == before) return
        }
    }
    private fun drain() { for (i in active.indices) { active[i].queueEndOfStream(); while (true) { val out = active[i].getOutput(); if (!out.hasRemaining()) break; push(i + 1, out) } } }

    private var line = FloatArray(0)
    private fun schedule(data: ByteBuffer) {
        val channels = outFormat.channelCount; val frames = data.remaining() / outFormat.bytesPerFrame
        if (frames == 0) { data.position(data.limit()); return }
        val buffer = AVAudioPCMBuffer(output!!, frames.toUInt()); val target = buffer.floatChannelData!!
        data.order(ByteOrder.LITTLE_ENDIAN); val at = data.position(); var peak = 0f
        if (line.size < frames) line = FloatArray(frames)
        val line = line
        for (c in 0 until channels) {
            if (outFormat.encoding == C.ENCODING_PCM_FLOAT) for (i in 0 until frames) { val v = data.getFloat(at + (i * channels + c) * 4); line[i] = v; if (v > peak) peak = v else if (-v > peak) peak = -v }
            else for (i in 0 until frames) { val v = data.getShort(at + (i * channels + c) * 2) / 32768f; line[i] = v; if (v > peak) peak = v else if (-v > peak) peak = -v }
            line.copyTo(target[c]!!, frames) }
        data.position(data.limit())
        // The same rule as media3: a silence is shortened once it has lasted.
        quiet = if (peak < SILENCE) quiet + frames else 0
        if (skipSilence && quiet > outFormat.sampleRate * SILENCE_MS / 1000) return
        buffer.frameLength = frames.toUInt(); node.scheduleBuffer(buffer, completionHandler = null)
        queued = maxOf(queued, played) + frames
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = look?.nowUs ?: AudioSink.CURRENT_POSITION_NOT_SET
    override fun playToEndOfStream() = synchronized(lock) { if (!ended) { drain(); ended = true }; look() }
    override fun isEnded() = synchronized(lock) { look(); ended && played >= queued }
    override fun hasPendingData() = look?.pending == true
    override fun handleDiscontinuity() = Unit
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = synchronized(lock) { parameters = playbackParameters; tune(); look() }
    override fun getPlaybackParameters() = parameters
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) { skipSilence = skipSilenceEnabled }
    override fun getSkipSilenceEnabled() = skipSilence
    override fun setAudioAttributes(audioAttributes: AudioAttributes) = Unit
    override fun getAudioAttributes(): AudioAttributes? = null
    override fun setAudioSessionId(audioSessionId: Int) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit
    override fun getAudioTrackBufferSizeUs() = AHEAD_MS * 1000L
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit
    override fun setVolume(volume: Float) = synchronized(lock) { this.volume = volume; node.volume = volume }
    override fun flush() = synchronized(lock) {
        // A stopped node starts its clock again from zero.
        node.stop(); queued = 0; played = 0; marks.clear(); ended = false; quiet = 0; look = null
        // The stretcher and the engine hold the last moments of what was heard, and would play them before the next song.
        engine?.let { it.stop(); node.reset(); pitch.reset(); it.reset() }
        active.forEach { it.flush() }
        if (playing) run()
    }
    override fun reset() = synchronized(lock) { playing = false; disconnect(); chain.getAudioProcessors().forEach { it.reset() }; active = emptyList(); input = null; queued = 0; played = 0; marks.clear(); ended = false; look = null }
    override fun release() = reset()
    internal companion object {
        /** With the screen off, more is prepared at once and the processor sleeps in between. */
        private fun aheadMs() = if (android.app.ActivityManager.foreground) AHEAD_MS else AWAY_MS
        fun restMs(): Long = if (android.app.ActivityManager.foreground) 60 else 700
        private const val AWAY_MS = 2_000
        private const val AHEAD_MS = 300; private const val STEP_US = 60_000L; private const val SILENCE = 0.031f; private const val SILENCE_MS = 150
    }
}
