package java.text

import java.util.Locale
import platform.Foundation.NSCaseInsensitiveSearch
import platform.Foundation.NSDiacriticInsensitiveSearch
import platform.Foundation.NSLocale
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.compare

class Collator private constructor(private val locale: NSLocale) : Comparator<String> {
    var strength = TERTIARY
    override fun compare(a: String, b: String): Int {
        val options = when (strength) { PRIMARY -> NSCaseInsensitiveSearch or NSDiacriticInsensitiveSearch; SECONDARY -> NSCaseInsensitiveSearch; else -> 0u }
        // Read before the cast: after it, a.length would be NSString's, an unsigned long that is no Int.
        val whole = NSMakeRange(0u, a.length.toULong())
        @Suppress("CAST_NEVER_SUCCEEDS")
        return (a as NSString).compare(b, options, whole, locale).toInt()
    }
    companion object {
        const val PRIMARY = 0; const val SECONDARY = 1; const val TERTIARY = 2
        fun getInstance(locale: Locale = Locale.getDefault()) = Collator(NSLocale(locale.toLanguageTag()))
    }
}
