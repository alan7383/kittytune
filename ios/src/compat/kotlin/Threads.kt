@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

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
    val id: Long get() = threadId().toLong()
    fun interface UncaughtExceptionHandler { fun uncaughtException(thread: Thread, error: Throwable) }
    var priority = 5
    /** Nothing here waits on an interruption; the work it would stop ends by itself. */
    fun interrupt() = Unit
    fun start() { platform.Foundation.NSThread(block = task).also { if (priority > 5) it.qualityOfService = platform.Foundation.NSQualityOfServiceUserInitiated; it.start() } }
    companion object {
        private var handler: UncaughtExceptionHandler? = null
        fun getDefaultUncaughtExceptionHandler(): UncaughtExceptionHandler? = handler
        fun setDefaultUncaughtExceptionHandler(value: (Thread, Throwable) -> Unit) { setDefaultUncaughtExceptionHandler(UncaughtExceptionHandler(value)) }
        fun setDefaultUncaughtExceptionHandler(value: UncaughtExceptionHandler?) {
            handler = value
            setUnhandledExceptionHook { error -> value?.uncaughtException(currentThread(), error); terminateWithUnhandledException(error) }
        }
        private fun threadId(): ULong = platform.posix.pthread_mach_thread_np(platform.posix.pthread_self()).toULong()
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
    /** Kotlin/Native's own count of the memory its objects hold. */
    fun totalMemory(): Long = kotlin.native.runtime.GC.lastGCInfo?.memoryUsageAfter?.values?.sumOf { it.totalObjectsSizeBytes } ?: 0L
    fun maxMemory(): Long = platform.Foundation.NSProcessInfo.processInfo.physicalMemory.toLong()
    fun freeMemory(): Long = 0L
    /** The screens are already being built again; iOS apps do not close themselves. */
    fun exit(code: Int) = Unit
    fun gc() = kotlin.native.runtime.GC.schedule()
    /** The one command the app runs: reading its log. */
    fun exec(command: Array<String>): java.lang.Process = if (command.firstOrNull() == "logcat") java.lang.Process(android.util.Log.recentLines().joinToString("\n")) else throw java.io.IOException("No such command")
    fun availableProcessors() = platform.Foundation.NSProcessInfo.processInfo.activeProcessorCount.toInt()
}

class StackTraceElement internal constructor(val className: String)
val Throwable.stackTrace: Array<StackTraceElement> get() = getStackTrace().map { StackTraceElement(it) }.toTypedArray()
fun Throwable.printStackTrace(to: java.io.PrintWriter) { to.write(stackTraceToString()) }
