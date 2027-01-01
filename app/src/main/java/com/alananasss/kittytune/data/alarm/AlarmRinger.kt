package com.alananasss.kittytune.data.alarm

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** The app's player, as far as an alarm is concerned. Same contract on Android and on the desktop. */
interface AlarmDeck {
    enum class State { LOADING, PLAYING, ENDED, PAUSED, FAILED }

    /** Finds the music and starts it on this device. False when there is nothing to play. */
    suspend fun start(alarm: MusicAlarm): Boolean
    val state: State
    fun setLevel(level: Float)
    fun replay()
    fun pause()
}

/** The built-in sound. */
interface AlarmBell {
    fun start()
    fun setLevel(level: Float)
    fun stop()
}

enum class AlarmCommand { STOP, KEEP_PLAYING, SNOOZE }
enum class AlarmOutcome { STOPPED, KEPT_PLAYING, SNOOZED, SILENCED }

/**
 * Rings one alarm, from the first note to whatever ends it.
 *
 * The promise is that something is heard. Music can fail in more ways than can be listed (no network, a song
 * taken down, an account signed out), so nothing here looks at the reason: silence for [PATIENCE_MS] starts the
 * bell, whatever the player says it is doing.
 */
object AlarmRinger {
    const val PATIENCE_MS = 12_000L
    private const val TICK_MS = 100L
    /** A pause this long is somebody's, and not the gap between two songs. */
    private const val PAUSE_CONFIRM_MS = 1_200L

    suspend fun ring(
        alarm: MusicAlarm,
        deck: AlarmDeck,
        bell: AlarmBell,
        commands: ReceiveChannel<AlarmCommand>,
        onBell: () -> Unit = {},
        clock: () -> Long,
    ): AlarmOutcome = coroutineScope {
        val startedAt = clock()
        var bellRinging = false
        var heard = false
        var lastPlayingAt = startedAt
        var fadeStart = startedAt
        var replayedAt = 0L

        fun ringBell() {
            if (bellRinging) return
            bellRinging = true
            deck.pause()
            fadeStart = clock()
            bell.setLevel(alarm.volume * MusicAlarms.fadeLevel(0, alarm.fadeSeconds))
            bell.start()
            onBell()
        }

        val starting = if (alarm.source.kind == AlarmSourceKind.CHIME) null else async {
            try {
                deck.start(alarm)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
        if (starting == null) ringBell()
        val level = { alarm.volume * MusicAlarms.fadeLevel(clock() - fadeStart, alarm.fadeSeconds) }
        deck.setLevel(level())

        try {
            while (true) {
                when (commands.tryReceive().getOrNull()) {
                    AlarmCommand.STOP -> return@coroutineScope AlarmOutcome.STOPPED
                    AlarmCommand.SNOOZE -> return@coroutineScope AlarmOutcome.SNOOZED
                    AlarmCommand.KEEP_PLAYING ->
                        return@coroutineScope if (bellRinging) AlarmOutcome.STOPPED else AlarmOutcome.KEPT_PLAYING
                    null -> Unit
                }
                val now = clock()
                if (alarm.silenceMinutes > 0 && now - startedAt >= alarm.silenceMinutes * 60_000L) {
                    return@coroutineScope AlarmOutcome.SILENCED
                }
                if (bellRinging) {
                    bell.setLevel(level())
                } else {
                    deck.setLevel(level())
                    val started = starting?.isCompleted == true
                    when {
                        started && starting?.await() == false -> ringBell()
                        !started -> if (now - lastPlayingAt >= PATIENCE_MS) ringBell()
                        else -> when (deck.state) {
                            AlarmDeck.State.PLAYING -> {
                                // The rise starts with the music, not with the loading before it.
                                if (!heard) fadeStart = now
                                heard = true
                                lastPlayingAt = now
                            }
                            AlarmDeck.State.FAILED -> ringBell()
                            AlarmDeck.State.ENDED -> {
                                // "Ended" is also what a player says for a moment between two songs.
                                if (now - lastPlayingAt >= PATIENCE_MS) {
                                    ringBell()
                                } else if (now - maxOf(lastPlayingAt, replayedAt) >= PAUSE_CONFIRM_MS) {
                                    replayedAt = now
                                    deck.replay()
                                }
                            }
                            AlarmDeck.State.PAUSED -> {
                                // Paused from the keyboard, the headset or the notification: they are awake.
                                if (heard && now - lastPlayingAt >= PAUSE_CONFIRM_MS) return@coroutineScope AlarmOutcome.STOPPED
                                if (now - lastPlayingAt >= PATIENCE_MS) ringBell()
                            }
                            AlarmDeck.State.LOADING -> if (now - lastPlayingAt >= PATIENCE_MS) ringBell()
                        }
                    }
                }
                delay(TICK_MS)
            }
            @Suppress("UNREACHABLE_CODE")
            AlarmOutcome.STOPPED
        } finally {
            starting?.cancel()
            if (bellRinging) bell.stop()
        }
    }

    fun commands(): Channel<AlarmCommand> = Channel(Channel.BUFFERED)
}
