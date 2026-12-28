package com.alananasss.kittytune.data.notifications

import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.utils.LocaleUtils
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

enum class ActivityFilter(val apiValue: String?) {
    ALL(null), LIKE("LIKE"), REPOST("REPOST"), FOLLOW("FOLLOW"), COMMENT("COMMENT"), REACTION("REACTION")
}

enum class ActivityKind {
    TRACK_LIKE, TRACK_REPOST, PLAYLIST_LIKE, PLAYLIST_REPOST, FOLLOW, COMMENT, MENTION, REACTION
}

data class ActivityActor(
    val id: Long,
    val username: String,
    val permalink: String?,
    val avatarUrl: String?,
    val verified: Boolean,
    val followed: Boolean,
)

data class ActivityTarget(
    val urn: String,
    val title: String,
    val artworkUrl: String?,
) {
    val id: Long? get() = urn.substringAfterLast(':').toLongOrNull()
    val isPlaylist: Boolean get() = urn.contains(":playlists:")
}

data class ActivityComment(val body: String, val trackTimeMs: Long?)

data class Activity(
    val kind: ActivityKind,
    val createdAtMs: Long,
    val actor: ActivityActor,
    val target: ActivityTarget?,
    val comment: ActivityComment? = null,
    val reaction: String? = null,
    val reactionCount: Int = 0,
) {
    val key: String get() = "$kind:${actor.id}:${target?.urn}:$createdAtMs"
}

data class ActivityPage(val items: List<Activity>, val startCursor: String?, val endCursor: String?, val hasNext: Boolean)

data class NotificationPreference(val key: String, val mail: Boolean?, val mobile: Boolean?)

fun ActivityKind.filter(): ActivityFilter = when (this) {
    ActivityKind.TRACK_LIKE, ActivityKind.PLAYLIST_LIKE -> ActivityFilter.LIKE
    ActivityKind.TRACK_REPOST, ActivityKind.PLAYLIST_REPOST -> ActivityFilter.REPOST
    ActivityKind.FOLLOW -> ActivityFilter.FOLLOW
    ActivityKind.COMMENT, ActivityKind.MENTION -> ActivityFilter.COMMENT
    ActivityKind.REACTION -> ActivityFilter.REACTION
}

fun Activity.sentence(context: Context = KittyTuneApp.instance): String {
    val locCtx = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
    val title = target?.title.orEmpty()
    return when (kind) {
        ActivityKind.TRACK_LIKE -> locCtx.getString(R.string.activity_liked_track, title)
        ActivityKind.TRACK_REPOST -> locCtx.getString(R.string.activity_reposted_track, title)
        ActivityKind.PLAYLIST_LIKE -> locCtx.getString(R.string.activity_liked_playlist, title)
        ActivityKind.PLAYLIST_REPOST -> locCtx.getString(R.string.activity_reposted_playlist, title)
        ActivityKind.FOLLOW -> locCtx.getString(R.string.activity_followed)
        ActivityKind.COMMENT -> locCtx.getString(R.string.activity_commented, title)
        ActivityKind.MENTION -> locCtx.getString(R.string.activity_mentioned, title)
        ActivityKind.REACTION -> locCtx.getString(R.string.activity_reacted, reactionEmoji(reaction), title)
    }
}

/** The emoji of a reaction, which SoundCloud gives by its code points; the names are for older ones. */
fun reactionEmoji(reaction: String?): String {
    com.alananasss.kittytune.ui.player.emojiOfReaction(reaction)?.let { return it }
    val r = reaction.orEmpty().lowercase()
    return when {
        "fire" in r -> "\uD83D\uDD25"
        "love" in r || "heart" in r -> "\u2764\uFE0F"
        "clap" in r -> "\uD83D\uDC4F"
        "laugh" in r || "lol" in r -> "\uD83D\uDE02"
        "wow" in r || "surprise" in r -> "\uD83D\uDE2E"
        "sad" in r || "cry" in r -> "\uD83D\uDE22"
        "100" in r -> "\uD83D\uDCAF"
        "like" in r -> "\uD83D\uDC4D"
        else -> "\u2728"
    }
}

object ActivityNotifier {
    val feedOpen = MutableStateFlow(false)
}

object NotificationsRepository {
    private val api by lazy { RetrofitClient.create(KittyTuneApp.instance) }
    private val prefs by lazy { PlayerPreferences(KittyTuneApp.instance) }

    private val _unread = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unread.asStateFlow()

    private val QUERY = """fragment Actor on User {
  urn
  username
  permalink
  userAvatarUrlTemplate
  verified
  followed
}

fragment TrackTarget on Track {
  urn
  title
  artworkUrlTemplate
}

fragment PlaylistTarget on Playlist {
  urn
  playlistTitle:title
  artworkUrlTemplate
}

fragment TrackActivity on Activity {
  __typename
  createdAtTimestamp
  target {
    ...TrackTarget
  }
  actor {
    ...Actor
  }
}

fragment PlRepostActivity on PlaylistRepostActivity {
  __typename
  createdAtTimestamp
  target {
    ...PlaylistTarget
  }
  actor {
    ...Actor
  }
}

fragment PlLikeActivity on PlaylistLikeActivity {
  __typename
  createdAtTimestamp
  target {
    ...PlaylistTarget
  }
  actor {
    ...Actor
  }
}

fragment CommentActivity on TrackCommentActivity {
  __typename
  createdAtTimestamp
  target {
    urn
    body
    trackTime
    track {
      ...TrackTarget
    }
    reactions {
      userReaction
    }
  }
  actor {
    ...Actor
  }
  commentType
}

fragment FollowActivity on UserFollowActivity {
  __typename
  createdAtTimestamp
  actor {
    ...Actor
  }
}

fragment ReactionActivity on TrackReactionActivity {
  __typename
  ...TrackActivity
  reaction
  totalDistinctUserReactions
}

query myActivities(${'$'}input: MyActivitiesInput) {
  myActivities(input: ${'$'}input) {
    activities {
      ...TrackActivity
      ...PlRepostActivity
      ...PlLikeActivity
      ...FollowActivity
      ...CommentActivity
      ...ReactionActivity
    }
    pageInfo {
      startCursor
      endCursor
      hasNextPage
    }
  }
}"""

    private val COUNT_QUERY = "query getActivitiesCount(${'$'}input: ActivitiesCountInput) {\n  activitiesCount(input: ${'$'}input)\n}"

    private suspend fun graphQl(query: String, input: JsonObject): JsonObject {
        val body = JsonObject().apply {
            addProperty("query", query)
            add("variables", JsonObject().apply { add("input", input) })
        }
        return api.postGraphQlJson(body)
    }

    private fun JsonObject.str(name: String): String? = get(name)?.takeIf { !it.isJsonNull }?.asString
    private fun JsonObject.obj(name: String): JsonObject? = get(name)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun avatar(template: String?): String? = template?.replace("{size}", "t200x200")
    private fun artwork(template: String?): String? = template?.replace("{size}", "t300x300")

    private fun parse(a: JsonObject): Activity? {
        val actorJson = a.obj("actor") ?: return null
        val actor = ActivityActor(
            id = actorJson.str("urn")?.substringAfterLast(':')?.toLongOrNull() ?: return null,
            username = actorJson.str("username").orEmpty(),
            permalink = actorJson.str("permalink"),
            avatarUrl = avatar(actorJson.str("userAvatarUrlTemplate")),
            verified = actorJson.get("verified")?.takeIf { !it.isJsonNull }?.asBoolean == true,
            followed = actorJson.get("followed")?.takeIf { !it.isJsonNull }?.asBoolean == true,
        )
        val at = a.get("createdAtTimestamp")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
        val t = a.obj("target")
        fun trackOrPlaylist(o: JsonObject?): ActivityTarget? = o?.str("urn")?.let { urn ->
            ActivityTarget(urn, o.str("title") ?: o.str("playlistTitle").orEmpty(), artwork(o.str("artworkUrlTemplate")))
        }
        return when (a.str("__typename")) {
            "TrackLikeActivity" -> Activity(ActivityKind.TRACK_LIKE, at, actor, trackOrPlaylist(t))
            "TrackRepostActivity" -> Activity(ActivityKind.TRACK_REPOST, at, actor, trackOrPlaylist(t))
            "PlaylistLikeActivity" -> Activity(ActivityKind.PLAYLIST_LIKE, at, actor, trackOrPlaylist(t))
            "PlaylistRepostActivity" -> Activity(ActivityKind.PLAYLIST_REPOST, at, actor, trackOrPlaylist(t))
            "UserFollowActivity" -> Activity(ActivityKind.FOLLOW, at, actor, null)
            "TrackCommentActivity" -> Activity(
                if (a.str("commentType") == "MENTION") ActivityKind.MENTION else ActivityKind.COMMENT,
                at, actor, trackOrPlaylist(t?.obj("track")),
                comment = ActivityComment(t?.str("body").orEmpty(), t?.get("trackTime")?.takeIf { !it.isJsonNull }?.asLong),
            )
            "TrackReactionActivity" -> Activity(
                ActivityKind.REACTION, at, actor, trackOrPlaylist(t),
                reaction = a.str("reaction"),
                reactionCount = a.get("totalDistinctUserReactions")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
            )
            else -> null
        }
    }

    suspend fun page(filter: ActivityFilter = ActivityFilter.ALL, after: String? = null, first: Int = 30): ActivityPage = withContext(Dispatchers.IO) {
        val input = JsonObject().apply {
            addProperty("first", first)
            if (after != null) addProperty("after", after) else add("after", com.google.gson.JsonNull.INSTANCE)
            if (filter.apiValue != null) addProperty("typeFilter", filter.apiValue) else add("typeFilter", com.google.gson.JsonNull.INSTANCE)
        }
        val root = graphQl(QUERY, input).obj("data")?.obj("myActivities") ?: error("No activities")
        val items = root.getAsJsonArray("activities")?.mapNotNull { e -> e.takeIf { it.isJsonObject }?.asJsonObject?.let(::parse) }.orEmpty()
        val info = root.obj("pageInfo")
        ActivityPage(items, info?.str("startCursor"), info?.str("endCursor"), info?.get("hasNextPage")?.asBoolean == true)
    }

    suspend fun refreshUnread(): Int = withContext(Dispatchers.IO) {
        val seen = prefs.getActivitiesSeenCursor()
        if (seen.isNullOrBlank()) return@withContext _unread.value
        val input = JsonObject().apply { addProperty("first", 20); addProperty("after", seen) }
        val count = runCatching { graphQl(COUNT_QUERY, input).obj("data")?.get("activitiesCount")?.asInt }.getOrNull()
        if (count != null) _unread.value = count
        _unread.value
    }

    fun markSeen(startCursor: String?, newestAtMs: Long) {
        if (!startCursor.isNullOrBlank()) prefs.setActivitiesSeenCursor(startCursor)
        if (newestAtMs > prefs.getActivitiesSeenAt()) prefs.setActivitiesSeenAt(newestAtMs)
        _unread.value = 0
    }

    val PREFERENCE_ORDER = listOf(
        "likes", "reposts", "follows", "comments", "messages",
        "newContent", "recommendations", "productUpdates", "surveys", "tips", "newsletters",
    )

    suspend fun preferences(): List<NotificationPreference>? = withContext(Dispatchers.IO) {
        val json = runCatching { api.getNotificationPreferences() }.getOrNull() ?: return@withContext null
        PREFERENCE_ORDER.mapNotNull { key ->
            json.obj(key)?.let { o ->
                NotificationPreference(
                    key,
                    o.get("mail")?.takeIf { !it.isJsonNull }?.asBoolean,
                    o.get("mobile")?.takeIf { !it.isJsonNull }?.asBoolean,
                )
            }
        }
    }

    suspend fun savePreferences(all: List<NotificationPreference>): Boolean = withContext(Dispatchers.IO) {
        val body = JsonObject()
        all.forEach { p ->
            body.add(p.key, JsonObject().apply {
                p.mail?.let { addProperty("mail", it) }
                p.mobile?.let { addProperty("mobile", it) }
            })
        }
        runCatching { api.updateNotificationPreferences(body).isSuccessful }.getOrDefault(false)
    }
}
