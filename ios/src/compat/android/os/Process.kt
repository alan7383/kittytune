package android.os

object Process {
    const val THREAD_PRIORITY_DEFAULT = 0
    const val THREAD_PRIORITY_BACKGROUND = 10
    const val THREAD_PRIORITY_AUDIO = -16
    fun setThreadPriority(priority: Int) { platform.Foundation.NSThread.currentThread.threadPriority = if (priority > 0) 0.2 else if (priority < 0) 0.9 else 0.5 }
    fun myUserHandle(): Any? = null
    fun myPid() = platform.posix.getpid()
}
