package com.alananasss.kittytune.ui.alarm

import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.MusicAlarm
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/** How alarms are written out. Same on Android and on the desktop; what the system decides is in AlarmPlatform. */
object AlarmFormat {
    class Digits(val hours: String, val minutes: String, val meridiem: String)

    val WEEKDAYS: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
    val WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.entries.toSet()

    fun digits(hour: Int, minute: Int, is24Hour: Boolean = alarmIs24Hour()): Digits {
        val minutes = minute.toString().padStart(2, '0')
        if (is24Hour) return Digits(hour.toString().padStart(2, '0'), minutes, "")
        val meridiem = DateTimeFormatter.ofPattern("a", alarmLocale()).format(LocalTime.of(hour, minute))
        return Digits((if (hour % 12 == 0) 12 else hour % 12).toString(), minutes, meridiem)
    }

    fun time(hour: Int, minute: Int): String =
        digits(hour, minute).let { "${it.hours}:${it.minutes}" + if (it.meridiem.isEmpty()) "" else " ${it.meridiem}" }

    fun day(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> str("alarm_today")
        today.plusDays(1) -> str("alarm_tomorrow")
        else -> DateTimeFormatter.ofPattern("EEE d MMM", alarmLocale()).format(date)
    }

    fun dayAndTime(at: Long): String {
        val moment = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        return "${day(moment.toLocalDate())}, ${time(moment.hour, moment.minute)}"
    }

    /** The week as the listener's calendar shows it: Monday first here, Sunday first there. */
    fun week(): List<DayOfWeek> {
        val first = WeekFields.of(alarmRegion()).firstDayOfWeek
        return (0L..6L).map { first.plus(it) }
    }

    fun shortDay(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, alarmLocale())
    fun fullDay(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, alarmLocale())
    fun initial(day: DayOfWeek): String =
        day.getDisplayName(TextStyle.NARROW_STANDALONE, alarmLocale()).let { if (it.firstOrNull()?.isLetter() == true) it else shortDay(day).take(1) }.uppercase(alarmLocale())

    fun repeats(alarm: MusicAlarm, now: Long = System.currentTimeMillis()): String = when (alarm.days) {
        emptySet<DayOfWeek>() -> {
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            val date = alarm.date?.takeIf { alarm.nextOccurrence(now) != null }
                ?: alarm.armed(now).date
            if (alarm.enabled && date != null) day(date, today) else str("alarm_once")
        }
        EVERY_DAY -> str("alarm_every_day")
        WEEKDAYS -> str("alarm_weekdays")
        WEEKEND -> str("alarm_weekends")
        else -> week().filter { it in alarm.days }.joinToString(" ") { shortDay(it) }
    }

    /** "in 7 h 20 min". Rounded up, as a clock would be read: the alarm set for the next minute is not "in 0 min". */
    fun until(at: Long, now: Long): String {
        val minutes = ((at - now).coerceAtLeast(0) + 59_999) / 60_000
        val days = (minutes / 1_440).toInt()
        val hours = (minutes % 1_440 / 60).toInt()
        val rest = (minutes % 60).toInt()
        return when {
            days > 0 -> str("alarm_in_days_hours", days, hours)
            hours > 0 && rest > 0 -> str("alarm_in_hours_minutes", hours, rest)
            hours > 0 -> str("alarm_in_hours", hours)
            else -> str("alarm_in_minutes", rest.coerceAtLeast(1))
        }
    }

    fun seconds(value: Int): String = when {
        value == 0 -> str("alarm_off")
        value < 60 -> str("alarm_seconds", value)
        else -> str("alarm_minutes", value / 60)
    }

    fun sourceTitle(source: AlarmSource): String = when (source.kind) {
        AlarmSourceKind.WAVE -> str("wave_title")
        AlarmSourceKind.LIKES -> str("lib_liked_tracks")
        AlarmSourceKind.DOWNLOADS -> str("lib_downloads")
        AlarmSourceKind.CHIME -> str("alarm_source_chime")
        AlarmSourceKind.PLAYLIST, AlarmSourceKind.TRACK -> source.title
    }

    fun sourceSubtitle(source: AlarmSource): String = when (source.kind) {
        AlarmSourceKind.WAVE -> str("alarm_source_wave_sub")
        AlarmSourceKind.LIKES -> str("alarm_source_likes_sub")
        AlarmSourceKind.DOWNLOADS -> str("alarm_source_downloads_sub")
        AlarmSourceKind.CHIME -> str("alarm_source_chime_sub")
        AlarmSourceKind.PLAYLIST, AlarmSourceKind.TRACK -> source.subtitle
    }
}
