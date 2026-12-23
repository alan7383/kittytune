package java.net

/** One GET through the app's own HTTP client. */
open class URLConnection internal constructor(val url: URL) {
    var connectTimeout = 0
    var readTimeout = 0
    var doInput = true
    var useCaches = true
    var instanceFollowRedirects = true
    private val headers = LinkedHashMap<String, String>()
    fun setRequestProperty(name: String, value: String) { headers[name] = value }
    private val response by lazy {
        val client = okhttp3.OkHttpClient.Builder()
        if (connectTimeout > 0) client.connectTimeout(connectTimeout.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
        if (readTimeout > 0) client.readTimeout(readTimeout.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
        client.build().newCall(okhttp3.Request.Builder().url(url.toString()).also { r -> headers.forEach { (n, v) -> r.header(n, v) } }.build()).execute()
    }
    fun connect() { response }
    val responseCode: Int get() = response.code
    val inputStream: java.io.InputStream get() {
        if (!response.isSuccessful) { val code = response.code; response.close(); throw java.io.IOException("HTTP $code for $url") }
        return response.body!!.byteStream()
    }
    fun disconnect() = response.close()
}
class HttpURLConnection internal constructor(url: URL) : URLConnection(url)
