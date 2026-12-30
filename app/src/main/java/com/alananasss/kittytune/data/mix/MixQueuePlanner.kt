package com.alananasss.kittytune.data.mix

import android.content.Context
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.audio.automix.BeatAnalysisPriority
import com.alananasss.kittytune.audio.automix.BassSwapAnalyzer
import com.alananasss.kittytune.audio.automix.EvidenceCodec
import com.alananasss.kittytune.audio.automix.KeyHarmony
import com.alananasss.kittytune.audio.automix.PairGateInput
import com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer
import com.alananasss.kittytune.audio.automix.TransitionClass
import com.alananasss.kittytune.audio.automix.TransitionGates
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.BeatInfoEntity
import com.alananasss.kittytune.data.local.gridTrust
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

object MixPlaylistAnalyzer {

    data class MixTrackProfile(
        val songId: String,
        val bpm: Int,
        val camelot: String?,
        val energy: Float? = null,
    ) {
        val hasData: Boolean get() = bpm > 0
    }

    enum class MixKeyFit { SAME, NEIGHBOUR, CLASH, UNKNOWN }

    fun keyFit(trackKey: String?, currentKey: String?): MixKeyFit {
        if (trackKey == null || currentKey == null) return MixKeyFit.UNKNOWN
        return when (com.alananasss.kittytune.audio.automix.KeyHarmony.between(currentKey, trackKey)) {
            com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.SAME -> MixKeyFit.SAME
            com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.NEIGHBOUR,
            com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.DIAGONAL -> MixKeyFit.NEIGHBOUR
            else -> MixKeyFit.CLASH
        }
    }

    fun profileFlow(context: Context, track: Track): Flow<MixTrackProfile?> = channelFlow {
        val db = AppDatabase.getDatabase(context)
        val songId = track.id.toString()

        suspend fun read(): MixTrackProfile? = withContext(Dispatchers.IO) {
            val info = runCatching { db.beatInfoDao().getBeatInfo(songId) }.getOrNull()
                ?: return@withContext null
            if (info.bpm <= 0f) null
            else MixTrackProfile(
                songId = songId,
                bpm = info.bpm.toInt(),
                camelot = AutomixManager.camelotCode(info.keyPitchClass, info.keyIsMinor),
                energy = info.energy,
            )
        }

        val collector = launch(Dispatchers.IO) {
            AutomixManager.onBeatAnalysisCompleted.collect { completedId ->
                if (completedId == songId) send(read())
            }
        }
        val cached = read()
        send(cached)
        if (cached == null) {
            AutomixManager.maybeAnalyzeBeat(track, BeatAnalysisPriority.LOOKAHEAD)
        }
        collector.join()
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun profilesFor(context: Context, tracks: List<Track>): Map<Long, MixTrackProfile?> =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context)
            val ids = tracks.map { it.id.toString() }.distinct()
            val dao = db.beatInfoDao()
            val infos = ids.chunked(400).flatMap { chunk ->
                runCatching { dao.getBeatInfoForSongs(chunk) }.getOrDefault(emptyList())
            }
            val byId = infos.associateBy { it.songId }
            tracks.associate { track ->
                val info = byId[track.id.toString()]
                val profile = if (info != null && info.bpm > 0f) {
                    MixTrackProfile(
                        songId = info.songId,
                        bpm = info.bpm.toInt(),
                        camelot = AutomixManager.camelotCode(info.keyPitchClass, info.keyIsMinor),
                        energy = info.energy,
                    )
                } else null
                track.id to profile
            }
        }

    suspend fun beatInfosFor(context: Context, tracks: List<Track>): Map<Long, BeatInfoEntity?> =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context)
            val ids = tracks.map { it.id.toString() }.distinct()
            val dao = db.beatInfoDao()
            val infos = ids.chunked(400).flatMap { chunk ->
                runCatching { dao.getBeatInfoForSongs(chunk) }.getOrDefault(emptyList())
            }
            val byId = infos.associateBy { it.songId }
            tracks.associate { track -> track.id to byId[track.id.toString()] }
        }
}

object MixQueuePlanner {

    const val WEIGHT_TEMPO = 1.0f
    const val WEIGHT_HARMONY = 2.0f

    const val WEIGHT_ENERGY = 0.5f

    const val UNKNOWN_HARMONY_COST = 1.0f
    const val UNKNOWN_TEMPO_COST = 0.08f
    const val UNKNOWN_ENERGY_COST = 0.25f

    fun camelotStepDistance(a: String?, b: String?): Float {
        if (a == null || b == null) return UNKNOWN_HARMONY_COST
        val pa = parseCamelot(a) ?: return UNKNOWN_HARMONY_COST
        val pb = parseCamelot(b) ?: return UNKNOWN_HARMONY_COST
        return wheelDistance(pa, pb)
    }

    private fun wheelDistance(pa: Pair<Int, Char>?, pb: Pair<Int, Char>?): Float {
        if (pa == null || pb == null) return UNKNOWN_HARMONY_COST
        val diff = abs(pa.first - pb.first)
        val wheel = minOf(diff, 12 - diff)
        val sameLetter = pa.second == pb.second
        return when {
            wheel == 0 -> 0f
            wheel == 1 -> 0.5f
            sameLetter && wheel == 2 -> 0.7f
            else -> 1f + wheel / 12f
        }
    }

    private fun parseCamelot(code: String): Pair<Int, Char>? {
        val clean = code.trim().uppercase()
        if (clean.length < 2) return null
        val number = clean.dropLast(1).toIntOrNull() ?: return null
        if (number !in 1..12) return null
        val letter = clean.last()
        return if (letter == 'A' || letter == 'B') number to letter else null
    }

    fun tempoDistance(bpmA: Int, bpmB: Int): Float {
        if (bpmA <= 0 || bpmB <= 0) return UNKNOWN_TEMPO_COST
        fun drift(x: Float, y: Float): Float {
            val mean = (x + y) / 2f
            return abs(x - y) / mean
        }
        val a = bpmA.toFloat()
        val b = bpmB.toFloat()
        return minOf(
            drift(a, b),
            drift(a * 2f, b),
            drift(a, b * 2f),
        )
    }

    fun energyDistance(energyA: Float?, energyB: Float?): Float {
        if (energyA == null && energyB == null) return 0f
        if (energyA == null || energyB == null) return UNKNOWN_ENERGY_COST
        return abs(energyA - energyB).coerceIn(0f, 1f)
    }

    fun mixDistance(from: MixPlaylistAnalyzer.MixTrackProfile?, to: MixPlaylistAnalyzer.MixTrackProfile?): Float {
        return distance(from, to, camelotStepDistance(from?.camelot, to?.camelot))
    }

    private fun distance(
        from: MixPlaylistAnalyzer.MixTrackProfile?,
        to: MixPlaylistAnalyzer.MixTrackProfile?,
        harmony: Float,
    ): Float {
        if (from === to && from != null) return 0f
        val tempo = if (from != null && to != null) tempoDistance(from.bpm, to.bpm) else UNKNOWN_TEMPO_COST
        val energy = if (from != null && to != null && from.energy == null && to.energy == null) 0f else energyDistance(from?.energy, to?.energy)
        return sqrt(WEIGHT_TEMPO * WEIGHT_TEMPO * tempo * tempo +
            WEIGHT_HARMONY * WEIGHT_HARMONY * harmony * harmony +
            WEIGHT_ENERGY * WEIGHT_ENERGY * energy * energy)
    }


    fun recomputeTransitionsForReorderedTracks(
        context: Context,
        playlistKey: String?,
        tracks: List<Track>,
        profiles: Map<Long, MixPlaylistAnalyzer.MixTrackProfile?>,
        numericPlaylistId: Long = 0L,
    ) {
        if (tracks.size < 2) return
        for (i in 0 until tracks.lastIndex) {
            val trackA = tracks[i]
            val trackB = tracks[i + 1]
            val existingPlan = com.alananasss.kittytune.audio.automix.TransitionStore.loadAny(context, playlistKey, trackA.id, trackB.id)
                ?: continue
            if (!existingPlan.isAuto) continue
            val profA = profiles[trackA.id]
            val profB = profiles[trackB.id]
            val outBpm = profA?.bpm?.toFloat() ?: 0f
            val inBpm = profB?.bpm?.toFloat() ?: 0f
            if (outBpm <= 0f || inBpm <= 0f) continue
            val energyGap = if (profA?.energy != null && profB?.energy != null) {
                abs(profA.energy - profB.energy)
            } else null
            val refreshed = existingPlan
                .resolveAuto(outBpm, inBpm, profA?.camelot, profB?.camelot, energyGap)
                .copy(preset = com.alananasss.kittytune.audio.automix.TransitionPreset.AUTO)
            com.alananasss.kittytune.audio.automix.TransitionStore.saveAll(
                context = context,
                playlistKey = playlistKey,
                numericPlaylistId = numericPlaylistId,
                fromId = trackA.id,
                toId = trackB.id,
                plan = refreshed,
            )
        }
    }

    fun <T> greedyMixOrder(
        items: List<T>,
        profileOf: (T) -> MixPlaylistAnalyzer.MixTrackProfile?,
        energyTarget: Float? = null,
    ): List<T> {
        if (items.size <= 2) return items
        val profiles = items.map(profileOf)
        if (profiles.all { it == null }) return items
        val keys = profiles.map { it?.camelot?.let(::parseCamelot) }
        val unknown = ArrayDeque<Int>()
        val known = ArrayList<Int>()
        for (i in 1 until items.size) {
            if (profiles[i] == null) unknown.addLast(i) else known.add(i)
        }
        val ordered = ArrayList<T>(items.size)
        var current = 0
        ordered.add(items[current])
        while (known.isNotEmpty() || unknown.isNotEmpty()) {
            var next = unknown.firstOrNull() ?: -1
            var best = if (next >= 0) mixDistance(profiles[current], null) else Float.MAX_VALUE
            var slot = -1
            for (i in known.indices) {
                val candidate = known[i]
                var cost = distance(profiles[current], profiles[candidate], wheelDistance(keys[current], keys[candidate]))
                val candidateEnergy = profiles[candidate]?.energy
                if (energyTarget != null && candidateEnergy != null) {
                    cost += WEIGHT_ENERGY * 0.9f * kotlin.math.abs(candidateEnergy - energyTarget)
                }
                if (cost < best || (cost == best && candidate < next)) {
                    next = candidate
                    best = cost
                    slot = i
                    if (best == 0f && energyTarget == null) break
                }
            }
            if (slot >= 0) known.removeAt(slot)
            else if (next >= 0) unknown.removeFirst()
            else next = known.removeAt(0)
            current = next
            ordered.add(items[next])
        }
        return ordered
    }

    const val PLAY_OUT_COST = 20.0
    const val BRIDGE_COST = 8.0
    const val CONSERVATIVE_COST = 4.0
    const val MAX_TEMPO_DEVIATION = 0.08f
    const val PLANS_PER_SONG = 3
    const val MAX_MOVE = 3

    data class PairPrediction(val beatmatch: Boolean, val cost: Double)

    fun predict(from: MixPlaylistAnalyzer.MixTrackProfile?, to: MixPlaylistAnalyzer.MixTrackProfile?): PairPrediction {
        if (from == null || to == null || !from.hasData || !to.hasData) {
            return PairPrediction(false, PLAY_OUT_COST)
        }
        val tempo = tempoDistance(from.bpm, to.bpm)
        val harmony = camelotStepDistance(from.camelot, to.camelot)
        val energy = energyDistance(from.energy, to.energy)
        val quality = (WEIGHT_TEMPO * tempo + 0.5f * WEIGHT_HARMONY * harmony + WEIGHT_ENERGY * energy).toDouble()
        return when {
            tempo > MAX_TEMPO_DEVIATION -> PairPrediction(false, PLAY_OUT_COST + quality)
            harmony >= 1f -> PairPrediction(false, BRIDGE_COST + quality)
            else -> PairPrediction(true, CONSERVATIVE_COST + quality)
        }
    }

    private class Costs(val start: DoubleArray, val pair: Array<DoubleArray>) {
        fun path(order: List<Int>): Double =
            (order.firstOrNull()?.let { start[it] } ?: 0.0) +
                (1 until order.size).sumOf { pair[order[it - 1]][order[it]] }

        fun edge(from: Int?, to: Int): Double = from?.let { pair[it][to] } ?: start[to]
    }

    private fun optimize(costs: Costs, seed: List<Int>?): List<Int> {
        val count = costs.start.size
        if (count <= 1) return seed ?: (0 until count).toList()
        var order = seed ?: run {
            val left = (0 until count).toMutableList()
            val walk = ArrayList<Int>(count)
            var previous: Int? = null
            while (left.isNotEmpty()) {
                var best = 0
                var bestCost = Double.MAX_VALUE
                for (i in left.indices) {
                    val c = costs.edge(previous, left[i])
                    if (c < bestCost) {
                        bestCost = c
                        best = i
                    }
                }
                previous = left.removeAt(best)
                walk.add(previous)
            }
            walk
        }
        var best = costs.path(order)
        val maxLength = minOf(MAX_MOVE, count - 1)
        while (true) {
            var improved = false
            for (length in 1..maxLength) {
                for (from in 1..count - length) {
                    for (to in 1..count - length) {
                        if (to == from) continue
                        val candidate = order.toMutableList()
                        val moved = candidate.subList(from, from + length).let { sub ->
                            val copy = sub.toList()
                            sub.clear()
                            copy
                        }
                        candidate.addAll(to.coerceAtMost(candidate.size), moved)
                        val cost = costs.path(candidate)
                        if (cost + 1e-9 < best) {
                            order = candidate
                            best = cost
                            improved = true
                        }
                    }
                }
            }
            if (!improved) return order
        }
    }

    private fun verifiedCost(from: BeatInfoEntity?, to: BeatInfoEntity?): Double? {
        if (from == null || to == null || from.bpm <= 0f || to.bpm <= 0f) return null
        val maxStretch = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.effectiveMaxTempoStretch()
        val allowOctave = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isOctaveBpmMatchAllowed()
        val bestInBpm = if (allowOctave) {
            listOf(to.bpm, to.bpm * 2f, to.bpm * 0.5f)
                .minByOrNull { abs(from.bpm - it) } ?: to.bpm
        } else {
            to.bpm
        }
        val rawTempoRatio = from.bpm / bestInBpm.coerceAtLeast(1f)
        val beatmatchViable = rawTempoRatio in (1f - maxStretch)..(1f + maxStretch)

        val outCamelot = AutomixManager.camelotCode(from.keyPitchClass, from.keyIsMinor)
        val inCamelot = AutomixManager.camelotCode(to.keyPitchClass, to.keyIsMinor)
        val rawKeyFit = if (outCamelot != null && inCamelot != null) {
            KeyHarmony.between(outCamelot, inCamelot)
        } else KeyHarmony.Fit.UNKNOWN
        val pitchShift = if (beatmatchViable &&
            rawKeyFit == KeyHarmony.Fit.CLASH &&
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch() &&
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isHarmonicPitchShiftEnabled()
        ) {
            AutomixManager.computeHarmonicPitchShift(
                outKeyClass = from.keyPitchClass,
                outIsMinor = from.keyIsMinor,
                inKeyClass = to.keyPitchClass,
                inIsMinor = to.keyIsMinor,
            )
        } else null
        val keyFit = pitchShift?.resultingFit ?: rawKeyFit

        val localHarmony = if (from.hasCurrentEvidence && to.hasCurrentEvidence) {
            val outChroma = EvidenceCodec.decodeChroma(from.chromaProfile)
            val inChroma = EvidenceCodec.decodeChroma(to.chromaProfile)
            if (outChroma.isNotEmpty() && inChroma.isNotEmpty()) {
                val outEnd = outChroma.maxOf { it.endMs }
                val inStart = to.mixInPointMs?.takeIf { it >= 0L } ?: 0L
                BassSwapAnalyzer.overlapHarmony(
                    outChroma = outChroma,
                    inChroma = inChroma,
                    outContext = (outEnd - BassSwapAnalyzer.KEY_CONTEXT_SECONDS * 1000L)..outEnd,
                    inContext = inStart..(inStart + BassSwapAnalyzer.KEY_CONTEXT_SECONDS * 1000L),
                    inPitchShiftSemitones = pitchShift?.semitones ?: 0,
                )
            } else null
        } else null
        val vocalEvidence = if (from.hasCurrentEvidence && to.hasCurrentEvidence) {
            val outVocal = EvidenceCodec.decodeVocalCurve(from.vocalCurve)
            val inVocal = EvidenceCodec.decodeVocalCurve(to.vocalCurve)
            if (outVocal.isNotEmpty() && inVocal.isNotEmpty()) {
                val overlapMs = (16f * 60_000f / from.bpm).toLong().coerceIn(4_000L, 12_000L)
                val outEnd = outVocal.maxOf { it.startMs + it.values.size * 100L }
                val outStart = from.mixOutPointMs?.takeIf { it > 0L } ?: (outEnd - overlapMs).coerceAtLeast(0L)
                val inStart = to.mixInPointMs?.takeIf { it >= 0L } ?: 0L
                VocalActivityAnalyzer.evidenceFor(
                    outSegments = outVocal,
                    inSegments = inVocal,
                    outStartMs = outStart,
                    inStartMs = inStart,
                    overlapMs = overlapMs,
                    inTempoRatio = rawTempoRatio.coerceIn(1f - maxStretch, 1f + maxStretch),
                    targetBpm = from.bpm,
                    outTrackEndMs = outEnd,
                )
            } else null
        } else null
        val input = PairGateInput(
            outBpm = from.bpm,
            inBpm = to.bpm,
            outConfidence = from.confidence,
            inConfidence = to.confidence,
            beatmatchAttempted = true,
            beatmatchViable = beatmatchViable,
            keyFit = keyFit,
            keysTrusted = from.keyPitchClass != null && to.keyPitchClass != null,
            pitchCorrected = pitchShift != null,
            outGridTrust = from.gridTrust,
            inGridTrust = to.gridTrust,
            outDownbeatConfidence = from.downbeatConfidence,
            inDownbeatConfidence = to.downbeatConfidence,
            outEnergy = from.energy,
            inEnergy = to.energy,
            beatIntervalSec = minOf(60_000.0 / from.bpm, 60_000.0 / to.bpm) / 1000.0,
            phaseErrorSec = null,
            vocal = vocalEvidence,
            localHarmony = localHarmony,
            vocalGuardLevel = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.getVocalGuardLevel(),
        )
        val verdict = TransitionGates.evaluate(input)
        return when {
            verdict.transitionClass <= TransitionClass.SILENCE_TRIM -> PLAY_OUT_COST * 2.0
            verdict.maximumClass <= TransitionClass.SIMPLE_XFADE ->
                CONSERVATIVE_COST + 1.0 + 2.0 * (1.0 - verdict.confidence)
            else -> CONSERVATIVE_COST + 2.0 * (1.0 - verdict.confidence)
        }
    }

    fun <T> bestMixOrder(
        items: List<T>,
        profileOf: (T) -> MixPlaylistAnalyzer.MixTrackProfile?,
        beatInfoOf: (T) -> BeatInfoEntity?,
        energyTarget: Float? = null,
    ): List<T> {
        if (items.size <= 2) return items
        val count = items.size

        val start = DoubleArray(count)
        val pair = Array(count) { DoubleArray(count) }
        for (i in 0 until count) {
            start[i] = if (i == 0) 0.0 else Double.MAX_VALUE
            for (j in 0 until count) {
                pair[i][j] = if (i == j) Double.MAX_VALUE else predict(profileOf(items[i]), profileOf(items[j])).cost
            }
        }
        if (energyTarget != null) {
            for (i in 0 until count) for (j in 0 until count) {
                val e = profileOf(items[j])?.energy
                if (i != j && e != null) {
                    pair[i][j] += (WEIGHT_ENERGY * 0.9f * abs(e - energyTarget)).toDouble()
                }
            }
        }
        val costs = Costs(start, pair)

        val seed = greedyMixOrder(items.indices.toList(), { profileOf(items[it]) }, energyTarget)
        var order = optimize(costs, seed)

        val verified = HashSet<Long>()
        var budget = PLANS_PER_SONG * count
        while (true) {
            val pending = ArrayList<Pair<Int, Int>>()
            for (position in 1 until order.size) {
                val from = order[position - 1]
                val to = order[position]
                if (!verified.contains(from * count + to.toLong())) pending.add(from to to)
            }
            if (pending.isEmpty()) break
            val exhausted = pending.size >= budget
            val batch = if (exhausted) pending.take(budget.coerceAtLeast(0)) else pending
            for ((from, to) in batch) {
                val cost = verifiedCost(beatInfoOf(items[from]), beatInfoOf(items[to])) ?: continue
                pair[from][to] = cost
                verified.add(from * count + to.toLong())
            }
            if (exhausted) break
            budget -= batch.size
            order = optimize(costs, order)
        }
        return order.map { items[it] }
    }
}
