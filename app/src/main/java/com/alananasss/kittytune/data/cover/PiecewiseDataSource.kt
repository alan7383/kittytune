package com.alananasss.kittytune.data.cover

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.alananasss.kittytune.data.YoutubeAudioResolver
import com.alananasss.kittytune.data.network.ProxyManager
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

/**
 * The bounded pieces a YouTube file is read in. An open-ended request is slowed to about the pace of the video, which
 * leaves nothing to catch up with after a seek; a bounded one comes at full speed.
 *
 * The next piece is asked for ahead of time, and the latest ones are kept, so a looped excerpt is downloaded once.
 */
internal class PieceStore(private val fetch: (range: LongRange, done: (Result<Piece>) -> Unit) -> () -> Unit) {
    class Piece(val bytes: ByteArray, val totalBytes: Long)

    private class Pending(val result: CompletableFuture<Piece>, val cancel: () -> Unit)

    private val pieces = LinkedHashMap<Long, Pending>(16, 0.75f, true)

    private fun request(index: Long): CompletableFuture<Piece> = synchronized(pieces) {
        pieces[index]?.let { return it.result }
        val result = CompletableFuture<Piece>()
        val start = index * PIECE_BYTES
        val cancel = fetch(start until start + PIECE_BYTES) { piece ->
            piece.fold(result::complete, result::completeExceptionally)
        }
        pieces[index] = Pending(result, cancel)
        while (pieces.size > KEPT_PIECES) pieces.remove(pieces.keys.first())?.cancel?.invoke()
        result
    }

    /** The piece holding [position], waiting for it if it has to be downloaded. */
    fun pieceAt(position: Long): Piece {
        val index = position / PIECE_BYTES
        val piece = try {
            request(index).get()
        } catch (_: InterruptedException) {
            // ExoPlayer interrupts a read it no longer wants.
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        } catch (e: ExecutionException) {
            synchronized(pieces) { pieces.remove(index) }
            throw IOException("Could not read the video", e.cause)
        }
        if ((index + 1) * PIECE_BYTES < piece.totalBytes) request(index + 1)
        return piece
    }

    fun cancel() = synchronized(pieces) {
        pieces.values.forEach { it.cancel() }
        pieces.clear()
    }

    companion object {
        const val PIECE_BYTES = 512 * 1024L
        const val KEPT_PIECES = 16

        fun of(url: String): PieceStore = PieceStore { range, done ->
            val request = Request.Builder().url(url)
            YoutubeAudioResolver.requestHeaders(url).forEach { (name, value) -> request.header(name, value) }
            request.header("Range", "bytes=${range.first}-${range.last}")
            val call = ProxyManager.getOkHttpClient().newCall(request.build())
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = done(Result.failure(e))

                override fun onResponse(call: Call, response: Response) = done(
                    runCatching {
                        response.use {
                            if (it.code != 206) throw IOException("HTTP ${it.code}")
                            val total = it.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                                ?: throw IOException("No length")
                            Piece(it.body.bytes(), total)
                        }
                    }
                )
            })
            call::cancel
        }
    }
}

/** Reads a video out of [store], which outlives it: ExoPlayer opens a new source for every seek and loop. */
internal class PiecewiseDataSource(private val store: PieceStore) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        position = dataSpec.position
        val left = (store.pieceAt(position).totalBytes - position).coerceAtLeast(0L)
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) left else minOf(left, dataSpec.length)
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val bytes = store.pieceAt(position).bytes
        val from = (position % PieceStore.PIECE_BYTES).toInt()
        val count = minOf(length.toLong(), (bytes.size - from).toLong(), remaining).toInt()
        if (count <= 0) throw IOException("The video came back shorter than announced")
        bytes.copyInto(buffer, offset, from, from + count)
        position += count
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(private val store: PieceStore) : DataSource.Factory {
        override fun createDataSource(): DataSource = PiecewiseDataSource(store)
    }
}
