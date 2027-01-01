@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.media3.exoplayer

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import android.util.Log
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.video.VideoRendererEventListener
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.AVFAudio.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_attr_make_with_qos_class
import platform.darwin.dispatch_queue_create
import platform.posix.QOS_CLASS_USER_INITIATED

interface Renderer
class SeekParameters private constructor() { companion object { val EXACT = SeekParameters(); val DEFAULT = EXACT; val CLOSEST_SYNC = EXACT } }
class ExoPlaybackException(message: String?, cause: Throwable?, errorCode: Int) : PlaybackException(message, cause, errorCode)

open class DefaultRenderersFactory(private val context: Context) {
    protected open fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink = DefaultAudioSink.Builder(context).build()
    protected open fun buildAudioRenderers(context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean, audioSink: AudioSink, eventHandler: Handler, eventListener: AudioRendererEventListener, out: ArrayList<Renderer>) {
        out.add(MediaCodecAudioRenderer(context, DefaultMediaCodecAdapterFactory(), mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink))
    }
    protected open fun buildVideoRenderers(context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean, eventHandler: Handler, eventListener: VideoRendererEventListener, allowedVideoJoiningTimeMs: Long, out: ArrayList<Renderer>) = Unit
    internal fun make(looper: Looper): Pair<AudioSink, MediaCodecAudioRenderer?> {
        val sink = buildAudioSink(context, false, false); val out = ArrayList<Renderer>()
        buildAudioRenderers(context, 0, MediaCodecSelector.DEFAULT, false, sink, Handler(looper), object : AudioRendererEventListener {}, out)
        return sink to out.filterIsInstance<MediaCodecAudioRenderer>().firstOrNull()
    }
}

/**
 * media3's player over Apple's audio. Songs in the clear are decoded here and go through the same effects as on
 * Android; protected ones play in a [ProtectedDeck]. Used from its looper only, like the original.
 *
 * That looper is usually the screen's, so nothing here may wait for the sound: starting, stopping or emptying the
 * system's audio takes up to a second and happens in order on [work].
 */
class ExoPlayer private constructor(b: Builder) : Player {
    class Builder(internal val context: Context) {
        constructor(context: Context, factory: DefaultRenderersFactory) : this(context) { renderers = factory }
        internal var looper = Looper.getMainLooper(); internal var sources = DefaultMediaSourceFactory(context); internal var renderers = DefaultRenderersFactory(context); internal var noisy = false
        fun setLooper(v: Looper) = apply { looper = v }
        fun setMediaSourceFactory(v: DefaultMediaSourceFactory) = apply { sources = v }
        fun setRenderersFactory(v: DefaultRenderersFactory) = apply { renderers = v }
        fun setAudioAttributes(v: AudioAttributes, handleAudioFocus: Boolean) = this
        fun setHandleAudioBecomingNoisy(v: Boolean) = apply { noisy = v }
        fun setWakeMode(v: Int) = this
        fun setTrackSelector(v: androidx.media3.exoplayer.trackselection.DefaultTrackSelector) = this
        fun setLoadControl(v: DefaultLoadControl) = this
        fun setSeekParameters(v: SeekParameters) = this
        fun build() = ExoPlayer(this)
    }

    /** One place in the list; what its address turned out to be is remembered for the next seek. */
    private class Entry(val item: MediaItem) { @kotlin.concurrent.Volatile var address: android.net.Uri? = null; var durationUs = C.TIME_UNSET; var format: Format? = null }
    /** A song's stretch of the sink's continuous time. */
    private class Span(val entry: Entry, val offsetUs: Long, val startUs: Long)

    override val applicationLooper: Looper = b.looper
    private val scope = b.looper.scope
    private val data = b.sources.data
    private val drm = b.sources.drm
    private val sink: AudioSink
    private val renderer: MediaCodecAudioRenderer?
    private val real: Boolean
    private val observers = ArrayList<Any>()
    /** Guards the list, for an instant at a time. */
    private val lock = Any()
    /** Held while the sink is written to or changed, which can take long: never on the looper. */
    private val door = Any()
    private val work = dispatch_queue_create("com.alananasss.kittytune.player", dispatch_queue_attr_make_with_qos_class(null, QOS_CLASS_USER_INITIATED, 0))
    /** A sink of the app's own only fills an array, and whoever made it expects the change at once. */
    private fun sound(act: () -> Unit) { if (real) dispatch_async(work) { act() } else act() }
    private var entries: List<Entry> = emptyList()
    private var index = 0
    private var load: Load? = null
    private var deck: Deck? = null
    private val pictures = b.renderers as? VideoRenderersFactory
    private var ticker: Job? = null
    private var prepared = false
    private var held = 0L
    private var interrupted = false
    private var lost = false
    private var released = false
    private val listeners = LinkedHashSet<Player.Listener>()
    private val analytics = LinkedHashSet<AnalyticsListener>()
    private val events = ArrayDeque<Pair<Int, (Player.Listener) -> Unit>>()
    private var emitting = false

    init {
        val (s, r) = b.renderers.make(b.looper); sink = s; renderer = r; real = s is DefaultAudioSink
        sink.setListener(object : AudioSink.Listener {
            override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) { scope.launch { val at = AnalyticsListener.EventTime(android.os.SystemClock.elapsedRealtime()); analytics.toList().forEach { it.onAudioTrackInitialized(at, audioTrackConfig) } } }
            override fun onOutputLost() { scope.launch { if (!released && load != null && !lost) { lost = true; begin(currentPosition * 1000) } } }
        })
        if (real) {
            fun observe(name: String?, act: (Map<Any?, *>) -> Unit) { observers += NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue) { act(it?.userInfo.orEmpty()) } as Any }
            fun Map<Any?, *>.number(key: String?) = (this[key] as? Number)?.toLong() ?: 0L
            observe(AVAudioSessionInterruptionNotification) { info ->
                if (info.number(AVAudioSessionInterruptionTypeKey) == 1L) { interrupted = true; drive() }
                else { interrupted = false; if (info.number(AVAudioSessionInterruptionOptionKey) and 1L == 0L && playWhenReady) setPlay(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) else drive() }
            }
            if (b.noisy) observe(AVAudioSessionRouteChangeNotification) { info ->
                if (info.number(AVAudioSessionRouteChangeReasonKey) == AVAudioSessionRouteChangeReasonOldDeviceUnavailable.toLong()) setPlay(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            }
            observe(AVAudioSessionMediaServicesWereResetNotification) { if (load != null) { lost = true; begin(currentPosition * 1000) } }
        }
    }

    // region events
    private fun emit(event: Int, call: (Player.Listener) -> Unit) { events += event to call }
    /** Listeners hear a change once it is complete, and in order, even when one of them causes another. */
    private fun flush() {
        if (emitting) return
        emitting = true
        try { while (events.isNotEmpty()) { val batch = events.toList(); events.clear(); for ((_, call) in batch) listeners.toList().forEach(call); val flags = Player.Events(batch.map { it.first }.toSet()); listeners.toList().forEach { it.onEvents(this, flags) } } } finally { emitting = false }
    }
    override fun addListener(listener: Player.Listener) { listeners += listener }
    override fun removeListener(listener: Player.Listener) { listeners -= listener }
    fun addAnalyticsListener(listener: AnalyticsListener) { analytics += listener }
    fun removeAnalyticsListener(listener: AnalyticsListener) { analytics -= listener }
    private var wasPlaying = false
    private fun changed() { val now = isPlaying; if (now != wasPlaying) { wasPlaying = now; emit(Player.EVENT_IS_PLAYING_CHANGED) { it.onIsPlayingChanged(now) } }; flush() }
    private fun state(value: Int) { if (value != playbackState) { playbackState = value; emit(Player.EVENT_PLAYBACK_STATE_CHANGED) { it.onPlaybackStateChanged(value) } }; changed() }
    private fun transition(reason: Int) { val item = currentMediaItem; emit(Player.EVENT_MEDIA_ITEM_TRANSITION) { it.onMediaItemTransition(item, reason) }; tracks() }
    private fun tracks() { val t = currentTracks; emit(Player.EVENT_TRACKS_CHANGED) { it.onTracksChanged(t) } }
    private fun timeline(reason: Int) { val t = currentTimeline; emit(Player.EVENT_TIMELINE_CHANGED) { it.onTimelineChanged(t, reason) } }
    // endregion

    // region loading
    /** Reads one song after another into the sink, on a thread of its own, until something else is wanted. */
    private inner class Load(private val first: Entry, private val startUs: Long) {
        @kotlin.concurrent.Volatile var stopped = false
        /** Whether the sink has been emptied of what played before. */
        @kotlin.concurrent.Volatile var begun = false
        @kotlin.concurrent.Volatile var fed = false
        @kotlin.concurrent.Volatile var finished = false
        @kotlin.concurrent.Volatile var reader: Reader? = null
        @kotlin.concurrent.Volatile var spans = listOf(Span(first, 0, startUs))
        @kotlin.concurrent.Volatile private var feed: Feed? = null
        fun start() = sound { begun = true; if (!stopped) Thread({ run() }, "player").also { if (real) it.priority = 8 }.start()  /* an analysis is no rush: the screen comes first */ }
        /** Nothing is written once this is set and [door] was free. */
        fun stop() { stopped = true; feed?.close(); reader?.close() }
        private fun post(act: () -> Unit) { scope.launch { if (load === this@Load && !stopped) act() } }

        private fun open(entry: Entry, startUs: Long): Reader? {
            val uri = entry.address ?: entry.item.localConfiguration?.uri ?: throw IOException("Nothing to play")
            return openReader(data, uri, startUs, { feed = it; if (stopped) it.close() }, { entry.address = it }) { address, list ->
                protect(entry, address, startUs, list.segments.last().let { it.relativeStartTimeUs + it.durationUs }); null
            }
        }
        private fun protect(entry: Entry, address: String, startUs: Long, lengthUs: Long) {
            if (!real) throw PlaybackException("Protected audio cannot be read", null, PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED)
            val manager = drm.get(entry.item) as? DefaultDrmSessionManager ?: throw PlaybackException("No key for this song", null, PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED)
            // After another song, it starts once that one is heard to its end.
            if (entry !== first) { synchronized(door) { if (stopped) return; sink.playToEndOfStream() }; while (!stopped && !sink.isEnded()) Thread.sleep(10) }
            post { if (entry !== first) advance(entry); entry.durationUs = lengthUs; entry.format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(44100).setChannelCount(2).build(); protected(address, manager, startUs) }
        }
        private fun run() {
            var entry = first; var start = startUs; var offset = 0L; var follows = false
            try {
                while (!stopped) {
                    val made = try { open(entry, start) } catch (e: Exception) {
                        // A remembered address may have expired since.
                        if (entry.address == null || entry.address == entry.item.localConfiguration?.uri || stopped) throw e
                        entry.address = null; open(entry, start)
                    } ?: return
                    reader = made; if (stopped) made.close()
                    val sound = made.sound
                    val format = Format.Builder().setSampleMimeType(sound.mime).setSampleRate(sound.rate).setChannelCount(sound.channels).setAverageBitrate(sound.bitrate).build()
                    val read = entry; post { val now = current(read); now.durationUs = made.durationUs; now.format = format; if (now === entries.getOrNull(index)) { timeline(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE); tracks(); flush() } }
                    val pcm = format.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
                    synchronized(door) { if (stopped) return; sink.configure(pcm, 0, null); renderer?.started(entry.item, pcm, start, offset, follows) }
                    var end = start
                    while (true) {
                        val next = made.read() ?: break
                        val buffer = ByteBuffer.wrap(next.bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        while (true) { val taken = synchronized(door) { if (stopped) return; sink.handleBuffer(buffer, offset + next.timeUs, 1) }; if (taken) break; fed = true; Thread.sleep(if (real) DefaultAudioSink.restMs() else 10) }
                        end = next.timeUs + next.bytes.size / (2L * sound.channels) * 1_000_000 / sound.rate
                    }
                    made.close(); fed = true
                    var after = follower(entry)
                    if (after == null) {
                        synchronized(door) { if (stopped) return; sink.playToEndOfStream() }
                        while (!stopped && !sink.isEnded()) { Thread.sleep(if (real) 20 else 10); after = follower(entry); if (after != null) break }
                        if (after == null) { finished = true; post { finish() }; return }
                    }
                    offset += end; start = 0; entry = after; follows = true; spans = spans + Span(after, offset, 0)
                }
            } catch (e: Throwable) { if (!stopped) { val error = wrap(e); post { fail(error) } } }
        }
    }
    private fun wrap(e: Throwable): PlaybackException = e as? PlaybackException ?: ExoPlaybackException(e.message, e, when {
        e is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        e is java.io.FileNotFoundException -> PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        e is java.net.SocketTimeoutException -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        e.message.orEmpty().startsWith("Cannot decode") -> PlaybackException.ERROR_CODE_DECODING_FAILED
        e.message.orEmpty().startsWith("Unknown audio") -> PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
    })
    private fun follower(entry: Entry): Entry? = synchronized(lock) {
        val here = current(entry); val at = entries.indexOf(here); if (at < 0) return@synchronized null
        when (repeatMode) { Player.REPEAT_MODE_ONE -> here; Player.REPEAT_MODE_ALL -> entries[(at + 1) % entries.size]; else -> entries.getOrNull(at + 1) }
    }
    /** The entry that took this one's place when only its description changed. */
    private fun current(entry: Entry): Entry { var e = entry; while (true) e = replaced[e] ?: return e }
    private fun advance(given: Entry) {
        val to = current(given)
        val repeated = entries.getOrNull(index) === to; val at = entries.indexOf(to); if (at < 0) return
        synchronized(lock) { index = at }; transition(if (repeated) Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT else Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
    }
    private fun finish() { settle(); state(Player.STATE_ENDED) }
    private fun fail(error: PlaybackException) { held = currentPosition * 1000; close(); prepared = false; playerError = error; emit(Player.EVENT_PLAYER_ERROR) { it.onPlayerError(error) }; state(Player.STATE_IDLE) }

    private fun close() { ticker?.cancel(); ticker = null; load?.stop(); load = null; deck?.close(); deck = null; val gone = lost; lost = false; sound { synchronized(door) { sink.pause(); if (gone) sink.reset() else sink.flush() } } }
    private fun begin(positionUs: Long) {
        val entry = entries.getOrNull(index)
        held = positionUs.coerceAtLeast(0)
        if (!prepared) return
        val same = deck
        if (same != null && entry != null && entry === deckEntry) { same.seek(held); state(Player.STATE_BUFFERING); tick(); return }
        close()
        if (entry == null) return state(Player.STATE_ENDED)
        playerError = null
        if (pictures != null) {
            deckEntry = entry; shown = false
            deck = VideoDeck(entry.item, pictures.headers, held).also { it.volume(volume); it.tune(playbackParameters); texture?.player = it.player }
        } else load = Load(entry, held).also { it.start() }
        state(Player.STATE_BUFFERING)
        ticker = scope.launch { while (isActive) { tick(); delay(pace()) } }
    }
    /** Each look wakes the processor: often only while something is about to start, rarely when nobody sees the screen. */
    private fun pace() = when { playbackState != Player.STATE_READY -> 40L; android.app.ActivityManager.foreground || pictures != null -> 100L; else -> 250L }
    private var deckEntry: Entry? = null
    private fun protected(address: String, manager: DefaultDrmSessionManager, startUs: Long) {
        load?.stop(); load = null; held = startUs
        deckEntry = entries.getOrNull(index)
        deck = ProtectedDeck(address, data, manager, startUs).also { it.volume(volume); it.tune(playbackParameters) }
        timeline(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE); tracks(); tick()
    }
    /** The song being heard, which the reading is ahead of. */
    private fun settle() { val l = load?.takeIf { it.begun } ?: return; val at = sink.getCurrentPositionUs(false); if (at == AudioSink.CURRENT_POSITION_NOT_SET) return
        val span = l.spans.lastOrNull { it.offsetUs + it.startUs <= at } ?: return
        if (span !== heard) { val before = heard; heard = span; if (before != null && l.spans.contains(before)) advance(span.entry) } }
    private var heard: Span? = null
    private fun tick() {
        val l = load; val d = deck
        if (d != null) {
            d.tick(); d.error?.let { return fail(it) }
            if (d.ended) { val next = deckEntry?.let(::follower); if (next == null) return state(Player.STATE_ENDED); if (next === deckEntry) { advance(next); d.seek(0) } else { deck = null; d.close(); advance(next); begin(0) }; return flush() }
            if (d.durationUs > 0) deckEntry?.durationUs = d.durationUs
            if (d is VideoDeck && d.ready && !shown) { shown = true; videoSize = d.size; listeners.toList().forEach { it.onVideoSizeChanged(videoSize); it.onRenderedFirstFrame() } }
            state(if (d.ready) Player.STATE_READY else Player.STATE_BUFFERING)
        } else if (l != null) {
            if (l.finished) return
            settle()
            if (l.fed && (sink.hasPendingData() || !real)) state(Player.STATE_READY) else if (playbackState == Player.STATE_READY && !sink.hasPendingData()) { l.fed = false; state(Player.STATE_BUFFERING) }
        }
        drive()
    }
    /** Sound only runs when it is wanted, possible and there is some. */
    private fun drive() {
        val on = playWhenReady && !interrupted; val run = on && playbackState == Player.STATE_READY
        deck?.let { d -> when {
            !on || Session.active -> d.play(on)
            Session.due() -> sound { Session.activate(); scope.launch { if (deck === d) d.play(playWhenReady && !interrupted) } }
            !Session.waking -> d.play(true)
        } }
        if (load != null && run != driven) { driven = run; sound { if (run && real) Session.activate(); synchronized(door) { if (run) sink.play() else sink.pause() } } }
        changed()
    }
    private var driven = false
        get() = field && load === drivenLoad
        set(value) { field = value; drivenLoad = load }
    private var drivenLoad: Load? = null
    // endregion

    // region pictures
    private var shown = false
    private var texture: android.view.TextureView? = null
    override var videoSize = VideoSize.UNKNOWN; private set
    var videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
    fun setVideoTextureView(view: android.view.TextureView?) { if (texture !== view) texture?.player = null; texture = view; view?.player = (deck as? VideoDeck)?.player }
    fun clearVideoTextureView(view: android.view.TextureView?) { if (view === texture) { texture?.player = null; texture = null } }
    fun setAudioAttributes(value: AudioAttributes, handleAudioFocus: Boolean) = Unit
    fun setMediaSource(source: MediaSource, startPositionMs: Long = 0) = setMediaItem(source.item, startPositionMs)
    // endregion

    // region the list
    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = setMediaItems(listOf(mediaItem), 0, startPositionMs)
    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = setMediaItem(mediaItem, if (resetPosition) 0 else currentPosition)
    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        synchronized(lock) { entries = mediaItems.map(::Entry); index = startIndex.coerceIn(0, maxOf(0, mediaItems.size - 1)) }
        dropDeck(); timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        begin(startPositionMs.coerceAtLeast(0) * 1000); flush()
    }
    private fun dropDeck() { deck?.close(); deck = null; deckEntry = null }
    override fun addMediaItem(mediaItem: MediaItem) = addMediaItem(entries.size, mediaItem)
    override fun addMediaItem(index: Int, mediaItem: MediaItem) {
        val had = entries.isNotEmpty()
        synchronized(lock) { entries = entries.toMutableList().also { it.add(index, Entry(mediaItem)) }; if (had && index <= this.index) this.index++ }
        timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); if (!had) { transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED); begin(held) }; flush()
    }
    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) {
        val old = entries.getOrNull(index) ?: return
        if (old.item.localConfiguration?.uri?.toString() == mediaItem.localConfiguration?.uri?.toString() && index == this.index) {
            // Only what is shown changed: the sound goes on.
            val made = Entry(mediaItem).also { it.address = old.address; it.durationUs = old.durationUs; it.format = old.format }
            synchronized(lock) { replaced[old] = made; entries = entries.toMutableList().also { it[index] = made }; load?.let { l -> l.spans = l.spans.map { if (it.entry === old) Span(made, it.offsetUs, it.startUs).also { s -> if (heard === it) heard = s } else it } } }
            if (deckEntry === old) deckEntry = made
            return timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED).also { flush() }
        }
        synchronized(lock) { entries = entries.toMutableList().also { it[index] = Entry(mediaItem) } }
        timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); if (index == this.index) { dropDeck(); transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED); begin(0) } else reread(); flush()
    }
    private val replaced = HashMap<Entry, Entry>()
    override fun removeMediaItem(index: Int) {
        if (index !in entries.indices) return
        val current = index == this.index
        synchronized(lock) { entries = entries.toMutableList().also { it.removeAt(index) }; if (index < this.index) this.index--; this.index = this.index.coerceIn(0, maxOf(0, entries.size - 1)) }
        timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); if (current) { dropDeck(); transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED); begin(0) } else reread(); flush()
    }
    /** The song after this one changed while already being read: start over from what is heard. */
    private fun reread() { val l = load ?: return; if (l.spans.last() !== (heard ?: l.spans.first())) begin(currentPosition * 1000) }
    override fun clearMediaItems() { synchronized(lock) { entries = emptyList(); index = 0 }; close(); replaced.clear(); deckEntry = null; held = 0; timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED); if (prepared) state(Player.STATE_ENDED) else flush() }
    override fun getMediaItemAt(index: Int) = entries[index].item
    override val mediaItemCount get() = entries.size
    override val currentMediaItem get() = entries.getOrNull(index)?.item
    override val currentMediaItemIndex get() = index
    override val currentTimeline get() = if (entries.isEmpty()) Timeline.EMPTY else Timeline(entries.map { it.item }, entries.map { it.durationUs })
    override val currentTracks get() = Tracks(entries.getOrNull(index)?.takeIf { load != null || deck != null }?.format)
    // endregion

    // region transport
    override fun prepare() { if (released || prepared && playbackState != Player.STATE_IDLE) return; prepared = true; playerError = null; begin(held) }
    override fun play() { playWhenReady = true }
    override fun pause() { playWhenReady = false }
    override fun stop() { held = currentPosition * 1000; close(); deckEntry = null; prepared = false; state(Player.STATE_IDLE) }
    override fun release() { if (released) return; stop(); released = true; listeners.clear(); analytics.clear(); observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; observers.clear(); sound { synchronized(door) { sink.reset(); sink.release() } } }
    override fun seekTo(positionMs: Long) = seekTo(index, positionMs)
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        val old = Player.PositionInfo(index, currentMediaItem, currentPosition); val moved = mediaItemIndex != index && mediaItemIndex in entries.indices
        if (moved) { synchronized(lock) { index = mediaItemIndex }; dropDeck(); transition(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }
        val length = entries.getOrNull(index)?.durationUs ?: C.TIME_UNSET
        val target = (if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0) * 1000).let { if (length > 0) minOf(it, length) else it }
        val now = Player.PositionInfo(index, currentMediaItem, target / 1000); emit(Player.EVENT_POSITION_DISCONTINUITY) { it.onPositionDiscontinuity(old, now, Player.DISCONTINUITY_REASON_SEEK) }
        begin(target); flush()
    }
    override fun hasNextMediaItem() = index + 1 < entries.size || repeatMode == Player.REPEAT_MODE_ALL && entries.isNotEmpty()
    override fun hasPreviousMediaItem() = index > 0 || repeatMode == Player.REPEAT_MODE_ALL && entries.isNotEmpty()
    override fun seekToNextMediaItem() { if (hasNextMediaItem()) seekTo((index + 1) % entries.size, 0) }
    override fun seekToPreviousMediaItem() { if (hasPreviousMediaItem()) seekTo((index - 1 + entries.size) % entries.size, 0) }
    private var wants = false
    private fun setPlay(value: Boolean, reason: Int) { if (value == wants) return; wants = value; if (value) interrupted = false; emit(Player.EVENT_PLAY_WHEN_READY_CHANGED) { it.onPlayWhenReadyChanged(value, reason) }; drive() }
    override var playWhenReady: Boolean get() = wants; set(value) = setPlay(value, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
    override var repeatMode = Player.REPEAT_MODE_OFF
        set(value) { if (field == value) return; synchronized(lock) { field = value }; emit(Player.EVENT_REPEAT_MODE_CHANGED) { it.onRepeatModeChanged(value) }; reread(); flush() }
    override var shuffleModeEnabled = false
        set(value) { if (field == value) return; field = value; emit(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) { it.onShuffleModeEnabledChanged(value) }; flush() }
    override var playbackParameters = PlaybackParameters.DEFAULT
        set(value) { if (field == value) return; field = value; sound { sink.setPlaybackParameters(value) }; deck?.tune(value); emit(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED) { it.onPlaybackParametersChanged(value) }; flush() }
    override var volume = 1f
        set(value) { val v = value.coerceIn(0f, 1f); if (field == v) return; field = v; sound { sink.setVolume(v) }; deck?.volume(v); listeners.toList().forEach { it.onVolumeChanged(v) } }
    var skipSilenceEnabled: Boolean get() = sink.getSkipSilenceEnabled(); set(value) = sink.setSkipSilenceEnabled(value)
    /** iOS chooses the output; the person does it in Control Center. */
    fun setPreferredAudioDevice(device: android.media.AudioDeviceInfo?) = Unit
    fun setAudioSessionId(id: Int) = Unit
    fun setSeekParameters(value: SeekParameters?) = Unit
    fun setHandleAudioBecomingNoisy(value: Boolean) = Unit

    override var playbackState = Player.STATE_IDLE; private set
    override var playerError: PlaybackException? = null; private set
    override val isPlaying get() = playbackState == Player.STATE_READY && playWhenReady && !interrupted
    override val isLoading get() = playbackState == Player.STATE_BUFFERING || load?.let { !it.finished && (it.reader?.let { r -> r.bufferedUs < r.durationUs } ?: true) } == true
    override val duration get() = entries.getOrNull(index)?.durationUs?.takeIf { it > 0 }?.let { it / 1000 } ?: C.TIME_UNSET
    override val currentPosition: Long get() {
        deck?.let { return it.positionUs / 1000 }
        val l = load?.takeIf { it.begun } ?: return held / 1000
        val at = sink.getCurrentPositionUs(false); if (at == AudioSink.CURRENT_POSITION_NOT_SET) return held / 1000
        val span = (heard?.takeIf { it in l.spans } ?: l.spans.first())
        return (at - span.offsetUs).coerceAtLeast(0) / 1000
    }
    override val bufferedPosition: Long get() = maxOf(currentPosition, (deck?.bufferedUs ?: load?.takeIf { it.spans.size == 1 }?.reader?.bufferedUs ?: entries.getOrNull(index)?.durationUs?.takeIf { it > 0 } ?: 0) / 1000)
    // endregion

    /** Without this the sound would stop with the screen. */
    private object Session {
        private var set = false
        @kotlin.concurrent.Volatile var active = false; private set
        @kotlin.concurrent.Volatile var waking = false; private set
        private var next = 0L
        /** Whether to try now: a refusal is not asked about again at once. */
        fun due(): Boolean { val now = android.os.SystemClock.elapsedRealtime(); return (!active && !waking && now >= next).also { if (it) { waking = true; next = now + 2000 } } }
        /** The system may take a second over this. */
        fun activate() = synchronized(this) { try { open() } finally { waking = false } }
        private fun open() { if (set && active) return; val s = AVAudioSession.sharedInstance()
            if (!set) { set = s.setCategory(AVAudioSessionCategoryPlayback, null)
                NSNotificationCenter.defaultCenter.addObserverForName(AVAudioSessionInterruptionNotification, null, null) { active = false } }
            active = s.setActive(true, null); if (!active) Log.w("ExoPlayer", "The audio session stays closed") }
    }
}
