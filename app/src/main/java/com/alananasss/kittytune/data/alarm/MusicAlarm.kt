package com.alananasss.kittytune.data.alarm

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * What an alarm plays. This file is the same on Android and on the desktop: both store alarms under the same
 * key, in the same JSON, so a backup made on one opens on the other.
 */
enum class AlarmSourceKind { WAVE, LIKES, DOWNLOADS, PLAYLIST, TRACK, CHIME }

/**
 * [id] is the playlist's id, for [AlarmSourceKind.PLAYLIST]. [track] is the whole song as JSON, for
 * [AlarmSourceKind.TRACK]: an alarm must not need the network just to learn what its song is called.
 */
data class AlarmSource(
    val kind: AlarmSourceKind = AlarmSourceKind.WAVE,
    val id: Long = 0L,
    val title: String = "",
    val subtitle: String = "",
    val artwork: String = "",
    val track: String = "",
)

data class MusicAlarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    /** Empty: the alarm rings once, on [date]. */
    val days: Set<DayOfWeek> = emptySet(),
    /** The day a one-off alarm rings. Always set once it is on, so an alarm missed yesterday does not ring today. */
    val date: LocalDate? = null,
    val enabled: Boolean = true,
    val label: String = "",
    val source: AlarmSource = AlarmSource(),
    val shuffle: Boolean = true,
    val volume: Float = 0.8f,
    val fadeSeconds: Int = 30,
    val snoozeMinutes: Int = 10,
    /** Minutes of ringing before it gives up; 0 never does. */
    val silenceMinutes: Int = 15,
    val vibrate: Boolean = true,
    /** Occurrences up to this instant are skipped ("skip the next one"). */
    val skipUntil: Long = 0L,
) {
    val time: LocalTime get() = LocalTime.of(hour, minute)
    val repeats: Boolean get() = days.isNotEmpty()

    /** The first time this alarm rings strictly after [after], whether or not it is on; skipped ones left out. */
    fun nextOccurrence(after: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
        occurrenceAfter(maxOf(after, skipUntil), zone)

    /** Same as [nextOccurrence], but null when the alarm is off. */
    fun nextTrigger(after: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
        if (enabled) nextOccurrence(after, zone) else null

    private fun occurrenceAfter(after: Long, zone: ZoneId): Long? {
        // atZone moves a time that daylight saving skips forward, and picks the first of a time it repeats:
        // the alarm rings once either way.
        fun on(day: LocalDate) = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        val today = Instant.ofEpochMilli(after).atZone(zone).toLocalDate()
        if (!repeats) {
            if (date != null) return on(date).takeIf { it > after }
            return on(today).takeIf { it > after } ?: on(today.plusDays(1))
        }
        return (0L..8L).asSequence().map { today.plusDays(it) }
            .filter { it.dayOfWeek in days }
            .map(::on)
            .firstOrNull { it > after }
    }

    /** On from now, and with a day to ring that is still ahead: a one-off alarm whose day is past takes the next one. */
    fun armed(now: Long, zone: ZoneId = ZoneId.systemDefault()): MusicAlarm {
        // Nothing before now counts as missed: the alarm was off, or was set for another time.
        val on = copy(enabled = true, skipUntil = now)
        if (repeats) return on.copy(date = null)
        if (on.nextOccurrence(now, zone) != null && date != null) return on
        val next = on.copy(date = null).nextOccurrence(now, zone) ?: return on
        return on.copy(date = Instant.ofEpochMilli(next).atZone(zone).toLocalDate())
    }

    /** Whether [date] was picked, rather than being simply the next day that has this time. */
    fun hasChosenDate(now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        !repeats && nextOccurrence(now, zone) != null && date != null && date != copy(date = null).armed(now, zone).date

    /** Set for another time. A day that was not [dayPicked] follows it: "7:00, tomorrow" moved to this evening rings today. */
    fun at(hour: Int, minute: Int, dayPicked: Boolean): MusicAlarm = copy(hour = hour, minute = minute, date = if (dayPicked) date else null)

    /** What is left of the alarm once the occurrence at [trigger] has rung (or was missed). */
    fun afterRinging(trigger: Long): MusicAlarm =
        if (repeats) copy(skipUntil = maxOf(skipUntil, trigger)) else copy(enabled = false)

    /** Skips the next ring of a repeating alarm; does nothing to a one-off, which is simply switched off. */
    fun skippingNext(now: Long, zone: ZoneId = ZoneId.systemDefault()): MusicAlarm {
        if (!repeats) return copy(enabled = false)
        return copy(skipUntil = occurrenceAfter(now, zone) ?: return this)
    }

    /** Quiet until the start of [day], as for a holiday; rings again from that day on. */
    fun pausedUntil(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): MusicAlarm =
        copy(skipUntil = day.atStartOfDay(zone).toInstant().toEpochMilli() - 1)

    /** The day a paused alarm starts again. Null when it is not paused, or only skips its next ring. */
    fun resumesOn(now: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        if (!isSkipping(now)) return null
        val end = Instant.ofEpochMilli(skipUntil + 1).atZone(zone)
        return end.toLocalDate().takeIf { it.atStartOfDay(zone).toInstant() == end.toInstant() }
    }

    /** Put back after it was deleted: as it was, except that what it missed in the meantime stays missed. */
    fun restored(now: Long, zone: ZoneId = ZoneId.systemDefault()): MusicAlarm {
        val back = copy(skipUntil = maxOf(skipUntil, now))
        return if (enabled && back.nextOccurrence(now, zone) == null) back.copy(enabled = false) else back
    }

    /** Whether the user asked for the next occurrence to be skipped. A past [skipUntil] skips nothing. */
    fun isSkipping(now: Long): Boolean = enabled && repeats && skipUntil > now
}

/** An alarm put off until [at]. */
data class AlarmSnooze(val alarmId: Long, val at: Long)

/** One ring to come. */
data class AlarmTrigger(val alarm: MusicAlarm, val at: Long, val isSnooze: Boolean)

object MusicAlarms {
    const val PREF_KEY = "music_alarms"
    const val PREF_SNOOZE_KEY = "music_alarm_snooze"

    /** How late an alarm still rings: a computer that wakes up slowly, a phone that was busy starting. */
    const val LATE_GRACE_MS = 10 * 60_000L

    private const val LOOK_BACK_MS = 8 * 24 * 3_600_000L

    fun next(alarms: List<MusicAlarm>, snooze: AlarmSnooze?, after: Long, zone: ZoneId = ZoneId.systemDefault()): AlarmTrigger? {
        val scheduled = alarms.mapNotNull { alarm -> alarm.nextTrigger(after, zone)?.let { AlarmTrigger(alarm, it, false) } }
        val snoozed = snooze?.takeIf { it.at > after }?.let { put ->
            alarms.firstOrNull { it.id == put.alarmId }?.let { AlarmTrigger(it, put.at, true) }
        }
        return (scheduled + listOfNotNull(snoozed)).minByOrNull { it.at }
    }

    /**
     * Every ring due by [until] that has not been dealt with, oldest first. An alarm carries what it needs to
     * tell: a one-off is switched off once it rang, a repeating one has [MusicAlarm.skipUntil] moved past it.
     */
    fun due(alarms: List<MusicAlarm>, snooze: AlarmSnooze?, until: Long, zone: ZoneId = ZoneId.systemDefault()): List<AlarmTrigger> =
        buildList {
            for (alarm in alarms) {
                // Only the last one matters: a computer off for days has one missed alarm to report, not several.
                var last: Long? = null
                var from = if (alarm.repeats) until - LOOK_BACK_MS else 0L
                if (!alarm.repeats && alarm.date == null) continue
                while (true) {
                    val at = alarm.nextTrigger(from, zone) ?: break
                    if (at > until) break
                    last = at
                    from = at
                }
                last?.let { add(AlarmTrigger(alarm, it, false)) }
            }
            if (snooze != null && snooze.at <= until) {
                alarms.firstOrNull { it.id == snooze.alarmId }?.let { add(AlarmTrigger(it, snooze.at, true)) }
            }
        }.sortedBy { it.at }

    fun encode(alarms: List<MusicAlarm>): String = JsonArray().apply {
        alarms.forEach { a ->
            add(JsonObject().apply {
                addProperty("id", a.id)
                addProperty("hour", a.hour)
                addProperty("minute", a.minute)
                add("days", JsonArray().apply { a.days.sorted().forEach { add(it.value) } })
                a.date?.let { addProperty("date", it.toString()) }
                addProperty("enabled", a.enabled)
                addProperty("label", a.label)
                addProperty("shuffle", a.shuffle)
                addProperty("volume", a.volume)
                addProperty("fade", a.fadeSeconds)
                addProperty("snooze", a.snoozeMinutes)
                addProperty("silence", a.silenceMinutes)
                addProperty("vibrate", a.vibrate)
                addProperty("skipUntil", a.skipUntil)
                add("source", JsonObject().apply {
                    addProperty("kind", a.source.kind.name)
                    addProperty("id", a.source.id)
                    addProperty("title", a.source.title)
                    addProperty("subtitle", a.source.subtitle)
                    addProperty("artwork", a.source.artwork)
                    addProperty("track", a.source.track)
                })
            })
        }
    }.toString()

    /** One entry that cannot be read is dropped; it must not take the other alarms with it. */
    fun decode(json: String?): List<MusicAlarm> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JsonParser.parseString(json).asJsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            runCatching {
                val o = element.asJsonObject
                fun <T> read(key: String, default: T, get: (com.google.gson.JsonElement) -> T): T =
                    o.get(key)?.takeUnless { it.isJsonNull }?.let(get) ?: default
                val s = read("source", JsonObject()) { it.asJsonObject }
                fun text(key: String) = s.get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                MusicAlarm(
                    id = o.get("id").asLong,
                    hour = o.get("hour").asInt.coerceIn(0, 23),
                    minute = o.get("minute").asInt.coerceIn(0, 59),
                    days = read("days", emptySet()) { days -> days.asJsonArray.map { DayOfWeek.of(it.asInt) }.toSet() },
                    date = read<LocalDate?>("date", null) { LocalDate.parse(it.asString) },
                    enabled = read("enabled", false) { it.asBoolean },
                    label = read("label", "") { it.asString },
                    source = AlarmSource(
                        // A kind a later version added plays the chime rather than nothing.
                        kind = AlarmSourceKind.entries.firstOrNull { it.name == text("kind") } ?: AlarmSourceKind.CHIME,
                        id = s.get("id")?.asLong ?: 0L,
                        title = text("title"), subtitle = text("subtitle"), artwork = text("artwork"), track = text("track"),
                    ),
                    shuffle = read("shuffle", true) { it.asBoolean },
                    volume = read("volume", 0.8f) { it.asFloat }.coerceIn(0.05f, 1f),
                    fadeSeconds = read("fade", 30) { it.asInt }.coerceIn(0, 600),
                    snoozeMinutes = read("snooze", 10) { it.asInt }.coerceIn(1, 120),
                    silenceMinutes = read("silence", 15) { it.asInt }.coerceIn(0, 240),
                    vibrate = read("vibrate", true) { it.asBoolean },
                    skipUntil = read("skipUntil", 0L) { it.asLong },
                )
            }.getOrNull()
        }
    }

    fun encodeSnooze(snooze: AlarmSnooze?): String? = snooze?.let { "${it.alarmId}:${it.at}" }

    fun decodeSnooze(raw: String?): AlarmSnooze? {
        val parts = raw?.split(':') ?: return null
        return AlarmSnooze(parts.getOrNull(0)?.toLongOrNull() ?: return null, parts.getOrNull(1)?.toLongOrNull() ?: return null)
    }

    /**
     * Loudness while the alarm rises, from a whisper to 1. Squared because hearing is not linear: a straight
     * line sounds as if it reached full volume in the first seconds.
     */
    fun fadeLevel(elapsedMs: Long, fadeSeconds: Int): Float {
        if (fadeSeconds <= 0) return 1f
        val t = (elapsedMs / (fadeSeconds * 1000f)).coerceIn(0f, 1f)
        return 0.02f + 0.98f * t * t
    }
}
