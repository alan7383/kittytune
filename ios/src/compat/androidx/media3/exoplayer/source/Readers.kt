@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package androidx.media3.exoplayer.source

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import java.io.IOException
import java.nio.copyBytes
import kotlinx.cinterop.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.AVFAudio.*
import platform.AudioToolbox.*
import platform.CoreAudioTypes.*
import platform.Foundation.NSURL

/** One track as samples in order. Every call comes from the player's own thread, except [bufferedUs] and [close]. */
internal interface Reader {
    val sound: Sound
    val durationUs: Long
    val bufferedUs: Long
    /** The next samples, or null at the end. */
    fun read(): Pcm?
    fun close()
}

/** A file on the device, in any format the system plays. */
internal class FileReader(path: String, startUs: Long) : Reader {
    private val file = AVAudioFile(forReading = NSURL.fileURLWithPath(path), commonFormat = AVAudioPCMFormatInt16, interleaved = true, error = null).also { if (it.length <= 0) throw IOException("Cannot read $path") }
    private val format = file.processingFormat
    private val rate = format.sampleRate
    override val sound = Sound(rate.toInt(), format.channelCount.toInt(), when (path.substringAfterLast('.').lowercase()) { "mp3" -> MimeTypes.AUDIO_MPEG; "flac" -> MimeTypes.AUDIO_FLAC; "wav" -> MimeTypes.AUDIO_WAV; else -> MimeTypes.AUDIO_AAC })
    override val durationUs = (file.length * 1e6 / rate).toLong()
    override val bufferedUs get() = durationUs
    init { file.framePosition = (startUs * rate / 1e6).toLong().coerceIn(0, file.length) }
    override fun read(): Pcm? {
        val at = file.framePosition
        if (at >= file.length) return null
        val buffer = AVAudioPCMBuffer(format, 4096u)
        if (!file.readIntoBuffer(buffer, null) || buffer.frameLength == 0u) return null
        return Pcm(buffer.int16ChannelData!![0]!!.copyBytes(buffer.frameLength.toInt() * sound.channels * 2), (at * 1e6 / rate).toLong())
    }
    override fun close() = Unit
}

/** Turns runs of packets into samples with their time; [startUs] is where the caller wants the sound to begin. */
internal class PacketRun(val codec: Codec, private val startUs: Long) {
    private val decoder = PacketDecoder(codec)
    private var firstUs = Long.MIN_VALUE
    private var frames = 0L
    fun jump() { decoder.reset(); firstUs = Long.MIN_VALUE }
    fun decode(packets: List<ByteArray>, timeUs: Long): Pcm? {
        if (firstUs == Long.MIN_VALUE) { firstUs = timeUs; frames = 0 }
        val bytes = decoder.decode(packets); val frame = codec.channels * 2; val n = bytes.size / frame
        val at = firstUs + frames * 1_000_000 / codec.rate; frames += n
        if (n == 0) return null
        // A seek lands before the wanted sample: what precedes it is decoded, not played.
        val drop = ((startUs - at) * codec.rate / 1_000_000).coerceAtLeast(0)
        if (drop >= n) return null
        return Pcm(if (drop == 0L) bytes else bytes.copyOfRange(drop.toInt() * frame, bytes.size), at + drop * 1_000_000 / codec.rate)
    }
}

/** MP4 and M4A over the network, whole or in fragments, with whichever index the file has. */
internal class Mp4Reader(private val feed: Feed, private val startUs: Long) : Reader {
    private var track: Mp4.Track
    private val run: PacketRun
    private var fragments: List<Mp4.Fragment> = emptyList()
    private var samples: List<Mp4.Sample> = emptyList()
    private var next = 0
    private var whole = false
    private var ended = false
    private var fragmentUs = -1L
    init {
        var found: Mp4.Track? = null; var mediaAt = -1L
        while (true) {
            val at = feed.position; val head = feed.upTo(8)
            if (head.size < 8) break
            var size = Mp4.int(head, 0).toLong() and 0xffffffff; var header = 8
            if (size == 1L) { size = Mp4.long(feed.exactly(8), 0); header = 16 }
            val type = Mp4.type(head, 4)
            when (type) {
                "moov" -> found = Mp4.movie(feed.exactly((size - header).toInt()))
                "sidx" -> fragments = Mp4.index(feed.exactly((size - header).toInt()), at + size)
                "moof" -> { feed.moveTo(at); mediaAt = at }
                "mdat" -> { if (mediaAt < 0) mediaAt = at; if (found == null) { if (size == 0L) break; feed.moveTo(at + size) } }
                else -> feed.moveTo(at + size)
            }
            if (found != null && (type == "moof" || type == "mdat" || found.samples.isNotEmpty())) break
        }
        track = found ?: throw IOException("No track in this MP4")
        run = PacketRun(track.codec, startUs)
        whole = track.samples.isNotEmpty()
        if (whole) { samples = track.samples; next = Mp4.at(samples, startUs, track) }
        else if (startUs > 0) fragments.lastOrNull { it.timeUs <= startUs }?.let { feed.moveTo(it.offset) }
    }
    override val sound = Sound(track.codec.rate, track.codec.channels, track.codec.mime, track.bitrate)
    override val durationUs = if (track.durationUs > 0) track.durationUs else fragments.lastOrNull()?.let { it.timeUs + it.lengthUs } ?: C.TIME_UNSET
    override val bufferedUs: Long get() { val length = feed.length; return if (length <= 0 || durationUs <= 0) 0 else (durationUs.toDouble() * feed.loaded / length).toLong() }

    private fun fragment(): Boolean {
        while (true) {
            val at = feed.position; val head = feed.upTo(8)
            if (head.size < 8) return false
            val size = Mp4.int(head, 0).toLong() and 0xffffffff
            if (size < 8) return false
            if (Mp4.type(head, 4) != "moof") { feed.moveTo(at + size); continue }
            samples = Mp4.fragment(feed.exactly((size - 8).toInt()), at, track, fragmentUs); next = 0
            if (samples.isEmpty()) continue
            fragmentUs = samples.last().let { it.timeUs + it.frames * 1_000_000L / track.codec.rate }
            // Without an index a seek still walks from fragment to fragment, reading only their heads.
            if (fragmentUs < startUs) { feed.moveTo(samples.last().let { it.offset + it.size }); continue }
            return true
        }
    }
    override fun read(): Pcm? {
        while (true) {
            if (next >= samples.size) { if (whole || !fragment()) return null }
            val first = samples[next]; val packets = ArrayList<ByteArray>()
            while (next < samples.size && packets.size < 8) { val s = samples[next++]; feed.moveTo(s.offset); packets += feed.exactly(s.size) }
            run.decode(packets, first.timeUs)?.let { return it }
        }
    }
    override fun close() = feed.close()
}

/** MP3, AAC, FLAC and WAV as they arrive; the system finds the packets. */
internal class StreamParser(hint: UInt) {
    var codec: Codec? = null
    var dataAt = 0L; var bitrate = 0; var bytes = 0L; var total = 0L
    val packets = ArrayDeque<ByteArray>()
    private val self = StableRef.create(this)
    private val stream: AudioFileStreamID
    init {
        stream = memScoped {
            val made = alloc<AudioFileStreamIDVar>()
            val status = AudioFileStreamOpen(self.asCPointer(), staticCFunction { me, id, property, _ -> me!!.asStableRef<StreamParser>().get().property(id, property) },
                staticCFunction { me, size, count, data, list -> me!!.asStableRef<StreamParser>().get().add(size.toInt(), count.toInt(), data, list) }, hint, made.ptr)
            if (status != 0) throw IOException("Unknown audio format ($status)")
            made.value!!
        }
    }
    private inline fun <reified T : CVariable> get(id: AudioFileStreamID?, property: UInt, use: (T) -> Unit) = memScoped {
        val value = alloc<T>(); val size = alloc<UIntVar>(); size.value = sizeOf<T>().toUInt()
        if (AudioFileStreamGetProperty(id, property, size.ptr, value.ptr) == 0) use(value)
    }
    private fun property(id: AudioFileStreamID?, property: UInt) {
        if (property != kAudioFileStreamProperty_ReadyToProducePackets) return
        get<LongVar>(id, kAudioFileStreamProperty_DataOffset) { dataAt = it.value }
        get<UIntVar>(id, kAudioFileStreamProperty_BitRate) { bitrate = it.value.toInt().let { v -> if (v in 1..999) v * 1000 else v } }
        get<ULongVar>(id, kAudioFileStreamProperty_AudioDataByteCount) { bytes = it.value.toLong() }
        get<ULongVar>(id, kAudioFileStreamProperty_AudioDataPacketCount) { total = it.value.toLong() }
        val cookie = memScoped {
            val size = alloc<UIntVar>()
            if (AudioFileStreamGetPropertyInfo(id, kAudioFileStreamProperty_MagicCookieData, size.ptr, null) != 0 || size.value == 0u) null
            else allocArray<ByteVar>(size.value.toInt()).let { p -> if (AudioFileStreamGetProperty(id, kAudioFileStreamProperty_MagicCookieData, size.ptr, p) == 0) p.copyBytes(size.value.toInt()) else null }
        }
        get<AudioStreamBasicDescription>(id, kAudioFileStreamProperty_DataFormat) { d ->
            codec = Codec(d.mFormatID, d.mSampleRate.toInt(), d.mChannelsPerFrame.toInt(), d.mFramesPerPacket.toInt(), cookie, when (d.mFormatID) { kAudioFormatMPEGLayer3 -> MimeTypes.AUDIO_MPEG; kAudioFormatFLAC -> MimeTypes.AUDIO_FLAC; kAudioFormatLinearPCM -> MimeTypes.AUDIO_WAV; else -> MimeTypes.AUDIO_AAC })
        }
    }
    private fun add(size: Int, count: Int, data: COpaquePointer?, list: CPointer<AudioStreamPacketDescription>?) {
        val from = data?.reinterpret<ByteVar>() ?: return
        if (list == null) packets += from.copyBytes(size)
        else for (i in 0 until count) packets += (from + list[i].mStartOffset)!!.copyBytes(list[i].mDataByteSize.toInt())
    }
    fun feed(bytes: ByteArray, jumped: Boolean = false) {
        if (bytes.isEmpty()) return
        val status = bytes.usePinned { AudioFileStreamParseBytes(stream, bytes.size.toUInt(), it.addressOf(0), if (jumped) kAudioFileStreamParseFlag_Discontinuity else 0u) }
        if (status != 0 && packets.isEmpty()) throw IOException("Damaged audio ($status)")
    }
    fun close() { AudioFileStreamClose(stream); self.dispose() }
}

internal class ElementaryReader(private val feed: Feed, startUs: Long, hint: UInt) : Reader {
    private val parser = StreamParser(hint)
    private val codec: Codec
    private val run: PacketRun
    private var packet = 0L
    private val byteRate: Double
    init {
        try {
            while (parser.codec == null || parser.packets.isEmpty()) parser.feed(feed.some() ?: throw IOException("No audio found"))
            codec = parser.codec!!
            if (codec.id == kAudioFormatLinearPCM) throw IOException("Raw audio is only read from files")
            run = PacketRun(codec, startUs)
            val length = if (parser.bytes > 0) parser.bytes else (feed.length - parser.dataAt).coerceAtLeast(0)
            byteRate = if (parser.total > 0 && length > 0) length / (parser.total * codec.frames.toDouble() / codec.rate) else if (parser.bitrate > 0) parser.bitrate / 8.0 else parser.packets.sumOf { it.size } / (parser.packets.size * codec.frames.toDouble() / codec.rate)
            if (startUs > 0) {
                val target = parser.dataAt + (startUs / 1e6 * byteRate).toLong()
                if (target > feed.position) {
                    feed.moveTo(target); parser.packets.clear(); packet = startUs * codec.rate / 1_000_000 / codec.frames
                    parser.feed(feed.some() ?: ByteArray(0), jumped = true)
                    // A FLAC packet carries its own number, so the estimate is not needed there.
                    if (codec.id == kAudioFormatFLAC) parser.packets.firstOrNull()?.let { p -> flacNumber(p)?.let { packet = it } }
                }
            }
        } catch (e: Throwable) { close(); throw e }
    }
    override val sound = Sound(codec.rate, codec.channels, codec.mime, (byteRate * 8).toInt())
    override val durationUs: Long = when { parser.total > 0 -> parser.total * codec.frames * 1_000_000 / codec.rate; feed.length > 0 -> ((feed.length - parser.dataAt) / byteRate * 1e6).toLong(); else -> C.TIME_UNSET }
    override val bufferedUs: Long get() = ((feed.loaded - parser.dataAt).coerceAtLeast(0) / byteRate * 1e6).toLong()
    override fun read(): Pcm? {
        while (true) {
            while (parser.packets.size < 8) parser.feed(feed.some() ?: break)
            if (parser.packets.isEmpty()) return null
            val batch = List(minOf(8, parser.packets.size)) { parser.packets.removeFirst() }
            val at = packet * codec.frames * 1_000_000 / codec.rate; packet += batch.size
            run.decode(batch, at)?.let { return it }
        }
    }
    override fun close() { feed.close(); if (!closed) { closed = true; parser.close() } }
    private var closed = false
}

/** The frame number in a FLAC frame's head, written like a UTF-8 character. Null when blocks vary in size. */
internal fun flacNumber(p: ByteArray): Long? {
    if (p.size < 11 || p[1].toInt() and 1 != 0) return null
    val first = p[4].toInt() and 0xff
    val extra = when { first < 0x80 -> return first.toLong(); first >= 0xfe -> 6; first >= 0xfc -> 5; first >= 0xf8 -> 4; first >= 0xf0 -> 3; first >= 0xe0 -> 2; else -> 1 }
    var v = (first and (0x3f shr extra)).toLong()
    for (i in 1..extra) v = v shl 6 or (p[4 + i].toLong() and 0x3f)
    return v
}

/** Opus in Ogg, as SoundCloud streams it. */
internal class OggPackets {
    private var data = ByteArray(0); private var partial = ByteArray(0)
    var channels = 2; private set
    /** Samples the encoder put before the sound. */
    var preSkip = 0; private set
    fun feed(bytes: ByteArray): List<ByteArray> {
        data += bytes; var at = 0; val out = ArrayList<ByteArray>()
        while (data.size - at >= 27) {
            if (data[at] != 'O'.code.toByte() || data[at + 1] != 'g'.code.toByte()) { at++; continue }
            val count = data[at + 26].toInt() and 0xff; if (data.size - at < 27 + count) break
            val sizes = IntArray(count) { data[at + 27 + it].toInt() and 0xff }; if (data.size - at < 27 + count + sizes.sum()) break
            if (data[at + 5].toInt() and 1 == 0) partial = ByteArray(0)
            at += 27 + count
            for (size in sizes) { partial += data.copyOfRange(at, at + size); at += size
                if (size < 255) { val p = partial; partial = ByteArray(0)
                    if (p.size >= 10 && p.decodeToString(0, 8) == "OpusHead") { channels = p[9].toInt(); if (p.size >= 12) preSkip = (p[10].toInt() and 0xff) or (p[11].toInt() and 0xff shl 8) } else if (p.size < 8 || p.decodeToString(0, 8) != "OpusTags") out += p } }
        }
        data = data.copyOfRange(at, data.size); return out
    }
    companion object {
        fun frames(p: ByteArray): Int { if (p.isEmpty()) return 0; val toc = p[0].toInt() and 0xff; val c = toc shr 3
            val one = if (c < 12) intArrayOf(480, 960, 1920, 2880)[c and 3] else if (c < 16) intArrayOf(480, 960)[c and 1] else 120 shl (c and 3)
            return one * when (toc and 3) { 0 -> 1; 3 -> if (p.size > 1) p[1].toInt() and 0x3f else 1; else -> 2 } }
    }
}
internal class OggReader(private val feed: Feed, private val startUs: Long) : Reader {
    private val ogg = OggPackets(); private val queue = ArrayDeque<ByteArray>(); private var at = 0L; private val run: PacketRun
    init { while (queue.isEmpty()) queue += ogg.feed(feed.some() ?: throw IOException("No audio found")); at = -ogg.preSkip * 1_000_000L / 48000; run = PacketRun(opus(ogg.channels, queue.first()), startUs) }
    override val sound = Sound(48000, ogg.channels, MimeTypes.AUDIO_OPUS); override val durationUs = C.TIME_UNSET; override val bufferedUs get() = 0L
    override fun read(): Pcm? { while (true) {
        while (queue.size < 8) queue += ogg.feed(feed.some() ?: break)
        if (queue.isEmpty()) return null
        val batch = List(minOf(8, queue.size)) { queue.removeFirst() }; val t = at; val length = batch.sumOf { OggPackets.frames(it) } * 1_000_000L / 48000; at += length
        // Everything before a seek is skipped, but for the 80 ms the decoder needs to settle.
        if (at < startUs - 80_000) continue
        run.decode(batch, t)?.let { return it }
    } }
    override fun close() = feed.close()
}
internal fun opus(channels: Int, packet: ByteArray) = Codec(kAudioFormatOpus, 48000, channels, OggPackets.frames(packet), null, MimeTypes.AUDIO_OPUS)

/** An unprotected HLS track: its segments are fetched whole, a minute of them and, once it is listened to, all that is left or nearly. */
internal class HlsReader(factory: DataSource.Factory, private val list: HlsMediaPlaylist, startUs: Long) : Reader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ready = Channel<Pair<HlsMediaPlaylist.Segment, ByteArray>>(Channel.UNLIMITED)
    @kotlin.concurrent.Volatile private var heardUs = 0L
    private val bursts = Bursts({ if (heardUs < 30_000_000) 60_000_000 else 300_000_000 }, 30_000_000)
    @kotlin.concurrent.Volatile override var bufferedUs = startUs; private set
    override val durationUs = list.segments.lastOrNull()?.let { it.relativeStartTimeUs + it.durationUs } ?: throw IOException("Empty playlist")
    private var track: Mp4.Track? = null; private var trackOf: String? = null
    private var parser: StreamParser? = null; private var ogg: OggPackets? = null
    private lateinit var run: PacketRun
    private val queue = ArrayDeque<Pair<Long, ByteArray>>()
    private val inits = HashMap<String, ByteArray>()
    private var pending: Pcm? = null
    init {
        val first = list.segments.indexOfLast { it.relativeStartTimeUs <= startUs }.coerceAtLeast(0)
        scope.launch {
            try {
                for (s in list.segments.drop(first)) {
                    s.initializationUrl?.let { url -> if (url !in inits) inits[url] = retrying { factory.all(Uri.parse(url)) } }
                    ready.send(s to retrying { factory.all(Uri.parse(s.url)) }); bufferedUs = s.relativeStartTimeUs + s.durationUs
                    bursts.got(s.durationUs)
                }
                ready.close()
            } catch (e: Throwable) { ready.close(e) }
        }
        try { if (!load(startUs)) throw IOException("No audio found"); pending = decode() } catch (e: Throwable) { close(); throw e }
    }
    override val sound = run.codec.let { Sound(it.rate, it.channels, it.mime, track?.bitrate ?: parser?.bitrate ?: -1) }

    private fun codec(codec: Codec, startUs: Long) { if (!::run.isInitialized) run = PacketRun(codec, startUs) }
    private fun load(startUs: Long): Boolean {
        while (queue.isEmpty()) {
            val (segment, bytes) = try { runBlocking { ready.receive() } } catch (_: ClosedReceiveChannelException) { return false }
            heardUs += segment.durationUs; bursts.took(segment.durationUs)
            val init = segment.initializationUrl
            if (init != null) {
                if (trackOf != init) { track = Mp4.movie(inits.getValue(init)); trackOf = init }
                val t = track!!; codec(t.codec, startUs)
                Mp4.fragments(bytes, t, segment.relativeStartTimeUs).forEach { s -> queue += s.timeUs to bytes.copyOfRange(s.offset.toInt(), s.offset.toInt() + s.size) }
            } else if (ogg != null || bytes.size > 4 && bytes.decodeToString(0, 4) == "OggS") {
                val o = ogg ?: OggPackets().also { ogg = it }; var at = segment.relativeStartTimeUs
                for (p in o.feed(bytes)) { codec(opus(o.channels, p), startUs); queue += at to p; at += OggPackets.frames(p) * 1_000_000L / 48000 }
            } else {
                val p = parser ?: StreamParser(kAudioFileMP3Type).also { parser = it }
                p.feed(bytes); val c = p.codec ?: continue; codec(c, startUs); var at = segment.relativeStartTimeUs
                while (p.packets.isNotEmpty()) { queue += at to p.packets.removeFirst(); at += c.frames * 1_000_000L / c.rate }
            }
        }
        return true
    }
    private fun decode(): Pcm? {
        while (true) {
            if (queue.isEmpty() && !load(0)) return null
            val at = queue.first().first
            run.decode(List(minOf(8, queue.size)) { queue.removeFirst().second }, at)?.let { return it }
        }
    }
    override fun read(): Pcm? = pending?.also { pending = null } ?: decode()
    private var closed = false
    override fun close() { scope.cancel(); ready.cancel(); if (!closed) { closed = true; parser?.close() } }
}

/** Looks at the first bytes rather than at names: many of these addresses say nothing about what they hold. */
internal fun reader(feed: Feed, startUs: Long): Reader {
    val head = feed.peek(12); fun word(at: Int) = if (head.size >= at + 4) head.decodeToString(at, at + 4) else ""
    return when {
        word(4) in listOf("ftyp", "moov", "styp", "moof", "sidx", "free") -> Mp4Reader(feed, startUs)
        word(0) == "OggS" -> OggReader(feed, startUs)
        word(0) == "fLaC" -> ElementaryReader(feed, startUs, kAudioFileFLACType)
        head.size > 1 && head[0] == 0xff.toByte() && head[1].toInt() and 0xf6 == 0xf0 -> ElementaryReader(feed, startUs, kAudioFileAAC_ADTSType)
        word(0).startsWith("ID3") || head.size > 1 && head[0] == 0xff.toByte() -> ElementaryReader(feed, startUs, kAudioFileMP3Type)
        else -> throw IOException("Unknown audio format")
    }
}
