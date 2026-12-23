package android.text.format

import android.content.Context
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleFile
import platform.Foundation.NSDate
import platform.Foundation.NSRelativeDateTimeFormatter
import platform.Foundation.dateWithTimeIntervalSince1970

object Formatter {
    fun formatFileSize(context: Context?, bytes: Long): String = NSByteCountFormatter.stringFromByteCount(bytes, NSByteCountFormatterCountStyleFile)
    fun formatShortFileSize(context: Context?, bytes: Long) = formatFileSize(context, bytes)
}
object DateUtils {
    const val SECOND_IN_MILLIS = 1000L; const val MINUTE_IN_MILLIS = 60_000L; const val HOUR_IN_MILLIS = 3_600_000L; const val DAY_IN_MILLIS = 86_400_000L
    fun getRelativeTimeSpanString(time: Long, now: Long, smallest: Long): CharSequence = NSRelativeDateTimeFormatter().localizedStringForDate(
        NSDate.dateWithTimeIntervalSince1970((now - (now - time) / smallest * smallest) / 1000.0), relativeToDate = NSDate.dateWithTimeIntervalSince1970(now / 1000.0))
}
