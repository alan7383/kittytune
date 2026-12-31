package com.alananasss.kittytune

import com.alananasss.kittytune.data.network.GooglevideoRangeInterceptor
import com.alananasss.kittytune.data.network.GooglevideoRangeInterceptor.Companion.PIECE_BYTES
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class GooglevideoRangeInterceptorTest {
    private val file = ByteArray((PIECE_BYTES * 2 + 100).toInt()) { (it % 251).toByte() }
    private val asked = mutableListOf<String>()

    /** Stands in for the server: answers any bounded range from [file]. */
    private val server = Interceptor { chain ->
        val range = chain.request().header("Range")!!
        asked += range
        val (from, to) = range.removePrefix("bytes=").split('-').map { it.toLong() }
        val last = minOf(to, file.size - 1L)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(206).message("Partial Content")
            .header("Content-Range", "bytes $from-$last/${file.size}")
            .body(file.copyOfRange(from.toInt(), last.toInt() + 1).toResponseBody())
            .build()
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(GooglevideoRangeInterceptor(OkHttpClient.Builder().addInterceptor(server).build()))
        .addInterceptor(server)
        .build()

    private fun get(range: String?): Response {
        val request = Request.Builder().url("https://rr1.googlevideo.com/videoplayback")
        if (range != null) request.header("Range", range)
        return client.newCall(request.build()).execute()
    }

    @Test
    fun wholeFileArrivesInBoundedPieces() {
        get(null).use {
            assertEquals(200, it.code)
            assertEquals(file.size.toLong(), it.body.contentLength())
            assertArrayEquals(file, it.body.bytes())
        }
        assertEquals(3, asked.size)
        assertEquals("bytes=0-${PIECE_BYTES - 1}", asked.first())
    }

    @Test
    fun openEndedSeekKeepsItsOffset() {
        get("bytes=1000-").use {
            assertEquals(206, it.code)
            assertEquals("bytes 1000-${file.size - 1}/${file.size}", it.header("Content-Range"))
            assertArrayEquals(file.copyOfRange(1000, file.size), it.body.bytes())
        }
    }

    @Test
    fun boundedRangeIsNotExceeded() {
        get("bytes=10-19").use { assertArrayEquals(file.copyOfRange(10, 20), it.body.bytes()) }
        assertEquals(listOf("bytes=10-19"), asked)
    }
}
