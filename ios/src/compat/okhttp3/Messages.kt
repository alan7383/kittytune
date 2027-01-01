package okhttp3

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import okio.BufferedSource

class MediaType private constructor(private val text: String) {
    val type: String get() = text.substringBefore('/').lowercase()
    val subtype: String get() = text.substringAfter('/').substringBefore(';').trim().lowercase()
    fun charset(default: Charset? = null): Charset? = Regex("""charset="?([^;"\\s]+)""", RegexOption.IGNORE_CASE).find(text)?.let { Charset.forName(it.groupValues[1]) } ?: default
    override fun toString() = text
    override fun equals(other: Any?) = other is MediaType && other.text == text
    override fun hashCode() = text.hashCode()

    companion object {
        fun String.toMediaType(): MediaType = toMediaTypeOrNull() ?: throw IllegalArgumentException("No media type in $this")
        fun String.toMediaTypeOrNull(): MediaType? = if ('/' in this) MediaType(this) else null
    }
}

class Headers internal constructor(internal val list: List<Pair<String, String>>) : Iterable<Pair<String, String>> {
    val size get() = list.size
    operator fun get(name: String): String? = list.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second
    fun name(index: Int) = list[index].first
    fun value(index: Int) = list[index].second
    fun names(): Set<String> = list.mapTo(LinkedHashSet()) { it.first }
    fun values(name: String): List<String> = list.filter { it.first.equals(name, ignoreCase = true) }.map { it.second }
    fun toMultimap(): Map<String, List<String>> = list.groupBy({ it.first.lowercase() }, { it.second })
    fun newBuilder() = Builder().also { it.list += list }
    override fun iterator() = list.iterator()

    class Builder {
        internal val list = mutableListOf<Pair<String, String>>()
        fun add(name: String, value: String) = apply { list += name to value }
        fun set(name: String, value: String) = removeAll(name).add(name, value)
        fun removeAll(name: String) = apply { list.removeAll { it.first.equals(name, ignoreCase = true) } }
        fun build() = Headers(list.toList())
    }
}

open class RequestBody internal constructor(private val type: MediaType?, private val data: () -> ByteArray) {
    /** For a body that writes itself: it is sent as it is written, never held whole. */
    constructor() : this(null, { throw IllegalStateException("Nothing to send") }) { streamed = true }
    internal var streamed = false
        private set
    open fun writeTo(sink: okio.BufferedSink) { sink.write(bytes()) }
    open fun contentType(): MediaType? = type
    open fun contentLength(): Long = bytes().size.toLong()
    internal open fun bytes(): ByteArray = data()

    companion object {
        fun String.toRequestBody(contentType: MediaType? = null) = RequestBody(contentType) { encodeToByteArray() }
        fun ByteArray.toRequestBody(contentType: MediaType? = null, offset: Int = 0, byteCount: Int = size) =
            RequestBody(contentType) { if (byteCount == size) this else copyOfRange(offset, offset + byteCount) }
        fun File.asRequestBody(contentType: MediaType? = null) = RequestBody(contentType) { readBytes() }
    }
}

class FormBody private constructor(private val text: String) : RequestBody(null, { text.encodeToByteArray() }) {
    override fun contentType() = with(MediaType) { "application/x-www-form-urlencoded".toMediaType() }

    class Builder {
        private val pairs = mutableListOf<String>()
        fun add(name: String, value: String) = apply { pairs += "${encode(name)}=${encode(value)}" }
        fun addEncoded(name: String, value: String) = apply { pairs += "$name=$value" }
        fun build() = FormBody(pairs.joinToString("&"))
        private fun encode(text: String) = android.net.Uri.encode(text).replace("%20", "+")
    }
}

class Request internal constructor(
    val url: HttpUrl, val method: String, val headers: Headers, val body: RequestBody?, private val tags: Map<Any?, Any>,
) {
    fun header(name: String) = headers[name]
    fun headers(name: String) = headers.values(name)
    fun tag(): Any? = tags[null]
    fun <T : Any> tag(type: java.lang.Class<out T>): T? = @Suppress("UNCHECKED_CAST") (tags[type.kotlin] as T?)
    fun newBuilder() = Builder().also { it.url = url; it.method = method; it.headers = headers.newBuilder(); it.body = body; it.tags += tags }
    override fun toString() = "Request{method=$method, url=$url}"

    class Builder {
        internal var url: HttpUrl? = null
        internal var method = "GET"
        internal var headers = Headers.Builder()
        internal var body: RequestBody? = null
        internal val tags = mutableMapOf<Any?, Any>()

        fun url(url: HttpUrl) = apply { this.url = url }
        fun url(url: String) = apply {
            this.url = (if (url.startsWith("ws:", true)) "http" + url.drop(2) else if (url.startsWith("wss:", true)) "https" + url.drop(3) else url).toHttpUrl()
        }
        fun header(name: String, value: String) = apply { headers.set(name, value) }
        fun addHeader(name: String, value: String) = apply { headers.add(name, value) }
        fun removeHeader(name: String) = apply { headers.removeAll(name) }
        fun headers(headers: Headers) = apply { this.headers = headers.newBuilder() }
        fun method(method: String, body: RequestBody?) = apply { this.method = method; this.body = body }
        fun get() = method("GET", null)
        fun head() = method("HEAD", null)
        fun post(body: RequestBody) = method("POST", body)
        fun put(body: RequestBody) = method("PUT", body)
        fun patch(body: RequestBody) = method("PATCH", body)
        fun delete(body: RequestBody? = null) = method("DELETE", body)
        fun tag(tag: Any?) = apply { if (tag == null) tags.remove(null) else tags[null] = tag }
        fun <T : Any> tag(type: java.lang.Class<in T>, tag: T?) = apply { if (tag == null) tags.remove(type.kotlin) else tags[type.kotlin] = tag }
        fun build() = Request(checkNotNull(url) { "url == null" }, method, headers.build(), body, tags.toMap())
    }
}

/** A body already received: iOS hands each answer over whole. */
class ResponseBody internal constructor(private val type: String?, private val data: ByteArray) : Closeable {
    fun contentType(): MediaType? = type?.let { with(MediaType) { it.toMediaTypeOrNull() } }
    fun contentLength(): Long = data.size.toLong()
    fun bytes(): ByteArray = data
    fun string(): String = data.decodeToString()
    fun charStream(): java.io.Reader = java.io.StringReader(string())
    fun byteStream(): InputStream = ByteArrayInputStream(data)
    fun source(): BufferedSource = Buffer().write(data)
    override fun close() = Unit

    companion object {
        fun String.toResponseBody(contentType: MediaType? = null) = ResponseBody(contentType?.toString(), encodeToByteArray())
        fun ByteArray.toResponseBody(contentType: MediaType? = null) = ResponseBody(contentType?.toString(), this)
    }
}

enum class Protocol { HTTP_1_0, HTTP_1_1, HTTP_2, QUIC }

class Response internal constructor(
    val request: Request, val code: Int, val message: String, val headers: Headers, val body: ResponseBody,
    val priorResponse: Response?, val protocol: Protocol = Protocol.HTTP_2,
) : Closeable {
    val isSuccessful get() = code in 200..299
    val isRedirect get() = code in intArrayOf(300, 301, 302, 303, 307, 308)
    fun header(name: String, defaultValue: String? = null) = headers[name] ?: defaultValue
    fun headers(name: String) = headers.values(name)
    fun peekBody(byteCount: Long) = ResponseBody(header("Content-Type"), body.bytes().let { it.copyOf(minOf(byteCount, it.size.toLong()).toInt()) })
    fun newBuilder() = Builder().also {
        it.request = request; it.code = code; it.message = message; it.headers = headers.newBuilder(); it.body = body; it.prior = priorResponse; it.protocol = protocol
    }
    override fun close() = Unit
    override fun toString() = "Response{code=$code, message=$message, url=${request.url}}"

    class Builder {
        internal var request: Request? = null
        internal var code = -1
        internal var message = ""
        internal var headers = Headers.Builder()
        internal var body = ResponseBody(null, ByteArray(0))
        internal var prior: Response? = null
        internal var protocol = Protocol.HTTP_2
        fun request(request: Request) = apply { this.request = request }
        fun protocol(protocol: Protocol) = apply { this.protocol = protocol }
        fun code(code: Int) = apply { this.code = code }
        fun message(message: String) = apply { this.message = message }
        fun header(name: String, value: String) = apply { headers.set(name, value) }
        fun addHeader(name: String, value: String) = apply { headers.add(name, value) }
        fun removeHeader(name: String) = apply { headers.removeAll(name) }
        fun body(body: ResponseBody) = apply { this.body = body }
        fun priorResponse(prior: Response?) = apply { this.prior = prior }
        fun build() = Response(request!!, code, message, headers.build(), body, prior, protocol)
    }
}
