package com.alananasss.kittytune.audio.automix

/** Whether two tracks can be brought to the same tempo, shared by the mix and its preview. */
object TempoMatch {
    // Calculates if tempo match should occur (within ±10 BPM) and the corresponding ratio.
    // Max pitch-preserving tempo stretch applied to the incoming deck (±8 %).
    const val MAX_TEMPO_STRETCH = 0.08f

    fun calculateSpotifyBpmMatch(outBpm: Float, inBpm: Float): Pair<Boolean, Float> {
        if (outBpm <= 0f || inBpm <= 0f) return false to 1f
        val candidates = listOf(inBpm, inBpm * 2f, inBpm * 0.5f)
        val bestCandidate = candidates.minByOrNull { kotlin.math.abs(outBpm - it) } ?: inBpm
        val diff = kotlin.math.abs(outBpm - bestCandidate)
        if (diff <= 10f) {
            val ratio = outBpm / bestCandidate
            // Sonic's pitch-preserving stretch turns audibly grainy (smeared kicks, metallic
            // ring) beyond ~8 %: 10 BPM at 70-80 BPM is already a 12-14 % stretch. The
            // ±10 BPM rule alone is not enough - the resulting ratio has to stay in range
            // too, otherwise the pair falls back to un-synced tempos + a style that does
            // not need beat-matching (Rise / Dissolve).
            if (ratio in (1f - MAX_TEMPO_STRETCH)..(1f + MAX_TEMPO_STRETCH)) {
                return true to ratio
            }
        }
        return false to 1f
    }
}
