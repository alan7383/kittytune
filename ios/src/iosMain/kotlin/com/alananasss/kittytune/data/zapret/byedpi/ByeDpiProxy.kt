package com.alananasss.kittytune.data.zapret.byedpi

import android.util.Log
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The same ByeDPI as on Android, started through the app's Swift side. */
class ByeDpiProxy {
    private val mutex = Mutex()
    @Volatile private var fd = -1
    @Volatile var boundPort: Int = -1
        private set
    val isRunning: Boolean get() = fd >= 0

    suspend fun start(args: Array<String>, port: Int = -1): Int = mutex.withLock {
        if (fd >= 0) return 0
        val tools = apple.Native.tools ?: return -1
        val socket = tools.openBypass(if (args.firstOrNull() == "ciadpi") args.toList() else listOf("ciadpi") + args)
        if (socket < 0) { Log.e(TAG, "The proxy could not open its port"); return -1 }
        fd = socket
        boundPort = port
        CoroutineScope(Dispatchers.Default).launch {
            // iOS takes the sockets of a sleeping app back, which ends the loop: the app starts it again when it returns.
            val code = tools.runBypass(socket)
            Log.i(TAG, "The proxy ended with $code")
            mutex.withLock { if (fd == socket) { fd = -1; boundPort = -1 } }
        }
        0
    }

    suspend fun stop(): Int = mutex.withLock {
        val socket = fd
        if (socket < 0) return 0
        fd = -1
        boundPort = -1
        apple.Native.tools?.stopBypass(socket) ?: 0
    }

    private companion object { const val TAG = "ByeDpiProxy" }
}
