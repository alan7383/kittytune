package com.alananasss.kittytune.data.messages

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Enough to catch up after days away, without reading a whole history when nothing known is left in it. */
private const val MAX_CATCH_UP_PAGES = 20

/**
 * Every item newer than the ones already shown, newest first. After a long pause there can be more of them than one
 * page holds, so pages are read until one reaches something [known].
 */
internal suspend fun <T> collectUpdates(
    known: Set<String>, id: (T) -> String, fetch: suspend (String?) -> Page<T>,
): List<T> {
    val collected = mutableListOf<T>()
    val seen = hashSetOf<String>()
    var next: String? = null
    repeat(MAX_CATCH_UP_PAGES) {
        val page = fetch(next)
        val fresh = page.items.filter { id(it) !in known && seen.add(id(it)) }
        collected += fresh
        next = page.next
        if (known.isEmpty() || next == null || fresh.isEmpty() || page.items.any { id(it) in known }) return collected
    }
    return collected
}

/** Tries [resolve] again after a connection failure, twice, waiting a little longer each time. */
internal suspend fun <T> retryTransient(pause: suspend (Long) -> Unit = { delay(it) }, resolve: suspend () -> T): T {
    repeat(2) { attempt ->
        try {
            return resolve()
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            pause(1000L * (attempt + 1))
        }
    }
    return resolve()
}
