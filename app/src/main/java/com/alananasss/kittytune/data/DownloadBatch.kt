package com.alananasss.kittytune.data

import java.util.concurrent.ConcurrentLinkedDeque
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The songs picked from one list (a playlist, an album, the likes) while they download. */
data class DownloadBatch(
    val id: Long,
    val title: String,
    val cover: String?,
    val total: Int,
    val done: Int = 0,
    /** Songs that could not be downloaded: nothing serves them, or the service refused. */
    val failed: Int = 0,
    val running: Set<Long> = emptySet(),
    val paused: Boolean = false,
) {
    /** 0..1, counting what the songs in flight have already fetched ([trackProgress], in percent). */
    fun progress(trackProgress: Map<Long, Int>): Float {
        if (total <= 0) return 0f
        val percent = (done + failed) * 100L + running.sumOf { (trackProgress[it] ?: 0).toLong() }
        return (percent / (total * 100f)).coerceIn(0f, 1f)
    }
}

/**
 * Downloads [items] in order, [workers] at a time, sharing [gate] with every other list being downloaded.
 *
 * A pause lets the songs in flight finish and starts no other. [download] answers whether it is done with the item;
 * one it is not done with (the connection went away) goes back to the front of the line.
 */
internal suspend fun <T : Any> runDownloads(
    items: List<T>,
    workers: Int,
    gate: Semaphore,
    isPaused: () -> Boolean,
    awaitResumed: suspend () -> Unit,
    download: suspend (T) -> Boolean,
) = coroutineScope {
    val waiting = ConcurrentLinkedDeque(items)
    repeat(minOf(workers, items.size)) {
        launch {
            while (true) {
                awaitResumed()
                val goOn = gate.withPermit {
                    if (isPaused()) return@withPermit true
                    val item = waiting.pollFirst() ?: return@withPermit false
                    if (!download(item)) waiting.addFirst(item)
                    true
                }
                if (!goOn) break
            }
        }
    }
}
