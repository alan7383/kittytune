package com.alananasss.kittytune.data.yearlyplayback

import android.content.Context
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/**
 * Repository for official SoundCloud Wrapped / Yearly Playback data.
 *
 * Implements parity with SoundCloud's decompiled repository:
 * - Queries the official fan and creator editions for each supported story year.
 * - Converts raw Timeline and BackgroundTracks into typed [Block] representations
 */
class YearlyPlaybackRepository(private val context: Context) {

    private val api = RetrofitClient.create(context)

    companion object {

        private val TIMELINE_SCHEMA = """
            __typename
            ... on ArtboardItem {
                backgroundTrackId
                durationMs
                artboardId
                shareUrn
                textRuns {
                    key
                    value
                }
                actions {
                    __typename
                    ... on DeeplinkAction {
                        trigger
                        deeplink
                    }
                    ... on TogglePlaylistLikeAction {
                        trigger
                        playlistUrn
                        stateBinding
                    }
                }
            }
            ... on SavePlaylistItem {
                backgroundTrackId
                durationMs
                artworkUrl
                backgroundImageUrl
                text
                activeTitle
                inactiveTitle
                urn
            }
            ... on OpenInsightsItem {
                backgroundTrackId
                durationMs
                backgroundImageUrl
                text
                title
            }
        """.trimIndent()

        private val BACKGROUND_TRACKS_SCHEMA = """
            backgroundTrackId
            track {
                __typename
                ... on Track {
                    urn
                    title
                    fullDuration
                    snipDuration
                    waveformUrl
                    artworkUrlTemplate
                    permalinkUrl
                    user {
                        urn
                        name
                        username
                        avatarUrl
                    }
                }
            }
        """.trimIndent()

        const val LATEST_WRAPPED_STORY_YEAR = 2026

        internal fun storyField(year: Int, target: YearlyPlaybackTarget): String? {
            if (year !in 2025..LATEST_WRAPPED_STORY_YEAR) return null
            val edition = if (target == YearlyPlaybackTarget.CREATOR) "Creator" else "Fan"
            return "yearly${edition}Playback$year"
        }

        internal fun storyRequest(year: Int, target: YearlyPlaybackTarget, previewOnly: Boolean): GraphQlRequest? {
            val field = storyField(year, target) ?: return null
            val supportsUpsell = year >= 2026
            val operationArguments = if (supportsUpsell) "(\$includeUpsell: Boolean!)" else ""
            val arguments = if (supportsUpsell) "(includeUpsell: \$includeUpsell)" else ""
            val selection = if (previewOnly) "assets { assetId }" else """
                assets { assetId url }
                timeline { $TIMELINE_SCHEMA }
                backgroundTracks { $BACKGROUND_TRACKS_SCHEMA }
            """.trimIndent()
            return GraphQlRequest(
                "YearlyPlayback",
                "query YearlyPlayback$operationArguments { $field$arguments { $selection } }",
                if (supportsUpsell) mapOf("includeUpsell" to false) else emptyMap<String, Boolean>(),
            )
        }

        fun parseTimeline(
            timelineArray: JsonArray,
            bgTracksArray: JsonArray,
            gson: Gson = Gson()
        ): List<Block> {
            val bgTracksMap = mutableMapOf<String, ApiYearlyTrackStub>()
            bgTracksArray.forEach { elem ->
                if (elem.isJsonObject) {
                    val bgTrackObj = elem.asJsonObject
                    val id = bgTrackObj.stringOrNull("backgroundTrackId")
                    val trackObj = if (bgTrackObj.has("track") && !bgTrackObj.get("track")!!.isJsonNull) {
                        bgTrackObj.getAsJsonObject("track")
                    } else null
                    if (id != null && trackObj != null) {
                        try {
                            val stub = gson.fromJson(trackObj, ApiYearlyTrackStub::class.java)
                            bgTracksMap[id] = stub
                        } catch (_: Throwable) {}
                    }
                }
            }

            val blocks = mutableListOf<Block>()
            timelineArray.forEachIndexed { index, elem ->
                if (!elem.isJsonObject) return@forEachIndexed
                val item = elem.asJsonObject
                val typeName = item.stringOrNull("__typename").orEmpty()
                val bgId = item.stringOrNull("backgroundTrackId")
                val duration = item.get("durationMs")?.takeIf { it.isJsonPrimitive }?.asInt?.takeIf { it > 0 } ?: 5000
                val bgTrack = bgId?.let { bgTracksMap[it] }

                when (typeName) {
                    "ArtboardItem" -> {
                        val artboardId = item.stringOrNull("artboardId") ?: "Artboard_$index"
                        val textRuns = if (item.has("textRuns") && !item.get("textRuns")!!.isJsonNull && item.get("textRuns")!!.isJsonArray) {
                            item.getAsJsonArray("textRuns")!!.mapNotNull { runElem ->
                                if (runElem.isJsonObject) {
                                    val r = runElem.asJsonObject
                                    val k = r.stringOrNull("key")
                                    val v = r.stringOrNull("value")
                                    if (k != null && v != null) ArtBoardTextRun(k, v) else null
                                } else null
                            }
                        } else {
                            emptyList()
                        }
                        val parsedActions = item.get("actions")?.takeIf { it.isJsonArray }?.asJsonArray
                            ?.mapNotNull { actionElem ->
                                val obj = actionElem.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                                when (obj.stringOrNull("__typename")) {
                                    "TogglePlaylistLikeAction" -> {
                                        val urn = obj.stringOrNull("playlistUrn") ?: return@mapNotNull null
                                        ArtboardAction.TogglePlaylistLike(
                                            trigger = obj.stringOrNull("trigger").orEmpty(),
                                            playlistUrn = urn,
                                            stateBinding = obj.stringOrNull("stateBinding").orEmpty()
                                        )
                                    }
                                    "DeeplinkAction" -> {
                                        val deeplink = obj.stringOrNull("deeplink") ?: return@mapNotNull null
                                        ArtboardAction.Deeplink(
                                            trigger = obj.stringOrNull("trigger").orEmpty(),
                                            deeplink = deeplink
                                        )
                                    }
                                    else -> null
                                }
                            }.orEmpty()
                        blocks.add(
                            Block.ArtBoard(
                                artboardId = artboardId,
                                durationMs = duration,
                                index = index,
                                backgroundTrack = bgTrack,
                                textRuns = textRuns,
                                shareUrn = item.stringOrNull("shareUrn"),
                                playlistUrn = parsedActions
                                    .filterIsInstance<ArtboardAction.TogglePlaylistLike>()
                                    .firstOrNull()
                                    ?.playlistUrn,
                                actions = parsedActions
                            )
                        )
                    }
                    "SavePlaylistItem" -> {
                        val rawArtwork = item.stringOrNull("artworkUrl").orEmpty()
                        val artworkUrl = if (rawArtwork.isNotEmpty() && rawArtwork != "null") {
                            rawArtwork
                        } else {
                            bgTrack?.artworkUrlTemplate.orEmpty()
                        }
                        val backgroundImageUrl = item.stringOrNull("backgroundImageUrl").orEmpty()
                        val text = item.stringOrNull("text").orEmpty()
                        val activeTitle = item.stringOrNull("activeTitle") ?: "Save to Your Library"
                        val inactiveTitle = item.stringOrNull("inactiveTitle") ?: "Saved to Library"
                        val urn = item.stringOrNull("urn").orEmpty()
                        // Use the real numeric ID (not hashCode) so isPlaylistLiked matches
                        // what toggleSavePlaylist stores in LikeRepository.
                        val plId = com.alananasss.kittytune.ui.yearlyplayback.YearlyPlaybackViewModel.extractPlaylistId(urn)
                        val isLiked = com.alananasss.kittytune.data.LikeRepository.isPlaylistLiked(plId)
                        blocks.add(
                            Block.SavePlaylist(
                                artboardId = "SavePlaylist_$index",
                                durationMs = duration,
                                index = index,
                                backgroundTrack = bgTrack,
                                playlistArtwork = artworkUrl,
                                backgroundImageUrl = backgroundImageUrl,
                                text = text,
                                activeTitle = activeTitle,
                                inactiveTitle = inactiveTitle,
                                playlistUrn = urn,
                                isLiked = isLiked
                            )
                        )
                    }
                    "OpenInsightsItem" -> {
                        val title = item.stringOrNull("title").orEmpty()
                        val text = item.stringOrNull("text").orEmpty()
                        val backgroundImageUrl = item.stringOrNull("backgroundImageUrl").orEmpty()
                        blocks.add(
                            Block.OpenInsights(
                                artboardId = "FinalSlide",
                                durationMs = duration,
                                index = index,
                                backgroundTrack = bgTrack,
                                backgroundImageUrl = backgroundImageUrl,
                                text = text,
                                title = title
                            )
                        )
                    }
                }
            }

            return blocks
        }
        internal fun parseSoundCloudResponse(
            json: JsonObject,
            target: YearlyPlaybackTarget,
            year: Int,
        ): YearlyPlaybackData? {
            val dataObj = json.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val key = storyField(year, target) ?: return null
            if (!dataObj.has(key) || dataObj.get(key)!!.isJsonNull) return YearlyPlaybackData(emptyList())

            val playbackData = dataObj.get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: return YearlyPlaybackData(emptyList())
            val timelineArray = playbackData.get("timeline")?.takeIf { it.isJsonArray }?.asJsonArray ?: return YearlyPlaybackData(emptyList())
            val bgTracksArray = playbackData.get("backgroundTracks")?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray()
            val assetsArray = playbackData.get("assets")?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray()

            var riveUrl: String? = null
            val imageAssets = mutableListOf<ApiYearlyPlaybackAsset>()

            assetsArray.forEach { elem ->
                if (elem.isJsonObject) {
                    val obj = elem.asJsonObject
                    val id = obj.stringOrNull("assetId").orEmpty()
                    val url = obj.stringOrNull("url").orEmpty()
                    if (url.substringBefore('?').endsWith(".riv", ignoreCase = true) ||
                        (id.startsWith("ysc", ignoreCase = true) && url.isNotBlank())
                    ) {
                        riveUrl = url
                    } else if (url.isNotEmpty()) {
                        imageAssets.add(ApiYearlyPlaybackAsset(id, url))
                    }
                }
            }

            val blocks = parseTimeline(timelineArray, bgTracksArray)
            return YearlyPlaybackData(
                blocks = blocks,
                riveAssetUrl = riveUrl,
                imageAssets = imageAssets
            )
        }
    }

    suspend fun isPlaybackAvailable(year: Int, target: YearlyPlaybackTarget): Boolean = withContext(Dispatchers.IO) {
        val request = storyRequest(year, target, previewOnly = true) ?: return@withContext false
        val field = storyField(year, target) ?: return@withContext false
        try {
            val response = api.postGraphQl("https://graph.soundcloud.com/graphql", request)
            response.getAsJsonObject("data")?.get(field)?.takeIf { it.isJsonObject }
                ?.asJsonObject?.getAsJsonArray("assets")?.size()?.let { it > 0 } == true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    internal suspend fun fetchHubAvailability(userId: String, featuredYear: Int, isGuest: Boolean): WrappedHubAvailability =
        withContext(Dispatchers.IO) {
            if (isGuest || userId.isBlank()) return@withContext WrappedHubAvailability(isChecking = false)

            val playlists = (featuredYear downTo 2023).map { year ->
                async {
                    val available = try {
                        val playlist = com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                            .fetchPlaylistResult(api, "soundcloud:system-playlists:your-playback:$userId:$year")
                            .playlist
                        playlist.id > 0 || (playlist.trackCount ?: 0) > 0 || !playlist.tracks.isNullOrEmpty()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                    year to available
                }
            }
            val fans = (2025..featuredYear).map { year ->
                async { year to isPlaybackAvailable(year, YearlyPlaybackTarget.FAN) }
            }
            val creator = async { featuredYear to isPlaybackAvailable(featuredYear, YearlyPlaybackTarget.CREATOR) }
            WrappedHubAvailability(
                isChecking = false,
                playlistAvailable = playlists.awaitAll().toMap(),
                fanStoryAvailable = fans.awaitAll().toMap(),
                creatorStoryAvailable = mapOf(creator.await()),
            )
        }

    suspend fun fetchData(target: YearlyPlaybackTarget, requestedYear: Int): Result<YearlyPlaybackData> =
        withContext(Dispatchers.IO) {
            val request = storyRequest(requestedYear, target, previewOnly = false)
                ?: return@withContext Result.success(YearlyPlaybackData(emptyList()))
            try {
                val response = api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                Result.success(parseSoundCloudResponse(response, target, requestedYear) ?: YearlyPlaybackData(emptyList()))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    suspend fun fetchPlaylistByUrn(urn: String): com.alananasss.kittytune.domain.Playlist? = withContext(Dispatchers.IO) {
        if (urn.isBlank()) return@withContext null
        try {
            val normalizedUrn = com.alananasss.kittytune.data.network.normalizePlaylistUrnOrNull(urn)
                ?: return@withContext null
            com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                .fetchPlaylistResult(api, normalizedUrn)
                .playlist
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

}


private fun JsonObject.stringOrNull(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString
