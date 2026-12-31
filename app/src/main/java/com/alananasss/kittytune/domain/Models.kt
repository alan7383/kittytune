package com.alananasss.kittytune.domain

import com.alananasss.kittytune.data.network.LongIdAdapter
import com.alananasss.kittytune.data.network.UserBadgesAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName

data class LikerCollection(val collection: List<User>, val next_href: String?)
data class ReposterCollection(val collection: List<User>, val next_href: String?)
data class InPlaylistCollection(val collection: List<Playlist>, val next_href: String?)
data class ChartsResponse(val collection: List<ChartItem>, val next_href: String?)
data class ChartItem(val track: Track?, val score: Double?)
data class StreamResponse(val collection: List<StreamItem>, val next_href: String?)
data class StreamItem(
    val type: String,
    val track: Track?,
    val playlist: Playlist?,
    val user: User?,
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("created_at") val createdAt: String?
)

data class CaptionedRepostItem(
    val reposter: User,
    val track: Track,
    val caption: String? = null,
    @SerializedName("created_at") val createdAt: String? = null
)

data class CommentCollection(val collection: List<Comment>, val next_href: String?)

data class Comment(
    val id: Long,
    val body: String,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("timestamp") val trackTimestamp: Long?,
    val user: User?,

    val track: Track? = null,

    @SerializedName("likes_count", alternate = ["favoritings_count"]) val _likesCount: Int? = null,
    @SerializedName("reaction_stats") val reactionStats: ReactionStats? = null,
    @SerializedName("user_favorite") val isLiked: Boolean = false,

    @SerializedName("replies") val replies: List<Comment>? = null,
    val isLikedByCreator: Boolean = false,
    val creatorArtworkUrl: String? = null,
    val creatorUsername: String? = null,

    /** Removed by the signed-in person, but kept in the list because others answered it. */
    val isDeleted: Boolean = false,
    val repliesTotal: Int = 0,
    /** Where the next page of replies starts: null when there is none, empty for the first page. */
    val repliesCursor: String? = null
) {
    val likesCount: Int
        get() {
            if (_likesCount != null) return _likesCount
            return reactionStats?.counts?.sumOf { it.count } ?: 0
        }

    fun copy(
        isLiked: Boolean = this.isLiked,
        likesCount: Int = this.likesCount,
        replies: List<Comment>? = this.replies,
        isLikedByCreator: Boolean = this.isLikedByCreator,
        creatorArtworkUrl: String? = this.creatorArtworkUrl,
        creatorUsername: String? = this.creatorUsername,
        isDeleted: Boolean = this.isDeleted,
        repliesTotal: Int = this.repliesTotal,
        repliesCursor: String? = this.repliesCursor,
    ): Comment {
        return Comment(
            id = this.id,
            body = this.body,
            createdAt = this.createdAt,
            trackTimestamp = this.trackTimestamp,
            user = this.user,
            track = this.track,
            _likesCount = likesCount,
            reactionStats = null,
            isLiked = isLiked,
            replies = replies,
            isLikedByCreator = isLikedByCreator,
            creatorArtworkUrl = creatorArtworkUrl,
            creatorUsername = creatorUsername,
            isDeleted = isDeleted,
            repliesTotal = repliesTotal,
            repliesCursor = repliesCursor,
        )
    }
}

data class ActivitiesResponse(val collection: List<ActivityItem>, val next_href: String?)

data class ActivityItem(
    val type: String,
    @SerializedName("created_at") val createdAt: String,
    val user: User?,
    val track: Track?,
    val playlist: Playlist?,
    val comment: Comment?,
    @SerializedName("caption") val caption: String? = null
)


data class InboxCollection(
    val collection: List<InboxConversation>,
    @SerializedName("_links") val links: Map<String, Link>? = null
)

data class Link(
    val href: String?
)

data class InboxConversation(
    val id: String,
    @SerializedName("last_message") val lastMessage: InboxMessage,
    @SerializedName("read") val isRead: Boolean,
    @SerializedName("between") val betweenUsers: List<ConversationParticipant>
) {
    fun getOtherParticipant(myUrn: String): ConversationParticipant? {
        return betweenUsers.find { !it.matches(myUrn) }
    }

    fun getOtherUserUrn(myUrn: String): String? {
        return getOtherParticipant(myUrn)?.let { it.urn ?: "soundcloud:users:${it.id}" }
            ?: run {
                val myId = myUrn.removePrefix("soundcloud:users:")
                id.split(":").find { it != myId }?.let { "soundcloud:users:$it" }
            }
    }

    fun getOtherUsername(myUrn: String): String? {
        return getOtherParticipant(myUrn)?.username ?: "SoundCloud User"
    }

    fun getOtherAvatar(myUrn: String): String? {
        return getOtherParticipant(myUrn)?.avatarUrl
    }
}

data class ConversationParticipant(
    val id: Long? = null,
    @SerializedName("urn") val urn: String? = null,
    val permalink: String?,
    val username: String?,
    @SerializedName("avatar_url") val avatarUrl: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("followers_count") val followersCount: Long = 0,
    @SerializedName("followings_count") val followingsCount: Long = 0,
    val verified: Boolean = false,
    @SerializedName("is_pro") val isPro: Boolean = false,
    val city: String? = null,
    val country: String? = null
) {
    fun matches(myUrn: String): Boolean {
        val normalizedMyUrn = myUrn.removePrefix("soundcloud:users:")
        if (id != null && id.toString() == normalizedMyUrn) return true
        if (urn != null && urn.removePrefix("soundcloud:users:") == normalizedMyUrn) return true
        return false
    }
}

data class MessageCollection(
    val collection: List<InboxMessage>,
    @SerializedName("_links") val links: Map<String, Link>? = null
)

data class InboxMessage(
    val urn: String,
    val content: String,
    @SerializedName("conversation_id") val conversationId: String,
    val sender: InboxSender?,
    @SerializedName("sender_type") val senderType: String? = null,
    @SerializedName("sent_at") val sentAt: String? = null
)

data class InboxSender(
    @SerializedName("avatar_url") val avatarUrl: String? = null,
    val username: String,
    @SerializedName("urn") val urn: String,
    @SerializedName("avatar_url_template") val avatarUrlTemplate: String? = null,
    val badges: List<String>? = null,
    val city: String? = null,
    val country: String? = null,
    @SerializedName("country_code") val countryCode: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("followers_count") val followersCount: Int = 0,
    @SerializedName("followings_count") val followingsCount: Int = 0,
    @SerializedName("is_pro") val isPro: Boolean = false,
    @SerializedName("last_name") val lastName: String? = null,
    val permalink: String? = null,
    @SerializedName("tracks_count") val tracksCount: Int = 0,
    val verified: Boolean = false
)

data class MessageSentResponse(
    val urn: String
)

data class SendMessageRequest(
    val contents: String
)

data class CreateConversationRequest(
    val participants: List<String>
)

data class UnreadConversationsResponse(
    @SerializedName("unread_conversation_count") val unreadCount: Int
)

data class CanSendResponse(
    @SerializedName("can_send") val canSend: Boolean,
    val reason: String? = null
)

data class CanCreateResponse(
    @SerializedName("can_create") val canCreate: Boolean,
    val reason: String? = null
)

data class MeResponse(
    val user: User
)

data class ConversationsPreferences(
    val privacy: PrivacySettings
)

data class PrivacySettings(
    @SerializedName("allows_messages_from_unfollowed_users")
    val allowsMessagesFromUnfollowedUsers: Boolean
)

fun parseUserIdFromUrn(urn: String): Long? {
    val prefix = "soundcloud:users:"
    return if (urn.startsWith(prefix)) {
        urn.removePrefix(prefix).toLongOrNull()
    } else null
}

fun formatUserUrn(userId: Long): String = "soundcloud:users:$userId"

data class GraphQlRequest(
    @SerializedName("operationName") val operationName: String,
    @SerializedName("query") val query: String,
    @SerializedName("variables") val variables: Any
)

data class GraphQlVariablesInteraction(
    @SerializedName("input") val input: InteractionInput
)

data class GraphQlVariablesMusicImport(
    @SerializedName("input") val input: Any
)

data class GraphQlVariablesUserCheck(
    @SerializedName("parentUrn") val parentUrn: String,
    @SerializedName("interactionTypeUrn") val interactionTypeUrn: String = "sc:interactiontype:reaction",
    @SerializedName("targetUrns") val targetUrns: List<String>
)

data class GraphQlVariablesReactionCounts(
    @SerializedName("parentUrn") val parentUrn: String,
    @SerializedName("interactionTypeUrn") val interactionTypeUrn: String = "sc:interactiontype:trackreaction"
)

data class GraphQlVariablesReactionUsers(
    @SerializedName("parentUrn") val parentUrn: String,
    @SerializedName("interactionTypeValueUrn") val interactionTypeValueUrn: String,
    @SerializedName("interactionTypeUrn") val interactionTypeUrn: String = "sc:interactiontype:trackreaction",
    @SerializedName("limit") val limit: Int = 50,
    @SerializedName("cursor") val cursor: String = ""
)

data class TrackReactionUserItem(
    val id: String,
    val username: String,
    val avatarUrl: String?,
    val timestampSeconds: Long,
    val userUrn: String? = null
)

data class InteractionInput(
    @SerializedName("parentUrn") val parentUrn: String,
    @SerializedName("targetUrn") val targetUrn: String,
    @SerializedName("interactionTypeUrn") val interactionTypeUrn: String = "sc:interactiontype:reaction",
    @SerializedName("interactionTypeValueUrn") val interactionTypeValueUrn: String = "sc:interactiontypevalue:like"
)

data class GraphQlResponseUserInteractions(
    @SerializedName("data") val data: UserInteractionsData?
)

data class UserInteractionsData(
    @SerializedName("user") val user: List<UserInteractionNode>?
)

data class UserInteractionNode(
    @SerializedName("targetUrn") val targetUrn: String,
    @SerializedName("userInteraction") val userInteraction: Any?,
    @SerializedName("interactionCounts") val interactionCounts: List<InteractionCountNode>?
)

data class InteractionCountNode(
    @SerializedName("count") val count: Int,
    @SerializedName("interactionTypeValueUrn") val type: String
)

data class GraphQlCommentsVariables(
    @SerializedName("trackUrn") val trackUrn: String,
    @SerializedName("creatorUrn") val creatorUrn: String?,
    @SerializedName("options") val options: GraphQlCommentsOptionsInput
)

data class GraphQlRepliesVariables(
    @SerializedName("trackUrn") val trackUrn: String,
    @SerializedName("commentUrn") val commentUrn: String,
    @SerializedName("creatorUrn") val creatorUrn: String?,
    @SerializedName("options") val options: GraphQlRepliesOptionsInput
)

data class GraphQlRepliesOptionsInput(
    @SerializedName("sort") val sort: String = "DESCENDING",
    @SerializedName("first") val first: Int = 10,
    @SerializedName("after") val after: String? = null,
    @SerializedName("token") val token: String? = null
)

data class GraphQlCommentsOptionsInput(
    @SerializedName("sort") val sort: String?,
    @SerializedName("first") val first: Int = 25,
    @SerializedName("repliesSort") val repliesSort: String = "DESCENDING",
    @SerializedName("repliesFirst") val repliesFirst: Int = 3,
    @SerializedName("after") val after: String? = null,
    @SerializedName("token") val token: String? = null
)

data class GraphQlCommentsResponse(
    @SerializedName("data") val data: GraphQlCommentsData? = null,
    @SerializedName("errors") val errors: List<GraphQlError>? = null
)

data class GraphQlCommentsData(
    @SerializedName("trackComments") val trackComments: GraphQlTrackComments? = null,
    @SerializedName("trackCommentReplies") val trackCommentReplies: GraphQlTrackComments? = null
)

data class GraphQlTrackComments(
    @SerializedName("comments") val comments: List<GraphQlApiComment>? = null,
    @SerializedName("pageInfo") val pageInfo: GraphQlPageInfo? = null
)

data class GraphQlApiComment(
    @SerializedName("body") val body: String? = null,
    @SerializedName("trackTime") val trackTime: Long? = null,
    @SerializedName("createdAtTimestamp") val createdAtTimestamp: Long? = null,
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("user") val user: GraphQlApiUser? = null,
    @SerializedName("reactions") val reactions: GraphQlCommentReactions? = null,
    @SerializedName("replies") val replies: GraphQlCommentReplies? = null
)

data class GraphQlApiUser(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("permalink") val permalink: String? = null,
    @SerializedName("userAvatarUrlTemplate") val userAvatarUrlTemplate: String? = null,
    @SerializedName("verified") val verified: Boolean? = null
)

data class GraphQlCommentReactions(
    @SerializedName("creatorReaction") val creatorReaction: String? = null,
    @SerializedName("reactionCounts") val reactionCounts: List<GraphQlReactionCount>? = null,
    @SerializedName("userReaction") val userReaction: String? = null
)

data class GraphQlReactionCount(
    @SerializedName("reactionTypeValueUrn") val reactionTypeValueUrn: String? = null,
    @SerializedName("count") val count: Int? = null
)

data class GraphQlCommentReplies(
    @SerializedName("comments") val comments: List<GraphQlApiComment>? = null,
    @SerializedName("total") val total: Long? = null,
    @SerializedName("pageInfo") val pageInfo: GraphQlPageInfo? = null
)

fun GraphQlApiComment.toComment(
    creatorArtworkUrl: String?,
    creatorUsername: String?
): Comment {
    val commentId = urn?.substringAfterLast(":")?.toLongOrNull() ?: 0L
    val userId = user?.urn?.substringAfterLast(":")?.toLongOrNull() ?: 0L
    val avatarUrl = user?.userAvatarUrlTemplate?.takeIf { it.isNotBlank() }?.replace("{size}", "large")
    val createdAtStr = if (createdAtTimestamp != null && createdAtTimestamp > 0L) {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        sdf.format(java.util.Date(createdAtTimestamp))
    } else {
        ""
    }
    val isLikedByCreator = reactions?.creatorReaction == "sc:interactiontypevalue:like"
    val isLikedByMe = reactions?.userReaction == "sc:interactiontypevalue:like"
    val likesCount = reactions?.reactionCounts?.firstOrNull {
        it.reactionTypeValueUrn == "sc:interactiontypevalue:like"
    }?.count ?: 0

    val mappedReplies = replies?.comments?.map { replyItem ->
        replyItem.toComment(creatorArtworkUrl, creatorUsername)
    }

    return Comment(
        id = commentId,
        body = body ?: "",
        createdAt = createdAtStr,
        trackTimestamp = if (trackTime != null && trackTime > 0L) trackTime else null,
        user = User(
            id = userId,
            username = user?.username ?: "",
            avatarUrl = avatarUrl,
            permalink = user?.permalink,
            verified = user?.verified ?: false
        ),
        _likesCount = likesCount,
        reactionStats = null,
        isLiked = isLikedByMe,
        replies = mappedReplies,
        isLikedByCreator = isLikedByCreator,
        creatorArtworkUrl = if (isLikedByCreator) creatorArtworkUrl else null,
        creatorUsername = if (isLikedByCreator) creatorUsername else null,
        repliesTotal = replies?.total?.toInt() ?: 0,
        repliesCursor = replies?.pageInfo?.nextCursor()
    )
}

data class ReactionStats(val counts: List<ReactionCount>?)
data class ReactionCount(val count: Int, @SerializedName("interaction_type_urn") val urn: String?)

data class RelatedLikersRequest(
    @SerializedName("query") val query: String,
    @SerializedName("variables") val variables: RelatedLikersVariables
)

data class RelatedLikersVariables(
    @SerializedName("input") val input: RelatedLikersInput
)

data class RelatedLikersInput(
    @SerializedName("trackKeys") val trackKeys: List<RelatedLikersTrackKey>
)

data class RelatedLikersTrackKey(
    @SerializedName("urn") val urn: String
)

data class RelatedLikersResponse(
    @SerializedName("data") val data: RelatedLikersData?,
    @SerializedName("errors") val errors: List<GraphQlError>? = null
)

data class GraphQlErrorExtensions(
    @SerializedName("code") val code: String? = null
)

data class GraphQlError(
    @SerializedName("message") val message: String? = null,
    @SerializedName("extensions") val extensions: GraphQlErrorExtensions? = null
)

data class RelatedLikersData(
    @SerializedName("allTracks") val allTracks: List<RelatedLikersTrack>?
)

data class RelatedLikersTrack(
    @SerializedName("urn") val urn: String?,
    @SerializedName("relatedLikers") val relatedLikers: RelatedLikersResult?
)

data class RelatedLikersResult(
    @SerializedName("users") val users: List<RelatedLikersApiUser>?
)

data class RelatedLikersApiUser(
    @SerializedName("urn") val urn: String?,
    @SerializedName("username") val username: String?,
    @SerializedName("avatarUrl") val avatarUrl: String?,
    @SerializedName("verified") val verified: Boolean?
)

data class GraphQlLikesCollectionsRequest(
    @SerializedName("query") val query: String = "query MyLikesCollectionsQuery {\n  myLikesCollections {\n    collections {\n      color\n      displayName\n      id\n      size\n      tracks {\n        urn\n      }\n    }\n  }\n}"
)

data class GraphQlLikesCollectionsResponse(
    @SerializedName("data") val data: GraphQlLikesCollectionsData?,
    @SerializedName("errors") val errors: List<GraphQlError>? = null
)

data class GraphQlLikesCollectionsData(
    @SerializedName("myLikesCollections") val myLikesCollections: GraphQlMyLikesCollections?
)

data class GraphQlMyLikesCollections(
    @SerializedName("collections") val collections: List<GraphQlLikesCollection>?
)

data class GraphQlLikesCollection(
    @SerializedName("id") val id: String?,
    @SerializedName("displayName") val displayName: String?,
    @SerializedName("color") val color: String?,
    @SerializedName("size") val size: Int?,
    @SerializedName("tracks") val tracks: List<GraphQlLikesTrackUrn>?
)

data class GraphQlLikesTrackUrn(
    @SerializedName("urn") val urn: String?
)

/** A genre or a mood SoundCloud sorted some of the likes into. */
data class Vibe(
    val id: String,
    val displayName: String,
    val trackIds: Set<Long> = emptySet()
)

/** "Hip Hop", "Hip-Hop" and "hiphop" are one vibe: SoundCloud writes its ids in several ways. */
internal fun vibeKey(id: String): String = id.lowercase().replace("&", "n").filter { it in 'a'..'z' }

data class GraphQlFollowsRequest(
    @SerializedName("operationName") val operationName: String,
    @SerializedName("query") val query: String,
    @SerializedName("variables") val variables: GraphQlFollowsVariables
)

data class GraphQlFollowsVariables(
    @SerializedName("input") val input: GraphQlFollowsInput
)

data class GraphQlFollowsInput(
    @SerializedName("urn") val urn: String,
    @SerializedName("first") val first: Int = 30,
    @SerializedName("after") val after: String? = null
)

data class GraphQlUserFollowersResponse(
    @SerializedName("data") val data: GraphQlUserFollowersData?
)

data class GraphQlUserFollowersData(
    @SerializedName("userFollowers") val userFollowers: GraphQlFollowsResult?
)

data class GraphQlUserFollowingsResponse(
    @SerializedName("data") val data: GraphQlUserFollowingsData?
)

data class GraphQlUserFollowingsData(
    @SerializedName("userFollowings") val userFollowings: GraphQlFollowsResult?
)

data class GraphQlFollowsResult(
    @SerializedName("total") val total: Int,
    @SerializedName("pageInfo") val pageInfo: GraphQlPageInfo?,
    @SerializedName("items") val items: List<GraphQlFollowsItem>?
)

data class GraphQlPageInfo(
    @SerializedName("endCursor") val endCursor: String? = null,
    @SerializedName("hasNextPage") val hasNextPage: Boolean = false
) {
    fun nextCursor(): String? = endCursor?.takeIf { hasNextPage == true && it.isNotBlank() }
}

data class GraphQlFollowsItem(
    @SerializedName("user") val user: User?
)

data class GraphQlUserProfileResponse(
    @SerializedName("data") val data: GraphQlUserProfileData?
)

data class GraphQlUserProfileData(
    @SerializedName("user") val user: User?
)

data class FeaturedPlaylistsGraphQlRequest(
    @SerializedName("operationName") val operationName: String = "FeaturedPlaylists",
    @SerializedName("query") val query: String = "query FeaturedPlaylists(\$input: FeaturedPlaylistsInput!) { featuredPlaylists(input: \$input) { urn } }",
    @SerializedName("variables") val variables: FeaturedPlaylistsVariables
)

data class FeaturedPlaylistsVariables(
    @SerializedName("input") val input: FeaturedPlaylistsInput
)

data class FeaturedPlaylistsInput(
    @SerializedName("trackUrn") val trackUrn: String,
    @SerializedName("filter") val filter: String = "PLAYLIST",
    @SerializedName("limit") val limit: Int = 100
)

data class FeaturedPlaylistsGraphQlResponse(
    @SerializedName("data") val data: FeaturedPlaylistsData?
)

data class FeaturedPlaylistsData(
    @SerializedName("featuredPlaylists") val featuredPlaylists: List<FeaturedPlaylistUrn>?
)

data class FeaturedPlaylistUrn(
    @SerializedName("urn") val urn: String?
)

data class TrackPublisherMetadata(
    @SerializedName("artist") val artist: String? = null,
    @SerializedName("album_title") val albumTitle: String? = null,
    @SerializedName("contains_music") val containsMusic: Boolean? = true,
    @SerializedName("publisher") val publisher: String? = null,
    @SerializedName("isrc") val isrc: String? = null,
    @SerializedName("iswc") val iswc: String? = null,
    @SerializedName("upc_or_ean") val upcOrEan: String? = null,
    @SerializedName("explicit") val explicit: Boolean? = false,
    @SerializedName("c_line") val cLine: String? = null,
    @SerializedName("p_line") val pLine: String? = null,
    @SerializedName("writer_composer") val composer: String? = null,
    @SerializedName("release_title") val releaseTitle: String? = null,
    @SerializedName("album_id") val albumId: String? = null
)

data class Track(
    val id: Long,
    val title: String?,
    @SerializedName("artwork_url") val artworkUrl: String?,
    @SerializedName("duration") val durationMs: Long?,
    val user: User?,
    val media: Media? = null,
    @SerializedName("user_favorite") val isLiked: Boolean = false,
    @SerializedName("genre") val genre: String? = null,
    @SerializedName("publisher_metadata") val publisherMetadata: TrackPublisherMetadata? = null,
    @SerializedName("permalink_url") val permalinkUrl: String? = null,
    @SerializedName("permalink") val permalink: String? = null,
    @SerializedName("secret_token") val secretToken: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("tag_list") val tagList: String? = null,
    @SerializedName("label_name") val labelName: String? = null,
    @SerializedName("license") val license: String? = null,
    @SerializedName("purchase_title") val purchaseTitle: String? = null,
    @SerializedName("purchase_url") val purchaseUrl: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    @SerializedName("playback_count") val playbackCount: Int = 0,
    @SerializedName("likes_count") val likesCount: Int = 0,
    @SerializedName("reposts_count") val repostsCount: Int = 0,
    @SerializedName("comment_count") val commentCount: Int = 0,

    @SerializedName("policy") val policy: String? = null,
    @SerializedName("monetization_model") val monetizationModel: String? = null,
    @SerializedName("sharing") val sharing: String? = null,
    @SerializedName("downloadable") val downloadable: Boolean? = null,
    @SerializedName("feedable") val feedable: Boolean? = null,
    @SerializedName("embeddable") val embeddable: Boolean? = null,
    @SerializedName("streamable") val streamable: Boolean? = null,
    @SerializedName("commentable") val commentable: Boolean? = null,
    @SerializedName("reveal_comments") val revealComments: Boolean? = null,
    @SerializedName("display_stats") val displayStats: Boolean? = null,

    @SerializedName("waveform_url") val waveformUrl: String? = null,
    @SerializedName("full_duration") val fullDuration: Long? = null,
    @SerializedName("snipped") val snipped: Boolean? = null,
    val source: String? = "soundcloud",
    val likedAt: Long? = null,
    val playCount: Long? = null,
    val artists: List<com.alananasss.kittytune.data.spotify.SpotifyArtistRef>? = null,
    @Transient val localArtworkUri: String? = null
) {
    val displayArtist: String
        get() = formatDeduplicatedArtists(artists, publisherMetadata?.artist, user?.username)

    val actualDurationMs: Long
        get() {
            val full = fullDuration ?: 0L
            val dur = durationMs ?: 0L
            return if (full > dur) full else if (dur > 0L) dur else full
        }

    val isSnipped: Boolean
        get() = snipped == true ||
                policy == "SNIP" ||
                (fullDuration != null && durationMs != null && fullDuration > 0 && durationMs in 1..45000 && fullDuration > durationMs + 15000)

    val isGoPlus: Boolean
        get() = (source == null || source == "soundcloud") &&
                (monetizationModel.equals("SUB_HIGH_TIER", ignoreCase = true) ||
                 policy.equals("SNIP", ignoreCase = true) ||
                 isSnipped ||
                 media?.transcodings?.any { it.snipped } == true)

    /**
     * Whether [id] is a SoundCloud track id, so the SoundCloud API can be asked for it by id.
     *
     * YouTube, Deezer, Qobuz, … tracks carry a positive hash of their own id, which lands in the
     * same range as real SoundCloud ids. Fetching one of those by id returns an unrelated
     * SoundCloud track — often DRM protected — and the player then stalls on audio that is not
     * the song the listener picked (issue #82).
     */
    val isSoundCloudCatalogTrack: Boolean
        get() = id > 0 && (source == null || source == "soundcloud") && !hasExternalIdentity(permalink, permalinkUrl)

    val fullResArtwork: String
        get() = localArtworkUri ?: catalogArtwork

    internal val catalogArtwork: String
        get() {
            if (!artworkUrl.isNullOrEmpty()) return artworkUrl.toHighResArtwork()
            if (user != null && !user.avatarUrl.isNullOrEmpty()) return user.avatarUrl.toHighResArtwork()
            return "https://picsum.photos/200"
        }

    val thumbnailUrl: String
        get() {
            localArtworkUri?.let { return it }
            val base = artworkUrl?.takeIf { it.isNotBlank() }
                ?: user?.avatarUrl?.takeIf { it.isNotBlank() }
            return resolveThumbnailUrl(base)
        }
}

private val externalPermalinkPrefixes = listOf("deezer:", "tidal:", "qobuz:", "spotify:", "vk:", "youtube:", "ytm:")
private val externalPermalinkHosts = listOf(
    "youtube.com", "youtu.be", "deezer.com", "tidal.com", "qobuz.com", "spotify.com", "vk.com", "vk.ru"
)

/** True when a track's links say it belongs to another service, whatever its `source` field claims. */
internal fun hasExternalIdentity(permalink: String?, permalinkUrl: String?): Boolean {
    val slug = permalink?.trim()?.lowercase().orEmpty()
    if (externalPermalinkPrefixes.any { slug.startsWith(it) }) return true
    val host = permalinkUrl?.trim()?.lowercase()
        ?.substringAfter("://", missingDelimiterValue = "")
        ?.substringBefore('/')
        ?.substringBefore('?')
        ?.substringAfterLast('@')
        ?.substringBefore(':')
        .orEmpty()
    return externalPermalinkHosts.any { host == it || host.endsWith(".$it") }
}

fun resolveThumbnailUrl(rawUrl: String?): String {
    val base = rawUrl?.takeIf { it.isNotBlank() } ?: return "https://picsum.photos/200"
    if (base.startsWith("/") || base.startsWith("file://") || base.startsWith("content://")) {
        return base
    }
    return when {
        base.contains("googleusercontent.com") -> {
            if (base.contains("=w") || base.contains("=s")) {
                base.replace(Regex("=w\\d+-h\\d+.*"), "=w300-h300")
                    .replace(Regex("=s\\d+.*"), "=s300")
            } else {
                "$base=w300-h300"
            }
        }
        base.contains("i.ytimg.com") -> {
            base.replace("maxresdefault.jpg", "hqdefault.jpg")
                .replace("sddefault.jpg", "hqdefault.jpg")
        }
        base.contains("sndcdn.com") -> {
            if (base.contains("default_avatar")) {
                base
            } else {
                base.replace(Regex("-(?:t500x500|crop|original|large)(\\.[a-zA-Z0-9]+)"), "-t300x300$1")
            }
        }
        base.contains("i.scdn.co") -> {
            base.replace("ab67616d0000b273", "ab67616d00001e02")
                .replace("ab6761610000e5eb", "ab67616100005174")
        }
        else -> base
    }
}

private val PRESERVED_ARTIST_NAMES_WITH_COMMA = setOf(
    "tyler, the creator",
    "earth, wind & fire",
    "crosby, stills, nash & young",
    "crosby, stills & nash",
    "emerson, lake & palmer",
    "bell biv devoe",
    "blood, sweat & tears",
    "spanky & our gang",
    "peter, paul and mary",
    "tony! toni! toné!",
    "kool & the gang"
)

// Compiled once: this runs for every track shown, often on the main thread, and compiling these 14
// patterns on each call froze artist pages with hundreds of tracks.
private val PRESERVED_ARTIST_NAME_REGEXES = PRESERVED_ARTIST_NAMES_WITH_COMMA.map {
    Regex(Regex.escape(it), RegexOption.IGNORE_CASE)
}
private val ARTIST_DELIMITER_REGEX = Regex("""\s*[,;/]\s*""")
private val ARTIST_COLLAB_REGEX = Regex("""\s+(?:&|\+|x|feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)
private val ARTIST_DASH_REGEX = Regex("""\s+[-–—]\s+""")

fun deduplicateArtistString(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""

    if (PRESERVED_ARTIST_NAMES_WITH_COMMA.contains(trimmed.lowercase())) {
        return trimmed
    }

    var protectedStr = trimmed
    val replacements = mutableListOf<Pair<String, String>>()
    for (regex in PRESERVED_ARTIST_NAME_REGEXES) {
        val match = regex.find(protectedStr)
        if (match != null) {
            val placeholder = "__PRESERVED_${replacements.size}__"
            replacements.add(placeholder to match.value)
            protectedStr = protectedStr.replace(regex, placeholder)
        }
    }

    val parts = protectedStr.split(ARTIST_DELIMITER_REGEX).map { it.trim() }.filter { it.isNotBlank() }
    if (parts.size > 1) {
        val distinct = parts.distinctBy { it.lowercase() }
        if (distinct.size < parts.size) {
            val restored = distinct.joinToString(", ") { part ->
                var res = part
                for ((ph, orig) in replacements) {
                    res = res.replace(ph, orig)
                }
                res
            }
            return restored
        }
    }

    var restoredProtected = protectedStr
    for ((ph, orig) in replacements) {
        restoredProtected = restoredProtected.replace(ph, orig)
    }

    val collabParts = restoredProtected.split(ARTIST_COLLAB_REGEX).map { it.trim() }.filter { it.isNotBlank() }
    if (collabParts.size > 1) {
        val distinctCollab = collabParts.distinctBy { it.lowercase() }
        if (distinctCollab.size == 1) {
            return distinctCollab.first()
        }
    }

    val dashParts = restoredProtected.split(ARTIST_DASH_REGEX).map { it.trim() }.filter { it.isNotBlank() }
    if (dashParts.size > 1) {
        val distinctDash = dashParts.distinctBy { it.lowercase() }
        if (distinctDash.size == 1) {
            return distinctDash.first()
        }
    }

    return trimmed
}

/**
 * Splits a comma-separated artist credit string into individual artist names while preserving
 * single artists whose names legitimately contain commas (e.g. "Tyler, The Creator") and
 * avoiding splitting a single uploader's own username.
 */
fun splitCreditedArtistNames(raw: String, uploaderUsername: String? = null): List<String> {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return emptyList()
    if (PRESERVED_ARTIST_NAMES_WITH_COMMA.contains(trimmed.lowercase())) {
        return listOf(trimmed)
    }
    if (!uploaderUsername.isNullOrBlank() && trimmed.equals(uploaderUsername.trim(), ignoreCase = true)) {
        return listOf(trimmed)
    }
    if (!trimmed.contains(",")) return listOf(trimmed)

    var protectedStr = trimmed
    val replacements = mutableListOf<Pair<String, String>>()
    for (regex in PRESERVED_ARTIST_NAME_REGEXES) {
        val match = regex.find(protectedStr)
        if (match != null) {
            val placeholder = "__PRESERVED_${replacements.size}__"
            replacements.add(placeholder to match.value)
            protectedStr = protectedStr.replace(regex, placeholder)
        }
    }

    return protectedStr.split(",")
        .map { part ->
            var restored = part.trim()
            for ((ph, orig) in replacements) {
                restored = restored.replace(ph, orig)
            }
            restored
        }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
}

fun formatDeduplicatedArtists(
    artists: List<com.alananasss.kittytune.data.spotify.SpotifyArtistRef>?,
    publisherArtist: String?,
    username: String?
): String {
    if (!artists.isNullOrEmpty()) {
        val distinct = artists
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .flatMap { name ->
                val deduped = deduplicateArtistString(name)
                if (deduped.contains(",")) {
                    deduped.split(",").map { it.trim() }.filter { it.isNotBlank() }
                } else {
                    listOf(deduped)
                }
            }
            .distinctBy { it.lowercase() }
        if (distinct.isNotEmpty()) {
            return distinct.joinToString(", ")
        }
    }

    val pub = publisherArtist?.trim()?.takeIf { it.isNotBlank() }
    if (pub != null) {
        val cleaned = deduplicateArtistString(pub)
        if (cleaned.isNotBlank()) return cleaned
    }

    val u = username?.trim()?.takeIf { it.isNotBlank() }
    if (u != null) {
        val cleaned = deduplicateArtistString(u)
        if (cleaned.isNotBlank()) return cleaned
    }

    return ""
}

data class TrackLikesResponse(val collection: List<TrackLikeItem>, val next_href: String?)
data class TrackLikeItem(
    val track: Track,
    @SerializedName("created_at") val createdAt: String?
)

data class PlaylistLikesResponse(val collection: List<PlaylistLikeItem>, val next_href: String?)
data class PlaylistLikeItem(
    val playlist: Playlist?,
    @SerializedName("system_playlist") val systemPlaylist: SystemPlaylist?,
    @SerializedName("created_at") val likedAt: String?
)

data class UserPlaylistsResponse(val collection: List<Playlist>, val next_href: String?)
data class UserCollection(val collection: List<User>, val next_href: String?)
data class BasicTrackCollection(val collection: List<Track>, val next_href: String?)
/** SoundCloud's app's list of a user's reposts, read only for the words they wrote with each (see getUserRepostCaptions). */
data class MobileRepostCollection(val collection: List<MobileRepostItem> = emptyList())
data class MobileRepostItem(@SerializedName("target_urn") val targetUrn: String? = null, val caption: String? = null)
data class RepostCollection(val collection: List<RepostItem>, val next_href: String?)
data class RepostItem(
    val type: String,
    @SerializedName("created_at") val createdAt: String?,
    val track: Track?,
    val playlist: Playlist?,
    val caption: String? = null
)

data class StationLibraryResponse(val collection: List<StationLibraryItem>, val next_href: String?)
data class StationLibraryItem(
    @SerializedName("created_at") val createdAt: String?,
    val type: String?,
    @SerializedName("system_playlist") val systemPlaylist: SystemPlaylist?,
    @SerializedName("playlist") val playlist: Playlist? = null
)

data class SystemPlaylist(
    val urn: String?,
    val permalink: String?,
    @SerializedName("permalink_url") val permalinkUrl: String?,
    val title: String?,
    val description: String?,
    @SerializedName("short_title") val shortTitle: String?,
    @SerializedName("artwork_url") val artworkUrl: String?,
    @SerializedName("calculated_artwork_url") val calculatedArtworkUrl: String?,
    @SerializedName("likes_count") val likesCount: Int?,
    val tracks: List<Track>? = null,
    val user: User? = null,
    val id: String? = null
) {
    val numericId: Long
        get() {
            val parts = (urn ?: id ?: "").split(":")
            return parts.lastOrNull()?.toLongOrNull() ?: 0L
        }
    val isArtistStation: Boolean get() = (urn ?: id ?: "").contains("artist-stations")
    val isTrackStation: Boolean get() = (urn ?: id ?: "").contains("track-stations")
    val fullResArtwork: String
        get() {
            if (!artworkUrl.isNullOrEmpty()) return artworkUrl.toHighResArtwork()
            if (!calculatedArtworkUrl.isNullOrEmpty()) return calculatedArtworkUrl.toHighResArtwork()
            return user?.avatarUrl?.toHighResArtwork() ?: "https://picsum.photos/200"
        }

    val thumbnailUrl: String
        get() {
            val base = artworkUrl?.takeIf { it.isNotBlank() }
                ?: calculatedArtworkUrl?.takeIf { it.isNotBlank() }
                ?: user?.avatarUrl?.takeIf { it.isNotBlank() }
            return resolveThumbnailUrl(base)
        }
}

data class UpdateProfileRequest(
    val username: String?,
    val description: String?,
    val city: String?,
    @SerializedName("country_code") val countryCode: String?,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null
)

data class AvatarUpdateRequest(@SerializedName("image_data") val imageData: String)

data class BannerUploadRequest(@SerializedName("image_data") val imageData: String)

data class MixedSelectionsResponse(
    val collection: List<SelectionItem>,
    val next_href: String? = null
)

data class SelectionItem(
    val urn: String?,
    val id: String?,
    val title: String?,
    val description: String?,
    val items: SelectionItems?,
    val kind: String?,
    @SerializedName("tracking_feature_name") val trackingFeatureName: String?
)

data class TagSuggestionResponse(
    val suggestions: List<TagSuggestion>?
)

data class TagSuggestion(
    val query: String,
    val id: String
)

data class PlaylistCreateRequest(
    val playlist: PlaylistCreatePayload,
    @SerializedName("track_urns") val trackUrns: List<String> = emptyList()
)

data class PlaylistCreatePayload(
    val title: String,
    @SerializedName("public") val isPublic: Boolean
)

data class PlaylistCopyRequest(
    val title: String,
    @SerializedName("public") val isPublic: Boolean
)

data class PlaylistUpdateRequest(
    @SerializedName("track_urns") val trackUrns: List<String> = emptyList(),
    val description: String = "",
    val title: String = "",
    val genre: String = "",
    @SerializedName("public") val isPublic: Boolean = false,
    @SerializedName("tag_list") val tagList: String = ""
)

data class SelectionItems(
    val collection: List<com.google.gson.JsonElement>?
)

data class Playlist(
    @JsonAdapter(LongIdAdapter::class) val id: Long,
    val title: String?,
    @SerializedName("artwork_url") val artworkUrl: String?,
    @SerializedName("calculated_artwork_url") val calculatedArtworkUrl: String?,
    @SerializedName("track_count") val trackCount: Int?,
    val user: User?,
    @JsonAdapter(PlaylistTracksAdapter::class) val tracks: List<Track>? = null,
    @SerializedName("is_album") val isAlbum: Boolean = false,
    @SerializedName("permalink_url") val permalinkUrl: String? = null,
    @SerializedName("permalink") val permalink: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("last_modified") val lastModified: String? = null,
    @SerializedName("tag_list") val tagList: String? = null,
    @SerializedName("genre") val genre: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("sharing") val sharing: String? = null,
    @SerializedName("secret_token") val secretToken: String? = null,
    @SerializedName("set_type") val setType: String? = null,
    @SerializedName("playlist_type") val playlistType: String? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    @SerializedName("likes_count") val likesCount: Int? = 0,
    @SerializedName("duration") val durationMs: Long? = null,
    @SerializedName("reposts_count") val repostsCount: Int? = null,
    /** In seconds: when an announced album comes out. */
    @SerializedName("release_time_for_countdown") val releaseCountdown: Long? = null
) {
    val isRealAlbum: Boolean
        get() = isAlbum || 
                setType?.equals("album", ignoreCase = true) == true || 
                setType?.equals("ep", ignoreCase = true) == true || 
                setType?.equals("single", ignoreCase = true) == true || 
                setType?.equals("compilation", ignoreCase = true) == true ||
                playlistType?.equals("album", ignoreCase = true) == true || 
                playlistType?.equals("ep", ignoreCase = true) == true || 
                playlistType?.equals("single", ignoreCase = true) == true || 
                playlistType?.equals("compilation", ignoreCase = true) == true

    /**
     * Real artwork when this playlist has one of its own (or on a track), or null if all we have
     * is an avatar/placeholder. Mirrors Desktop's Playlist.usableArtwork.
     */
    val usableArtwork: String?
        get() {
            artworkUrl?.takeIf { it.isNotBlank() }?.toHighResArtwork()
                ?.takeIf { !it.contains("default_avatar") && !it.contains("picsum") }
                ?.let { return it }
            calculatedArtworkUrl?.takeIf { it.isNotBlank() }?.toHighResArtwork()
                ?.takeIf { !it.contains("default_avatar") && !it.contains("picsum") }
                ?.let { return it }
            tracks?.firstOrNull { art ->
                val url = art.fullResArtwork
                url.isNotBlank() && !url.contains("default_avatar") && !url.contains("picsum")
            }?.let { return it.fullResArtwork }
            return null
        }

    val fullResArtwork: String
        get() {
            if (!artworkUrl.isNullOrEmpty()) return artworkUrl.toHighResArtwork()
            if (!calculatedArtworkUrl.isNullOrEmpty()) return calculatedArtworkUrl.toHighResArtwork()
            if (!tracks.isNullOrEmpty()) {
                val firstTrackArt = tracks[0].fullResArtwork
                if (!firstTrackArt.contains("picsum")) return firstTrackArt
            }
            return user?.avatarUrl?.toHighResArtwork() ?: "https://picsum.photos/200"
        }

    val thumbnailUrl: String
        get() {
            if (!artworkUrl.isNullOrEmpty()) return resolveThumbnailUrl(artworkUrl)
            if (!calculatedArtworkUrl.isNullOrEmpty()) return resolveThumbnailUrl(calculatedArtworkUrl)
            if (!tracks.isNullOrEmpty()) {
                val firstTrackThumb = tracks[0].thumbnailUrl
                if (!firstTrackThumb.contains("picsum")) return firstTrackThumb
            }
            return resolveThumbnailUrl(user?.avatarUrl)
        }
}

data class ProfileSocialLink(
    val title: String? = null,
    val network: String = "other",
    val url: String,
)

data class User(
    val id: Long,
    val username: String?,
    @SerializedName("avatar_url", alternate = ["avatarUrl"]) val avatarUrl: String?,
    val city: String? = null,
    val country: String? = null,
    @SerializedName("country_code", alternate = ["countryCode"]) val countryCode: String? = null,
    @SerializedName("first_name", alternate = ["firstName"]) val firstName: String? = null,
    @SerializedName("last_name", alternate = ["lastName"]) val lastName: String? = null,
    @SerializedName("full_name", alternate = ["fullName"]) val fullName: String? = null,
    @SerializedName("followers_count", alternate = ["followersCount"]) val followersCount: Int = 0,
    @SerializedName("followings_count", alternate = ["followingsCount"]) val followingsCount: Int = 0,
    @SerializedName("track_count", alternate = ["tracksCount", "trackCount", "tracks_count"]) val trackCount: Int = 0,
    @SerializedName("playlist_count", alternate = ["playlistCount", "public_playlists_count", "publicPlaylistsCount", "playlists_count"]) val playlistCount: Int = 0,
    @SerializedName("description") val description: String? = null,
    @SerializedName("permalink_url", alternate = ["permalinkUrl"]) val permalinkUrl: String? = null,
    @SerializedName("permalink") val permalink: String? = null,
    val visuals: Visuals? = null,
    @SerializedName("verified") val verified: Boolean = false,
    @SerializedName("is_pro", alternate = ["isPro"]) val isPro: Boolean = false,
    @SerializedName("plan") val plan: String? = null,
    @SerializedName("primary_email_address", alternate = ["primary_email", "email"]) val email: String? = null,
    @SerializedName("primary_email_confirmed") val primaryEmailConfirmed: Boolean? = null,
    @SerializedName("comments_count", alternate = ["commentsCount", "comment_count"]) val commentsCount: Int = 0,
    @SerializedName("reposts_count", alternate = ["repostsCount", "repost_count"]) val repostsCount: Int = 0,
    @SerializedName("playlist_likes_count") val playlistLikesCount: Int = 0,
    @SerializedName("quota") val quota: UserQuota? = null,
    @SerializedName("badges") @JsonAdapter(UserBadgesAdapter::class) val badges: UserBadges? = null,
    @SerializedName("creator_subscription") val creatorSubscription: SubscriptionWrapper? = null,
    @SerializedName("consumer_subscription") val consumerSubscription: SubscriptionWrapper? = null,
    @SerializedName("date_of_birth") val dateOfBirth: DateOfBirth? = null,
    @SerializedName("station_urn") val stationUrn: String? = null,
    @SerializedName("station_permalink") val stationPermalink: String? = null,
    @SerializedName("station_urns", alternate = ["stationUrns"]) val stationUrns: List<String>? = null,
    @SerializedName("default_license") val defaultLicense: String? = null,
    @SerializedName("spotlight_limit") val spotlightLimit: Int = 0,
    @SerializedName("last_modified") val lastModified: String? = null,
    @SerializedName("private_playlists_count") val privatePlaylistsCount: Int = 0,
    @SerializedName("private_tracks_count") val privateTracksCount: Int = 0,
    @SerializedName("confirmed") val confirmed: Boolean = false,
    @SerializedName("gender") val gender: String? = null,
    @SerializedName("locale") val locale: String? = null,
    @SerializedName("created_at", alternate = ["createdAt"]) val createdAt: String? = null,
    @SerializedName("public_favorites_count") private val _publicFavoritesCount: Int? = 0,
    @SerializedName("likes_count") private val _likesCount: Int? = 0,
    @SerializedName("favorites_count") private val _favoritesCount: Int? = 0,
    @SerializedName("user_avatar_url_template", alternate = ["userAvatarUrlTemplate", "avatar_url_template"]) val userAvatarUrlTemplate: String? = null,
    @SerializedName("visual_url_template", alternate = ["visualUrlTemplate"]) val visualUrlTemplate: String? = null,
    @SerializedName("urn") val urn: String? = null
) {
    val isArtist: Boolean
        get() = isVerifiedUser || trackCount > 0 || urn?.startsWith("spotify:artist:") == true

    val isProUser: Boolean
        get() = isPro ||
                badges?.pro == true ||
                badges?.proUnlimited == true ||
                badges?.creatorMidTier == true ||
                creatorSubscription?.product?.id?.contains("pro", ignoreCase = true) == true

    val isVerifiedUser: Boolean
        get() = verified || badges?.verified == true

    val creatorPlanTitle: String?
        get() = when {
            creatorSubscription?.product?.id == "creator-pro-unlimited" -> "Artist Pro"
            badges?.proUnlimited == true -> "Artist Pro"
            badges?.creatorMidTier == true -> "Next Plus (Artist Pro)"
            badges?.pro == true -> "SoundCloud Pro"
            isPro -> "Artist Pro"
            else -> null
        }

    val consumerPlanTitle: String?
        get() = when {
            consumerSubscription?.product?.id == "high_tier" || consumerSubscription?.product?.id == "go_plus" -> "SoundCloud Go+"
            consumerSubscription?.product?.id == "mid_tier" || consumerSubscription?.product?.id == "go" -> "SoundCloud Go"
            else -> null
        }

    val subscriptionPlanName: String?
        get() = creatorPlanTitle ?: consumerPlanTitle ?: plan

    val effectiveDisplayName: String
        get() = fullName?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(firstName?.takeIf { it.isNotBlank() }, lastName?.takeIf { it.isNotBlank() }).joinToString(" ").takeIf { it.isNotBlank() }
            ?: username.orEmpty()

    val likesCount: Int
        get() = when {
            (_publicFavoritesCount ?: 0) > 0 -> _publicFavoritesCount!!
            (_likesCount ?: 0) > 0 -> _likesCount!!
            (_favoritesCount ?: 0) > 0 -> _favoritesCount!!
            else -> 0
        }
    val bannerUrl: String?
        get() = visuals?.visuals?.firstOrNull()?.visualUrl?.takeIf { it.isNotBlank() }
            ?: visualUrlTemplate?.takeIf { it.isNotBlank() }?.replace("{size}", "t2480x520")

    val numericId: Long
        get() {
            if (id != 0L) return id
            return urn?.split(":")?.lastOrNull()?.toLongOrNull() ?: 0L
        }

    val profileNavId: String
        get() = when {
            urn?.startsWith("deezer:") == true -> urn!!
            urn?.startsWith("tidal:") == true -> urn!!
            urn?.startsWith("qobuz:") == true -> urn!!
            permalinkUrl?.startsWith("deezer:") == true -> permalinkUrl!!
            permalinkUrl?.startsWith("tidal:") == true -> permalinkUrl!!
            permalinkUrl?.startsWith("qobuz:") == true -> permalinkUrl!!
            urn?.startsWith("vk:artist:") == true -> "profile:$urn"
            urn?.startsWith("vk:user:") == true -> "profile:$urn"
            urn?.startsWith("vk:") == true -> "profile:$urn"
            permalinkUrl?.contains("vk.com") == true || permalinkUrl?.contains("vk.ru") == true -> "profile:vk:user:$id"
            urn?.startsWith("spotify:artist:") == true -> "spotify_artist:${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(urn)}"
            urn?.contains("spotify") == true -> "spotify_artist:${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(urn)}"
            permalinkUrl?.contains("spotify") == true -> "spotify_artist:${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(permalinkUrl)}"
            !permalink.isNullOrBlank() && id == 0L -> "spotify_artist:${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(permalink)}"
            id > 0L -> "profile:$id"
            !permalink.isNullOrBlank() -> "profile:$permalink"
            !username.isNullOrBlank() -> "profile:$username"
            else -> "profile:$id"
        }
}

@JsonAdapter(UserBadgesAdapter::class)
data class UserBadges(
    @SerializedName("pro") val pro: Boolean = false,
    @SerializedName("creator_mid_tier") val creatorMidTier: Boolean = false,
    @SerializedName("pro_unlimited") val proUnlimited: Boolean = false,
    @SerializedName("verified") val verified: Boolean = false
)

data class SubscriptionWrapper(
    @SerializedName("product") val product: SubscriptionProduct? = null
)

data class SubscriptionProduct(
    @SerializedName("id") val id: String? = null
)

data class DateOfBirth(
    @SerializedName("day") val day: Int? = null,
    @SerializedName("month") val month: Int? = null,
    @SerializedName("year") val year: Int? = null
)

data class UserQuota(
    @SerializedName("unlimited_upload_quota") val unlimitedUploadQuota: Boolean = false,
    @SerializedName("upload_seconds_left") val uploadSecondsLeft: Long? = null,
    @SerializedName("upload_seconds_used") val uploadSecondsUsed: Long? = null,
    @SerializedName("upload_tracks_used") val uploadTracksUsed: Int? = null,
    @SerializedName("unlimited_upload_duration_quota") val unlimitedUploadDurationQuota: Boolean = false,
    @SerializedName("unlimited_upload_track_quota") val unlimitedUploadTrackQuota: Boolean = false
)

data class Visuals(val visuals: List<VisualItem>?)
data class VisualItem(@SerializedName("visual_url") val visualUrl: String)
data class Media(val transcodings: List<Transcoding>?)
data class Transcoding(
    val url: String,
    val preset: String,
    val format: Format?,
    val snipped: Boolean = false,
    val duration: Long? = null,
    /** "sq" or "hq", as the official app reports it in its audio events. */
    val quality: String? = null,
    /** "stream" for the track itself; "snip-preview" and "story-preview" are excerpts. */
    val type: String? = null
)
data class Format(val protocol: String?, @SerializedName("mime_type") val mimeType: String?)
data class StreamUrlResponse(
    val url: String?,
    @SerializedName("licenseAuthToken") val licenseAuthToken: String? = null
)

class PlaylistTracksAdapter : com.google.gson.JsonDeserializer<List<Track>> {
    override fun deserialize(
        json: com.google.gson.JsonElement,
        typeOfT: java.lang.reflect.Type,
        context: com.google.gson.JsonDeserializationContext
    ): List<Track>? {
        if (json.isJsonArray) {
            val list = mutableListOf<Track>()
            json.asJsonArray.forEach {
                list.add(context.deserialize(it, Track::class.java))
            }
            return list
        }
        return null
    }
}

class SafeTrackListAdapter : com.google.gson.JsonDeserializer<List<Track>>, com.google.gson.JsonSerializer<List<Track>> {
    override fun deserialize(
        json: com.google.gson.JsonElement?,
        typeOfT: java.lang.reflect.Type?,
        context: com.google.gson.JsonDeserializationContext
    ): List<Track> {
        if (json == null || !json.isJsonArray) return emptyList()
        val list = mutableListOf<Track>()
        json.asJsonArray.forEach { elem ->
            runCatching {
                context.deserialize<Track>(elem, Track::class.java)
            }.getOrNull()?.let { track ->
                if (track.id != 0L) {
                    list.add(track)
                }
            }
        }
        return list
    }

    override fun serialize(
        src: List<Track>?,
        typeOfSrc: java.lang.reflect.Type?,
        context: com.google.gson.JsonSerializationContext
    ): com.google.gson.JsonElement {
        val array = com.google.gson.JsonArray()
        src?.forEach { track ->
            if (track is Track) {
                runCatching { context.serialize(track, Track::class.java) }.getOrNull()?.let {
                    array.add(it)
                }
            }
        }
        return array
    }
}

class SafePlaylistListAdapter : com.google.gson.JsonDeserializer<List<Playlist>>, com.google.gson.JsonSerializer<List<Playlist>> {
    override fun deserialize(
        json: com.google.gson.JsonElement?,
        typeOfT: java.lang.reflect.Type?,
        context: com.google.gson.JsonDeserializationContext
    ): List<Playlist> {
        if (json == null || !json.isJsonArray) return emptyList()
        val list = mutableListOf<Playlist>()
        json.asJsonArray.forEach { elem ->
            runCatching {
                context.deserialize<Playlist>(elem, Playlist::class.java)
            }.getOrNull()?.let { playlist ->
                if (playlist.id != 0L || !playlist.permalink.isNullOrBlank() || !playlist.urn.isNullOrBlank()) {
                    list.add(playlist)
                }
            }
        }
        return list
    }

    override fun serialize(
        src: List<Playlist>?,
        typeOfSrc: java.lang.reflect.Type?,
        context: com.google.gson.JsonSerializationContext
    ): com.google.gson.JsonElement {
        val array = com.google.gson.JsonArray()
        src?.forEach { playlist ->
            if (playlist is Playlist) {
                runCatching { context.serialize(playlist, Playlist::class.java) }.getOrNull()?.let {
                    array.add(it)
                }
            }
        }
        return array
    }
}

class SafeUserListAdapter : com.google.gson.JsonDeserializer<List<User>>, com.google.gson.JsonSerializer<List<User>> {
    override fun deserialize(
        json: com.google.gson.JsonElement?,
        typeOfT: java.lang.reflect.Type?,
        context: com.google.gson.JsonDeserializationContext
    ): List<User> {
        if (json == null || !json.isJsonArray) return emptyList()
        val list = mutableListOf<User>()
        json.asJsonArray.forEach { elem ->
            runCatching {
                context.deserialize<User>(elem, User::class.java)
            }.getOrNull()?.let { user ->
                if (user.id != 0L || !user.username.isNullOrBlank()) {
                    list.add(user)
                }
            }
        }
        return list
    }

    override fun serialize(
        src: List<User>?,
        typeOfSrc: java.lang.reflect.Type?,
        context: com.google.gson.JsonSerializationContext
    ): com.google.gson.JsonElement {
        val array = com.google.gson.JsonArray()
        src?.forEach { user ->
            if (user is User) {
                runCatching { context.serialize(user, User::class.java) }.getOrNull()?.let {
                    array.add(it)
                }
            }
        }
        return array
    }
}

fun String?.isDefaultAvatar(): Boolean {
    if (this.isNullOrBlank()) return true
    if (this.contains("default_avatar", ignoreCase = true)) return true
    if (this.startsWith("https://a1.sndcdn.com/images/default_avatar_")) return true
    return false
}

fun String.toHighResArtwork(): String {
    if (this.isBlank()) return this
    if (this.contains("default_avatar", ignoreCase = true)) return this
    val withSizes = this.replace("{size}", "t500x500").replace("{format}", "t500x500")
    return if (withSizes.contains("sndcdn.com")) {
        withSizes.replace("-large.", "-t500x500.").replace("large", "t500x500")
    } else {
        withSizes
    }
}

fun String?.getHighResAvatarUrl(): String? {
    if (this == null) return null
    if (this.isDefaultAvatar()) return this
    return this.toHighResArtwork()
}

data class SoundCloudConfigurationResponse(
    @SerializedName("plan") val consumerPlan: UserConsumerPlanResponse? = null,
    @SerializedName("creator_plan") val creatorPlan: ApiUserCreatorPlanResponse? = null,
    @SerializedName("is_monetizable_ad_geo") val isMonetizableAdGeo: Boolean = false
)

data class UserConsumerPlanResponse(
    @SerializedName("plan_id") val planId: String? = null,
    @SerializedName("plan_name") val planName: String? = null,
    @SerializedName("vendor") val vendor: String? = null,
    @SerializedName("manageable") val manageable: Boolean = false
) {
    val isActivePlan: Boolean
        get() = planId?.lowercase() in listOf("go", "go_plus", "mid_tier", "high_tier", "dj", "student")
}

data class ApiUserCreatorPlanResponse(
    @SerializedName("plan_id") val planId: String? = null,
    @SerializedName("plan_name") val planName: String? = null,
    @SerializedName("vendor") val vendor: String? = null
) {
    val isActivePlan: Boolean
        get() = planId?.lowercase() in listOf("pro-unlimited", "pro", "artist", "creator-pro-unlimited", "creator-mid-tier")
}

data class MeEmail(
    @SerializedName("address") val address: String,
    @SerializedName("primary") val isPrimary: Boolean = false,
    @SerializedName("confirmed") val isConfirmed: Boolean = true
)

data class AddEmailRequest(
    @SerializedName("email") val email: String
)

/** One thing pinned to a profile: a track, or a playlist. */
data class SpotlightItem(
    @SerializedName("track") val track: Track? = null,
    @SerializedName("playlist") val playlist: Playlist? = null,
)
