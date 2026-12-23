package android.util

import platform.Foundation.NSLog

object Log {
    fun v(tag: String, message: String): Int = 0
    fun d(tag: String, message: String, error: Throwable? = null): Int = write("D", tag, message, error)
    fun i(tag: String, message: String, error: Throwable? = null): Int = write("I", tag, message, error)
    fun w(tag: String, message: String, error: Throwable? = null): Int = write("W", tag, message, error)
    fun w(tag: String, error: Throwable): Int = write("W", tag, "", error)
    fun e(tag: String, message: String, error: Throwable? = null): Int = write("E", tag, message, error)

    private fun write(level: String, tag: String, message: String, error: Throwable?): Int {
        val line = "$level/$tag: $message${error?.let { "\n" + it.stackTraceToString() }.orEmpty()}"
        NSLog("%@", line.replace("%", "%%"))
        return line.length
    }
}
