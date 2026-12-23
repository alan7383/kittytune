package com.alananasss.kittytune.data.coloros.artwork

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Process
import com.alananasss.kittytune.data.coloros.ColorOSLyricsContract

/**
 * Verifies Binder caller identity on every IArtworkProvider transaction.
 *
 * Permits only:
 * 1. Self (`Process.myUid()`)
 * 2. Platform-signed `com.android.systemui` (the ColorOS SystemUI lockscreen consumer)
 * 3. Installed `io.github.andrealtb.lockscreenlyrics` (Bridge companion app live preview)
 */
object ColorOSArtworkCallerPolicy {
    private const val SYSTEMUI_PACKAGE = "com.android.systemui"
    private const val ANDROID_PACKAGE = "android"

    fun requireAllowed(context: Context): Int {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return uid

        val pm = context.packageManager
        try {
            @Suppress("DEPRECATION")
            val sysUiUid = pm.getApplicationInfo(SYSTEMUI_PACKAGE, 0).uid
            if (uid == sysUiUid &&
                pm.checkSignatures(ANDROID_PACKAGE, SYSTEMUI_PACKAGE) == PackageManager.SIGNATURE_MATCH
            ) {
                return uid
            }
        } catch (_: Exception) {
            // Non-platform signed or unavailable SystemUI is not implicitly trusted.
        }

        try {
            @Suppress("DEPRECATION")
            val bridgeUid = pm.getApplicationInfo(ColorOSLyricsContract.BRIDGE_PACKAGE, 0).uid
            if (uid == bridgeUid) {
                return uid
            }
        } catch (_: Exception) {
            // Bridge not installed or UID mismatch.
        }

        throw SecurityException("artwork_caller_denied")
    }
}
