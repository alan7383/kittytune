package android.app

import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification

/** Whether the app is on screen. UIApplication only answers on the main thread, so its notices are kept. */
object ActivityManager {
    internal val onScreen = MutableStateFlow(true)
    internal val foreground: Boolean get() = onScreen.value
    init {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, null) { onScreen.value = true }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) { onScreen.value = false }
    }
    class MemoryInfo { var totalMem = 0L; var availMem = 0L; var lowMemory = false }
    /** What the system still lets this app take, which is what matters on iOS. */
    fun getMemoryInfo(into: MemoryInfo) { into.totalMem = platform.Foundation.NSProcessInfo.processInfo.physicalMemory.toLong(); into.availMem = (into.totalMem - Runtime.totalMemory()).coerceAtLeast(0); into.lowMemory = into.availMem < 100L * 1024 * 1024 }
    class RunningAppProcessInfo {
        var importance = IMPORTANCE_FOREGROUND
        companion object { const val IMPORTANCE_FOREGROUND = 100; const val IMPORTANCE_CACHED = 400 }
    }
    fun getMyMemoryState(info: RunningAppProcessInfo) { info.importance = if (foreground) RunningAppProcessInfo.IMPORTANCE_FOREGROUND else RunningAppProcessInfo.IMPORTANCE_CACHED }
}
