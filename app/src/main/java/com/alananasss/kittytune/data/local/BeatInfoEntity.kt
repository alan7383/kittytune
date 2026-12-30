package com.alananasss.kittytune.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "beat_info")
data class BeatInfoEntity(
    @PrimaryKey val songId: String,
    val bpm: Float,
    val firstBeatOffsetMs: Long,
    val confidence: Float,
    val analyzedAt: Long = System.currentTimeMillis(),
    val mixInPointMs: Long? = null,
    val mixOutPointMs: Long? = null,
    val keyPitchClass: Int? = null,
    val keyIsMinor: Boolean? = null,
    val downbeatOffsetMs: Long = 0L,
    val phraseOffsetMs: Long = 0L,
    val downbeatConfidence: Float = 0f,
    val phraseConfidence: Float = 0f,
    val energy: Float? = null,
    val analysisVersion: Int = 0,
    val tailFirstBeatOffsetMs: Long? = null,
    val tailDownbeatOffsetMs: Long? = null,
    val tailPhraseOffsetMs: Long? = null,
    val vocalCurve: String? = null,
    val bassCurve: String? = null,
    val chromaProfile: String? = null,
    val kickProfile: String? = null,
    val evidenceVersion: Int = 0,
) {
    val isCurrentAnalysis: Boolean get() = analysisVersion >= CURRENT_ANALYSIS_VERSION

    val hasCurrentEvidence: Boolean get() = evidenceVersion >= CURRENT_EVIDENCE_VERSION

    val hasOnnxEvidence: Boolean get() = evidenceVersion >= ONNX_EVIDENCE_VERSION

    companion object {
        const val CURRENT_ANALYSIS_VERSION = 12
        const val CURRENT_EVIDENCE_VERSION = 1
        const val ONNX_EVIDENCE_VERSION = 3
    }
}

enum class GridTrust(val quantizeBeats: Int) {
    PHRASE(16),

    BAR(4),

    BEAT(1),
}

const val MIN_DOWNBEAT_CONFIDENCE = 0.30f

const val MIN_PHRASE_CONFIDENCE = 0.25f

val BeatInfoEntity.gridTrust: GridTrust
    get() = when {
        downbeatConfidence <= 0f && phraseConfidence <= 0f && phraseOffsetMs > 0L -> GridTrust.PHRASE
        downbeatConfidence < MIN_DOWNBEAT_CONFIDENCE -> GridTrust.BEAT
        phraseConfidence < MIN_PHRASE_CONFIDENCE -> GridTrust.BAR
        else -> GridTrust.PHRASE
    }

val BeatInfoEntity.trustedAnchorMs: Long
    get() = when (gridTrust) {
        GridTrust.PHRASE -> if (phraseOffsetMs > 0L || downbeatConfidence > 0f) phraseOffsetMs else firstBeatOffsetMs
        GridTrust.BAR -> if (downbeatOffsetMs > 0L || downbeatConfidence > 0f) downbeatOffsetMs else firstBeatOffsetMs
        GridTrust.BEAT -> firstBeatOffsetMs
    }

val BeatInfoEntity.phraseAnchorMs: Long
    get() = if (phraseOffsetMs > 0L || downbeatConfidence > 0f) phraseOffsetMs else firstBeatOffsetMs

val BeatInfoEntity.downbeatAnchorMs: Long
    get() = if (downbeatOffsetMs > 0L || downbeatConfidence > 0f) downbeatOffsetMs else firstBeatOffsetMs

fun BeatInfoEntity.trustedAnchorNear(atMs: Long, trackDurationMs: Long): Long {
    val tailBeat = tailFirstBeatOffsetMs ?: return trustedAnchorMs
    if (trackDurationMs <= 0L || atMs < trackDurationMs / 2L) return trustedAnchorMs
    return when (gridTrust) {
        GridTrust.PHRASE -> tailPhraseOffsetMs?.takeIf { it > 0L }
            ?: tailDownbeatOffsetMs?.takeIf { it > 0L } ?: tailBeat
        GridTrust.BAR -> tailDownbeatOffsetMs?.takeIf { it > 0L } ?: tailBeat
        GridTrust.BEAT -> tailBeat
    }
}

fun BeatInfoEntity.downbeatAnchorNear(atMs: Long, trackDurationMs: Long): Long {
    val tailBeat = tailFirstBeatOffsetMs ?: return downbeatAnchorMs
    if (trackDurationMs <= 0L || atMs < trackDurationMs / 2L) return downbeatAnchorMs
    return tailDownbeatOffsetMs?.takeIf { it > 0L } ?: tailBeat
}
