package android.provider

import android.content.ContentResolver
import platform.UIKit.UIDevice

object Settings {
    object Secure {
        const val ANDROID_ID = "android_id"
        fun getString(resolver: ContentResolver, name: String): String? = if (name == ANDROID_ID) UIDevice.currentDevice.identifierForVendor?.UUIDString else null
    }
}
