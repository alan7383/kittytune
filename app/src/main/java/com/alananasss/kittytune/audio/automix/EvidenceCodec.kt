package com.alananasss.kittytune.audio.automix

import kotlin.math.roundToInt

object EvidenceCodec {

    private const val SEGMENT_SEP = ";"
    private const val FIELD_SEP = ":"
    private const val VALUE_SEP = ","

    fun encodeCurve(segments: List<Pair<Long, FloatArray>>): String =
        segments.joinToString(SEGMENT_SEP) { (startMs, values) ->
            "$startMs$FIELD_SEP" + values.joinToString(VALUE_SEP) { v -> compact3(v) }
        }

    fun decodeVocalCurve(blob: String?): List<VocalActivityAnalyzer.VocalSegment> =
        decodeCurvePairs(blob).map { VocalActivityAnalyzer.VocalSegment(it.first, it.second) }

    fun decodeBassCurve(blob: String?): List<BassSwapAnalyzer.BassSegment> =
        decodeCurvePairs(blob).map { BassSwapAnalyzer.BassSegment(it.first, it.second) }

    private fun decodeCurvePairs(blob: String?): List<Pair<Long, FloatArray>> {
        if (blob.isNullOrBlank()) return emptyList()
        val out = ArrayList<Pair<Long, FloatArray>>()
        for (segment in blob.split(SEGMENT_SEP)) {
            if (segment.isBlank()) continue
            val parts = segment.split(FIELD_SEP)
            val startMs = parts.getOrNull(0)?.toLongOrNull() ?: continue
            val values = parts.getOrNull(1)?.split(VALUE_SEP)
                ?.mapNotNull { it.toFloatOrNull() }
                ?: continue
            if (values.isEmpty()) continue
            out.add(startMs to values.toFloatArray())
        }
        return out
    }

    fun encodeChroma(segments: List<BassSwapAnalyzer.ChromaSegment>): String =
        segments.joinToString(SEGMENT_SEP) { segment ->
            "${segment.startMs}$FIELD_SEP${segment.endMs}$FIELD_SEP${compact3(segment.weight)}$FIELD_SEP" +
                segment.profile.joinToString(VALUE_SEP) { compact3(it) }
        }

    fun decodeChroma(blob: String?): List<BassSwapAnalyzer.ChromaSegment> {
        if (blob.isNullOrBlank()) return emptyList()
        val out = ArrayList<BassSwapAnalyzer.ChromaSegment>()
        for (segment in blob.split(SEGMENT_SEP)) {
            if (segment.isBlank()) continue
            val parts = segment.split(FIELD_SEP)
            val startMs = parts.getOrNull(0)?.toLongOrNull() ?: continue
            val endMs = parts.getOrNull(1)?.toLongOrNull() ?: continue
            val weight = parts.getOrNull(2)?.toFloatOrNull() ?: continue
            val profile = parts.getOrNull(3)?.split(VALUE_SEP)
                ?.mapNotNull { it.toFloatOrNull() } ?: continue
            if (profile.size != 12) continue
            out.add(BassSwapAnalyzer.ChromaSegment(startMs, endMs, profile.toFloatArray(), weight))
        }
        return out
    }

    fun encodeKick(profile: KickLockAnalyzer.KickProfile): String =
        profile.centred.joinToString(VALUE_SEP) { v -> compact4(v) }

    fun decodeKick(blob: String?): KickLockAnalyzer.KickProfile? {
        if (blob.isNullOrBlank()) return null
        val values = blob.split(VALUE_SEP).mapNotNull { it.toDoubleOrNull() }
        if (values.size != KickLockAnalyzer.BINS) return null
        return KickLockAnalyzer.KickProfile(values.toDoubleArray())
    }

    fun encodeSections(sections: List<OnnxSectionTracker.Section>): String =
        sections.joinToString(SEGMENT_SEP) { s ->
            "${s.startMs}$FIELD_SEP${s.endMs}$FIELD_SEP${s.label.ordinal}$FIELD_SEP${compact3(s.confidence)}$FIELD_SEP${compact3(s.boundaryActivation)}"
        }

    fun decodeSections(blob: String?): List<OnnxSectionTracker.Section> {
        if (blob.isNullOrBlank()) return emptyList()
        val labels = OnnxSectionTracker.Label.entries
        val out = ArrayList<OnnxSectionTracker.Section>()
        for (item in blob.split(SEGMENT_SEP)) {
            if (item.isBlank()) continue
            val parts = item.split(FIELD_SEP)
            val startMs = parts.getOrNull(0)?.toLongOrNull() ?: continue
            val endMs = parts.getOrNull(1)?.toLongOrNull() ?: continue
            val labelIdx = parts.getOrNull(2)?.toIntOrNull() ?: continue
            if (labelIdx !in labels.indices) continue
            val conf = parts.getOrNull(3)?.toFloatOrNull() ?: 0f
            val act = parts.getOrNull(4)?.toFloatOrNull() ?: -1f
            out.add(
                OnnxSectionTracker.Section(
                    startMs = startMs,
                    endMs = endMs,
                    label = labels[labelIdx],
                    confidence = conf,
                    boundaryActivation = act,
                ),
            )
        }
        return out
    }

    fun encodeEnergy(segments: List<BeatAnalyzer.EnergySegment>): String =
        encodeCurve(segments.map { it.startMs to it.values })

    fun decodeEnergy(blob: String?): List<BeatAnalyzer.EnergySegment> =
        decodeCurvePairs(blob).map { BeatAnalyzer.EnergySegment(it.first, it.second) }

    fun encodeSilence(spans: List<LongRange>): String =
        spans.joinToString(SEGMENT_SEP) { "${it.first}$FIELD_SEP${it.last}" }

    fun decodeSilence(blob: String?): List<LongRange> {
        if (blob.isNullOrBlank()) return emptyList()
        val out = ArrayList<LongRange>()
        for (item in blob.split(SEGMENT_SEP)) {
            if (item.isBlank()) continue
            val parts = item.split(FIELD_SEP)
            val a = parts.getOrNull(0)?.toLongOrNull() ?: continue
            val b = parts.getOrNull(1)?.toLongOrNull() ?: continue
            if (b >= a) out.add(a..b)
        }
        return out
    }

    private fun compact3(value: Float): String = ((value * 1000f).roundToInt() / 1000f).toString()

    private fun compact4(value: Double): String =
        ((value * 10000.0).roundToInt() / 10000.0).toString()
}
