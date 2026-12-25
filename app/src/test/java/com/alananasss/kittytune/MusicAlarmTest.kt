package com.alananasss.kittytune

import com.alananasss.kittytune.data.alarm.AlarmChime
import com.alananasss.kittytune.data.alarm.AlarmSnooze
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.BeforeUnlock
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.data.alarm.MusicAlarms
import com.alananasss.kittytune.ui.alarm.isComplete
import com.alananasss.kittytune.ui.alarm.typedDigits
import com.alananasss.kittytune.ui.alarm.typedNumber
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** When an alarm rings, and what is left of it afterwards. The same file runs in both apps. */
class MusicAlarmTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun at(text: String, zone: ZoneId = this.zone) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val weekdays = DayOfWeek.entries.take(5).toSet()

    @Test
    fun oneOffTakesTheNextDayThatStillHasIt() {
        val alarm = MusicAlarm(1, 7, 0)
        assertEquals(LocalDate.of(2026, 12, 25), alarm.armed(at("2026-12-25T06:59:59"), zone).date)
        // The very minute it is set for has already begun.
        assertEquals(LocalDate.of(2026, 12, 26), alarm.armed(at("2026-12-25T07:00:00"), zone).date)
    }

    @Test
    fun oneOffKeepsAChosenDateAndDropsAPastOne() {
        val now = at("2026-12-25T12:00:00")
        val chosen = LocalDate.of(2027, 1, 3)
        assertEquals(chosen, MusicAlarm(1, 7, 0, date = chosen).armed(now, zone).date)
        assertEquals(LocalDate.of(2026, 12, 26), MusicAlarm(1, 7, 0, date = LocalDate.of(2026, 12, 1)).armed(now, zone).date)
    }

    @Test
    fun aDayNobodyPickedFollowsTheTime() {
        val now = at("2026-12-25T15:43:00")
        val fresh = MusicAlarm(1, 7, 0).armed(now, zone)
        assertEquals(LocalDate.of(2026, 12, 26), fresh.date)
        assertEquals(at("2026-12-25T15:44:00"), fresh.at(15, 44, false).armed(now, zone).nextTrigger(now, zone))
        // And back past the hour again: tomorrow.
        assertEquals(at("2026-12-26T06:00:00"), fresh.at(15, 44, false).at(6, 0, false).armed(now, zone).nextTrigger(now, zone))
        assertFalse(fresh.hasChosenDate(now, zone))
        // A day that was picked stays, whatever the time.
        val picked = fresh.copy(date = LocalDate.of(2027, 1, 3))
        assertEquals(at("2027-01-03T15:44:00"), picked.at(15, 44, picked.hasChosenDate(now, zone)).armed(now, zone).nextTrigger(now, zone))
        // An alarm that rang last week and is set again has no day of its own left.
        val old = MusicAlarm(1, 7, 0, date = LocalDate.of(2026, 12, 18), enabled = false)
        assertEquals(at("2026-12-25T18:00:00"), old.at(18, 0, false).armed(now, zone).nextTrigger(now, zone))
    }

    @Test
    fun aPausedAlarmStartsAgainOnItsDay() {
        val now = at("2026-12-25T12:00:00")
        val alarm = MusicAlarm(1, 7, 0, days = weekdays).armed(now, zone).pausedUntil(LocalDate.of(2027, 1, 10), zone)
        assertTrue(alarm.isSkipping(now))
        assertEquals(LocalDate.of(2027, 1, 10), alarm.resumesOn(now, zone))
        // The 10th is a Sunday: the first working day is the 11th.
        assertEquals(at("2027-01-11T07:00:00"), alarm.nextTrigger(now, zone))
        assertTrue(MusicAlarms.due(listOf(alarm), null, at("2027-01-08T09:00:00"), zone).isEmpty())
        // On the very day it comes back, before its hour.
        assertEquals(at("2027-01-11T07:00:00"), alarm.pausedUntil(LocalDate.of(2027, 1, 11), zone).nextTrigger(now, zone))
        assertNull(alarm.resumesOn(at("2027-01-10T00:00:00"), zone))
        // Skipping only the next one is not a pause.
        assertNull(MusicAlarm(1, 7, 0, days = weekdays).armed(now, zone).skippingNext(now, zone).resumesOn(now, zone))
        // Written and read again.
        assertEquals(alarm, MusicAlarms.decode(MusicAlarms.encode(listOf(alarm))).single())
    }

    @Test
    fun aDeletedAlarmComesBackAsItWas() {
        val now = at("2026-12-25T12:00:00")
        val paused = MusicAlarm(1, 7, 0, days = weekdays).armed(now, zone).pausedUntil(LocalDate.of(2027, 1, 10), zone)
        assertEquals(paused, paused.restored(now + 5_000, zone))
        val off = MusicAlarm(2, 7, 0, enabled = false)
        assertFalse(off.restored(now, zone).enabled)
        // Its hour went by while it was deleted: it is neither rung late nor left on for ever.
        val oneOff = MusicAlarm(3, 12, 1).armed(now, zone)
        val late = oneOff.restored(now + 120_000, zone)
        assertFalse(late.enabled)
        assertTrue(MusicAlarms.due(listOf(late), null, now + 120_000, zone).isEmpty())
    }

    @Test
    fun aTypedTimeIsReadAsItIsMeant() {
        val hours = 0..23
        assertEquals("15", typedDigits("15", hours))
        assertEquals("7", typedDigits("27", hours))
        assertEquals("23", typedDigits("1a23", hours))
        assertTrue(isComplete("3", hours))
        assertFalse(isComplete("1", hours))
        assertFalse(isComplete("0", hours))
        assertTrue(isComplete("07", hours))
        assertNull(typedNumber("0", 1..12))
        assertNull(typedNumber("", hours))
        assertEquals(59, typedNumber(typedDigits("59", 0..59), 0..59))
    }

    @Test
    fun whatRangBeforeTheUnlockDoesNotRingAgain() {
        val now = at("2026-12-25T06:00:00")
        val ring = at("2026-12-25T07:00:00")
        val daily = MusicAlarm(1, 7, 0, days = DayOfWeek.entries.toSet()).armed(now, zone)
        val once = MusicAlarm(2, 7, 0).armed(now, zone)
        val left = BeforeUnlock.settle(listOf(daily, once), listOf(AlarmSnooze(1, ring), AlarmSnooze(2, ring)), zone)
        assertTrue(MusicAlarms.due(left, null, ring + 60_000, zone).isEmpty())
        assertEquals(at("2026-12-26T07:00:00"), left[0].nextTrigger(ring, zone))
        assertFalse(left[1].enabled)
        // An old note does not switch off an alarm that was set again since.
        val again = once.copy(date = LocalDate.of(2026, 12, 27))
        assertEquals(again, BeforeUnlock.settle(listOf(again), listOf(AlarmSnooze(2, ring)), zone).single())
    }

    @Test
    fun oneOffRingsOnceThenSwitchesOff() {
        val alarm = MusicAlarm(1, 7, 0).armed(at("2026-12-25T06:00:00"), zone)
        val ring = at("2026-12-25T07:00:00")
        assertEquals(listOf(ring), MusicAlarms.due(listOf(alarm), null, ring, zone).map { it.at })
        val after = alarm.afterRinging(ring)
        assertFalse(after.enabled)
        assertTrue(MusicAlarms.due(listOf(after), null, ring + 1, zone).isEmpty())
    }

    @Test
    fun repeatingAlarmIsDueOncePerDay() {
        // 25 December 2026 is a Friday.
        val alarm = MusicAlarm(1, 7, 0, days = weekdays).armed(at("2026-12-25T06:00:00"), zone)
        val friday = at("2026-12-25T07:00:00")
        assertTrue(MusicAlarms.due(listOf(alarm), null, friday - 1, zone).isEmpty())
        assertEquals(1, MusicAlarms.due(listOf(alarm), null, friday, zone).size)
        val after = alarm.afterRinging(friday)
        assertTrue(MusicAlarms.due(listOf(after), null, friday + 5_000, zone).isEmpty())
        assertEquals(at("2026-12-28T07:00:00"), after.nextTrigger(friday, zone))
    }

    @Test
    fun switchingOnNeverMakesAnEarlierTimeDue() {
        val alarm = MusicAlarm(1, 7, 0, days = DayOfWeek.entries.toSet(), enabled = false)
        val now = at("2026-12-25T07:02:00")
        assertTrue(MusicAlarms.due(listOf(alarm.armed(now, zone)), null, now, zone).isEmpty())
    }

    @Test
    fun aComputerOffForDaysReportsOneMissedAlarm() {
        val alarm = MusicAlarm(1, 7, 0, days = DayOfWeek.entries.toSet()).armed(at("2026-12-20T06:00:00"), zone)
        val due = MusicAlarms.due(listOf(alarm), null, at("2026-12-25T12:00:00"), zone)
        assertEquals(listOf(at("2026-12-25T07:00:00")), due.map { it.at })
    }

    @Test
    fun skippingLeavesOutOneRingOnly() {
        val now = at("2026-12-25T06:00:00")
        val alarm = MusicAlarm(1, 7, 0, days = weekdays).armed(now, zone).skippingNext(now, zone)
        assertTrue(alarm.isSkipping(now))
        assertEquals(at("2026-12-28T07:00:00"), alarm.nextTrigger(now, zone))
        assertTrue(MusicAlarms.due(listOf(alarm), null, at("2026-12-25T07:00:30"), zone).isEmpty())
        assertFalse(alarm.isSkipping(at("2026-12-25T07:00:30")))
    }

    @Test
    fun daylightSavingNeitherLosesNorDoublesAnAlarm() {
        val every = DayOfWeek.entries.toSet()
        // 02:30 does not exist on 28 March 2027 in Paris: it rings at 03:30, and the next day at 02:30 again.
        val spring = MusicAlarm(1, 2, 30, days = every)
        val moved = spring.nextOccurrence(at("2027-03-28T01:00:00"), zone)
        assertEquals(at("2027-03-28T03:30:00"), moved)
        assertEquals(at("2027-03-29T02:30:00"), spring.nextOccurrence(moved!!, zone))
        // 02:30 happens twice on 31 October 2027: it rings the first time only.
        val first = spring.nextOccurrence(at("2027-10-31T01:00:00"), zone)!!
        assertEquals(at("2027-11-01T02:30:00"), spring.nextOccurrence(first, zone))
    }

    @Test
    fun aTimeZoneAwayKeepsTheTimeOfDay() {
        val alarm = MusicAlarm(1, 7, 0, days = DayOfWeek.entries.toSet())
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(at("2026-12-26T07:00:00", tokyo), alarm.nextOccurrence(at("2026-12-25T12:00:00", tokyo), tokyo))
    }

    @Test
    fun snoozeComesBeforeTheNextDay() {
        val now = at("2026-12-25T07:01:00")
        val alarm = MusicAlarm(1, 7, 0, days = DayOfWeek.entries.toSet()).armed(now, zone)
        val snooze = AlarmSnooze(1, now + 600_000)
        val next = MusicAlarms.next(listOf(alarm), snooze, now, zone)
        assertNotNull(next)
        assertTrue(next.isSnooze)
        assertTrue(MusicAlarms.due(listOf(alarm), snooze, snooze.at, zone).single().isSnooze)
        // The alarm was deleted in the meantime: so is its snooze.
        assertNull(MusicAlarms.next(emptyList(), snooze, now, zone))
        assertEquals(snooze, MusicAlarms.decodeSnooze(MusicAlarms.encodeSnooze(snooze)))
    }

    @Test
    fun jsonKeepsEverything() {
        val alarm = MusicAlarm(
            id = 42, hour = 23, minute = 5, days = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), enabled = false, label = "\"Été\" 🐱",
            source = AlarmSource(AlarmSourceKind.PLAYLIST, 99, "Morning", "me", "https://example.test/a.jpg"),
            shuffle = false, volume = 0.5f, fadeSeconds = 60, snoozeMinutes = 5, silenceMinutes = 0, vibrate = false, skipUntil = 123,
        )
        val once = MusicAlarm(id = 43, hour = 0, minute = 0, date = LocalDate.of(2027, 2, 28))
        assertEquals(listOf(alarm, once), MusicAlarms.decode(MusicAlarms.encode(listOf(alarm, once))))
    }

    @Test
    fun jsonThatCannotBeReadLosesOnlyItself() {
        assertTrue(MusicAlarms.decode(null).isEmpty())
        assertTrue(MusicAlarms.decode("{broken").isEmpty())
        val read = MusicAlarms.decode("""[{"id":1},{"id":2,"hour":6,"minute":30,"source":{"kind":"FROM_THE_FUTURE"}}]""")
        assertEquals(listOf(2L), read.map { it.id })
        assertEquals(AlarmSourceKind.CHIME, read.single().source.kind)
    }

    @Test
    fun fadeRisesToFullVolume() {
        assertEquals(1f, MusicAlarms.fadeLevel(0, 0))
        val levels = (0L..30_000L step 1_000).map { MusicAlarms.fadeLevel(it, 30) }
        assertEquals(levels.sorted(), levels)
        assertTrue(levels.first() > 0f)
        assertEquals(1f, levels.last())
    }

    @Test
    fun chimeIsLoudAndLoopsCleanly() {
        val pcm = AlarmChime.pcm
        assertTrue(pcm.maxOf { abs(it.toInt()) } > 25_000)
        assertTrue(abs(pcm.first().toInt()) < 50 && abs(pcm.last().toInt()) < 50)
    }
}
