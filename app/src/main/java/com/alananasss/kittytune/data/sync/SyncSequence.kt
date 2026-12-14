package com.alananasss.kittytune.data.sync

internal fun nextSyncSequence(logMax: Long, clearedFloor: Long): Long {
    val high = maxOf(logMax, clearedFloor)
    check(high < Long.MAX_VALUE) { "Sync sequence exhausted" }
    return high + 1
}
