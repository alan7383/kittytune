package android.util

import platform.Foundation.NSLog

object Log {
    fun v(tag: String, message: String): Int = 0
    fun d(tag: String, message: String, error: Throwable? = null): Int = write("D", tag, message, error)
    fun i(tag: String, message: String, error: Throwable? = null): Int = write("I", tag, message, error)
    fun w(tag: String, message: String, error: Throwable? = null): Int = write("W", tag, message, error)
    fun w(tag: String, error: Throwable): Int = write("W", tag, "", error)
    fun e(tag: String, message: String, error: Throwable? = null): Int = write("E", tag, message, error)

    /** iOS does not let an app read the system's log back, so its last lines are also kept here. */
    private val recent = ArrayDeque<String>()
    private val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US)
    internal fun recentLines(): List<String> = synchronized(recent) { recent.toList() }

    private fun write(level: String, tag: String, message: String, error: Throwable?): Int {
        val line = "$level/$tag: $message${error?.let { "\n" + it.stackTraceToString() }.orEmpty()}"
        // The line is the format itself: after it, a Kotlin text would arrive as C characters, which %@ cannot read.
        NSLog(line.replace("%", "%%"))
        synchronized(recent) { recent.addLast("${stamp.format(java.util.Date())} $line"); if (recent.size > 1500) recent.removeFirst() }
        return line.length
    }
}
