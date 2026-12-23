@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.media3.exoplayer.source

import androidx.media3.common.MimeTypes
import java.io.IOException
import platform.CoreAudioTypes.*

/** The part of the MP4 format a song needs: one audio track, and where each of its packets is. */
internal object Mp4 {
    class Sample(val offset: Long, val size: Int, val timeUs: Long, val frames: Int)
    class Fragment(val offset: Long, val timeUs: Long, val lengthUs: Long)
    class Track(val codec: Codec, val durationUs: Long, val timescale: Long, val delayUs: Long, val bitrate: Int, val defaultSize: Int, val defaultDuration: Int, val samples: List<Sample>)

    fun int(b: ByteArray, at: Int) = (b[at].toInt() and 0xff shl 24) or (b[at + 1].toInt() and 0xff shl 16) or (b[at + 2].toInt() and 0xff shl 8) or (b[at + 3].toInt() and 0xff)
    fun long(b: ByteArray, at: Int) = int(b, at).toLong() shl 32 or (int(b, at + 4).toLong() and 0xffffffff)
    fun type(b: ByteArray, at: Int) = b.decodeToString(at, at + 4)
    private fun uint(b: ByteArray, at: Int) = int(b, at).toLong() and 0xffffffff
    private fun short(b: ByteArray, at: Int) = (b[at].toInt() and 0xff shl 8) or (b[at + 1].toInt() and 0xff)

    private class Box(val type: String, val from: Int, val to: Int)
    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>(); var at = from
        while (at + 8 <= to) {
            var size = uint(b, at); var head = 8
            if (size == 1L && at + 16 <= to) { size = long(b, at + 8); head = 16 } else if (size == 0L) size = (to - at).toLong()
            if (size < head || at + size > to) break
            out += Box(type(b, at + 4), at + head, (at + size).toInt()); at += size.toInt()
        }
        return out
    }
    private fun List<Box>.one(type: String) = firstOrNull { it.type == type }
    private fun ByteArray.inside(box: Box) = boxes(this, box.from, box.to)

    /** [b] is a moov box's content, or a file that holds one. */
    fun movie(b: ByteArray): Track {
        val top = boxes(b, 0, b.size); val moov = top.one("moov")?.let { b.inside(it) } ?: top
        val defaults = moov.one("mvex")?.let { b.inside(it).one("trex") }
        for (trak in moov.filter { it.type == "trak" }) {
            val parts = b.inside(trak); val mdia = parts.one("mdia")?.let { b.inside(it) } ?: continue
            if (mdia.one("hdlr")?.let { type(b, it.from + 8) } != "soun") continue
            val mdhd = mdia.one("mdhd")!!; val v1 = b[mdhd.from].toInt() == 1
            val scale = uint(b, mdhd.from + if (v1) 20 else 12); val length = if (v1) long(b, mdhd.from + 24) else uint(b, mdhd.from + 16)
            val stbl = b.inside(b.inside(mdia.one("minf")!!).one("stbl")!!); val (codec, bitrate) = entry(b, stbl.one("stsd")!!)
            val delay = parts.one("edts")?.let { b.inside(it).one("elst") }?.let { e -> if (int(b, e.from + 4) < 1) 0 else if (b[e.from].toInt() == 1) long(b, e.from + 16) else int(b, e.from + 12).toLong() }?.coerceAtLeast(0) ?: 0
            val movie = moov.one("mvhd")?.let { h -> val one = b[h.from].toInt() == 1; (if (one) long(b, h.from + 24) else uint(b, h.from + 16)) * 1_000_000 / uint(b, h.from + if (one) 20 else 12).coerceAtLeast(1) } ?: 0
            val whole = moov.one("mvex")?.let { b.inside(it).one("mehd") }?.let { h -> val s = moov.one("mvhd")!!.let { m -> uint(b, m.from + if (b[m.from].toInt() == 1) 20 else 12) }.coerceAtLeast(1); (if (b[h.from].toInt() == 1) long(b, h.from + 4) else uint(b, h.from + 4)) * 1_000_000 / s } ?: 0
            val delayUs = delay * 1_000_000 / scale
            return Track(codec, (length * 1_000_000 / scale - delayUs).takeIf { it > 0 } ?: maxOf(whole, movie), scale, delayUs, bitrate, defaults?.let { int(b, it.from + 16) } ?: 0, defaults?.let { int(b, it.from + 12) } ?: 0, table(b, stbl, scale, delayUs))
        }
        throw IOException("No audio track in this MP4")
    }

    private fun entry(b: ByteArray, stsd: Box): Pair<Codec, Int> {
        val e = boxes(b, stsd.from + 8, stsd.to).first(); val version = short(b, e.from + 8); val channels = short(b, e.from + 16); val rate = short(b, e.from + 24)
        val parts = boxes(b, e.from + 28 + when (version) { 1 -> 16; 2 -> 36; else -> 0 }, e.to)
        return when (e.type) {
            "mp4a" -> aac(b, parts.one("esds") ?: parts.one("wave")?.let { b.inside(it).one("esds") } ?: throw IOException("No AAC setup"), rate, channels)
            "alac" -> { val a = parts.one("alac")!!; Codec(kAudioFormatAppleLossless, int(b, a.from + 24), b[a.from + 13].toInt(), int(b, a.from + 4), b.copyOfRange(a.from + 4, a.to), MimeTypes.AUDIO_ALAC) to int(b, a.from + 20) }
            "fLaC" -> { val d = parts.one("dfLa")!!; Codec(kAudioFormatFLAC, rate, channels, short(b, d.from + 8), b.copyOfRange(d.from, d.to), MimeTypes.AUDIO_FLAC) to -1 }
            "Opus" -> Codec(kAudioFormatOpus, 48000, channels, 960, null, MimeTypes.AUDIO_OPUS) to -1
            "enca" -> throw IOException("A protected MP4 needs its playlist")
            else -> throw IOException("Unknown MP4 audio: ${e.type}")
        }
    }

    private fun aac(b: ByteArray, esds: Box, rate: Int, channels: Int): Pair<Codec, Int> {
        var at = esds.from + 4; var bitrate = -1; var setup: ByteArray? = null
        fun size(): Int { var v = 0; while (true) { val c = b[at++].toInt(); v = v shl 7 or (c and 0x7f); if (c and 0x80 == 0) return v } }
        while (at + 2 < esds.to && setup == null) when (val tag = b[at++].toInt()) {
            3 -> { size(); val flags = b[at + 2].toInt(); at += 3; if (flags and 0x80 != 0) at += 2; if (flags and 0x40 != 0) at += 1 + (b[at].toInt() and 0xff); if (flags and 0x20 != 0) at += 2 }
            4 -> { size(); if (b[at].toInt() == 0x6b || b[at].toInt() == 0x69) return Codec(kAudioFormatMPEGLayer3, rate, channels, 1152, null, MimeTypes.AUDIO_MPEG) to int(b, at + 9); bitrate = int(b, at + 9); at += 13 }
            5 -> { val n = size(); setup = b.copyOfRange(at, at + n) }
            else -> throw IOException("Unknown AAC setup $tag")
        }
        val s = setup ?: throw IOException("No AAC setup"); var bit = 0
        fun bits(n: Int): Int { var v = 0; repeat(n) { v = v shl 1 or (if (bit / 8 < s.size) s[bit / 8].toInt() shr (7 - bit % 8) and 1 else 0); bit++ }; return v }
        fun frequency(): Int { val i = bits(4); return if (i == 15) bits(24) else intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350).getOrElse(i) { rate } }
        val kind = bits(5); var hz = frequency(); var count = bits(4).takeIf { it in 1..7 } ?: channels
        // High-efficiency AAC writes half the rate and one channel, then the real ones.
        val id = when (kind) { 5 -> { hz = frequency(); kAudioFormatMPEG4AAC_HE }; 29 -> { hz = frequency(); count = 2; kAudioFormatMPEG4AAC_HE_V2 }; else -> kAudioFormatMPEG4AAC }
        return Codec(id, hz, count, if (kind == 5 || kind == 29) 2048 else 1024, b.copyOfRange(esds.from + 4, esds.to), MimeTypes.AUDIO_AAC) to bitrate.coerceAtLeast(-1)
    }

    private fun table(b: ByteArray, stbl: List<Box>, scale: Long, delayUs: Long): List<Sample> {
        val stsz = stbl.one("stsz") ?: return emptyList(); val fixed = int(b, stsz.from + 4); val count = int(b, stsz.from + 8)
        if (count == 0) return emptyList()
        val chunks = stbl.one("stco")?.let { c -> LongArray(int(b, c.from + 4)) { uint(b, c.from + 8 + 4 * it) } } ?: stbl.one("co64")!!.let { c -> LongArray(int(b, c.from + 4)) { long(b, c.from + 8 + 8 * it) } }
        val stsc = stbl.one("stsc")!!; val runs = int(b, stsc.from + 4); val stts = stbl.one("stts")!!
        val out = ArrayList<Sample>(count); var run = 0; var time = 0L; var row = 0; var left = int(b, stts.from + 8)
        for (chunk in chunks.indices) {
            while (run + 1 < runs && int(b, stsc.from + 8 + 12 * (run + 1)) <= chunk + 1) run++
            var at = chunks[chunk]
            repeat(int(b, stsc.from + 12 + 12 * run)) {
                if (out.size >= count) return out
                val size = if (fixed > 0) fixed else int(b, stsz.from + 12 + 4 * out.size); val step = int(b, stts.from + 12 + 8 * row)
                out += Sample(at, size, time * 1_000_000 / scale - delayUs, step); at += size; time += step
                if (--left == 0 && row + 1 < int(b, stts.from + 4)) left = int(b, stts.from + 8 + 8 * ++row)
            }
        }
        return out
    }
    /** One packet early: AAC needs the one before to sound right. */
    fun at(samples: List<Sample>, us: Long, track: Track) = if (us <= 0) 0 else (samples.binarySearchBy(us) { it.timeUs }.let { if (it < 0) -it - 2 else it } - 2).coerceIn(0, samples.size - 1)

    /** [b] is a moof's content and [moofAt] where its box starts. */
    fun fragment(b: ByteArray, moofAt: Long, track: Track, continuesUs: Long): List<Sample> {
        val out = ArrayList<Sample>()
        for (traf in boxes(b, 0, b.size).filter { it.type == "traf" }) {
            val parts = b.inside(traf); val tfhd = parts.one("tfhd") ?: continue; val flags = int(b, tfhd.from) and 0xffffff
            var at = tfhd.from + 8; var base = moofAt; var duration = track.defaultDuration; var size = track.defaultSize
            if (flags and 1 != 0) { base = long(b, at); at += 8 }
            if (flags and 2 != 0) at += 4
            if (flags and 8 != 0) { duration = int(b, at); at += 4 }
            if (flags and 16 != 0) size = int(b, at)
            var time = parts.one("tfdt")?.let { if (b[it.from].toInt() == 1) long(b, it.from + 4) else uint(b, it.from + 4) } ?: ((continuesUs.coerceAtLeast(0) + track.delayUs) * track.timescale / 1_000_000)
            var next = base
            for (trun in parts.filter { it.type == "trun" }) {
                val f = int(b, trun.from) and 0xffffff; val n = int(b, trun.from + 4); at = trun.from + 8
                if (f and 1 != 0) { next = base + int(b, at); at += 4 }
                if (f and 4 != 0) at += 4
                repeat(n) {
                    val d = if (f and 0x100 != 0) int(b, at).also { at += 4 } else duration; val s = if (f and 0x200 != 0) int(b, at).also { at += 4 } else size
                    if (f and 0x400 != 0) at += 4; if (f and 0x800 != 0) at += 4
                    out += Sample(next, s, time * 1_000_000 / track.timescale - track.delayUs, d); next += s; time += d
                }
            }
        }
        return out
    }
    /** Every packet of a downloaded segment, timed by the playlist: segments number their time in more than one way. */
    fun fragments(b: ByteArray, track: Track, startUs: Long): List<Sample> {
        val out = ArrayList<Sample>()
        for (box in boxes(b, 0, b.size)) if (box.type == "moof") out += fragment(b.copyOfRange(box.from, box.to), (box.from - 8).toLong(), track, 0)
        val shift = startUs - (out.firstOrNull()?.timeUs ?: 0)
        return out.filter { it.offset + it.size <= b.size }.map { Sample(it.offset, it.size, it.timeUs + shift, it.frames) }
    }
    fun index(b: ByteArray, end: Long): List<Fragment> {
        val one = b[0].toInt() == 1; val scale = uint(b, 8); var time = if (one) long(b, 12) else uint(b, 12); var at = end + if (one) long(b, 20) else uint(b, 16)
        val head = if (one) 28 else 20
        return List(short(b, head + 2)) { i -> val p = head + 4 + 12 * i; val length = uint(b, p + 4)
            Fragment(at, time * 1_000_000 / scale, length * 1_000_000 / scale).also { at += uint(b, p) and 0x7fffffff; time += length } }
    }
}
