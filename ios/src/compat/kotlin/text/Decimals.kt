package kotlin.text

import java.math.BigDecimal

/** Null too for what would not fit: no amount of money is that long. */
fun String.toBigDecimalOrNull(): BigDecimal? {
    val match = Regex("([+-]?)(\\d{0,12})(?:\\.(\\d{0,4}))?").matchEntire(this) ?: return null
    val (sign, whole, part) = match.destructured
    val digits = (whole + part).ifEmpty { return null }.toLong()
    return BigDecimal(if (sign == "-") -digits else digits, part.length)
}
fun Int.toBigDecimal(): BigDecimal = BigDecimal(toLong(), 0)
