package java.util.regex

class PatternSyntaxException(message: String?) : IllegalArgumentException(message)

class Pattern private constructor(val regex: Regex) {
    fun matcher(text: CharSequence) = Matcher(regex, text)
    fun pattern() = regex.pattern
    companion object {
        const val CASE_INSENSITIVE = 2
        const val MULTILINE = 8
        const val DOTALL = 32
        fun compile(pattern: String, flags: Int = 0) = Pattern(Regex(pattern, setOfNotNull(
            RegexOption.IGNORE_CASE.takeIf { flags and CASE_INSENSITIVE != 0 },
            RegexOption.MULTILINE.takeIf { flags and MULTILINE != 0 },
            RegexOption.DOT_MATCHES_ALL.takeIf { flags and DOTALL != 0 },
        )))
        fun quote(text: String) = Regex.escape(text)
    }
}

class Matcher internal constructor(private val regex: Regex, private val text: CharSequence) {
    private var match: MatchResult? = null
    private var next = 0
    private val current get() = match ?: throw IllegalStateException("No match found")
    fun find(): Boolean {
        if (next > text.length) return false
        match = regex.find(text, next)
        match?.let { next = if (it.range.isEmpty()) it.range.first + 1 else it.range.last + 1 }
        return match != null
    }
    fun matches(): Boolean { match = regex.matchEntire(text); return match != null }
    fun group(): String = current.value
    fun group(index: Int): String? = current.groups[index]?.value
    fun group(name: String): String? = current.groups[name]?.value
    fun groupCount(): Int = current.groupValues.size - 1
    fun start() = current.range.first
    fun end() = current.range.last + 1
    fun start(index: Int) = current.groups[index]?.range?.first ?: -1
    fun end(index: Int) = current.groups[index]?.range?.let { it.last + 1 } ?: -1
}
