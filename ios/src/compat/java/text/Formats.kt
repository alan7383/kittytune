package java.text

import java.time.format.nativeZone
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.numberWithDouble
import platform.Foundation.numberWithLongLong
import platform.Foundation.timeIntervalSince1970

class ParseException(message: String, val errorOffset: Int) : Exception(message)

class SimpleDateFormat(private val pattern: String, private val locale: Locale = Locale.getDefault()) {
    var timeZone: TimeZone = TimeZone.getDefault()
    var isLenient = true
    private fun native() = NSDateFormatter().also {
        it.locale = NSLocale(if (locale == Locale.US || locale == Locale.ROOT) "en_US_POSIX" else locale.toLanguageTag())
        it.timeZone = nativeZone(timeZone.zone)
        it.dateFormat = pattern
        it.lenient = false
    }
    fun format(date: Date): String = native().stringFromDate(NSDate.dateWithTimeIntervalSince1970(date.time / 1000.0))
    fun format(time: Long): String = format(Date(time))
    fun parse(text: String): Date? = native().dateFromString(text)?.let { Date(kotlin.math.round(it.timeIntervalSince1970 * 1000).toLong()) }
        ?: throw ParseException("Unparseable date: \"$text\"", 0)
}

class NumberFormat private constructor(locale: Locale, digits: Int) {
    private val native = NSNumberFormatter().also {
        it.locale = NSLocale(locale.toLanguageTag()); it.numberStyle = NSNumberFormatterDecimalStyle; it.maximumFractionDigits = digits.toULong()
    }
    var maximumFractionDigits: Int
        get() = native.maximumFractionDigits.toInt()
        set(value) { native.maximumFractionDigits = value.toULong() }
    var minimumFractionDigits: Int
        get() = native.minimumFractionDigits.toInt()
        set(value) { native.minimumFractionDigits = value.toULong() }
    var isGroupingUsed: Boolean
        get() = native.usesGroupingSeparator
        set(value) { native.usesGroupingSeparator = value }
    var currency: java.util.Currency
        get() = java.util.Currency.getInstance(native.currencyCode)
        set(value) { native.currencyCode = value.currencyCode }
    fun format(n: Long): String = native.stringFromNumber(NSNumber.numberWithLongLong(n)) ?: n.toString()
    fun format(n: Int): String = format(n.toLong())
    fun format(n: Double): String = native.stringFromNumber(NSNumber.numberWithDouble(n)) ?: n.toString()
    companion object {
        fun getNumberInstance(locale: Locale = Locale.getDefault()) = NumberFormat(locale, 3)
        fun getInstance(locale: Locale = Locale.getDefault()) = NumberFormat(locale, 3)
        fun getCurrencyInstance(locale: Locale = Locale.getDefault()) = NumberFormat(locale, 2).also { it.native.numberStyle = NSNumberFormatterCurrencyStyle }
        fun getIntegerInstance(locale: Locale = Locale.getDefault()) = NumberFormat(locale, 0)
    }
}
