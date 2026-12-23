package android.os

import platform.Foundation.NSProcessInfo

object SystemClock {
    fun elapsedRealtime(): Long = (NSProcessInfo.processInfo.systemUptime * 1000).toLong()
    fun uptimeMillis(): Long = elapsedRealtime()
    fun elapsedRealtimeNanos(): Long = (NSProcessInfo.processInfo.systemUptime * 1e9).toLong()
}
