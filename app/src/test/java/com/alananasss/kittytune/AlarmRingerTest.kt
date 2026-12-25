package com.alananasss.kittytune

import com.alananasss.kittytune.data.alarm.AlarmBell
import com.alananasss.kittytune.data.alarm.AlarmCommand
import com.alananasss.kittytune.data.alarm.AlarmDeck
import com.alananasss.kittytune.data.alarm.AlarmOutcome
import com.alananasss.kittytune.data.alarm.AlarmRinger
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.MusicAlarm
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The promise of an alarm: something is heard, and it ends when it is asked to. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlarmRingerTest {
    private class Deck(val clock: () -> Long, val starts: suspend () -> Boolean = { true }, val at: (Long) -> AlarmDeck.State) : AlarmDeck {
        val levels = mutableListOf<Float>()
        var replays = 0
        var pauses = 0
        override suspend fun start(alarm: MusicAlarm) = starts()
        override val state get() = at(clock())
        override fun setLevel(level: Float) { levels += level }
        override fun replay() { replays++ }
        override fun pause() { pauses++ }
    }

    private class Bell(val clock: () -> Long) : AlarmBell {
        var startedAt = -1L
        var stopped = false
        override fun setLevel(level: Float) = Unit
        override fun start() { startedAt = clock() }
        override fun stop() { stopped = true }
    }

    private val alarm = MusicAlarm(1, 7, 0, volume = 0.8f, fadeSeconds = 30, silenceMinutes = 15)

    private fun rings(
        alarm: MusicAlarm = this.alarm, command: AlarmCommand? = null, after: Long = 60_000,
        starts: suspend () -> Boolean = { true }, state: (Long) -> AlarmDeck.State,
        check: TestScope.(AlarmOutcome, Deck, Bell) -> Unit,
    ) = runTest {
        val deck = Deck({ currentTime }, starts, state)
        val bell = Bell { currentTime }
        val commands = AlarmRinger.commands()
        val ringing = async { AlarmRinger.ring(alarm, deck, bell, commands, clock = { currentTime }) }
        if (command != null) { delay(after); commands.send(command) }
        check(ringing.await(), deck, bell)
    }

    @Test
    fun musicRisesToItsVolumeAndStopsWhenAsked() = rings(command = AlarmCommand.STOP, state = { AlarmDeck.State.PLAYING }) { outcome, deck, bell ->
        assertEquals(AlarmOutcome.STOPPED, outcome)
        assertEquals(-1L, bell.startedAt)
        assertTrue(deck.levels.first() < 0.2f)
        assertEquals(0.8f, deck.levels.last(), 0.001f)
        assertEquals(deck.levels.drop(3).sorted(), deck.levels.drop(3))
    }

    @Test
    fun musicThatNeverComesIsReplacedByTheBell() = rings(command = AlarmCommand.SNOOZE, state = { AlarmDeck.State.LOADING }) { outcome, deck, bell ->
        assertEquals(AlarmOutcome.SNOOZED, outcome)
        assertTrue(bell.startedAt in 12_000L..12_300L)
        assertEquals(1, deck.pauses)
        assertTrue(bell.stopped)
    }

    @Test
    fun aSourceThatHangsOrThrowsIsReplacedByTheBell() {
        rings(command = AlarmCommand.STOP, starts = { delay(600_000); true }, state = { AlarmDeck.State.LOADING }) { _, _, bell -> assertTrue(bell.startedAt in 12_000L..12_300L) }
        rings(command = AlarmCommand.STOP, starts = { error("no network") }, state = { AlarmDeck.State.LOADING }) { _, _, bell -> assertTrue(bell.startedAt in 0L..300L) }
        rings(command = AlarmCommand.STOP, starts = { false }, state = { AlarmDeck.State.LOADING }) { _, _, bell -> assertTrue(bell.startedAt in 0L..300L) }
    }

    @Test
    fun musicThatStallsLaterIsReplacedByTheBell() =
        rings(command = AlarmCommand.STOP, state = { if (it < 20_000) AlarmDeck.State.PLAYING else AlarmDeck.State.LOADING }) { _, _, bell ->
            assertTrue(bell.startedAt in 31_000L..33_000L)
        }

    @Test
    fun aGapBetweenSongsReplaysNothingAndAnEndDoes() {
        rings(command = AlarmCommand.STOP, state = { if (it % 10_000 in 9_300..9_999) AlarmDeck.State.ENDED else AlarmDeck.State.PLAYING }) { _, deck, bell ->
            assertEquals(0, deck.replays)
            assertEquals(-1L, bell.startedAt)
        }
        rings(command = AlarmCommand.STOP, state = { if (it in 20_000..23_000) AlarmDeck.State.ENDED else AlarmDeck.State.PLAYING }) { _, deck, bell ->
            assertTrue(deck.replays in 1..2)
            assertEquals(-1L, bell.startedAt)
        }
    }

    @Test
    fun aPauseFromTheHeadsetStopsIt() =
        rings(state = { if (it < 5_000) AlarmDeck.State.PLAYING else AlarmDeck.State.PAUSED }) { outcome, _, bell ->
            assertEquals(AlarmOutcome.STOPPED, outcome)
            assertEquals(-1L, bell.startedAt)
        }

    @Test
    fun nobodyAnsweringSilencesItInTheEnd() = rings(state = { AlarmDeck.State.PLAYING }) { outcome, _, _ ->
        assertEquals(AlarmOutcome.SILENCED, outcome)
        assertTrue(currentTime in 900_000L..901_000L)
    }

    @Test
    fun theBuiltInSoundRingsAtOnce() =
        rings(alarm.copy(source = AlarmSource(AlarmSourceKind.CHIME)), AlarmCommand.STOP, state = { AlarmDeck.State.LOADING }) { _, _, bell ->
            assertTrue(bell.startedAt in 0L..100L)
        }
}
