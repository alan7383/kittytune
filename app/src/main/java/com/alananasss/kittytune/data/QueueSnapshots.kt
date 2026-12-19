package com.alananasss.kittytune.data

/** Metadata replacements count as changes even when the song IDs match. */
internal fun sameQueueEntries(previous: List<*>, current: List<*>): Boolean =
    previous.size == current.size && previous.indices.all { previous[it] === current[it] }
