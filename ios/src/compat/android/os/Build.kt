package android.os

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
    const val MANUFACTURER = "Apple"
    const val BRAND = "Apple"
    val SUPPORTED_ABIS = arrayOf("arm64-v8a")

    object VERSION {
        const val SDK_INT = 35
        const val RELEASE = "15"
    }

    object VERSION_CODES {
        const val M = 23; const val N = 24; const val O = 26; const val O_MR1 = 27; const val P = 28; const val Q = 29; const val R = 30
        const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35; const val BAKLAVA = 36
    }
}

class Looper private constructor() {
    val isCurrentThread get() = NSThread.isMainThread
    val thread get() = this
    companion object {
        private val main = Looper()
        fun getMainLooper() = main
        fun myLooper(): Looper? = if (NSThread.isMainThread) main else null
    }
}

/** Every handler of the shared code runs on the main thread. */
class Handler(looper: Looper = Looper.getMainLooper()) {
    private val scope = MainScope()
    private val pending = mutableMapOf<Any, MutableList<Job>>()
    fun post(block: () -> Unit) = postDelayed(block, 0)
    fun postDelayed(block: () -> Unit, delayMs: Long): Boolean {
        val job = scope.launch { if (delayMs > 0) delay(delayMs); block() }
        scope.launch { pending.getOrPut(block) { mutableListOf() } += job; job.join(); pending[block]?.let { it -= job; if (it.isEmpty()) pending -= block } }
        return true
    }
    fun removeCallbacks(block: () -> Unit) { scope.launch { pending.remove(block)?.forEach { it.cancel() } } }
    fun removeCallbacksAndMessages(token: Any?) { scope.launch { pending.values.flatten().forEach { it.cancel() }; pending.clear() } }
}
