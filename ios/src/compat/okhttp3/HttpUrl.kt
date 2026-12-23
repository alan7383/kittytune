package okhttp3

import android.net.Uri

private const val PATH_SAFE = "@:$&+,;=~!*'()"
private const val QUERY_SAFE = "@:$,;/?!*()~"

/** An http(s) address, kept encoded. */
class HttpUrl internal constructor(
    val scheme: String,
    val host: String,
    val port: Int,
    val encodedPathSegments: List<String>,
    private val pairs: List<Pair<String, String?>>?,
    val encodedFragment: String?,
    val username: String = "",
    val password: String = "",
) {
    val isHttps get() = scheme == "https"
    val pathSegments: List<String> get() = encodedPathSegments.map(Uri::decode)
    val encodedPath: String get() = "/" + encodedPathSegments.joinToString("/")
    val encodedQuery: String? get() = pairs?.joinToString("&") { (k, v) -> if (v == null) k else "$k=$v" }
    val query: String? get() = encodedQuery?.let(::plain)
    val fragment: String? get() = encodedFragment?.let(Uri::decode)
    val querySize: Int get() = pairs?.size ?: 0
    val queryParameterNames: Set<String> get() = pairs.orEmpty().mapTo(LinkedHashSet()) { plain(it.first) }

    fun queryParameter(name: String): String? = pairs?.firstOrNull { plain(it.first) == name }?.second?.let(::plain)
    fun queryParameterValues(name: String): List<String?> = pairs.orEmpty().filter { plain(it.first) == name }.map { it.second?.let(::plain) }
    fun newBuilder() = Builder().also {
        it.scheme = scheme; it.host = host; it.port = port; it.path = encodedPathSegments.toMutableList()
        it.pairs = pairs?.toMutableList(); it.fragment = encodedFragment
    }

    fun resolve(link: String): HttpUrl? {
        val text = link.trim()
        val origin = "$scheme://$host" + if (port == defaultPort(scheme)) "" else ":$port"
        return when {
            text.isEmpty() -> newBuilder().fragment(null).build()
            Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(text) -> text.toHttpUrlOrNull()
            text.startsWith("//") -> "$scheme:$text".toHttpUrlOrNull()
            text.startsWith("/") -> "$origin$text".toHttpUrlOrNull()
            text.startsWith("?") -> "$origin$encodedPath$text".toHttpUrlOrNull()
            text.startsWith("#") -> newBuilder().fragment(Uri.decode(text.drop(1))).build()
            else -> "$origin${encodedPath.substringBeforeLast('/')}/$text".toHttpUrlOrNull()
        }
    }

    override fun toString() = "$scheme://$host" + (if (port == defaultPort(scheme)) "" else ":$port") + encodedPath +
        (encodedQuery?.let { "?$it" }.orEmpty()) + (encodedFragment?.let { "#$it" }.orEmpty())
    override fun equals(other: Any?) = other is HttpUrl && other.toString() == toString()
    override fun hashCode() = toString().hashCode()

    class Builder {
        internal var scheme = "https"
        internal var host = ""
        internal var port = -1
        internal var path = mutableListOf("")
        internal var pairs: MutableList<Pair<String, String?>>? = null
        internal var fragment: String? = null

        fun scheme(scheme: String) = apply { if (port == defaultPort(this.scheme)) port = -1; this.scheme = scheme }
        fun host(host: String) = apply { this.host = host.lowercase() }
        fun port(port: Int) = apply { this.port = port }
        fun addPathSegment(segment: String) = addEncodedPathSegment(Uri.encode(segment, PATH_SAFE))
        fun addPathSegments(segments: String) = apply { segments.split('/').forEach { addPathSegment(it) } }
        fun addEncodedPathSegment(segment: String) = apply { if (path.lastOrNull() == "") path[path.lastIndex] = segment else path += segment }
        fun encodedPath(encoded: String) = apply { path = encoded.removePrefix("/").split('/').toMutableList() }
        fun addQueryParameter(name: String, value: String?) = addEncodedQueryParameter(Uri.encode(name, QUERY_SAFE), value?.let { Uri.encode(it, QUERY_SAFE) })
        fun addEncodedQueryParameter(name: String, value: String?) = apply { pairs = (pairs ?: mutableListOf()).also { it += name to value } }
        fun setQueryParameter(name: String, value: String?) = removeAllQueryParameters(name).addQueryParameter(name, value)
        fun removeAllQueryParameters(name: String) = apply { pairs?.removeAll { plain(it.first) == name } }
        fun query(query: String?) = apply { pairs = query?.let { parsePairs(Uri.encode(it, "$QUERY_SAFE&=")) } }
        fun fragment(fragment: String?) = apply { this.fragment = fragment?.let { Uri.encode(it, "$PATH_SAFE/?") } }
        fun build(): HttpUrl {
            require(host.isNotEmpty()) { "host == null" }
            return HttpUrl(scheme, host, if (port == -1) defaultPort(scheme) else port, path.toList(), pairs?.toList(), fragment)
        }
    }

    companion object {
        fun String.toHttpUrl(): HttpUrl = toHttpUrlOrNull() ?: throw IllegalArgumentException("Not an http address: $this")

        fun String.toHttpUrlOrNull(): HttpUrl? {
            val text = trim()
            val scheme = text.substringBefore(':', "").lowercase()
            if (scheme != "http" && scheme != "https") return null
            val rest = text.substring(scheme.length + 1).trimStart('/')
            val login = rest.takeWhile { it != '/' && it != '?' && it != '#' }.substringBeforeLast('@', "")
            val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
            val host = authority.substringBefore(':').lowercase()
            if (host.isEmpty() || host.any { it.isWhitespace() }) return null
            val port = if (':' in authority) authority.substringAfter(':').toIntOrNull() ?: return null else defaultPort(scheme)
            val tail = rest.drop(rest.takeWhile { it != '/' && it != '?' && it != '#' }.length)
            val fragment = if ('#' in tail) tail.substringAfter('#') else null
            val beforeFragment = tail.substringBefore('#')
            val query = if ('?' in beforeFragment) beforeFragment.substringAfter('?') else null
            val path = ArrayList<String>()
            val raw = beforeFragment.substringBefore('?').removePrefix("/").split('/')
            raw.forEachIndexed { i, s ->
                when (s) {
                    "." -> if (i == raw.lastIndex) path += ""
                    ".." -> { path.removeLastOrNull(); if (i == raw.lastIndex) path += "" }
                    else -> path += keepEncoded(s, PATH_SAFE)
                }
            }
            return HttpUrl(scheme, host, port, path, query?.let { parsePairs(keepEncoded(it, "$QUERY_SAFE&=+")) }, fragment, Uri.decode(login.substringBefore(':')), Uri.decode(login.substringAfter(':', "")))
        }

        private fun defaultPort(scheme: String) = if (scheme == "http") 80 else 443
        private fun plain(text: String) = Uri.decode(text.replace("+", " "))
        private fun parsePairs(query: String) = query.split('&').mapTo(mutableListOf()) { if ('=' in it) it.substringBefore('=') to it.substringAfter('=') else it to null }

        /** Encodes what an address may not hold, leaving the %XX already there. */
        private fun keepEncoded(text: String, safe: String) = Uri.encode(text, "$safe%").replace(Regex("%(?![0-9a-fA-F]{2})"), "%25")
    }
}
