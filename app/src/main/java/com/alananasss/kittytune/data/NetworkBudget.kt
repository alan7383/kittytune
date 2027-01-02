package com.alananasss.kittytune.data

/** Limits speculative network work, never the quality of the playing stream. */
internal enum class NetworkBudget(
    val beats: Int,
    val loudness: Int,
    val ai: Int,
    val waveforms: Int,
    val waveformAttempts: Int,
) {
    SAVER(0, 0, 0, 0, 1),
    METERED(1, 1, 0, 1, 1),
    STANDARD(3, 2, 1, 2, 2);

    companion object {
        fun select(saver: Boolean, metered: Boolean) = when {
            saver -> SAVER
            metered -> METERED
            else -> STANDARD
        }
    }
}
