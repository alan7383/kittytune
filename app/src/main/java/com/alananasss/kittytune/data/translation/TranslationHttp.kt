package com.alananasss.kittytune.data.translation

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class HttpReply(val status: Int, val body: String, private val headers: okhttp3.Headers) {
    val isSuccess: Boolean get() = status in 200..299

    fun header(name: String): String? = headers[name]

    fun toException(now: Long): TranslationException {
        val failure = classifyHttpFailure(status, body, ::header)
        return TranslationException(failure, "HTTP $status", retryAt(now, ::header), status)
    }
}

internal class TranslationHttp(private val base: () -> OkHttpClient) {

    suspend fun send(request: Request, timeoutSeconds: Long = 20, maxBytes: Long = 4L * 1024 * 1024): HttpReply {
        val client = base().newBuilder()
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            // A redirect would carry the key's header to wherever it points.
            .followRedirects(false)
            .build()
        return client.newCall(request).await(maxBytes)
    }

    private suspend fun Call.await(maxBytes: Long): HttpReply = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (waiting.isActive) waiting.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val reply = runCatching {
                    response.use {
                        val source = it.body!!.source()
                        source.request(maxBytes + 1)
                        if (source.buffer.size > maxBytes) throw IOException("Answer too large")
                        HttpReply(it.code, source.buffer.readUtf8(), it.headers)
                    }
                }
                if (waiting.isActive) reply.fold({ waiting.resume(it) }, { waiting.resumeWithException(it) })
            }
        })
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun jsonBody(json: com.google.gson.JsonObject) = json.toString().toRequestBody(JSON)

        /** The address as typed in the settings, or a failure that says it is the address. */
        fun checkedUrl(url: String): okhttp3.HttpUrl {
            val parsed = url.trim().toHttpUrlOrNull()
            if (parsed == null || (!parsed.isHttps && !TranslationPlatform.ALLOWS_HTTP)) {
                throw TranslationException(TranslationFailure.BAD_ENDPOINT, "Unusable address")
            }
            return parsed
        }
    }
}
