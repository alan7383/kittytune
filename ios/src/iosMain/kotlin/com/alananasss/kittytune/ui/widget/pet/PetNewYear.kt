package com.alananasss.kittytune.ui.widget.pet

import android.content.Context
import java.util.Calendar

/** The Android file also sets the alarms that redraw its widget. */
object PetNewYear {
    const val COUNTDOWN_SECONDS = 10
    private const val FIREWORKS_FIRST_MS = 10 * 60_000L

    enum class Phase { NONE, EVE, COUNTDOWN, FIREWORKS, NEW_YEAR_DAY }

    /** Midnight starting the next year, in ms, if [now] is on December 31; else null. */
    fun nextMidnight(now: Long): Long? {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        if (c.get(Calendar.MONTH) != Calendar.DECEMBER || c.get(Calendar.DAY_OF_MONTH) != 31) return null
        c.add(Calendar.DAY_OF_YEAR, 1)
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun phase(now: Long): Phase {
        nextMidnight(now)?.let { midnight ->
            return if (midnight - now <= COUNTDOWN_SECONDS * 1000L + 500) Phase.COUNTDOWN else Phase.EVE
        }
        val c = Calendar.getInstance().apply { timeInMillis = now }
        if (c.get(Calendar.MONTH) == Calendar.JANUARY && c.get(Calendar.DAY_OF_MONTH) == 1) {
            val sinceMidnight = c.get(Calendar.HOUR_OF_DAY) * 3_600_000L + c.get(Calendar.MINUTE) * 60_000L + c.get(Calendar.SECOND) * 1000L
            return if (sinceMidnight < FIREWORKS_FIRST_MS) Phase.FIREWORKS else Phase.NEW_YEAR_DAY
        }
        return Phase.NONE
    }

    /** The year being celebrated (the one starting at the next / last midnight). */
    fun celebratedYear(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return if (c.get(Calendar.MONTH) == Calendar.DECEMBER) c.get(Calendar.YEAR) + 1 else c.get(Calendar.YEAR)
    }

    /** Countdown frames from the current second down to 0, then fireworks. */
    fun countdownFrames(now: Long): List<String> {
        val midnight = nextMidnight(now) ?: return fireworksFrames(now)
        // rounded, so a refresh landing a hair early or late still starts on the right number
        val left = ((midnight - now + 500) / 1000).toInt().coerceIn(0, COUNTDOWN_SECONDS)
        val out = ArrayList<String>()
        for (n in left downTo 0) out += "count_$n"
        val fw = fireworksFrames(now)
        var i = 0
        while (out.size < 8) out += fw[i++ % fw.size]
        return out.take(8)
    }

    fun fireworksFrames(now: Long): List<String> {
        val year = celebratedYear(now).coerceIn(2027, 2030)
        return listOf(1, 2, 3, 2, 1, 2, 3, 3).map { "ny_${year}_$it" }
    }

    fun schedule(context: Context, now: Long = System.currentTimeMillis()) = Unit

    fun showLiveClock(midnight: Long, now: Long) = midnight - now > 60_000L
}
