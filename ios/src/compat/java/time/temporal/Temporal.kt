package java.time.temporal

import java.time.DayOfWeek
import java.time.LocalDate

interface Temporal
fun interface TemporalAdjuster { fun adjust(date: LocalDate): LocalDate }

object TemporalAdjusters {
    fun previousOrSame(day: DayOfWeek) = TemporalAdjuster { it.minusDays((it.dayOfWeek.ordinal - day.ordinal).mod(7).toLong()) }
    fun nextOrSame(day: DayOfWeek) = TemporalAdjuster { it.plusDays((day.ordinal - it.dayOfWeek.ordinal).mod(7).toLong()) }
    fun firstDayOfMonth() = TemporalAdjuster { it.withDayOfMonth(1) }
    fun lastDayOfMonth() = TemporalAdjuster { it.withDayOfMonth(it.lengthOfMonth()) }
}

enum class ChronoUnit(internal val millis: Long = 0) {
    SECONDS(1_000), MINUTES(60_000), HOURS(3_600_000), DAYS(86_400_000), WEEKS, MONTHS, YEARS;
    fun between(a: LocalDate, b: LocalDate): Long = when (this) {
        DAYS -> LocalDate.days(a, b); WEEKS -> LocalDate.days(a, b) / 7; MONTHS -> LocalDate.months(a, b); YEARS -> LocalDate.months(a, b) / 12; else -> LocalDate.days(a, b) * (DAYS.millis / millis)
    }
}

enum class ChronoField { OFFSET_SECONDS }

class WeekFields private constructor(val firstDayOfWeek: DayOfWeek, private val minimalDays: Int) {
    class WeekOfYear internal constructor(internal val fields: WeekFields)
    fun weekOfWeekBasedYear() = WeekOfYear(this)

    internal fun week(date: LocalDate): Int {
        fun start(year: Int) = LocalDate.of(year, 1, minimalDays).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val year = when { date < start(date.year) -> date.year - 1; date >= start(date.year + 1) -> date.year + 1; else -> date.year }
        return (LocalDate.days(start(year), date) / 7 + 1).toInt()
    }

    companion object {
        val ISO = WeekFields(DayOfWeek.MONDAY, 4)
        fun of(locale: java.util.Locale): WeekFields = platform.Foundation.NSCalendar(platform.Foundation.NSCalendarIdentifierGregorian).let {
            it.locale = platform.Foundation.NSLocale(locale.toLanguageTag())
            WeekFields(DayOfWeek.of((it.firstWeekday.toInt() + 5) % 7 + 1), it.minimumDaysInFirstWeek.toInt())
        }
    }
}
