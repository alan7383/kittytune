package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.utils.Config
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class SoundCloudPlaylistRepositoryTest {
    private val gson = Gson()

    private fun tempDir(): File = Files.createTempDirectory("sc-playlist-cache-test").toFile().apply {
        deleteOnExit()
    }

    private fun sampleMobileTrack(id: Long, title: String = "Track $id", withMedia: Boolean = true): MobileApiTrack {
        val mediaJson = if (withMedia) {
            """
            "media": {
              "transcodings": [
                {
                  "url": "https://api-mobile.soundcloud.com/media/soundcloud:tracks:$id/uuid-$id/stream/hls",
                  "preset": "aac_160k",
                  "duration": 180000,
                  "snipped": false,
                  "type": "stream",
                  "quality": "sq",
                  "format": { "protocol": "hls", "mime_type": "audio/mp4; codecs=\"mp4a.40.2\"" }
                }
              ]
            },
            """.trimIndent()
        } else ""
        val raw = """
            {
              "urn": "soundcloud:tracks:$id",
              "title": "$title",
              "full_duration": 180000,
              "permalink": "track-$id",
              "permalink_url": "https://soundcloud.com/artist/track-$id",
              "artwork_url_template": "https://i1.sndcdn.com/artworks-$id-{size}.jpg",
              $mediaJson
              "_embedded": {
                "user": { "urn": "soundcloud:users:99", "username": "Artist" },
                "stats": { "playback_count": 500, "likes_count": 20, "reposts_count": 3, "comments_count": 1 }
              }
            }
        """.trimIndent()
        return gson.fromJson(raw, MobileApiTrack::class.java)
    }

    private fun sampleMobilePlaylist(
        urn: String = "soundcloud:playlists:1749043491",
        title: String = "amen break",
        trackCount: Int = 2,
        duration: Long = 360_000L,
        updatedAt: String? = "2026/10/25 18:20:44 +0000",
        sharing: String = "public",
        likes: Int = 10,
        reposts: Int = 2,
        isAlbum: Boolean = false,
        setType: String = "",
        isSystem: Boolean = false,
        secretToken: String? = null,
        permalinkUrl: String = "https://soundcloud.com/miss_funnel/sets/breakcore",
        releaseDate: String? = "",
    ): MobileApiPlaylist = MobileApiPlaylist(
        urn = urn,
        title = title,
        trackCount = trackCount,
        duration = duration,
        updatedAt = updatedAt,
        sharing = sharing,
        isAlbum = isAlbum,
        setType = setType,
        isSystemPlaylist = isSystem,
        secretToken = secretToken,
        permalinkUrl = permalinkUrl,
        releaseDate = releaseDate,
        embedded = MobileApiPlaylistRelatedResources(
            user = MobileApiUser(urn = "soundcloud:users:134", username = "Felix"),
            stats = MobileApiPlaylistStats(repostsCount = reposts, likesCount = likes),
        ),
    )

    private class FakeApiBuilder {
        var onGetInfo: (urn: String, secretToken: String?) -> MobileApiPlaylistInfoResponse = { urn, _ ->
            error("Unexpected getPlaylistInfoMobile($urn)")
        }
        var onFetchPlaylists: (urns: List<String>) -> ApiCollection<MobileApiPlaylist> = { urns ->
            error("Unexpected fetchPlaylistsMobile($urns)")
        }
        var onGetTrack: (trackId: Long, secretToken: String?) -> MobileApiTrack = { id, _ ->
            error("Unexpected getTrackMobile($id)")
        }
        var onFetchTracks: (urns: List<String>) -> ApiCollection<MobileApiTrack> = { urns ->
            error("Unexpected fetchTracksMobile($urns)")
        }
        var onGetTracksPage: (url: String) -> ApiCollection<MobileApiTrack> = { url ->
            error("Unexpected getMobileTracksPage($url)")
        }
        var onResolve: (identifier: String) -> MobileApiResolvedResource = { id ->
            error("Unexpected resolveMobile($id)")
        }
        var onSearchPlaylists: (query: String, limit: Int) -> ApiCollection<MobileApiPlaylist> = { q, _ ->
            error("Unexpected searchPlaylistsMobile($q)")
        }
        var onSearchAlbums: (query: String, limit: Int) -> ApiCollection<MobileApiPlaylist> = { q, _ ->
            error("Unexpected searchAlbumsMobile($q)")
        }
        var onGetPlaylistsNextPage: (url: String) -> ApiCollection<MobileApiPlaylist> = { url ->
            error("Unexpected getMobilePlaylistsNextPage($url)")
        }
        var onGetUserPlaylists: (userId: Long, limit: Int) -> ApiCollection<MobileApiPlaylistPost> = { id, _ ->
            error("Unexpected getUserPlaylistsMobile($id)")
        }
        var onGetUserAlbums: (userId: Long, limit: Int) -> ApiCollection<MobileApiPlaylistPost> = { id, _ ->
            error("Unexpected getUserAlbumsMobile($id)")
        }
        var onGetMyPlaylistPosts: () -> ApiCollection<MobileApiPostItem> = {
            error("Unexpected getMyPlaylistPostsMobile()")
        }
        var onGetMyPlaylistPostsNextPage: (url: String) -> ApiCollection<MobileApiPostItem> = { url ->
            error("Unexpected getMyPlaylistPostsMobileNextPage($url)")
        }
        var onDeltaV2: (req: MobileDeltaSyncRequest) -> MobileDeltaSyncResponse = {
            error("Unexpected deltaSyncCollectionsV2")
        }
        var onDeltaV3: (req: MobileDeltaSyncRequest) -> MobileDeltaSyncResponse = {
            error("Unexpected deltaSyncCollectionsV3")
        }

        val infoCalls = CopyOnWriteArrayList<Pair<String, String?>>()
        val fetchPlaylistCalls = CopyOnWriteArrayList<List<String>>()
        val fetchTrackCalls = CopyOnWriteArrayList<List<String>>()
        val resolveCalls = CopyOnWriteArrayList<String>()

        fun build(): SoundCloudApi = Proxy.newProxyInstance(
            SoundCloudApi::class.java.classLoader,
            arrayOf(SoundCloudApi::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getPlaylistInfoMobile" -> {
                    val urn = args[0] as String
                    val token = args[1] as String?
                    infoCalls += urn to token
                    onGetInfo(urn, token)
                }
                "fetchPlaylistsMobile" -> {
                    val req = args[0] as MobileUrnsFetchRequest
                    fetchPlaylistCalls += req.urns
                    onFetchPlaylists(req.urns)
                }
                "getTrackMobile" -> onGetTrack(args[0] as Long, args[1] as String?)
                "fetchTracksMobile" -> {
                    val req = args[0] as MobileUrnsFetchRequest
                    fetchTrackCalls += req.urns
                    onFetchTracks(req.urns)
                }
                "getMobileTracksPage" -> onGetTracksPage(args[0] as String)
                "resolveMobile" -> {
                    val identifier = args[0] as String
                    resolveCalls += identifier
                    onResolve(identifier)
                }
                "searchPlaylistsMobile" -> onSearchPlaylists(args[0] as String, args[1] as Int)
                "searchAlbumsMobile" -> onSearchAlbums(args[0] as String, args[1] as Int)
                "getMobilePlaylistsNextPage" -> onGetPlaylistsNextPage(args[0] as String)
                "getUserPlaylistsMobile" -> onGetUserPlaylists(args[0] as Long, args[1] as Int)
                "getUserAlbumsMobile" -> onGetUserAlbums(args[0] as Long, args[1] as Int)
                "getMyPlaylistPostsMobile" -> onGetMyPlaylistPosts()
                "getMyPlaylistPostsMobileNextPage" -> onGetMyPlaylistPostsNextPage(args[0] as String)
                "deltaSyncCollectionsV2" -> onDeltaV2(args[0] as MobileDeltaSyncRequest)
                "deltaSyncCollectionsV3" -> onDeltaV3(args[0] as MobileDeltaSyncRequest)
                else -> error("Unexpected SoundCloudApi method: ${method.name}")
            }
        } as SoundCloudApi
    }

    private fun newFetcher(dir: File = tempDir(), maxDisk: Int = 24): Pair<SoundCloudPlaylistFetcher, MutableMap<String, String>> {
        val tokens = mutableMapOf<String, String>()
        val cache = SoundCloudPlaylistCache(maxMemoryEntries = 16, maxDiskEntries = maxDisk, initialDiskDir = File(dir, "cache"))
        val fetcher = SoundCloudPlaylistFetcher(
            cache = cache,
            tokenLookup = { urn -> normalizePlaylistUrnOrNull(urn)?.let { tokens[it] } },
            tokenRemember = { urn, token ->
                val key = normalizePlaylistUrnOrNull(urn)
                val clean = token?.trim()?.takeIf { it.isNotEmpty() }
                if (key != null && clean != null) tokens[key] = clean
            },
        )
        return fetcher to tokens
    }

    @Test
    fun coldFetchCachesToDiskWithMediaAndSurvivesRestart() = runBlocking {
        val dir = tempDir()
        val fake = FakeApiBuilder()
        val meta = sampleMobilePlaylist()
        fake.onGetInfo = { _, _ ->
            MobileApiPlaylistInfoResponse(
                playlist = meta,
                tracks = ApiCollection(listOf(sampleMobileTrack(1), sampleMobileTrack(2))),
            )
        }
        fake.onFetchPlaylists = { ApiCollection(listOf(meta)) }
        val api = fake.build()

        val (fetcher1, _) = newFetcher(dir)
        val first = fetcher1.fetchPlaylistResult(api, meta.urn!!)
        assertFalse(first.fromCache)
        assertEquals(1, fake.infoCalls.size)
        assertEquals(0, fake.fetchPlaylistCalls.size)
        assertEquals(2, first.playlist.tracks?.size)
        assertEquals("aac_160k", first.playlist.tracks?.first()?.media?.transcodings?.first()?.preset)

        // Simulate app restart with a brand new in-memory cache pointed at the same disk directory.
        val (fetcher2, _) = newFetcher(dir)
        val peeked = fetcher2.peekCached(meta.urn!!)
        assertNotNull(peeked)
        assertEquals(listOf(1L, 2L), peeked!!.tracks?.map { it.id })
        assertEquals(
            "https://api-mobile.soundcloud.com/media/soundcloud:tracks:1/uuid-1/stream/hls",
            peeked.tracks?.first()?.media?.transcodings?.first()?.url,
        )

        val second = fetcher2.fetchPlaylistResult(api, meta.urn!!)
        assertTrue(second.fromCache)
        assertFalse(second.metadataChanged)
        assertEquals(1, fake.infoCalls.size)
        assertEquals(1, fake.fetchPlaylistCalls.size)
        assertEquals(listOf(1L, 2L), second.playlist.tracks?.map { it.id })
    }

    @Test
    fun revalidationMergesLightweightMetadataWithoutRefetchingTracks() = runBlocking {
        val fake = FakeApiBuilder()
        val initialMeta = sampleMobilePlaylist(likes = 10, reposts = 2, title = "Old Title")
        val updatedMeta = initialMeta.copy(
            title = "New Title",
            embedded = initialMeta.embedded?.copy(stats = MobileApiPlaylistStats(repostsCount = 9, likesCount = 44)),
        )
        fake.onGetInfo = { _, _ ->
            MobileApiPlaylistInfoResponse(initialMeta, ApiCollection(listOf(sampleMobileTrack(1), sampleMobileTrack(2))))
        }
        fake.onFetchPlaylists = { ApiCollection(listOf(updatedMeta)) }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        fetcher.fetchPlaylistResult(api, initialMeta.urn!!)
        val reopened = fetcher.fetchPlaylistResult(api, initialMeta.urn!!)

        assertTrue(reopened.fromCache)
        assertTrue(reopened.metadataChanged)
        assertEquals(1, fake.infoCalls.size)
        assertEquals(1, fake.fetchPlaylistCalls.size)
        assertEquals("New Title", reopened.playlist.title)
        assertEquals(44, reopened.playlist.likesCount)
        assertEquals(9, reopened.playlist.repostsCount)
        assertEquals(listOf(1L, 2L), reopened.playlist.tracks?.map { it.id })
    }

    @Test
    fun revalidationRefetchesWhenTrackAddedReorderedDurationOrVisibilityChanges() = runBlocking {
        val fake = FakeApiBuilder()
        val v1 = sampleMobilePlaylist(trackCount = 2, duration = 360_000L, updatedAt = "2026/10/01 10:00:00 +0000")
        val v2Added = v1.copy(trackCount = 3, duration = 540_000L, updatedAt = "2026/10/02 10:00:00 +0000")
        val v3Reordered = v2Added.copy(updatedAt = "2026/10/03 10:00:00 +0000")
        val v4LaggedTimestamp = v3Reordered.copy(trackCount = 4) // same updated_at!
        val v5DurationOnly = v4LaggedTimestamp.copy(duration = 550_000L) // same updated_at & count!
        val v6Visibility = v5DurationOnly.copy(sharing = "private") // same updated_at, count, duration!

        var currentMeta = v1
        var currentTracks = listOf(sampleMobileTrack(1), sampleMobileTrack(2))
        fake.onGetInfo = { _, _ -> MobileApiPlaylistInfoResponse(currentMeta, ApiCollection(currentTracks)) }
        fake.onFetchPlaylists = { ApiCollection(listOf(currentMeta)) }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        assertEquals(listOf(1L, 2L), fetcher.fetchPlaylistResult(api, v1.urn!!).playlist.tracks?.map { it.id })
        assertEquals(1, fake.infoCalls.size)

        // Added track
        currentMeta = v2Added
        currentTracks = listOf(sampleMobileTrack(1), sampleMobileTrack(2), sampleMobileTrack(3))
        val r2 = fetcher.fetchPlaylistResult(api, v1.urn!!)
        assertFalse(r2.fromCache)
        assertEquals(listOf(1L, 2L, 3L), r2.playlist.tracks?.map { it.id })
        assertEquals(2, fake.infoCalls.size)

        // Reordered tracks (same count & duration)
        currentMeta = v3Reordered
        currentTracks = listOf(sampleMobileTrack(3), sampleMobileTrack(1), sampleMobileTrack(2))
        val r3 = fetcher.fetchPlaylistResult(api, v1.urn!!)
        assertFalse(r3.fromCache)
        assertEquals(listOf(3L, 1L, 2L), r3.playlist.tracks?.map { it.id })
        assertEquals(3, fake.infoCalls.size)

        // Timestamp lagged, count changed
        currentMeta = v4LaggedTimestamp
        currentTracks = listOf(sampleMobileTrack(3), sampleMobileTrack(1), sampleMobileTrack(2), sampleMobileTrack(4))
        assertFalse(fetcher.fetchPlaylistResult(api, v1.urn!!).fromCache)
        assertEquals(4, fake.infoCalls.size)

        // Duration changed
        currentMeta = v5DurationOnly
        assertFalse(fetcher.fetchPlaylistResult(api, v1.urn!!).fromCache)
        assertEquals(5, fake.infoCalls.size)

        // Sharing flipped
        currentMeta = v6Visibility
        assertFalse(fetcher.fetchPlaylistResult(api, v1.urn!!).fromCache)
        assertEquals(6, fake.infoCalls.size)
    }

    @Test
    fun systemPlaylistsNeverCacheAndAllowNonNumericUrns() = runBlocking {
        val fake = FakeApiBuilder()
        val sysUrn = "soundcloud:system-playlists:charts-top:all-music:us"
        val meta = sampleMobilePlaylist(
            urn = sysUrn,
            title = "Top 50",
            updatedAt = "1970/01/01 00:00:00 +0000",
            isSystem = true,
        )
        fake.onGetInfo = { _, _ -> MobileApiPlaylistInfoResponse(meta, ApiCollection(listOf(sampleMobileTrack(7)))) }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val first = fetcher.fetchPlaylistResult(api, sysUrn)
        val second = fetcher.fetchPlaylistResult(api, sysUrn)

        assertFalse(first.fromCache)
        assertFalse(second.fromCache)
        assertEquals(2, fake.infoCalls.size)
        assertEquals(0, fake.fetchPlaylistCalls.size)
        assertEquals(0L, first.playlist.id)
        assertEquals(sysUrn, first.playlist.urn)
        assertNull(fetcher.peekCached(sysUrn))
    }

    @Test
    fun epochUpdatedAtOnRegularPlaylistSkipsRevalidationAndRefetches() = runBlocking {
        val fake = FakeApiBuilder()
        val meta = sampleMobilePlaylist(updatedAt = "1970/01/01 00:00:00 +0000")
        fake.onGetInfo = { _, _ -> MobileApiPlaylistInfoResponse(meta, ApiCollection(listOf(sampleMobileTrack(1)))) }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        fetcher.fetchPlaylistResult(api, meta.urn!!)
        val second = fetcher.fetchPlaylistResult(api, meta.urn!!)
        assertFalse(second.fromCache)
        assertEquals(2, fake.infoCalls.size)
        assertEquals(0, fake.fetchPlaylistCalls.size)
    }

    @Test
    fun forceRefreshAlwaysBypassesFetchRevalidation() = runBlocking {
        val fake = FakeApiBuilder()
        val meta = sampleMobilePlaylist()
        fake.onGetInfo = { _, _ -> MobileApiPlaylistInfoResponse(meta, ApiCollection(listOf(sampleMobileTrack(1)))) }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        fetcher.fetchPlaylistResult(api, meta.urn!!)
        val forced = fetcher.fetchPlaylistResult(api, meta.urn!!, forceRefresh = true)
        assertFalse(forced.fromCache)
        assertEquals(2, fake.infoCalls.size)
        assertEquals(0, fake.fetchPlaylistCalls.size)
    }

    @Test
    fun privatePlaylistSecretTokenExtractionAndFallbackWhenFetchReturnsEmpty() = runBlocking {
        assertEquals(
            "s-AbCd1234",
            PlaylistSecretTokenStore.extractFromUrl("https://soundcloud.com/user/sets/my-set/s-AbCd1234?si=abc"),
        )
        assertEquals(
            "s-XyZ98765",
            PlaylistSecretTokenStore.extractFromUrl("https://soundcloud.com/user/sets/my-set?utm_source=x&secret_token=s-XyZ98765"),
        )
        assertEquals(
            "https://soundcloud.com/user/sets/my-set?secret_token=s-XyZ98765",
            PlaylistSecretTokenStore.sanitizeResolveUrl("https://soundcloud.com/user/sets/my-set?utm_source=x&secret_token=s-XyZ98765"),
        )
        assertEquals(
            "https://soundcloud.com/user/sets/my-set/s-AbCd1234",
            PlaylistSecretTokenStore.sanitizeResolveUrl("https://soundcloud.com/user/sets/my-set/s-AbCd1234?si=xyz"),
        )

        val fake = FakeApiBuilder()
        val urn = "soundcloud:playlists:555000"
        val meta = sampleMobilePlaylist(
            urn = urn,
            sharing = "private",
            secretToken = "s-AbCd1234",
            permalinkUrl = "https://soundcloud.com/user/sets/my-set/s-AbCd1234",
        )
        fake.onResolve = { MobileApiResolvedResource(urn = urn, playlist = meta) }
        fake.onGetInfo = { _, _ -> MobileApiPlaylistInfoResponse(meta, ApiCollection(listOf(sampleMobileTrack(42)))) }
        fake.onFetchPlaylists = { ApiCollection(emptyList()) } // Non-owner: /playlists/fetch omits shared private set.
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val resolved = fetcher.resolvePlaylist(api, "https://soundcloud.com/user/sets/my-set/s-AbCd1234?si=abc")
        assertEquals(555000L, resolved.id)
        assertEquals("my-set", resolved.permalink)
        assertEquals("s-AbCd1234", resolved.secretToken)
        assertEquals(listOf(urn to "s-AbCd1234"), fake.infoCalls.toList())

        // Re-fetching by URN without passing explicit token reuses the remembered token and falls through to /info.
        val reopened = fetcher.fetchPlaylistResult(api, urn)
        assertFalse(reopened.fromCache)
        assertEquals(1, fake.fetchPlaylistCalls.size)
        assertEquals(2, fake.infoCalls.size)
        assertEquals("s-AbCd1234", fake.infoCalls[1].second)
    }

    @Test
    fun notFoundOrForbiddenInvalidatesCacheAndTransientFetchErrorFallsThrough() = runBlocking {
        val fake = FakeApiBuilder()
        val meta = sampleMobilePlaylist()
        val callCount = AtomicInteger(0)
        fake.onGetInfo = { _, _ ->
            if (callCount.incrementAndGet() <= 2) {
                MobileApiPlaylistInfoResponse(meta, ApiCollection(listOf(sampleMobileTrack(1))))
            } else {
                throw HttpException(Response.error<Any>(404, "{}".toResponseBody("application/json".toMediaType())))
            }
        }
        var fetchThrows = true
        fake.onFetchPlaylists = {
            if (fetchThrows) throw IOException("transient")
            ApiCollection(emptyList())
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        fetcher.fetchPlaylistResult(api, meta.urn!!)
        // Transient IOException on /playlists/fetch -> safely calls /info
        val recovered = fetcher.fetchPlaylistResult(api, meta.urn!!)
        assertFalse(recovered.fromCache)
        assertNotNull(fetcher.peekCached(meta.urn!!))

        // Deleted playlist -> /playlists/fetch returns empty -> /info returns 404 -> cache evicted
        fetchThrows = false
        try {
            fetcher.fetchPlaylistResult(api, meta.urn!!)
            fail("Expected HttpException(404)")
        } catch (e: HttpException) {
            assertEquals(404, e.code())
        }
        assertNull(fetcher.peekCached(meta.urn!!))
    }

    @Test
    fun followsNextUrlWhenTracksPaginatedAndStopsOnDuplicateCursor() = runBlocking {
        val fake = FakeApiBuilder()
        val meta = sampleMobilePlaylist(trackCount = 3)
        fake.onGetInfo = { _, _ ->
            MobileApiPlaylistInfoResponse(
                playlist = meta,
                tracks = ApiCollection(listOf(sampleMobileTrack(1), sampleMobileTrack(2)), nextHref = "https://api-mobile.soundcloud.com/page2"),
            )
        }
        fake.onGetTracksPage = { url ->
            assertEquals("https://api-mobile.soundcloud.com/page2", url)
            ApiCollection(listOf(sampleMobileTrack(3)), nextHref = "https://api-mobile.soundcloud.com/page2")
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val result = fetcher.fetchPlaylistResult(api, meta.urn!!)
        assertEquals(listOf(1L, 2L, 3L), result.playlist.tracks?.map { it.id })
    }

    @Test
    fun diskCacheEvictsOldestEntriesAndSupportsInvalidationAndClear() = runBlocking {
        val dir = tempDir()
        val (fetcher, _) = newFetcher(dir, maxDisk = 2)
        val fake = FakeApiBuilder()
        fake.onGetInfo = { urn, _ ->
            val id = parseSoundCloudUrnId(urn)
            MobileApiPlaylistInfoResponse(sampleMobilePlaylist(urn = urn, title = "P$id"), ApiCollection(listOf(sampleMobileTrack(id))))
        }
        val api = fake.build()

        fetcher.fetchPlaylistResult(api, "soundcloud:playlists:1")
        Thread.sleep(15)
        fetcher.fetchPlaylistResult(api, "soundcloud:playlists:2")
        Thread.sleep(15)
        fetcher.fetchPlaylistResult(api, "soundcloud:playlists:3")

        val cacheFiles = File(dir, "cache").listFiles { f -> f.name.endsWith(".json.gz") }.orEmpty()
        assertEquals(2, cacheFiles.size)

        fetcher.cache.invalidate(3L)
        assertNull(fetcher.peekCached("soundcloud:playlists:3"))

        fetcher.cache.clear()
        val remaining = File(dir, "cache").listFiles { f -> f.name.endsWith(".json.gz") }.orEmpty()
        assertEquals(0, remaining.size)
    }

    @Test
    fun fetchTracksByIdsBatchesInChunksAndPreservesDistinctOrder() = runBlocking {
        val fake = FakeApiBuilder()
        fake.onFetchTracks = { urns ->
            ApiCollection(urns.reversed().map { sampleMobileTrack(parseSoundCloudUrnId(it)) })
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val input = listOf(0L, -5L) + (1L..450L).toList() + listOf(10L, 20L)
        val fetched = fetcher.fetchTracksByIds(api, input, chunkSize = 200, maxConcurrency = 4)

        assertEquals(450, fetched.size)
        assertEquals((1L..450L).toList(), fetched.map { it.id })
        assertEquals(listOf(50, 200, 200), fake.fetchTrackCalls.map { it.size }.sorted())
    }

    @Test
    fun fetchPlaylistsMetadataBatchesAndDirectStationUrlsSkipResolve() = runBlocking {
        val fake = FakeApiBuilder()
        fake.onFetchPlaylists = { urns ->
            ApiCollection(urns.map { sampleMobilePlaylist(urn = it, title = "Meta $it") })
        }
        fake.onGetInfo = { urn, _ ->
            MobileApiPlaylistInfoResponse(sampleMobilePlaylist(urn = urn, isSystem = true), ApiCollection(listOf(sampleMobileTrack(1))))
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val metaMap = fetcher.fetchPlaylistsMetadata(
            api,
            listOf("soundcloud:playlists:1", "soundcloud:playlists:2", "soundcloud:playlists:1"),
            chunkSize = 1,
        )
        assertEquals(setOf("soundcloud:playlists:1", "soundcloud:playlists:2"), metaMap.keys)
        assertEquals(2, fake.fetchPlaylistCalls.size)

        val station = fetcher.resolvePlaylist(api, "https://soundcloud.com/discover/sets/track-stations:1140875632")
        assertEquals("soundcloud:system-playlists:track-stations:1140875632", station.urn)
        assertEquals(0, fake.resolveCalls.size)
    }

    @Test
    fun mobileModelsFormatTagsAlbumsAndNullMediaProperly() {
        assertEquals("breakcore \"drum and bass\" dnb", formatSoundCloudTagList(listOf("breakcore", "drum and bass", " ", "dnb")))
        assertNull(formatSoundCloudTagList(null))

        val album = sampleMobilePlaylist(isAlbum = true, setType = "album", releaseDate = "2026-06-05").toDomainPlaylist()
        assertNotNull(album)
        assertTrue(album!!.isRealAlbum)
        assertEquals("2026-06-05", album.releaseDate)

        val blankRelease = sampleMobilePlaylist(releaseDate = "").toDomainPlaylist()
        assertNull(blankRelease?.releaseDate)

        val noMedia = sampleMobileTrack(10L, withMedia = false).toDomainTrack()
        assertNull(noMedia?.media)

        val withMedia = sampleMobileTrack(11L, withMedia = true).toDomainTrack()
        assertEquals(1, withMedia?.media?.transcodings?.size)
        assertEquals("track-11", withMedia?.permalink)
    }

    @Test
    fun retrofitClientSelectsOfficialClientIdForApiMobileInGuestMode() {
        assertEquals(Config.OFFICIAL_CLIENT_ID, RetrofitClient.resolveClientIdForHost("api-mobile.soundcloud.com", hasToken = false))
        assertEquals(Config.OFFICIAL_CLIENT_ID, RetrofitClient.resolveClientIdForHost("api-mobile.soundcloud.com", hasToken = true))
        assertEquals(Config.OFFICIAL_CLIENT_ID, RetrofitClient.resolveClientIdForHost("api-v2.soundcloud.com", hasToken = true))
        assertEquals(Config.CLIENT_ID, RetrofitClient.resolveClientIdForHost("api-v2.soundcloud.com", hasToken = false))

        assertTrue(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/playlists/soundcloud:playlists:1/info"))
        assertTrue(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/resolve"))
        assertTrue(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/tracks/soundcloud:tracks:123"))
        assertTrue(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/media/soundcloud:tracks:123/uuid/stream/progressive"))
        assertTrue(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/search/playlists_without_albums"))
        assertFalse(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/tracks/soundcloud:tracks:123/editable"))
        assertFalse(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/tracks/soundcloud:tracks:123/metadata"))
        assertFalse(RetrofitClient.canRetryWithoutAuth("POST", "api-mobile.soundcloud.com", "/playlists/fetch"))
        assertFalse(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/me"))
        assertFalse(RetrofitClient.canRetryWithoutAuth("GET", "api-mobile.soundcloud.com", "/you/posts_and_reposts/playlists"))
    }

    @Test
    fun searchPlaylistsAlbumsAndUserListingsUseMobileNextLink() = runBlocking {
        val fake = FakeApiBuilder()
        fake.onSearchPlaylists = { q, limit ->
            assertEquals("breakcore", q)
            assertEquals(15, limit)
            ApiCollection(
                collection = listOf(sampleMobilePlaylist(urn = "soundcloud:playlists:101", title = "BC 1")),
                links = mapOf("next" to ApiLink("https://api-mobile.soundcloud.com/search/playlists_without_albums?next=1")),
            )
        }
        fake.onSearchAlbums = { q, limit ->
            assertEquals("skrillex", q)
            assertEquals(10, limit)
            ApiCollection(
                collection = listOf(sampleMobilePlaylist(urn = "soundcloud:playlists:202", title = "SOMA", isAlbum = true, setType = "album")),
                links = mapOf("next" to ApiLink("https://api-mobile.soundcloud.com/search/albums?next=1")),
            )
        }
        fake.onGetPlaylistsNextPage = { url ->
            assertTrue(url.contains("next=1"))
            ApiCollection(collection = listOf(sampleMobilePlaylist(urn = "soundcloud:playlists:102", title = "BC 2")))
        }
        fake.onGetUserPlaylists = { userId, limit ->
            assertEquals(856062L, userId)
            assertEquals(200, limit)
            ApiCollection(collection = listOf(MobileApiPlaylistPost(sampleMobilePlaylist(urn = "soundcloud:playlists:303", title = "Set"))))
        }
        fake.onGetUserAlbums = { userId, limit ->
            assertEquals(856062L, userId)
            assertEquals(50, limit)
            ApiCollection(collection = listOf(MobileApiPlaylistPost(sampleMobilePlaylist(urn = "soundcloud:playlists:404", title = "LP", isAlbum = true, setType = "album"))))
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val plPage1 = fetcher.searchPlaylists(api, "breakcore", limit = 15)
        assertEquals(listOf(101L), plPage1.collection.map { it.id })
        assertEquals("https://api-mobile.soundcloud.com/search/playlists_without_albums?next=1", plPage1.next_href)

        val plPage2 = fetcher.getPlaylistsNextPage(api, plPage1.next_href!!)
        assertEquals(listOf(102L), plPage2.collection.map { it.id })
        assertNull(plPage2.next_href)

        val albPage = fetcher.searchAlbums(api, "skrillex", limit = 10)
        assertEquals(listOf(202L), albPage.collection.map { it.id })
        assertTrue(albPage.collection.first().isRealAlbum)

        assertEquals(listOf(303L), fetcher.fetchUserPlaylists(api, 856062L, limit = 200).collection.map { it.id })
        assertEquals(listOf(404L), fetcher.fetchUserAlbums(api, 856062L, limit = 50).collection.map { it.id })
    }

    @Test
    fun fetchMyPlaylistsAndRepostsSeparatesRecordsHydratesAndRemembersSecretTokens() = runBlocking {
        val fake = FakeApiBuilder()
        val page1Item1 = gson.fromJson(
            """{"playlist_post":{"target_urn":"soundcloud:playlists:10","created_at":"2026-01-01T10:00:00Z","caption":null}}""",
            MobileApiPostItem::class.java,
        )
        val page1Item2 = gson.fromJson(
            """{"playlist_repost":{"target_urn":"soundcloud:playlists:30","created_at":"2026-03-01T12:00:00Z","caption":"fire"}}""",
            MobileApiPostItem::class.java,
        )
        val page2Item = gson.fromJson(
            """{"playlist_post":{"target_urn":"soundcloud:playlists:20","created_at":"2026-05-15T08:30:00Z"}}""",
            MobileApiPostItem::class.java,
        )
        fake.onGetMyPlaylistPosts = {
            ApiCollection(
                collection = listOf(page1Item1, page1Item2),
                links = mapOf("next" to ApiLink("https://api-mobile.soundcloud.com/you/posts_and_reposts/playlists?next=2")),
            )
        }
        var nextCalls = 0
        fake.onGetMyPlaylistPostsNextPage = { url ->
            nextCalls++
            assertEquals("https://api-mobile.soundcloud.com/you/posts_and_reposts/playlists?next=2", url)
            ApiCollection(
                collection = listOf(page2Item),
                // Duplicate cursor must stop pagination cleanly.
                links = mapOf("next" to ApiLink("https://api-mobile.soundcloud.com/you/posts_and_reposts/playlists?next=2")),
            )
        }
        fake.onFetchPlaylists = { urns ->
            assertEquals(setOf("soundcloud:playlists:10", "soundcloud:playlists:20", "soundcloud:playlists:30"), urns.toSet())
            ApiCollection(
                listOf(
                    sampleMobilePlaylist(urn = "soundcloud:playlists:10", title = "Public Own"),
                    sampleMobilePlaylist(
                        urn = "soundcloud:playlists:20",
                        title = "Private Own",
                        sharing = "private",
                        secretToken = "s-PrivToken99",
                        permalinkUrl = "https://soundcloud.com/me/sets/private-own/s-PrivToken99",
                    ),
                    sampleMobilePlaylist(urn = "soundcloud:playlists:30", title = "Reposted"),
                )
            )
        }
        val api = fake.build()
        val (fetcher, tokens) = newFetcher()

        val result = fetcher.fetchMyPlaylistsAndReposts(api)
        assertEquals(1, nextCalls)
        assertEquals(1, fake.fetchPlaylistCalls.size)
        // Sorted newest-first by created_at (20 is May, 10 is Jan).
        assertEquals(listOf(20L, 10L), result.created.map { it.playlist.id })
        assertEquals("private", result.created[0].playlist.sharing)
        assertEquals("s-PrivToken99", tokens["soundcloud:playlists:20"])
        assertEquals(listOf(30L), result.reposted.map { it.playlist.id })
        assertTrue(result.created[0].timestampMs > result.created[1].timestampMs)
    }

    @Test
    fun fetchMyLikedPlaylistsUsesDeltaV2IncludesSystemPlaylistsAndAppliesRemoves() = runBlocking {
        val fake = FakeApiBuilder()
        fake.onDeltaV2 = { req ->
            assertNull(req.cursor)
            assertNull(req.snapshot.likes?.tracks)
            assertEquals(emptyList<MobileDeltaSyncEntity>(), req.snapshot.likes?.playlists)
            MobileDeltaSyncResponse(
                updates = MobileDeltaUpdatedCollections(
                    likes = MobileDeltaUpdatedEntities(
                        playlists = listOf(
                            MobileDeltaUpdate("add", "soundcloud:playlists:11", "2026-02-10T00:00:00Z"),
                            MobileDeltaUpdate("add", "soundcloud:playlists:12", "2026-04-01T00:00:00Z"),
                            MobileDeltaUpdate("remove", "soundcloud:playlists:12", "2026-04-02T00:00:00Z"),
                            MobileDeltaUpdate("add", "soundcloud:system-playlists:artist-stations:856062", "2026/06/01 12:00:00 +0000"),
                            MobileDeltaUpdate("add", "soundcloud:tracks:999", "2026-07-01T00:00:00Z"),
                        )
                    )
                )
            )
        }
        fake.onFetchPlaylists = { urns ->
            assertEquals(
                setOf("soundcloud:playlists:11", "soundcloud:system-playlists:artist-stations:856062"),
                urns.toSet(),
            )
            ApiCollection(
                listOf(
                    sampleMobilePlaylist(urn = "soundcloud:playlists:11", title = "Liked"),
                    sampleMobilePlaylist(
                        urn = "soundcloud:system-playlists:artist-stations:856062",
                        title = "Skrillex",
                        isSystem = true,
                        updatedAt = "1970/01/01 00:00:00 +0000",
                        permalinkUrl = "https://soundcloud.com/discover/sets/artist-stations:856062",
                    ),
                )
            )
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val liked = fetcher.fetchMyLikedPlaylists(api)
        assertEquals(2, liked.size)
        assertEquals("soundcloud:system-playlists:artist-stations:856062", liked[0].urn)
        assertTrue(liked[0].isSystemPlaylist)
        assertEquals(856062L, liked[0].playlist.id)
        assertEquals("soundcloud:playlists:11", liked[1].urn)
        assertFalse(liked[1].isSystemPlaylist)
        assertTrue(liked[0].timestampMs > liked[1].timestampMs)
    }

    @Test
    fun aStationIsUnlikedUnderSoundCloudsNumber() {
        assertEquals("soundcloud:system-playlists:track-stations:7", likeTargetUrn(99L, "https://soundcloud.com/discover/sets/track-stations:7"))
        assertEquals("soundcloud:system-playlists:artist-stations:9", likeTargetUrn(99L, "https://soundcloud.com/discover/sets/artist-stations%3A9"))
        assertEquals("soundcloud:playlists:99", likeTargetUrn(99L, "https://soundcloud.com/a/sets/b"))
        assertEquals("soundcloud:playlists:99", likeTargetUrn(99L, null))
    }

    @Test
    fun theLikesAskForStationsAsTheOfficialAppDoes() {
        for (name in listOf("deltaSyncCollectionsV2", "deltaSyncCollectionsV3")) {
            val headers = SoundCloudApi::class.java.declaredMethods.single { it.name == name }.getAnnotation(retrofit2.http.Headers::class.java)
            assertEquals(listOf("App-Requested-Features: system_playlist_in_library=true"), headers?.value?.toList())
        }
    }

    @Test
    fun fetchMyLikedPlaylistsFallsBackToPaginatedDeltaV3OnV2Error() = runBlocking {
        val fake = FakeApiBuilder()
        fake.onDeltaV2 = {
            MobileDeltaSyncResponse(
                meta = MobileDeltaMeta(
                    errors = MobileDeltaCollectionErrors(
                        likes = MobileDeltaEntityErrors(playlists = MobileDeltaError(code = 400, description = "use v3"))
                    )
                )
            )
        }
        val v3Cursors = mutableListOf<MobileDeltaSyncCursor?>()
        fake.onDeltaV3 = { req ->
            val cur = req.cursor?.playlists
            v3Cursors += cur
            if (cur == null) {
                MobileDeltaSyncResponse(
                    updates = MobileDeltaUpdatedCollections(
                        likes = MobileDeltaUpdatedEntities(
                            playlists = listOf(MobileDeltaUpdate("add", "soundcloud:playlists:1", "2026-05-01T00:00:00Z"))
                        )
                    ),
                    cursor = MobileDeltaSyncCursors(playlists = MobileDeltaSyncCursor("2026-05-01T00:00:00Z", "soundcloud:playlists:1")),
                )
            } else {
                MobileDeltaSyncResponse(
                    updates = MobileDeltaUpdatedCollections(
                        likes = MobileDeltaUpdatedEntities(
                            playlists = listOf(MobileDeltaUpdate("add", "soundcloud:playlists:2", "2026-04-01T00:00:00Z"))
                        )
                    ),
                    cursor = null,
                )
            }
        }
        fake.onFetchPlaylists = { urns ->
            ApiCollection(urns.map { sampleMobilePlaylist(urn = it) })
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        val liked = fetcher.fetchMyLikedPlaylists(api)
        assertEquals(2, v3Cursors.size)
        assertNull(v3Cursors[0])
        assertEquals("soundcloud:playlists:1", v3Cursors[1]?.urn)
        assertEquals(listOf(1L, 2L), liked.map { it.playlist.id })
    }

    @Test
    fun noLegacyApiV2PlaylistEndpointsRemainOnSoundCloudApi() {
        val methods = SoundCloudApi::class.java.declaredMethods.map { it.name }.toSet()
        val removed = listOf(
            "getPlaylist",
            "getSystemPlaylist",
            "getTrackStation",
            "getArtistStation",
            "resolvePlaylist",
            "getUserPlaylistLikes",
            "getPlaylistLikesNextPage",
            "getMyLibraryAll",
            "getStationLibraryNextPage",
            "searchPlaylists",
            "searchAlbums",
            "getSearchPlaylistsNextPage",
            "getUserCreatedPlaylists",
            "getMyPlaylistPosts",
            "getUserAlbums",
            "getTracksByIds",
            "getTrackById",
            "getStreamUrl",
        )
        for (name in removed) {
            assertFalse("Legacy api-v2 method $name must stay removed", name in methods)
        }
        val required = listOf(
            "getPlaylistInfoMobile",
            "fetchPlaylistsMobile",
            "getTrackMobile",
            "fetchTracksMobile",
            "resolveMobile",
            "searchPlaylistsMobile",
            "searchAlbumsMobile",
            "getMobilePlaylistsNextPage",
            "getMobilePlaylistPostsNextPage",
            "getMyPlaylistPostsMobile",
            "getMyPlaylistPostsMobileNextPage",
            "getUserPlaylistsMobile",
            "getUserAlbumsMobile",
            "deltaSyncCollectionsV2",
            "deltaSyncCollectionsV3",
        )
        for (name in required) {
            assertTrue("Expected mobile method $name on SoundCloudApi", name in methods)
        }
    }

    @Test
    fun toMobileMediaUrlRewritesOnlyLegacyApiV2MediaUrls() {
        assertEquals(
            "https://api-mobile.soundcloud.com/media/soundcloud:tracks:24715050/abc/stream/progressive?foo=1",
            toMobileMediaUrl("https://api-v2.soundcloud.com/media/soundcloud:tracks:24715050/abc/stream/progressive?foo=1"),
        )
        assertEquals(
            "https://api-mobile.soundcloud.com/media/soundcloud:tracks:24715050/abc/stream/hls",
            toMobileMediaUrl("http://api-v2.soundcloud.com/media/soundcloud:tracks:24715050/abc/stream/hls"),
        )
        val alreadyMobile = "https://api-mobile.soundcloud.com/media/soundcloud:tracks:1/u/stream/hls"
        assertEquals(alreadyMobile, toMobileMediaUrl(alreadyMobile))
        val cdn = "https://cf-media.sndcdn.com/track.128.mp3?Policy=xyz"
        assertEquals(cdn, toMobileMediaUrl(cdn))
        val otherV2 = "https://api-v2.soundcloud.com/tracks/1/comments"
        assertEquals(otherV2, toMobileMediaUrl(otherV2))
    }

    @Test
    fun fetchTrackByIdAndCsvStringHelpersUseMobileApi() = runBlocking {
        val fake = FakeApiBuilder()
        var captured: Pair<Long, String?>? = null
        fake.onGetTrack = { id, token ->
            captured = id to token
            sampleMobileTrack(id, title = "Single $id")
        }
        fake.onFetchTracks = { urns ->
            ApiCollection(urns.map { sampleMobileTrack(parseSoundCloudUrnId(it)) })
        }
        val api = fake.build()
        val (fetcher, _) = newFetcher()

        assertNull(fetcher.fetchTrackById(api, 0L))
        assertNull(fetcher.fetchTrackById(api, -10L))

        val single = fetcher.fetchTrackById(api, 2121158391L, "s-Secret")
        assertEquals(2121158391L, single?.id)
        assertEquals("Single 2121158391", single?.title)
        assertEquals(2121158391L to "s-Secret", captured)

        assertEquals(emptyList<Long>(), api.fetchTracksByIdStringMobile("").map { it.id })
        assertEquals(emptyList<Long>(), api.fetchTracksByIdStringMobile(" , bad , 0 , -1 ").map { it.id })
        val csv = api.fetchTracksByIdStringMobile(" 10, 20 ,bad, 10, 30 ")
        assertEquals(listOf(10L, 20L, 30L), csv.map { it.id })
    }

    @Test
    fun mobileApiTrackPreservesFullPublisherMetadata() {
        val raw = """
            {
              "urn": "soundcloud:tracks:777",
              "title": "Meta Track",
              "full_duration": 123000,
              "publisher_metadata": {
                "artist": "Orig Artist",
                "album_title": "Great Album",
                "release_title": "Great Release",
                "writer_composer": "Jane Composer",
                "explicit": true,
                "isrc": "US1234567890",
                "upc_or_ean": "0123456789012"
              }
            }
        """.trimIndent()
        val track = gson.fromJson(raw, MobileApiTrack::class.java).toDomainTrack()
        assertNotNull(track)
        val pm = track!!.publisherMetadata
        assertNotNull(pm)
        assertEquals("Great Album", pm!!.albumTitle)
        assertEquals("Great Release", pm.releaseTitle)
        assertEquals("Jane Composer", pm.composer)
        assertEquals(true, pm.explicit)
    }

    @Test
    fun systemPlaylistEpochTimestampsNormalizeToNullAndFallbackPreservesValidCreatedAt() {
        val systemMeta = sampleMobilePlaylist(
            urn = "soundcloud:system-playlists:deep-cuts:1204669792",
            title = "Deep Cuts",
            updatedAt = "1970/01/01 00:00:00 +0000",
            isSystem = true,
            permalinkUrl = "https://soundcloud.com/discover/sets/deep-cuts:1204669792",
        ).copy(createdAt = "1970-01-01T00:00:00Z")
        val systemDomain = systemMeta.toDomainPlaylist()!!
        assertNull(systemDomain.lastModified)
        assertNull(systemDomain.createdAt)
        assertNull(resolvePlaylistUpdatedTimestamp(systemDomain.lastModified, systemDomain.createdAt))

        val partialMeta = sampleMobilePlaylist(
            updatedAt = "1970/01/01 00:00:00 +0000",
        ).copy(createdAt = "2026-06-15T12:00:00Z")
        val partialDomain = partialMeta.toDomainPlaylist()!!
        assertNull(partialDomain.lastModified)
        assertEquals("2026-06-15T12:00:00Z", partialDomain.createdAt)
        assertEquals(
            "2026-06-15T12:00:00Z",
            resolvePlaylistUpdatedTimestamp(partialDomain.lastModified, partialDomain.createdAt),
        )
        assertEquals(
            "2026-06-15T12:00:00Z",
            resolvePlaylistUpdatedTimestamp("1970/01/01 00:00:00 +0000", "2026-06-15T12:00:00Z"),
        )

        assertNull(normalizeSoundCloudTimestampOrNull(null))
        assertNull(normalizeSoundCloudTimestampOrNull("   "))
        assertNull(normalizeSoundCloudTimestampOrNull("1970-01-01T00:00:00Z"))
        assertNull(normalizeSoundCloudTimestampOrNull("1970/01/01 00:00:00 +0000"))
        assertNull(normalizeSoundCloudTimestampOrNull("1970-01-01"))
        assertEquals("2026/10/25 18:20:44 +0000", normalizeSoundCloudTimestampOrNull(" 2026/10/25 18:20:44 +0000 "))

        assertNull(com.alananasss.kittytune.ui.library.parsePlaylistHeaderUpdatedMs(null))
        assertNull(com.alananasss.kittytune.ui.library.parsePlaylistHeaderUpdatedMs("1970-01-01T00:00:00Z"))
        assertNull(com.alananasss.kittytune.ui.library.parsePlaylistHeaderUpdatedMs("1970/01/01 00:00:00 +0000"))
        assertNull(com.alananasss.kittytune.ui.library.parsePlaylistHeaderUpdatedMs("1970-01-01"))
        assertNotNull(com.alananasss.kittytune.ui.library.parsePlaylistHeaderUpdatedMs("2026-10-25T18:20:44Z"))
    }
}
