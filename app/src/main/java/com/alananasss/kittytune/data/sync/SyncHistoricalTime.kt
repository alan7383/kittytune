package com.alananasss.kittytune.data.sync

internal fun historicalSyncTime(likedAt: Long?, now: Long): Long =
    likedAt?.takeIf { it in 1..now } ?: 0L
