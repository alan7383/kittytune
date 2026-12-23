package java.text

import java.util.Date
import java.util.Locale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.dateWithTimeIntervalSince1970

class DateFormat private constructor(date: ULong, time: ULong) {
    private val now = NSDateFormatter().also { it.dateStyle = date; it.timeStyle = time }
    fun format(date: Date): String = now.stringFromDate(NSDate.dateWithTimeIntervalSince1970(date.time / 1000.0))
    companion object {
        const val FULL = 0; const val LONG = 1; const val MEDIUM = 2; const val SHORT = 3; const val DEFAULT = MEDIUM
        // Apple counts the other way: 1 is short, 4 is full.
        private fun style(v: Int) = (4 - v).toULong()
        fun getTimeInstance(style: Int = DEFAULT, locale: Locale? = null) = DateFormat(0u, style(style))
        fun getDateInstance(style: Int = DEFAULT, locale: Locale? = null) = DateFormat(style(style), 0u)
        fun getDateTimeInstance(date: Int = DEFAULT, time: Int = DEFAULT, locale: Locale? = null) = DateFormat(style(date), style(time))
    }
}
