package com.alananasss.kittytune.audio.automix

import android.content.Context


enum class TransitionPreset {
    CUSTOM,
    AUTO,
    FADE,
    RISE,
    BLEND,
    WAVE,
    MELT,
    SLAM,
    DISSOLVE,
    MUFFLE,
    BRIDGE,
    LOOP,
    ECHO_OUT,
    FILTER_SWEEP,
    DUB_THROW,
    REVERB_WASH,
    VOCAL_HANDOFF,
    TAPE_STOP,
    NONE,
}

fun MixTransitionPresets.MixTransitionStyle.toTransitionPreset(): TransitionPreset = when (this) {
    MixTransitionPresets.MixTransitionStyle.BLEND -> TransitionPreset.BLEND
    MixTransitionPresets.MixTransitionStyle.RISE -> TransitionPreset.RISE
    MixTransitionPresets.MixTransitionStyle.FADE -> TransitionPreset.FADE
    MixTransitionPresets.MixTransitionStyle.WAVE -> TransitionPreset.WAVE
    MixTransitionPresets.MixTransitionStyle.MELT -> TransitionPreset.MELT
    MixTransitionPresets.MixTransitionStyle.SLAM -> TransitionPreset.SLAM
    MixTransitionPresets.MixTransitionStyle.DISSOLVE -> TransitionPreset.DISSOLVE
    MixTransitionPresets.MixTransitionStyle.MUFFLE -> TransitionPreset.MUFFLE
    MixTransitionPresets.MixTransitionStyle.BRIDGE -> TransitionPreset.BRIDGE
    MixTransitionPresets.MixTransitionStyle.LOOP -> TransitionPreset.LOOP
    MixTransitionPresets.MixTransitionStyle.ECHO_OUT -> TransitionPreset.ECHO_OUT
    MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP -> TransitionPreset.FILTER_SWEEP
    MixTransitionPresets.MixTransitionStyle.DUB_THROW -> TransitionPreset.DUB_THROW
    MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> TransitionPreset.REVERB_WASH
    MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF -> TransitionPreset.VOCAL_HANDOFF
    MixTransitionPresets.MixTransitionStyle.TAPE_STOP -> TransitionPreset.TAPE_STOP
    MixTransitionPresets.MixTransitionStyle.AUTO -> TransitionPreset.BLEND
}

enum class VolumeCurve {
    SMOOTH_CROSSFADE,
    OVERLAP,
    FADE_IN_FADE_OUT,
    CUT_IN_FADE_OUT,
    FADE_IN_CUT_OUT,
    CENTER_CUT,
    FADE_IN_FAST_OUT;

    companion object {
        fun legacyValueOf(name: String?): VolumeCurve? = when (name) {
            "CUT" -> CENTER_CUT
            "FADE_OUT_CUT_IN" -> CUT_IN_FADE_OUT
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

enum class EqSwapMode {
    CENTRE_BASS_SWAP,
    END_BASS_SWAP,
    START_BASS_SWAP,
    THREE_BAND_FADE,
    QUICK_BASS_CUT,
    LONG_BASS_CUT,
    NONE,
}

enum class FilterMode {
    LOW_PASS_OUT_HIGH_PASS_IN,
    HIGH_PASS_OUT_HIGH_PASS_IN,
    RISE_SWEEP,
    LOW_PASS_OUT,
    HIGH_PASS_OUT,
    LOW_PASS_IN,
    HIGH_PASS_IN,
    NONE;

    companion object {
        fun legacyValueOf(name: String?): FilterMode? = when (name) {
            "HIGH_PASS_FILTER_OUT", "LOW_PASS_FILTER_IN" -> LOW_PASS_OUT_HIGH_PASS_IN
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

enum class TransitionDurationBars(val bars: Int, val beats: Int) {
    BARS_2(2, 8),
    BARS_4(4, 16),
    BARS_8(8, 32),
    BARS_16(16, 64);

    companion object {
        fun fromBars(bars: Int): TransitionDurationBars =
            entries.firstOrNull { it.bars == bars } ?: BARS_4
    }
}

data class TransitionPlan(
    val preset: TransitionPreset = TransitionPreset.AUTO,
    val volume: VolumeCurve = VolumeCurve.OVERLAP,
    val eq: EqSwapMode = EqSwapMode.CENTRE_BASS_SWAP,
    val filter: FilterMode = FilterMode.NONE,
    val effect: EffectTransitionMode = EffectTransitionMode.NONE,
    val loop: LoopTransitionMode = LoopTransitionMode.NONE,
    val tempoMatch: TempoMatchMode = TempoMatchMode.AUTO,
    val bars: TransitionDurationBars = TransitionDurationBars.BARS_4,
    val offsetMs: Long = -1L,
    val zoneStartMs: Long = -1L,
    val customVolumeOut: List<CurvePoint> = emptyList(),
    val customVolumeIn: List<CurvePoint> = emptyList(),
    val customEqOut: List<CurvePoint> = emptyList(),
    val customEqIn: List<CurvePoint> = emptyList(),
    val customFilterOut: List<CurvePoint> = emptyList(),
    val customFilterIn: List<CurvePoint> = emptyList(),
    val customEffect: List<CurvePoint> = emptyList(),
    val outBpmOverride: Float = 0f,
    val inBpmOverride: Float = 0f,
) {
    val isAuto: Boolean get() = preset == TransitionPreset.AUTO

    fun presetCurves(preset: TransitionPreset): Triple<VolumeCurve, EqSwapMode, FilterMode>? =
        when (preset) {
            TransitionPreset.FADE -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.NONE, FilterMode.NONE)
            TransitionPreset.RISE -> Triple(VolumeCurve.FADE_IN_CUT_OUT, EqSwapMode.NONE, FilterMode.RISE_SWEEP)
            TransitionPreset.BLEND -> Triple(VolumeCurve.OVERLAP, EqSwapMode.CENTRE_BASS_SWAP, FilterMode.NONE)
            TransitionPreset.WAVE -> Triple(VolumeCurve.OVERLAP, EqSwapMode.THREE_BAND_FADE, FilterMode.LOW_PASS_OUT_HIGH_PASS_IN)
            TransitionPreset.MELT -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.CENTRE_BASS_SWAP, FilterMode.HIGH_PASS_OUT_HIGH_PASS_IN)
            TransitionPreset.SLAM -> Triple(VolumeCurve.CENTER_CUT, EqSwapMode.QUICK_BASS_CUT, FilterMode.NONE)
            TransitionPreset.DISSOLVE -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.NONE, FilterMode.HIGH_PASS_OUT)
            TransitionPreset.MUFFLE -> Triple(VolumeCurve.OVERLAP, EqSwapMode.END_BASS_SWAP, FilterMode.LOW_PASS_OUT)
            TransitionPreset.BRIDGE -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.NONE, FilterMode.NONE)
            TransitionPreset.LOOP -> Triple(VolumeCurve.FADE_IN_CUT_OUT, EqSwapMode.QUICK_BASS_CUT, FilterMode.RISE_SWEEP)
            TransitionPreset.NONE -> Triple(VolumeCurve.CENTER_CUT, EqSwapMode.NONE, FilterMode.NONE)
            TransitionPreset.ECHO_OUT -> Triple(VolumeCurve.FADE_IN_CUT_OUT, EqSwapMode.NONE, FilterMode.NONE)
            TransitionPreset.FILTER_SWEEP -> Triple(VolumeCurve.OVERLAP, EqSwapMode.NONE, FilterMode.LOW_PASS_OUT_HIGH_PASS_IN)
            TransitionPreset.DUB_THROW -> Triple(VolumeCurve.FADE_IN_CUT_OUT, EqSwapMode.QUICK_BASS_CUT, FilterMode.LOW_PASS_OUT)
            TransitionPreset.REVERB_WASH -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.NONE, FilterMode.LOW_PASS_OUT)
            TransitionPreset.VOCAL_HANDOFF -> Triple(VolumeCurve.SMOOTH_CROSSFADE, EqSwapMode.NONE, FilterMode.HIGH_PASS_OUT)
            TransitionPreset.TAPE_STOP -> Triple(VolumeCurve.FADE_IN_CUT_OUT, EqSwapMode.CENTRE_BASS_SWAP, FilterMode.NONE)
            TransitionPreset.AUTO, TransitionPreset.CUSTOM -> null
        }

    fun withPresetSelected(preset: TransitionPreset): TransitionPlan {
        val cleared = copy(
            customVolumeOut = emptyList(), customVolumeIn = emptyList(),
            customEqOut = emptyList(), customEqIn = emptyList(),
            customFilterOut = emptyList(), customFilterIn = emptyList(), customEffect = emptyList(),
        )
        val curves = presetCurves(preset) ?: return if (preset == TransitionPreset.AUTO) {
            cleared.copy(preset = preset, effect = EffectTransitionMode.NONE, loop = LoopTransitionMode.NONE)
        } else {
            cleared.copy(preset = preset)
        }
        val presetEffect = effectForPreset(preset)
        return cleared.copy(
            preset = preset,
            volume = curves.first,
            eq = curves.second,
            filter = curves.third,
            effect = presetEffect,
            loop = if (preset == TransitionPreset.LOOP) LoopTransitionMode.BEAT_4 else LoopTransitionMode.NONE,
        )
    }

    fun withCurves(volume: VolumeCurve = this.volume, eq: EqSwapMode = this.eq, filter: FilterMode = this.filter): TransitionPlan {
        val carriesBeyondTheTriple = customVolumeOut.isNotEmpty() || customVolumeIn.isNotEmpty() ||
            customEqOut.isNotEmpty() || customEqIn.isNotEmpty() ||
            customFilterOut.isNotEmpty() || customFilterIn.isNotEmpty() || customEffect.isNotEmpty() ||
            effect != EffectTransitionMode.NONE || loop != LoopTransitionMode.NONE
        val matched = if (carriesBeyondTheTriple) null else TransitionPreset.entries.firstOrNull { candidate ->
            candidate !in setOf(
                TransitionPreset.AUTO, TransitionPreset.CUSTOM, TransitionPreset.BRIDGE, TransitionPreset.LOOP,
                TransitionPreset.ECHO_OUT, TransitionPreset.FILTER_SWEEP, TransitionPreset.DUB_THROW,
                TransitionPreset.REVERB_WASH, TransitionPreset.VOCAL_HANDOFF, TransitionPreset.TAPE_STOP,
            ) &&
                presetCurves(candidate)?.let { it.first == volume && it.second == eq && it.third == filter } == true
        }
        return copy(
            preset = matched ?: TransitionPreset.CUSTOM,
            volume = volume,
            eq = eq,
            filter = filter,
            customVolumeOut = if (volume == this.volume) customVolumeOut else emptyList(),
            customVolumeIn = if (volume == this.volume) customVolumeIn else emptyList(),
            customEqOut = if (eq == this.eq) customEqOut else emptyList(),
            customEqIn = if (eq == this.eq) customEqIn else emptyList(),
            customFilterOut = if (filter == this.filter) customFilterOut else emptyList(),
            customFilterIn = if (filter == this.filter) customFilterIn else emptyList(),
        )
    }

    fun resolveAuto(
        outBpm: Float,
        inBpm: Float,
        outCamelot: String?,
        inCamelot: String?,
        energyGap: Float? = null,
    ): TransitionPlan {
        if (!isAuto) return this
        val style = MixTransitionPresets.autoSelect(
            outBpm = outBpm,
            inBpm = inBpm,
            keyFit = MixTransitionPresets.keyFitOf(outCamelot, inCamelot),
            energyGap = energyGap,
        )
        val uiPreset = style.toTransitionPreset()
        return copy(preset = uiPreset).let { resolved ->
            val curves = resolved.presetCurves(resolved.preset)
            resolved.copy(
                volume = curves?.first ?: resolved.volume,
                eq = curves?.second ?: resolved.eq,
                filter = curves?.third ?: resolved.filter,
                effect = effectForPreset(resolved.preset),
                loop = if (resolved.preset == TransitionPreset.LOOP) LoopTransitionMode.BEAT_4 else resolved.loop,
            )
        }
    }

    fun toEngineStyle(): MixTransitionPresets.MixTransitionStyle? = when (preset) {
        TransitionPreset.AUTO -> null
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
        TransitionPreset.NONE -> MixTransitionPresets.MixTransitionStyle.SLAM
        TransitionPreset.CUSTOM -> when {
            filter != FilterMode.NONE -> MixTransitionPresets.MixTransitionStyle.RISE
            eq == EqSwapMode.QUICK_BASS_CUT -> MixTransitionPresets.MixTransitionStyle.SLAM
            eq == EqSwapMode.LONG_BASS_CUT -> MixTransitionPresets.MixTransitionStyle.BLEND
            volume == VolumeCurve.CENTER_CUT -> MixTransitionPresets.MixTransitionStyle.SLAM
            volume == VolumeCurve.FADE_IN_FAST_OUT -> MixTransitionPresets.MixTransitionStyle.SLAM
            eq == EqSwapMode.CENTRE_BASS_SWAP && volume == VolumeCurve.OVERLAP ->
                MixTransitionPresets.MixTransitionStyle.BLEND
            else -> MixTransitionPresets.MixTransitionStyle.FADE
        }
    }

    private fun effectForPreset(p: TransitionPreset): EffectTransitionMode = when (p) {
        TransitionPreset.DISSOLVE -> EffectTransitionMode.ECHO_HALF_OUT_END
        TransitionPreset.ECHO_OUT -> EffectTransitionMode.ECHO_HALF_CUT_END
        TransitionPreset.DUB_THROW -> EffectTransitionMode.DELAY_HALF_CUT_END
        TransitionPreset.REVERB_WASH -> EffectTransitionMode.REVERB_OUT_END
        TransitionPreset.VOCAL_HANDOFF,
        TransitionPreset.TAPE_STOP -> EffectTransitionMode.REVERB_CUT_END
        else -> EffectTransitionMode.NONE
    }


    fun serialize(): String =
        listOf(
            preset.name,
            volume.name,
            eq.name,
            filter.name,
            effect.name,
            loop.name,
            tempoMatch.name,
            bars.name,
            offsetMs.toString(),
            zoneStartMs.toString(),
            customVolumeOut.serializePoints(),
            customVolumeIn.serializePoints(),
            customEqOut.serializePoints(),
            customEqIn.serializePoints(),
            customFilterOut.serializePoints(),
            customFilterIn.serializePoints(),
            customEffect.serializePoints(),
            OFFSET_SENTINEL_V2,
        ).let { base ->
            if (outBpmOverride in 40f..240f || inBpmOverride in 40f..240f) {
                base + listOf(
                    formatBpmToken(outBpmOverride),
                    formatBpmToken(inBpmOverride),
                )
            } else {
                base
            }
        }.joinToString("|")

    fun toShareCode(
        outBpm: Float = this.outBpmOverride,
        inBpm: Float = this.inBpmOverride,
    ): String {
        val payload = copy(
            outBpmOverride = if (outBpm in 40f..240f) outBpm else 0f,
            inBpmOverride = if (inBpm in 40f..240f) inBpm else 0f,
        ).serialize()
        val encoded = java.util.Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(payload.toByteArray(Charsets.UTF_8))
        return SHARE_CODE_PREFIX + encoded
    }

    companion object {

        private const val OFFSET_SENTINEL_V2 = "o2"
        const val SHARE_CODE_PREFIX = "KTMX1:"

        private fun formatBpmToken(bpm: Float): String {
            if (bpm !in 40f..240f) return ""
            val rounded = kotlin.math.round(bpm)
            return if (kotlin.math.abs(bpm - rounded) < 0.05f) {
                rounded.toInt().toString()
            } else {
                java.lang.String.format(java.util.Locale.US, "%.1f", bpm)
            }
        }

        fun fromShareCode(raw: String?): TransitionPlan? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val prefixIdx = text.indexOf(SHARE_CODE_PREFIX)
            if (prefixIdx >= 0) {
                val afterPrefix = text.substring(prefixIdx + SHARE_CODE_PREFIX.length)
                val token = afterPrefix.takeWhile {
                    it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' ||
                        it == '-' || it == '_' || it == '+' || it == '/' || it == '='
                }
                if (token.isNotEmpty()) {
                    val decoded = runCatching {
                        val bytes = java.util.Base64.getUrlDecoder().decode(token)
                        String(bytes, Charsets.UTF_8)
                    }.recoverCatching {
                        val bytes = java.util.Base64.getDecoder().decode(token)
                        String(bytes, Charsets.UTF_8)
                    }.getOrNull()
                    if (decoded != null) {
                        deserialize(decoded)?.let { return it }
                    }
                }
            }
            return deserialize(text)
        }

        private fun List<CurvePoint>.serializePoints(): String =
            joinToString(";") { "${(it.x * 1000).toInt()}/${(it.y * 1000).toInt()}" }

        private fun parsePoints(raw: String?): List<CurvePoint> =
            raw?.takeIf { it.isNotBlank() }?.split(";")?.mapNotNull { token ->
                val xy = token.split("/")
                val x = xy.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val y = xy.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                CurvePoint(x / 1000f, y / 1000f)
            }?.takeIf { it.isNotEmpty() } ?: emptyList()

        fun deserialize(raw: String?): TransitionPlan? = runCatching {
            val parts = raw?.split("|") ?: return null
            if (parts.size !in 5..20) return null
            val isLegacyLine = parts.getOrNull(4)?.startsWith("BARS_") == true
            val offsetIsV2 = parts.getOrNull(17) == OFFSET_SENTINEL_V2
            val hasSplitEq = parts.size >= 17
            val legacySharedEq = parsePoints(parts.getOrNull(12))
            TransitionPlan(
                preset = TransitionPreset.valueOf(parts[0]),
                volume = VolumeCurve.legacyValueOf(parts[1]) ?: return null,
                eq = EqSwapMode.valueOf(parts[2]),
                filter = FilterMode.legacyValueOf(parts[3]) ?: return null,
                effect = parts.getOrNull(4)
                    ?.takeIf { !isLegacyLine }
                    ?.let { runCatching { EffectTransitionMode.valueOf(it) }.getOrNull() }
                    ?: EffectTransitionMode.NONE,
                loop = parts.getOrNull(5)
                    ?.takeIf { !isLegacyLine }
                    ?.let { runCatching { LoopTransitionMode.valueOf(it) }.getOrNull() }
                    ?: LoopTransitionMode.NONE,
                tempoMatch = parts.getOrNull(6)
                    ?.takeIf { !isLegacyLine }
                    ?.let { runCatching { TempoMatchMode.valueOf(it) }.getOrNull() }
                    ?: TempoMatchMode.AUTO,
                bars = if (isLegacyLine) {
                    runCatching { TransitionDurationBars.valueOf(parts[4]) }.getOrNull()
                        ?: TransitionDurationBars.BARS_4
                } else {
                    parts.getOrNull(7)
                        ?.let { runCatching { TransitionDurationBars.valueOf(it) }.getOrNull() }
                        ?: TransitionDurationBars.BARS_4
                },
                offsetMs = run {
                    val rawOffset = if (isLegacyLine) {
                        parts.getOrNull(5)?.toLongOrNull()
                    } else {
                        parts.getOrNull(8)?.toLongOrNull()
                    }
                    when {
                        offsetIsV2 -> rawOffset ?: -1L
                        rawOffset == null || rawOffset <= 0L -> -1L
                        else -> rawOffset
                    }
                },
                zoneStartMs = parts.getOrNull(9)?.toLongOrNull() ?: -1L,
                customVolumeOut = parsePoints(parts.getOrNull(10)),
                customVolumeIn = parsePoints(parts.getOrNull(11)),
                customEqOut = if (hasSplitEq) parsePoints(parts.getOrNull(12)) else legacySharedEq,
                customEqIn = if (hasSplitEq) {
                    parsePoints(parts.getOrNull(13))
                } else {
                    legacySharedEq.map { CurvePoint(it.x, 1f - it.y) }
                },
                customFilterOut = parsePoints(parts.getOrNull(if (hasSplitEq) 14 else 13)),
                customFilterIn = parsePoints(parts.getOrNull(if (hasSplitEq) 15 else 14)),
                customEffect = parsePoints(parts.getOrNull(if (hasSplitEq) 16 else 15)),
                outBpmOverride = parts.getOrNull(18)?.toFloatOrNull()?.takeIf { it in 40f..240f } ?: 0f,
                inBpmOverride = parts.getOrNull(19)?.toFloatOrNull()?.takeIf { it in 40f..240f } ?: 0f,
            )
        }.getOrNull()
    }
}

object TransitionStore {

    private const val PREFS_NAME = "mix_transition_plans"
    private const val KEY_PREFIX = "plan_"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun key(playlistKey: String?, fromId: Long, toId: Long): String =
        "$KEY_PREFIX${playlistKey ?: "global"}_${fromId}_$toId"

    fun load(context: Context, playlistKey: String?, fromId: Long, toId: Long): TransitionPlan? {
        val raw = prefs(context).getString(key(playlistKey, fromId, toId), null) ?: return null
        return TransitionPlan.deserialize(raw)
    }

    fun isPlaylistContext(playlistKey: String?): Boolean {
        val raw = playlistKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val stripped = raw.removePrefix("playlist_detail:")
        val blockedPrefixes = listOf(
            "station",
            "yt_radio:",
            "spotify_radio:",
            "tidal_radio:",
            "deezer_radio:",
            "qobuz_radio:",
            "my_wave",
            "history",
            "search",
            "artist:",
            "album:",
        )
        if (blockedPrefixes.any { stripped.startsWith(it) }) return false
        if (stripped == "likes" || stripped == "downloads" || stripped == "global") return false
        return true
    }

    fun loadAny(context: Context, playlistKey: String?, fromId: Long, toId: Long): TransitionPlan? {
        if (!isPlaylistContext(playlistKey)) return null
        mixModeCandidateKeys(playlistKey).forEach { candidate ->
            val plan = load(context, candidate, fromId, toId)
            if (plan != null) return plan
        }
        return null
    }

    fun save(context: Context, playlistKey: String?, fromId: Long, toId: Long, plan: TransitionPlan) {
        if (!isPlaylistContext(playlistKey)) return
        prefs(context).edit()
            .putString(key(playlistKey, fromId, toId), plan.serialize())
            .apply()
    }

    fun saveAll(context: Context, playlistKey: String?, numericPlaylistId: Long, fromId: Long, toId: Long, plan: TransitionPlan) {
        if (!isPlaylistContext(playlistKey) && numericPlaylistId <= 0L) return
        val p = prefs(context).edit()
        mixModeCandidateKeys(playlistKey, numericPlaylistId).forEach { candidate ->
            p.putString(key(candidate, fromId, toId), plan.serialize())
        }
        p.remove(key("global", fromId, toId))
        p.apply()
    }

    fun clear(context: Context, playlistKey: String?) {
        val p = prefs(context)
        val exactPrefixes = if (playlistKey.isNullOrBlank()) {
            listOf("${KEY_PREFIX}global_")
        } else {
            mixModeCandidateKeys(playlistKey).map { "$KEY_PREFIX${it}_" }.distinct()
        }
        val keys = p.all.keys.filter { k -> exactPrefixes.any { k.startsWith(it) } }
        if (keys.isEmpty()) return
        p.edit().apply { keys.forEach { remove(it) } }.apply()
    }


    private const val MIX_MODE_PREFIX = "mix_mode_"

    private fun mixModeCandidateKeys(playlistKey: String?, numericPlaylistId: Long = 0L): List<String> {
        val raw = playlistKey?.takeIf { it.isNotBlank() } ?: return buildList {
            if (numericPlaylistId > 0L) {
                add("playlist_detail:$numericPlaylistId")
                add(numericPlaylistId.toString())
            }
        }
        return buildList {
            add(raw)
            var stripped = raw
            if (stripped.startsWith("playlist_detail:")) {
                stripped = stripped.removePrefix("playlist_detail:")
            }
            var peeled = false
            for (prefix in listOf("playlist:", "local_playlist:", "system_playlist:", "downloaded_section:")) {
                if (stripped.startsWith(prefix)) {
                    val id = stripped.removePrefix(prefix).takeIf { it.isNotBlank() } ?: continue
                    peeled = true
                    add(id)
                    add("playlist_detail:$id")
                }
            }
            if (!peeled && stripped != raw && stripped.isNotBlank()) {
                add(stripped)
            }
            if (numericPlaylistId > 0L) {
                add("playlist_detail:$numericPlaylistId")
                add(numericPlaylistId.toString())
            }
            if (!raw.startsWith("playlist_detail:")) {
                add("playlist_detail:$raw")
            }
        }.distinct()
    }

    fun setMixModeEnabledAll(
        context: Context,
        playlistKey: String?,
        numericPlaylistId: Long,
        enabled: Boolean,
    ) {
        val p = prefs(context).edit()
        mixModeCandidateKeys(playlistKey, numericPlaylistId).forEach { candidate ->
            p.putBoolean(MIX_MODE_PREFIX + candidate, enabled)
        }
        p.apply()
    }

    fun isMixModeEnabledAny(context: Context, playlistKey: String?): Boolean? {
        if (playlistKey.isNullOrBlank()) return null
        mixModeCandidateKeys(playlistKey).forEach { candidate ->
            val key = MIX_MODE_PREFIX + candidate
            val p = prefs(context)
            if (p.contains(key)) return p.getBoolean(key, false)
        }
        return null
    }

}
