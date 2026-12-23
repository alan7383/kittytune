package timber.log

object Timber {
    fun tag(name: String) = this
    fun d(message: String) { android.util.Log.d("Timber", message) }
    fun w(message: String) { android.util.Log.w("Timber", message) }
    fun e(message: String) { android.util.Log.e("Timber", message) }
    fun e(error: Throwable, message: String) { android.util.Log.e("Timber", message, error) }
}
