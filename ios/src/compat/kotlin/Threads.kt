package kotlin

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** Reached through the source copy: Dispatchers.IO is a member on the JVM but an extension here. */
val Dispatchers.ioPool: CoroutineDispatcher get() = IO

class Thread(private val task: () -> Unit, var name: String) {
    constructor(task: () -> Unit) : this(task, "")
    constructor(task: Runnable, name: String = "") : this({ task.run() }, name)
    var isDaemon = true
    var priority = 5
    /** Nothing here waits on an interruption; the work it would stop ends by itself. */
    fun interrupt() = Unit
    fun start() { platform.Foundation.NSThread.detachNewThreadWithBlock(task) }
    companion object {
        fun sleep(ms: Long) = platform.Foundation.NSThread.sleepForTimeInterval(ms / 1000.0)
        fun currentThread(): Thread = Thread({}, if (platform.Foundation.NSThread.isMainThread) "main" else "worker")
    }
}

fun interface Runnable { fun run() }

typealias InterruptedException = kotlinx.coroutines.CancellationException
typealias StringBuffer = StringBuilder

class UnsatisfiedLinkError(message: String?) : Error(message)

object Runtime {
    fun getRuntime() = this
    fun availableProcessors() = platform.Foundation.NSProcessInfo.processInfo.activeProcessorCount.toInt()
}
