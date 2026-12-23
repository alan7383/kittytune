package kotlinx.coroutines

import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import kotlin.coroutines.CoroutineContext

fun ExecutorService.asCoroutineDispatcher(): CoroutineDispatcher = dispatcher
fun CoroutineDispatcher.asExecutor(): Executor { val scope = CoroutineScope(SupervisorJob() + this); return Executor { task -> scope.launch { task() } } }
/** No thread can be interrupted here: the caller stops waiting, and what was running ends by itself. */
suspend fun <T> runInterruptible(context: CoroutineContext, block: () -> T): T {
    val work = CoroutineScope(context + SupervisorJob()).async { block() }
    return try { work.await() } catch (e: CancellationException) { work.cancel(); throw e }
}
