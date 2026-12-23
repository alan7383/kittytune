package java.util.logging

class Level private constructor(val name: String) {
    companion object { val INFO = Level("INFO"); val WARNING = Level("WARNING"); val SEVERE = Level("SEVERE"); val FINE = Level("FINE") }
}

class Logger private constructor(private val tag: String) {
    fun log(level: Level, message: String?) { android.util.Log.i(tag, message.orEmpty()) }
    fun log(level: Level, message: String?, error: Throwable?) { android.util.Log.e(tag, message.orEmpty(), error) }
    fun info(message: String?) = log(Level.INFO, message)
    companion object { fun getLogger(name: String) = Logger(name) }
}

val INFO = Level.INFO
