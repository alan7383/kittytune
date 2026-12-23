package java.util.concurrent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.newFixedThreadPoolContext

fun interface Executor { fun execute(task: () -> Unit) }

class ExecutorService internal constructor(internal val dispatcher: CoroutineDispatcher) : Executor {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    override fun execute(task: () -> Unit) { scope.launch { task() } }
    fun <T> submit(task: () -> T): Future<T> = submit(Callable(task))
    fun <T> submit(task: Callable<T>): Future<T> = submit(task) {}
    internal fun <T> submit(task: Callable<T>, whenDone: (Future<T>) -> Unit): Future<T> {
        val result = CompletableDeferred<T>()
        val future = Future(result)
        val job = scope.launch { try { result.complete(task.call()) } catch (e: Throwable) { result.completeExceptionally(e) } }
        future.job = job
        result.invokeOnCompletion { whenDone(future) }
        return future
    }
    fun shutdownNow() { scope.cancel() }
    fun shutdown() = Unit
}

@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
object Executors {
    fun newSingleThreadExecutor() = newFixedThreadPool(1)
    // The threads are the pool's own: a factory only names them on the JVM.
    fun newSingleThreadExecutor(factory: (Runnable) -> Thread) = newFixedThreadPool(1)
    fun newFixedThreadPool(n: Int, factory: (Runnable) -> Thread) = newFixedThreadPool(n)
    fun newCachedThreadPool() = newFixedThreadPool(8)
    fun newCachedThreadPool(factory: (Runnable) -> Thread) = newFixedThreadPool(8)
    fun newFixedThreadPool(n: Int) = ExecutorService(newFixedThreadPoolContext(n, "pool"))
}

/** Readers iterate over the list as it was; every write replaces it. */
class CopyOnWriteArrayList<T>(from: Collection<T> = emptyList()) : AbstractMutableList<T>() {
    private val items = kotlin.concurrent.AtomicReference(from.toList())
    private inline fun <R> change(edit: (MutableList<T>) -> R): R {
        while (true) { val old = items.value; val new = old.toMutableList(); val r = edit(new); if (items.compareAndSet(old, new)) return r }
    }
    override val size get() = items.value.size
    override fun get(index: Int) = items.value[index]
    override fun iterator(): MutableIterator<T> = items.value.toMutableList().iterator()
    override fun set(index: Int, element: T) = change { it.set(index, element) }
    override fun add(index: Int, element: T) = change { it.add(index, element) }
    override fun add(element: T) = change { it.add(element) }
    override fun removeAt(index: Int) = change { it.removeAt(index) }
    override fun remove(element: T) = change { it.remove(element) }
    override fun clear() = change { it.clear() }
}

class ExecutionException(cause: Throwable) : Exception(cause.message, cause)
fun interface Callable<T> { fun call(): T }

class Future<T> internal constructor(private val result: CompletableDeferred<T>) {
    internal var job: kotlinx.coroutines.Job? = null
    val isDone get() = result.isCompleted
    val isCancelled get() = result.isCancelled
    /** What is already running ends by itself: blocking code cannot be interrupted here. */
    fun cancel(interrupt: Boolean): Boolean { job?.cancel(); return result.completeExceptionally(kotlinx.coroutines.CancellationException("Cancelled")) }
    fun get(): T = kotlinx.coroutines.runBlocking { try { result.await() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { throw ExecutionException(e) } }
    fun get(time: Long, unit: TimeUnit): T = kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeoutOrNull(unit.toMillis(time)) { result.join(); true } ?: throw TimeoutException()
        this@Future.get()
    }
}
class TimeoutException(message: String? = null) : Exception(message)

class ExecutorCompletionService<T>(private val executor: ExecutorService) {
    private val finished = kotlinx.coroutines.channels.Channel<Future<T>>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    fun submit(task: Callable<T>): Future<T> = executor.submit(task) { finished.trySend(it) }
    fun take(): Future<T> = kotlinx.coroutines.runBlocking { finished.receive() }
}

/** Fair, as the only user asks. */
class Semaphore(permits: Int, fair: Boolean = false) {
    private val inner = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED).also { c -> repeat(permits) { c.trySend(Unit) } }
    fun acquire() = kotlinx.coroutines.runBlocking { inner.receive() }
    fun tryAcquire(): Boolean = inner.tryReceive().isSuccess
    fun tryAcquire(time: Long, unit: TimeUnit): Boolean = kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(unit.toMillis(time)) { inner.receive(); true } == true }
    fun release() { inner.trySend(Unit) }
}
