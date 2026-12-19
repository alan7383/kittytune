package com.alananasss.kittytune.data

internal fun playbackWindowStart(size: Int, index: Int, limit: Int): Int =
    (index - limit / 2).coerceIn(0, (size - limit).coerceAtLeast(0))
