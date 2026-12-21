package com.alananasss.kittytune.wear.common

// 48 bits of elapsed microseconds cover more than eight years of device uptime.
private const val ELAPSED_BITS = 48

/** Comparable only between frames from the same phone; zero means unavailable. */
fun wearFrameOrder(bootCount: Int, elapsedUs: Long): Long {
    if (bootCount !in 0..Short.MAX_VALUE.toInt() || elapsedUs !in 1 until (1L shl ELAPSED_BITS)) return 0L
    return (bootCount.toLong() shl ELAPSED_BITS) or elapsedUs
}

fun WearPlaybackState.isAtLeastAsRecentAs(previous: WearPlaybackState, samePublisher: Boolean): Boolean {
    if (samePublisher && (frameOrder > 0L || previous.frameOrder > 0L)) {
        return frameOrder >= previous.frameOrder
    }
    return timestamp <= 0L || timestamp >= previous.timestamp
}
