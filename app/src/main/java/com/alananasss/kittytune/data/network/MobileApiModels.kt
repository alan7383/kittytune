package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.domain.Media
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.ProfileSocialLink
import com.alananasss.kittytune.domain.TrackPublisherMetadata
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.VisualItem
import com.alananasss.kittytune.domain.Visuals
import com.google.gson.annotations.SerializedName

/**
 * SoundCloud official mobile API (`https://api-mobile.soundcloud.com`) DTOs and domain mappers,
 * verified directly against SoundCloud Android `2026.12.04-beta (384071)`.
 */

object EditProfileLimits {
    const val USERNAME_MAX_LENGTH = 50
    const val CITY_MAX_LENGTH = 35
    const val BIO_MAX_LENGTH = 4000
}

fun resolveSoundCloudImageTemplate(template: String?, sizeToken: String): String? {
    val raw = template?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return raw.replace("{size}", sizeToken)
}

fun parseSoundCloudUrnId(urn: String?): Long =
    urn?.substringAfterLast(':')?.toLongOrNull() ?: 0L

fun formatSoundCloudTagList(tags: List<String>?): String? {
    val cleaned = tags?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
    return cleaned.joinToString(" ") { tag ->
        if (tag.any { it.isWhitespace() } && !(tag.startsWith("\"") && tag.endsWith("\""))) {
            "\"$tag\""
        } else {
            tag
        }
    }
}

private fun extractPermalinkSlug(permalinkUrl: String?): String? {
    val clean = permalinkUrl?.substringBefore('?')?.substringBefore('#')?.trimEnd('/')
        ?.takeIf { it.isNotEmpty() } ?: return null
    val last = clean.substringAfterLast('/')
    return if (last.startsWith("s-") && last.length >= 6) {
        clean.substringBeforeLast('/').substringAfterLast('/').takeIf { it.isNotEmpty() }
    } else {
        last.takeIf { it.isNotEmpty() }
    }
}

/**
 * Exact body sent by `UserInfoUpdater.e()` to `PUT https://api-mobile.soundcloud.com/you/profile`.
 * Gson omits `null` fields, so `countryCode = null` is omitted while empty `city`/`description`
 * strings are serialized as `""` to clear those fields on SoundCloud (`overwrite = true`).
 */
data class MobileUpdateProfileRequest(
    @SerializedName("username") val username: String,
    @SerializedName("city") val city: String,
    @SerializedName("description") val description: String,
    @SerializedName("country_code") val countryCode: String? = null,
)

/** Everything pinned to one's profile, in order: it replaces what was there. */
data class SaveSpotlightRequest(@SerializedName("items") val items: List<String>)

data class MobileApiMeResponse(
    @SerializedName("user") val user: MobileApiUser? = null,
)

data class MobileApiUser(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("permalink") val permalink: String? = null,
    @SerializedName("permalink_url") val permalinkUrl: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("avatar_url") val avatarUrl: String? = null,
    @SerializedName("avatar_url_template") val avatarUrlTemplate: String? = null,
    @SerializedName("visual_url_template") val visualUrlTemplate: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("country_code") val countryCode: String? = null,
    @SerializedName("tracks_count", alternate = ["track_count"]) val tracksCount: Int = 0,
    @SerializedName("playlists_count", alternate = ["playlist_count"]) val playlistsCount: Int = 0,
    @SerializedName("followers_count") val followersCount: Long = 0L,
    @SerializedName("followings_count") val followingsCount: Long = 0L,
    @SerializedName("verified") val verified: Boolean = false,
    @SerializedName("is_pro") val isPro: Boolean = false,
    @SerializedName("description") val description: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("station_urns") val stationUrns: List<String>? = null,
    @SerializedName("badges") val badges: List<String>? = null,
    @SerializedName("visuals") val visuals: Visuals? = null,
) {
    fun toDomainUser(fallback: User? = null, preserveEditableFieldsFromFallback: Boolean = false): User {
        val resolvedId = (id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(urn)).takeIf { it > 0L }
            ?: fallback?.id
            ?: 0L
        val resolvedUrn = urn?.takeIf { it.isNotBlank() }
            ?: fallback?.urn
            ?: if (resolvedId > 0L) "soundcloud:users:$resolvedId" else null
        val resolvedAvatar = avatarUrl?.takeIf { it.isNotBlank() }
            ?: resolveSoundCloudImageTemplate(avatarUrlTemplate, "t500x500")
            ?: fallback?.avatarUrl
        val resolvedBanner = resolveSoundCloudImageTemplate(visualUrlTemplate, "t2480x520")
            ?: visuals?.visuals?.firstOrNull()?.visualUrl
            ?: if (preserveEditableFieldsFromFallback) fallback?.bannerUrl else null
        val resolvedVisuals = visuals
            ?: resolvedBanner?.let { Visuals(listOf(VisualItem(it))) }
            ?: if (preserveEditableFieldsFromFallback) fallback?.visuals else null
        val resolvedPermalink = permalink?.takeIf { it.isNotBlank() } ?: fallback?.permalink
        val resolvedPermalinkUrl = permalinkUrl?.takeIf { it.isNotBlank() }
            ?: resolvedPermalink?.let { if (it.startsWith("http")) it else "https://soundcloud.com/$it" }
            ?: fallback?.permalinkUrl

        val resolvedDescription = if (preserveEditableFieldsFromFallback) {
            description ?: fallback?.description
        } else {
            description
        }
        val resolvedCity = if (preserveEditableFieldsFromFallback) {
            city ?: fallback?.city
        } else {
            city
        }
        val resolvedCountry = if (preserveEditableFieldsFromFallback) {
            country ?: fallback?.country
        } else {
            country
        }
        val resolvedCountryCode = if (preserveEditableFieldsFromFallback) {
            countryCode ?: fallback?.countryCode
        } else {
            countryCode
        }

        val base = fallback ?: User(
            id = resolvedId,
            username = username,
            avatarUrl = resolvedAvatar,
        )
        return base.copy(
            id = resolvedId,
            username = username ?: base.username,
            avatarUrl = resolvedAvatar,
            city = resolvedCity,
            country = resolvedCountry,
            countryCode = resolvedCountryCode,
            firstName = firstName ?: base.firstName,
            lastName = lastName ?: base.lastName,
            followersCount = followersCount.toInt(),
            followingsCount = followingsCount.toInt(),
            trackCount = tracksCount,
            playlistCount = playlistsCount,
            description = resolvedDescription,
            permalinkUrl = resolvedPermalinkUrl,
            permalink = resolvedPermalink,
            visuals = resolvedVisuals,
            verified = verified,
            isPro = isPro,
            stationUrns = stationUrns ?: base.stationUrns,
            createdAt = createdAt ?: base.createdAt,
            userAvatarUrlTemplate = avatarUrlTemplate ?: base.userAvatarUrlTemplate,
            visualUrlTemplate = visualUrlTemplate ?: if (preserveEditableFieldsFromFallback) base.visualUrlTemplate else null,
            urn = resolvedUrn,
        )
    }
}

data class MobileApiTrackStats(
    @SerializedName("playback_count") val playbackCount: Int = 0,
    @SerializedName("comments_count") val commentsCount: Int = 0,
    @SerializedName("reposts_count") val repostsCount: Int = 0,
    @SerializedName("likes_count") val likesCount: Int = 0,
)

data class MobileApiTrackRelatedResources(
    @SerializedName("user") val user: MobileApiUser? = null,
    @SerializedName("stats") val stats: MobileApiTrackStats? = null,
)

data class MobileApiTrackPublisherMetadata(
    @SerializedName("artist") val artist: String? = null,
    @SerializedName("isrc") val isrc: String? = null,
)

data class MobileApiTrack(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("genre") val genre: String? = null,
    @SerializedName("_embedded") val embedded: MobileApiTrackRelatedResources? = null,
    @SerializedName("publisher_metadata") val publisherMetadata: TrackPublisherMetadata? = null,
    @SerializedName("commentable") val commentable: Boolean? = null,
    @SerializedName("reveal_comments") val revealComments: Boolean? = null,
    @SerializedName("snip_duration") val snipDuration: Long = 0L,
    @SerializedName("full_duration") val fullDuration: Long = 0L,
    @SerializedName("duration") val duration: Long = 0L,
    @SerializedName("waveform_url") val waveformUrl: String? = null,
    @SerializedName("artwork_url_template") val artworkUrlTemplate: String? = null,
    @SerializedName("artwork_url") val artworkUrl: String? = null,
    @SerializedName("permalink") val permalink: String? = null,
    @SerializedName("permalink_url") val permalinkUrl: String? = null,
    @SerializedName("media") val media: Media? = null,
    @SerializedName("user_tags") val userTags: List<String>? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("published_at") val publishedAt: String? = null,
    @SerializedName("sharing") val sharing: String? = null,
    @SerializedName("policy") val policy: String? = null,
    @SerializedName("monetization_model") val monetizationModel: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("display_stats") val displayStats: Boolean? = null,
    @SerializedName("secret_token") val secretToken: String? = null,
    @SerializedName("snipped") val snipped: Boolean? = null,
) {
    fun toDomainTrack(likedAtMillis: Long? = null, fallbackCreatedAt: String? = null, caption: String? = null): Track? {
        val resolvedId = (id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(urn))
        if (resolvedId <= 0L) return null
        val resolvedArtwork = artworkUrl?.takeIf { it.isNotBlank() }
            ?: resolveSoundCloudImageTemplate(artworkUrlTemplate, "t500x500")
        val resolvedDuration = when {
            fullDuration > 0L -> fullDuration
            duration > 0L -> duration
            snipDuration > 0L -> snipDuration
            else -> 0L
        }
        val resolvedMedia = media?.takeIf { !it.transcodings.isNullOrEmpty() }
        return Track(
            id = resolvedId,
            title = title,
            artworkUrl = resolvedArtwork,
            durationMs = resolvedDuration,
            user = embedded?.user?.toDomainUser(),
            media = resolvedMedia,
            genre = genre,
            permalinkUrl = privateLink(permalinkUrl, secretToken),
            permalink = permalink?.takeIf { it.isNotBlank() } ?: extractPermalinkSlug(permalinkUrl),
            description = description,
            tagList = formatSoundCloudTagList(userTags),
            createdAt = fallbackCreatedAt ?: createdAt,
            releaseDate = publishedAt,
            playbackCount = embedded?.stats?.playbackCount ?: 0,
            likesCount = embedded?.stats?.likesCount ?: 0,
            repostsCount = embedded?.stats?.repostsCount ?: 0,
            commentCount = embedded?.stats?.commentsCount ?: 0,
            policy = policy,
            monetizationModel = monetizationModel,
            sharing = sharing,
            snipped = snipped,
            fullDuration = fullDuration.takeIf { it > 0L },
            source = "soundcloud",
            likedAt = likedAtMillis,
            publisherMetadata = publisherMetadata,
            caption = caption,
            waveformUrl = waveformUrl,
            secretToken = secretToken,
            commentable = commentable,
            revealComments = revealComments,
            displayStats = displayStats,
        )
    }
}

data class MobileApiPlaylistStats(
    @SerializedName("reposts_count") val repostsCount: Int = 0,
    @SerializedName("likes_count") val likesCount: Int = 0,
)

data class MobileApiPlaylistRelatedResources(
    @SerializedName("user") val user: MobileApiUser? = null,
    @SerializedName("stats") val stats: MobileApiPlaylistStats? = null,
)

data class MobileApiPlaylist(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("artwork_url_template") val artworkUrlTemplate: String? = null,
    @SerializedName("artwork_url") val artworkUrl: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("genre") val genre: String? = null,
    @SerializedName("user_tags") val userTags: List<String>? = null,
    @SerializedName("track_count") val trackCount: Int = 0,
    @SerializedName("_embedded") val embedded: MobileApiPlaylistRelatedResources? = null,
    @SerializedName("duration") val duration: Long = 0L,
    @SerializedName("sharing") val sharing: String? = null,
    @SerializedName("permalink_url") val permalinkUrl: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("is_album") val isAlbum: Boolean = false,
    @SerializedName("set_type") val setType: String? = null,
    @SerializedName("playlist_type") val playlistType: String? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    /** In seconds, on an album announced before it is out. */
    @SerializedName("release_time_for_countdown") val releaseCountdown: Long? = null,
    @SerializedName("secret_token") val secretToken: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("is_system_playlist") val isSystemPlaylist: Boolean = false,
    @SerializedName("is_explicit") val isExplicit: Boolean = false,
) {
    fun toDomainPlaylist(tracks: List<Track>? = null): Playlist? {
        val resolvedId = (id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(urn))
        val isSystem = isSystemPlaylist || urn?.startsWith("soundcloud:system-playlists:") == true
        if (resolvedId <= 0L && !isSystem) return null
        val resolvedArtwork = artworkUrl?.takeIf { it.isNotBlank() }
            ?: resolveSoundCloudImageTemplate(artworkUrlTemplate, "t500x500")
        return Playlist(
            id = resolvedId,
            title = title,
            artworkUrl = resolvedArtwork,
            calculatedArtworkUrl = null,
            trackCount = trackCount,
            user = embedded?.user?.toDomainUser(),
            tracks = tracks,
            isAlbum = isAlbum,
            permalinkUrl = permalinkUrl,
            permalink = extractPermalinkSlug(permalinkUrl),
            createdAt = normalizeSoundCloudTimestampOrNull(createdAt),
            urn = urn ?: "soundcloud:playlists:$resolvedId",
            lastModified = normalizeSoundCloudTimestampOrNull(updatedAt),
            tagList = formatSoundCloudTagList(userTags),
            genre = genre,
            description = description,
            sharing = sharing,
            secretToken = secretToken,
            setType = setType,
            playlistType = playlistType,
            releaseDate = releaseDate?.takeIf { it.isNotBlank() },
            likesCount = embedded?.stats?.likesCount ?: 0,
            durationMs = duration.takeIf { it > 0L },
            repostsCount = embedded?.stats?.repostsCount,
            releaseCountdown = releaseCountdown,
        )
    }
}

data class MobileApiPlaylistInfoResponse(
    @SerializedName("playlist") val playlist: MobileApiPlaylist? = null,
    @SerializedName("tracks") val tracks: ApiCollection<MobileApiTrack>? = null,
)

data class MobileApiResolvedResource(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("playlist") val playlist: MobileApiPlaylist? = null,
    @SerializedName("track") val track: MobileApiTrack? = null,
    @SerializedName("user") val user: MobileApiUser? = null,
)

data class MobileApiTrackPost(
    @SerializedName("track") val track: MobileApiTrack? = null,
)

data class MobileApiPlaylistPost(
    @SerializedName("playlist") val playlist: MobileApiPlaylist? = null,
)

data class MobileApiPostRecord(
    @SerializedName("target_urn") val targetUrn: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("caption") val caption: String? = null,
)

data class MobileApiPostItem(
    @SerializedName("playlist_post") val playlistPost: MobileApiPostRecord? = null,
    @SerializedName("playlist_repost") val playlistRepost: MobileApiPostRecord? = null,
    @SerializedName("track_post") val trackPost: MobileApiPostRecord? = null,
    @SerializedName("track_repost") val trackRepost: MobileApiPostRecord? = null,
)

data class MobileApiPlayableSource(
    @SerializedName("track") val track: MobileApiTrack? = null,
    @SerializedName("playlist") val playlist: MobileApiPlaylist? = null,
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("reposter") val reposter: MobileApiUser? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("target_urn") val targetUrn: String? = null,
)

data class MobileApiSocialMediaLink(
    @SerializedName("title") val title: String? = null,
    @SerializedName("network") val network: String? = null,
    @SerializedName("url") val url: String? = null,
) {
    fun toDomain(): ProfileSocialLink? {
        val cleanUrl = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanNetwork = network?.trim()?.takeIf { it.isNotEmpty() } ?: "other"
        return ProfileSocialLink(
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            network = cleanNetwork,
            url = cleanUrl,
        )
    }
}

data class MobileApiUserProfile(
    @SerializedName("user") val user: MobileApiUser? = null,
    @SerializedName("spotlight") val spotlight: ApiCollection<MobileApiPlayableSource>? = null,
    @SerializedName("tracks") val tracks: ApiCollection<MobileApiTrackPost>? = null,
    @SerializedName("top_tracks") val topTracks: ApiCollection<MobileApiTrackPost>? = null,
    @SerializedName("albums") val albums: ApiCollection<MobileApiPlaylistPost>? = null,
    @SerializedName("playlists") val playlists: ApiCollection<MobileApiPlaylistPost>? = null,
    @SerializedName("reposts") val reposts: ApiCollection<MobileApiPlayableSource>? = null,
    @SerializedName("likes") val likes: ApiCollection<MobileApiPlayableSource>? = null,
    @SerializedName("support_link") val supportLink: MobileApiSocialMediaLink? = null,
)

data class MobileApiUserProfileInfo(
    @SerializedName("social_media_links") val socialMediaLinks: ApiCollection<MobileApiSocialMediaLink>? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("user") val user: MobileApiUser? = null,
)

data class MobileApiFollowingItem(
    @SerializedName("target", alternate = ["target_urn"]) val targetUrn: String? = null,
)

data class MobileApiCommentRequest(
    @SerializedName("body") val body: String,
    @SerializedName("track_time") val trackTime: Long,
)

data class MobileUrnsFetchRequest(
    @SerializedName("urns") val urns: List<String>,
)

data class MobileDeltaSyncEntity(
    @SerializedName("target_urn") val targetUrn: String,
    @SerializedName("timestamp") val timestamp: String,
)

data class MobileDeltaSyncEntities(
    @SerializedName("tracks") val tracks: List<MobileDeltaSyncEntity>? = null,
    @SerializedName("playlists") val playlists: List<MobileDeltaSyncEntity>? = null,
    @SerializedName("users") val users: List<MobileDeltaSyncEntity>? = null,
)

data class MobileDeltaSyncSnapshot(
    @SerializedName("likes") val likes: MobileDeltaSyncEntities? = null,
)

data class MobileDeltaSyncCursor(
    @SerializedName("timestamp") val timestamp: String,
    @SerializedName("urn") val urn: String? = null,
)

data class MobileDeltaSyncCursors(
    @SerializedName("tracks") val tracks: MobileDeltaSyncCursor? = null,
    @SerializedName("playlists") val playlists: MobileDeltaSyncCursor? = null,
)

data class MobileDeltaSyncRequest(
    @SerializedName("snapshot") val snapshot: MobileDeltaSyncSnapshot,
    @SerializedName("cursor") val cursor: MobileDeltaSyncCursors? = null,
)

data class MobileDeltaUpdate(
    @SerializedName("action") val action: String,
    @SerializedName("target_urn") val targetUrn: String,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

data class MobileDeltaUpdatedEntities(
    @SerializedName("tracks") val tracks: List<MobileDeltaUpdate>? = null,
    @SerializedName("playlists") val playlists: List<MobileDeltaUpdate>? = null,
    @SerializedName("users") val users: List<MobileDeltaUpdate>? = null,
)

data class MobileDeltaUpdatedCollections(
    @SerializedName("likes") val likes: MobileDeltaUpdatedEntities? = null,
)

data class MobileDeltaError(
    @SerializedName("code") val code: Long = 0L,
    @SerializedName("description") val description: String? = null,
)

data class MobileDeltaEntityErrors(
    @SerializedName("tracks") val tracks: MobileDeltaError? = null,
    @SerializedName("playlists") val playlists: MobileDeltaError? = null,
    @SerializedName("users") val users: MobileDeltaError? = null,
)

data class MobileDeltaCollectionErrors(
    @SerializedName("likes") val likes: MobileDeltaEntityErrors? = null,
)

data class MobileDeltaMeta(
    @SerializedName("user_urn") val userUrn: String? = null,
    @SerializedName("errors") val errors: MobileDeltaCollectionErrors? = null,
    @SerializedName("sent_at") val sentAt: String? = null,
)

data class MobileDeltaSyncResponse(
    @SerializedName("collections_updates") val updates: MobileDeltaUpdatedCollections? = null,
    @SerializedName("meta") val meta: MobileDeltaMeta? = null,
    @SerializedName("cursor") val cursor: MobileDeltaSyncCursors? = null,
)

/**
 * SoundCloud Android (`CommentsViewModel$onCommentValueChange$1`) caps comments at 1000 chars
 * and replaces newlines with spaces.
 */
const val MAX_SOUNDCLOUD_COMMENT_LENGTH = 1000

fun normalizeMobileCommentBody(raw: String): String =
    raw.replace('\r', ' ').replace('\n', ' ').trim()

fun sanitizeCommentInput(input: String, maxLength: Int = MAX_SOUNDCLOUD_COMMENT_LENGTH): String =
    input.replace('\r', ' ').replace('\n', ' ').take(maxLength)

/**
 * SoundCloud Android (`CommentsRepository.a`) converts a `0L` timestamp into a random `1..999` ms
 * offset when creating comments via `api-mobile.soundcloud.com`.
 */
fun resolveMobileCommentTrackTime(
    rawTimestampMs: Long,
    randomProvider: () -> Long = { kotlin.random.Random.nextLong(1L, 1000L) },
): Long = if (rawTimestampMs > 0L) rawTimestampMs else randomProvider().coerceIn(1L, 999L)

/**
 * SoundCloud mobile relies on an `@username ` prefix rather than a `parent_id` parameter to thread
 * replies server-side.
 */
fun ensureReplyMention(body: String, parentComment: com.alananasss.kittytune.domain.Comment?): String {
    val trimmed = normalizeMobileCommentBody(body)
    val parentUsername = parentComment?.user?.username?.trim()?.takeIf { it.isNotEmpty() } ?: return trimmed
    val handle = "@$parentUsername"
    if (trimmed.startsWith(handle, ignoreCase = true)) {
        val next = trimmed.getOrNull(handle.length)
        if (next == null || next.isWhitespace() || next == ':') {
            val rest = trimmed.substring(handle.length).removePrefix(":").trimStart()
            return if (rest.isEmpty()) handle else "$handle $rest"
        }
    }
    return "$handle $trimmed"
}

/**
 * Mirrors SoundCloud Android `AddCommentResult` + `ApiResponse` status classification (`401`,
 * `403`, `429`, `400/422`, `IOException`, `5xx`).
 */
sealed interface SoundCloudCommentError {
    data object Network : SoundCloudCommentError
    data object Disabled : SoundCloudCommentError
    data object NotAllowed : SoundCloudCommentError
    /** DataDome refused the write even after a fresh cookie could be obtained. */
    data object SecurityCheck : SoundCloudCommentError
    data object RateLimited : SoundCloudCommentError
    data object TooLong : SoundCloudCommentError
    data object Unauthorized : SoundCloudCommentError
    data object Server : SoundCloudCommentError
}

fun classifySoundCloudCommentError(
    throwable: Throwable,
    track: com.alananasss.kittytune.domain.Track? = null,
): SoundCloudCommentError {
    if (throwable is java.io.IOException) return SoundCloudCommentError.Network
    if (throwable is retrofit2.HttpException) {
        val code = throwable.code()
        val bodyText = runCatching { throwable.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        val normalizedBody = bodyText.lowercase(java.util.Locale.US)
        // DataDome answers 403 too; that refusal must not be shown as "verify your e-mail" to
        // someone whose e-mail is already verified. See DataDomeCookie.isChallenge.
        if (DataDomeCookie.isChallenge(
                code = code,
                xDdB = throwable.response()?.headers()?.get("X-DD-B")
                    ?: throwable.response()?.headers()?.get("X-SF-CC-X-dd-b"),
                xDatadomeCid = throwable.response()?.headers()?.get("X-DataDome-Cid"),
                body = bodyText,
            )
        ) return SoundCloudCommentError.SecurityCheck
        return when (code) {
            401 -> SoundCloudCommentError.Unauthorized
            429 -> SoundCloudCommentError.RateLimited
            403 -> if (track?.commentable == false || normalizedBody.contains("disabled")) {
                SoundCloudCommentError.Disabled
            } else {
                SoundCloudCommentError.NotAllowed
            }
            400, 422 -> when {
                normalizedBody.contains("too_long") ||
                    normalizedBody.contains("too long") ||
                    normalizedBody.contains("max length") ||
                    normalizedBody.contains("1000") -> SoundCloudCommentError.TooLong
                normalizedBody.contains("rate") -> SoundCloudCommentError.RateLimited
                normalizedBody.contains("disabled") -> SoundCloudCommentError.Disabled
                else -> SoundCloudCommentError.Server
            }
            else -> SoundCloudCommentError.Server
        }
    }
    val msg = throwable.message.orEmpty().lowercase(java.util.Locale.US)
    if (msg.contains("login_required") || msg.contains("unauthenticated") || msg.contains("401")) {
        return SoundCloudCommentError.Unauthorized
    }
    return SoundCloudCommentError.Server
}

/** Marks a comment as spam; the track's artist can have it removed at the same time. */
data class ReportCommentRequest(
    @SerializedName("comment_urn") val commentUrn: String,
    @SerializedName("should_delete") val shouldDelete: Boolean,
)

data class MobileCreateCommentRequest(
    @SerializedName("body") val body: String,
    @SerializedName("track_time") val trackTime: Long,
)

data class MobileApiComment(
    @SerializedName("urn") val urn: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("body") val body: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("track_time", alternate = ["timestamp"]) val trackTime: Long? = null,
    @SerializedName("commenter", alternate = ["user"]) val commenter: MobileApiUser? = null,
) {
    fun toDomainComment(
        sentTrackTimeMs: Long,
        fallbackUser: com.alananasss.kittytune.domain.User? = null,
    ): com.alananasss.kittytune.domain.Comment? {
        val resolvedId = (id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(urn)).takeIf { it > 0L } ?: return null
        val parsedMs = parseSoundCloudTimestampMs(createdAt)
        val normalizedCreatedAt = when {
            parsedMs > 0L -> java.time.Instant.ofEpochMilli(parsedMs).toString()
            !createdAt.isNullOrBlank() -> createdAt.trim()
            else -> java.time.Instant.now().toString()
        }
        val resolvedTimestamp = (trackTime ?: sentTrackTimeMs).takeIf { it > 0L }
        return com.alananasss.kittytune.domain.Comment(
            id = resolvedId,
            body = body.orEmpty(),
            createdAt = normalizedCreatedAt,
            trackTimestamp = resolvedTimestamp,
            user = commenter?.toDomainUser(fallback = fallbackUser) ?: fallbackUser,
            _likesCount = 0,
            isLiked = false,
            replies = emptyList(),
        )
    }
}

/** api-mobile gives the link of a private track without its key, and only its owner can open that one. */
internal fun privateLink(link: String?, secretToken: String?): String? =
    if (link.isNullOrBlank() || secretToken.isNullOrBlank() || link.contains("/$secretToken")) link
    else link.substringBefore('?').trimEnd('/') + "/" + secretToken + (if ('?' in link) "?" + link.substringAfter('?') else "")
