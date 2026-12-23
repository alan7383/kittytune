package com.mpatric.mp3agic

import java.io.File
import java.io.FileOutputStream
import okio.Buffer

/** ID3v2 tags: the text, comment, lyrics and picture frames the app reads and writes. */
class Mp3File(private val path: String) {
    constructor(file: File) : this(file.path)

    private val audioStart: Int
    private var found: ID3v24Tag? = null
    var id3v2Tag: ID3v24Tag
        get() = found ?: error("No ID3v2 tag")
        set(value) { found = value }

    init {
        val data = File(path).readBytes()
        var start = 0
        if (data.size > 10 && data.decodeToString(0, 3) == "ID3") {
            val version = data[3].toInt()
            start = 10 + safe(data, 6) + if (data[5].toInt() and 0x10 != 0) 10 else 0
            if (version >= 3) found = ID3v24Tag().also { tag ->
                var i = 10
                if (data[5].toInt() and 0x40 != 0) i += if (version == 4) safe(data, 10) else plain(data, 10) + 4
                while (i + 10 <= minOf(start, data.size) && data[i] != 0.toByte()) {
                    val size = if (version == 4) safe(data, i + 4) else plain(data, i + 4)
                    if (size <= 0 || i + 10 + size > data.size) break
                    tag.frames += data.decodeToString(i, i + 4) to data.copyOfRange(i + 10, i + 10 + size)
                    i += 10 + size
                }
            }
        }
        audioStart = minOf(start, data.size)
    }

    fun hasId3v2Tag() = found != null

    fun save(target: String) {
        val frames = Buffer()
        found?.frames?.forEach { (id, body) -> frames.writeUtf8(id); frames.write(size(body.size)); frames.writeShort(0); frames.write(body) }
        val audio = File(path).readBytes()
        FileOutputStream(File(target)).use { out ->
            if (frames.size > 0) { out.write("ID3".encodeToByteArray()); out.write(byteArrayOf(4, 0, 0)); out.write(size(frames.size.toInt())); out.write(frames.readByteArray()) }
            out.write(audio, audioStart, audio.size - audioStart)
        }
    }

    private fun safe(b: ByteArray, at: Int) = (0..3).fold(0) { n, k -> (n shl 7) or (b[at + k].toInt() and 0x7f) }
    private fun plain(b: ByteArray, at: Int) = (0..3).fold(0) { n, k -> (n shl 8) or (b[at + k].toInt() and 0xff) }
    private fun size(n: Int) = ByteArray(4) { (n shr (21 - it * 7) and 0x7f).toByte() }
}

class ID3v24Tag {
    internal val frames = ArrayList<Pair<String, ByteArray>>()

    var title: String? by text("TIT2")
    var artist: String? by text("TPE1")
    var album: String? by text("TALB")
    var comment: String? by described("COMM")
    var lyrics: String? by described("USLT")

    fun setAlbumImage(image: ByteArray, mime: String) = set("APIC", byteArrayOf(0) + mime.encodeToByteArray() + byteArrayOf(0, 3, 0) + image)

    private fun set(id: String, body: ByteArray?) { frames.removeAll { it.first == id }; if (body != null) frames += id to body }

    private fun decode(kind: Byte, body: ByteArray): String = when (kind.toInt()) {
        0 -> String(body, Charsets.ISO_8859_1); 1 -> String(body, Charsets.UTF_16); 2 -> String(body, Charsets.UTF_16BE); else -> body.decodeToString()
    }.trimEnd('\u0000')

    private fun text(id: String) = Field({ frames.firstOrNull { it.first == id }?.second?.let { decode(it[0], it.copyOfRange(1, it.size)) } }, { v -> set(id, v?.let { byteArrayOf(3) + it.encodeToByteArray() }) })

    /** Encoding, language, a description up to its own terminator, then the text. */
    private fun described(id: String) = Field({
        frames.firstOrNull { it.first == id }?.second?.takeIf { it.size > 4 }?.let { b ->
            val wide = b[0].toInt() in 1..2; var i = 4
            while (i < b.size && !(b[i] == 0.toByte() && (!wide || b.getOrNull(i + 1) == 0.toByte()))) i += if (wide) 2 else 1
            decode(b[0], b.copyOfRange(minOf(i + if (wide) 2 else 1, b.size), b.size))
        }
    }, { v -> set(id, v?.let { byteArrayOf(3) + "und".encodeToByteArray() + byteArrayOf(0) + it.encodeToByteArray() }) })

    private class Field(private val read: () -> String?, private val write: (String?) -> Unit) {
        operator fun getValue(owner: Any?, property: Any?) = read()
        operator fun setValue(owner: Any?, property: Any?, value: String?) = write(value)
    }
}
