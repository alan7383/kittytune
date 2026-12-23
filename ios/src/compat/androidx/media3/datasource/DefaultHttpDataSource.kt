package androidx.media3.datasource

import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

open class HttpDataSource private constructor() {
    open class HttpDataSourceException(message: String?, cause: Throwable?, val dataSpec: DataSpec) : IOException(message, cause)
    class InvalidResponseCodeException(val responseCode: Int, dataSpec: DataSpec) : HttpDataSourceException("Response code: $responseCode", null, dataSpec)
}

class DefaultHttpDataSource internal constructor(private val client: OkHttpClient, private val headers: Map<String, String>) : BaseDataSource(true) {
    private var response: Response? = null
    private var input: InputStream? = null
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        val request = Request.Builder().url(dataSpec.uri.toString())
        headers.forEach { (name, value) -> request.header(name, value) }
        if (dataSpec.position > 0 || dataSpec.length >= 0) request.header("Range", "bytes=${dataSpec.position}-" + if (dataSpec.length >= 0) "${dataSpec.position + dataSpec.length - 1}" else "")
        val answer = client.newCall(request.build()).execute()
        if (!answer.isSuccessful) { answer.close(); throw HttpDataSource.InvalidResponseCodeException(answer.code, dataSpec) }
        response = answer; uri = Uri.parse(answer.request.url.toString())
        val stream = answer.body.byteStream(); input = stream
        // A server without ranges sends everything: the start is thrown away.
        if (answer.code == 200 && dataSpec.position > 0) { var left = dataSpec.position; val skipped = ByteArray(16384); while (left > 0) { val n = stream.read(skipped, 0, minOf(left, skipped.size.toLong()).toInt()); if (n < 0) break; left -= n } }
        val length = answer.body.contentLength()
        return if (dataSpec.length >= 0) dataSpec.length else if (length < 0) -1 else if (answer.code == 200) length - dataSpec.position else length
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int) = input?.read(buffer, offset, length) ?: -1
    override fun getUri() = uri
    override fun getResponseHeaders(): Map<String, List<String>> = response?.headers?.toMultimap().orEmpty()
    override fun close() { response?.close(); response = null; input = null }

    class Factory : DataSource.Factory {
        private val headers = LinkedHashMap<String, String>()
        private val client = OkHttpClient.Builder()
        fun setUserAgent(value: String?) = apply { value?.let { headers["User-Agent"] = it } }
        fun setAllowCrossProtocolRedirects(value: Boolean) = apply { client.followSslRedirects(value) }
        fun setConnectTimeoutMs(value: Int) = apply { client.connectTimeout(value.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun setReadTimeoutMs(value: Int) = apply { client.readTimeout(value.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun setDefaultRequestProperties(value: Map<String, String>) = apply { headers.putAll(value) }
        private val built by lazy { client.build() }
        override fun createDataSource(): DefaultHttpDataSource = DefaultHttpDataSource(built, headers.toMap())
    }
}

class FileDataSource : BaseDataSource(false) {
    private var file: RandomAccessFile? = null
    private var left = 0L
    private var uri: Uri? = null
    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val path = dataSpec.uri.path ?: throw IOException("No file: ${dataSpec.uri}")
        val opened = RandomAccessFile(File(path), "r"); file = opened
        opened.seek(dataSpec.position)
        left = (opened.length() - dataSpec.position).let { if (dataSpec.length >= 0) minOf(it, dataSpec.length) else it }
        if (left < 0) throw java.io.EOFException()
        return left
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left == 0L) return -1
        val n = file!!.read(buffer, offset, minOf(left, length.toLong()).toInt()); if (n > 0) left -= n
        return n
    }
    override fun getUri() = uri
    override fun close() { file?.close(); file = null }
}

/** Files by themselves, the rest through the factory given. */
class DefaultDataSource private constructor(private val network: DataSource) : BaseDataSource(true) {
    private var active: DataSource? = null
    override fun open(dataSpec: DataSpec): Long = when (dataSpec.uri.scheme) {
        null, "file", "content" -> FileDataSource().also { active = it }.open(dataSpec)
        // Android's raw resources are plain files in the bundle.
        "android.resource" -> FileDataSource().also { active = it }.open(dataSpec.buildUpon().setUri(Uri.fromFile(File("${platform.Foundation.NSBundle.mainBundle.resourcePath}/raw/" + com.alananasss.kittytune.rawResourceNames[dataSpec.uri.lastPathSegment!!.toInt() - 0x30000]))).build())
        else -> network.also { active = it }.open(dataSpec)
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int) = active!!.read(buffer, offset, length)
    override fun getUri() = active?.getUri()
    override fun getResponseHeaders() = active?.getResponseHeaders().orEmpty()
    override fun close() { active?.close(); active = null }
    class Factory(context: android.content.Context, private val network: DataSource.Factory = DefaultHttpDataSource.Factory()) : DataSource.Factory {
        override fun createDataSource() = DefaultDataSource(network.createDataSource())
    }
}

class DataSourceInputStream(private val source: DataSource, private val spec: DataSpec) : InputStream() {
    private var opened = false
    private fun open() { if (!opened) { source.open(spec); opened = true } }
    override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int { open(); return source.read(buffer, offset, length) }
    override fun close() = source.close()
}
