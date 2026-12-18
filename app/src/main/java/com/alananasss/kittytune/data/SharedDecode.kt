package com.alananasss.kittytune.data

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class SharedDecode<T> {
    private val active = ConcurrentHashMap<Long, CompletableDeferred<T>>()

    suspend fun run(id: Long, decode: suspend () -> T): T {
        while (true) {
            currentCoroutineContext().ensureActive()
            val mine = CompletableDeferred<T>()
            val other = active.putIfAbsent(id, mine)
            if (other != null) {
                try {
                    return other.await()
                } catch (e: CancellationException) {
                    // A surviving editor can take over when the original owner closes.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            try {
                val result = decode()
                currentCoroutineContext().ensureActive()
                mine.complete(result)
                return result
            } catch (e: Throwable) {
                active.remove(id, mine)
                mine.completeExceptionally(e)
                throw e
            } finally {
                active.remove(id, mine)
            }
        }
    }
}
