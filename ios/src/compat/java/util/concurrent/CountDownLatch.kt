package java.util.concurrent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class CountDownLatch(count: Int) {
    private val left = kotlin.concurrent.AtomicInt(count)
    private val open = CompletableDeferred<Unit>().also { if (count <= 0) it.complete(Unit) }
    val count: Long get() = left.value.coerceAtLeast(0).toLong()
    fun countDown() { if (left.addAndGet(-1) <= 0) open.complete(Unit) }
    fun await() = runBlocking { open.await() }
    fun await(timeout: Long, unit: TimeUnit): Boolean = runBlocking { withTimeoutOrNull(unit.toMillis(timeout)) { open.await() } != null }
}
