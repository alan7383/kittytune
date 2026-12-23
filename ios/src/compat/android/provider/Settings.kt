package android.provider

import android.content.ContentResolver

object Settings {
    /** The one page iOS lets an app open: its own, which holds its permissions and notifications. */
    const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"
    const val ACTION_APP_NOTIFICATION_SETTINGS = "android.settings.APP_NOTIFICATION_SETTINGS"
    const val ACTION_APP_OPEN_BY_DEFAULT_SETTINGS = "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS"
    const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"
    object Secure { const val ANDROID_ID = "android_id"; fun getString(resolver: ContentResolver, name: String): String? = platform.UIKit.UIDevice.currentDevice.identifierForVendor?.UUIDString }
}
