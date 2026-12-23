package java.net

class MalformedURLException(message: String?) : java.io.IOException(message)
class URL private constructor(private val text: String, checked: Boolean) {
    constructor(text: String) : this(text.also { if (!Regex("^[A-Za-z][A-Za-z0-9+.-]*:.*").matches(it)) throw MalformedURLException("no protocol: $it") }, true)
    constructor(base: URL, reference: String) : this(androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser.resolve(base.text, reference), true)
    private val uri get() = android.net.Uri.parse(text)
    val protocol get() = uri.scheme.orEmpty()
    val host get() = uri.host.orEmpty()
    val port get() = uri.port
    val path get() = uri.encodedPath.orEmpty()
    val query get() = uri.encodedQuery
    fun toExternalForm() = text
    fun openStream(): java.io.InputStream = openConnection().inputStream
    fun openConnection() = HttpURLConnection(this)
    override fun toString() = text
    override fun equals(other: Any?) = other is URL && other.text == text
    override fun hashCode() = text.hashCode()
}
