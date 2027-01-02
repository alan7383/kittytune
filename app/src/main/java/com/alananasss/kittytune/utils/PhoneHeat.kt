package com.alananasss.kittytune.utils

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.alananasss.kittytune.KittyTuneApp

/**
 * Whether the phone is warm, or saving its battery: what is only prepared ahead then waits, and backgrounds stand still.
 * The song itself and what was asked for are never held back.
 */
object PhoneHeat {
    private const val LOOK_EVERY_MS = 5_000L

    @Volatile private var lookedAt = Long.MIN_VALUE
    @Volatile private var resting = false

    val shouldRest: Boolean
        get() {
            val now = SystemClock.elapsedRealtime()
            if (lookedAt == Long.MIN_VALUE || now - lookedAt >= LOOK_EVERY_MS) {
                lookedAt = now
                resting = runCatching {
                    val power = KittyTuneApp.instance.getSystemService(Context.POWER_SERVICE) as PowerManager
                    rests(if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else 0, power.isPowerSaveMode)
                }.getOrDefault(false)
            }
            return resting
        }

    /** Android's scale: 1 is light and common, from 2, moderate, the system asks apps to do less. */
    internal fun rests(thermalStatus: Int, savesPower: Boolean) = savesPower || thermalStatus >= 2
}
