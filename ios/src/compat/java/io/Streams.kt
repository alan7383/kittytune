package java.io

import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer

interface Closeable : AutoCloseable

abstract class InputStream : Closeable {
    abstract fun read(): Int
    open fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int {
        if (length == 0) return 0
        var n = 0
        while (n < length) { val b = read(); if (b < 0) break; buffer[offset + n++] = b.toByte() }
        return if (n == 0) -1 else n
    }
    open fun skip(count: Long): Long { var n = 0L; while (n < count && read() >= 0) n++; return n }
    open fun available(): Int = 0
    fun readBytes(): ByteArray = okio.Buffer().also { out -> val b = ByteArray(8192); while (true) { val n = read(b); if (n < 0) break; out.write(b, 0, n) } }.readByteArray()
    fun copyTo(out: OutputStream, bufferSize: Int = 8192): Long {
        val b = ByteArray(bufferSize); var total = 0L
        while (true) { val n = read(b); if (n < 0) return total; out.write(b, 0, n); total += n }
    }
    override fun close() = Unit
}

class ByteArrayInputStream(private val data: ByteArray) : InputStream() {
    constructor(data: ByteArray, offset: Int, length: Int) : this(data.copyOfRange(offset, offset + length))
    private var at = 0
    override fun read() = if (at < data.size) data[at++].toInt() and 0xff else -1
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (at >= data.size) return -1
        val n = minOf(length, data.size - at)
        data.copyInto(buffer, offset, at, at + n); at += n
        return n
    }
    override fun available() = data.size - at
}

class FileInputStream(file: File) : InputStream() {
    constructor(path: String) : this(File(path))
    private val source: BufferedSource = FileSystem.SYSTEM.source(file.path.toPath()).buffer()
    override fun read() = if (source.exhausted()) -1 else source.readByte().toInt() and 0xff
    override fun read(buffer: ByteArray, offset: Int, length: Int) = if (length == 0) 0 else source.read(buffer, offset, length)
    override fun close() = source.close()
}

abstract class OutputStream : Closeable {
    abstract fun write(byte: Int)
    open fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) { for (i in offset until offset + length) write(bytes[i].toInt()) }
    open fun flush() = Unit
    override fun close() = Unit
}

open class ByteArrayOutputStream(size: Int = 32) : OutputStream() {
    protected var buf = ByteArray(maxOf(size, 16))
    protected var count = 0
    private fun room(more: Int) { if (count + more > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, count + more)) }
    override fun write(byte: Int) { room(1); buf[count++] = byte.toByte() }
    override fun write(bytes: ByteArray, offset: Int, length: Int) { room(length); bytes.copyInto(buf, count, offset, offset + length); count += length }
    fun toByteArray(): ByteArray = buf.copyOf(count)
    fun writeTo(out: OutputStream) = out.write(buf, 0, count)
    override fun toString() = buf.decodeToString(0, count)
    fun toString(charset: String): String = String(buf, 0, count, Charsets.named(charset))
    fun size() = count
    fun reset() { count = 0 }
}

class FileOutputStream(file: File, append: Boolean = false) : OutputStream() {
    constructor(path: String) : this(File(path))
    private val sink: BufferedSink = file.path.toPath().let { if (append) FileSystem.SYSTEM.appendingSink(it) else FileSystem.SYSTEM.sink(it) }.buffer()
    override fun write(byte: Int) { sink.writeByte(byte) }
    override fun write(bytes: ByteArray, offset: Int, length: Int) { sink.write(bytes, offset, length) }
    override fun flush() = sink.flush()
    val fd: FileDescriptor = FileDescriptor(file.path) { sink.flush() }
    override fun close() = sink.close()
}


/** Only used to make sure a file has reached the disk before it replaces another. */
class FileDescriptor internal constructor(private val path: String, private val flush: () -> Unit) {
    fun sync() {
        flush()
        val fd = platform.posix.open(path, platform.posix.O_RDONLY)
        if (fd < 0) throw IOException("Cannot sync $path")
        platform.posix.fsync(fd); platform.posix.close(fd)
    }
}
