package java.text

import java.util.Locale
import kotlinx.cinterop.useContents
import platform.CoreFoundation.CFRangeMake
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringTokenizerAdvanceToNextToken
import platform.CoreFoundation.CFStringTokenizerCreate
import platform.CoreFoundation.CFStringTokenizerGetCurrentTokenRange
import platform.CoreFoundation.kCFStringTokenizerTokenNone
import platform.CoreFoundation.kCFStringTokenizerUnitLineBreak
import platform.CoreFoundation.kCFStringTokenizerUnitWordBoundary
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSString
import platform.Foundation.rangeOfComposedCharacterSequenceAtIndex

/** Text boundaries as the system finds them. */
class BreakIterator private constructor(private val kind: Int) {
    private var bounds = intArrayOf(0)
    private var at = 0

    fun setText(text: String) {
        val found = arrayListOf(0)
        if (text.isNotEmpty()) {
            if (kind == CHARACTER) {
                // Read before the cast: after it, text.length would be NSString's, an unsigned long that is no Int.
                val size = text.length
                @Suppress("CAST_NEVER_SUCCEEDS") val ns = text as NSString
                var i = 0
                while (i < size) { val end: Long = ns.rangeOfComposedCharacterSequenceAtIndex(i.toULong()).useContents { location.toLong() + length.toLong() }; i = end.toInt(); found += i }
            } else {
                @Suppress("UNCHECKED_CAST") val cf = CFBridgingRetain(text) as platform.CoreFoundation.CFStringRef?
                val tokens = CFStringTokenizerCreate(null, cf, CFRangeMake(0, text.length.toLong()), if (kind == LINE) kCFStringTokenizerUnitLineBreak else kCFStringTokenizerUnitWordBoundary, null)
                while (CFStringTokenizerAdvanceToNextToken(tokens) != kCFStringTokenizerTokenNone) {
                    CFStringTokenizerGetCurrentTokenRange(tokens).useContents { for (b in listOf(location, location + length)) if (b.toInt() > found.last()) found += b.toInt() }
                }
                if (found.last() != text.length) found += text.length
                CFRelease(tokens); CFRelease(cf)
            }
        }
        bounds = found.toIntArray(); at = 0
    }

    fun first(): Int { at = 0; return bounds[0] }
    fun last(): Int { at = bounds.lastIndex; return bounds[at] }
    fun next(): Int = if (at < bounds.lastIndex) bounds[++at] else DONE
    fun previous(): Int = if (at > 0) bounds[--at] else DONE
    fun current(): Int = bounds[at]

    companion object {
        const val DONE = -1
        private const val CHARACTER = 0
        private const val WORD = 1
        private const val LINE = 2
        fun getCharacterInstance(locale: Locale = Locale.ROOT) = BreakIterator(CHARACTER)
        fun getWordInstance(locale: Locale = Locale.ROOT) = BreakIterator(WORD)
        fun getLineInstance(locale: Locale = Locale.ROOT) = BreakIterator(LINE)
    }
}
