@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.UnsafeNumber::class)

package okhttp3

import java.io.IOException
import kotlinx.cinterop.*
import okio.Buffer
import okio.Sink
import okio.Timeout
import okio.buffer
import platform.Foundation.*

/** The system reads at one end what the body writes at the other, which waits whenever the network is behind. */
internal fun RequestBody.stream(): NSInputStream {
    val (input, output) = memScoped {
        val input = alloc<ObjCObjectVar<NSInputStream?>>(); val output = alloc<ObjCObjectVar<NSOutputStream?>>()
        NSStream.getBoundStreamsWithBufferSize((256 * 1024).convert(), input.ptr, output.ptr)
        input.value!! to output.value!!
    }
    Thread({
        output.open()
        try { sinkOf(output).buffer().let { writeTo(it); it.close() } } catch (_: IOException) { /* the request ended first and says why */ } finally { output.close() }
    }, "upload").start()
    return input
}

private fun sinkOf(output: NSOutputStream) = object : Sink {
    override fun write(source: Buffer, byteCount: Long) {
        val bytes = source.readByteArray(byteCount); var at = 0
        bytes.usePinned { pin -> while (at < bytes.size) {
            val sent = output.write(pin.addressOf(at).reinterpret(), (bytes.size - at).convert()).toInt()
            if (sent <= 0) throw IOException("The upload stopped")
            at += sent
        } }
    }
    override fun flush() = Unit
    override fun timeout() = Timeout.NONE
    override fun close() = Unit
}
