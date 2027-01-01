package com.alananasss.kittytune.wear

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaSession
import android.os.Build
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The phone's music volume, turned from the watch while KittyTune itself is usually nowhere on screen. */
internal object WearVolume {
    private const val SETTLE_MS = 400L
    private const val SETTLE_POLL_MS = 10L

    /** Less than this is the rounding of the way there and back, not a turn. */
    private const val SAME = 0.004f

    fun ratio(audio: AudioManager): Float = ratio(level(audio), low(audio), high(audio))

    suspend fun set(context: Context, audio: AudioManager, asked: Float) =
        move(context, audio, target(asked, level(audio), low(audio), high(audio)))

    suspend fun step(context: Context, audio: AudioManager, by: Int) = move(context, audio, level(audio) + by)

    /**
     * Since Android 17 the system ignores, without an error, a volume set by an app that is neither on screen nor
     * playing. A media session's volume, the one behind the system's own media controls, still answers.
     */
    private suspend fun move(context: Context, audio: AudioManager, wanted: Int) {
        val before = level(audio)
        val target = wanted.coerceIn(low(audio), high(audio))
        if (target == before) return
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        if (level(audio) == target) return
        val session = MediaSession(context, "KittyTuneWearVolume")
        try {
            session.controller.setVolumeTo(target, 0)
            val until = SystemClock.elapsedRealtime() + SETTLE_MS
            while (level(audio) != target && SystemClock.elapsedRealtime() < until) delay(SETTLE_POLL_MS)
        } finally {
            session.release()
        }
        // The phone may stop short of what was asked, to protect the ears; not moving at all is a failure.
        check(level(audio) != before) { "The phone kept its volume" }
    }

    internal fun ratio(level: Int, low: Int, high: Int): Float =
        ((level - low).toFloat() / (high - low).coerceAtLeast(1)).coerceIn(0f, 1f)

    /** The phone's nearest step, but never the one it is on: with few steps, a small turn would do nothing. */
    internal fun target(asked: Float, level: Int, low: Int, high: Int): Int {
        val safe = if (asked.isNaN()) 0f else asked.coerceIn(0f, 1f)
        val nearest = (low + safe * (high - low)).roundToInt()
        val turn = safe - ratio(level, low, high)
        val step = if (nearest != level || abs(turn) < SAME) nearest else if (turn > 0f) level + 1 else level - 1
        return step.coerceIn(low, high.coerceAtLeast(low))
    }

    private fun level(audio: AudioManager) = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private fun high(audio: AudioManager) = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private fun low(audio: AudioManager) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
}
