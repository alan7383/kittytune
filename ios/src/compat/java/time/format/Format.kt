package java.time.format

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.Temporal
import java.util.Locale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.timeZoneWithName

class DateTimeParseException(message: String, val parsedString: CharSequence) : java.time.DateTimeException(message)
enum class TextStyle { FULL, FULL_STANDALONE, SHORT, SHORT_STANDALONE, NARROW, NARROW_STANDALONE }
enum class FormatStyle { FULL, LONG, MEDIUM, SHORT }

internal fun nativeZone(zone: ZoneId): NSTimeZone =
    if (zone is ZoneOffset) NSTimeZone.timeZoneForSecondsFromGMT(zone.totalSeconds.toLong()) else NSTimeZone.timeZoneWithName(zone.id) ?: NSTimeZone.timeZoneForSecondsFromGMT(0)

/** Java's and Apple's date patterns are the same ones, so NSDateFormatter does the work. */
class DateTimeFormatter private constructor(private val pattern: String?, private val style: FormatStyle?, private val locale: Locale, private val zone: ZoneId?, private val offset: Boolean = false, private val hours: Boolean = false) {
    fun withLocale(locale: Locale) = DateTimeFormatter(pattern, style, locale, zone, offset, hours)
    fun withZone(zone: ZoneId) = DateTimeFormatter(pattern, style, locale, zone, offset, hours)

    private fun native(zone: ZoneId) = NSDateFormatter().also { f ->
        f.locale = NSLocale(if (locale == Locale.ROOT || locale == Locale.US) "en_US_POSIX" else locale.toLanguageTag())
        f.timeZone = nativeZone(zone)
        if (pattern != null) f.dateFormat = pattern else {
            f.timeStyle = NSDateFormatterNoStyle; f.dateStyle = NSDateFormatterNoStyle
            val native = when (style!!) { FormatStyle.FULL -> NSDateFormatterFullStyle; FormatStyle.LONG -> NSDateFormatterLongStyle; FormatStyle.MEDIUM -> NSDateFormatterMediumStyle; FormatStyle.SHORT -> NSDateFormatterShortStyle }
            if (hours) f.timeStyle = native else f.dateStyle = native
        }
    }

    fun format(t: Temporal): String {
        val (at, own) = when (t) {
            is Instant -> t to (zone ?: throw java.time.DateTimeException("No zone to write $t"))
            is ZonedDateTime -> t.toInstant() to t.zone
            is OffsetDateTime -> t.toInstant() to t.offset
            is LocalDateTime -> t.toInstant(ZoneOffset.UTC) to ZoneOffset.UTC
            is LocalDate -> t.atStartOfDay().toInstant(ZoneOffset.UTC) to ZoneOffset.UTC
            else -> throw java.time.DateTimeException("Cannot write $t")
        }
        if (pattern == null && style == null) return t.toString()
        return native(if (t is LocalDate || t is LocalDateTime) ZoneOffset.UTC else zone ?: own).stringFromDate(NSDate.dateWithTimeIntervalSince1970(at.toEpochMilli() / 1000.0))
    }

    fun parseInstant(text: CharSequence) = Instant(instant(text))
    internal fun instant(text: CharSequence): kotlin.time.Instant {
        if (pattern == null) return kotlin.time.Instant.parse(text)
        if (offset) Regex(" ([+-])(\\d{2}):?(\\d{2})$").find(text)?.let { m ->
            val (sign, h, min) = m.destructured
            val minutes = (h.toInt() * 60 + min.toInt()) * if (sign == "-") -1 else 1
            return instant(text.substring(0, m.range.first)) - kotlin.time.Duration.parse("${minutes}m")
        }
        val date = native(zone ?: ZoneOffset.UTC).dateFromString(text.toString()) ?: throw DateTimeParseException("Text '$text' does not follow $pattern", text)
        return kotlin.time.Instant.fromEpochMilliseconds(kotlin.math.round(date.timeIntervalSince1970 * 1000).toLong())
    }

    companion object {
        internal fun withOptionalOffset(pattern: String, locale: Locale) = DateTimeFormatter(pattern, null, locale, null, true)
        fun ofPattern(pattern: String, locale: Locale = Locale.getDefault()) = DateTimeFormatter(pattern, null, locale, null)
        fun ofLocalizedDate(style: FormatStyle) = DateTimeFormatter(null, style, Locale.getDefault(), null)
        fun ofLocalizedTime(style: FormatStyle) = DateTimeFormatter(null, style, Locale.getDefault(), null, hours = true)
        val ISO_LOCAL_DATE = ofPattern("yyyy-MM-dd", Locale.ROOT)
        val ISO_INSTANT = DateTimeFormatter(null, null, Locale.ROOT, ZoneOffset.UTC)
        val ISO_OFFSET_DATE_TIME = ISO_INSTANT
    }
}

/** Only what the shared code builds: a pattern, then an optional " +0000" that means UTC when absent. */
class DateTimeFormatterBuilder {
    private var pattern = ""
    fun parseCaseInsensitive() = this
    fun appendPattern(text: String) = apply { pattern += text }
    fun appendLiteral(c: Char) = this
    fun appendOffset(shape: String, none: String) = this
    fun optionalStart() = this
    fun optionalEnd() = this
    fun parseDefaulting(field: java.time.temporal.ChronoField, value: Long) = this
    fun toFormatter(locale: Locale) = DateTimeFormatter.withOptionalOffset(pattern, locale)
}
