package android.content

import android.content.res.Resources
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
    val noBackupFilesDir: File get() = filesDir
    val externalCacheDir: File? get() = cacheDir
    val packageCodePath: String get() = platform.Foundation.NSBundle.mainBundle.bundlePath
    val resources: Resources get() = Resources
    val contentResolver: ContentResolver get() = ContentResolver
    fun getDatabasePath(name: String): File = File(File(filesDir, "databases").apply { mkdirs() }, name)
    fun getExternalFilesDir(type: String?): File? = if (type == null) filesDir else File(filesDir, type).apply { mkdirs() }

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        lock.lock()
        return try { preferences.getOrPut(name) { DefaultsPreferences(name) } } finally { lock.unlock() }
    }

    fun getString(id: Int): String = Strings.text(id)
    fun getString(id: Int, vararg args: Any?): String = Strings.text(id).format(*args)

    fun startActivity(intent: Intent) = open(intent)
    fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int = 0): Intent? = listen(receiver, filter, flags)
    fun unregisterReceiver(receiver: BroadcastReceiver) = forget(receiver)
    fun getExternalFilesDirs(type: String?): Array<File?> = arrayOf(getExternalFilesDir(type))
    val externalCacheDirs: Array<File?> get() = arrayOf(cacheDir)
    val packageManager: android.content.pm.PackageManager get() = android.content.pm.PackageManager

    fun getColor(id: Int): Int = error("No colour resources on iOS")

    fun getSystemService(name: String): Any? = when (name) {
        CLIPBOARD_SERVICE -> clipboard
        CONNECTIVITY_SERVICE -> connectivity
        AUDIO_SERVICE -> audio
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getSystemService(type: java.lang.Class<T>): T? = when (type.kotlin) {
        ClipboardManager::class -> clipboard as T
        android.net.ConnectivityManager::class -> connectivity as T
        android.media.AudioManager::class -> audio as T
        else -> null
    }

    private fun directory(kind: NSSearchPathDirectory) =
        File(NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String).apply { mkdirs() }

    companion object {
        const val TELEPHONY_SERVICE = "phone"
        const val MODE_PRIVATE = 0
        const val CLIPBOARD_SERVICE = "clipboard"
        const val CONNECTIVITY_SERVICE = "connectivity"
        const val AUDIO_SERVICE = "audio"
        const val NOTIFICATION_SERVICE = "notification"
        const val VIBRATOR_SERVICE = "vibrator"
        const val VIBRATOR_MANAGER_SERVICE = "vibrator_manager"
        private val clipboard = ClipboardManager()
        private val audio by lazy { android.media.AudioManager() }
        private val connectivity by lazy { android.net.ConnectivityManager() }
        val app: Context = Context()
        private val lock = NSLock()
        private val preferences = HashMap<String, SharedPreferences>()
    }
}
