package java.util.concurrent

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking

class CompletableFuture<T> {
    private val result = CompletableDeferred<Result<T>>()
    fun complete(value: T): Boolean = result.complete(Result.success(value))
    fun completeExceptionally(error: Throwable): Boolean = result.complete(Result.failure(error))
    fun get(): T = runBlocking { result.await() }.getOrElse { throw ExecutionException(it) }
}

class ConcurrentLinkedDeque<T : Any>(from: Collection<T> = emptyList()) {
    private val lock = SynchronizedObject()
    private val items = ArrayDeque(from)
    fun pollFirst(): T? = synchronized(lock) { items.removeFirstOrNull() }
    fun addFirst(item: T) = synchronized(lock) { items.addFirst(item) }
}
