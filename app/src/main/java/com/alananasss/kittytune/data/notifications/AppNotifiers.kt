package com.alananasss.kittytune.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.messages.MessagesNotifier
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Foreground watcher for direct messages and SoundCloud activities:
 * keeps unread counters fresh for UI badges and posts system notifications
 * when the user enabled them and granted notification permission.
 */
object AppNotifiers {
    private const val CHANNEL_MESSAGES = "kittytune_messages"
    private const val CHANNEL_ACTIVITIES = "kittytune_activities"
    private const val POLL_MS = 45_000L

    private val seenConversations = HashMap<String, String>()
    private var messagesSeeded = false
    private var newestActivityMs = 0L
    private var activitiesSeeded = false
    private var notifIdCounter = 10_000

    suspend fun run(context: Context, currentUserIdProvider: () -> Long) {
        val appContext = context.applicationContext
        val prefs = PlayerPreferences(appContext)
        ensureChannels(appContext)
        while (true) {
            val myId = currentUserIdProvider()
            if (!messagingAvailable(myId)) {
                messagesSeeded = false
                seenConversations.clear()
                activitiesSeeded = false
                newestActivityMs = 0L
                delay(POLL_MS)
                continue
            }
            runCatching { checkMessages(appContext, prefs, myId) }
            runCatching { checkActivities(appContext, prefs) }
            delay(POLL_MS)
        }
    }

    private suspend fun checkMessages(context: Context, prefs: PlayerPreferences, myId: Long) {
        val api = RetrofitClient.create(context)
        val unread = withContext(Dispatchers.IO) { api.getUnreadConversations() }.collection.orEmpty()
        MessagesRepository.setUnread(
            unread.distinctBy { it.id?.trim()?.takeIf(String::isNotEmpty) ?: System.identityHashCode(it).toString() }.size
        )
        val fresh = unread.mapNotNull { c ->
            val id = c.id ?: return@mapNotNull null
            val last = c.lastMessage ?: return@mapNotNull null
            val urn = last.urn ?: return@mapNotNull null
            val senderId = (last.senderUrn ?: last.sender?.urn)?.substringAfterLast(':')?.toLongOrNull()
            if (seenConversations[id] == urn || senderId == myId) null else Triple(id, c, last)
        }
        unread.forEach { c -> c.id?.let { id -> c.lastMessage?.urn?.let { seenConversations[id] = it } } }
        if (!messagesSeeded) {
            messagesSeeded = true
            return
        }
        if (!prefs.getMessageNotificationsEnabled() || !canPostNotifications(context)) return
        val open = MessagesNotifier.openConversation.value
        val locCtx = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
        fresh.forEach { (id, conversation, last) ->
            val sender = last.sender ?: conversation.between.orEmpty().firstOrNull { it.urn?.endsWith(":$myId") == false }
            val otherId = sender?.urn?.substringAfterLast(':')
            if (open != null && (open == id || open == otherId)) return@forEach
            val name = sender?.username?.takeIf { it.isNotBlank() } ?: locCtx.getString(R.string.messages_title)
            val body = if (prefs.getMessageNotificationPreview()) {
                MessagesNotifier.previewOf(last.content.orEmpty(), locCtx)
            } else {
                locCtx.getString(R.string.messages_notification_hidden)
            }
            postNotification(context, CHANNEL_MESSAGES, name, body)
        }
    }

    private suspend fun checkActivities(context: Context, prefs: PlayerPreferences) {
        NotificationsRepository.refreshUnread()
        if (!prefs.getActivityNotificationsEnabled() || !canPostNotifications(context)) {
            activitiesSeeded = false
            return
        }
        val newest = NotificationsRepository.page(first = 10).items
        val top = newest.maxOfOrNull { it.createdAtMs } ?: return
        if (!activitiesSeeded) {
            activitiesSeeded = true
            newestActivityMs = maxOf(top, prefs.getActivitiesSeenAt())
            return
        }
        val fresh = newest.filter { it.createdAtMs > newestActivityMs }.sortedBy { it.createdAtMs }
        newestActivityMs = maxOf(newestActivityMs, top)
        if (fresh.isEmpty() || ActivityNotifier.feedOpen.value || !prefs.getActivityNotificationsEnabled() || !canPostNotifications(context)) return
        val kinds = prefs.getActivityNotificationKinds()
        fresh.filter { it.kind.filter().name in kinds }.takeLast(4).forEach { activity ->
            val body = buildString {
                append(activity.sentence(context))
                activity.comment?.body?.takeIf { it.isNotBlank() }?.let { append(": ").append(it.take(120)) }
            }
            postNotification(context, CHANNEL_ACTIVITIES, activity.actor.username, body)
        }
    }

    private fun canPostNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val locCtx = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MESSAGES, locCtx.getString(R.string.messages_title), NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIVITIES, locCtx.getString(R.string.notifications_title), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun postNotification(context: Context, channelId: String, title: String, text: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            channelId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifIdCounter++, notification) }
    }
}
