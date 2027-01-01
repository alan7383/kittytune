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
    fun checkSelfPermission(permission: String): Int = androidx.core.content.ContextCompat.checkSelfPermission(this, permission)
    val packageName: String get() = "com.alananasss.kittytune"
    val filesDir: File get() = directory(NSApplicationSupportDirectory)
    val cacheDir: File get() = directory(NSCachesDirectory)
    val noBackupFilesDir: File get() = filesDir
    val externalCacheDir: File? get() = cacheDir
    val packageCodePath: String get() = platform.Foundation.NSBundle.mainBundle.bundlePath
    class ApplicationInfo internal constructor(val dataDir: String)
    val applicationInfo get() = ApplicationInfo(platform.Foundation.NSHomeDirectory())
    val resources: Resources get() = Resources
    val contentResolver: ContentResolver get() = ContentResolver
    fun getDatabasePath(name: String): File = File(File(filesDir, "databases").apply { mkdirs() }, name)
    fun getExternalFilesDir(type: String?): File? = if (type == null) filesDir else File(filesDir, type).apply { mkdirs() }

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        lock.lock()
        return try { preferences.getOrPut(name) { DefaultsPreferences(name) } } finally { lock.unlock() }
    }

    open fun getString(id: Int): String = Strings.text(id)
    fun getString(id: Int, vararg args: Any?): String = getString(id).format(*args)
    /** The one other set of texts the app asks for: the English ones the settings search also knows. */
    fun createConfigurationContext(configuration: android.content.res.Configuration): Context = if (configuration.locales[0].language == "en") object : Context() { override fun getString(id: Int) = Strings.englishText(id) } else this
    val assets get() = Assets

    fun startActivity(intent: Intent) = open(intent)
    /** The app says which services it has; an unknown one is one iOS has no use for. */
    fun startService(intent: Intent): ComponentName? { services[intent.service]?.onStartCommand(intent, 0, 0); return null }
    fun startForegroundService(intent: Intent) = startService(intent)
    fun stopService(intent: Intent) = false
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
        SENSOR_SERVICE -> sensors
        ACTIVITY_SERVICE -> android.app.ActivityManager
        WINDOW_SERVICE -> windows
        INPUT_METHOD_SERVICE -> keyboard
        NOTIFICATION_SERVICE -> notices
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
        private val windows by lazy { android.view.WindowManager() }
        private val keyboard by lazy { android.view.inputmethod.InputMethodManager() }
        private val notices by lazy { android.app.NotificationManager() }
        private val sensors by lazy { android.hardware.SensorManager() }
        private val connectivity by lazy { android.net.ConnectivityManager() }
        internal val services = HashMap<String, android.app.Service>()
        const val MEDIA_PROJECTION_SERVICE = "media_projection"
        const val WINDOW_SERVICE = "window"
        const val STORAGE_STATS_SERVICE = "storagestats"
        const val STORAGE_SERVICE = "storage"
        const val ACTIVITY_SERVICE = "activity"
        const val SENSOR_SERVICE = "sensor"
        const val INPUT_METHOD_SERVICE = "input_method"
        val app: Context = Context()
        private val lock = NSLock()
        private val preferences = HashMap<String, SharedPreferences>()
    }
}

/** The raw folder of the bundle holds what Android keeps in its assets. */
object Assets { fun open(name: String): java.io.InputStream = java.io.File("${platform.Foundation.NSBundle.mainBundle.resourcePath}/raw/${name.substringAfterLast('/')}").inputStream() }
