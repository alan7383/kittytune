package androidx.media3.exoplayer.source

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.EOFException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** A refusal is an answer; anything else may be the network's mood. */
internal suspend fun <T> retrying(block: suspend () -> T): T {
    var tries = 0
    while (true) try { return block() } catch (e: IOException) {
        if (e is EOFException || e is HttpDataSource.InvalidResponseCodeException && e.responseCode in 400..499 && e.responseCode != 429 || ++tries > 3) throw e
        delay(500L * tries)
    }
}

internal fun DataSource.Factory.all(uri: Uri): ByteArray {
    val source = createDataSource()
    try {
        source.open(DataSpec(uri))
        val out = java.io.ByteArrayOutputStream(); val chunk = ByteArray(32768)
        while (true) { val n = source.read(chunk, 0, chunk.size); if (n < 0) break; out.write(chunk, 0, n) }
        return out.toByteArray()
    } finally { source.close() }
}

/**
 * Lets a download run until [full], then rest until little of it is left. A phone's radio stays awake for seconds after every
 * answer: fetched piece by piece as it is heard, a song kept it awake from end to end.
 */
internal class Bursts(private val full: () -> Long, private val low: Long) {
    @kotlin.concurrent.Volatile private var fetched = 0L
    @kotlin.concurrent.Volatile private var used = 0L
    private val wake = Channel<Unit>(Channel.CONFLATED)
    fun took(amount: Long) { used += amount; wake.trySend(Unit) }
    suspend fun got(amount: Long) { fetched += amount; if (fetched - used >= full()) while (fetched - used > low) wake.receive() }
}

/** An address read in order by one thread while another downloads ahead of it. */
internal class Feed(private val factory: DataSource.Factory, private val uri: Uri) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var chunks = Channel<ByteArray>(AHEAD)
    private var bursts = bursts()
    private fun bursts() = Bursts({ AHEAD.toLong() }, LOW)
    private var chunk = ByteArray(0)
    private var at = 0
    var position = 0L; private set
    /** The whole length, or -1. */
    @kotlin.concurrent.Volatile var length = -1L; private set
    @kotlin.concurrent.Volatile var loaded = 0L; private set
    @kotlin.concurrent.Volatile var resolved: Uri? = null; private set

    fun open(from: Long) {
        job?.cancel(); chunks.cancel()
        val into = Channel<ByteArray>(AHEAD); chunks = into; val rests = bursts(); bursts = rests; chunk = ByteArray(0); at = 0; position = from; loaded = from
        job = scope.launch {
            var next = from
            try {
                retrying {
                    val source = factory.createDataSource()
                    try {
                        val size = source.open(DataSpec(uri, next)); resolved = source.getUri()
                        if (size >= 0) length = next + size
                        while (true) {
                            val buffer = ByteArray(CHUNK); var n = 0
                            while (n < CHUNK) { val got = source.read(buffer, n, CHUNK - n); if (got < 0) break; n += got; if (next == from && n >= 4096) break }
                            ensureActive()
                            if (n > 0) { into.send(if (n == CHUNK) buffer else buffer.copyOf(n)); next += n; loaded = next; rests.got(1) }
                            else { if (length < 0) length = next; if (next < length) throw IOException("The connection ended early"); break }
                        }
                    } finally { source.close() }
                }
                into.close()
            } catch (e: Throwable) { into.close(e) }
        }
    }
    private fun fill(): Boolean {
        while (at == chunk.size) { chunk = try { runBlocking { chunks.receive() } } catch (_: ClosedReceiveChannelException) { return false }; at = 0; bursts.took(1) }
        return true
    }
    /** Up to [n] bytes, fewer only at the end. */
    fun upTo(n: Int): ByteArray {
        val out = ByteArray(n); var got = 0
        while (got < n && fill()) { val take = minOf(n - got, chunk.size - at); chunk.copyInto(out, got, at, at + take); at += take; got += take }
        position += got
        return if (got == n) out else out.copyOf(got)
    }
    fun exactly(n: Int): ByteArray = upTo(n).also { if (it.size < n) throw EOFException() }
    /** What is there now, at least one byte; null at the end. */
    fun some(): ByteArray? { if (!fill()) return null; val out = chunk.copyOfRange(at, chunk.size); at = chunk.size; position += out.size; return out }
    fun peek(n: Int): ByteArray { val start = upTo(n); chunk = start + chunk.copyOfRange(at, chunk.size); at = 0; position -= start.size; return start }
    fun moveTo(target: Long) {
        if (target < position || target - position > 512 * 1024) return open(target)
        var left = target - position
        while (left > 0) { val n = upTo(minOf(left, 65536L).toInt()).size; if (n == 0) return; left -= n }
    }
    fun close() { scope.cancel(); chunks.cancel() }
    private companion object { const val CHUNK = 65536; const val AHEAD = 48; const val LOW = 10L }
}
