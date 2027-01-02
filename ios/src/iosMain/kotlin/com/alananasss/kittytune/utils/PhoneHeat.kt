package com.alananasss.kittytune.utils

import android.os.SystemClock
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSProcessInfoThermalState
import platform.Foundation.isLowPowerModeEnabled
import platform.Foundation.thermalState

/** The iPhone's side of Android's PhoneHeat. */
object PhoneHeat {
    private const val LOOK_EVERY_MS = 5_000L

    @kotlin.concurrent.Volatile private var lookedAt = Long.MIN_VALUE
    @kotlin.concurrent.Volatile private var resting = false

    val shouldRest: Boolean
        get() {
            val now = SystemClock.elapsedRealtime()
            if (lookedAt == Long.MIN_VALUE || now - lookedAt >= LOOK_EVERY_MS) {
                lookedAt = now
                val device = NSProcessInfo.processInfo; val heat = device.thermalState
                resting = device.isLowPowerModeEnabled() || heat == NSProcessInfoThermalState.NSProcessInfoThermalStateSerious || heat == NSProcessInfoThermalState.NSProcessInfoThermalStateCritical
            }
            return resting
        }
}
