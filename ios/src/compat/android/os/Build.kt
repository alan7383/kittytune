package android.os

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.Foundation.NSThread
import platform.UIKit.UIDevice

/** Speaks as a recent Android wherever the version only gates a feature this layer provides. */
object Build {
    val MODEL: String get() = UIDevice.currentDevice.model
    val DEVICE: String get() = MODEL
    val PRODUCT: String get() = MODEL
    val BOARD: String get() = MODEL
    val HARDWARE: String get() = MODEL
    val DISPLAY: String get() = platform.Foundation.NSProcessInfo.processInfo.operatingSystemVersionString
    const val MANUFACTURER = "Apple"
    const val BRAND = "Apple"
    // An iPhone has neither, and does not pass for an Android phone.
    const val FINGERPRINT = ""
    const val TAGS = ""
    val SUPPORTED_ABIS = arrayOf("arm64-v8a")

    object VERSION {
        const val SDK_INT = 35
        const val RELEASE = "15"
        const val SECURITY_PATCH = "N/A"
    }

    object VERSION_CODES {
        const val LOLLIPOP = 21; const val M = 23; const val N = 24; const val O = 26; const val O_MR1 = 27; const val P = 28; const val Q = 29; const val R = 30
        const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35; const val BAKLAVA = 36
    }
}

/** The main thread, or a [HandlerThread]'s own. */
class Looper internal constructor(internal val scope: CoroutineScope, private val main: Boolean) {
    val isCurrentThread get() = myLooper() === this
    val thread get() = this
    companion object {
        private val main = Looper(MainScope(), true)
        fun getMainLooper() = main
        fun myLooper(): Looper? = if (NSThread.isMainThread) main else currentLooper
    }
}
@kotlin.native.concurrent.ThreadLocal
private var currentLooper: Looper? = null

@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HandlerThread(private val name: String, priority: Int = 0) {
    private var dispatcher: kotlinx.coroutines.CloseableCoroutineDispatcher? = null
    private var own: Looper? = null
    val looper: Looper get() = own ?: error("The thread is not started")
    fun start() {
        val made = kotlinx.coroutines.newSingleThreadContext(name); dispatcher = made
        val looper = Looper(CoroutineScope(made + kotlinx.coroutines.SupervisorJob()), false); own = looper
        looper.scope.launch { currentLooper = looper }
    }
    /** What was already posted without a delay still runs. */
    fun quitSafely(): Boolean { val closing = dispatcher ?: return false; dispatcher = null; own?.scope?.launch { own?.scope?.coroutineContext?.get(Job)?.cancel(); closing.close() }; return true }
    fun quit() = quitSafely()
}

class Handler(val looper: Looper = Looper.getMainLooper()) {
    private val scope = looper.scope
    private val lock = Any()
    private val pending = mutableMapOf<Any, MutableList<Job>>()
    fun post(block: () -> Unit) = postDelayed(block, 0)
    fun postDelayed(block: () -> Unit, delayMs: Long): Boolean {
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { if (delayMs > 0) delay(delayMs); block() }
        synchronized(lock) { pending.getOrPut(block) { mutableListOf() } += job }
        job.invokeOnCompletion { synchronized(lock) { pending[block]?.let { it -= job; if (it.isEmpty()) pending -= block } } }
        return job.start()
    }
    fun removeCallbacks(block: () -> Unit) { synchronized(lock) { pending.remove(block) }?.toList()?.forEach { it.cancel() } }
    fun removeCallbacksAndMessages(token: Any?) { synchronized(lock) { pending.values.flatten().also { pending.clear() } }.forEach { it.cancel() } }
}
