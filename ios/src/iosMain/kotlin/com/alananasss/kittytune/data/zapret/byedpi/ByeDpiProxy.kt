package com.alananasss.kittytune.data.zapret.byedpi

import android.util.Log

/** ByeDPI is C code the iOS app does not carry yet, so the bypass says it could not start and stays direct. */
class ByeDpiProxy {
    val boundPort: Int = -1
    val isRunning: Boolean = false
    suspend fun start(args: Array<String>, port: Int = -1): Int = (-1).also { Log.e("ByeDpiProxy", "Not available on iOS") }
    suspend fun stop(): Int = 0
}
