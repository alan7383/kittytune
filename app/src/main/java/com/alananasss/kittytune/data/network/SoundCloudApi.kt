package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.data.upload.ArtworkUploadRequest
import com.alananasss.kittytune.data.upload.CreateTrackGraphQlRequest
import com.alananasss.kittytune.data.upload.CreateTrackGraphQlResponse
import com.alananasss.kittytune.data.upload.CreateTranscodingGraphQlRequest
import com.alananasss.kittytune.data.upload.CreateTranscodingGraphQlResponse
import com.alananasss.kittytune.data.upload.DeleteTrackGraphQlRequest
import com.alananasss.kittytune.data.upload.DeleteTrackGraphQlResponse
import com.alananasss.kittytune.data.upload.EditTrackGraphQlRequest
import com.alananasss.kittytune.data.upload.EditTrackGraphQlResponse
import com.alananasss.kittytune.data.upload.CreateBuyModuleGraphQlRequest
import com.alananasss.kittytune.data.upload.CreateBuyModuleGraphQlResponse
import com.alananasss.kittytune.data.upload.DeleteBuyModuleGraphQlRequest
import com.alananasss.kittytune.data.upload.DeleteBuyModuleGraphQlResponse
import com.alananasss.kittytune.data.upload.FetchBuyModuleGraphQlRequest
import com.alananasss.kittytune.data.upload.FetchBuyModuleGraphQlResponse
import com.alananasss.kittytune.data.upload.FetchEditableTrackGraphQlRequest
import com.alananasss.kittytune.data.upload.FetchEditableTrackGraphQlResponse
import com.alananasss.kittytune.data.upload.TranscodingStatusGraphQlRequest
import com.alananasss.kittytune.data.upload.TranscodingStatusGraphQlResponse
import com.alananasss.kittytune.data.upload.UploadEligibilityResponse
import com.alananasss.kittytune.data.upload.UploadPolicyRequest
import com.alananasss.kittytune.data.upload.UploadPolicyResponse
import com.alananasss.kittytune.domain.*
import com.google.gson.JsonObject
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url
import retrofit2.http.DELETE

interface SoundCloudApi {

    @GET("me")
    suspend fun getMe(): User

    @GET("https://api-mobile.soundcloud.com/me/emails")
    suspend fun getMeEmails(): List<com.alananasss.kittytune.domain.MeEmail>

    @POST("https://api-mobile.soundcloud.com/me/emails/confirmation")
    suspend fun resendEmailConfirmation(): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/users/{urn}/deletion")
    suspend fun deleteAccount(@Path("urn") urn: String): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/configuration/android")
    suspend fun getAndroidConfiguration(): com.alananasss.kittytune.domain.SoundCloudConfigurationResponse

    @GET("https://api-mobile.soundcloud.com/me")
    suspend fun getMeMobile(): MeResponse

    @GET("https://api-mobile.soundcloud.com/me")
    suspend fun getMeMobileV2(): MobileApiMeResponse

    @PUT("https://api-mobile.soundcloud.com/you/profile")
    suspend fun updateProfileMobile(@Body body: MobileUpdateProfileRequest): MobileApiUser

    @POST("https://api-mobile.soundcloud.com/you/profile/avatar")
    suspend fun updateAvatar(@Body body: AvatarUpdateRequest): retrofit2.Response<Unit>

    @DELETE("https://api-mobile.soundcloud.com/you/profile/avatar")
    suspend fun deleteAvatar(): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/profile/v2")
    suspend fun getUserProfileMobile(
        @Path("userId") userId: Long,
        @Query("playlistsFirstPageLimit") playlistsFirstPageLimit: Int = 10
    ): MobileApiUserProfile

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/profile/info")
    suspend fun getUserProfileInfoMobile(
        @Path("userId") userId: Long
    ): MobileApiUserProfileInfo

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/tracks/posted")
    suspend fun getUserTracksMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiPlayableSource>

    @GET
    suspend fun getUserTracksMobileNextPage(@Url url: String): ApiCollection<MobileApiPlayableSource>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/top-tracks")
    suspend fun getUserTopTracksMobile(
        @Path("userId") userId: Long
    ): ApiCollection<MobileApiPlayableSource>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/albums/posted")
    suspend fun getUserAlbumsMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiPlaylistPost>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/playlists/posted")
    suspend fun getUserPlaylistsMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiPlaylistPost>

    @GET
    suspend fun getPlaylistPostsNextPage(@Url url: String): ApiCollection<MobileApiPlaylistPost>

    @GET("https://api-mobile.soundcloud.com/you/spotlight")
    suspend fun getMySpotlight(): ApiCollection<MobileApiPlayableSource>

    @PUT("https://api-mobile.soundcloud.com/you/spotlight")
    suspend fun saveMySpotlight(@Body body: SaveSpotlightRequest): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/likes")
    suspend fun getUserLikesMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiPlayableSource>

    @GET
    suspend fun getUserLikesMobileNextPage(@Url url: String): ApiCollection<MobileApiPlayableSource>

    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/reposts")
    suspend fun getUserRepostsMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiPlayableSource>

    @GET
    suspend fun getUserRepostsMobileNextPage(@Url url: String): ApiCollection<MobileApiPlayableSource>

    @GET("https://api-mobile.soundcloud.com/related-artists/soundcloud:users:{userId}")
    suspend fun getRelatedArtistsMobile(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiUser>

    @GET("https://api-mobile.soundcloud.com/followers/soundcloud:users:{userId}/users")
    suspend fun getFollowersMobile(
        @Path("userId") userId: Long,
        @Query("linked_partitioning") linkedPartitioning: Int = 1,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiUser>

    @GET("https://api-mobile.soundcloud.com/followings/soundcloud:users:{userId}/users")
    suspend fun getFollowingsMobile(
        @Path("userId") userId: Long,
        @Query("linked_partitioning") linkedPartitioning: Int = 1,
        @Query("limit") limit: Int = 30
    ): ApiCollection<MobileApiUser>

    @GET
    suspend fun getMobileUsersNextPage(@Url url: String): ApiCollection<MobileApiUser>

    @GET("https://api-mobile.soundcloud.com/you/followings")
    suspend fun getMyFollowingUrnsMobile(): ApiCollection<MobileApiFollowingItem>

    @GET
    suspend fun getMobileFollowingsNextPage(@Url url: String): ApiCollection<MobileApiFollowingItem>

    /** Without this header, sent by the official app, SoundCloud leaves out the liked stations and mixes. */
    @retrofit2.http.Headers("App-Requested-Features: system_playlist_in_library=true")
    @POST("https://api-mobile.soundcloud.com/you/update_collections/v2")
    suspend fun deltaSyncCollectionsV2(
        @Body body: MobileDeltaSyncRequest,
    ): MobileDeltaSyncResponse

    @retrofit2.http.Headers("App-Requested-Features: system_playlist_in_library=true")
    @POST("https://api-mobile.soundcloud.com/you/update_collections/v3")
    suspend fun deltaSyncCollectionsV3(
        @Body body: MobileDeltaSyncRequest,
    ): MobileDeltaSyncResponse

    @POST("https://api-mobile.soundcloud.com/tracks/fetch")
    suspend fun fetchTracksMobile(
        @Body body: MobileUrnsFetchRequest,
    ): ApiCollection<MobileApiTrack>

    @GET("https://api-mobile.soundcloud.com/tracks/soundcloud:tracks:{trackId}")
    suspend fun getTrackMobile(
        @Path("trackId") trackId: Long,
        @Query("secret_token") secretToken: String? = null,
    ): MobileApiTrack

    @POST("https://api-mobile.soundcloud.com/playlists/fetch")
    suspend fun fetchPlaylistsMobile(
        @Body body: MobileUrnsFetchRequest,
    ): ApiCollection<MobileApiPlaylist>

    @GET("https://api-mobile.soundcloud.com/playlists/{urn}/info")
    suspend fun getPlaylistInfoMobile(
        @Path("urn", encoded = true) urn: String,
        @Query("secret_token") secretToken: String? = null,
    ): MobileApiPlaylistInfoResponse

    @GET
    suspend fun getMobileTracksPage(@Url url: String): ApiCollection<MobileApiTrack>

    /** Whole searches that start like [query]; what SoundCloud's app shows while words are being typed. */
    @GET("https://api-mobile.soundcloud.com/search/autocomplete")
    suspend fun autocomplete(@Query("query") query: String, @Query("limit") limit: Int = 9): SearchAutocomplete

    @GET("https://api-mobile.soundcloud.com/search/playlists_without_albums")
    suspend fun searchPlaylistsMobile(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20,
    ): ApiCollection<MobileApiPlaylist>

    @GET("https://api-mobile.soundcloud.com/search/albums")
    suspend fun searchAlbumsMobile(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20,
    ): ApiCollection<MobileApiPlaylist>

    @GET
    suspend fun getMobilePlaylistsNextPage(@Url url: String): ApiCollection<MobileApiPlaylist>

    @GET
    suspend fun getMobilePlaylistPostsNextPage(@Url url: String): ApiCollection<MobileApiPlaylistPost>

    @GET("https://api-mobile.soundcloud.com/you/posts_and_reposts/playlists")
    suspend fun getMyPlaylistPostsMobile(): ApiCollection<MobileApiPostItem>

    @GET
    suspend fun getMyPlaylistPostsMobileNextPage(@Url url: String): ApiCollection<MobileApiPostItem>

    @POST("https://api-mobile.soundcloud.com/reposts/playlists/soundcloud:playlists:{playlistId}")
    suspend fun repostPlaylist(@Path("playlistId") playlistId: Long, @Body body: Map<String, String> = emptyMap()): retrofit2.Response<Unit>

    @DELETE("https://api-mobile.soundcloud.com/reposts/playlists/soundcloud:playlists:{playlistId}")
    suspend fun deletePlaylistRepost(@Path("playlistId") playlistId: Long): retrofit2.Response<Unit>

    /** Tracks that would go with what is already in a playlist. */
    @GET("https://api-mobile.soundcloud.com/playlists/soundcloud:playlists:{playlistId}/recommended_tracks")
    suspend fun getPlaylistRecommendations(@Path("playlistId") playlistId: Long): ApiCollection<MobileApiTrack>

    @GET("https://api-mobile.soundcloud.com/resolve")
    suspend fun resolveMobile(
        @Query("identifier") identifier: String,
    ): MobileApiResolvedResource

    @POST("https://api-mobile.soundcloud.com/users/fetch")
    suspend fun fetchUsersMobile(
        @Body body: MobileUrnsFetchRequest,
    ): ApiCollection<MobileApiUser>

    @GET("charts")
    suspend fun getCharts(
        @Query("kind") kind: String = "top",
        @Query("genre") genre: String = "soundcloud:genres:all-music",
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): ChartsResponse

    /**
     * The charts cursor the feed follows: `ChartsResponse.next_href` was already parsed (and
     * `linked_partitioning=1` already requested) but nothing ever read it, so every page
     * re-fetched page one. The URL is absolute, as all the other NextPage calls here are.
     */
    @GET
    suspend fun getChartsNextPage(@Url url: String): ChartsResponse

    @GET("stream")
    suspend fun getMyStream(
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): StreamResponse

    @GET("https://api-v2.soundcloud.com/mixed-selections")
    suspend fun getMixedSelections(
        @Query("limit") limit: Int = 10,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): MixedSelectionsResponse

    @GET("https://api-mobile.soundcloud.com/home/query")
    suspend fun getHomeQuery(
        @Query("q") q: String = "home",
        @Query("layout") layout: String = "soundcloud:layouts:home",
        @Query("version") version: String = "v10"
    ): com.google.gson.JsonObject

    @GET("activities")
    suspend fun getActivities(
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): ActivitiesResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun postGraphQlJson(@Body body: com.google.gson.JsonObject): com.google.gson.JsonObject

    @GET
    suspend fun getJson(@Url url: String): com.google.gson.JsonObject

    /** Which notifications SoundCloud sends by e-mail and to the phone: {"likes": {"mail": true, "mobile": true}, ...}. */
    @GET("https://api-mobile.soundcloud.com/notification_preferences")
    suspend fun getNotificationPreferences(): com.google.gson.JsonObject

    @PUT("https://api-mobile.soundcloud.com/notification_preferences")
    suspend fun updateNotificationPreferences(@Body body: com.google.gson.JsonObject): retrofit2.Response<Unit>

    @GET("tracks/{trackId}/likers")
    suspend fun getTrackLikers(
        @Path("trackId") trackId: Long,
        @Query("limit") limit: Int = 50
    ): LikerCollection

    @GET("tracks/{trackId}/reposters")
    suspend fun getTrackReposters(
        @Path("trackId") trackId: Long,
        @Query("limit") limit: Int = 50
    ): ReposterCollection

    @GET("tracks/{trackId}/playlists")
    suspend fun getTrackInPlaylists(
        @Path("trackId") trackId: Long,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int? = null
    ): InPlaylistCollection

    @GET("tracks/{trackId}/albums")
    suspend fun getTrackAlbums(
        @Path("trackId") trackId: Long,
        @Query("limit") limit: Int = 10
    ): InPlaylistCollection

    @GET("tracks/{trackId}/related")
    suspend fun getRelatedTracks(
        @Path("trackId") trackId: Long,
        @Query("limit") limit: Int = 10
    ): BasicTrackCollection

    @GET("resolve")
    suspend fun resolveUrl(@Query("url") url: String): JsonObject

    @POST("https://api-mobile.soundcloud.com/you/profile/header_image")
    suspend fun updateBanner(@Body body: BannerUploadRequest): retrofit2.Response<Unit>

    @DELETE("https://api-mobile.soundcloud.com/you/profile/header_image")
    suspend fun deleteBanner(): retrofit2.Response<Unit>

    /**
     * A user's reposts as SoundCloud's own app reads them: the only place that gives what they wrote with each
     * one. api-v2 has a "caption" field on the same items but always leaves it empty. Needs the user's session.
     */
    @GET("https://api-mobile.soundcloud.com/users/soundcloud:users:{userId}/reposts")
    suspend fun getUserRepostCaptions(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 100
    ): MobileRepostCollection

    @GET("stream/users/{userId}")
    suspend fun getUserReposts(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 30,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): RepostCollection

    @POST("https://api-mobile.soundcloud.com/reposts/tracks/soundcloud:tracks:{trackId}")
    suspend fun repostTrack(
        @Path("trackId") trackId: Long,
        @Body body: Map<String, String> = emptyMap()
    ): retrofit2.Response<okhttp3.ResponseBody>

    @DELETE("https://api-mobile.soundcloud.com/reposts/tracks/soundcloud:tracks:{trackId}")
    suspend fun deleteRepost(@Path("trackId") trackId: Long): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/likes/tracks/create")
    suspend fun likeTrack(
        @Body body: TrackLikeRequest
    ): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/likes/tracks/delete")
    suspend fun unlikeTrack(
        @Body body: TrackLikeRequest
    ): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/likes/playlists/create")
    suspend fun likePlaylist(
        @Body body: PlaylistLikeRequest
    ): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/likes/playlists/delete")
    suspend fun unlikePlaylist(
        @Body body: PlaylistLikeRequest
    ): retrofit2.Response<Unit>

    @GET("users/{userId}/track_likes")
    suspend fun getUserTrackLikes(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 100,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): TrackLikesResponse

    @GET("search/tracks")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): BasicTrackCollection

    @GET("search/tracks")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 50,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): BasicTrackCollection

    @GET("search/tracks")
    suspend fun searchTracksStrict(
        @Query("q") query: String = "*",
        @Query("filter.genre_or_tag") tag: String,
        @Query("sort") sort: String,
        @Query("limit") limit: Int = 50,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): BasicTrackCollection

    @GET("recent-tracks/{tag}")
    suspend fun getRecentTracksByTag(
        @Path("tag") tag: String,
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): BasicTrackCollection

    @GET("search/tracks")
    suspend fun searchTracksPop(
        @Query("q") query: String,
        @Query("sort") sort: String = "popular",
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): BasicTrackCollection

    @GET("search/users")
    suspend fun searchUsers(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): UserCollection

    @GET("https://api-mobile.soundcloud.com/search/query")
    suspend fun getSearchCategoryPage(
        @Query("q") query: String,
        @Query("resolver") resolver: String? = null,
        @Query("layout") layout: String = "soundcloud:layouts:category_page",
        @Query("version") version: String = "v10"
    ): com.google.gson.JsonObject

    @GET("https://api-mobile.soundcloud.com/search/query")
    suspend fun getSearchLandingPage(
        @Query("q") query: String = " ",
        @Query("layout") layout: String = "soundcloud:layouts:landing_page",
        @Query("version") version: String = "v10"
    ): com.google.gson.JsonObject

    @GET("https://api-mobile.soundcloud.com/conversations")
    suspend fun getInbox(
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): InboxCollection

    @GET("https://api-mobile.soundcloud.com/conversations")
    suspend fun getConversations(@Query("limit") limit: Int = 30): com.alananasss.kittytune.data.messages.ApiConversationPage

    @GET("https://api-mobile.soundcloud.com/conversations/unread")
    suspend fun getUnreadConversations(): com.alananasss.kittytune.data.messages.ApiConversationPage

    @GET("https://api-mobile.soundcloud.com/conversations/{conversation}/messages")
    suspend fun getMessages(
        @Path("conversation") conversation: String,
        @Query("limit") limit: Int = 30
    ): com.alananasss.kittytune.data.messages.ApiMessagePage

    @POST("https://api-mobile.soundcloud.com/conversations/{conversation}")
    suspend fun sendConversationMessage(
        @Path("conversation") conversation: String,
        @Body body: com.alananasss.kittytune.data.messages.ApiSendMessage
    ): retrofit2.Response<com.alananasss.kittytune.data.messages.ApiMessageSent>

    @PUT("https://api-mobile.soundcloud.com/conversations/{conversation}/status")
    suspend fun markConversationRead(
        @Path("conversation") conversation: String,
        @Body body: com.alananasss.kittytune.data.messages.ApiReadStatus
    ): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/conversations/{userId}/can-send")
    suspend fun canSendMessage(@Path("userId") userId: Long): com.alananasss.kittytune.data.messages.ApiCanSend

    @GET("https://api-mobile.soundcloud.com/configuration/conversations")
    suspend fun getConversationSettings(): com.alananasss.kittytune.data.messages.ApiConversationSettings

    @PUT("https://api-mobile.soundcloud.com/configuration/conversations")
    suspend fun updateConversationSettings(
        @Body body: com.alananasss.kittytune.data.messages.ApiConversationSettings
    ): retrofit2.Response<Unit>

    @GET
    suspend fun getConversationsPage(@Url url: String): com.alananasss.kittytune.data.messages.ApiConversationPage

    @GET
    suspend fun getMessagesPage(@Url url: String): com.alananasss.kittytune.data.messages.ApiMessagePage

    @GET("https://api-mobile.soundcloud.com/conversations/{conversationId}/messages")
    suspend fun getConversationMessages(
        @Path("conversationId") conversationId: String,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): MessageCollection

    @POST("https://api-mobile.soundcloud.com/conversations/{conversationId}")
    suspend fun sendMessage(
        @Path("conversationId") conversationId: String,
        @Body request: SendMessageRequest
    ): MessageSentResponse

    @GET
    suspend fun getLikersNextPage(@Url url: String): LikerCollection

    @GET
    suspend fun getRepostersNextPage(@Url url: String): ReposterCollection

    @GET
    suspend fun getInPlaylistsNextPage(@Url url: String): InPlaylistCollection

    @GET
    suspend fun getRelatedTracksNextPage(@Url url: String): BasicTrackCollection

    @GET
    suspend fun getRepostsNextPage(@Url url: String): RepostCollection

    @GET
    suspend fun getActivitiesNextPage(@Url url: String): ActivitiesResponse

    @GET
    suspend fun getConversationsNextPage(@Url url: String): InboxCollection

    @GET
    suspend fun getMessagesNextPage(@Url url: String): MessageCollection

    @GET
    suspend fun getSearchTracksNextPage(@Url url: String): BasicTrackCollection

    @GET
    suspend fun getSearchUsersNextPage(@Url url: String): UserCollection

    @GET
    suspend fun getTrackLikesNextPage(@Url url: String): TrackLikesResponse

    @GET
    suspend fun getUserTracksNextPage(@Url url: String): BasicTrackCollection

    @GET("users/{userId}/followings")
    suspend fun getUserFollowings(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 50,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): UserCollection

    @GET
    suspend fun getUserCollectionNextPage(@Url url: String): UserCollection

    @GET("playlists/{playlistId}/likers")
    suspend fun getPlaylistLikers(
        @Path("playlistId") playlistId: Long,
        @Query("limit") limit: Int = 50
    ): LikerCollection

    @GET("playlists/{playlistId}/reposters")
    suspend fun getPlaylistReposters(
        @Path("playlistId") playlistId: Long,
        @Query("limit") limit: Int = 50
    ): ReposterCollection

    @PUT("https://api-mobile.soundcloud.com/playlists/soundcloud:playlists:{id}")
    suspend fun updatePlaylist(
        @Path("id") id: Long,
        @Body request: PlaylistUpdateRequest
    ): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/playlists")
    suspend fun createPlaylist(
        @Body request: PlaylistCreateRequest
    ): retrofit2.Response<com.google.gson.JsonElement>

    /** A new playlist of the account with the songs of [urn]: one of its own, or a SoundCloud mix or station. */
    @POST("https://api-mobile.soundcloud.com/playlists/{urn}/copy")
    suspend fun copyPlaylist(
        @Path("urn") urn: String,
        @Body request: PlaylistCopyRequest
    ): retrofit2.Response<com.google.gson.JsonElement>

    @GET("https://api-v2.soundcloud.com/search/suggest/tags")
    suspend fun searchTags(
        @Query("q") query: String,
        @Query("limit") limit: Int = 10
    ): TagSuggestionResponse

    @DELETE("https://api-mobile.soundcloud.com/playlists/soundcloud:playlists:{id}")
    suspend fun deletePlaylist(@Path("id") id: Long): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/follows/users/soundcloud:users:{userId}")
    suspend fun followUser(
        @Path("userId") userId: Long,
        @Body body: Map<String, String> = emptyMap()
    ): retrofit2.Response<Unit>

    @DELETE("https://api-mobile.soundcloud.com/follows/users/soundcloud:users:{userId}")
    suspend fun unfollowUser(@Path("userId") userId: Long): retrofit2.Response<Unit>

    /** Who shared a link: `{"token": <si>}` → the sharer's user, 404 when unknown (SharerFetcher). */
    @POST("https://api-mobile.soundcloud.com/sharer-id/identify-sharer")
    suspend fun identifySharer(@Body body: Map<String, String>): retrofit2.Response<com.google.gson.JsonElement>

    @GET("https://api.soundcloud.com/me/followings/{userId}")
    suspend fun checkFollowState(@Path("userId") userId: Long): retrofit2.Response<Unit>

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getUserFollowersGraphQL(
        @Body request: GraphQlFollowsRequest
    ): GraphQlUserFollowersResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getUserFollowingsGraphQL(
        @Body request: GraphQlFollowsRequest
    ): GraphQlUserFollowingsResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getUserProfileGraphQL(
        @Body request: GraphQlRequest
    ): GraphQlUserProfileResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getFeaturedPlaylistsGraphQL(
        @Body request: FeaturedPlaylistsGraphQlRequest
    ): FeaturedPlaylistsGraphQlResponse

    @GET("users/{userId}")
    suspend fun getUser(@Path("userId") userId: Long): User

    @GET("users/{userId}/tracks")
    suspend fun getUserTracks(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 20,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): BasicTrackCollection

    @GET("users/{userId}/toptracks")
    suspend fun getUserTopTracks(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 10
    ): BasicTrackCollection

    @GET("users/{userId}/comments")
    suspend fun getUserComments(
        @Path("userId") userId: Long,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: String? = null,
        @Query("linked_partitioning") linkedPartitioning: Int = 1
    ): CommentCollection

    @GET
    suspend fun getUserCommentsNextPage(@Url url: String): CommentCollection

    @POST("https://api-mobile.soundcloud.com/tracks/soundcloud:tracks:{trackId}/comments")
    suspend fun postComment(
        @Path("trackId") trackId: Long,
        @Body body: MobileCreateCommentRequest,
        @Query("secret_token") secretToken: String? = null
    ): MobileApiComment

    @DELETE("https://api-mobile.soundcloud.com/comments/soundcloud:comments:{commentId}")
    suspend fun deleteComment(@Path("commentId") commentId: Long): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/comments/spam")
    suspend fun reportComment(@Body body: ReportCommentRequest): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/you/blockings")
    suspend fun getBlockedUsers(): List<String>

    @PUT("https://api-mobile.soundcloud.com/you/blockings/soundcloud:users:{userId}")
    suspend fun blockUser(@Path("userId") userId: Long, @Query("reported") reported: Boolean = false): retrofit2.Response<Unit>

    @DELETE("https://api-mobile.soundcloud.com/you/blockings/soundcloud:users:{userId}")
    suspend fun unblockUser(@Path("userId") userId: Long): retrofit2.Response<Unit>

    @POST("https://api-mobile.soundcloud.com/recently-played/contexts/v2")
    suspend fun pushRecentlyPlayed(
        @Body request: ApiCollection<ApiRecentlyPlayed>
    ): retrofit2.Response<Unit>

    @GET("https://api-mobile.soundcloud.com/recently-played/contexts/v2")
    suspend fun getRecentlyPlayedContexts(
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int? = null
    ): retrofit2.Response<ApiCollection<ApiRecentlyPlayed>>

    @GET
    suspend fun getRecentlyPlayedContextsNext(
        @Url url: String
    ): retrofit2.Response<ApiCollection<ApiRecentlyPlayed>>

    @DELETE("https://api-mobile.soundcloud.com/recently-played/contexts/all")
    suspend fun clearRecentlyPlayedContexts(): retrofit2.Response<Unit>

    /** The last plays, up to 500, newest first, each with its whole track: read as a stream. */
    @retrofit2.http.Streaming
    @GET("https://api-v2.soundcloud.com/me/play-history/tracks")
    suspend fun getListenedTracks(@Query("limit") limit: Int = 500): okhttp3.ResponseBody

    @GET
    suspend fun getStreamNextPage(@Url url: String): StreamResponse

    @GET("https://api-mobile.soundcloud.com/recently-played/tracks")
    suspend fun getPlayHistory(
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int? = null
    ): retrofit2.Response<ApiCollection<ApiRecentlyPlayed>>

    @GET
    suspend fun getPlayHistoryNext(
        @Url url: String
    ): retrofit2.Response<ApiCollection<ApiRecentlyPlayed>>

    @DELETE("https://api-mobile.soundcloud.com/recently-played/tracks/all")
    suspend fun clearPlayHistory(): retrofit2.Response<Unit>


    @POST
    suspend fun postGraphQl(@Url url: String, @Body request: GraphQlRequest): JsonObject

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun postMusicImportGraphQl(@Body request: GraphQlRequest): JsonObject

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getRelatedLikersGraphQL(
        @Body request: RelatedLikersRequest
    ): RelatedLikersResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getMyLikesCollectionsGraphQL(
        @Body request: GraphQlLikesCollectionsRequest = GraphQlLikesCollectionsRequest()
    ): GraphQlLikesCollectionsResponse

    @GET("https://api-mobile.soundcloud.com/you/upload-eligibility")
    suspend fun getUploadEligibility(): UploadEligibilityResponse

    @POST("https://api-mobile.soundcloud.com/you/upload-policy")
    suspend fun fetchUploadPolicy(
        @Body request: UploadPolicyRequest
    ): UploadPolicyResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun createTrackGraphQl(
        @Body request: CreateTrackGraphQlRequest
    ): CreateTrackGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun createTranscodingGraphQl(
        @Body request: CreateTranscodingGraphQlRequest
    ): CreateTranscodingGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun getTranscodingStatusGraphQl(
        @Body request: TranscodingStatusGraphQlRequest
    ): TranscodingStatusGraphQlResponse

    @PUT("https://api-mobile.soundcloud.com/tracks/{trackUrn}/artwork")
    suspend fun uploadTrackArtwork(
        @Path("trackUrn", encoded = true) trackUrn: String,
        @Body request: ArtworkUploadRequest
    ): retrofit2.Response<Unit>

    @PUT("https://api-mobile.soundcloud.com/playlists/{playlistUrn}/artwork")
    suspend fun uploadPlaylistArtwork(
        @Path("playlistUrn", encoded = true) playlistUrn: String,
        @Body request: ArtworkUploadRequest
    ): retrofit2.Response<Unit>

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun fetchEditableTrackGraphQl(
        @Body request: FetchEditableTrackGraphQlRequest
    ): FetchEditableTrackGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun editTrackGraphQl(
        @Body request: EditTrackGraphQlRequest
    ): EditTrackGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun deleteTrackGraphQl(
        @Body request: DeleteTrackGraphQlRequest
    ): DeleteTrackGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun fetchBuyModuleGraphQl(
        @Body request: FetchBuyModuleGraphQlRequest
    ): FetchBuyModuleGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun createBuyModuleGraphQl(
        @Body request: CreateBuyModuleGraphQlRequest
    ): CreateBuyModuleGraphQlResponse

    @POST("https://graph.soundcloud.com/graphql")
    suspend fun deleteBuyModuleGraphQl(
        @Body request: DeleteBuyModuleGraphQlRequest
    ): DeleteBuyModuleGraphQlResponse

    @DELETE("https://api-mobile.soundcloud.com/tracks/soundcloud:tracks:{trackId}")
    suspend fun deleteTrackRest(
        @Path("trackId") trackId: Long
    ): retrofit2.Response<Unit>
}

suspend fun SoundCloudApi.getMePreferMobile(
    fallback: User? = null,
    preserveEditableFieldsFromFallback: Boolean = false,
): User {
    val mobileUser = runCatching { getMeMobileV2().user }
        .getOrNull()
        ?.toDomainUser(
            fallback = fallback,
            preserveEditableFieldsFromFallback = preserveEditableFieldsFromFallback,
        )
    if (mobileUser != null && mobileUser.id > 0L) return mobileUser
    return getMe()
}

data class ApiRecentlyPlayed(
    @com.google.gson.annotations.SerializedName("played_at") val playedAt: Long,
    @com.google.gson.annotations.SerializedName("urn") val urn: String
)

data class ApiLink(
    @com.google.gson.annotations.SerializedName("href") val href: String? = null
)

data class ApiCollection<T>(
    @com.google.gson.annotations.SerializedName("collection") val collection: List<T> = emptyList(),
    @com.google.gson.annotations.SerializedName("next_href") val nextHref: String? = null,
    @com.google.gson.annotations.SerializedName("query_urn") val queryUrn: String? = null,
    @com.google.gson.annotations.SerializedName("_links") val links: Map<String, ApiLink>? = null
) {
    val nextUrl: String?
        get() = nextHref ?: links?.get("next")?.href
}

data class TrackLikeItem(
    @com.google.gson.annotations.SerializedName("target_urn") val targetUrn: String
)

data class TrackLikeRequest(
    @com.google.gson.annotations.SerializedName("likes") val likes: List<TrackLikeItem>
)

data class PlaylistLikeItem(
    @com.google.gson.annotations.SerializedName("target_urn") val targetUrn: String
)

data class PlaylistLikeRequest(
    @com.google.gson.annotations.SerializedName("likes") val likes: List<PlaylistLikeItem>
)

class SearchAutocomplete(@com.google.gson.annotations.SerializedName("collection") val collection: List<Proposal>? = null) {
    class Proposal(@com.google.gson.annotations.SerializedName("query") val query: String? = null)
}
