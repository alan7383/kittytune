package com.alananasss.kittytune.data.cover

import kotlin.math.abs

/** A video this close in length to the song is the same cut, so its pictures can follow the song. */
internal const val SAME_CUT_MS = 3_000L

/** How much of a video cut differently from the song is looped behind it. */
private const val EXCERPT_MS = 25_000L

internal fun followsSong(videoMs: Long, songMs: Long): Boolean =
    videoMs > 0 && songMs > 0 && abs(videoMs - songMs) <= SAME_CUT_MS

/** Where the looped excerpt starts and ends: a quarter in, past the titles most videos open on. */
internal fun excerptOf(videoMs: Long): LongRange {
    val start = (videoMs / 4).coerceAtMost(videoMs - EXCERPT_MS).coerceAtLeast(0L)
    return start..(start + EXCERPT_MS).coerceAtMost(videoMs)
}

/**
 * The song's position between two reports of it. The player publishes its position a few times a second, which on
 * its own would move the pictures in steps.
 */
internal class SongClock(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private var reported = Long.MIN_VALUE
    private var base = 0L
    private var baseAt = 0L
    private var lastSpeed = 1f

    /** [free] keeps the pictures moving at their own pace, while a transition makes the song's position jump. */
    fun position(reportedMs: Long, playing: Boolean, speed: Float, free: Boolean = false): Long {
        val now = nowMs()
        val estimate = base + ((now - baseAt) * lastSpeed).toLong()
        when {
            free && playing && reported != Long.MIN_VALUE -> {
                base = estimate
                reported = reportedMs
            }
            !playing || reportedMs != reported -> {
                base = reportedMs
                reported = reportedMs
            }
            // A position that stopped moving is a song that is loading, not one that plays on.
            else -> return minOf(estimate, reported + (MAX_GUESS_MS * lastSpeed).toLong())
        }
        baseAt = now
        lastSpeed = speed
        return base
    }

    private companion object {
        const val MAX_GUESS_MS = 1_000L
    }
}

/** What a video [driftMs] ahead of the song (behind when negative) does about it. */
internal sealed interface Correction {
    data object Seek : Correction
    data class Speed(val value: Float) : Correction
}

/** Nobody hears the video, so its speed can make up a small drift unnoticed; only a large one is worth a seek. */
internal fun correctionFor(driftMs: Long, songSpeed: Float): Correction = when {
    abs(driftMs) > SEEK_DRIFT_MS -> Correction.Seek
    abs(driftMs) < IGNORED_DRIFT_MS -> Correction.Speed(songSpeed)
    else -> Correction.Speed(songSpeed * (1f - driftMs / 2_000f).coerceIn(0.5f, 1.75f))
}

private const val SEEK_DRIFT_MS = 2_500L
private const val IGNORED_DRIFT_MS = 60L
