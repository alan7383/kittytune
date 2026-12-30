package com.alananasss.kittytune.audio.automix

data class AutomixPlan(
    val currentId: String,
    val nextId: String,
    val triggerTimeMs: Long,
    val incomingStartMs: Long,
    val tempoRatio: Float = 1f,
    val pitchRatio: Float = 1f,
    val overlapMs: Long,
    val transitionStyle: MixTransitionPresets.MixTransitionStyle =
        MixTransitionPresets.DEFAULT_STYLE,
    val tempoSyncEnabled: Boolean = false,
    val exactCurves: TransitionPlan? = null,
    val loopBeats: Int = 0,
    val totalBeats: Int = 0,
    val anchorIsHandPlaced: Boolean = false,
    val incomingStartIsHandPlaced: Boolean = false,
    val isHardCut: Boolean = false,
    val incomingDelayMs: Long = 0L,
    val kickPhaseTargetMs: Float = 0f,
    val bassSwapFraction: Float? = null,
    val outAnchorMs: Long = 0L,
    val outPeriodMs: Double = 0.0,
    val outBpm: Float? = null,
    val aiReason: String? = null,
    val vocalYield: Float = 1f,
    val keyClash: Boolean = false,
)

data class AutomixDebugInfo(
    val status: String,
    val outBpm: Float? = null,
    val outConfidence: Float? = null,
    val outMixOutMs: Long? = null,
    val inBpm: Float? = null,
    val inConfidence: Float? = null,
    val inMixInMs: Long? = null,
    val triggerTimeMs: Long? = null,
    val incomingStartMs: Long? = null,
    val tempoRatio: Float? = null,
    val pitchRatio: Float? = null,
    val overlapMs: Long? = null,
    val gates: String? = null,
    val refusalCode: String? = null,
    val refusalDetail: String? = null,
    val transitionClass: String? = null,
    val kickLockMs: Float? = null,
    val bassSwapPct: Int? = null,
    val engineTag: String? = null,
    val aiStatus: String? = null,
)

data class AutomixPlanResult(
    val plan: AutomixPlan?,
    val pairAnalyzed: Boolean,
)

enum class BeatAnalysisPriority {
    IMMEDIATE,
    LOOKAHEAD
}
