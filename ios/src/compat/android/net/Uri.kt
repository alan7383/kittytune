package android.net

import java.io.File

/** An address kept as written, read with Android's rules. */
class Uri private constructor(private val text: String) {
    private val afterScheme get() = if (scheme == null) text else text.substringAfter(':')
    private val hierarchical get() = afterScheme.substringBefore('#')
    val scheme: String? get() = text.substringBefore(':', "").takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c in "+-." } }
    val isHierarchical: Boolean get() = scheme == null || afterScheme.startsWith("/")
    val encodedAuthority: String? get() = hierarchical.takeIf { it.startsWith("//") }?.drop(2)?.takeWhile { it != '/' && it != '?' }
    val authority: String? get() = encodedAuthority?.let(::decode)
    val host: String? get() = authority?.substringAfterLast('@')?.substringBefore(':')
    val port: Int get() = authority?.substringAfterLast('@')?.substringAfter(':', "")?.toIntOrNull() ?: -1
    val encodedPath: String? get() = hierarchical.substringBefore('?').let { if (it.startsWith("//")) it.drop(2).let { r -> r.substring(r.indexOf('/').takeIf { i -> i >= 0 } ?: r.length) } else it }
    val path: String? get() = encodedPath?.let(::decode)
    val pathSegments: List<String> get() = encodedPath.orEmpty().split('/').filter { it.isNotEmpty() }.map(::decode)
    val lastPathSegment: String? get() = pathSegments.lastOrNull()
    val encodedQuery: String? get() = hierarchical.substringAfter('?', "").ifEmpty { null }
    val query: String? get() = encodedQuery?.let(::decode)
    val fragment: String? get() = text.substringAfter('#', "").ifEmpty { null }?.let(::decode)
    val queryParameterNames: Set<String> get() = pairs().mapTo(LinkedHashSet()) { it.first }

    fun getQueryParameter(key: String): String? = pairs().firstOrNull { it.first == key }?.second
    fun getQueryParameters(key: String): List<String> = pairs().filter { it.first == key }.map { it.second }
    private fun pairs() = encodedQuery?.split('&').orEmpty().filter { it.isNotEmpty() }
        .map { decode(it.substringBefore('=').replace('+', ' ')) to decode(it.substringAfter('=', "").replace('+', ' ')) }

    fun buildUpon() = Builder(text)
    override fun toString() = text
    override fun equals(other: Any?) = other is Uri && other.text == text
    override fun hashCode() = text.hashCode()

    class Builder internal constructor(private var text: String) {
        constructor() : this("")
        fun scheme(value: String) = apply { text = value + ":" + text.substringAfter(':') }
        fun authority(value: String) = apply { val rest = text.substringAfter(':'); text = text.substringBefore(':') + "://" + value + (if (rest.startsWith("//")) rest.drop(2).let { it.drop(it.indexOfAny(charArrayOf('/', '?', '#')).let { i -> if (i < 0) it.length else i }) } else rest) }
        fun path(value: String) = apply { insert { it.replace(Regex("^([^:]+://[^/]*).*"), "$1") + (if (value.startsWith("/")) "" else "/") + encode(value, "/") } }
        fun appendPath(segment: String) = apply { insert { it.trimEnd('/') + "/" + encode(segment) } }
        fun appendQueryParameter(key: String, value: String?) = apply {
            val hash = text.indexOf('#').let { if (it < 0) text.length else it }
            text = text.take(hash) + (if ('?' in text.take(hash)) "&" else "?") + encode(key) + "=" + encode(value) + text.drop(hash)
        }
        fun clearQuery() = apply { text = text.substringBefore('#').substringBefore('?') + text.substring(text.indexOf('#').let { if (it < 0) text.length else it }) }
        fun build() = Uri(text)
        private fun insert(change: (String) -> String) {
            val end = text.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) text.length else it }
            text = change(text.take(end)) + text.drop(end)
        }
    }

    companion object {
        val EMPTY = Uri("")
        fun parse(text: String) = Uri(text)
        fun fromFile(file: File) = Uri("file://" + encode(file.absolutePath, "/"))

        fun encode(text: String?, allow: String? = null): String = buildString {
            text.orEmpty().encodeToByteArray().forEach { b ->
                val c = b.toInt().and(0xff).toChar()
                if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_-!.~'()*" || allow?.contains(c) == true) append(c)
                else append('%').append(b.toUByte().toString(16).uppercase().padStart(2, '0'))
            }
        }

        fun decode(text: String): String {
            if ('%' !in text) return text
            val out = ArrayList<Byte>(); var i = 0; val bytes = text.encodeToByteArray()
            while (i < bytes.size) {
                val hex = if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) bytes.decodeToString(i + 1, i + 3).toIntOrNull(16) else null
                if (hex != null) { out += hex.toByte(); i += 3 } else out += bytes[i++]
            }
            return out.toByteArray().decodeToString()
        }
    }
}
