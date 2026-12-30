package com.alananasss.kittytune.audio.automix

import com.alananasss.kittytune.data.LyricsCache
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.isLeadVocal
import kotlin.math.max
import kotlin.math.min

object LyricsVocalBridge {

    fun spansForTrack(trackId: Long): List<LongRange> {
        val lines = LyricsCache.getAnyCachedLines(trackId)
        if (lines.isEmpty()) return emptyList()
        return buildSpans(lines)
    }

    fun buildSpans(lines: List<LyricLine>): List<LongRange> {
        val timed = lines
            .filter { it.startTime >= 0L && it.isLeadVocal() }
            .sortedBy { it.startTime }
        if (timed.isEmpty()) return emptyList()
        return timed.mapIndexedNotNull { index, line ->
            val words = line.text.trim()
            if (words.isEmpty() || words.all { it in "♪♫ .…-" }) return@mapIndexedNotNull null
            val nextStart = timed.getOrNull(index + 1)?.startTime ?: Long.MAX_VALUE
            val lastWordEnd = line.words.lastOrNull { !it.isBackground }?.endTime?.takeIf { it > line.startTime }
            val lineEnd = line.endTime.takeIf { it > line.startTime }
            val estimatedEnd = line.startTime + (words.split(' ').size * 330L).coerceIn(2_000L, 7_000L)
            val rawEnd = lastWordEnd ?: lineEnd ?: estimatedEnd
            val clampedEnd = min(rawEnd, nextStart - 80L)
            if (clampedEnd > line.startTime) line.startTime..clampedEnd else null
        }
    }

    fun mergeWithEvidence(
        outTrackId: Long,
        inTrackId: Long,
        outStartMs: Long,
        inStartMs: Long,
        overlapMs: Long,
        inTempoRatio: Float,
        targetBpm: Float,
        outTrackEndMs: Long,
        base: VocalEvidence?,
    ): VocalEvidence? {
        if (overlapMs <= 0L) return base
        val outSpans = spansForTrack(outTrackId)
        val inSpans = spansForTrack(inTrackId)
        if (outSpans.isEmpty() && inSpans.isEmpty()) return base

        val steps = 64
        val dt = overlapMs.toDouble() / steps
        var outHits = 0
        var inHits = 0
        var bothHits = 0
        var curRun = 0
        var maxRun = 0
        fun sings(spans: List<LongRange>, tMs: Double): Boolean =
            spans.any { tMs >= it.first && tMs <= it.last }

        for (i in 0 until steps) {
            val t = (i + 0.5) * dt
            val so = outSpans.isNotEmpty() && sings(outSpans, outStartMs + t)
            val sn = inSpans.isNotEmpty() && sings(inSpans, inStartMs + t * inTempoRatio)
            if (so) outHits++
            if (sn) inHits++
            if (so && sn) {
                bothHits++
                curRun++
                if (curRun > maxRun) maxRun = curRun
            } else {
                curRun = 0
            }
        }

        fun mergeMax(lyricsVal: Float?, baseVal: Float?): Float? = when {
            lyricsVal != null && baseVal != null -> max(lyricsVal, baseVal)
            lyricsVal != null -> lyricsVal
            else -> baseVal
        }
        val lyricsOutFrac = if (outSpans.isNotEmpty()) outHits.toFloat() / steps else null
        val lyricsInFrac = if (inSpans.isNotEmpty()) inHits.toFloat() / steps else null
        val bothKnown = outSpans.isNotEmpty() && inSpans.isNotEmpty()
        val clashSec = maxRun * dt / 1000.0
        val lyricsRunBeats = if (targetBpm > 0f) (clashSec * (targetBpm / 60f)).toInt() else 0
        val lyricsSimMean = if (bothKnown) bothHits.toFloat() / steps else null
        val lyricsSingsOut = outSpans.isNotEmpty() && outSpans.any { it.last >= outTrackEndMs - 2_500L }

        return VocalEvidence(
            outgoing = mergeMax(lyricsOutFrac, base?.outgoing),
            incoming = mergeMax(lyricsInFrac, base?.incoming),
            simultaneousMean = mergeMax(lyricsSimMean, base?.simultaneousMean),
            longestRunBeats = max(lyricsRunBeats, base?.longestRunBeats ?: 0),
            activeFraction = mergeMax(lyricsSimMean, base?.activeFraction),
            coverage = if (bothKnown) 1.0f else base?.coverage,
            outgoingSingsOut = lyricsSingsOut || (base?.outgoingSingsOut == true),
        )
    }
}
