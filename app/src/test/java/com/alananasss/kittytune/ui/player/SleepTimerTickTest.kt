package com.alananasss.kittytune.ui.player

import org.junit.Assert.*
import org.junit.Test

class SleepTimerTickTest {
    @Test fun countdownHitsEveryVisibleSecondAndStartsFadeOnTime() {
        var time = 3_600_000L
        var ticks = 0
        while (time > 30_000L) {
            assertEquals(1000L, sleepTimerTickMs(time, 30_000L, 50L))
            time -= sleepTimerTickMs(time, 30_000L, 50L)
            ticks++
        }
        assertEquals(3570, ticks)
        assertEquals(50L, sleepTimerTickMs(time, 30_000L, 50L))
    }

    @Test fun partialTicksNeverOvershootFadeOrDeadline() {
        assertEquals(3L, sleepTimerTickMs(30_003L, 30_000L, 50L))
        assertEquals(1L, sleepTimerTickMs(1L, 30_000L, 50L))
        assertEquals(31L, sleepTimerTickMs(31L, 0L, 50L))
        assertEquals(12L, sleepTimerTickMs(30_612L, 30_600L, 50L))
    }
}
