package java.io

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_RDWR
import platform.posix.SEEK_CUR
import platform.posix.SEEK_END
import platform.posix.SEEK_SET

class EOFException(message: String? = null) : IOException(message)

class RandomAccessFile(file: File, mode: String) : Closeable {
    constructor(path: String, mode: String) : this(File(path), mode)
    private val handle = platform.posix.open(file.path, if (mode == "r") O_RDONLY else O_RDWR or O_CREAT, 420).also { if (it < 0) throw FileNotFoundException(file.path) }
    val fd = FileDescriptor(file.path) {}
    val filePointer: Long get() = platform.posix.lseek(handle, 0, SEEK_CUR)
    fun seek(position: Long) { if (platform.posix.lseek(handle, position, SEEK_SET) < 0) throw IOException("Cannot seek to $position") }
    fun length(): Long { val at = filePointer; return platform.posix.lseek(handle, 0, SEEK_END).also { seek(at) } }
    fun setLength(size: Long) { if (platform.posix.ftruncate(handle, size) != 0) throw IOException("Cannot resize") }
    fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xff }
    fun read(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Int {
        if (length == 0) return 0
        val n = bytes.usePinned { platform.posix.read(handle, it.addressOf(offset), length.convert()) }.toInt()
        if (n < 0) throw IOException("Cannot read")
        return if (n == 0) -1 else n
    }
    fun readFully(bytes: ByteArray) { var n = 0; while (n < bytes.size) { val got = read(bytes, n, bytes.size - n); if (got < 0) throw EOFException(); n += got } }
    fun write(byte: Int) = write(byteArrayOf(byte.toByte()))
    fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) {
        var n = 0
        while (n < length) { val put = bytes.usePinned { platform.posix.write(handle, it.addressOf(offset + n), (length - n).convert()) }.toInt(); if (put < 0) throw IOException("Cannot write"); n += put }
    }
    override fun close() { platform.posix.close(handle) }
}

class BufferedInputStream(private val input: InputStream, size: Int = 8192) : InputStream() {
    private val buffer = ByteArray(size)
    private var at = 0
    private var end = 0
    private fun fill(): Boolean { if (at < end) return true; at = 0; end = input.read(buffer, 0, buffer.size).coerceAtLeast(0); return end > 0 }
    override fun read() = if (fill()) buffer[at++].toInt() and 0xff else -1
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!fill()) return -1
        val n = minOf(length, end - at)
        this.buffer.copyInto(buffer, offset, at, at + n); at += n
        return n
    }
    override fun available() = end - at + input.available()
    override fun close() = input.close()
}
