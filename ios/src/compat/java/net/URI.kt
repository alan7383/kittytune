package java.net


class URISyntaxException(val input: String, reason: String) : Exception("$reason: $input")

/** RFC 3986, by its own appendix B expression. */
class URI(private val text: String) {
    private val parts = shape.matchEntire(text)?.takeIf { text.none { c -> c <= ' ' || c in "<>\"{}|\\^`" } } ?: throw URISyntaxException(text, "Illegal character")
    val scheme: String? get() = parts.groups[2]?.value
    val rawAuthority: String? get() = parts.groups[4]?.value
    val authority: String? get() = rawAuthority?.let { android.net.Uri.decode(it) }
    val rawPath: String? get() = parts.groups[5]?.value
    val path: String get() = rawPath?.let { android.net.Uri.decode(it) }.orEmpty()
    val rawQuery: String? get() = parts.groups[7]?.value
    val query: String? get() = rawQuery?.let { android.net.Uri.decode(it) }
    val rawFragment: String? get() = parts.groups[9]?.value
    val fragment: String? get() = rawFragment?.let { android.net.Uri.decode(it) }
    val rawUserInfo: String? get() = rawAuthority?.substringBeforeLast('@', "")?.ifEmpty { null }
    val userInfo: String? get() = rawUserInfo?.let { android.net.Uri.decode(it) }
    val host: String? get() = rawAuthority?.substringAfterLast('@')?.let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }?.ifEmpty { null }
    val port: Int get() = rawAuthority?.substringAfterLast('@')?.substringAfterLast(']')?.substringAfterLast(':', "")?.toIntOrNull() ?: -1
    val isAbsolute: Boolean get() = scheme != null
    override fun toString() = text
    override fun equals(other: Any?) = other is URI && other.text == text
    override fun hashCode() = text.hashCode()
    companion object {
        private val shape = Regex("^(([^:/?#]+):)?(//([^/?#]*))?([^?#]*)(\\?([^#]*))?(#(.*))?")
        fun create(text: String): URI = try { URI(text) } catch (e: URISyntaxException) { throw IllegalArgumentException(e.message, e) }
    }
}
class NoRouteToHostException(message: String? = null) : SocketException(message)
class PasswordAuthentication(val userName: String, val password: CharArray)

/** NSURLSession takes the credentials from the proxy settings; see OkHttpClient. */
abstract class Authenticator {
    protected abstract fun getPasswordAuthentication(): PasswordAuthentication
    internal fun credentials() = getPasswordAuthentication()
    companion object {
        @kotlin.concurrent.Volatile internal var default: Authenticator? = null
        fun setDefault(authenticator: Authenticator?) { default = authenticator }
    }
}

abstract class ProxySelector {
    abstract fun select(uri: URI?): List<Proxy>
    abstract fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?)
    companion object {
        @kotlin.concurrent.Volatile private var default: ProxySelector? = null
        fun getDefault(): ProxySelector? = default
        fun setDefault(selector: ProxySelector?) { default = selector }
    }
}

