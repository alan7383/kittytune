package com.alananasss.kittytune

import platform.Foundation.NSBundle

object BuildConfig {
    val DEBUG = kotlin.native.Platform.isDebugBinary
    val BUILD_TYPE = if (DEBUG) "debug" else "release"
    val VERSION_NAME = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
}
