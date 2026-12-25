package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.ListeningStatsEvent

/** Restoring the same backup twice must not double what the first restore already brought back. */
internal object RepeatRestore {
    /**
     * Folders already here, by what they are rather than by their number. Siblings may share everything,
     * so each one can be taken once: an unrelated folder is never overwritten because a backup reuses its id.
     */
    fun foldersByContent(existing: List<LibraryFolder>): Map<LibraryFolder, ArrayDeque<Long>> {
        val byContent = HashMap<LibraryFolder, ArrayDeque<Long>>()
        existing.sortedBy { it.id }.forEach { byContent.getOrPut(it.copy(id = 0)) { ArrayDeque() }.addLast(it.id) }
        return byContent
    }

    /**
     * The listens of [saved] that [existing] lacks. Synced ones carry an id the database already refuses twice;
     * the others are compared by content and counted, so two identical listens in one backup stay two.
     */
    fun missingListens(saved: List<ListeningStatsEvent>, existing: List<ListeningStatsEvent>): List<ListeningStatsEvent> {
        val here = existing.filter { it.syncEventId == null }.groupingBy { it.copy(id = 0) }.eachCount().toMutableMap()
        return saved.map { it.copy(id = 0) }.filter { event ->
            val left = here[event] ?: 0
            if (event.syncEventId == null && left > 0) {
                here[event] = left - 1
                false
            } else {
                true
            }
        }
    }
}
