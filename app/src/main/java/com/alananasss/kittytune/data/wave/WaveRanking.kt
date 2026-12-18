package com.alananasss.kittytune.data.wave

// WaveFeedback holds its monitor while reading. Reload on preference changes, including resets.
internal class ParsedPreference<T>(private val empty: T, private val parse: (String) -> T) {
    private var raw: String? = null
    private var value = empty

    fun read(text: String?): T {
        if (text != raw) {
            value = if (text == null) empty else runCatching { parse(text) }.getOrDefault(empty)
            raw = text
        }
        return value
    }
}

internal fun <T> rankWave(
    candidates: List<T>,
    penalty: Float,
    cutoff: Float? = null,
    score: (T) -> Float,
): Pair<List<T>, List<T>> {
    val ranked = ArrayList<Pair<T, Float>>(candidates.size)
    val dropped = mutableListOf<T>()
    for (track in candidates) {
        val points = score(track)
        if (cutoff != null && points <= cutoff) dropped.add(track)
        else ranked.add(track to (points - ranked.size * penalty))
    }
    ranked.sortByDescending { it.second }
    return ranked.map { it.first } to dropped
}
