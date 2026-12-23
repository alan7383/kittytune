package java.util

import kotlinx.datetime.TimeZone as KZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

class Date(var time: Long = System.currentTimeMillis()) : Comparable<Date> {
    fun before(other: Date) = time < other.time
    fun after(other: Date) = time > other.time
    fun toInstant() = java.time.Instant.ofEpochMilli(time)
    override fun compareTo(other: Date) = time.compareTo(other.time)
    override fun equals(other: Any?) = other is Date && other.time == time
    override fun hashCode() = time.hashCode()
    companion object { fun from(instant: java.time.Instant) = Date(instant.toEpochMilli()) }
}

class TimeZone private constructor(val zone: java.time.ZoneId) {
    val id get() = zone.id
    fun toZoneId() = zone
    fun getOffset(at: Long): Int = zone.zone.rules(at)
    private fun KZone.rules(at: Long) = kotlin.time.Instant.fromEpochMilliseconds(at).let { i -> (i.toLocalDateTime(this).toInstant(KZone.UTC) - i).inWholeMilliseconds.toInt() }
    companion object {
        fun getDefault() = TimeZone(java.time.ZoneId.systemDefault())
        fun getTimeZone(id: String) = TimeZone(runCatching { if (id == "UTC" || id == "GMT") java.time.ZoneOffset.UTC else java.time.ZoneId.of(id) }.getOrDefault(java.time.ZoneOffset.UTC))
    }
}

/** The fields the app reads and moves; months count from 0 and the week from Sunday, as in Java. */
class Calendar private constructor(var timeZone: TimeZone, private val locale: Locale) {
    var timeInMillis: Long = System.currentTimeMillis()
    var time: Date
        get() = Date(timeInMillis)
        set(value) { timeInMillis = value.time }
    val firstDayOfWeek: Int get() = platform.Foundation.NSCalendar.currentCalendar.firstWeekday.toInt()
    private val zone get() = timeZone.zone.zone
    private val now get() = kotlin.time.Instant.fromEpochMilliseconds(timeInMillis).toLocalDateTime(zone)

    operator fun get(field: Int): Int = now.run {
        when (field) {
            YEAR -> year; MONTH -> month.number - 1; DAY_OF_MONTH -> day; DAY_OF_YEAR -> dayOfYear
            DAY_OF_WEEK -> dayOfWeek.isoDayNumber % 7 + 1; HOUR_OF_DAY -> hour; HOUR -> hour % 12; MINUTE -> minute; SECOND -> second
            MILLISECOND -> nanosecond / 1_000_000
            else -> error("Calendar field $field")
        }
    }

    operator fun set(field: Int, value: Int) = add(field, value - get(field))
    fun set(year: Int, month: Int, day: Int) { set(DAY_OF_MONTH, 1); set(YEAR, year); set(MONTH, month); set(DAY_OF_MONTH, day) }
    fun set(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = get(SECOND)) { set(year, month, day); set(HOUR_OF_DAY, hour); set(MINUTE, minute); set(SECOND, second) }

    /** Midnight on 1 January 1970, whatever the time zone. */
    fun clear() { timeInMillis = kotlinx.datetime.LocalDateTime(1970, 1, 1, 0, 0).toInstant(zone).toEpochMilliseconds() }

    fun add(field: Int, amount: Int) {
        val date = when (field) {
            YEAR -> now.date.plus(amount * 12, DateTimeUnit.MONTH)
            MONTH -> now.date.plus(amount, DateTimeUnit.MONTH)
            DAY_OF_MONTH, DAY_OF_YEAR, DAY_OF_WEEK -> now.date.plus(amount, DateTimeUnit.DAY)
            else -> null
        }
        if (date != null) { timeInMillis = kotlinx.datetime.LocalDateTime(date, now.time).toInstant(zone).toEpochMilliseconds(); return }
        timeInMillis += amount * when (field) { HOUR_OF_DAY, HOUR -> 3_600_000L; MINUTE -> 60_000L; SECOND -> 1000L; MILLISECOND -> 1L; else -> error("Calendar field $field") }
    }

    fun getActualMaximum(field: Int): Int = java.time.LocalDate.of(get(YEAR), get(MONTH) + 1, 1).run {
        when (field) { DAY_OF_MONTH -> lengthOfMonth(); DAY_OF_YEAR -> java.time.LocalDate.of(year, 12, 31).dayOfYear; else -> error("Calendar field $field") }
    }

    companion object {
        const val YEAR = 1; const val MONTH = 2; const val DAY_OF_MONTH = 5; const val DATE = 5; const val DAY_OF_YEAR = 6; const val DAY_OF_WEEK = 7
        const val HOUR = 10; const val HOUR_OF_DAY = 11; const val MINUTE = 12; const val SECOND = 13; const val MILLISECOND = 14
        const val JANUARY = 0; const val FEBRUARY = 1; const val MARCH = 2; const val APRIL = 3; const val MAY = 4; const val JUNE = 5
        const val JULY = 6; const val AUGUST = 7; const val SEPTEMBER = 8; const val OCTOBER = 9; const val NOVEMBER = 10; const val DECEMBER = 11
        const val SUNDAY = 1; const val MONDAY = 2; const val TUESDAY = 3; const val WEDNESDAY = 4; const val THURSDAY = 5; const val FRIDAY = 6; const val SATURDAY = 7
        fun getInstance(zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()) = Calendar(zone, locale)
        fun getInstance(locale: Locale) = Calendar(TimeZone.getDefault(), locale)
    }
}

object Base64 {
    class Encoder internal constructor(private val codec: kotlin.io.encoding.Base64) {
        fun encodeToString(bytes: ByteArray) = codec.encode(bytes)
        fun wrap(out: java.io.OutputStream): java.io.OutputStream = object : java.io.OutputStream() {
            private val rest = okio.Buffer()
            override fun write(byte: Int) { rest.writeByte(byte); if (rest.size >= 3072) push() }
            override fun write(bytes: ByteArray, offset: Int, length: Int) { rest.write(bytes, offset, length); if (rest.size >= 3072) push() }
            // Whole groups of three bytes only, so that the pieces join into one text.
            private fun push() { val whole = rest.size - rest.size % 3; if (whole > 0) out.write(codec.encodeToByteArray(rest.readByteArray(whole))) }
            override fun close() { if (rest.size > 0) out.write(codec.encodeToByteArray(rest.readByteArray())); out.close() }
        }
        fun encode(bytes: ByteArray) = codec.encodeToByteArray(bytes)
        fun withoutPadding() = Encoder(codec.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT))
    }
    class Decoder internal constructor(private val codec: kotlin.io.encoding.Base64) {
        fun decode(text: String) = codec.withPadding(kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL).decode(text)
        fun wrap(input: java.io.InputStream): java.io.InputStream = java.io.ByteArrayInputStream(decode(input.readBytes()))
        fun decode(bytes: ByteArray) = decode(bytes.decodeToString())
    }
    fun getEncoder() = Encoder(kotlin.io.encoding.Base64.Default)
    fun getDecoder() = Decoder(kotlin.io.encoding.Base64.Default)
    fun getUrlEncoder() = Encoder(kotlin.io.encoding.Base64.UrlSafe)
    fun getUrlDecoder() = Decoder(kotlin.io.encoding.Base64.UrlSafe)
}

/** The JVM's own generator, number for number: a seeded shuffle gives the same order as on Android. */
class Random(seed: Long) : kotlin.random.Random() {
    constructor() : this(Default.nextLong())
    private var state = (seed xor 0x5DEECE66DL) and MASK
    override fun nextBits(bitCount: Int): Int { state = (state * 0x5DEECE66DL + 0xB) and MASK; return (state ushr (48 - bitCount)).toInt() }
    override fun nextInt() = nextBits(32)
    override fun nextInt(until: Int): Int {
        require(until > 0)
        if (until and -until == until) return ((until * nextBits(31).toLong()) shr 31).toInt()
        while (true) { val bits = nextBits(31); val v = bits % until; if (bits - v + (until - 1) >= 0) return v }
    }
    override fun nextLong() = (nextBits(32).toLong() shl 32) + nextBits(32)
    override fun nextBoolean() = nextBits(1) != 0
    override fun nextFloat() = nextBits(24) / (1 shl 24).toFloat()
    override fun nextDouble() = ((nextBits(26).toLong() shl 27) + nextBits(27)) / (1L shl 53).toDouble()
    private companion object { const val MASK = (1L shl 48) - 1 }
}
