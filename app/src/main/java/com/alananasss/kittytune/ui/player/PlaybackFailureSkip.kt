package com.alananasss.kittytune.ui.player

/** Where the queue goes when a song cannot be played. */
internal object PlaybackFailureSkip {
    /** Songs passed over in a row before playback stops: past that, the songs are not the problem. */
    const val MAX_IN_A_ROW = 5

    /**
     * The next queue position worth playing after [current] failed, or null to stop there.
     *
     * Repeat-one stops: its only song is the one that failed. Only repeat-all goes back to the start, and never
     * as far as [current] itself. [canPlay] leaves out blocked songs, and offline the ones not downloaded.
     */
    inline fun next(
        queueSize: Int,
        current: Int,
        repeatMode: RepeatMode,
        failuresInARow: Int,
        canPlay: (Int) -> Boolean,
    ): Int? {
        if (repeatMode == RepeatMode.ONE || failuresInARow >= MAX_IN_A_ROW || current !in 0 until queueSize) return null
        for (step in 1 until queueSize) {
            val index = current + step
            if (index >= queueSize && repeatMode != RepeatMode.ALL) return null
            if (canPlay(index % queueSize)) return index % queueSize
        }
        return null
    }
}
