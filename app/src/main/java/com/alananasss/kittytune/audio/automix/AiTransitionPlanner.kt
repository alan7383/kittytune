package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin

internal object AiTransitionPlanner {

    data class AiPlan(
        val style: MixTransitionPresets.MixTransitionStyle,
        val lengthBeats: Int,
        val overlapMs: Long,
        val triggerTimeMs: Long,
        val incomingStartMs: Long,
        val entryOffsetBars: Int,
        val vocalYield: Float,
        val clashBeats: Float,
        val reason: String,
    )

    data class Input(
        val outBpm: Float,
        val inBpm: Float,
        val keyFit: KeyHarmony.Fit?,
        val outEnergy: Float?,
        val inEnergy: Float?,
        val outPeriodMs: Double,
        val inPeriodMs: Double,
        val tempoRatio: Float,
        val tempoStretchViable: Boolean = true,
        val outTailAnchorMs: Long = 0L,
        val inHeadAnchorMs: Long = 0L,
        val earliestLegalTriggerMs: Long = 0L,
        val baseMixOutMs: Long? = null,
        val baseOverlapMs: Long,
        val baseIncomingStartMs: Long,
        val allowAutoEntry: Boolean = true,
        val nextDurationMs: Long,
        val naturalEndMs: Long,
        val outVocalSegments: List<VocalActivityAnalyzer.VocalSegment>,
        val inVocalSegments: List<VocalActivityAnalyzer.VocalSegment>,
        val outLyricsSpans: List<LongRange>,
        val inLyricsSpans: List<LongRange>,
        val outEnergySegments: List<BeatAnalyzer.EnergySegment> = emptyList(),
        val inEnergySegments: List<BeatAnalyzer.EnergySegment> = emptyList(),
        val outBassSegments: List<BassSwapAnalyzer.BassSegment> = emptyList(),
        val inBassSegments: List<BassSwapAnalyzer.BassSegment> = emptyList(),
        val inSilenceSpans: List<LongRange> = emptyList(),
        val outSilenceSpans: List<LongRange> = emptyList(),
        val outSections: List<OnnxSectionTracker.Section> = emptyList(),
        val inSections: List<OnnxSectionTracker.Section> = emptyList(),
        val styleSimilarity: Float? = null,
        val mixCharacter: Int = AutomixEngineConfig.CHARACTER_BALANCED,
        val allowCreativeFx: Boolean = true,
        val vocalGuardLevel: Int = AutomixEngineConfig.VOCAL_GUARD_STANDARD,
        val allowDropEntry: Boolean = true,
        val vibeWeight: Float = 1f,
        val overlapBias: Int = AutomixEngineConfig.OVERLAP_BIAS_AUTO,
        val maxTempoDelta: Float = 0.08f,
        val recentStyles: List<MixTransitionPresets.MixTransitionStyle> = emptyList(),
        val chorusDropMode: Boolean = false,
    )

    private const val CLASH_PER_BEAT = 0.50f
    private const val YIELD_COST = 0.30f
    private const val MAX_ENTRY_BARS = 4
    private const val MAX_OUTRO_SEARCH_MS = 22_000L
    private const val MEASURED_TAIL_WINDOW_MS = 24_000L
    private const val MAX_EXIT_CANDIDATES = 10
    private const val MAX_CHORUS_EXIT_CANDIDATES = 16
    private const val MAX_ENTRY_CANDIDATES = 10
    private const val MAX_CHORUS_ENTRY_CANDIDATES = 14
    private const val MAX_CHORUS_OUTRO_SEARCH_MS = 48_000L
    private const val MIN_OVERLAP_MS = 4_000L
    private const val MIN_FX_OVERLAP_MS = 2_400L
    private const val MAX_OVERLAP_MS = 20_000L
    private const val AUDIBLE_BODY_ENERGY = 0.22f
    private const val FREE_TAIL_DISCARD_SEC = 5f
    private const val FREE_TAIL_DISCARD_SEC_CHORUS = 34f

    private val CANDIDATE_STYLES = listOf(
        MixTransitionPresets.MixTransitionStyle.BLEND,
        MixTransitionPresets.MixTransitionStyle.FADE,
        MixTransitionPresets.MixTransitionStyle.RISE,
        MixTransitionPresets.MixTransitionStyle.WAVE,
        MixTransitionPresets.MixTransitionStyle.DISSOLVE,
        MixTransitionPresets.MixTransitionStyle.SLAM,
        MixTransitionPresets.MixTransitionStyle.MUFFLE,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
        MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
        MixTransitionPresets.MixTransitionStyle.DUB_THROW,
        MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
        MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF,
        MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
    )

    private val LENGTH_LADDER = intArrayOf(4, 8, 12, 16, 24, 32)
    private val STANDARD_LENGTH_LADDER = intArrayOf(4, 8, 16, 24, 32)

    fun plan(input: Input): AiPlan? {
        if (input.outPeriodMs <= 0.0 || input.naturalEndMs <= 4_000L) return null
        val tempoDelta = tempoDelta(input.outBpm, input.inBpm)
        val beatMatched = input.inBpm > 0f && input.tempoStretchViable && abs(tempoDelta) <= input.maxTempoDelta.coerceIn(0.04f, 0.20f)
        val energyGap = energyGap(input)
        val continuity = continuity(input, beatMatched)
        val outBarMs = (input.outPeriodMs * 4.0).coerceAtLeast(500.0)
        val inBarMs = if (input.inPeriodMs > 0.0) (input.inPeriodMs * 4.0).coerceAtLeast(500.0) else outBarMs

        val vocalPair = averageVoice(
            input.outVocalSegments,
            (input.naturalEndMs - 30_000L).coerceAtLeast(0L).toDouble(),
            input.naturalEndMs.toDouble(),
        ) * averageVoice(input.inVocalSegments, 0.0, 60_000.0)

        val entryPlan = generateEntryCandidates(input, inBarMs)
        val entries = entryPlan.candidates
        if (entries.isEmpty()) return null
        val preferredBaseEntry = entryPlan.preferredBaseEntry
        val hasIntroSkip = entryPlan.hasIntroSkip

        val hasEnergyCurves = input.outEnergySegments.isNotEmpty() && input.inEnergySegments.isNotEmpty()
        val hasBassCurves = input.outBassSegments.isNotEmpty() && input.inBassSegments.isNotEmpty()
        val inBassTypGlobal = if (input.inBassSegments.isNotEmpty()) {
            BassSwapAnalyzer.typicalLevel(input.inBassSegments).coerceAtLeast(0.05f)
        } else 1f
        val entryDrops = HashMap<Long, DropDetector.DropEvent>(entries.size * 2)
        for (eMs in entries) {
            entryDrops[eMs] = DropDetector.classifyBarDrop(
                barTimeMs = eMs,
                barDurationMs = inBarMs,
                energySegments = input.inEnergySegments,
                bassSegments = input.inBassSegments,
                bassTypical = inBassTypGlobal,
                silenceSpans = input.inSilenceSpans,
                sections = input.inSections,
            )
        }

        var best: AiPlan? = null
        var bestScore = Float.NEGATIVE_INFINITY

        for (length in LENGTH_LADDER) {
            val nominalOverlapMs = (length * input.outPeriodMs).toLong()
            if (nominalOverlapMs < MIN_FX_OVERLAP_MS || nominalOverlapMs > MAX_OVERLAP_MS) continue
            val eligibleStyles = CANDIDATE_STYLES.filter { style ->
                length in lengthsFor(style) &&
                    (input.allowCreativeFx || !isCreativeFxStyle(style)) &&
                    nominalOverlapMs >= minOverlapMsFor(style)
            }
            if (eligibleStyles.isEmpty()) continue

            val exits = generateExitCandidates(input, nominalOverlapMs, outBarMs)
            for (triggerMs in exits) {
                val overlapMs = minOf(nominalOverlapMs, (input.naturalEndMs - 500L - triggerMs).coerceAtLeast(1_500L))
                val exitEndMs = triggerMs + overlapMs
                val audibleAfterSec = audibleBodyAfterSeconds(input.outEnergySegments, exitEndMs, input.naturalEndMs)
                val freeTailSec = if (input.chorusDropMode) FREE_TAIL_DISCARD_SEC_CHORUS else FREE_TAIL_DISCARD_SEC
                val tailPenalty = if (audibleAfterSec <= freeTailSec) 0f
                else ((audibleAfterSec - freeTailSec) / 14f).coerceIn(0f, 1.8f)

                val outVoiceCut = outgoingVoiceCutRisk(
                    input.outVocalSegments, input.outLyricsSpans, triggerMs, exitEndMs,
                )
                val vocalsNearExit = outVoiceCut > 0.35f

                val phraseMs = outBarMs * 4.0
                val rawRem = abs((triggerMs - input.outTailAnchorMs) % phraseMs)
                val phraseErr = minOf(rawRem, phraseMs - rawRem)
                val phraseBonus = if (phraseErr <= 120.0) 0.08f else 0f

                val outCrossSilence = input.outSilenceSpans.any { s ->
                    val intersect = minOf(s.last, exitEndMs) - maxOf(s.first, triggerMs)
                    intersect >= 150L
                }

                val outStartEnergy = BeatAnalyzer.energyLevelAt(input.outEnergySegments, triggerMs)
                val outEndEnergy = BeatAnalyzer.energyLevelAt(input.outEnergySegments, (exitEndMs - 250L).coerceAtLeast(triggerMs))
                val outBassTyp = if (input.chorusDropMode && input.outBassSegments.isNotEmpty()) {
                    BassSwapAnalyzer.typicalLevel(input.outBassSegments).coerceAtLeast(0.05f)
                } else 1f
                val outStartBassNorm = if (input.chorusDropMode && input.outBassSegments.isNotEmpty()) {
                    BassSwapAnalyzer.levelAt(input.outBassSegments, triggerMs)?.let { (it / outBassTyp).coerceIn(0f, 1.5f) }
                } else null
                val chorusExitBonus = if (input.chorusDropMode) {
                    val highEnergyExit = (outStartEnergy != null && outStartEnergy >= 0.56f) ||
                        (outStartBassNorm != null && outStartBassNorm >= 0.65f)
                    val deadOutroExit = outStartEnergy != null && outStartEnergy < 0.35f
                    val afterDrop = if (outStartEnergy != null) {
                        val afterE = BeatAnalyzer.energyLevelAt(input.outEnergySegments, (exitEndMs + 1_200L).coerceAtMost(input.naturalEndMs))
                        afterE != null && outStartEnergy - afterE >= 0.14f
                    } else false
                    when {
                        highEnergyExit && afterDrop -> 0.50f
                        highEnergyExit -> 0.34f
                        deadOutroExit -> -0.35f
                        else -> 0f
                    }
                } else 0f

                for (entryMs in entries) {
                    val spanTo = entryMs + (overlapMs.toDouble() * input.tempoRatio).toLong() + 300L
                    val entryInSilence = input.inSilenceSpans.any { s -> entryMs >= s.first && entryMs <= s.last }
                    val crossInSilence = input.inSilenceSpans.any { s ->
                        val intersect = minOf(s.last, spanTo) - maxOf(s.first, entryMs)
                        intersect >= 150L
                    }
                    val inSilencePenalty = (if (entryInSilence) 2.5f else 0f) +
                        (if (crossInSilence && !entryInSilence) 1.8f else 0f)

                    val inVoiceCut = incomingVoiceCutRisk(input.inVocalSegments, input.inLyricsSpans, entryMs)

                    val clash = vocalClash(
                        outSegments = input.outVocalSegments,
                        inSegments = input.inVocalSegments,
                        outLyrics = input.outLyricsSpans,
                        inLyrics = input.inLyricsSpans,
                        triggerMs = triggerMs,
                        entryMs = entryMs,
                        overlapMs = overlapMs,
                        tempoRatio = input.tempoRatio,
                        outPeriodMs = input.outPeriodMs,
                    )

                    var minCombOverlap = 1f
                    var minCombDrop = 1f
                    if (hasEnergyCurves) {
                        for (idx in 0 until 8) {
                            val frac = (idx + 0.5f) / 8f
                            val oe = BeatAnalyzer.energyLevelAt(
                                input.outEnergySegments, triggerMs + (frac * overlapMs).toLong(),
                            )
                            val ie = BeatAnalyzer.energyLevelAt(
                                input.inEnergySegments, entryMs + (frac * overlapMs * input.tempoRatio).toLong(),
                            )
                            if (oe != null && ie != null) {
                                val comb = cos(frac * PI / 2.0).toFloat() * oe + sin(frac * PI / 2.0).toFloat() * ie
                                if (comb < minCombOverlap) minCombOverlap = comb
                                val dropE = if (frac < 0.85f) oe else ie
                                if (dropE < minCombDrop) minCombDrop = dropE
                            }
                        }
                    }

                    val inStartEnergy = BeatAnalyzer.energyLevelAt(input.inEnergySegments, entryMs)
                    val inEndEnergy = BeatAnalyzer.energyLevelAt(
                        input.inEnergySegments,
                        (entryMs + (overlapMs.toDouble() * input.tempoRatio).toLong() - 250L).coerceAtLeast(entryMs),
                    )
                    val releaseBonus = if (outStartEnergy != null && outEndEnergy != null &&
                        inStartEnergy != null && inEndEnergy != null &&
                        outEndEnergy <= outStartEnergy + 0.05f &&
                        inEndEnergy >= inStartEnergy - 0.05f
                    ) 0.12f else 0f

                    val beatFlowScore = if (hasBassCurves && beatMatched) {
                        beatFlowBonus(
                            outBass = input.outBassSegments,
                            inBass = input.inBassSegments,
                            triggerMs = triggerMs,
                            entryMs = entryMs,
                            overlapMs = overlapMs,
                            tempoRatio = input.tempoRatio,
                        )
                    } else 0f

                    val inStartBassNorm = if (input.inBassSegments.isNotEmpty()) {
                        BassSwapAnalyzer.levelAt(input.inBassSegments, entryMs + 250L)?.let { (it / inBassTypGlobal).coerceIn(0f, 1.5f) }
                    } else null
                    val dropEvent = if (!entryInSilence && !crossInSilence) {
                        entryDrops[entryMs] ?: DropDetector.DropEvent(entryMs, DropDetector.DropLevel.NONE, 0f, null)
                    } else {
                        DropDetector.DropEvent(entryMs, DropDetector.DropLevel.NONE, 0f, null)
                    }
                    val isDropEntry = dropEvent.level != DropDetector.DropLevel.NONE
                    val dropInBonus = if (input.allowDropEntry && isDropEntry) {
                        when (dropEvent.level) {
                            DropDetector.DropLevel.L3_MAJOR_DROP -> if (input.chorusDropMode) 0.78f else 0.42f
                            DropDetector.DropLevel.L2_GROOVE -> if (input.chorusDropMode) 0.52f else 0.28f
                            DropDetector.DropLevel.L1_MICRO -> if (input.chorusDropMode) 0.28f else 0.14f
                            DropDetector.DropLevel.NONE -> 0f
                        }
                    } else 0f
                    val (secExitBonus, secExitTag) = DropDetector.sectionExitScore(
                        sections = input.outSections,
                        triggerMs = triggerMs,
                        overlapMs = overlapMs,
                        barMs = outBarMs,
                        chorusDropMode = input.chorusDropMode,
                    )
                    val (secEntryBonus, secEntryTag) = DropDetector.sectionEntryScore(
                        sections = input.inSections,
                        entryMs = entryMs,
                        barMs = inBarMs,
                        chorusDropMode = input.chorusDropMode,
                    )
                    val quietIntroPenalty = if (inStartEnergy != null && inStartEnergy < 0.50f) {
                        if (input.chorusDropMode) 0.55f else 0.35f
                    } else 0f

                    val vocalPocketBonus = if (clash.beats <= (if (input.chorusDropMode) 1.2f else 0.6f) && !entryInSilence && !crossInSilence) {
                        val outHasVocals = averageVoice(input.outVocalSegments, triggerMs.toDouble(), exitEndMs.toDouble()) >= 0.36f ||
                            input.outLyricsSpans.any { it.last >= triggerMs && it.first <= exitEndMs }
                        val inEndMapped = entryMs + (overlapMs * input.tempoRatio).toLong()
                        val inTailStart = entryMs + (overlapMs * 0.72 * input.tempoRatio).toLong()
                        val inTailEnd = inEndMapped + 2_200L
                        val inVocalsFollow = singsInRange(input.inVocalSegments, input.inLyricsSpans, inTailStart, inTailEnd, 0.52f)
                        val inBeatAlive = (inStartEnergy == null || inStartEnergy >= 0.44f) &&
                            (inStartBassNorm == null || inStartBassNorm >= 0.42f)
                        when {
                            outHasVocals && inVocalsFollow && inBeatAlive ->
                                if (input.chorusDropMode) 0.65f else 0.42f
                            outHasVocals && inBeatAlive && clash.beats <= 0.4f ->
                                if (input.chorusDropMode) 0.30f else 0.16f
                            else -> 0f
                        }
                    } else 0f

                    val skipWeight = if (input.chorusDropMode) 0.14f else 0.42f
                    val skipPenalty = skipWeight * ((entryMs - preferredBaseEntry).coerceAtLeast(0L).toFloat() / 30_000f).coerceIn(0f, 1f)
                    val preMixInPenalty = if (hasIntroSkip && entryMs < preferredBaseEntry) {
                        if (input.chorusDropMode) 0.95f else 0.55f
                    } else 0f
                    val entryOffsetBars = ((entryMs - input.inHeadAnchorMs) / inBarMs).roundToLong().toInt().coerceAtLeast(0)

                    for (style in eligibleStyles) {
                        val sFit = styleFit(
                            style = style,
                            input = input,
                            tempoDelta = tempoDelta,
                            beatMatched = beatMatched,
                            energyGap = energyGap,
                            vocalsNearExit = vocalsNearExit,
                            vocalPair = vocalPair,
                            clashBeats = clash.beats,
                        )
                        if (sFit <= -5f) continue

                        val lFit = lengthFit(
                            style = style,
                            length = length,
                            continuity = continuity,
                            energyGap = energyGap,
                            keyFit = input.keyFit,
                            outPeriodMs = input.outPeriodMs,
                            baseOverlapMs = input.baseOverlapMs,
                            overlapBias = input.overlapBias,
                        ) + if (input.chorusDropMode && beatMatched && clash.beats <= 1.2f && !entersAtEnd(style)) {
                            when (length) {
                                16 -> 0.36f
                                24 -> 0.28f
                                8 -> -0.18f
                                else -> 0f
                            }
                        } else 0f
                        val energyBreakBonus = if (isDropEntry && (input.chorusDropMode || dropEvent.level == DropDetector.DropLevel.L3_MAJOR_DROP)) {
                            val l3Boost = if (dropEvent.level == DropDetector.DropLevel.L3_MAJOR_DROP) 0.14f else 0f
                            when {
                                style == MixTransitionPresets.MixTransitionStyle.LOOP && beatMatched -> 0.34f + l3Boost
                                !beatMatched -> when (style) {
                                    MixTransitionPresets.MixTransitionStyle.ECHO_OUT -> 0.22f + l3Boost * 0.5f
                                    MixTransitionPresets.MixTransitionStyle.DUB_THROW -> 0.24f + l3Boost
                                    MixTransitionPresets.MixTransitionStyle.SLAM -> 0.22f + l3Boost
                                    MixTransitionPresets.MixTransitionStyle.DISSOLVE -> 0.22f
                                    MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> 0.20f
                                    else -> 0f
                                }
                                else -> 0f
                            }
                        } else 0f

                        val isDrop = entersAtEnd(style)
                        val minComb = if (isDrop) minCombDrop else minCombOverlap
                        val dipPenalty = if (hasEnergyCurves && minComb < 0.30f) {
                            ((0.30f - minComb) / 0.30f) * 1.4f
                        } else 0f
                        val outSilencePenalty = if (outCrossSilence) (if (isDrop) 1.8f else 0.7f) else 0f

                        val vocalScale = when (input.vocalGuardLevel) {
                            AutomixEngineConfig.VOCAL_GUARD_RELAXED -> 0.55f
                            AutomixEngineConfig.VOCAL_GUARD_STRICT -> 1.65f
                            else -> 1.0f
                        }
                        val outVoicePenalty = outVoiceCut * vocalScale * when (style) {
                            MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF,
                            MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> 0.14f
                            MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
                            MixTransitionPresets.MixTransitionStyle.DISSOLVE -> 0.20f
                            else -> 0.45f
                        }
                        val inVoicePenalty = inVoiceCut * 0.55f * vocalScale

                        val clashUnit = CLASH_PER_BEAT * vocalScale
                        var clashScore = clash.beats * clashUnit
                        var yield = 1f
                        if (clashScore > 0.08f && !isDrop) {
                            val yielding = (clash.sharedShare / 0.5f).coerceIn(0.35f, 1f)
                            val yieldClash = clash.beats * (1f - 0.6f * yielding) * clashUnit + YIELD_COST
                            if (yieldClash < clashScore) {
                                clashScore = yieldClash
                                yield = yielding
                            }
                        }

                        val total = sFit + lFit + phraseBonus + releaseBonus + beatFlowScore +
                            dropInBonus + chorusExitBonus + secExitBonus + secEntryBonus +
                            vocalPocketBonus + energyBreakBonus -
                            tailPenalty - dipPenalty - inSilencePenalty - outSilencePenalty -
                            outVoicePenalty - inVoicePenalty - clashScore - skipPenalty -
                            preMixInPenalty - quietIntroPenalty

                        if (total > bestScore + 1e-4f ||
                            (abs(total - bestScore) <= 1e-4f && betterTieBreak(style, length, triggerMs, entryMs, best))
                        ) {
                            bestScore = total
                            best = AiPlan(
                                style = style,
                                lengthBeats = length,
                                overlapMs = overlapMs,
                                triggerTimeMs = triggerMs,
                                incomingStartMs = entryMs,
                                entryOffsetBars = entryOffsetBars,
                                vocalYield = yield,
                                clashBeats = clash.beats,
                                reason = buildReason(
                                    style = style,
                                    length = length,
                                    triggerMs = triggerMs,
                                    entryMs = entryMs,
                                    tempoDelta = tempoDelta,
                                    keyFit = input.keyFit,
                                    clashBeats = clash.beats,
                                    yield = yield,
                                    score = total,
                                    styleSimilarity = input.styleSimilarity,
                                    chorusDropMode = input.chorusDropMode,
                                    dropLevel = dropEvent.level,
                                    secExitTag = secExitTag,
                                    secEntryTag = secEntryTag,
                                ),
                            )
                        }
                    }
                }
            }
        }
        return best
    }


    private fun generateExitCandidates(input: Input, overlapMs: Long, outBarMs: Double): List<Long> {
        val earliest = input.earliestLegalTriggerMs.coerceAtLeast(0L)
        val maxTrigger = input.naturalEndMs - overlapMs - 500L
        if (maxTrigger < earliest) {
            val lateMax = (input.naturalEndMs - 3_500L).coerceAtLeast(earliest)
            val k = ceil((earliest - input.outTailAnchorMs) / outBarMs).toLong()
            val snapped = (input.outTailAnchorMs + k * outBarMs).roundToLong().coerceIn(earliest, lateMax)
            return listOf(snapped)
        }
        if (!input.chorusDropMode) {
            val styleSearchCapMs = minOf(MAX_OUTRO_SEARCH_MS, maxOf(10_000L, overlapMs * 2L))
            val pctFloor = (input.naturalEndMs * 0.84).toLong().coerceAtMost(maxTrigger)
            val measuredTailFloor = (input.naturalEndMs - MEASURED_TAIL_WINDOW_MS).coerceAtMost(maxTrigger)
            val minTrigger = maxOf(earliest, maxTrigger - styleSearchCapMs, measuredTailFloor, pctFloor)
            val kStart = ceil((minTrigger - input.outTailAnchorMs) / outBarMs).toLong()
            val kEnd = floor((maxTrigger - input.outTailAnchorMs) / outBarMs).toLong()
            val bars = ArrayList<Long>()
            var k = kStart
            while (k <= kEnd) {
                val cand = (input.outTailAnchorMs + k * outBarMs).roundToLong()
                if (cand in minTrigger..maxTrigger) bars.add(cand)
                k++
            }
            if (bars.isEmpty()) return listOf(maxTrigger)
            if (bars.size <= MAX_EXIT_CANDIDATES) return bars

            val picked = LinkedHashSet<Long>()
            for (idx in bars.indices step 2) picked.add(bars[idx])
            picked.add(bars.last())
            input.baseMixOutMs?.let { hint ->
                bars.minByOrNull { abs(it - hint) }?.let { picked.add(it) }
            }
            for (sec in input.outSections) {
                if (sec.confidence < 0.42f) continue
                val anchor = when (sec.label) {
                    OnnxSectionTracker.Label.CHORUS -> sec.endMs
                    OnnxSectionTracker.Label.OUTRO,
                    OnnxSectionTracker.Label.SILENCE -> sec.startMs
                    else -> continue
                }
                if (anchor in (minTrigger - outBarMs.roundToLong())..(maxTrigger + outBarMs.roundToLong())) {
                    bars.minByOrNull { abs(it - anchor) }?.let { picked.add(it) }
                }
            }
            return picked.sorted().takeLast(MAX_EXIT_CANDIDATES)
        }

        val minChorusFloor = (input.naturalEndMs * 0.72).toLong().coerceAtMost(maxTrigger)
        val minTrigger = maxOf(earliest, maxTrigger - MAX_CHORUS_OUTRO_SEARCH_MS, minChorusFloor)
        val kStart = ceil((minTrigger - input.outTailAnchorMs) / outBarMs).toLong()
        val kEnd = floor((maxTrigger - input.outTailAnchorMs) / outBarMs).toLong()
        val bars = ArrayList<Long>()
        var k = kStart
        while (k <= kEnd) {
            val cand = (input.outTailAnchorMs + k * outBarMs).roundToLong()
            if (cand in minTrigger..maxTrigger) bars.add(cand)
            k++
        }
        if (bars.isEmpty()) return listOf(maxTrigger)
        if (bars.size <= MAX_CHORUS_EXIT_CANDIDATES) return bars

        val picked = LinkedHashSet<Long>()
        for (sec in input.outSections) {
            if (sec.confidence < 0.42f) continue
            val anchor = when (sec.label) {
                OnnxSectionTracker.Label.CHORUS -> sec.endMs
                OnnxSectionTracker.Label.OUTRO,
                OnnxSectionTracker.Label.SILENCE -> sec.startMs
                else -> continue
            }
            if (anchor in (minTrigger - outBarMs.roundToLong())..(maxTrigger + outBarMs.roundToLong())) {
                val idx = bars.indices.minByOrNull { abs(bars[it] - anchor) }
                if (idx != null) {
                    bars.getOrNull(idx)?.let { picked.add(it) }
                    bars.getOrNull(idx - 1)?.let { picked.add(it) }
                }
            }
        }
        input.baseMixOutMs?.let { hint ->
            val idx = bars.indices.minByOrNull { abs(bars[it] - hint) }
            if (idx != null) {
                for (d in -2..1) bars.getOrNull(idx + d)?.let { picked.add(it) }
            }
        }
        if (input.outEnergySegments.isNotEmpty()) {
            var bestDropIdx = -1
            var bestDropDelta = 0.14f
            for (i in bars.indices) {
                val eBefore = BeatAnalyzer.energyLevelAt(input.outEnergySegments, bars[i]) ?: continue
                val eAfter = BeatAnalyzer.energyLevelAt(input.outEnergySegments, (bars[i] + overlapMs).coerceAtMost(input.naturalEndMs)) ?: continue
                val delta = eBefore - eAfter
                if (eBefore >= 0.55f && delta > bestDropDelta) {
                    bestDropDelta = delta
                    bestDropIdx = i
                }
            }
            if (bestDropIdx >= 0) {
                picked.add(bars[bestDropIdx])
                bars.getOrNull(bestDropIdx - 1)?.let { picked.add(it) }
            }
        }
        val stride = maxOf(2, bars.size / (MAX_CHORUS_EXIT_CANDIDATES - picked.size).coerceAtLeast(4))
        for (idx in bars.indices step stride) picked.add(bars[idx])
        picked.add(bars.last())
        return picked.sorted().take(MAX_CHORUS_EXIT_CANDIDATES)
    }

    private data class EntryCandidates(
        val candidates: List<Long>,
        val preferredBaseEntry: Long,
        val hasIntroSkip: Boolean,
    )

    private fun generateEntryCandidates(input: Input, inBarMs: Double): EntryCandidates {
        val lastLegal = ((input.nextDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE) - 1_500L).coerceAtLeast(0L)
        if (!input.allowAutoEntry) {
            val fixed = input.baseIncomingStartMs.coerceIn(0L, lastLegal)
            return EntryCandidates(listOf(fixed), fixed, false)
        }
        val headAnchor = input.inHeadAnchorMs.coerceAtLeast(0L)
        val maxWindow = if (input.nextDurationMs > 0L) {
            val capMs = if (input.chorusDropMode) 55_000L else 21_000L
            val capFrac = if (input.chorusDropMode) 0.40 else 0.22
            minOf(capMs, (input.nextDurationMs * capFrac).toLong())
        } else if (input.chorusDropMode) 55_000L else 21_000L
        val vocalSafeCap = if (!input.chorusDropMode && input.inLyricsSpans.isNotEmpty()) {
            LyricsIntroGuard.firstVocalTimestampFromSpans(input.inLyricsSpans)?.let { firstVoc ->
                val rawCap = (firstVoc - LyricsIntroGuard.VOCAL_PREROLL_MS).coerceAtLeast(0L)
                if (rawCap < headAnchor) {
                    if (headAnchor <= (firstVoc - 300L).coerceAtLeast(0L)) headAnchor else headAnchor.coerceAtMost(lastLegal)
                } else {
                    val capK = floor((rawCap - headAnchor) / inBarMs).toLong().coerceAtLeast(0L)
                    (headAnchor + capK * inBarMs).roundToLong()
                }
            }
        } else null
        val maxEntry = minOf(lastLegal, maxWindow, vocalSafeCap ?: Long.MAX_VALUE).coerceAtLeast(0L)

        val raw = ArrayList<Long>()
        val baseBarK = ceil((input.baseIncomingStartMs - headAnchor) / inBarMs).toLong().coerceAtLeast(0L)
        val rawSnappedBase = (headAnchor + baseBarK * inBarMs).roundToLong()
        val snappedBaseIn = if (rawSnappedBase <= maxEntry) {
            rawSnappedBase.coerceAtLeast(0L)
        } else if (maxEntry >= headAnchor) {
            val maxK = floor((maxEntry - headAnchor) / inBarMs).toLong().coerceAtLeast(0L)
            (headAnchor + maxK * inBarMs).roundToLong().coerceIn(0L, maxEntry)
        } else {
            maxEntry.coerceAtLeast(0L)
        }
        val hasIntroSkip = input.baseIncomingStartMs > headAnchor + inBarMs.roundToLong() && snappedBaseIn > headAnchor + 500L

        val searchOrigin = if (hasIntroSkip) snappedBaseIn else headAnchor.coerceAtMost(maxEntry)
        if (hasIntroSkip && headAnchor in 0L..maxEntry) {
            raw.add(headAnchor)
            val midIntro = headAnchor + floor(((snappedBaseIn - headAnchor) * 0.5) / inBarMs).toLong().coerceAtLeast(1L) * inBarMs.roundToLong()
            if (midIntro in (headAnchor + 500L) until snappedBaseIn && midIntro <= maxEntry) {
                raw.add(midIntro)
            }
        }
        raw.add(searchOrigin)
        val entrySteps = if (input.chorusDropMode) 8 else MAX_ENTRY_BARS
        for (step in 1..entrySteps) {
            val cand = (searchOrigin + step * inBarMs).roundToLong()
            if (cand in 0L..maxEntry) raw.add(cand)
        }
        if (input.allowDropEntry) for (span in input.inSilenceSpans) {
            if (span.last in searchOrigin..maxEntry) {
                val afterK = ceil((span.last - headAnchor) / inBarMs).toLong().coerceAtLeast(0L)
                val afterBar = (headAnchor + afterK * inBarMs).roundToLong()
                if (afterBar in searchOrigin..maxEntry) raw.add(afterBar)
            }
        }
        if (input.allowDropEntry || input.chorusDropMode) {
            val drops = DropDetector.scanIncomingDrops(
                headAnchorMs = headAnchor,
                barMs = inBarMs,
                maxWindowMs = maxEntry,
                energySegments = input.inEnergySegments,
                bassSegments = input.inBassSegments,
                silenceSpans = input.inSilenceSpans,
                sections = input.inSections,
                maxResults = if (input.chorusDropMode) 4 else 2,
            )
            for (d in drops) {
                if (d.timeMs in 0L..maxEntry) {
                    raw.add(d.timeMs)
                    if (input.chorusDropMode && d.level == DropDetector.DropLevel.L3_MAJOR_DROP) {
                        val preDrop = (d.timeMs - (2.0 * inBarMs).roundToLong()).coerceAtLeast(headAnchor)
                        if (preDrop in 0L..maxEntry) raw.add(preDrop)
                    }
                }
            }
        }
        for (sec in input.inSections) {
            if (sec.confidence < 0.42f) continue
            if (sec.label == OnnxSectionTracker.Label.CHORUS ||
                sec.label == OnnxSectionTracker.Label.VERSE ||
                sec.label == OnnxSectionTracker.Label.INSTRUMENTAL
            ) {
                if (sec.startMs in headAnchor..maxEntry) {
                    val k = ((sec.startMs - headAnchor) / inBarMs).roundToLong().coerceAtLeast(0L)
                    val secBar = (headAnchor + k * inBarMs).roundToLong()
                    if (secBar in 0L..maxEntry) raw.add(secBar)
                }
            }
        }
        val vocalScanLimit = minOf(lastLegal, maxEntry + (4.0 * inBarMs).roundToLong())
        val firstVocalMs = input.inLyricsSpans.firstOrNull { it.first in 3_000L..vocalScanLimit }?.first
            ?: run {
                var scan = 2_000L
                var found = -1L
                while (scan <= vocalScanLimit) {
                    if ((VocalActivityAnalyzer.valueAt(input.inVocalSegments, scan.toDouble()) ?: 0f) >= 0.54f) {
                        found = scan
                        break
                    }
                    scan += 250L
                }
                found.takeIf { it > 0L }
            }
        if (firstVocalMs != null) {
            val leadList = if (input.chorusDropMode) intArrayOf(2, 4, 6) else intArrayOf(2, 4)
            for (leadBars in leadList) {
                val rawLead = firstVocalMs - (leadBars * inBarMs).roundToLong()
                if (rawLead >= headAnchor) {
                    val k = floor((rawLead - headAnchor) / inBarMs).toLong().coerceAtLeast(0L)
                    val pocketBar = (headAnchor + k * inBarMs).roundToLong()
                    if (pocketBar in 0L..maxEntry) raw.add(pocketBar)
                }
            }
        }
        raw.sort()
        val cap = if (input.chorusDropMode) MAX_CHORUS_ENTRY_CANDIDATES else MAX_ENTRY_CANDIDATES
        val deduped = ArrayList<Long>(cap)
        for (cand in raw) {
            if (deduped.isEmpty() || cand - deduped.last() >= 300L) {
                deduped.add(cand)
                if (deduped.size >= cap) break
            }
        }
        return EntryCandidates(
            candidates = deduped,
            preferredBaseEntry = searchOrigin,
            hasIntroSkip = hasIntroSkip,
        )
    }


    private fun tempoDelta(outBpm: Float, inBpm: Float): Float {
        if (outBpm <= 0f || inBpm <= 0f) return 0f
        val raw = inBpm / outBpm
        if (!AutomixEngineConfig.isOctaveBpmMatchAllowed()) return raw - 1f
        val folded = listOf(raw, raw * 2f, raw * 0.5f).minByOrNull { abs(it - 1f) } ?: raw
        return (if (abs(folded - 1f) <= 0.15f) folded else raw) - 1f
    }

    private fun energyGap(input: Input): Float? {
        val out = input.outEnergy ?: return null
        val inc = input.inEnergy ?: return null
        return abs(out - inc)
    }

    private fun continuity(input: Input, beatMatched: Boolean): Float {
        if (!beatMatched) return 0f
        val key = when (input.keyFit) {
            null, KeyHarmony.Fit.UNKNOWN -> 0.6f
            KeyHarmony.Fit.SAME, KeyHarmony.Fit.NEIGHBOUR -> 1f
            KeyHarmony.Fit.DIAGONAL, KeyHarmony.Fit.LIFT -> 0.5f
            KeyHarmony.Fit.CLASH -> 0f
        }
        val energy = 1f - ((energyGap(input) ?: 0.2f) / 0.35f).coerceIn(0f, 1f)
        val sim = input.styleSimilarity?.coerceIn(0f, 1f)
        return if (sim != null) {
            (key * 0.35f + energy * 0.30f + sim * 0.25f + 0.10f).coerceIn(0f, 1f)
        } else {
            (key * 0.4f + energy * 0.35f + 0.25f).coerceIn(0f, 1f)
        }
    }

    private fun styleFit(
        style: MixTransitionPresets.MixTransitionStyle,
        input: Input,
        tempoDelta: Float,
        beatMatched: Boolean,
        energyGap: Float?,
        vocalsNearExit: Boolean,
        vocalPair: Float,
        clashBeats: Float,
    ): Float {
        val gap = energyGap ?: 0f
        val inMinusOut = (input.inEnergy ?: 0.5f) - (input.outEnergy ?: 0.5f)
        val calm = 1f - maxOf(input.outEnergy ?: 0.5f, input.inEnergy ?: 0.5f)
        val clash = input.keyFit == KeyHarmony.Fit.CLASH
        val unmatched = input.inBpm <= 0f || !beatMatched
        val cont = continuity(input, beatMatched)
        val highEnergyDrop = (input.outEnergy ?: 0.5f) >= 0.56f && (input.inEnergy ?: 0.5f) >= 0.56f
        val base = when (style) {
            MixTransitionPresets.MixTransitionStyle.BLEND ->
                if (clash) -10f
                else 0.55f + cont * 0.65f + (if (beatMatched) 0.40f else -0.80f) +
                    (if (clashBeats >= 2.2f) -0.75f else 0f)
            MixTransitionPresets.MixTransitionStyle.LOOP -> when {
                !beatMatched -> -10f
                highEnergyDrop && (clash || inMinusOut >= 0.08f) -> 0.92f
                highEnergyDrop -> 0.52f
                else -> -10f
            }
            MixTransitionPresets.MixTransitionStyle.FADE ->
                0.30f + cont * 0.15f + (if (unmatched) 0.60f else 0f)
            MixTransitionPresets.MixTransitionStyle.RISE -> when {
                tempoDelta > 0.08f -> 1.05f
                inMinusOut >= 0.24f && !clash -> 0.85f
                else -> -0.20f
            }
            MixTransitionPresets.MixTransitionStyle.WAVE -> when {
                beatMatched && !clash && gap >= 0.22f -> 0.85f
                else -> -0.15f
            }
            MixTransitionPresets.MixTransitionStyle.DISSOLVE -> when {
                tempoDelta < -0.10f -> 1.05f
                unmatched -> 0.92f + (if (clash) 0.18f else 0f)
                clash && gap < 0.35f -> 0.85f
                else -> 0.25f
            }
            MixTransitionPresets.MixTransitionStyle.SLAM -> when {
                clash && gap >= 0.35f -> 1.25f
                else -> -0.50f
            }
            MixTransitionPresets.MixTransitionStyle.MUFFLE -> if (clash && beatMatched) 0.80f else 0.15f
            MixTransitionPresets.MixTransitionStyle.ECHO_OUT ->
                (if (beatMatched && !clash) -0.25f else 0.22f) + (if (unmatched) 0.48f else 0f) + (if (unmatched && clash) 0.14f else 0f) + maxOf(0f, -inMinusOut) * 0.30f + (if (vocalsNearExit) 0.12f else 0f)
            MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP ->
                if (unmatched) -0.95f else (0.30f + (if (clash) 0.80f else 0f) + (if (beatMatched && gap >= 0.18f) 0.20f else 0f))
            MixTransitionPresets.MixTransitionStyle.DUB_THROW ->
                (if (-inMinusOut >= 0.30f) 0.65f else -0.15f) + (if (unmatched) 0.52f else 0f)
            MixTransitionPresets.MixTransitionStyle.REVERB_WASH ->
                0.28f + (if (unmatched) 0.72f else 0f) + maxOf(0f, vocalPair - 0.12f) * 1.1f + (if (clashBeats >= 1.5f) 0.65f else 0f) + calm * 0.35f
            MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF ->
                0.05f + (if (vocalsNearExit) 0.70f else -0.60f) + (if (unmatched) 0.25f else 0f)
            MixTransitionPresets.MixTransitionStyle.TAPE_STOP ->
                0.15f - inMinusOut * 0.55f + (input.outEnergy ?: 0.5f) * 0.25f
            else -> -10f
        }
        val continuityTerm = when (style) {
            MixTransitionPresets.MixTransitionStyle.BLEND -> if (clash) 0f else cont * 0.50f
            MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP -> cont * 0.35f
            else -> -cont * 0.25f
        }
        var score = base + continuityTerm
        when (input.mixCharacter) {
            AutomixEngineConfig.CHARACTER_SMOOTH -> when (style) {
                MixTransitionPresets.MixTransitionStyle.BLEND,
                MixTransitionPresets.MixTransitionStyle.FADE,
                MixTransitionPresets.MixTransitionStyle.WAVE,
                MixTransitionPresets.MixTransitionStyle.DISSOLVE,
                MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> score += 0.35f
                MixTransitionPresets.MixTransitionStyle.SLAM,
                MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
                MixTransitionPresets.MixTransitionStyle.DUB_THROW -> score -= 0.45f
                MixTransitionPresets.MixTransitionStyle.LOOP -> score -= 0.75f
                else -> Unit
            }
            AutomixEngineConfig.CHARACTER_CLUB_DJ -> when (style) {
                MixTransitionPresets.MixTransitionStyle.BLEND -> if (beatMatched && !clash) score += 0.25f
                MixTransitionPresets.MixTransitionStyle.LOOP -> score += 0.38f
                MixTransitionPresets.MixTransitionStyle.RISE,
                MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
                MixTransitionPresets.MixTransitionStyle.SLAM,
                MixTransitionPresets.MixTransitionStyle.DUB_THROW -> score += 0.32f
                MixTransitionPresets.MixTransitionStyle.ECHO_OUT -> if (unmatched) score += 0.18f
                MixTransitionPresets.MixTransitionStyle.FADE -> score -= 0.25f
                else -> Unit
            }
        }
        val vw = input.vibeWeight.coerceIn(0f, 1f)
        if (vw > 0f) {
            input.styleSimilarity?.coerceIn(0f, 1f)?.let { sim ->
                when {
                    sim >= 0.72f -> when (style) {
                        MixTransitionPresets.MixTransitionStyle.BLEND,
                        MixTransitionPresets.MixTransitionStyle.WAVE -> score += (sim - 0.72f) * 1.25f * vw
                        MixTransitionPresets.MixTransitionStyle.SLAM,
                        MixTransitionPresets.MixTransitionStyle.TAPE_STOP -> score -= (sim - 0.72f) * 0.90f * vw
                        else -> Unit
                    }
                    sim <= 0.42f -> when (style) {
                        MixTransitionPresets.MixTransitionStyle.BLEND -> score -= (0.42f - sim) * 0.70f * vw
                        MixTransitionPresets.MixTransitionStyle.RISE,
                        MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
                        MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
                        MixTransitionPresets.MixTransitionStyle.SLAM -> score += (0.42f - sim) * 0.85f * vw
                        else -> Unit
                    }
                }
            }
        }
        if ((input.outEnergy ?: 0.5f) < 0.45f && entersAtEnd(style) &&
            style != MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF &&
            style != MixTransitionPresets.MixTransitionStyle.ECHO_OUT
        ) {
            score -= 0.3f
        }
        if (input.recentStyles.isNotEmpty()) {
            val lastStyle = input.recentStyles.last()
            if (style == lastStyle) {
                score -= 0.55f
            } else if (style in input.recentStyles) {
                score -= 0.24f
            }
        }
        return score
    }

    private fun minOverlapMsFor(style: MixTransitionPresets.MixTransitionStyle): Long = when (style) {
        MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
        MixTransitionPresets.MixTransitionStyle.DUB_THROW,
        MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF,
        MixTransitionPresets.MixTransitionStyle.SLAM,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.TAPE_STOP -> MIN_FX_OVERLAP_MS
        MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
        MixTransitionPresets.MixTransitionStyle.DISSOLVE -> 3_000L
        else -> MIN_OVERLAP_MS
    }

    private fun lengthsFor(style: MixTransitionPresets.MixTransitionStyle): IntArray {
        if (style == MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF ||
            style == MixTransitionPresets.MixTransitionStyle.ECHO_OUT ||
            style == MixTransitionPresets.MixTransitionStyle.DUB_THROW
        ) {
            return intArrayOf(4, 8, 12)
        }
        if (style == MixTransitionPresets.MixTransitionStyle.LOOP) {
            return intArrayOf(8, 12)
        }
        if (style == MixTransitionPresets.MixTransitionStyle.REVERB_WASH) {
            return intArrayOf(8, 12, 16)
        }
        val def = style.defaultPhraseBeats
        val idx = STANDARD_LENGTH_LADDER.indices.indexOfFirst { STANDARD_LENGTH_LADDER[it] >= def }
            .let { if (it < 0) STANDARD_LENGTH_LADDER.size - 1 else it }
        val from = (idx - 1).coerceAtLeast(0)
        val to = (idx + 1).coerceAtMost(STANDARD_LENGTH_LADDER.size - 1)
        return STANDARD_LENGTH_LADDER.copyOfRange(from, to + 1)
    }

    private fun lengthFit(
        style: MixTransitionPresets.MixTransitionStyle,
        length: Int,
        continuity: Float,
        energyGap: Float?,
        keyFit: KeyHarmony.Fit?,
        outPeriodMs: Double,
        baseOverlapMs: Long,
        overlapBias: Int = AutomixEngineConfig.OVERLAP_BIAS_AUTO,
    ): Float {
        val lengthFactor = length / 16f
        var score = continuity * 0.25f * lengthFactor
        val normLen = ((length - 4) / 28f).coerceIn(0f, 1f)
        when (overlapBias) {
            AutomixEngineConfig.OVERLAP_BIAS_SHORTER -> score += (0.5f - normLen) * 0.55f
            AutomixEngineConfig.OVERLAP_BIAS_LONGER -> score += (normLen - 0.5f) * 0.55f
        }
        if (keyFit == KeyHarmony.Fit.CLASH) score -= 0.15f * lengthFactor
        if ((energyGap ?: 0f) >= 0.35f) score -= 0.35f * lengthFactor
        if (entersAtEnd(style) && length > 8) score -= 0.2f
        if (baseOverlapMs > 0L) {
            val spanMs = length * outPeriodMs
            val distance = abs(spanMs - baseOverlapMs.toDouble()).toFloat() / baseOverlapMs.toFloat()
            score -= distance.coerceIn(0f, 1f) * 0.30f
        }
        return score
    }

    private fun isCreativeFxStyle(style: MixTransitionPresets.MixTransitionStyle): Boolean = when (style) {
        MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
        MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
        MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.DUB_THROW -> true
        else -> false
    }

    private fun entersAtEnd(style: MixTransitionPresets.MixTransitionStyle): Boolean = when (style) {
        MixTransitionPresets.MixTransitionStyle.DUB_THROW,
        MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.RISE,
        MixTransitionPresets.MixTransitionStyle.SLAM -> true
        else -> false
    }


    private fun audibleBodyAfterSeconds(
        outEnergy: List<BeatAnalyzer.EnergySegment>,
        exitEndMs: Long,
        naturalEndMs: Long,
    ): Float {
        if (exitEndMs >= naturalEndMs) return 0f
        if (outEnergy.isEmpty()) {
            return ((naturalEndMs - exitEndMs).toFloat() / 1000f).coerceAtLeast(0f)
        }
        var audibleSec = 0f
        var t = exitEndMs
        while (t < naturalEndMs) {
            val e = BeatAnalyzer.energyLevelAt(outEnergy, t)
            if (e == null || e >= AUDIBLE_BODY_ENERGY) audibleSec += 0.25f
            t += 250L
        }
        return audibleSec
    }

    private fun beatFlowBonus(
        outBass: List<BassSwapAnalyzer.BassSegment>,
        inBass: List<BassSwapAnalyzer.BassSegment>,
        triggerMs: Long,
        entryMs: Long,
        overlapMs: Long,
        tempoRatio: Float,
    ): Float {
        val outTip = BassSwapAnalyzer.typicalLevel(outBass).coerceAtLeast(0.05f)
        val inTip = BassSwapAnalyzer.typicalLevel(inBass).coerceAtLeast(0.05f)
        var measured = 0
        var inStrongLate = 0
        var pocketHits = 0
        for (idx in 0 until 8) {
            val frac = (idx + 0.5f) / 8f
            val ob = BassSwapAnalyzer.levelAt(outBass, triggerMs + (frac * overlapMs).toLong())
            val ib = BassSwapAnalyzer.levelAt(inBass, entryMs + (frac * overlapMs * tempoRatio).toLong())
            if (ob == null || ib == null) continue
            measured++
            val outNorm = (ob / outTip).coerceIn(0f, 1.5f)
            val inNorm = (ib / inTip).coerceIn(0f, 1.5f)
            if (frac >= 0.5f && inNorm >= 0.45f) inStrongLate++
            if (outNorm < 0.25f && inNorm < 0.25f) pocketHits++
        }
        if (measured < 4) return 0f
        var bonus = if (inStrongLate >= 2) 0.12f else -0.10f
        if (pocketHits >= 3) bonus -= 0.25f
        return bonus
    }

    private fun outgoingVoiceCutRisk(
        outVocal: List<VocalActivityAnalyzer.VocalSegment>,
        outLyrics: List<LongRange>,
        triggerMs: Long,
        exitEndMs: Long,
    ): Float {
        if (outVocal.isEmpty() && outLyrics.isEmpty()) return 0f
        var hits = 0
        var total = 0
        var t = maxOf(triggerMs, exitEndMs - 1_250L)
        while (t <= exitEndMs) {
            total++
            if (sings(outVocal, outLyrics, t, threshold = 0.58f)) hits++
            t += 250L
        }
        return if (total > 0) hits.toFloat() / total else 0f
    }

    private fun incomingVoiceCutRisk(
        inVocal: List<VocalActivityAnalyzer.VocalSegment>,
        inLyrics: List<LongRange>,
        entryMs: Long,
    ): Float {
        if (inVocal.isEmpty() && inLyrics.isEmpty()) return 0f
        var hits = 0
        var total = 0
        for (dt in longArrayOf(-250L, 0L, 250L, 500L)) {
            val at = entryMs + dt
            if (at < 0L) continue
            total++
            if (sings(inVocal, inLyrics, at, threshold = 0.55f)) hits++
        }
        return if (total > 0) hits.toFloat() / total else 0f
    }

    private class Clash(val beats: Float, val sharedShare: Float)

    private fun vocalClash(
        outSegments: List<VocalActivityAnalyzer.VocalSegment>,
        inSegments: List<VocalActivityAnalyzer.VocalSegment>,
        outLyrics: List<LongRange>,
        inLyrics: List<LongRange>,
        triggerMs: Long,
        entryMs: Long,
        overlapMs: Long,
        tempoRatio: Float,
        outPeriodMs: Double,
    ): Clash {
        if (overlapMs <= 0L) return Clash(0f, 0f)
        val hasOut = outSegments.isNotEmpty() || outLyrics.isNotEmpty()
        val hasIn = inSegments.isNotEmpty() || inLyrics.isNotEmpty()
        if (!hasOut || !hasIn) return Clash(0f, 0f)
        val step = 250L
        var samples = 0
        var shared = 0
        var clashSteps = 0
        var t = 0L
        val useOnnxVocal = AutomixEngineConfig.useOnnxModels()
        val outThr = if (useOnnxVocal) 0.50f else VocalActivityAnalyzer.ACTIVE_THRESHOLD
        val inThr = if (useOnnxVocal) 0.50f else 0.55f
        while (t < overlapMs) {
            samples++
            val outSings = sings(outSegments, outLyrics, triggerMs + t, threshold = outThr)
            val inSings = sings(inSegments, inLyrics, entryMs + (t.toDouble() * tempoRatio).toLong(), threshold = inThr)
            if (outSings && inSings) {
                clashSteps++
                shared++
            } else if (outSings || inSings) {
                shared++
            }
            t += step
        }
        if (samples == 0) return Clash(0f, 0f)
        val beats = (clashSteps * (step / 1000.0) / (outPeriodMs / 1000.0)).toFloat()
        return Clash(beats, shared.toFloat() / samples)
    }

    private fun sings(
        spectral: List<VocalActivityAnalyzer.VocalSegment>,
        lyrics: List<LongRange>,
        ms: Long,
        threshold: Float,
    ): Boolean {
        if (spectral.isNotEmpty() &&
            (VocalActivityAnalyzer.valueAt(spectral, ms.toDouble()) ?: 0f) > threshold
        ) return true
        return lyrics.any { ms >= it.first && ms <= it.last }
    }

    private fun singsInRange(
        spectral: List<VocalActivityAnalyzer.VocalSegment>,
        lyrics: List<LongRange>,
        fromMs: Long,
        toMs: Long,
        threshold: Float,
    ): Boolean {
        if (toMs <= fromMs) return false
        if (lyrics.any { it.first <= toMs && it.last >= fromMs }) return true
        if (spectral.isEmpty()) return false
        var t = fromMs
        while (t <= toMs) {
            if ((VocalActivityAnalyzer.valueAt(spectral, t.toDouble()) ?: 0f) > threshold) return true
            t += 250L
        }
        return false
    }

    private fun averageVoice(
        segments: List<VocalActivityAnalyzer.VocalSegment>,
        fromMs: Double,
        toMs: Double,
    ): Float {
        if (segments.isEmpty() || toMs <= fromMs) return 0.35f
        var sum = 0f
        var count = 0
        var t = fromMs
        while (t <= toMs) {
            sum += (VocalActivityAnalyzer.valueAt(segments, t) ?: 0.35f)
            count++
            t += 500.0
        }
        return if (count > 0) sum / count else 0.35f
    }


    private fun betterTieBreak(
        style: MixTransitionPresets.MixTransitionStyle,
        length: Int,
        triggerMs: Long,
        entryMs: Long,
        best: AiPlan?,
    ): Boolean {
        best ?: return true
        val styleCmp = style.ordinal - best.style.ordinal
        if (styleCmp != 0) return styleCmp < 0
        if (length != best.lengthBeats) return length > best.lengthBeats
        if (entryMs != best.incomingStartMs) return entryMs < best.incomingStartMs
        return triggerMs > best.triggerTimeMs
    }

    private fun fmtTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
    }

    private fun buildReason(
        style: MixTransitionPresets.MixTransitionStyle,
        length: Int,
        triggerMs: Long,
        entryMs: Long,
        tempoDelta: Float,
        keyFit: KeyHarmony.Fit?,
        clashBeats: Float,
        yield: Float,
        score: Float,
        styleSimilarity: Float? = null,
        chorusDropMode: Boolean = false,
        dropLevel: DropDetector.DropLevel = DropDetector.DropLevel.NONE,
        secExitTag: String? = null,
        secEntryTag: String? = null,
    ): String {
        val key = keyFit?.name?.lowercase() ?: "unknown"
        val vibePart = styleSimilarity?.let { " | vibe ${"%.2f".format(it)}" } ?: ""
        val dropPart = if (dropLevel != DropDetector.DropLevel.NONE) " | drop:${dropLevel.tag}" else ""
        val secPart = when {
            secExitTag != null && secEntryTag != null -> " | sec:$secExitTag->$secEntryTag"
            secExitTag != null -> " | sec:$secExitTag"
            secEntryTag != null -> " | sec:$secEntryTag"
            else -> ""
        }
        val modePrefix = if (chorusDropMode) "AI[CHORUS-DROP]: " else "AI: "
        return "${modePrefix}${style.name} ${length}b | out ${fmtTime(triggerMs)} -> in ${fmtTime(entryMs)} | " +
            "dTempo ${"%.1f".format(tempoDelta * 100f)}% | key $key$vibePart$dropPart$secPart | " +
            "clash ${"%.1f".format(clashBeats)}b | yield ${"%.2f".format(yield)} | score ${"%.2f".format(score)}"
    }
}
