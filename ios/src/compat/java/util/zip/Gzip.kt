package java.util.zip

import java.io.InputStream
import java.io.OutputStream
import okio.Buffer
import okio.GzipSink
import okio.GzipSource
import okio.Sink
import okio.Source
import okio.Timeout
import okio.buffer

/** The level is a hint: okio always writes at the default one, which any reader accepts. */
class Deflater {
    fun setLevel(level: Int) = Unit
    companion object { const val BEST_COMPRESSION = 9; const val BEST_SPEED = 1; const val DEFAULT_COMPRESSION = -1 }
}

private class StreamSource(private val input: InputStream) : Source {
    private val chunk = ByteArray(8192)
    override fun read(sink: Buffer, byteCount: Long): Long {
        val n = input.read(chunk, 0, minOf(byteCount, 8192L).toInt())
        if (n > 0) sink.write(chunk, 0, n)
        return n.toLong()
    }
    override fun timeout() = Timeout.NONE
    override fun close() = input.close()
}

private class StreamSink(private val out: OutputStream) : Sink {
    override fun write(source: Buffer, byteCount: Long) = out.write(source.readByteArray(byteCount))
    override fun flush() = out.flush()
    override fun timeout() = Timeout.NONE
    override fun close() = out.close()
}

class GZIPInputStream(input: InputStream, bufferSize: Int = 8192) : InputStream() {
    private val source = GzipSource(StreamSource(input)).buffer()
    override fun read() = if (source.exhausted()) -1 else source.readByte().toInt() and 0xff
    override fun read(buffer: ByteArray, offset: Int, length: Int) = if (length == 0) 0 else source.read(buffer, offset, length)
    override fun close() = source.close()
}

open class GZIPOutputStream(out: OutputStream, bufferSize: Int = 8192) : OutputStream() {
    protected val def = Deflater()
    private val sink = GzipSink(StreamSink(out)).buffer()
    override fun write(byte: Int) { sink.writeByte(byte) }
    override fun write(bytes: ByteArray, offset: Int, length: Int) { sink.write(bytes, offset, length) }
    override fun flush() = sink.flush()
    override fun close() = sink.close()
}
