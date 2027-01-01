package com.alananasss.kittytune.ui.player

/** Wake at the next visible countdown change or the fade boundary, whichever comes first. */
internal fun sleepTimerTickMs(remaining: Long, fade: Long, fadeTick: Long): Long {
    if (remaining <= fade) return minOf(remaining, fadeTick)
    return minOf((remaining - 1) % 1000 + 1, remaining - fade)
}
