package com.alananasss.kittytune.data

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * How much room the downloads may take. The songs being downloaded count for what they should weigh, so that several
 * at once do not go past the limit together.
 *
 * @param limit in bytes, 0 for none
 * @param used what the downloads on the disk take
 */
internal class StorageBudget(private val limit: () -> Long, private val used: suspend () -> Long) {
    private val mutex = Mutex()
    private val underway = ConcurrentHashMap<Long, Long>()

    suspend fun hasRoom(id: Long, bytes: Long): Boolean {
        val max = limit()
        if (max <= 0L || underway.containsKey(id)) return true
        return used() + underway.values.sum() + bytes <= max
    }

    /** Sets room aside for a song; false when there is none left. Give it back with [release]. */
    suspend fun reserve(id: Long, bytes: Long): Boolean = mutex.withLock {
        hasRoom(id, bytes).also { if (it) underway[id] = bytes }
    }

    fun release(id: Long) {
        underway.remove(id)
    }

    companion object {
        private const val SMALLEST = 5L * 1024 * 1024
        private const val BYTES_PER_MS = 20L // 160 kbit/s

        fun estimate(durationMs: Long?): Long = maxOf(SMALLEST, (durationMs ?: 0L) * BYTES_PER_MS)
    }
}
