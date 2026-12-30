package com.alananasss.kittytune.audio.automix

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.BatteryManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AutomixEngineConfig {

    private const val PRO_PREFS_NAME = "kittytune_automix_pro"

    private const val KEY_AI_AUTOPILOT = "automix_ai_autopilot_enabled"
    private const val KEY_STRETCHER_ENGINE = "automix_stretcher_engine"
    private const val KEY_BEAT_MODEL = "automix_beat_model"
    private const val KEY_AI_PLANNER = "automix_ai_planner_enabled"
    private const val KEY_AI_KEY = "automix_ai_key_enabled"
    private const val KEY_AI_VIBE = "automix_ai_vibe_enabled"
    private const val KEY_AI_STEMS = "automix_ai_stems_enabled"
    private const val KEY_AI_BATTERY_SAVER = "automix_ai_battery_saver"
    private const val KEY_MIX_CHARACTER = "automix_mix_character"
    private const val KEY_CREATIVE_FX = "automix_creative_fx"
    private const val KEY_VOCAL_GUARD = "automix_vocal_guard"
    private const val KEY_TEMPO_LIMIT_PCT = "automix_tempo_limit_pct"
    private const val KEY_DROP_ENTRY = "automix_drop_entry"
    private const val KEY_VIBE_WEIGHT_PCT = "automix_vibe_weight_pct"
    private const val KEY_OVERLAP_BIAS = "automix_overlap_bias"
    private const val KEY_OCTAVE_BPM = "automix_octave_bpm"
    private const val KEY_SEAM_PRERENDER = "automix_seam_prerender_enabled"
    private const val KEY_STEM_MIX = "automix_stem_mix_enabled"
    private const val KEY_HARMONIC_PITCH_SHIFT = "automix_harmonic_pitch_shift_enabled"
    private const val KEY_CHORUS_DROP_MODE = "automix_chorus_drop_mode_enabled"
    private const val KEY_TEMPO_RAMP = "automix_tempo_ramp_enabled"

    const val MODE_KOTLIN_SONIC = PlayerPreferences.AUTOMIX_ENGINE_KOTLIN
    const val MODE_CPP_SIGNALSMITH = PlayerPreferences.AUTOMIX_ENGINE_CPP_STRETCH
    const val MODE_AI_ONNX = PlayerPreferences.AUTOMIX_ENGINE_AI_ONNX

    const val STRETCHER_SONIC = 0
    const val STRETCHER_SIGNALSMITH = 1

    const val BEAT_MODEL_FINAL = 0
    const val BEAT_MODEL_SMALL = 1
    const val DEFAULT_BEAT_MODEL = BEAT_MODEL_SMALL
    private const val FINAL0_MIN_TOTAL_RAM_BYTES = 5_500_000_000L

    const val CHARACTER_SMOOTH = 0
    const val CHARACTER_BALANCED = 1
    const val CHARACTER_CLUB_DJ = 2

    const val VOCAL_GUARD_RELAXED = 0
    const val VOCAL_GUARD_STANDARD = 1
    const val VOCAL_GUARD_STRICT = 2

    const val OVERLAP_BIAS_SHORTER = 0
    const val OVERLAP_BIAS_AUTO = 1
    const val OVERLAP_BIAS_LONGER = 2

    @Volatile private var appContext: Context? = null
    @Volatile private var proPrefs: SharedPreferences? = null
    @Volatile private var initialized: Boolean = false
    @Volatile private var mode: Int = MODE_AI_ONNX

    @Volatile private var aiAutopilotEnabled: Boolean = true
    @Volatile private var stretcherEngine: Int = STRETCHER_SONIC
    @Volatile private var beatModel: Int = DEFAULT_BEAT_MODEL

    @Volatile private var aiPlannerEnabled: Boolean = true
    @Volatile private var aiKeyEnabled: Boolean = true
    @Volatile private var aiVibeEnabled: Boolean = true
    @Volatile private var aiStemsEnabled: Boolean = false
    @Volatile private var aiBatterySaverEnabled: Boolean = true

    @Volatile private var mixCharacter: Int = CHARACTER_BALANCED
    @Volatile private var creativeFxEnabled: Boolean = true
    @Volatile private var vocalGuardLevel: Int = VOCAL_GUARD_STANDARD
    @Volatile private var tempoLimitPercent: Int = 0
    @Volatile private var dropEntryEnabled: Boolean = true
    @Volatile private var vibeWeightPercent: Int = 100
    @Volatile private var overlapBias: Int = OVERLAP_BIAS_AUTO
    @Volatile private var allowOctaveBpmMatch: Boolean = true
    @Volatile private var seamPrerenderEnabled: Boolean = true
    @Volatile private var stemMixEnabled: Boolean = true
    @Volatile private var harmonicPitchShiftEnabled: Boolean = true
    @Volatile private var chorusDropModeEnabled: Boolean = false
    @Volatile private var tempoRampEnabled: Boolean = true

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (initialized) return
        val basePrefs = runCatching { PlayerPreferences(app) }.getOrNull()
        mode = basePrefs?.getAutomixEngineMode() ?: MODE_AI_ONNX
        val p = runCatching { app.getSharedPreferences(PRO_PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
        proPrefs = p
        if (p != null) {
            aiAutopilotEnabled = p.getBoolean(KEY_AI_AUTOPILOT, true)
            stretcherEngine = p.getInt(KEY_STRETCHER_ENGINE, STRETCHER_SONIC)
                .coerceIn(STRETCHER_SONIC, STRETCHER_SIGNALSMITH)
            val recommendedBeat = if (isLowMemoryForFinal0(app)) BEAT_MODEL_SMALL else DEFAULT_BEAT_MODEL
            beatModel = p.getInt(KEY_BEAT_MODEL, recommendedBeat)
                .coerceIn(BEAT_MODEL_FINAL, BEAT_MODEL_SMALL)
            aiPlannerEnabled = p.getBoolean(KEY_AI_PLANNER, true)
            aiKeyEnabled = p.getBoolean(KEY_AI_KEY, true)
            aiVibeEnabled = p.getBoolean(KEY_AI_VIBE, true)
            aiStemsEnabled = p.getBoolean(KEY_AI_STEMS, false)
            aiBatterySaverEnabled = p.getBoolean(KEY_AI_BATTERY_SAVER, true)
            mixCharacter = p.getInt(KEY_MIX_CHARACTER, CHARACTER_BALANCED)
                .coerceIn(CHARACTER_SMOOTH, CHARACTER_CLUB_DJ)
            creativeFxEnabled = p.getBoolean(KEY_CREATIVE_FX, true)
            vocalGuardLevel = p.getInt(KEY_VOCAL_GUARD, VOCAL_GUARD_STANDARD)
                .coerceIn(VOCAL_GUARD_RELAXED, VOCAL_GUARD_STRICT)
            val savedLimit = p.getInt(KEY_TEMPO_LIMIT_PCT, 0)
            tempoLimitPercent = if (savedLimit <= 0) 0 else savedLimit.coerceIn(4, 16)
            dropEntryEnabled = p.getBoolean(KEY_DROP_ENTRY, true)
            vibeWeightPercent = p.getInt(KEY_VIBE_WEIGHT_PCT, 100).coerceIn(0, 100)
            overlapBias = p.getInt(KEY_OVERLAP_BIAS, OVERLAP_BIAS_AUTO)
                .coerceIn(OVERLAP_BIAS_SHORTER, OVERLAP_BIAS_LONGER)
            allowOctaveBpmMatch = p.getBoolean(KEY_OCTAVE_BPM, true)
            seamPrerenderEnabled = p.getBoolean(KEY_SEAM_PRERENDER, true)
            stemMixEnabled = p.getBoolean(KEY_STEM_MIX, true)
            harmonicPitchShiftEnabled = p.getBoolean(KEY_HARMONIC_PITCH_SHIFT, true)
            chorusDropModeEnabled = p.getBoolean(KEY_CHORUS_DROP_MODE, false)
            tempoRampEnabled = p.getBoolean(KEY_TEMPO_RAMP, true)
        }
        initialized = true
    }

    private fun editPro(block: SharedPreferences.Editor.() -> Unit) {
        val p = proPrefs ?: appContext?.let {
            runCatching { it.getSharedPreferences(PRO_PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
        }?.also { proPrefs = it } ?: return
        p.edit().apply(block).apply()
    }

    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun getMode(): Int = mode
    fun setMode(newMode: Int) { mode = newMode.coerceIn(MODE_KOTLIN_SONIC, MODE_AI_ONNX) }

    fun isAutopilotEnabled(): Boolean = aiAutopilotEnabled
    fun setAutopilotEnabled(enabled: Boolean) {
        aiAutopilotEnabled = enabled
        editPro { putBoolean(KEY_AI_AUTOPILOT, enabled) }
    }

    fun getStoredStretcherEngine(): Int = stretcherEngine
    fun setStretcherEngine(engine: Int) {
        val clamped = engine.coerceIn(STRETCHER_SONIC, STRETCHER_SIGNALSMITH)
        stretcherEngine = clamped
        editPro { putInt(KEY_STRETCHER_ENGINE, clamped) }
    }

    private fun isLowMemoryForFinal0(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (am.isLowRamDevice) return true
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        mi.totalMem in 1L until FINAL0_MIN_TOTAL_RAM_BYTES
    }.getOrDefault(false)

    fun getBeatModel(): Int = beatModel
    fun setBeatModel(model: Int) {
        val clamped = model.coerceIn(BEAT_MODEL_FINAL, BEAT_MODEL_SMALL)
        if (clamped == BEAT_MODEL_FINAL) {
            OnnxBeatTracker.clearFinal0Demotion()
        }
        if (beatModel != clamped) {
            beatModel = clamped
            editPro { putInt(KEY_BEAT_MODEL, clamped) }
            AutomixManager.onBeatModelChanged()
            releaseScope.launch { OnnxBeatTracker.release() }
        }
    }

    fun isSeamPrerenderEnabled(): Boolean = seamPrerenderEnabled && AutomixNative.available
    fun setSeamPrerenderEnabled(enabled: Boolean) {
        seamPrerenderEnabled = enabled
        editPro { putBoolean(KEY_SEAM_PRERENDER, enabled) }
    }

    fun isStemMixEnabled(): Boolean = stemMixEnabled
    fun isStemMixReady(): Boolean = stemMixEnabled && AutomixModels.isStemsReady
    fun setStemMixEnabled(enabled: Boolean) {
        stemMixEnabled = enabled
        editPro { putBoolean(KEY_STEM_MIX, enabled) }
    }

    fun isHarmonicPitchShiftEnabled(): Boolean = harmonicPitchShiftEnabled
    fun setHarmonicPitchShiftEnabled(enabled: Boolean) {
        harmonicPitchShiftEnabled = enabled
        editPro { putBoolean(KEY_HARMONIC_PITCH_SHIFT, enabled) }
    }

    fun isChorusDropModeEnabled(): Boolean = chorusDropModeEnabled
    fun setChorusDropModeEnabled(enabled: Boolean) {
        chorusDropModeEnabled = enabled
        editPro { putBoolean(KEY_CHORUS_DROP_MODE, enabled) }
    }

    fun isTempoRampEnabled(): Boolean = tempoRampEnabled
    fun setTempoRampEnabled(enabled: Boolean) {
        tempoRampEnabled = enabled
        editPro { putBoolean(KEY_TEMPO_RAMP, enabled) }
    }

    fun isAiPlannerEnabled(): Boolean = aiPlannerEnabled
    fun setAiPlannerEnabled(enabled: Boolean) {
        aiPlannerEnabled = enabled
        editPro { putBoolean(KEY_AI_PLANNER, enabled) }
    }

    fun isAiKeyEnabled(): Boolean = aiKeyEnabled
    fun setAiKeyEnabled(enabled: Boolean) {
        aiKeyEnabled = enabled
        editPro { putBoolean(KEY_AI_KEY, enabled) }
    }

    fun isAiVibeEnabled(): Boolean = aiVibeEnabled
    fun setAiVibeEnabled(enabled: Boolean) {
        aiVibeEnabled = enabled
        editPro { putBoolean(KEY_AI_VIBE, enabled) }
    }

    fun isAiStemsEnabled(): Boolean = aiStemsEnabled
    fun setAiStemsEnabled(enabled: Boolean) {
        aiStemsEnabled = enabled
        editPro { putBoolean(KEY_AI_STEMS, enabled) }
    }

    fun isAiBatterySaverEnabled(): Boolean = aiBatterySaverEnabled
    fun setAiBatterySaverEnabled(enabled: Boolean) {
        aiBatterySaverEnabled = enabled
        editPro { putBoolean(KEY_AI_BATTERY_SAVER, enabled) }
    }

    fun getStoredMixCharacter(): Int = mixCharacter
    fun getMixCharacter(): Int = if (aiAutopilotEnabled) CHARACTER_BALANCED else mixCharacter
    fun setMixCharacter(value: Int) {
        val clamped = value.coerceIn(CHARACTER_SMOOTH, CHARACTER_CLUB_DJ)
        mixCharacter = clamped
        editPro { putInt(KEY_MIX_CHARACTER, clamped) }
    }

    fun isStoredCreativeFxEnabled(): Boolean = creativeFxEnabled
    fun isCreativeFxEnabled(): Boolean = if (aiAutopilotEnabled) true else creativeFxEnabled
    fun setCreativeFxEnabled(enabled: Boolean) {
        creativeFxEnabled = enabled
        editPro { putBoolean(KEY_CREATIVE_FX, enabled) }
    }

    fun getStoredVocalGuardLevel(): Int = vocalGuardLevel
    fun getVocalGuardLevel(): Int = if (aiAutopilotEnabled) VOCAL_GUARD_STANDARD else vocalGuardLevel
    fun setVocalGuardLevel(value: Int) {
        val clamped = value.coerceIn(VOCAL_GUARD_RELAXED, VOCAL_GUARD_STRICT)
        vocalGuardLevel = clamped
        editPro { putInt(KEY_VOCAL_GUARD, clamped) }
    }

    fun getStoredTempoLimitPercent(): Int = tempoLimitPercent
    fun getTempoLimitPercent(): Int = if (aiAutopilotEnabled) 0 else tempoLimitPercent
    fun setTempoLimitPercent(value: Int) {
        val clamped = if (value <= 0) 0 else value.coerceIn(4, 16)
        tempoLimitPercent = clamped
        editPro { putInt(KEY_TEMPO_LIMIT_PCT, clamped) }
    }

    fun isStoredDropEntryEnabled(): Boolean = dropEntryEnabled
    fun isDropEntryEnabled(): Boolean = if (aiAutopilotEnabled) true else dropEntryEnabled
    fun setDropEntryEnabled(enabled: Boolean) {
        dropEntryEnabled = enabled
        editPro { putBoolean(KEY_DROP_ENTRY, enabled) }
    }

    fun getStoredVibeWeightPercent(): Int = vibeWeightPercent
    fun getVibeWeightPercent(): Int = if (aiAutopilotEnabled) 100 else vibeWeightPercent
    fun setVibeWeightPercent(value: Int) {
        val clamped = value.coerceIn(0, 100)
        vibeWeightPercent = clamped
        editPro { putInt(KEY_VIBE_WEIGHT_PCT, clamped) }
    }

    fun getStoredOverlapBias(): Int = overlapBias
    fun getOverlapBias(): Int = if (aiAutopilotEnabled) OVERLAP_BIAS_AUTO else overlapBias
    fun setOverlapBias(value: Int) {
        val clamped = value.coerceIn(OVERLAP_BIAS_SHORTER, OVERLAP_BIAS_LONGER)
        overlapBias = clamped
        editPro { putInt(KEY_OVERLAP_BIAS, clamped) }
    }

    fun isStoredOctaveBpmMatchAllowed(): Boolean = allowOctaveBpmMatch
    fun isOctaveBpmMatchAllowed(): Boolean = if (aiAutopilotEnabled) true else allowOctaveBpmMatch
    fun setOctaveBpmMatchAllowed(enabled: Boolean) {
        allowOctaveBpmMatch = enabled
        editPro { putBoolean(KEY_OCTAVE_BPM, enabled) }
    }

    fun effectiveMaxTempoStretch(): Float {
        val custom = getTempoLimitPercent()
        if (custom in 4..16) return custom / 100f
        return if (useSignalsmithStretch()) 0.12f else 0.08f
    }

    fun effectiveMaxBpmDiff(): Float {
        val custom = getTempoLimitPercent()
        if (custom in 4..16) return (custom * 1.25f).coerceAtLeast(8f)
        return if (useSignalsmithStretch()) 15f else 10f
    }

    fun isHeavyAiThrottledByBattery(): Boolean {
        val saverOn = if (aiAutopilotEnabled) true else aiBatterySaverEnabled
        if (!saverOn) return false
        val ctx = appContext ?: return false
        return runCatching {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return@runCatching false
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            pct in 1..20 && !bm.isCharging
        }.getOrDefault(false)
    }

    fun useSignalsmithStretch(): Boolean = when (mode) {
        MODE_CPP_SIGNALSMITH -> AutomixNative.available
        MODE_AI_ONNX -> (if (aiAutopilotEnabled) true else stretcherEngine == STRETCHER_SIGNALSMITH) && AutomixNative.available
        else -> false
    }

    fun useOnnxModels(): Boolean = mode >= MODE_AI_ONNX

    fun useAiPlanner(): Boolean = if (aiAutopilotEnabled) true else aiPlannerEnabled

    fun useOnnxKey(): Boolean =
        useOnnxModels() && (if (aiAutopilotEnabled) true else aiKeyEnabled) && AutomixModels.isKeyReady

    fun useOnnxVibe(): Boolean =
        useOnnxModels() && (if (aiAutopilotEnabled) true else aiVibeEnabled) &&
            !isHeavyAiThrottledByBattery() && AutomixModels.isStyleReady

    fun useOnnxStems(): Boolean =
        useOnnxModels() && (!aiAutopilotEnabled && aiStemsEnabled) &&
            !isHeavyAiThrottledByBattery() && AutomixModels.isStemsReady

    fun useOnnxSections(): Boolean =
        useOnnxModels() && AutomixModels.isSectionsReady

    fun fingerprint(): Int = java.util.Objects.hash(
        mode,
        aiAutopilotEnabled,
        stretcherEngine,
        beatModel,
        aiPlannerEnabled,
        aiKeyEnabled,
        aiVibeEnabled,
        aiStemsEnabled,
        aiBatterySaverEnabled,
        mixCharacter,
        creativeFxEnabled,
        vocalGuardLevel,
        tempoLimitPercent,
        dropEntryEnabled,
        vibeWeightPercent,
        overlapBias,
        allowOctaveBpmMatch,
        seamPrerenderEnabled,
        stemMixEnabled,
        harmonicPitchShiftEnabled,
        chorusDropModeEnabled,
        tempoRampEnabled,
    )

    fun modeTag(usedOnnx: Boolean = false): String = when (mode) {
        MODE_KOTLIN_SONIC -> "A:Kotlin/Sonic"
        MODE_CPP_SIGNALSMITH -> if (AutomixNative.available) "B:C++ Signalsmith" else "B:Sonic fallback"
        else -> {
            val stretcher = if (useSignalsmithStretch()) "Signalsmith" else "Sonic"
            when {
                usedOnnx -> "C:$stretcher+ONNX"
                AutomixModels.isReady -> "C:$stretcher+AI ready"
                else -> "C:$stretcher (DSP)"
            }
        }
    }
}
