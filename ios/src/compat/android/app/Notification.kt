package android.app

import android.content.Context
import android.content.Intent

/** iOS has one switch per app instead of channels. */
class NotificationChannel(val id: String, val name: CharSequence, val importance: Int)
class NotificationManager internal constructor() { fun createNotificationChannel(channel: NotificationChannel) = Unit; fun cancel(id: Int) = Unit; companion object { const val IMPORTANCE_LOW = 2; const val IMPORTANCE_DEFAULT = 3; const val IMPORTANCE_HIGH = 4 } }
class PendingIntent private constructor() {
    companion object { const val FLAG_UPDATE_CURRENT = 1 shl 27; const val FLAG_IMMUTABLE = 1 shl 26; fun getActivity(context: Context, code: Int, intent: Intent, flags: Int) = PendingIntent() }
}
