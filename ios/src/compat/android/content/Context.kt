package android.content

import java.io.File
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSLock
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** There is one of these on iOS: the app itself. */
open class Context {
    open val applicationContext: Context get() = app
    val packageName: String get() = "com.alananasss.kittytune"
    val filesDir: File get() = directory(NSApplicationSupportDirectory)
    val cacheDir: File get() = directory(NSCachesDirectory)
    fun getExternalFilesDir(type: String?): File? = if (type == null) filesDir else File(filesDir, type).apply { mkdirs() }

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        lock.lock()
        return try { preferences.getOrPut(name) { DefaultsPreferences(name) } } finally { lock.unlock() }
    }

    fun getString(id: Int): String = Strings.text(id)
    fun getString(id: Int, vararg args: Any?): String = Strings.text(id).format(*args)

    private fun directory(kind: NSSearchPathDirectory) =
        File(NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String).apply { mkdirs() }

    companion object {
        const val MODE_PRIVATE = 0
        val app: Context = Context()
        private val lock = NSLock()
        private val preferences = HashMap<String, SharedPreferences>()
    }
}
