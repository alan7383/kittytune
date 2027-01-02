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
import com.alananasss.kittytune.data.AccountBlocks
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.messages.MessagesNotifier
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.ui.profile.releaseNoticesOf
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** "Just released: Habits", the words under the artist's name. */
internal fun ReleaseNews.sentence(context: Context): String {
    val words = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
    return if (alone) words.getString(R.string.release_notification_one, lead.title)
    else words.getString(R.string.release_notification_more, releases.size, lead.title)
}

/**
 * Foreground watcher for direct messages and SoundCloud activities:
 * keeps unread counters fresh for UI badges and posts system notifications
 * when the user enabled them and granted notification permission.
 */
object AppNotifiers {
    /** Where a click on the notification leads, in the ids of PlayerViewModel.navigateToPlaylistId. */
    const val EXTRA_OPENS = "kittytune_opens"
    private const val CHANNEL_MESSAGES = "kittytune_messages"
    private const val CHANNEL_ACTIVITIES = "kittytune_activities"
    private const val CHANNEL_RELEASES = "kittytune_releases"
    private const val POLL_MS = 45_000L
    /** With the app off screen, each look wakes the phone and its radio for it. */
    private const val AWAY_POLL_MS = 3 * 60_000L
    private const val RELEASES_MS = 5 * 60_000L

    private val seenConversations = HashMap<String, String>()
    private var messagesSeeded = false
    private var newestActivityMs = 0L
    private var activitiesSeeded = false
    private var notifIdCounter = 10_000
    private var releasesAt = 0L
    private var releaseWatch: ReleaseWatch? = null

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
                rest()
                continue
            }
            runCatching { checkMessages(appContext, prefs, myId) }
            runCatching { checkActivities(appContext, prefs) }
            if (android.os.SystemClock.elapsedRealtime() - releasesAt >= RELEASES_MS) {
                releasesAt = android.os.SystemClock.elapsedRealtime()
                runCatching { checkReleases(appContext, myId) }
            }
            rest()
        }
    }

    /** Until the next look: at once when the app comes back after a while. */
    private suspend fun rest() {
        kotlinx.coroutines.withTimeoutOrNull(AWAY_POLL_MS) {
            delay(POLL_MS)
            com.alananasss.kittytune.data.sync.ConnectManager.visible.first { it }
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
            if (seenConversations[id] == urn || senderId == myId || AccountBlocks.isBlocked(senderId)) null else Triple(id, c, last)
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
        fresh.filter { it.kind.filter().name in kinds && !AccountBlocks.isBlocked(it.actor.id) }.takeLast(4).forEach { activity ->
            val body = buildString {
                append(activity.sentence(context))
                activity.comment?.body?.takeIf { it.isNotBlank() }?.let { append(": ").append(it.take(120)) }
            }
            postNotification(context, CHANNEL_ACTIVITIES, activity.actor.username, body)
        }
    }

    /** Also run by [ReleaseCheckJob] while the app is closed, with [myId] 0: the account is then asked for. */
    internal suspend fun checkReleases(context: Context, myId: Long = 0L) {
        val prefs = PlayerPreferences(context)
        val api = RetrofitClient.create(context)
        val watch = synchronized(this) {
            releaseWatch ?: ReleaseWatch(
                page = { next -> if (next == null) api.getMyStream(limit = 20) else api.getStreamNextPage(next) },
                level = { api.releaseNoticesOf(it) },
                listened = { runCatching { api.getListenedTracks().use { listenedArtists(it.charStream()) } }.getOrNull() },
                load = prefs::getReleasesSeen,
                save = prefs::setReleasesSeen,
            ).also { releaseWatch = it }
        }
        if (!prefs.getActivityNotificationsEnabled() || !prefs.getReleaseNotificationsEnabled() || !canPostNotifications(context)) {
            return watch.forget()
        }
        val session = TokenManager(context)
        if (session.isGuestMode() || !session.hasAccessToken()) return
        val news = withContext(Dispatchers.IO) { watch.check(if (myId > 0L) myId else api.getMePreferMobile().id) }
        if (news.isEmpty()) return
        ensureChannels(context)
        news.forEach { postNotification(context, CHANNEL_RELEASES, it.lead.artist, it.sentence(context), it.destination) }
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
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RELEASES, locCtx.getString(R.string.notifications_filter_releases), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun postNotification(context: Context, channelId: String, title: String, text: String, opens: String? = null) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (opens != null) putExtra(EXTRA_OPENS, opens)
        }
        val pi = PendingIntent.getActivity(
            context,
            // One request code each, or the last notification would decide where they all lead.
            opens?.hashCode() ?: channelId.hashCode(),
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
