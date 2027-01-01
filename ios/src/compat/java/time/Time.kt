package java.time

import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.time.temporal.Temporal
import java.time.temporal.TemporalAdjuster
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant as KInstant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.number
import kotlinx.datetime.offsetAt
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSCalendar
import platform.Foundation.NSLocale

private fun <T> parsing(text: CharSequence, block: () -> T): T = try { block() } catch (e: IllegalArgumentException) { throw DateTimeParseException(e.message ?: "Unreadable date", text) }

open class DateTimeException(message: String?) : RuntimeException(message)

class Duration private constructor(private val millis: Long) : Comparable<Duration> {
    fun toMillis() = millis
    val seconds: Long get() = millis.floorDiv(1000)
    fun toMinutes() = millis / 60_000
    fun toHours() = millis / 3_600_000
    fun toDays() = millis / 86_400_000
    override fun compareTo(other: Duration) = millis.compareTo(other.millis)
    override fun equals(other: Any?) = other is Duration && other.millis == millis
    override fun hashCode() = millis.hashCode()
    companion object {
        fun ofMillis(n: Long) = Duration(n)
        fun ofSeconds(n: Long) = Duration(n * 1000)
        fun ofMinutes(n: Long) = Duration(n * 60_000)
        fun ofHours(n: Long) = Duration(n * 3_600_000)
        fun ofDays(n: Long) = Duration(n * 86_400_000)
        fun between(a: Instant, b: Instant) = Duration(b.toEpochMilli() - a.toEpochMilli())
    }
}

open class ZoneId internal constructor(internal val zone: TimeZone) {
    val id: String get() = zone.id
    override fun equals(other: Any?) = other is ZoneId && other.zone == zone
    override fun hashCode() = zone.hashCode()
    override fun toString() = id
    companion object {
        fun systemDefault() = ZoneId(TimeZone.currentSystemDefault())
        fun of(id: String) = ZoneId(TimeZone.of(id))
    }
}

class ZoneOffset internal constructor(val totalSeconds: Int) : ZoneId(kotlinx.datetime.UtcOffset(seconds = totalSeconds).let { kotlinx.datetime.FixedOffsetTimeZone(it) }) {
    companion object { val UTC = ZoneOffset(0); fun ofHours(h: Int) = ZoneOffset(h * 3600); fun ofTotalSeconds(s: Int) = ZoneOffset(s) }
}

class Instant internal constructor(internal val at: KInstant) : Comparable<Instant>, Temporal {
    fun toEpochMilli(): Long = at.toEpochMilliseconds()
    fun truncatedTo(unit: java.time.temporal.ChronoUnit): Instant = unit.millis.let { ofEpochMilli(toEpochMilli().floorDiv(it) * it) }
    val epochSecond: Long get() = at.epochSeconds
    fun atZone(zone: ZoneId) = ZonedDateTime(at, zone)
    fun atOffset(offset: ZoneOffset) = OffsetDateTime(at, offset)
    fun plusMillis(n: Long) = ofEpochMilli(toEpochMilli() + n)
    fun plusSeconds(n: Long) = plusMillis(n * 1000)
    fun minusMillis(n: Long) = plusMillis(-n)
    fun minusSeconds(n: Long) = plusMillis(-n * 1000)
    fun isBefore(other: Instant) = this < other
    fun isAfter(other: Instant) = this > other
    override fun compareTo(other: Instant) = at.compareTo(other.at)
    override fun equals(other: Any?) = other is Instant && other.at == at
    override fun hashCode() = at.hashCode()
    override fun toString() = at.toString()
    companion object {
        val EPOCH = ofEpochMilli(0)
        fun now() = Instant(Clock.System.now())
        fun ofEpochMilli(ms: Long) = Instant(KInstant.fromEpochMilliseconds(ms))
        fun ofEpochSecond(s: Long) = Instant(KInstant.fromEpochSeconds(s))
        fun parse(text: CharSequence) = parsing(text) { Instant(KInstant.parse(text)) }
    }
}

class ZonedDateTime internal constructor(private val at: KInstant, val zone: ZoneId) : Temporal {
    fun toInstant() = Instant(at)
    fun toLocalDateTime() = LocalDateTime(at.toLocalDateTime(zone.zone))
    fun toLocalDate() = toLocalDateTime().toLocalDate()
    fun toLocalTime() = toLocalDateTime().toLocalTime()
    fun toEpochSecond() = at.epochSeconds
    val year get() = toLocalDate().year
    val monthValue get() = toLocalDate().monthValue
    val month get() = toLocalDate().month
    val dayOfMonth get() = toLocalDate().dayOfMonth
    val dayOfYear get() = toLocalDate().dayOfYear
    val dayOfWeek get() = toLocalDate().dayOfWeek
    val hour get() = toLocalTime().hour
    val minute get() = toLocalTime().minute
    private fun at(h: Int = hour, m: Int = minute, s: Int = toLocalTime().second, n: Int = toLocalTime().nano) = LocalDateTime(kotlinx.datetime.LocalDateTime(toLocalDate().value, kotlinx.datetime.LocalTime(h, m, s, n))).atZone(zone)
    fun withHour(value: Int) = at(h = value)
    fun withMinute(value: Int) = at(m = value)
    fun withSecond(value: Int) = at(s = value)
    fun withNano(value: Int) = at(n = value)
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun toString() = toLocalDateTime().toString() + zone.zone.offsetAt(at)
    companion object { fun now(zone: ZoneId = ZoneId.systemDefault()) = Instant.now().atZone(zone) }
}

class OffsetDateTime internal constructor(private val at: KInstant, val offset: ZoneOffset) : Temporal {
    fun toInstant() = Instant(at)
    fun toEpochSecond() = at.epochSeconds
    fun atZoneSameInstant(zone: ZoneId) = ZonedDateTime(at, zone)
    fun toLocalDate() = atZoneSameInstant(offset).toLocalDate()
    fun toLocalDateTime() = atZoneSameInstant(offset).toLocalDateTime()
    val year get() = toLocalDate().year
    fun format(f: DateTimeFormatter) = f.format(this)
    companion object {
        fun parse(text: CharSequence) = parsing(text) {
            val offset = Regex("([+-])(\\d{2}):?(\\d{2})?$").find(text.substring(minOf(10, text.length)))?.let { m ->
                (m.groupValues[2].toInt() * 3600 + (m.groupValues[3].toIntOrNull() ?: 0) * 60) * if (m.groupValues[1] == "-") -1 else 1
            } ?: 0
            OffsetDateTime(KInstant.parse(text), ZoneOffset(offset))
        }
        fun parse(text: CharSequence, f: DateTimeFormatter) = OffsetDateTime(f.instant(text), ZoneOffset.UTC)
    }
}

class LocalDateTime internal constructor(internal val value: kotlinx.datetime.LocalDateTime) : Comparable<LocalDateTime>, Temporal {
    fun toLocalDate() = LocalDate(value.date)
    fun toLocalTime() = LocalTime(value.time)
    fun atZone(zone: ZoneId) = ZonedDateTime(value.toInstant(zone.zone), zone)
    fun toInstant(offset: ZoneOffset) = Instant(value.toInstant(offset.zone))
    val year get() = value.year
    val monthValue get() = value.month.number
    val dayOfMonth get() = value.day
    val dayOfYear get() = value.date.dayOfYear
    val hour get() = value.hour
    val minute get() = value.minute
    val second get() = value.second
    fun format(f: DateTimeFormatter) = f.format(this)
    fun isBefore(other: LocalDateTime) = this < other
    fun isAfter(other: LocalDateTime) = this > other
    override fun compareTo(other: LocalDateTime) = value.compareTo(other.value)
    override fun equals(other: Any?) = other is LocalDateTime && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = value.toString()
    companion object {
        fun now() = Instant.now().atZone(ZoneId.systemDefault()).toLocalDateTime()
        fun parse(text: CharSequence) = parsing(text) { LocalDateTime(kotlinx.datetime.LocalDateTime.parse(text)) }
        fun parse(text: CharSequence, f: DateTimeFormatter) = Instant(f.instant(text)).atZone(ZoneOffset.UTC).toLocalDateTime()
        fun of(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int = 0) = LocalDateTime(kotlinx.datetime.LocalDateTime(y, m, d, h, min, s))
    }
}

class LocalTime internal constructor(internal val value: kotlinx.datetime.LocalTime) : Comparable<LocalTime> {
    val hour get() = value.hour
    val minute get() = value.minute
    val second get() = value.second
    val nano get() = value.nanosecond
    fun format(f: DateTimeFormatter) = f.format(LocalDate.now().atTime(this))
    fun atDate(date: LocalDate) = date.atTime(this)
    fun toSecondOfDay() = value.toSecondOfDay()
    fun isBefore(other: LocalTime) = this < other
    fun isAfter(other: LocalTime) = this > other
    override fun compareTo(other: LocalTime) = value.compareTo(other.value)
    override fun equals(other: Any?) = other is LocalTime && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = value.toString()
    companion object {
        val MIDNIGHT = of(0, 0)
        fun now() = LocalDateTime.now().toLocalTime()
        fun of(h: Int, m: Int, s: Int = 0) = LocalTime(kotlinx.datetime.LocalTime(h, m, s))
        fun parse(text: CharSequence) = parsing(text) { LocalTime(kotlinx.datetime.LocalTime.parse(text)) }
    }
}

class LocalDate internal constructor(internal val value: kotlinx.datetime.LocalDate) : Comparable<LocalDate>, Temporal {
    val year get() = value.year
    val monthValue get() = value.month.number
    val month get() = Month.of(monthValue)
    val dayOfMonth get() = value.day
    val dayOfYear get() = value.dayOfYear
    val dayOfWeek get() = DayOfWeek.of(value.dayOfWeek.isoDayNumber)
    fun lengthOfMonth() = YearMonth.from(this).lengthOfMonth()
    fun atTime(time: LocalTime) = LocalDateTime(kotlinx.datetime.LocalDateTime(value, time.value))
    fun lengthOfYear() = if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 366 else 365
    fun toEpochDay(): Long = value.toEpochDays().toLong()
    fun plusDays(n: Long) = LocalDate(value.plus(n, DateTimeUnit.DAY))
    fun plusWeeks(n: Long) = plusDays(n * 7)
    fun plusMonths(n: Long) = LocalDate(value.plus(n, DateTimeUnit.MONTH))
    fun plusYears(n: Long) = plusMonths(n * 12)
    fun minusDays(n: Long) = plusDays(-n)
    fun minusWeeks(n: Long) = plusDays(-n * 7)
    fun minusMonths(n: Long) = plusMonths(-n)
    fun minusYears(n: Long) = plusMonths(-n * 12)
    fun withDayOfMonth(d: Int) = of(year, monthValue, d)
    fun withDayOfYear(d: Int) = of(year, 1, 1).plusDays(d - 1L)
    fun with(adjuster: TemporalAdjuster) = adjuster.adjust(this)
    fun get(field: java.time.temporal.WeekFields.WeekOfYear): Int = field.fields.week(this)
    fun atStartOfDay(zone: ZoneId) = ZonedDateTime(value.atStartOfDayIn(zone.zone), zone)
    fun atStartOfDay() = LocalDateTime.of(year, monthValue, dayOfMonth, 0, 0)
    fun atTime(h: Int, m: Int) = LocalDateTime.of(year, monthValue, dayOfMonth, h, m)
    fun isBefore(other: LocalDate) = this < other
    fun isAfter(other: LocalDate) = this > other
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDate) = value.compareTo(other.value)
    override fun equals(other: Any?) = other is LocalDate && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = value.toString()
    companion object {
        // Far enough for "everything", and still valid as an instant.
        val MIN = of(-99_999, 1, 1)
        val MAX = of(99_999, 12, 31)
        fun now(zone: ZoneId = ZoneId.systemDefault()) = Instant.now().atZone(zone).toLocalDate()
        fun of(y: Int, m: Int, d: Int) = LocalDate(kotlinx.datetime.LocalDate(y, m, d))
        fun ofEpochDay(day: Long) = LocalDate(kotlinx.datetime.LocalDate.fromEpochDays(day.toInt()))
        fun ofYearDay(y: Int, d: Int) = of(y, 1, 1).plusDays(d - 1L)
        fun parse(text: CharSequence) = parsing(text) { LocalDate(kotlinx.datetime.LocalDate.parse(text)) }
        fun parse(text: CharSequence, f: DateTimeFormatter) = Instant(f.instant(text)).atZone(ZoneOffset.UTC).toLocalDate()
        internal fun months(a: LocalDate, b: LocalDate) = a.value.monthsUntil(b.value).toLong()
        internal fun days(a: LocalDate, b: LocalDate) = a.value.daysUntil(b.value).toLong()
    }
}

data class YearMonth(val year: Int, val monthValue: Int) : Comparable<YearMonth>, Temporal {
    val month get() = Month.of(monthValue)
    fun atDay(d: Int) = LocalDate.of(year, monthValue, d)
    fun lengthOfMonth() = LocalDate.days(atDay(1), atDay(1).plusMonths(1)).toInt()
    fun atEndOfMonth() = atDay(lengthOfMonth())
    fun plusMonths(n: Long) = from(atDay(1).plusMonths(n))
    fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = plusMonths(n * 12)
    fun minusYears(n: Long) = plusMonths(-n * 12)
    fun isBefore(other: YearMonth) = this < other
    fun isAfter(other: YearMonth) = this > other
    fun format(f: DateTimeFormatter) = f.format(atDay(1))
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.monthValue })
    override fun toString() = "${year.toString().padStart(4, '0')}-${monthValue.toString().padStart(2, '0')}"
    companion object {
        fun of(y: Int, m: Int) = YearMonth(y, m)
        fun now() = from(LocalDate.now())
        fun from(d: LocalDate) = YearMonth(d.year, d.monthValue)
        fun from(d: ZonedDateTime) = from(d.toLocalDate())
        fun parse(text: CharSequence) = parsing(text) { from(LocalDate.parse("$text-01")) }
    }
}

private fun symbols(locale: Locale) = NSCalendar.currentCalendar.also { it.locale = NSLocale(locale.toLanguageTag()) }

enum class Month {
    JANUARY, FEBRUARY, MARCH, APRIL, MAY, JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER, NOVEMBER, DECEMBER;
    val value get() = ordinal + 1
    fun getDisplayName(style: TextStyle, locale: Locale): String = symbols(locale).run {
        when (style) {
            TextStyle.FULL -> monthSymbols; TextStyle.FULL_STANDALONE -> standaloneMonthSymbols
            TextStyle.SHORT -> shortMonthSymbols; TextStyle.SHORT_STANDALONE -> shortStandaloneMonthSymbols
            else -> veryShortStandaloneMonthSymbols
        }[ordinal] as String
    }
    companion object { fun of(n: Int) = entries[n - 1] }
}

enum class DayOfWeek {
    MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;
    val value get() = ordinal + 1
    fun plus(n: Long) = entries[(ordinal + n).mod(7)]
    fun minus(n: Long) = plus(-n)
    // Apple's week starts on Sunday.
    fun getDisplayName(style: TextStyle, locale: Locale): String = symbols(locale).run {
        when (style) {
            TextStyle.FULL -> weekdaySymbols; TextStyle.FULL_STANDALONE -> standaloneWeekdaySymbols
            TextStyle.SHORT -> shortWeekdaySymbols; TextStyle.SHORT_STANDALONE -> shortStandaloneWeekdaySymbols
            else -> veryShortStandaloneWeekdaySymbols
        }[(ordinal + 1) % 7] as String
    }
    companion object { fun of(n: Int) = entries[n - 1] }
}
