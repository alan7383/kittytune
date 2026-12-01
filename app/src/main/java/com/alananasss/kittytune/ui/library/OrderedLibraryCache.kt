package com.alananasss.kittytune.ui.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Serializes cache reads with writes across ViewModels. Consecutive queued writes are coalesced;
 * a read is a barrier and always observes the latest write submitted before it.
 */
internal class OrderedLibraryCache<T>(
    scope: CoroutineScope,
    read: () -> T,
    write: (T) -> Unit,
    onWriteFailure: (Exception) -> Unit,
) {
    private sealed interface Request<T> {
        class Write<T>(val value: T) : Request<T>
        class Read<T>(val result: CompletableDeferred<T>) : Request<T>
    }
    private val requests = Channel<Request<T>>(Channel.UNLIMITED)

    init {
        scope.launch {
            var pending: Request<T>? = null
            while (true) {
                val request = pending ?: requests.receive()
                pending = null
                when (request) {
                    is Request.Write -> {
                        var latest = request.value
                        while (true) {
                            val next = requests.tryReceive().getOrNull() ?: break
                            if (next is Request.Write) latest = next.value
                            else { pending = next; break }
                        }
                        try { write(latest) } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            onWriteFailure(e)
                        }
                    }
                    is Request.Read -> try { request.result.complete(read()) } catch (e: Exception) {
                        request.result.completeExceptionally(e)
                        currentCoroutineContext().ensureActive()
                    }
                }
            }
        }
    }

    fun write(value: T) { check(requests.trySend(Request.Write(value)).isSuccess) }

    suspend fun read(): T {
        val result = CompletableDeferred<T>()
        requests.send(Request.Read(result))
        return result.await()
    }
}
