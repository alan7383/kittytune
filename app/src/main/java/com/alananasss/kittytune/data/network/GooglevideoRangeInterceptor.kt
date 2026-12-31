package com.alananasss.kittytune.data.network

import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import java.io.IOException

/**
 * YouTube's media servers trickle (~30 KB/s, below what some streams play at) a request that does not
 * say where it ends. This asks for bounded pieces instead and hands the caller one continuous body.
 */
internal class GooglevideoRangeInterceptor(private val followUp: Call.Factory) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val range = request.header("Range")
        val asked = range?.let { RANGE.matchEntire(it) }
        if (request.method != "GET" || !request.url.host.endsWith(".googlevideo.com") ||
            (range != null && asked == null)
        ) {
            return chain.proceed(request)
        }

        val start = asked?.groupValues?.get(1)?.toLong() ?: 0L
        val askedEnd = asked?.groupValues?.get(2)?.toLongOrNull() ?: Long.MAX_VALUE
        val first = chain.proceed(request.piece(start, askedEnd))
        val total = first.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
        if (first.code != 206 || total == null) return first

        val end = minOf(askedEnd, total - 1)
        val length = end - start + 1
        val joined = object : Source {
            private var response = first
            private var position = start
            private var pieceStart = start

            override fun read(sink: Buffer, byteCount: Long): Long {
                while (position <= end) {
                    val count = response.body.source().read(sink, byteCount)
                    if (count != -1L) {
                        position += count
                        return count
                    }
                    response.close()
                    if (position == pieceStart) throw IOException("Empty piece at byte $position")
                    pieceStart = position
                    response = followUp.newCall(request.piece(position, end)).execute()
                    if (response.code != 206) {
                        response.close()
                        throw IOException("HTTP ${response.code} at byte $position")
                    }
                }
                return -1L
            }

            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = response.close()
        }

        return first.newBuilder()
            .code(if (range == null) 200 else 206)
            .removeHeader("Content-Range")
            .header("Content-Length", length.toString())
            .apply { if (range != null) header("Content-Range", "bytes $start-$end/$total") }
            .body(joined.buffer().asResponseBody(first.body.contentType(), length))
            .build()
    }

    private fun Request.piece(from: Long, last: Long): Request = newBuilder()
        .header("Range", "bytes=$from-${if (last - from < PIECE_BYTES) last else from + PIECE_BYTES - 1}")
        .build()

    companion object {
        const val PIECE_BYTES = 1L shl 20
        private val RANGE = Regex("bytes=(\\d+)-(\\d*)")
    }
}
