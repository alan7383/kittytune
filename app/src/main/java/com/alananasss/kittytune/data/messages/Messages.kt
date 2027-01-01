package com.alananasss.kittytune.data.messages

import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.utils.AppUtils
import com.alananasss.kittytune.utils.LocaleUtils
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// ── Wire models ─────────────────────────────────────────────────────────────────────────────────────

data class ApiHref(val href: String? = null)
data class ApiLinks(val next: ApiHref? = null)

data class ApiMessageUser(
    val urn: String? = null,
    val permalink: String? = null,
    val username: String? = null,
    @SerializedName("avatar_url") val avatarUrl: String? = null,
    @SerializedName("avatar_url_template") val avatarUrlTemplate: String? = null,
    @SerializedName("followers_count") val followersCount: Int = 0,
    @SerializedName("tracks_count") val tracksCount: Int = 0,
    val verified: Boolean = false,
    @SerializedName("is_pro") val isPro: Boolean = false,
    val city: String? = null,
    @SerializedName("country_code") val countryCode: String? = null,
)

data class ApiMessage(
    val urn: String? = null,
    val content: String? = null,
    @SerializedName("conversation_id") val conversationId: String? = null,
    val sender: ApiMessageUser? = null,
    @SerializedName("sender_urn") val senderUrn: String? = null,
    @SerializedName("sender_type") val senderType: String? = null,
    @SerializedName("sent_at") val sentAt: String? = null,
)

data class ApiConversation(
    val id: String? = null,
    @SerializedName("last_message") val lastMessage: ApiMessage? = null,
    val read: Boolean = true,
    val between: List<ApiMessageUser>? = null,
    @SerializedName("started_at") val startedAt: String? = null,
)

data class ApiConversationPage(val collection: List<ApiConversation>? = null, @SerializedName("_links") val links: ApiLinks? = null)
data class ApiMessagePage(val collection: List<ApiMessage>? = null, @SerializedName("_links") val links: ApiLinks? = null)
data class ApiSendMessage(val contents: String)
data class ApiMessageSent(val urn: String? = null)
data class ApiReadStatus(val read: Boolean = true)
data class ApiCanSend(@SerializedName("send_allowed") val sendAllowed: Boolean = false, val reason: String? = null)
data class ApiPrivacy(@SerializedName("allows_messages_from_unfollowed_users") val allowsMessagesFromAnyone: Boolean = true)
data class ApiConversationSettings(val privacy: ApiPrivacy? = null)

// ── App models ──────────────────────────────────────────────────────────────────────────────────────

data class MessageUser(
    val id: Long,
    val username: String,
    val avatarUrl: String?,
    val permalink: String?,
    val verified: Boolean,
    val followersCount: Int,
) {
    val profileNavId: String get() = "profile:$id"
}

data class ChatMessage(
    val urn: String,
    val text: String,
    val conversationId: String?,
    val senderId: Long?,
    val sentAtMs: Long,
    val pending: Boolean = false,
    val failed: Boolean = false,
)

data class Conversation(
    val id: String,
    val other: MessageUser?,
    val lastMessage: ChatMessage?,
    val read: Boolean,
)

data class Page<T>(val items: List<T>, val next: String?)

sealed interface MessageAttachment {
    val url: String
    data class Song(override val url: String, val track: Track) : MessageAttachment
    data class Set(override val url: String, val playlist: Playlist) : MessageAttachment
    data class Person(override val url: String, val user: User) : MessageAttachment
}

sealed interface MessagePart {
    data class Words(val text: String) : MessagePart
    data class SoundCloudLink(val url: String) : MessagePart
}

sealed interface SendResult {
    data class Sent(val urn: String?) : SendResult
    data object NotAllowed : SendResult
    data object Failed : SendResult
}

fun messagingAvailable(currentUserId: Long): Boolean {
    if (currentUserId == 0L) return false
    val tokenManager = TokenManager(KittyTuneApp.instance)
    return !tokenManager.isGuestMode() && tokenManager.hasAccessToken()
}

object MessagesNotifier {
    /** The conversation currently open on screen ("me:them" or other user id). */
    val openConversation = MutableStateFlow<String?>(null)

    fun previewOf(text: String, context: Context = KittyTuneApp.instance): String {
        val locCtx = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
        val words = MessagesRepository.LINK.replace(text, "").trim()
        val hasLink = MessagesRepository.LINK.containsMatchIn(text)
        return when {
            words.isNotEmpty() && hasLink -> "$words  \uD83D\uDD17"
            words.isNotEmpty() -> words
            hasLink -> locCtx.getString(R.string.messages_shared_link)
            else -> ""
        }
    }
}

object MessagesRepository {
    private val api by lazy { RetrofitClient.create(KittyTuneApp.instance) }
    private val gson = AppUtils.gson

    val LINK = Regex("(?:https?://)?(?:www\\.|m\\.|on\\.)?soundcloud\\.com\\b/[a-zA-Z0-9:_/?=#&%;.-]+", RegexOption.IGNORE_CASE)

    private val _unread = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unread.asStateFlow()

    private val attachments = ConcurrentHashMap<String, MessageAttachment>()
    private val unresolvable = ConcurrentHashMap.newKeySet<String>()

    private fun idOf(urn: String?): Long? = urn?.substringAfterLast(':')?.toLongOrNull()

    private fun ApiMessageUser.toUser(): MessageUser? {
        val id = idOf(urn) ?: return null
        return MessageUser(
            id = id,
            username = username?.takeIf { it.isNotBlank() } ?: permalink.orEmpty(),
            avatarUrl = avatarUrl,
            permalink = permalink,
            verified = verified,
            followersCount = followersCount,
        )
    }

    private fun parseTime(raw: String?): Long = raw?.let {
        runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
            ?: runCatching { java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss Z", java.util.Locale.US).parse(it)?.time }.getOrNull()
    } ?: 0L

    private fun ApiMessage.toMessage(): ChatMessage = ChatMessage(
        urn = urn ?: "local:${System.nanoTime()}",
        text = content.orEmpty(),
        conversationId = conversationId,
        senderId = idOf(senderUrn ?: sender?.urn),
        sentAtMs = parseTime(sentAt),
    )

    private fun ApiConversation.toConversation(myId: Long): Conversation? {
        val id = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val people = between.orEmpty().mapNotNull { it.toUser() }
        val other = people.firstOrNull { it.id != myId }
            ?: lastMessage?.sender?.toUser()?.takeIf { it.id != myId }
        return Conversation(id, other, lastMessage?.toMessage(), read)
    }

    /**
     * Collapses duplicate conversations sharing the same [Conversation.id] (SoundCloud's
     * `/conversations` endpoint can return duplicate entries in a collection for some accounts),
     * keeping the freshest message and preserving unread state.
     */
    internal fun deduplicateConversations(items: List<Conversation>): List<Conversation> {
        if (items.size <= 1) return items
        val byId = LinkedHashMap<String, Conversation>(items.size)
        for (item in items) {
            val existing = byId[item.id]
            if (existing == null) {
                byId[item.id] = item
            } else {
                val existingTs = existing.lastMessage?.sentAtMs ?: 0L
                val incomingTs = item.lastMessage?.sentAtMs ?: 0L
                val keep = when {
                    incomingTs > existingTs -> item
                    incomingTs < existingTs -> existing
                    !item.read && existing.read -> item
                    else -> existing
                }
                byId[item.id] = if (keep.read && (!existing.read || !item.read)) keep.copy(read = false) else keep
            }
        }
        return byId.values.toList()
    }

    /** Collapses duplicate messages sharing the same [ChatMessage.urn], preserving list order. */
    internal fun deduplicateMessages(items: List<ChatMessage>): List<ChatMessage> {
        if (items.size <= 1) return items
        return items.distinctBy { it.urn }
    }

    internal fun mapConversationsPage(page: ApiConversationPage, myId: Long): Page<Conversation> {
        val items = deduplicateConversations(page.collection.orEmpty().mapNotNull { it.toConversation(myId) })
        return Page(items, page.links?.next?.href)
    }

    internal fun mapMessagesPage(page: ApiMessagePage): Page<ChatMessage> =
        Page(deduplicateMessages(page.collection.orEmpty().map { it.toMessage() }), page.links?.next?.href)

    suspend fun conversations(myId: Long, next: String? = null): Page<Conversation> = withContext(Dispatchers.IO) {
        val page = if (next != null) api.getConversationsPage(next) else api.getConversations(limit = 30)
        mapConversationsPage(page, myId)
    }

    internal fun setUnread(count: Int) { _unread.value = count }

    suspend fun refreshUnread(): Int {
        val count = withContext(Dispatchers.IO) {
            runCatching {
                api.getUnreadConversations().collection.orEmpty()
                    .distinctBy { it.id?.trim()?.takeIf(String::isNotEmpty) ?: System.identityHashCode(it).toString() }
                    .size
            }.getOrNull()
        } ?: return _unread.value
        _unread.value = count
        return count
    }

    suspend fun messages(conversation: String, next: String? = null): Page<ChatMessage> = withContext(Dispatchers.IO) {
        val page = if (next != null) api.getMessagesPage(next) else api.getMessages(conversation, limit = 30)
        mapMessagesPage(page)
    }

    /** Every message newer than the [known] ones, over as many pages as that takes. */
    suspend fun messagesSince(conversation: String, known: Set<String>): List<ChatMessage> =
        collectUpdates(known, { it.urn }) { next -> messages(conversation, next) }

    suspend fun send(conversation: String, text: String): SendResult = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val response = api.sendConversationMessage(conversation, ApiSendMessage(text))
            when {
                response.isSuccessful -> SendResult.Sent(response.body()?.urn)
                response.errorBody()?.string()?.contains("privacy", ignoreCase = true) == true -> SendResult.NotAllowed
                else -> SendResult.Failed
            }
        }.getOrDefault(SendResult.Failed)
    }

    /** Whether SoundCloud took it: a refusal or a lost connection leaves the conversation unread there. */
    suspend fun markRead(conversationId: String): Boolean {
        val marked = withContext(Dispatchers.IO) {
            runCatchingCancellable { api.markConversationRead(conversationId, ApiReadStatus(true)).isSuccessful }.getOrDefault(false)
        }
        if (marked) refreshUnread()
        return marked
    }

    suspend fun canSend(userId: Long): Boolean? = withContext(Dispatchers.IO) {
        runCatching { api.canSendMessage(userId).sendAllowed }.getOrNull()
    }

    suspend fun user(userId: Long): MessageUser? = withContext(Dispatchers.IO) {
        runCatching { api.getUser(userId) }.getOrNull()?.let {
            MessageUser(it.id, it.username.orEmpty(), it.avatarUrl, it.permalink, it.verified, it.followersCount)
        }
    }

    suspend fun allowsMessagesFromAnyone(): Boolean? = withContext(Dispatchers.IO) {
        runCatching { api.getConversationSettings().privacy?.allowsMessagesFromAnyone }.getOrNull()
    }

    suspend fun setAllowsMessagesFromAnyone(allow: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching { api.updateConversationSettings(ApiConversationSettings(ApiPrivacy(allow))).isSuccessful }.getOrDefault(false)
    }

    fun parts(text: String): List<MessagePart> {
        val out = ArrayList<MessagePart>()
        var at = 0
        for (m in LINK.findAll(text)) {
            val before = text.substring(at, m.range.first).trim()
            if (before.isNotEmpty()) out += MessagePart.Words(before)
            out += MessagePart.SoundCloudLink(m.value.trimEnd('.', ',', ';'))
            at = m.range.last + 1
        }
        val rest = text.substring(at).trim()
        if (rest.isNotEmpty()) out += MessagePart.Words(rest)
        return out
    }

    fun cachedAttachment(url: String): MessageAttachment? = attachments[url]

    suspend fun attachment(url: String): MessageAttachment? {
        attachments[url]?.let { return it }
        if (url in unresolvable) return null
        val result = withContext(Dispatchers.IO) {
            runCatchingCancellable { retryTransient {
                var full = if (url.startsWith("http", ignoreCase = true)) url else "https://$url"
                if (full.contains("on.soundcloud.com", ignoreCase = true)) full = unshorten(full)
                val urlToken = com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.extractFromUrl(full)
                val clean = com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.sanitizeResolveUrl(full)
                val obj = api.resolveUrl(clean)
                when (obj.get("kind")?.asString) {
                    "track" -> MessageAttachment.Song(url, gson.fromJson(obj, Track::class.java))
                    "playlist", "album" -> {
                        val pl = gson.fromJson(obj, Playlist::class.java)
                        com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.remember(pl.id, pl.secretToken ?: urlToken)
                        com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.rememberFromPlaylist(pl)
                        MessageAttachment.Set(url, pl)
                    }
                    "user" -> MessageAttachment.Person(url, gson.fromJson(obj, User::class.java))
                    else -> null
                }
            } }
        }
        val found = result.getOrNull()
        // Offline is not "no such link": the preview is looked up again the next time the message shows.
        if (found != null) attachments[url] = found else if (result.exceptionOrNull() !is java.io.IOException) unresolvable += url
        return found
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        runCatching(block).onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

    private val redirectClient by lazy {
        okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(java.time.Duration.ofSeconds(10)).build()
    }

    private fun unshorten(url: String): String {
        val request = okhttp3.Request.Builder().url(url).head().build()
        return redirectClient.newCall(request).execute().use { it.header("Location") } ?: url
    }
}
