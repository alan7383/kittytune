package com.alananasss.kittytune.audio.automix

import kotlin.math.abs

object BeatPhaseLock {

    const val MAX_NUDGE = 0.004f

    const val MAX_NUDGE_SILENT = 0.05f

    fun nudgeAuthority(audibility: Float): Float {
        val a = audibility.coerceIn(0f, 1f)
        return MAX_NUDGE_SILENT + (MAX_NUDGE - MAX_NUDGE_SILENT) * a
    }

    const val LOCK_TOLERANCE_MS = 3.0

    const val SEEK_THRESHOLD_MS = 12.0

    data class Grid(val anchorMs: Long, val periodMs: Double) {
        val isUsable: Boolean get() = periodMs > 1.0

        fun deckAt(positionMs: Long, rate: Float = 1f) = Deck(positionMs, anchorMs, periodMs, rate)

        fun nearestLineMs(positionMs: Long, beatsPerLine: Int = 4): Long {
            val lineMs = periodMs * beatsPerLine
            if (lineMs <= 0.0) return positionMs
            val elapsed = (positionMs - anchorMs).toDouble()
            val nearest = Math.round(elapsed / lineMs)
            return (anchorMs + nearest * lineMs).toLong()
        }

        fun nearestLineWithin(target: Long, beatsPerLine: Int, minMs: Long, maxMs: Long): Long? {
            val lineMs = periodMs * beatsPerLine
            if (lineMs <= 0.0 || minMs > maxMs) return null
            val firstK = Math.ceil((minMs - anchorMs) / lineMs).toLong()
            val lastK = Math.floor((maxMs - anchorMs) / lineMs).toLong()
            if (firstK > lastK) return null
            val k = Math.round((target - anchorMs) / lineMs).coerceIn(firstK, lastK)
            return (anchorMs + k * lineMs).toLong()
        }

        fun nearestBeat(targetMs: Long): Long? {
            if (periodMs <= 0.0) return null
            val steps = Math.round((targetMs - anchorMs) / periodMs)
            val ms = anchorMs + (steps * periodMs).toLong()
            return if (ms < 0L) null else ms
        }

        fun nextBarLineMs(positionMs: Long, beatsPerBar: Int = 4): Long {
            val barMs = periodMs * beatsPerBar
            if (barMs <= 0.0) return positionMs
            val elapsed = (positionMs - anchorMs).toDouble()
            val nextBar = Math.floor(elapsed / barMs) + 1
            return (anchorMs + nextBar * barMs).toLong()
        }

        companion object {
            fun of(anchorMs: Long, bpm: Float): Grid? =
                if (bpm > 1f) Grid(anchorMs, 60_000.0 / bpm) else null
        }
    }

    data class Deck(
        val positionMs: Long,
        val anchorMs: Long,
        val periodMs: Double,
        val rate: Float = 1f,
    ) {
        val isUsable: Boolean get() = periodMs > 1.0 && rate > 0.01f

        fun beatPhaseMs(): Double {
            val elapsed = (positionMs - anchorMs).toDouble()
            return elapsed - Math.floor(elapsed / periodMs) * periodMs
        }

        fun msToNextBeat(): Double = (periodMs - beatPhaseMs()) / rate
    }

    fun phaseErrorMs(outgoing: Deck, incoming: Deck, targetOffsetMs: Double = 0.0): Double {
        if (!outgoing.isUsable || !incoming.isUsable) return 0.0
        val beatWallMs = outgoing.periodMs / outgoing.rate
        if (beatWallMs <= 1.0) return 0.0

        val raw = incoming.msToNextBeat() - outgoing.msToNextBeat()
        return wrapToHalfBeat(raw - targetOffsetMs, beatWallMs)
    }

    fun wrapToHalfBeat(errorMs: Double, beatWallMs: Double): Double {
        if (beatWallMs <= 0.0) return errorMs
        var e = errorMs - Math.floor(errorMs / beatWallMs) * beatWallMs
        if (e > beatWallMs / 2.0) e -= beatWallMs
        return e
    }

    fun correctionSeekMs(errorMs: Double, incoming: Deck): Long =
        Math.round(errorMs * incoming.rate)

    fun nudgeSpeed(
        errorMs: Double,
        windowMs: Long,
        baseSpeed: Float,
        maxNudge: Float = MAX_NUDGE,
    ): Float {
        if (windowMs <= 0L || abs(errorMs) < LOCK_TOLERANCE_MS) return baseSpeed
        val limit = maxNudge.coerceIn(0f, MAX_NUDGE_SILENT).toDouble()
        val fraction = (errorMs / windowMs).coerceIn(-limit, limit)
        return (baseSpeed * (1.0 + fraction)).toFloat()
    }

    fun needsSeek(errorMs: Double): Boolean = abs(errorMs) >= SEEK_THRESHOLD_MS

    fun isLocked(errorMs: Double): Boolean = abs(errorMs) < LOCK_TOLERANCE_MS
}
