package java.util.zip

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import okio.Buffer
import okio.Deflater as OkioDeflater
import okio.DeflaterSink
import okio.Inflater
import okio.InflaterSource
import okio.buffer
import okio.use

class CRC32 {
    private var c = -1
    val value: Long get() = c.inv().toLong() and 0xffffffffL
    fun reset() { c = -1 }
    fun update(b: Int) { c = table[(c xor b) and 0xff] xor (c ushr 8) }
    fun update(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) { for (i in offset until offset + length) update(bytes[i].toInt()) }
    private companion object { val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c } }
}

class ZipEntry(val name: String) { var time = 0L; var size = -1L; var crc = -1L; var compressedSize = -1L; internal var offset = 0; val isDirectory get() = name.endsWith("/"); val lastModifiedTime get() = time }
class ZipException(message: String) : okio.IOException(message)

private fun Buffer.short(v: Int) = writeShortLe(v)
private fun Buffer.int(v: Long) = writeIntLe(v.toInt())

class ZipOutputStream(private val out: OutputStream) : OutputStream() {
    private val done = ArrayList<ZipEntry>()
    private var entry: ZipEntry? = null
    private var data = Buffer()
    private var at = 0
    private var finished = false
    private fun put(b: Buffer) { val bytes = b.readByteArray(); out.write(bytes, 0, bytes.size); at += bytes.size }
    fun setLevel(level: Int) = Unit
    fun putNextEntry(e: ZipEntry) { closeEntry(); entry = e; data = Buffer() }
    override fun write(byte: Int) { data.writeByte(byte) }
    override fun write(bytes: ByteArray, offset: Int, length: Int) { data.write(bytes, offset, length) }
    fun closeEntry() {
        val e = entry ?: return; entry = null
        val plain = data.readByteArray(); e.size = plain.size.toLong(); e.crc = CRC32().also { it.update(plain) }.value
        val packed = Buffer(); DeflaterSink(packed, OkioDeflater(-1, true)).buffer().use { it.write(plain) }
        e.compressedSize = packed.size; e.offset = at
        put(Buffer().also { b -> b.int(0x04034b50); b.short(20); fields(b, e); b.short(0); b.writeUtf8(e.name) }); put(packed); done += e
    }
    private fun fields(b: Buffer, e: ZipEntry) { b.short(0x800); b.short(8); b.short(0); b.short(0x21); b.int(e.crc); b.int(e.compressedSize); b.int(e.size); b.short(e.name.encodeToByteArray().size) }
    fun finish() {
        if (finished) return; closeEntry(); finished = true
        val start = at
        for (e in done) put(Buffer().also { b -> b.int(0x02014b50); b.short(20); b.short(20); fields(b, e); b.short(0); b.short(0); b.short(0); b.short(0); b.int(0); b.int(e.offset.toLong()); b.writeUtf8(e.name) })
        val length = at - start
        put(Buffer().also { b -> b.int(0x06054b50); b.short(0); b.short(0); b.short(done.size); b.short(done.size); b.int(length.toLong()); b.int(start.toLong()); b.short(0) })
    }
    override fun flush() = out.flush()
    override fun close() { finish(); out.close() }
}

/** Reads the whole archive first and follows its index, which also covers entries whose size comes after them. */
class ZipInputStream(input: InputStream) : InputStream() {
    private val all by lazy { input.readBytes() }
    private val entries by lazy { index().iterator() }
    private var now: okio.BufferedSource? = null
    private fun u16(i: Int) = (all[i].toInt() and 0xff) or (all[i + 1].toInt() and 0xff shl 8)
    private fun u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
    private fun index(): List<ZipEntry> {
        var end = all.size - 22; while (end >= 0 && u32(end) != 0x06054b50L) end--
        if (end < 0) return emptyList()
        var i = u32(end + 16).toInt()
        return List(u16(end + 10)) {
            if (i < 0 || i + 46 > all.size || u32(i) != 0x02014b50L) throw ZipException("Damaged archive")
            val length = u16(i + 28)
            ZipEntry(all.decodeToString(i + 46, i + 46 + length)).also { e -> e.crc = u32(i + 16); e.compressedSize = u32(i + 20); e.size = u32(i + 24); e.offset = u32(i + 42).toInt(); i += 46 + length + u16(i + 30) + u16(i + 32) }
        }
    }
    val nextEntry: ZipEntry? get() {
        closeEntry(); if (!entries.hasNext()) return null
        val e = entries.next(); val from = e.offset + 30 + u16(e.offset + 26) + u16(e.offset + 28); val to = from + e.compressedSize.toInt()
        if (from > to || to > all.size) throw ZipException("Damaged archive")
        val raw = Buffer().write(all, from, to - from)
        now = if (u16(e.offset + 8) == 0) raw else InflaterSource(raw, Inflater(true)).buffer()
        return e
    }
    fun closeEntry() { now?.close(); now = null }
    override fun read(): Int = now?.let { if (it.exhausted()) -1 else it.readByte().toInt() and 0xff } ?: -1
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = if (length == 0) 0 else now?.read(buffer, offset, length) ?: -1
    override fun close() = closeEntry()
}
