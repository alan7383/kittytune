package com.alananasss.kittytune.utils

import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import platform.UIKit.UIDevice

/** What the app shows and logs about the device; [android.os.Build] only answers for the features of the Android code. */
internal object AppleDevice {
    /** "iOS 18.7.2", or "iPadOS 18.7.2". */
    val system: String get() = UIDevice.currentDevice.run { (if (model.startsWith("iPad")) "iPadOS" else "iOS") + " " + systemVersion }

    /** "iPhone (iPhone15,2)": the second is the exact model. */
    val model: String get() = UIDevice.currentDevice.model + (machine?.let { " ($it)" } ?: "")

    private val machine: String? by lazy {
        platform.Foundation.NSProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] as? String ?: memScoped {
            val told = alloc<platform.posix.utsname>()
            if (platform.posix.uname(told.ptr) == 0) told.machine.toKString() else null
        }
    }

    fun facts(): List<Pair<String, String>> = listOf("Model" to model, "System" to system, "Build" to android.os.Build.DISPLAY, "Processor" to "arm64")
}
