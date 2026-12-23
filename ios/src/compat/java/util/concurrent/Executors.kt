package java.util.concurrent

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
    fun submit(task: () -> Unit) = execute(task)
    fun shutdownNow() { scope.cancel() }
    fun shutdown() = Unit
}

@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
object Executors {
    fun newSingleThreadExecutor() = newFixedThreadPool(1)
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
