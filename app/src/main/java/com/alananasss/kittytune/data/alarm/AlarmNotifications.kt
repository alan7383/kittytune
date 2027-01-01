package com.alananasss.kittytune.data.alarm

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.alarm.AlarmActivity
import com.alananasss.kittytune.ui.alarm.AlarmFormat

internal object AlarmNotifications {
    const val RINGING_ID = 7_301
    private const val MISSED_ID = 7_302
    private const val CHANNEL_RINGING = "alarm_ringing"
    private const val UPCOMING_ID = 7_303
    private const val SNOOZED_ID = 7_304
    private const val CHANNEL_INFO = "alarm_info"
    private const val CHANNEL_UPCOMING = "alarm_upcoming"

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun createChannels(context: Context) = manager(context).createNotificationChannels(
        listOf(
            // The service makes the sound and the vibration; the channel only has to come to the front.
            NotificationChannel(CHANNEL_RINGING, str("alarm_channel_ringing"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CHANNEL_INFO, str("alarm_channel_info"), NotificationManager.IMPORTANCE_DEFAULT),
            // Says something, wakes nobody.
            NotificationChannel(CHANNEL_UPCOMING, str("alarm_channel_upcoming"), NotificationManager.IMPORTANCE_LOW),
        ),
    )

    @SuppressLint("FullScreenIntentPolicy")
    fun ringing(context: Context, alarm: MusicAlarm, text: String): Notification {
        createChannels(context)
        val open = PendingIntent.getActivity(context, 2, AlarmActivity.intent(context), FLAGS)
        fun command(code: Int, command: AlarmCommand) = PendingIntent.getService(
            context, code, Intent(context, AlarmService.component).setAction(command.name), FLAGS,
        )
        return NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(listOf(AlarmFormat.time(alarm.hour, alarm.minute), alarm.label.ifBlank { str("alarm_ringing") }).joinToString(" · "))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, str("alarm_snooze"), command(3, AlarmCommand.SNOOZE))
            .addAction(0, str("alarm_stop"), command(4, AlarmCommand.STOP))
            .build()
    }

    fun updateRinging(context: Context, alarm: MusicAlarm, text: String) = manager(context).notify(RINGING_ID, ringing(context, alarm, text))

    private fun openAlarms(context: Context) = PendingIntent.getActivity(
        context, 5, Intent(context, MainActivity::class.java).putExtra(AlarmCenter.EXTRA_OPEN_ALARMS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS,
    )

    private fun toCome(context: Context, title: String, alarm: MusicAlarm, at: Long, action: String, intent: Intent) =
        NotificationCompat.Builder(context, CHANNEL_UPCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(alarm.label.ifBlank { AlarmFormat.sourceTitle(alarm.source) })
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAlarms(context))
            // Gone once it is no longer true, even if nobody is there to take it away.
            .setTimeoutAfter((at - System.currentTimeMillis()).coerceAtLeast(1))
            .addAction(0, action, PendingIntent.getBroadcast(context, 6, intent, FLAGS))

    private fun hour(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).let { AlarmFormat.time(it.hour, it.minute) }

    fun showUpcoming(context: Context, alarm: MusicAlarm, at: Long) {
        createChannels(context)
        val skip = Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_SKIP)
            .putExtra(AlarmReceiver.EXTRA_ID, alarm.id).putExtra(AlarmReceiver.EXTRA_AT, at)
        manager(context).notify(UPCOMING_ID, toCome(context, str("alarm_upcoming", hour(at)), alarm, at, str("alarm_upcoming_skip"), skip).build())
    }

    fun hideUpcoming(context: Context) = manager(context).cancel(UPCOMING_ID)

    fun showSnoozed(context: Context, snoozed: Pair<MusicAlarm, Long>?) {
        if (snoozed == null) return manager(context).cancel(SNOOZED_ID)
        createChannels(context)
        val (alarm, at) = snoozed
        val receiver = if (BeforeUnlock.isThisProcess) LockedAlarmReceiver::class.java else AlarmReceiver::class.java
        val cancel = Intent(context, receiver).setAction(AlarmReceiver.ACTION_CANCEL_SNOOZE)
        manager(context).notify(
            SNOOZED_ID,
            toCome(context, "${str("alarm_snooze")} · ${hour(at)}", alarm, at, str("alarm_stop"), cancel).setOngoing(true).build(),
        )
    }

    fun showMissed(context: Context, alarm: MusicAlarm, at: Long, why: String) {
        createChannels(context)
        val what = listOf(AlarmFormat.dayAndTime(at), alarm.label).filter { it.isNotBlank() }.joinToString(" · ")
        manager(context).notify(
            alarm.id.toString(), MISSED_ID,
            NotificationCompat.Builder(context, CHANNEL_INFO)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(str("alarm_missed_title"))
                .setContentText(what)
                .setStyle(NotificationCompat.BigTextStyle().bigText("$what\n$why"))
                .setAutoCancel(true)
                .setContentIntent(openAlarms(context))
                .build(),
        )
    }
}
