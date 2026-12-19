package com.alananasss.kittytune.data

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val PARALLEL_REQUESTS = 3
private val metadataRequests = Semaphore(PARALLEL_REQUESTS)

// Preserve input order even if later requests finish first. One failed
// batch leaves only its own placeholders intact.
internal suspend fun <T> fetchTrackBatches(
    ids: List<Long>,
    key: (T) -> Long,
    fetch: suspend (String) -> List<T>,
): Map<Long, T> = coroutineScope {
    val batches = ids.distinct().chunked(50)
    val next = AtomicInteger()
    val results = Array<List<T>>(batches.size) { emptyList() }
    // A worker owns a single slot at a time. Await all workers before reading
    // the slots so later pages never overtake earlier ones in the result.
    List(minOf(PARALLEL_REQUESTS, batches.size)) {
        async {
            while (true) {
                val index = next.getAndIncrement()
                if (index >= batches.size) break
                results[index] = metadataRequests.withPermit {
                    try {
                        fetch(batches[index].joinToString(","))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
        }
    }.awaitAll()
    val byId = LinkedHashMap<Long, T>()
    for (batch in results) for (track in batch) byId[key(track)] = track
    byId
}
