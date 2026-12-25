package kotlin.text

import java.util.Locale
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.numberWithDouble

/** java.util.Formatter's %s %d %f %x %c %b %%, with flags, width, precision and argument index. */
fun String.format(locale: Locale?, vararg args: Any?): String {
    var next = 0
    return fill(this) { index, flags, width, precision, type ->
        if (type == "%") return@fill "%"
        if (type == "n") return@fill "\n"
        val arg = args[if (index.isEmpty()) next++ else index.toInt() - 1]
        val number = (arg as? Number)?.toDouble()
        var text = when (type.lowercase()) {
            "d" -> (arg as Number?)?.toLong()?.toString()?.let { if (',' in flags) group(it, locale) else it } ?: "null"
            "f" -> decimal(number ?: 0.0, precision.ifEmpty { "6" }.toInt(), ',' in flags, locale)
            "x" -> when (arg) {
                is Byte -> arg.toUByte().toString(16)
                is Int -> arg.toUInt().toString(16)
                is Long -> arg.toULong().toString(16)
                else -> arg.toString()
            }
            else -> arg.toString().let { if (precision.isEmpty()) it else it.take(precision.toInt()) }
        }
        if ('+' in flags && number != null && number >= 0) text = "+$text"
        if (type[0].isUpperCase()) text = text.uppercase()
        val size = width.toIntOrNull() ?: 0
        when {
            '-' in flags -> text.padEnd(size)
            '0' in flags && (text.startsWith("-") || text.startsWith("+")) -> text.take(1) + text.drop(1).padStart(size - 1, '0')
            '0' in flags -> text.padStart(size, '0')
            else -> text.padStart(size)
        }
    }
}

private fun String.afterDigits(from: Int): Int { var i = from; while (i < length && this[i] in '0'..'9') i++; return i }

/** Puts [value]'s answer in place of each %[index$][flags][width][.precision]type. Read by hand: times on screen are written many times a second. */
private inline fun fill(text: String, value: (index: String, flags: String, width: String, precision: String, type: String) -> String): String {
    val out = StringBuilder(text.length + 16); var at = 0
    while (at < text.length) {
        val start = text.indexOf('%', at); if (start < 0) break
        out.append(text, at, start)
        var i = start + 1; var index = ""
        text.afterDigits(i).let { if (it > i && it < text.length && text[it] == '$') { index = text.substring(i, it); i = it + 1 } }
        val flags = i; while (i < text.length && text[i] in "-#+ 0,(") i++
        val width = i; i = text.afterDigits(i)
        val dot = i; if (i < text.length && text[i] == '.') text.afterDigits(i + 1).let { if (it > i + 1) i = it }
        val type = text.getOrNull(i)
        // Anything else stays as it is written.
        if (type == null || !(type in 'a'..'z' || type in 'A'..'Z' || type == '%')) { out.append('%'); at = start + 1; continue }
        out.append(value(index, text.substring(flags, width), text.substring(width, dot), if (i > dot) text.substring(dot + 1, i) else "", type.toString()))
        at = i + 1
    }
    return out.append(text, at, text.length).toString()
}

fun String.format(vararg args: Any?): String = format(Locale.getDefault(), *args)
fun String.Companion.format(format: String, vararg args: Any?): String = format.format(*args)
fun String.Companion.format(locale: Locale?, format: String, vararg args: Any?): String = format.format(locale, *args)
fun String.lowercase(locale: Locale): String = lowercase()
fun String.uppercase(locale: Locale): String = uppercase()

private val formatters = HashMap<String, NSNumberFormatter>()

/** Making one takes far longer than using it, and none is changed once made. */
private fun formatter(locale: Locale?, digits: Int, grouping: Boolean): NSNumberFormatter {
    val language = if (locale == null || locale == Locale.ROOT) "en_US_POSIX" else locale.toLanguageTag()
    return synchronized(formatters) { formatters.getOrPut("$language $digits $grouping") { newFormatter(language, digits, grouping) } }
}

private fun newFormatter(language: String, digits: Int, grouping: Boolean) = NSNumberFormatter().apply {
    this.locale = NSLocale(language)
    minimumIntegerDigits = 1u
    minimumFractionDigits = digits.toULong()
    maximumFractionDigits = digits.toULong()
    usesGroupingSeparator = grouping
    if (grouping) groupingSize = 3u
    roundingMode = platform.Foundation.NSNumberFormatterRoundHalfUp
}

private fun decimal(value: Double, digits: Int, grouping: Boolean, locale: Locale?): String =
    formatter(locale, digits, grouping).stringFromNumber(NSNumber.numberWithDouble(value)) ?: value.toString()

private fun group(value: String, locale: Locale?): String = decimal(value.toDouble(), 0, true, locale)
