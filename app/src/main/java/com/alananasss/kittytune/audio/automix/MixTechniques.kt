package com.alananasss.kittytune.audio.automix

import kotlin.math.log10

object MixTechniques {

    const val MUFFLE_MAX_ENERGY_DROP_DB = 5f
    const val MUFFLE_MIN_OPENING_MS = 2_000L
    const val MUFFLE_MIN_BODY = 0.3f
    const val MUFFLE_SWAP_VOICE_OUT = 0.5f
    const val MUFFLE_SWAP_VOICE_IN = 0.7f

    const val BEATLESS_PRESENCE = 0.3f
    const val BEAT_ON = 0.5f
    const val BRIDGE_MIN_MS = 4_000L
    const val BRIDGE_MAX_MS = 12_000L
    const val BRIDGE_MAX_SKIP_MS = 16_000L
    private const val STEP_MS = 250L

    val LOOP_BARS = listOf(2, 1)
    const val MAX_LOOP_VOICE = 0.25f
    const val MAX_SKIPPED_OUTRO_MS = 30_000L
    private const val PRESENCE_SCALE = 1.5f

    fun muffleFits(
        needsFilterFired: Boolean,
        tempoSynced: Boolean,
        outBass: List<BassSwapAnalyzer.BassSegment>,
        inBass: List<BassSwapAnalyzer.BassSegment>,
        outVocal: List<VocalActivityAnalyzer.VocalSegment>,
        inVocal: List<VocalActivityAnalyzer.VocalSegment>,
        triggerTimeMs: Long,
        overlapMs: Long,
        inStartMs: Long,
        bpm: Float = 0f,
    ): Boolean {
        if (!needsFilterFired || !tempoSynced) return false
        if (outBass.isEmpty() || inBass.isEmpty()) return false
        val outTypical = BassSwapAnalyzer.typicalLevel(outBass)
        val inTypical = BassSwapAnalyzer.typicalLevel(inBass)
        if (outTypical <= 0f || inTypical <= 0f) return false

        val closeFrom = triggerTimeMs
        val closeTo = triggerTimeMs + (overlapMs * 3) / 4

        val before = meanLevel(outBass, closeFrom - 8_000L, closeFrom) ?: return false
        val after = meanLevel(inBass, inStartMs + overlapMs, inStartMs + overlapMs + 8_000L) ?: return false
        if (before <= 0f) return false
        if (20f * log10(before / after.coerceAtLeast(1e-6f)) > MUFFLE_MAX_ENERGY_DROP_DB) return false

        val opening = meanLevel(inBass, inStartMs, inStartMs + MUFFLE_MIN_OPENING_MS) ?: return false
        if (opening < 0.5f * inTypical) return false

        val body = meanLevel(outBass, closeFrom, closeTo) ?: return false
        if (body < MUFFLE_MIN_BODY * outTypical) return false

        val beatMs = if (bpm > 0f) 60_000f / bpm else overlapMs / 16f
        val leaving = meanVocal(outVocal, closeFrom - beatMs.toLong(), closeFrom) ?: 0f
        val arriving = meanVocal(inVocal, inStartMs, inStartMs + (closeTo - closeFrom)) ?: 0f
        if (leaving >= MUFFLE_SWAP_VOICE_OUT && arriving >= MUFFLE_SWAP_VOICE_IN) return false
        return true
    }

    data class Bridge(val durationMs: Long, val skipMs: Long)

    fun bridgeOverlapMs(
        outBass: List<BassSwapAnalyzer.BassSegment>,
        inBass: List<BassSwapAnalyzer.BassSegment>,
        outEndMs: Long,
        inStartMs: Long,
        bpm: Float,
        outVocal: List<VocalActivityAnalyzer.VocalSegment> = emptyList(),
        inVocal: List<VocalActivityAnalyzer.VocalSegment> = emptyList(),
    ): Bridge? {
        if (outBass.isEmpty() || inBass.isEmpty()) return null
        val outTypical = BassSwapAnalyzer.typicalLevel(outBass)
        val inTypical = BassSwapAnalyzer.typicalLevel(inBass)
        if (outTypical <= 0f || inTypical <= 0f) return null
        val outRun = beatlessRunMs(outBass, outTypical, outEndMs - STEP_MS / 2, outEndMs - BRIDGE_MAX_MS, -STEP_MS)
        val inRun = beatlessRunMs(inBass, inTypical, inStartMs + STEP_MS / 2, inStartMs + BRIDGE_MAX_MS + BRIDGE_MAX_SKIP_MS, STEP_MS)
        val runMs = minOf(outRun, inRun)
        if (runMs < BRIDGE_MIN_MS) return null
        val beatMs = if (bpm > 0f) 60_000f / bpm else 500f
        val beats = (minOf(runMs, BRIDGE_MAX_MS).toFloat() / beatMs).toInt()
        val durationMs = (beats * beatMs).toLong()
        if (durationMs < BRIDGE_MIN_MS) return null
        val skipMs = (inRun - durationMs).coerceIn(0L, BRIDGE_MAX_SKIP_MS)
        if (outVocal.isNotEmpty() && inVocal.isNotEmpty()) {
            val collision = VocalActivityAnalyzer.evidenceFor(
                outSegments = outVocal,
                inSegments = inVocal,
                outStartMs = outEndMs - durationMs,
                inStartMs = inStartMs + skipMs,
                overlapMs = durationMs,
                inTempoRatio = 1f,
                targetBpm = bpm,
                outTrackEndMs = outEndMs,
            )
            if ((collision?.longestRunBeats ?: 0) >= 6 ||
                (collision?.simultaneousMean ?: 0f) > 0.35f
            ) return null
        }
        return Bridge(durationMs = durationMs, skipMs = skipMs)
    }

    data class OutgoingLoop(val startMs: Long, val endMs: Long, val beats: Int)

    fun findOutgoingLoop(
        bass: List<BassSwapAnalyzer.BassSegment>,
        vocal: List<VocalActivityAnalyzer.VocalSegment>,
        bpm: Float,
        downbeatAnchorMs: Long,
        trackEndMs: Long,
    ): OutgoingLoop? {
        if (bass.isEmpty() || bpm <= 0f) return null
        val typical = BassSwapAnalyzer.typicalLevel(bass)
        if (typical <= 0f) return null
        val beatMs = 60_000f / bpm
        val barMs = beatMs * 4
        if (barMs <= 0f) return null

        val earliest = trackEndMs - MAX_SKIPPED_OUTRO_MS
        val lastCandidate = trackEndMs - 2 * barMs.toLong()
        var exitMs: Long? = null
        var k = kotlin.math.ceil((earliest - downbeatAnchorMs).toDouble() / barMs.toDouble()).toLong()
        while (downbeatAnchorMs + k * barMs <= lastCandidate) {
            val downbeat = (downbeatAnchorMs + k * barMs).toLong()
            if (downbeat >= earliest) {
                val before = meanPresence(bass, typical, downbeat - barMs.toLong(), downbeat)
                val after = meanPresence(bass, typical, downbeat, downbeat + barMs.toLong())
                val rest = meanPresence(bass, typical, downbeat, trackEndMs)
                if (before >= BEAT_ON && after < BEAT_ON && rest < BEAT_ON) {
                    exitMs = downbeat
                    break
                }
            }
            k++
        }
        val exit = exitMs ?: return null

        for (bars in LOOP_BARS) {
            val beats = bars * 4
            val startMs = exit - (beats * beatMs).toLong()
            if (startMs < 0L) continue
            var steady = true
            for (b in 0 until beats) {
                val at = startMs + (b * beatMs + beatMs / 2f).toLong()
                if (presenceAt(bass, typical, at) < BEAT_ON) {
                    steady = false
                    break
                }
            }
            if (!steady) continue
            var voicePeak = 0f
            var measured = false
            var t = startMs
            while (t < exit) {
                VocalActivityAnalyzer.valueAt(vocal, t.toDouble())?.let { value ->
                    measured = true
                    if (value > voicePeak) voicePeak = value
                }
                t += 100L
            }
            if (measured && voicePeak > MAX_LOOP_VOICE) continue
            return OutgoingLoop(startMs = startMs, endMs = exit, beats = beats)
        }
        return null
    }

    fun findShortOutroLoop(
        bass: List<BassSwapAnalyzer.BassSegment>,
        vocal: List<VocalActivityAnalyzer.VocalSegment>,
        bpm: Float,
        downbeatAnchorMs: Long,
        earliestStartMs: Long,
        trackEndMs: Long,
    ): OutgoingLoop? {
        if (bass.isEmpty() || bpm <= 0f || trackEndMs <= 12_000L) return null
        val typical = BassSwapAnalyzer.typicalLevel(bass)
        if (typical <= 0f) return null
        val beatMs = 60_000f / bpm
        val barMs = beatMs * 4f
        if (barMs <= 0f) return null

        val searchFloor = maxOf(earliestStartMs, trackEndMs - 24_000L)
        for (bars in LOOP_BARS) {
            val beats = bars * 4
            val spanMs = (beats * beatMs).toLong()
            val latestStart = trackEndMs - spanMs - 500L
            if (latestStart < searchFloor) continue
            val kMax = kotlin.math.floor((latestStart - downbeatAnchorMs).toDouble() / barMs.toDouble()).toLong()
            val kMin = kotlin.math.ceil((searchFloor - downbeatAnchorMs).toDouble() / barMs.toDouble()).toLong()
            var k = kMax
            while (k >= kMin) {
                val startMs = (downbeatAnchorMs + k * barMs).toLong()
                val endMs = startMs + spanMs
                if (startMs in searchFloor..latestStart) {
                    var steady = true
                    for (b in 0 until beats) {
                        val at = startMs + (b * beatMs + beatMs / 2f).toLong()
                        if (presenceAt(bass, typical, at) < BEAT_ON) {
                            steady = false
                            break
                        }
                    }
                    if (steady) {
                        var voicePeak = 0f
                        var measured = false
                        var t = startMs
                        while (t < endMs) {
                            VocalActivityAnalyzer.valueAt(vocal, t.toDouble())?.let { value ->
                                measured = true
                                if (value > voicePeak) voicePeak = value
                            }
                            t += 100L
                        }
                        if (!measured || voicePeak <= MAX_LOOP_VOICE) {
                            return OutgoingLoop(startMs = startMs, endMs = endMs, beats = beats)
                        }
                    }
                }
                k--
            }
        }
        return null
    }

    private fun beatlessRunMs(
        bass: List<BassSwapAnalyzer.BassSegment>,
        typical: Float,
        fromMs: Long,
        limitMs: Long,
        stepMs: Long,
    ): Long {
        var run = 0L
        var t = fromMs
        while (if (stepMs > 0) t < limitMs else t > limitMs) {
            val presence = presenceAt(bass, typical, t)
            if (presence >= BEATLESS_PRESENCE) break
            run += kotlin.math.abs(stepMs)
            t += stepMs
        }
        return run
    }

    private fun presenceAt(bass: List<BassSwapAnalyzer.BassSegment>, typical: Float, ms: Long): Float {
        val level = BassSwapAnalyzer.levelAt(bass, ms) ?: return 1f
        return (level / (typical * PRESENCE_SCALE)).coerceIn(0f, 1f)
    }

    private fun meanPresence(bass: List<BassSwapAnalyzer.BassSegment>, typical: Float, fromMs: Long, toMs: Long): Float {
        var total = 0f
        var count = 0
        var t = fromMs + 250L
        while (t < toMs) {
            total += presenceAt(bass, typical, t)
            count++
            t += 500L
        }
        return if (count > 0) total / count else 1f
    }

    private fun meanLevel(segments: List<BassSwapAnalyzer.BassSegment>, fromMs: Long, toMs: Long): Float? {
        var total = 0f
        var count = 0
        var t = fromMs
        while (t < toMs) {
            BassSwapAnalyzer.levelAt(segments, t)?.let {
                total += it
                count++
            }
            t += 100L
        }
        return if (count > 0) total / count else null
    }

    private fun meanVocal(segments: List<VocalActivityAnalyzer.VocalSegment>, fromMs: Long, toMs: Long): Float? {
        var total = 0f
        var count = 0
        var t = fromMs
        while (t < toMs) {
            VocalActivityAnalyzer.valueAt(segments, t.toDouble())?.let {
                total += it
                count++
            }
            t += 100L
        }
        return if (count > 0) total / count else null
    }
}
