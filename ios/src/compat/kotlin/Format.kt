package kotlin.text

import java.util.Locale
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.numberWithDouble

private val specifier = Regex("""%(?:(\d+)\$)?([-#+ 0,(]*)(\d+)?(?:\.(\d+))?([a-zA-Z%])""")

/** java.util.Formatter's %s %d %f %x %c %b %%, with flags, width, precision and argument index. */
fun String.format(locale: Locale?, vararg args: Any?): String {
    var next = 0
    return specifier.replace(this) { m ->
        val (index, flags, width, precision, type) = m.destructured
        if (type == "%") return@replace "%"
        if (type == "n") return@replace "\n"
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

fun String.format(vararg args: Any?): String = format(Locale.getDefault(), *args)
fun String.Companion.format(format: String, vararg args: Any?): String = format.format(*args)
fun String.Companion.format(locale: Locale?, format: String, vararg args: Any?): String = format.format(locale, *args)
fun String.lowercase(locale: Locale): String = lowercase()
fun String.uppercase(locale: Locale): String = uppercase()

private fun formatter(locale: Locale?, digits: Int, grouping: Boolean) = NSNumberFormatter().apply {
    this.locale = NSLocale(if (locale == null || locale == Locale.ROOT) "en_US_POSIX" else locale.toLanguageTag())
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
