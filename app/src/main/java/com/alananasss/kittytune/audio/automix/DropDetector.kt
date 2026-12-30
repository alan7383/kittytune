package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.roundToLong

internal object DropDetector {

    enum class DropLevel(val tier: Int, val tag: String) {
        NONE(0, ""),
        L1_MICRO(1, "L1"),
        L2_GROOVE(2, "L2"),
        L3_MAJOR_DROP(3, "L3"),
    }

    data class DropEvent(
        val timeMs: Long,
        val level: DropLevel,
        val strength: Float,
        val sectionLabel: OnnxSectionTracker.Label?,
    )

    fun sectionAt(sections: List<OnnxSectionTracker.Section>, atMs: Long): OnnxSectionTracker.Section? {
        if (sections.isEmpty()) return null
        return sections.firstOrNull { atMs in it.startMs..it.endMs }
            ?: sections.lastOrNull { it.startMs <= atMs }
    }

    fun classifyBarDrop(
        barTimeMs: Long,
        barDurationMs: Double,
        energySegments: List<BeatAnalyzer.EnergySegment>,
        bassSegments: List<BassSwapAnalyzer.BassSegment>,
        bassTypical: Float,
        silenceSpans: List<LongRange>,
        sections: List<OnnxSectionTracker.Section>,
    ): DropEvent {
        val barSpan = barDurationMs.roundToLong().coerceIn(800L, 4_000L)
        val prevStart = (barTimeMs - barSpan).coerceAtLeast(0L)
        val nextEnd = barTimeMs + barSpan

        val ePrev = meanEnergy(energySegments, prevStart, (barTimeMs - 150L).coerceAtLeast(prevStart))
        val eNow = meanEnergy(energySegments, barTimeMs + 100L, nextEnd)
        val ePeak = BeatAnalyzer.energyLevelAt(energySegments, barTimeMs + 250L) ?: eNow

        val bPrev = meanBassNorm(bassSegments, bassTypical, prevStart, (barTimeMs - 150L).coerceAtLeast(prevStart))
        val bNow = meanBassNorm(bassSegments, bassTypical, barTimeMs + 100L, nextEnd)

        val justAfterSilence = silenceSpans.any { s ->
            val gap = barTimeMs - s.last
            gap in 0L..1_500L
        }
        val secNow = sectionAt(sections, barTimeMs + 400L)
        val secPrev = sectionAt(sections, (barTimeMs - 600L).coerceAtLeast(0L))
        val enteredChorus = secNow != null && secNow.label == OnnxSectionTracker.Label.CHORUS &&
            secNow.confidence >= 0.45f &&
            abs(barTimeMs - secNow.startMs) <= (barSpan * 1.15).roundToLong() &&
            secPrev?.label != OnnxSectionTracker.Label.CHORUS
        val leftIntro = secPrev != null &&
            (secPrev.label == OnnxSectionTracker.Label.INTRO || secPrev.label == OnnxSectionTracker.Label.SILENCE) &&
            secNow != null &&
            secNow.label != OnnxSectionTracker.Label.INTRO &&
            secNow.label != OnnxSectionTracker.Label.SILENCE &&
            secNow.label != OnnxSectionTracker.Label.OUTRO &&
            secNow.confidence >= 0.40f &&
            abs(barTimeMs - secNow.startMs) <= (barSpan * 1.15).roundToLong()

        val eJump = if (eNow != null && ePrev != null) (eNow - ePrev) else 0f
        val bJump = if (bNow != null && bPrev != null) (bNow - bPrev) else 0f
        val aliveE = eNow ?: ePeak

        val isL3 = (
            aliveE != null && aliveE >= 0.70f &&
                (
                    (bNow != null && bNow >= 0.84f && ((bPrev != null && bPrev <= 0.42f) || (ePrev != null && ePrev <= 0.45f) || justAfterSilence)) ||
                    (eJump >= 0.30f && (bNow == null || bNow >= 0.76f)) ||
                    (enteredChorus && (eJump >= 0.16f || bJump >= 0.24f || justAfterSilence))
                )
            )
        if (isL3) {
            val strength = (0.72f + (eJump * 0.45f).coerceIn(0f, 0.22f) + (bJump * 0.25f).coerceIn(0f, 0.16f) +
                if (enteredChorus) 0.12f else 0f).coerceIn(0.70f, 1.15f)
            return DropEvent(barTimeMs, DropLevel.L3_MAJOR_DROP, strength, secNow?.label)
        }

        val isL2 = (
            (bNow != null && bNow >= 0.78f && (bPrev == null || bPrev <= 0.46f) && bJump >= 0.26f && (aliveE == null || aliveE >= 0.50f)) ||
            (aliveE != null && aliveE >= 0.64f && (eJump >= 0.20f || justAfterSilence)) ||
            (leftIntro && (aliveE == null || aliveE >= 0.50f)) ||
            (enteredChorus && (aliveE == null || aliveE >= 0.55f))
            )
        if (isL2) {
            val strength = (0.48f + (eJump * 0.35f).coerceIn(0f, 0.18f) + (bJump * 0.22f).coerceIn(0f, 0.16f) +
                if (leftIntro || enteredChorus) 0.10f else 0f).coerceIn(0.45f, 0.85f)
            return DropEvent(barTimeMs, DropLevel.L2_GROOVE, strength, secNow?.label)
        }

        val isL1 = (
            (aliveE != null && aliveE >= 0.54f && eJump >= 0.13f) ||
            (bNow != null && bNow >= 0.68f && bJump >= 0.18f) ||
            (justAfterSilence && (aliveE == null || aliveE >= 0.42f))
            )
        if (isL1) {
            val strength = (0.24f + (eJump * 0.30f).coerceIn(0f, 0.16f)).coerceIn(0.20f, 0.48f)
            return DropEvent(barTimeMs, DropLevel.L1_MICRO, strength, secNow?.label)
        }

        return DropEvent(barTimeMs, DropLevel.NONE, 0f, secNow?.label)
    }

    fun scanIncomingDrops(
        headAnchorMs: Long,
        barMs: Double,
        maxWindowMs: Long,
        energySegments: List<BeatAnalyzer.EnergySegment>,
        bassSegments: List<BassSwapAnalyzer.BassSegment>,
        silenceSpans: List<LongRange>,
        sections: List<OnnxSectionTracker.Section>,
        maxResults: Int = 4,
    ): List<DropEvent> {
        if (barMs < 400.0 || maxWindowMs <= headAnchorMs) return emptyList()
        if (energySegments.isEmpty() && bassSegments.isEmpty() && sections.isEmpty() && silenceSpans.isEmpty()) {
            return emptyList()
        }
        val bassTyp = if (bassSegments.isNotEmpty()) {
            BassSwapAnalyzer.typicalLevel(bassSegments).coerceAtLeast(0.05f)
        } else 1f

        val found = ArrayList<DropEvent>()
        var barT = headAnchorMs + barMs.roundToLong()
        while (barT <= maxWindowMs) {
            val ev = classifyBarDrop(
                barTimeMs = barT,
                barDurationMs = barMs,
                energySegments = energySegments,
                bassSegments = bassSegments,
                bassTypical = bassTyp,
                silenceSpans = silenceSpans,
                sections = sections,
            )
            if (ev.level != DropLevel.NONE) {
                found.add(ev)
            }
            barT += barMs.roundToLong()
        }
        if (found.isEmpty()) return emptyList()

        val minSpacingMs = (barMs * 1.8).roundToLong()
        val sorted = found.sortedWith(
            compareByDescending<DropEvent> { it.level.tier }
                .thenByDescending { it.strength }
                .thenBy { it.timeMs },
        )
        val picked = ArrayList<DropEvent>(maxResults)
        for (cand in sorted) {
            if (picked.none { abs(it.timeMs - cand.timeMs) < minSpacingMs }) {
                picked.add(cand)
                if (picked.size >= maxResults) break
            }
        }
        return picked
    }

    fun sectionExitScore(
        sections: List<OnnxSectionTracker.Section>,
        triggerMs: Long,
        overlapMs: Long,
        barMs: Double,
        chorusDropMode: Boolean,
    ): Pair<Float, String?> {
        if (sections.isEmpty()) return 0f to null
        val tolMs = (barMs * 1.25).roundToLong().coerceIn(1_200L, 4_500L)
        val exitEndMs = triggerMs + overlapMs

        val chorusEndHit = sections.lastOrNull { s ->
            s.label == OnnxSectionTracker.Label.CHORUS && s.confidence >= 0.42f &&
                (abs(triggerMs - s.endMs) <= tolMs || abs(exitEndMs - s.endMs) <= tolMs)
        }
        if (chorusEndHit != null) {
            val bonus = if (chorusDropMode) 0.46f else 0.28f
            return bonus to "chorus-end"
        }

        val outroStartHit = sections.lastOrNull { s ->
            (s.label == OnnxSectionTracker.Label.OUTRO || s.label == OnnxSectionTracker.Label.SILENCE) &&
                s.confidence >= 0.42f &&
                abs(triggerMs - s.startMs) <= tolMs
        }
        if (outroStartHit != null) {
            val bonus = if (chorusDropMode) 0.30f else 0.34f
            return bonus to "outro"
        }

        val midChorus = sections.firstOrNull { s ->
            s.label == OnnxSectionTracker.Label.CHORUS && s.confidence >= 0.55f &&
                triggerMs > s.startMs + tolMs && exitEndMs < s.endMs - tolMs
        }
        if (midChorus != null) {
            val pen = if (chorusDropMode) -0.18f else -0.32f
            return pen to null
        }

        val inBridgeBeforeChorus = sections.withIndex().any { (idx, s) ->
            s.label == OnnxSectionTracker.Label.BRIDGE && s.confidence >= 0.50f &&
                triggerMs in s.startMs..s.endMs &&
                sections.drop(idx + 1).any { it.label == OnnxSectionTracker.Label.CHORUS && it.confidence >= 0.45f }
        }
        if (inBridgeBeforeChorus) {
            return -0.26f to null
        }

        return 0f to null
    }

    fun sectionEntryScore(
        sections: List<OnnxSectionTracker.Section>,
        entryMs: Long,
        barMs: Double,
        chorusDropMode: Boolean,
    ): Pair<Float, String?> {
        if (sections.isEmpty()) return 0f to null
        val tolMs = (barMs * 1.25).roundToLong().coerceIn(1_200L, 4_500L)
        val sec = sectionAt(sections, entryMs + 350L) ?: return 0f to null

        if (sec.label == OnnxSectionTracker.Label.OUTRO || sec.label == OnnxSectionTracker.Label.SILENCE) {
            return (if (sec.confidence >= 0.45f) -0.60f else -0.25f) to null
        }
        if (sec.label == OnnxSectionTracker.Label.CHORUS && sec.confidence >= 0.45f && abs(entryMs - sec.startMs) <= tolMs) {
            return (if (chorusDropMode) 0.36f else 0.16f) to "chorus-in"
        }
        val prevSec = sectionAt(sections, (entryMs - 700L).coerceAtLeast(0L))
        if ((prevSec?.label == OnnxSectionTracker.Label.INTRO || prevSec?.label == OnnxSectionTracker.Label.SILENCE) &&
            sec.label != OnnxSectionTracker.Label.INTRO &&
            sec.confidence >= 0.40f &&
            abs(entryMs - sec.startMs) <= tolMs
        ) {
            return (if (chorusDropMode) 0.28f else 0.22f) to "body-in"
        }
        if (chorusDropMode && sec.label == OnnxSectionTracker.Label.INTRO && sec.confidence >= 0.55f &&
            sections.any { it.startMs > sec.endMs - 500L && it.label != OnnxSectionTracker.Label.INTRO && it.label != OnnxSectionTracker.Label.SILENCE }
        ) {
            return -0.24f to null
        }
        return 0f to null
    }

    private fun meanEnergy(segments: List<BeatAnalyzer.EnergySegment>, fromMs: Long, toMs: Long): Float? {
        if (segments.isEmpty() || toMs < fromMs) return null
        var sum = 0f
        var count = 0
        var t = fromMs
        val step = ((toMs - fromMs) / 4L).coerceIn(150L, 450L)
        while (t <= toMs) {
            BeatAnalyzer.energyLevelAt(segments, t)?.let { sum += it; count++ }
            t += step
        }
        return if (count > 0) sum / count else null
    }

    private fun meanBassNorm(segments: List<BassSwapAnalyzer.BassSegment>, typ: Float, fromMs: Long, toMs: Long): Float? {
        if (segments.isEmpty() || toMs < fromMs) return null
        var sum = 0f
        var count = 0
        var t = fromMs
        val step = ((toMs - fromMs) / 4L).coerceIn(150L, 450L)
        while (t <= toMs) {
            BassSwapAnalyzer.levelAt(segments, t)?.let { sum += (it / typ).coerceIn(0f, 1.5f); count++ }
            t += step
        }
        return if (count > 0) sum / count else null
    }
}
