package com.alananasss.kittytune.audio.automix

import kotlin.math.pow



enum class TransitionBars(val bars: Int) {
    BARS_2(2),
    BARS_4(4),
    BARS_8(8),
    BARS_16(16);

    val beats: Int get() = bars * 4

    companion object {
        fun fromBars(bars: Int): TransitionBars =
            entries.firstOrNull { it.bars == bars } ?: BARS_4
    }
}

enum class VolumeCurveMode(val displayName: String) {
    SMOOTH_CROSSFADE("Smooth crossfade"),
    OVERLAP("Overlap"),
    FADE_IN_FADE_OUT("Fade in fade out"),
    CUT_IN_FADE_OUT("Cut in fade out"),
    FADE_IN_CUT_OUT("Fade in cut out"),
    CENTER_CUT("Center cut"),
    FADE_IN_FAST_OUT("Fade in fast out"),
}

enum class EqTransitionMode(val displayName: String) {
    CENTER_BASS_SWAP("Center bass swap"),
    END_BASS_SWAP("End bass swap"),
    START_BASS_SWAP("Start bass swap"),
    THREE_BAND_FADE("3-band fade"),
    QUICK_BASS_CUT("Quick bass cut"),
    LONG_BASS_CUT("Long bass cut"),
    NONE("None"),
}

enum class FilterTransitionMode(val displayName: String) {
    LOW_PASS_OUT("Low pass filter out"),
    HIGH_PASS_OUT("High pass filter out"),
    LOW_PASS_IN("Low pass filter in"),
    HIGH_PASS_IN("High pass filter in"),
    HPF_OUT_LPF_IN("High pass filter out / low pass filter in"),
    HPF_OUT_HPF_IN("High pass filter out / high pass filter in"),
    RISE_SWEEP("Rise sweep"),
    NONE("None"),
}

enum class EffectTransitionMode(val displayName: String) {
    REVERB_OUT_CENTER("Reverb out center"),
    REVERB_CUT_END("Reverb cut end"),
    REVERB_OUT_END("Reverb out end"),
    DELAY_HALF_CUT_END("Delay ½ cut end"),
    DELAY_THREE_QUARTER_CUT_END("Delay ¾ cut end"),
    ECHO_HALF_CUT_END("Echo ½ cut end"),
    ECHO_HALF_OUT_END("Echo ½ out end"),
    NONE("None"),
}

enum class LoopTransitionMode(val beats: Int) {
    NONE(0),
    BEAT_1(1),
    BEAT_2(2),
    BEAT_4(4),
    BEAT_8(8),
    BEAT_16(16),
}

enum class TempoMatchMode {
    AUTO,
    MATCH,
    ORIGINAL,
}

data class CurvePoint(val x: Float, val y: Float)

enum class CurveOwner {
    VOLUME_OUT,
    VOLUME_IN,
    EQ_OUT,
    EQ_IN,
    FILTER_OUT,
    FILTER_IN,
    EFFECT,
}

fun curveLevelAt(points: List<CurvePoint>, x: Float): Float? {
    if (points.isEmpty()) return null
    val p = x.coerceIn(0f, 1f)
    var isSorted = true
    for (i in 1 until points.size) {
        if (points[i].x < points[i - 1].x) {
            isSorted = false
            break
        }
    }
    val sorted = if (isSorted) points else points.sortedBy { it.x }
    if (sorted.size == 1) return sorted[0].y.coerceIn(0f, 1f)
    if (p <= sorted.first().x) return sorted.first().y.coerceIn(0f, 1f)
    if (p >= sorted.last().x) return sorted.last().y.coerceIn(0f, 1f)
    for (i in 0 until sorted.size - 1) {
        val a = sorted[i]
        val b = sorted[i + 1]
        if (p >= a.x && p <= b.x) {
            val span = (b.x - a.x).coerceAtLeast(1e-4f)
            val t = (p - a.x) / span
            return (a.y + (b.y - a.y) * t).coerceIn(0f, 1f)
        }
    }
    return sorted.last().y.coerceIn(0f, 1f)
}

fun seedCurve(sample: (Float) -> Float): List<CurvePoint> =
    listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { CurvePoint(it, sample(it).coerceIn(0f, 1f)) }

enum class MixPreset(val displayName: String) {
    AUTO("✦ Auto"),
    BLEND("Blend"),
    RISE("Rise"),
    FADE("Fade"),
    WAVE("Wave"),
    MELT("Melt"),
    SLAM("Slam"),
    DISSOLVE("Dissolve"),
    MUFFLE("Muffle"),
    BRIDGE("Bridge"),
    LOOP("Loop"),
    ECHO_OUT("Echo out"),
    FILTER_SWEEP("Filter sweep"),
    DUB_THROW("Dub throw"),
    REVERB_WASH("Reverb wash"),
    VOCAL_HANDOFF("Vocal handoff"),
    TAPE_STOP("Tape stop"),
    NO_TRANSITION("No transition"),
    CUSTOM("Custom"),
}

data class TransitionConfig(
    val duration: TransitionBars = TransitionBars.BARS_4,
    val volumeCurve: VolumeCurveMode = VolumeCurveMode.SMOOTH_CROSSFADE,
    val eqMode: EqTransitionMode = EqTransitionMode.CENTER_BASS_SWAP,
    val filterMode: FilterTransitionMode = FilterTransitionMode.NONE,
    val effectMode: EffectTransitionMode = EffectTransitionMode.NONE,
    val loopMode: LoopTransitionMode = LoopTransitionMode.NONE,
    val tempoMatch: TempoMatchMode = TempoMatchMode.AUTO,
    val preset: MixPreset = MixPreset.AUTO,
    val userNudgeOffsetMs: Long = -1L,
    val zoneStartMs: Long = -1L,
    val customVolumeOut: List<CurvePoint> = emptyList(),
    val customVolumeIn: List<CurvePoint> = emptyList(),
    val customEqOut: List<CurvePoint> = emptyList(),
    val customEqIn: List<CurvePoint> = emptyList(),
    val customFilterOut: List<CurvePoint> = emptyList(),
    val customFilterIn: List<CurvePoint> = emptyList(),
    val customEffect: List<CurvePoint> = emptyList(),
) {
    val isAuto: Boolean get() = preset == MixPreset.AUTO

    fun presetCurves(preset: MixPreset): Triple<VolumeCurveMode, EqTransitionMode, FilterTransitionMode>? =
        when (preset) {
            MixPreset.FADE -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.NONE, FilterTransitionMode.NONE)
            MixPreset.RISE -> Triple(VolumeCurveMode.FADE_IN_CUT_OUT, EqTransitionMode.NONE, FilterTransitionMode.RISE_SWEEP)
            MixPreset.BLEND -> Triple(VolumeCurveMode.OVERLAP, EqTransitionMode.CENTER_BASS_SWAP, FilterTransitionMode.NONE)
            MixPreset.WAVE -> Triple(VolumeCurveMode.OVERLAP, EqTransitionMode.THREE_BAND_FADE, FilterTransitionMode.HPF_OUT_LPF_IN)
            MixPreset.MELT -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.CENTER_BASS_SWAP, FilterTransitionMode.HPF_OUT_HPF_IN)
            MixPreset.SLAM -> Triple(VolumeCurveMode.CENTER_CUT, EqTransitionMode.QUICK_BASS_CUT, FilterTransitionMode.NONE)
            MixPreset.DISSOLVE -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.NONE, FilterTransitionMode.HIGH_PASS_OUT)
            MixPreset.MUFFLE -> Triple(VolumeCurveMode.OVERLAP, EqTransitionMode.END_BASS_SWAP, FilterTransitionMode.LOW_PASS_OUT)
            MixPreset.BRIDGE -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.NONE, FilterTransitionMode.NONE)
            MixPreset.LOOP -> Triple(VolumeCurveMode.OVERLAP, EqTransitionMode.CENTER_BASS_SWAP, FilterTransitionMode.NONE)
            MixPreset.NO_TRANSITION -> Triple(VolumeCurveMode.CENTER_CUT, EqTransitionMode.NONE, FilterTransitionMode.NONE)
            MixPreset.ECHO_OUT -> Triple(VolumeCurveMode.FADE_IN_CUT_OUT, EqTransitionMode.NONE, FilterTransitionMode.NONE)
            MixPreset.FILTER_SWEEP -> Triple(VolumeCurveMode.OVERLAP, EqTransitionMode.NONE, FilterTransitionMode.HPF_OUT_LPF_IN)
            MixPreset.DUB_THROW -> Triple(VolumeCurveMode.FADE_IN_CUT_OUT, EqTransitionMode.QUICK_BASS_CUT, FilterTransitionMode.LOW_PASS_OUT)
            MixPreset.REVERB_WASH -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.NONE, FilterTransitionMode.LOW_PASS_OUT)
            MixPreset.VOCAL_HANDOFF -> Triple(VolumeCurveMode.SMOOTH_CROSSFADE, EqTransitionMode.NONE, FilterTransitionMode.HIGH_PASS_OUT)
            MixPreset.TAPE_STOP -> Triple(VolumeCurveMode.FADE_IN_CUT_OUT, EqTransitionMode.CENTER_BASS_SWAP, FilterTransitionMode.NONE)
            MixPreset.AUTO, MixPreset.CUSTOM -> null
        }

    fun withPresetSelected(preset: MixPreset): TransitionConfig {
        val cleared = copy(
            customVolumeOut = emptyList(), customVolumeIn = emptyList(),
            customEqOut = emptyList(), customEqIn = emptyList(),
            customFilterOut = emptyList(), customFilterIn = emptyList(), customEffect = emptyList(),
        )
        val curves = presetCurves(preset) ?: return if (preset == MixPreset.AUTO) {
            cleared.copy(preset = preset, effectMode = EffectTransitionMode.NONE, loopMode = LoopTransitionMode.NONE)
        } else {
            cleared.copy(preset = preset)
        }
        val presetEffect = when (preset) {
            MixPreset.DISSOLVE -> EffectTransitionMode.ECHO_HALF_OUT_END
            MixPreset.ECHO_OUT -> EffectTransitionMode.ECHO_HALF_CUT_END
            MixPreset.DUB_THROW -> EffectTransitionMode.DELAY_HALF_CUT_END
            MixPreset.REVERB_WASH -> EffectTransitionMode.REVERB_OUT_END
            MixPreset.VOCAL_HANDOFF -> EffectTransitionMode.REVERB_CUT_END
            else -> EffectTransitionMode.NONE
        }
        return cleared.copy(
            preset = preset,
            volumeCurve = curves.first,
            eqMode = curves.second,
            filterMode = curves.third,
            effectMode = presetEffect,
            loopMode = if (preset == MixPreset.LOOP) LoopTransitionMode.BEAT_4 else LoopTransitionMode.NONE,
        )
    }

    fun withCurves(
        volume: VolumeCurveMode = this.volumeCurve,
        eq: EqTransitionMode = this.eqMode,
        filter: FilterTransitionMode = this.filterMode,
    ): TransitionConfig {
        val carriesBeyondTheTriple = customVolumeOut.isNotEmpty() || customVolumeIn.isNotEmpty() ||
            customEqOut.isNotEmpty() || customEqIn.isNotEmpty() ||
            customFilterOut.isNotEmpty() || customFilterIn.isNotEmpty() || customEffect.isNotEmpty() ||
            effectMode != EffectTransitionMode.NONE || loopMode != LoopTransitionMode.NONE
        val matched = if (carriesBeyondTheTriple) null else MixPreset.entries.firstOrNull { candidate ->
            candidate !in setOf(
                MixPreset.AUTO, MixPreset.CUSTOM, MixPreset.BRIDGE, MixPreset.LOOP,
                MixPreset.ECHO_OUT, MixPreset.FILTER_SWEEP, MixPreset.DUB_THROW,
                MixPreset.REVERB_WASH, MixPreset.VOCAL_HANDOFF, MixPreset.TAPE_STOP,
            ) &&
                presetCurves(candidate)?.let { it.first == volume && it.second == eq && it.third == filter } == true
        }
        return copy(
            preset = matched ?: MixPreset.CUSTOM,
            volumeCurve = volume,
            eqMode = eq,
            filterMode = filter,
            customVolumeOut = if (volume == this.volumeCurve) customVolumeOut else emptyList(),
            customVolumeIn = if (volume == this.volumeCurve) customVolumeIn else emptyList(),
            customEqOut = if (eq == this.eqMode) customEqOut else emptyList(),
            customEqIn = if (eq == this.eqMode) customEqIn else emptyList(),
            customFilterOut = if (filter == this.filterMode) customFilterOut else emptyList(),
            customFilterIn = if (filter == this.filterMode) customFilterIn else emptyList(),
        )
    }

    fun withEffect(mode: EffectTransitionMode): TransitionConfig {
        if (effectMode == mode) return this
        val nextPreset =
            if (mode != EffectTransitionMode.NONE && preset != MixPreset.CUSTOM) MixPreset.CUSTOM else preset
        return copy(
            effectMode = mode,
            preset = nextPreset,
            customEffect = if (mode == this.effectMode) customEffect else emptyList(),
        )
    }

    fun withLoop(mode: LoopTransitionMode): TransitionConfig {
        if (loopMode == mode) return this
        val nextPreset =
            if (mode != LoopTransitionMode.NONE && preset != MixPreset.CUSTOM) MixPreset.CUSTOM else preset
        return copy(loopMode = mode, preset = nextPreset)
    }


    fun curvePoints(owner: CurveOwner): List<CurvePoint> = when (owner) {
        CurveOwner.VOLUME_OUT -> customVolumeOut
        CurveOwner.VOLUME_IN -> customVolumeIn
        CurveOwner.EQ_OUT -> customEqOut
        CurveOwner.EQ_IN -> customEqIn
        CurveOwner.FILTER_OUT -> customFilterOut
        CurveOwner.FILTER_IN -> customFilterIn
        CurveOwner.EFFECT -> customEffect
    }

    fun hasCustomCurve(owner: CurveOwner): Boolean = curvePoints(owner).isNotEmpty()

    val hasCustomVolume: Boolean get() = customVolumeOut.isNotEmpty() || customVolumeIn.isNotEmpty()
    val hasCustomFilter: Boolean get() = customFilterOut.isNotEmpty() || customFilterIn.isNotEmpty()
    val hasCustomEq: Boolean get() = customEqOut.isNotEmpty() || customEqIn.isNotEmpty()
    val hasAnyCustomCurves: Boolean
        get() = customVolumeOut.isNotEmpty() || customVolumeIn.isNotEmpty() || hasCustomEq ||
            customFilterOut.isNotEmpty() || customFilterIn.isNotEmpty() || customEffect.isNotEmpty()

    fun withCurvePoints(owner: CurveOwner, points: List<CurvePoint>): TransitionConfig {
        val nextPreset = if (points.isNotEmpty() && preset != MixPreset.CUSTOM) MixPreset.CUSTOM else preset
        return when (owner) {
            CurveOwner.VOLUME_OUT -> copy(customVolumeOut = points, preset = nextPreset)
            CurveOwner.VOLUME_IN -> copy(customVolumeIn = points, preset = nextPreset)
            CurveOwner.EQ_OUT -> copy(customEqOut = points, preset = nextPreset)
            CurveOwner.EQ_IN -> copy(customEqIn = points, preset = nextPreset)
            CurveOwner.FILTER_OUT -> copy(customFilterOut = points, preset = nextPreset)
            CurveOwner.FILTER_IN -> copy(customFilterIn = points, preset = nextPreset)
            CurveOwner.EFFECT -> copy(customEffect = points, preset = nextPreset)
        }
    }

    fun withCustomEditStarted(owner: CurveOwner): TransitionConfig {
        val seeded = curvePoints(owner).ifEmpty { seededCurve(owner) }
        return withCurvePoints(owner, seeded)
    }

    fun seededCurve(owner: CurveOwner): List<CurvePoint> = when (owner) {
        CurveOwner.VOLUME_OUT -> seedCurve { volumeOutAt(volumeCurve, it) }
        CurveOwner.VOLUME_IN -> seedCurve { volumeInAt(volumeCurve, it) }
        CurveOwner.EQ_OUT -> seedCurve { bassLevelAt(eqMode, it) }
        CurveOwner.EQ_IN -> seedCurve { bassLevelInAt(eqMode, it) }
        CurveOwner.FILTER_OUT -> {
            val dryVal = if (filterLegIsHighPass(filterMode, isOutgoingDeck = true)) 0f else 1f
            seedCurve { filterOutFractionAt(filterMode, it) ?: dryVal }
        }
        CurveOwner.FILTER_IN -> {
            val dryVal = if (filterLegIsHighPass(filterMode, isOutgoingDeck = false)) 0f else 1f
            seedCurve { filterInFractionAt(filterMode, it) ?: dryVal }
        }
        CurveOwner.EFFECT -> seedCurve { effectWetAt(effectMode, it) }
    }

}



fun TransitionConfig.toPlan(): TransitionPlan = TransitionPlan(
    preset = preset.toTransitionPreset(),
    volume = volumeCurve.toVolumeCurve(),
    eq = eqMode.toEqSwapMode(),
    filter = filterMode.toFilterMode(),
    effect = effectMode,
    loop = loopMode,
    tempoMatch = tempoMatch,
    bars = TransitionDurationBars.fromBars(duration.bars),
    offsetMs = userNudgeOffsetMs,
    zoneStartMs = zoneStartMs,
    customVolumeOut = customVolumeOut,
    customVolumeIn = customVolumeIn,
    customEqOut = customEqOut,
    customEqIn = customEqIn,
    customFilterOut = customFilterOut,
    customFilterIn = customFilterIn,
    customEffect = customEffect,
)

fun TransitionPlan.toConfig(): TransitionConfig = TransitionConfig(
    duration = TransitionBars.fromBars(bars.bars),
    volumeCurve = volume.toVolumeCurveMode(),
    eqMode = eq.toEqTransitionMode(),
    filterMode = filter.toFilterTransitionMode(),
    effectMode = effect,
    loopMode = loop,
    tempoMatch = tempoMatch,
    preset = preset.toMixPreset(),
    userNudgeOffsetMs = offsetMs,
    zoneStartMs = zoneStartMs,
    customVolumeOut = customVolumeOut,
    customVolumeIn = customVolumeIn,
    customEqOut = customEqOut,
    customEqIn = customEqIn,
    customFilterOut = customFilterOut,
    customFilterIn = customFilterIn,
    customEffect = customEffect,
)

private fun MixPreset.toTransitionPreset(): TransitionPreset = when (this) {
    MixPreset.AUTO -> TransitionPreset.AUTO
    MixPreset.BLEND -> TransitionPreset.BLEND
    MixPreset.RISE -> TransitionPreset.RISE
    MixPreset.FADE -> TransitionPreset.FADE
    MixPreset.WAVE -> TransitionPreset.WAVE
    MixPreset.MELT -> TransitionPreset.MELT
    MixPreset.SLAM -> TransitionPreset.SLAM
    MixPreset.DISSOLVE -> TransitionPreset.DISSOLVE
    MixPreset.MUFFLE -> TransitionPreset.MUFFLE
    MixPreset.BRIDGE -> TransitionPreset.BRIDGE
    MixPreset.LOOP -> TransitionPreset.LOOP
    MixPreset.ECHO_OUT -> TransitionPreset.ECHO_OUT
    MixPreset.FILTER_SWEEP -> TransitionPreset.FILTER_SWEEP
    MixPreset.DUB_THROW -> TransitionPreset.DUB_THROW
    MixPreset.REVERB_WASH -> TransitionPreset.REVERB_WASH
    MixPreset.VOCAL_HANDOFF -> TransitionPreset.VOCAL_HANDOFF
    MixPreset.TAPE_STOP -> TransitionPreset.TAPE_STOP
    MixPreset.NO_TRANSITION -> TransitionPreset.NONE
    MixPreset.CUSTOM -> TransitionPreset.CUSTOM
}

private fun TransitionPreset.toMixPreset(): MixPreset = when (this) {
    TransitionPreset.AUTO -> MixPreset.AUTO
    TransitionPreset.BLEND -> MixPreset.BLEND
    TransitionPreset.RISE -> MixPreset.RISE
    TransitionPreset.FADE -> MixPreset.FADE
    TransitionPreset.WAVE -> MixPreset.WAVE
    TransitionPreset.MELT -> MixPreset.MELT
    TransitionPreset.SLAM -> MixPreset.SLAM
    TransitionPreset.DISSOLVE -> MixPreset.DISSOLVE
    TransitionPreset.MUFFLE -> MixPreset.MUFFLE
    TransitionPreset.BRIDGE -> MixPreset.BRIDGE
    TransitionPreset.LOOP -> MixPreset.LOOP
    TransitionPreset.ECHO_OUT -> MixPreset.ECHO_OUT
    TransitionPreset.FILTER_SWEEP -> MixPreset.FILTER_SWEEP
    TransitionPreset.DUB_THROW -> MixPreset.DUB_THROW
    TransitionPreset.REVERB_WASH -> MixPreset.REVERB_WASH
    TransitionPreset.VOCAL_HANDOFF -> MixPreset.VOCAL_HANDOFF
    TransitionPreset.TAPE_STOP -> MixPreset.TAPE_STOP
    TransitionPreset.NONE -> MixPreset.NO_TRANSITION
    TransitionPreset.CUSTOM -> MixPreset.CUSTOM
}

private fun VolumeCurveMode.toVolumeCurve(): VolumeCurve = when (this) {
    VolumeCurveMode.SMOOTH_CROSSFADE -> VolumeCurve.SMOOTH_CROSSFADE
    VolumeCurveMode.OVERLAP -> VolumeCurve.OVERLAP
    VolumeCurveMode.FADE_IN_FADE_OUT -> VolumeCurve.FADE_IN_FADE_OUT
    VolumeCurveMode.CUT_IN_FADE_OUT -> VolumeCurve.CUT_IN_FADE_OUT
    VolumeCurveMode.FADE_IN_CUT_OUT -> VolumeCurve.FADE_IN_CUT_OUT
    VolumeCurveMode.CENTER_CUT -> VolumeCurve.CENTER_CUT
    VolumeCurveMode.FADE_IN_FAST_OUT -> VolumeCurve.FADE_IN_FAST_OUT
}

private fun VolumeCurve.toVolumeCurveMode(): VolumeCurveMode = when (this) {
    VolumeCurve.SMOOTH_CROSSFADE -> VolumeCurveMode.SMOOTH_CROSSFADE
    VolumeCurve.OVERLAP -> VolumeCurveMode.OVERLAP
    VolumeCurve.FADE_IN_FADE_OUT -> VolumeCurveMode.FADE_IN_FADE_OUT
    VolumeCurve.CUT_IN_FADE_OUT -> VolumeCurveMode.CUT_IN_FADE_OUT
    VolumeCurve.FADE_IN_CUT_OUT -> VolumeCurveMode.FADE_IN_CUT_OUT
    VolumeCurve.CENTER_CUT -> VolumeCurveMode.CENTER_CUT
    VolumeCurve.FADE_IN_FAST_OUT -> VolumeCurveMode.FADE_IN_FAST_OUT
}

private fun EqTransitionMode.toEqSwapMode(): EqSwapMode = when (this) {
    EqTransitionMode.CENTER_BASS_SWAP -> EqSwapMode.CENTRE_BASS_SWAP
    EqTransitionMode.END_BASS_SWAP -> EqSwapMode.END_BASS_SWAP
    EqTransitionMode.START_BASS_SWAP -> EqSwapMode.START_BASS_SWAP
    EqTransitionMode.THREE_BAND_FADE -> EqSwapMode.THREE_BAND_FADE
    EqTransitionMode.QUICK_BASS_CUT -> EqSwapMode.QUICK_BASS_CUT
    EqTransitionMode.LONG_BASS_CUT -> EqSwapMode.LONG_BASS_CUT
    EqTransitionMode.NONE -> EqSwapMode.NONE
}

private fun EqSwapMode.toEqTransitionMode(): EqTransitionMode = when (this) {
    EqSwapMode.CENTRE_BASS_SWAP -> EqTransitionMode.CENTER_BASS_SWAP
    EqSwapMode.END_BASS_SWAP -> EqTransitionMode.END_BASS_SWAP
    EqSwapMode.START_BASS_SWAP -> EqTransitionMode.START_BASS_SWAP
    EqSwapMode.THREE_BAND_FADE -> EqTransitionMode.THREE_BAND_FADE
    EqSwapMode.QUICK_BASS_CUT -> EqTransitionMode.QUICK_BASS_CUT
    EqSwapMode.LONG_BASS_CUT -> EqTransitionMode.LONG_BASS_CUT
    EqSwapMode.NONE -> EqTransitionMode.NONE
}

private fun FilterTransitionMode.toFilterMode(): FilterMode = when (this) {
    FilterTransitionMode.LOW_PASS_OUT -> FilterMode.LOW_PASS_OUT
    FilterTransitionMode.HIGH_PASS_OUT -> FilterMode.HIGH_PASS_OUT
    FilterTransitionMode.LOW_PASS_IN -> FilterMode.LOW_PASS_IN
    FilterTransitionMode.HIGH_PASS_IN -> FilterMode.HIGH_PASS_IN
    FilterTransitionMode.HPF_OUT_LPF_IN -> FilterMode.LOW_PASS_OUT_HIGH_PASS_IN
    FilterTransitionMode.HPF_OUT_HPF_IN -> FilterMode.HIGH_PASS_OUT_HIGH_PASS_IN
    FilterTransitionMode.RISE_SWEEP -> FilterMode.RISE_SWEEP
    FilterTransitionMode.NONE -> FilterMode.NONE
}

private fun FilterMode.toFilterTransitionMode(): FilterTransitionMode = when (this) {
    FilterMode.LOW_PASS_OUT -> FilterTransitionMode.LOW_PASS_OUT
    FilterMode.HIGH_PASS_OUT -> FilterTransitionMode.HIGH_PASS_OUT
    FilterMode.LOW_PASS_IN -> FilterTransitionMode.LOW_PASS_IN
    FilterMode.HIGH_PASS_IN -> FilterTransitionMode.HIGH_PASS_IN
    FilterMode.LOW_PASS_OUT_HIGH_PASS_IN -> FilterTransitionMode.HPF_OUT_LPF_IN
    FilterMode.HIGH_PASS_OUT_HIGH_PASS_IN -> FilterTransitionMode.HPF_OUT_HPF_IN
    FilterMode.RISE_SWEEP -> FilterTransitionMode.RISE_SWEEP
    FilterMode.NONE -> FilterTransitionMode.NONE
}


private const val CENTER_CUT_RAMP = 0.005f

fun volumeOutAt(curve: VolumeCurveMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (curve) {
        VolumeCurveMode.SMOOTH_CROSSFADE ->
            MixTransitionPresets.equalPowerOut(p)
        VolumeCurveMode.OVERLAP ->
            1f - MixTransitionPresets.smoothstep(0.5f, 0.92f, p)
        VolumeCurveMode.FADE_IN_FADE_OUT ->
            1f - MixTransitionPresets.smoothstep(0.05f, 0.45f, p)
        VolumeCurveMode.CUT_IN_FADE_OUT ->
            1f - MixTransitionPresets.smoothstep(0.05f, 0.85f, p)
        VolumeCurveMode.FADE_IN_CUT_OUT ->
            if (p < 0.8f) 1f else (1f - (p - 0.8f) / 0.2f).coerceIn(0f, 1f)
        VolumeCurveMode.CENTER_CUT ->
            when {
                p < 0.5f - CENTER_CUT_RAMP -> 1f
                p > 0.5f + CENTER_CUT_RAMP -> 0f
                else -> 1f - (p - (0.5f - CENTER_CUT_RAMP)) / (2f * CENTER_CUT_RAMP)
            }
        VolumeCurveMode.FADE_IN_FAST_OUT ->
            1f - MixTransitionPresets.smoothstep(0.02f, 0.5f, p)
    }
}

fun volumeInAt(curve: VolumeCurveMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (curve) {
        VolumeCurveMode.SMOOTH_CROSSFADE ->
            MixTransitionPresets.equalPowerIn(p)
        VolumeCurveMode.OVERLAP ->
            MixTransitionPresets.smoothstep(0f, 0.5f, p)
        VolumeCurveMode.FADE_IN_FADE_OUT ->
            MixTransitionPresets.smoothstep(0.55f, 0.95f, p)
        VolumeCurveMode.CUT_IN_FADE_OUT ->
            when {
                p < 0.35f - CENTER_CUT_RAMP -> 0f
                p > 0.35f + CENTER_CUT_RAMP -> 1f
                else -> (p - (0.35f - CENTER_CUT_RAMP)) / (2f * CENTER_CUT_RAMP)
            }
        VolumeCurveMode.FADE_IN_CUT_OUT ->
            MixTransitionPresets.smoothstep(0.05f, 0.8f, p)
        VolumeCurveMode.CENTER_CUT ->
            when {
                p < 0.5f - CENTER_CUT_RAMP -> 0f
                p > 0.5f + CENTER_CUT_RAMP -> 1f
                else -> (p - (0.5f - CENTER_CUT_RAMP)) / (2f * CENTER_CUT_RAMP)
            }
        VolumeCurveMode.FADE_IN_FAST_OUT ->
            MixTransitionPresets.smoothstep(0.0f, 0.4f, p)
    }
}

fun bassLevelAt(mode: EqTransitionMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        EqTransitionMode.CENTER_BASS_SWAP -> 1f - MixTransitionPresets.smoothstep(0.47f, 0.53f, p)
        EqTransitionMode.END_BASS_SWAP -> 1f - MixTransitionPresets.smoothstep(0.82f, 0.88f, p)
        EqTransitionMode.START_BASS_SWAP -> 1f - MixTransitionPresets.smoothstep(0.05f, 0.12f, p)
        EqTransitionMode.THREE_BAND_FADE -> 1f - MixTransitionPresets.smoothstep(0.25f, 0.75f, p)
        EqTransitionMode.QUICK_BASS_CUT -> 1f - MixTransitionPresets.smoothstep(0.32f, 0.38f, p)
        EqTransitionMode.LONG_BASS_CUT -> 1f - MixTransitionPresets.smoothstep(0.18f, 0.24f, p)
        EqTransitionMode.NONE -> 1f
    }
}

fun bassLevelInAt(mode: EqTransitionMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        EqTransitionMode.CENTER_BASS_SWAP -> MixTransitionPresets.smoothstep(0.47f, 0.53f, p)
        EqTransitionMode.END_BASS_SWAP -> MixTransitionPresets.smoothstep(0.82f, 0.88f, p)
        EqTransitionMode.START_BASS_SWAP -> MixTransitionPresets.smoothstep(0.05f, 0.12f, p)
        EqTransitionMode.THREE_BAND_FADE -> MixTransitionPresets.smoothstep(0.25f, 0.75f, p)
        EqTransitionMode.QUICK_BASS_CUT -> MixTransitionPresets.smoothstep(0.54f, 0.60f, p)
        EqTransitionMode.LONG_BASS_CUT -> MixTransitionPresets.smoothstep(0.72f, 0.78f, p)
        EqTransitionMode.NONE -> 1f
    }
}

fun filterOutFractionAt(mode: FilterTransitionMode, x: Float): Float? {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        FilterTransitionMode.LOW_PASS_OUT ->
            1f - 0.92f * MixTransitionPresets.smoothstep(0.05f, 0.85f, p)
        FilterTransitionMode.HIGH_PASS_OUT -> {
            val sweep = MixTransitionPresets.smoothstep(0.05f, 0.85f, p)
            0.85f * sweep * sweep
        }
        FilterTransitionMode.HPF_OUT_LPF_IN -> {
            val sweep = MixTransitionPresets.smoothstep(0.05f, 0.85f, p)
            0.85f * sweep * sweep
        }
        FilterTransitionMode.HPF_OUT_HPF_IN -> {
            val sweep = MixTransitionPresets.smoothstep(0.05f, 0.85f, p)
            0.85f * sweep * sweep
        }
        FilterTransitionMode.RISE_SWEEP -> {
            val sweep = MixTransitionPresets.smoothstep(0.05f, 0.78f, p)
            0.90f * sweep * sweep
        }
        FilterTransitionMode.LOW_PASS_IN,
        FilterTransitionMode.HIGH_PASS_IN,
        FilterTransitionMode.NONE -> null
    }
}

fun filterInFractionAt(mode: FilterTransitionMode, x: Float): Float? {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        FilterTransitionMode.LOW_PASS_OUT,
        FilterTransitionMode.HIGH_PASS_OUT,
        FilterTransitionMode.NONE -> null
        FilterTransitionMode.LOW_PASS_IN -> {
            val sweep = MixTransitionPresets.smoothstep(0.15f, 0.92f, p)
            0.08f + 0.92f * sweep
        }
        FilterTransitionMode.HIGH_PASS_IN,
        FilterTransitionMode.HPF_OUT_HPF_IN -> {
            val sweep = MixTransitionPresets.smoothstep(0.15f, 0.90f, p)
            0.85f * (1f - sweep) * (1f - sweep)
        }
        FilterTransitionMode.HPF_OUT_LPF_IN -> {
            val sweep = MixTransitionPresets.smoothstep(0.15f, 0.92f, p)
            0.08f + 0.92f * sweep
        }
        FilterTransitionMode.RISE_SWEEP -> {
            val sweep = MixTransitionPresets.smoothstep(0.22f, 0.92f, p)
            0.10f + 0.90f * sweep
        }
    }
}

fun filterLegIsHighPass(mode: FilterTransitionMode, isOutgoingDeck: Boolean): Boolean = when (mode) {
    FilterTransitionMode.LOW_PASS_OUT -> false
    FilterTransitionMode.HIGH_PASS_OUT -> true
    FilterTransitionMode.LOW_PASS_IN -> false
    FilterTransitionMode.HIGH_PASS_IN -> true
    FilterTransitionMode.HPF_OUT_LPF_IN -> isOutgoingDeck
    FilterTransitionMode.HPF_OUT_HPF_IN -> true
    FilterTransitionMode.RISE_SWEEP -> isOutgoingDeck
    FilterTransitionMode.NONE -> false
}

fun filterFractionToHz(fraction: Float, isHighPass: Boolean = false): Float {
    val f = fraction.coerceIn(0f, 1f)
    val minHz = if (isHighPass) 35f else 180f
    val maxHz = if (isHighPass) 2_800f else 16_000f
    val logSpan = kotlin.math.ln(maxHz / minHz) / kotlin.math.ln(2f)
    return (minHz * 2f.pow(logSpan * f)).coerceIn(minHz, maxHz)
}

fun effectWetAt(mode: EffectTransitionMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        EffectTransitionMode.REVERB_OUT_CENTER ->
            MixTransitionPresets.smoothstep(0.05f, 0.35f, p)
        EffectTransitionMode.REVERB_CUT_END ->
            MixTransitionPresets.smoothstep(0.10f, 0.55f, p) *
                (1f - MixTransitionPresets.smoothstep(0.85f, 0.95f, p))
        EffectTransitionMode.REVERB_OUT_END ->
            MixTransitionPresets.smoothstep(0.35f, 0.90f, p)
        EffectTransitionMode.DELAY_HALF_CUT_END,
        EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END ->
            MixTransitionPresets.smoothstep(0.15f, 0.50f, p) *
                (1f - MixTransitionPresets.smoothstep(0.80f, 0.92f, p))
        EffectTransitionMode.ECHO_HALF_CUT_END ->
            MixTransitionPresets.smoothstep(0.10f, 0.45f, p) *
                (1f - MixTransitionPresets.smoothstep(0.75f, 0.90f, p))
        EffectTransitionMode.ECHO_HALF_OUT_END ->
            MixTransitionPresets.smoothstep(0.30f, 0.95f, p)
        EffectTransitionMode.NONE -> 0f
    }
}

fun effectDelayBeats(mode: EffectTransitionMode): Float = when (mode) {
    EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END -> 0.75f
    EffectTransitionMode.DELAY_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_OUT_END -> 0.5f
    else -> 0f
}

fun effectFeedback(mode: EffectTransitionMode): Float = when (mode) {
    EffectTransitionMode.REVERB_OUT_CENTER,
    EffectTransitionMode.REVERB_CUT_END,
    EffectTransitionMode.REVERB_OUT_END -> 0.30f
    EffectTransitionMode.DELAY_HALF_CUT_END,
    EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END -> 0.38f
    EffectTransitionMode.ECHO_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_OUT_END -> 0.55f
    EffectTransitionMode.NONE -> 0f
}

fun engineStyleForPreset(preset: TransitionPreset): MixTransitionPresets.MixTransitionStyle? = when (preset) {
    TransitionPreset.FADE -> MixTransitionPresets.MixTransitionStyle.FADE
    TransitionPreset.RISE -> MixTransitionPresets.MixTransitionStyle.RISE
    TransitionPreset.BLEND -> MixTransitionPresets.MixTransitionStyle.BLEND
    TransitionPreset.WAVE -> MixTransitionPresets.MixTransitionStyle.WAVE
    TransitionPreset.MELT -> MixTransitionPresets.MixTransitionStyle.MELT
    TransitionPreset.SLAM -> MixTransitionPresets.MixTransitionStyle.SLAM
    TransitionPreset.DISSOLVE -> MixTransitionPresets.MixTransitionStyle.DISSOLVE
    TransitionPreset.MUFFLE -> MixTransitionPresets.MixTransitionStyle.MUFFLE
    TransitionPreset.BRIDGE -> MixTransitionPresets.MixTransitionStyle.BRIDGE
    TransitionPreset.LOOP -> MixTransitionPresets.MixTransitionStyle.LOOP
    TransitionPreset.ECHO_OUT -> MixTransitionPresets.MixTransitionStyle.ECHO_OUT
    TransitionPreset.FILTER_SWEEP -> MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP
    TransitionPreset.DUB_THROW -> MixTransitionPresets.MixTransitionStyle.DUB_THROW
    TransitionPreset.REVERB_WASH -> MixTransitionPresets.MixTransitionStyle.REVERB_WASH
    TransitionPreset.VOCAL_HANDOFF -> MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF
    TransitionPreset.TAPE_STOP -> MixTransitionPresets.MixTransitionStyle.TAPE_STOP
    TransitionPreset.AUTO, TransitionPreset.CUSTOM, TransitionPreset.NONE -> null
}

fun engineStyleForMixPreset(preset: MixPreset): MixTransitionPresets.MixTransitionStyle? =
    engineStyleForPreset(preset.toTransitionPreset())

fun planFrameAt(
    plan: TransitionPlan,
    progress: Float,
    beatsTotal: Int,
    bpm: Float,
): MixTransitionPresets.TransitionFrame {
    val p = progress.coerceIn(0f, 1f)
    val hasCustomCurves = plan.customVolumeOut.isNotEmpty() || plan.customVolumeIn.isNotEmpty() ||
        plan.customEqOut.isNotEmpty() || plan.customEqIn.isNotEmpty() ||
        plan.customFilterOut.isNotEmpty() || plan.customFilterIn.isNotEmpty() ||
        plan.customEffect.isNotEmpty()
    if (!hasCustomCurves) {
        val engineStyle = engineStyleForPreset(plan.preset)
        if (engineStyle != null) {
            return MixTransitionPresets.frame(engineStyle, p, beatsTotal, bpm)
        }
    }

    val volumeCurve = plan.volume.toVolumeCurveMode()
    val eqMode = plan.eq.toEqTransitionMode()
    val filterMode = plan.filter.toFilterTransitionMode()

    val isMufflePreset = plan.preset == TransitionPreset.MUFFLE
    val fadeOut = curveLevelAt(plan.customVolumeOut, p) ?: if (isMufflePreset) {
        val beats = beatsTotal.coerceAtLeast(4)
        val sw = 0.75f
        val exit = (sw + 2f / beats).coerceAtMost(1f)
        if (p < sw) 1f else {
            val t = ((p - sw) / (exit - sw).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            1f - t * t * (3f - 2f * t)
        }
    } else volumeOutAt(volumeCurve, p)
    val fadeIn = curveLevelAt(plan.customVolumeIn, p) ?: if (isMufflePreset) {
        val t = (p / 0.75f).coerceIn(0f, 1f)
        kotlin.math.sin(t * kotlin.math.PI / 2.0).toFloat()
    } else volumeInAt(volumeCurve, p)

    val bassActive = plan.customEqOut.isNotEmpty() || plan.customEqIn.isNotEmpty() ||
        eqMode != EqTransitionMode.NONE
    val bassLevelOut = curveLevelAt(plan.customEqOut, p) ?: bassLevelAt(eqMode, p)
    val bassLevelIn = curveLevelAt(plan.customEqIn, p) ?: bassLevelInAt(eqMode, p)

    val legA = curveLevelAt(plan.customFilterOut, p) ?: filterOutFractionAt(filterMode, p)
    val legB = curveLevelAt(plan.customFilterIn, p) ?: filterInFractionAt(filterMode, p)
    val outIsHpf = filterLegIsHighPass(filterMode, isOutgoingDeck = true)
    val inIsHpf = filterLegIsHighPass(filterMode, isOutgoingDeck = false)
    val modeOut = when {
        legA == null -> MixSweepAudioProcessor.FilterMode.BYPASS
        outIsHpf && legA <= 0.025f -> MixSweepAudioProcessor.FilterMode.BYPASS
        !outIsHpf && legA >= 0.975f -> MixSweepAudioProcessor.FilterMode.BYPASS
        outIsHpf -> MixSweepAudioProcessor.FilterMode.HIGH_PASS
        else -> MixSweepAudioProcessor.FilterMode.LOW_PASS
    }
    val modeIn = when {
        legB == null -> MixSweepAudioProcessor.FilterMode.BYPASS
        inIsHpf && legB <= 0.025f -> MixSweepAudioProcessor.FilterMode.BYPASS
        !inIsHpf && legB >= 0.975f -> MixSweepAudioProcessor.FilterMode.BYPASS
        inIsHpf -> MixSweepAudioProcessor.FilterMode.HIGH_PASS
        else -> MixSweepAudioProcessor.FilterMode.LOW_PASS
    }

    val effectWet = curveLevelAt(plan.customEffect, p) ?: effectWetAt(plan.effect, p)
    val delayBeats = effectDelayBeats(plan.effect)
    val beatMs = if (bpm > 0f) 60_000f / bpm else 500f
    val handTailWithoutMode =
        plan.customEffect.isNotEmpty() && plan.effect == EffectTransitionMode.NONE
    val delayMs = when {
        delayBeats > 0f -> delayBeats * beatMs
        handTailWithoutMode -> 0.5f * beatMs
        else -> 95f
    }
    val feedback = if (handTailWithoutMode) 0.45f else effectFeedback(plan.effect)

    return MixTransitionPresets.TransitionFrame(
        fadeIn = fadeIn,
        fadeOut = fadeOut,
        bassDuckOut = if (bassActive) 1f - bassLevelOut else 0f,
        bassDuckIn = if (bassActive) 1f - bassLevelIn else 0f,
        bassSwapOut = !bassActive || bassLevelOut >= 0.5f,
        bassSwapIn = !bassActive || bassLevelIn >= 0.5f,
        sweepHz = legA?.takeIf { modeOut != MixSweepAudioProcessor.FilterMode.BYPASS }?.let { filterFractionToHz(it, outIsHpf) },
        sweepHzIn = legB?.takeIf { modeIn != MixSweepAudioProcessor.FilterMode.BYPASS }?.let { filterFractionToHz(it, inIsHpf) },
        sweepQ = 0.7f,
        sweepModeOut = modeOut,
        sweepModeIn = modeIn,
        effectWet = effectWet,
        effectDelayMs = delayMs,
        effectFeedback = feedback,
    )
}
