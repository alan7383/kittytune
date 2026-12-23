package androidx.core.app

import android.app.PendingIntent
import android.content.Context
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

object NotificationCompat {
    class Notification internal constructor(internal val now: UNMutableNotificationContent)
    class BigTextStyle { internal var text: CharSequence? = null; fun bigText(v: CharSequence?) = apply { text = v } }
    class Builder(context: Context, private val channel: String) {
        private val now = UNMutableNotificationContent()
        fun setSmallIcon(icon: Int) = this
        fun setContentTitle(v: CharSequence?) = apply { now.setTitle(v?.toString().orEmpty()) }
        fun setContentText(v: CharSequence?) = apply { now.setBody(v?.toString().orEmpty()) }
        fun setStyle(v: BigTextStyle) = apply { v.text?.let { now.setBody(it.toString()) } }
        fun setAutoCancel(v: Boolean) = this
        fun setPriority(v: Int) = this
        /** Touching a notification opens the app, which is all that was asked. */
        fun setContentIntent(v: PendingIntent?) = this
        fun build(): Notification { now.setThreadIdentifier(channel); now.setSound(UNNotificationSound.defaultSound); return Notification(now) }
    }
    const val PRIORITY_DEFAULT = 0; const val PRIORITY_HIGH = 1
}
class NotificationManagerCompat private constructor() {
    fun notify(id: Int, notification: NotificationCompat.Notification) = UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(UNNotificationRequest.requestWithIdentifier("$id", notification.now, null)) { it?.let { e -> android.util.Log.w("Notifications", e.localizedDescription) } }
    fun cancel(id: Int) { UNUserNotificationCenter.currentNotificationCenter().removeDeliveredNotificationsWithIdentifiers(listOf("$id")) }
    fun areNotificationsEnabled() = true
    companion object { private val one = NotificationManagerCompat(); fun from(context: Context) = one }
}
