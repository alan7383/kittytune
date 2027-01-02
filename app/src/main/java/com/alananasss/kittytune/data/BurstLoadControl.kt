package com.alananasss.kittytune.data

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/**
 * Fetches songs in bursts. By default the player keeps exactly fifty seconds ahead, so it fetched a little every few
 * seconds from one end of a song to the other, and a phone's radio stays awake for seconds after each answer. Here it
 * fetches up to five minutes at once, then nothing until fifty seconds are left. A song just started gets one minute
 * only, as it may well be skipped. The size limit stays the player's own, thirteen megabytes of sound.
 */
@OptIn(UnstableApi::class)
internal class BurstLoadControl : DefaultLoadControl(
    DefaultAllocator(true, 64 * 1024),
    DEFAULT_MIN_BUFFER_MS, DEFAULT_MIN_BUFFER_MS,
    BURST_MS, BURST_MS,
    DEFAULT_BUFFER_FOR_PLAYBACK_MS, DEFAULT_BUFFER_FOR_PLAYBACK_MS,
    DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS, DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
    DEFAULT_TARGET_BUFFER_BYTES,
    DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS, DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS,
    DEFAULT_BACK_BUFFER_DURATION_MS, DEFAULT_RETAIN_BACK_BUFFER_FROM_KEYFRAME,
) {
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        !justStarted(parameters.playbackPositionUs, parameters.bufferedDurationUs) && super.shouldContinueLoading(parameters)

    companion object {
        private const val BURST_MS = 5 * 60_000
        private const val HEARD_US = 30_000_000L
        private const val FIRST_US = 60_000_000L

        internal fun justStarted(positionUs: Long, bufferedUs: Long) = positionUs < HEARD_US && bufferedUs >= FIRST_US
    }
}
