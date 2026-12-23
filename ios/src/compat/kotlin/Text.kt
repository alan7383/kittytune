package kotlin.text

class Charset internal constructor(private val label: String) {
    fun name() = label
    override fun toString() = label
    companion object { fun forName(name: String): Charset = Charsets.named(name) }
}

object Charsets {
    val UTF_8 = Charset("UTF-8")
    val US_ASCII = Charset("US-ASCII")
    val ISO_8859_1 = Charset("ISO-8859-1")
    val UTF_16LE = Charset("UTF-16LE")
    val UTF_16BE = Charset("UTF-16BE")
    val UTF_16 = Charset("UTF-16")
    internal fun named(name: String) = listOf(UTF_8, US_ASCII, ISO_8859_1, UTF_16LE, UTF_16BE, UTF_16).firstOrNull { it.name().equals(name, true) } ?: Charset(name)
}

fun String(bytes: ByteArray, charset: Charset = Charsets.UTF_8): String = String(bytes, 0, bytes.size, charset)

fun String(bytes: ByteArray, offset: Int, length: Int, charset: Charset = Charsets.UTF_8): String {
    fun unit(i: Int, high: Int) = ((bytes[i + high].toInt() and 0xff shl 8) or (bytes[i + 1 - high].toInt() and 0xff)).toChar()
    return when (charset.name()) {
        "UTF-8" -> bytes.decodeToString(offset, offset + length)
        "US-ASCII", "ISO-8859-1" -> CharArray(length) { (bytes[offset + it].toInt() and 0xff).toChar() }.concatToString()
        "UTF-16LE" -> CharArray(length / 2) { unit(offset + it * 2, 1) }.concatToString()
        "UTF-16BE" -> CharArray(length / 2) { unit(offset + it * 2, 0) }.concatToString()
        "UTF-16" -> if (length >= 2 && bytes[offset] == 0xff.toByte() && bytes[offset + 1] == 0xfe.toByte()) String(bytes, offset + 2, length - 2, Charsets.UTF_16LE)
            else (if (length >= 2 && bytes[offset] == 0xfe.toByte()) 2 else 0).let { String(bytes, offset + it, length - it, Charsets.UTF_16BE) }
        else -> bytes.decodeToString(offset, offset + length)
    }
}

fun String.toByteArray(charset: Charset = Charsets.UTF_8): ByteArray = when (charset.name()) {
    "US-ASCII", "ISO-8859-1" -> ByteArray(length) { this[it].code.toByte() }
    "UTF-16LE" -> ByteArray(length * 2) { (this[it / 2].code shr (it % 2 * 8)).toByte() }
    "UTF-16BE" -> ByteArray(length * 2) { (this[it / 2].code shr ((1 - it % 2) * 8)).toByte() }
    else -> encodeToByteArray()
}
fun ByteArray.toString(charset: Charset): String = String(this, charset)

fun Char.titlecase(locale: java.util.Locale): String = titlecase()
fun Char.uppercase(locale: java.util.Locale): String = uppercase()
fun Char.lowercase(locale: java.util.Locale): String = lowercase()

class CodePoints internal constructor(private val text: CharSequence) {
    fun iterator() = object : java.util.PrimitiveIterator.OfInt {
        private var at = 0
        override fun hasNext() = at < text.length
        override fun next() = nextInt()
        override fun nextInt(): Int { val point = Character.codePointAt(text, at); at += Character.charCount(point); return point }
    }
    fun toArray(): IntArray = ArrayList<Int>().also { all -> iterator().forEach(all::add) }.toIntArray()
    fun filter(test: (Int) -> Boolean) = toArray().filter(test).let { kept -> CodePoints(buildString { kept.forEach { append(String(intArrayOf(it), 0, 1)) } }) }
    fun <T> mapToObj(change: (Int) -> T): List<T> = toArray().map(change)
    fun count(): Long = toArray().size.toLong()
    fun noneMatch(test: (Int) -> Boolean) = toArray().none(test)
    fun allMatch(test: (Int) -> Boolean) = toArray().all(test)
    fun anyMatch(test: (Int) -> Boolean) = toArray().any(test)
}
fun CharSequence.codePointAt(index: Int): Int = Character.codePointAt(this, index)
fun CharSequence.codePointBefore(index: Int): Int =
    if (index >= 2 && this[index - 1].isLowSurrogate() && this[index - 2].isHighSurrogate()) codePointAt(index - 2) else this[index - 1].code
fun CharSequence.codePoints() = CodePoints(this)
fun StringBuilder.appendCodePoint(point: Int): StringBuilder = append(Character.toChars(point).concatToString())

fun String(codePoints: IntArray, offset: Int, count: Int): String = buildString { for (i in offset until offset + count) append(Character.toChars(codePoints[i]).concatToString()) }
fun <T> List<T>.toArray(): List<T> = this
fun <K, V> Map<out K, V>.toSortedMap(by: Comparator<in K>): Map<K, V> = LinkedHashMap<K, V>().also { sorted -> entries.sortedWith { a, b -> by.compare(a.key, b.key) }.forEach { sorted[it.key] = it.value } }
