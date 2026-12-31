    package com.alananasss.kittytune.data

    import android.content.Context
    import android.util.Log
    import com.alananasss.kittytune.audio.providers.AudioProviderOrderItem
    import com.alananasss.kittytune.audio.providers.ProviderIsrc
    import com.alananasss.kittytune.audio.providers.qobuz.QobuzAudioProvider
    import com.alananasss.kittytune.audio.providers.tidal.TidalAudioProvider
    import com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality
    import com.alananasss.kittytune.audio.providers.deezer.DeezerAudioProvider
    import com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality
    import com.alananasss.kittytune.data.local.PlayerPreferences
    import com.alananasss.kittytune.data.network.RetrofitClient
    import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
    import com.alananasss.kittytune.data.network.toMobileMediaUrl
    import com.alananasss.kittytune.domain.Track
    import com.alananasss.kittytune.data.spotify.spotifyCatalogTrackId
    import com.alananasss.kittytune.utils.Config
    import com.alananasss.kittytune.utils.NetworkUtils
    import com.zionhuang.innertube.YouTube
    import com.zionhuang.innertube.models.SongItem
    import kotlinx.coroutines.CoroutineScope
    import kotlinx.coroutines.Dispatchers
    import kotlinx.coroutines.SupervisorJob
    import kotlinx.coroutines.async
    import kotlinx.coroutines.withContext
    import okhttp3.Cookie
    import okhttp3.CookieJar
    import okhttp3.HttpUrl
    import okhttp3.OkHttpClient
    import okhttp3.RequestBody.Companion.toRequestBody
    import java.util.concurrent.ConcurrentHashMap
    import org.json.JSONObject
    import org.schabi.newpipe.extractor.NewPipe
    import org.schabi.newpipe.extractor.downloader.Downloader
    import org.schabi.newpipe.extractor.downloader.Request
    import org.schabi.newpipe.extractor.downloader.Response
    import org.schabi.newpipe.extractor.stream.StreamInfoItem
    import java.io.IOException

    private object ExtractorDownloader : Downloader() {
        private val baseClient = OkHttpClient.Builder()
            .cookieJar(object : CookieJar {
                private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    val host = url.host
                    val existing = cookieStore.getOrPut(host) { mutableListOf() }
                    val updated = existing.associateBy { it.name }.toMutableMap()
                    cookies.forEach { updated[it.name] = it }
                    cookieStore[host] = updated.values.toMutableList()
                }

                override fun loadForRequest(url: HttpUrl): List<Cookie> {
                    val host = url.host
                    val validCookies = mutableListOf<Cookie>()
                    cookieStore.forEach { (domain, domainCookies) ->
                        if (host == domain || host.endsWith(".$domain")) {
                            validCookies.addAll(domainCookies)
                        }
                    }
                    return validCookies
                }
            })
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                if (host.contains("youtube.com") || host.contains("youtu.be")) {
                    val existingCookies = request.headers("Cookie").joinToString("; ")
                    if (!existingCookies.contains("CONSENT=")) {
                        val newCookie = if (existingCookies.isNotEmpty()) "$existingCookies; CONSENT=YES+cb" else "CONSENT=YES+cb"
                        val newRequest = request.newBuilder()
                            .header("Cookie", newCookie)
                            .build()
                        return@addInterceptor chain.proceed(newRequest)
                    }
                }
                chain.proceed(request)
            }
            .build()

        private val client: OkHttpClient
            get() = com.alananasss.kittytune.data.network.ProxyManager.configureOkHttpClient(baseClient.newBuilder()).build()

        @Throws(IOException::class)
        override fun execute(request: Request): Response {
            val okHttpRequest = okhttp3.Request.Builder().url(request.url())
            request.headers().forEach { (key, values) ->
                values.forEach { value -> okHttpRequest.addHeader(key, value) }
            }

            when (request.httpMethod()) {
                "GET" -> okHttpRequest.get()
                "HEAD" -> okHttpRequest.head()
                "POST" -> {
                    val body = request.dataToSend()?.toRequestBody() ?: byteArrayOf().toRequestBody()
                    okHttpRequest.post(body)
                }
                else -> throw IOException("unsupported http method: ${request.httpMethod()}")
            }

            return client.newCall(okHttpRequest.build()).execute().use { response ->
                Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body?.string(),
                    response.request.url.toString()
                )
            }
        }
    }

    object StreamResolver {

        private const val TAG = "StreamResolver"
        private val client: OkHttpClient
            get() = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient()

        init {
            try {
                NewPipe.init(ExtractorDownloader)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init NewPipe extractor", e)
            }
        }


        /**
         * Whether SoundCloud will refuse to stream this track to us, so the YouTube fallback is the only
         * way to hear it.
         *
         * Judged on the policy fields alone. An absent media block used to count too, and that is wrong: a
         * `Track` with no transcodings is one nobody has asked the API about yet, not one the API refuses.
         * On the desktop, where liked tracks are slimmed for memory, that sent *every liked track* to
         * YouTube — a three-minute song playing for twenty seconds. This side does not slim, but any
         * partially-hydrated track (a search hit, a restored queue) has the same shape (issue #33).
         *
         * Nothing is lost: the SoundCloud path re-fetches a track whose transcodings are missing and decides
         * from the fresh data, and falls back from there if there is genuinely no usable candidate.
         */
        /**
         * How far a YouTube candidate's length may be from the track's before it is rejected.
         *
         * Wide enough for the usual differences — a fade, trailing silence, an intro on the upload — and far
         * too narrow for a snippet or a teaser to slip through.
         */
        private const val DURATION_TOLERANCE_SEC = 12L

        /** Where [raceInOrder] runs its attempts, so a loser can end on its own after the winner is returned. */
        private val providerRaceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun isRestricted(track: Track): Boolean {
            return track.policy == "SNIP" ||
                    track.policy == "BLOCK" ||
                    track.isSnipped ||
                    track.monetizationModel == "SUB_HIGH_TIER"
        }

        /**
         * Whether the API has told us that *this account* may not stream the track.
         *
         * `policy` is the per-account verdict: SoundCloud answers ALLOW for a Go+ track when the
         * account holds the subscription, and SNIP or BLOCK when it does not. `monetizationModel`
         * describes the track alone - every Go+ track is SUB_HIGH_TIER, subscriber or not - so a
         * decision resting on it sends a paying subscriber to the fallback instead of the stream
         * they are entitled to. Only [isRestricted] may read it, and only together with the
         * account's own tier.
         */
        fun isBlockedForAccount(track: Track): Boolean =
            track.policy == "SNIP" || track.policy == "BLOCK" || track.isSnipped

        /**
         * Ids of tracks the API told us, on the full payload, that this account may not stream.
         *
         * A queue often holds tracks in a lean form carrying no policy at all, so when one of those
         * failed the UI could not tell a subscription-only track from a network failure and reported
         * both as a connection problem. Recorded here once the full payload settles it, so the error
         * can name the real reason.
         */
        private val restrictedTrackIds: MutableSet<Long> =
            java.util.Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())

        fun markRestricted(trackId: Long) {
            restrictedTrackIds.add(trackId)
        }

        /** Whether [track] is known to be one SoundCloud will not stream to this account. */
        fun isKnownRestricted(track: Track): Boolean =
            isRestricted(track) || restrictedTrackIds.contains(track.id)

        /**
         * Touches the object so its NewPipe initializer has run; call before any direct extractor use
         * (the artist clips search, for one).
         */
        fun ensureExtractorReady() = Unit

        suspend fun resolveStream(context: Context, track: Track, forDownload: Boolean = false): String? {
            return resolveStreamWithDrm(context, track, forDownload)?.url
        }

        suspend fun resolveSoundCloudDirect(context: Context, track: Track): ResolvedStream? {
            return withContext(Dispatchers.IO) {
                resolveFromSoundCloudWithDrm(context, track, forDownload = false)
            }
        }

        /**
         * Resolves a stream suitable for audio analysis (BeatAnalyzer).
         * Prioritizes SoundCloud native streams (including Widevine CENC DRM streams),
         * falling back to YouTube NewPipe and other providers if resolution fails.
         */
        suspend fun resolveStreamForBeatAnalysis(context: Context, track: Track): ResolvedStream? {
            return withContext(Dispatchers.IO) {
                // A YouTube track's own video is the audio that plays: analysing anything else
                // (a search result, or the SoundCloud upload sharing its hashed id) gives the
                // transition the wrong beat grid.
                if (isYoutubeTrack(track)) {
                    return@withContext resolveFromYoutubeDirect(context, track)?.let { ResolvedStream(it, source = track.source ?: "youtube") }
                }
                // 1. Try SoundCloud stream directly (with Widevine DRM if protected)
                val scStream = try {
                    resolveFromSoundCloudWithDrm(context, track, forDownload = false)
                } catch (e: Exception) {
                    Log.w(TAG, "[BeatAnalysis] Failed resolving SoundCloud stream: ${e.message}")
                    null
                }
                if (scStream != null) {
                    Log.d(TAG, "[BeatAnalysis] Using SoundCloud stream for '${track.title}' (drm=${scStream.isDrmProtected})")
                    return@withContext scStream
                }

                // 2. YouTube NewPipe fallback if SoundCloud resolution failed
                val prefs = PlayerPreferences(context)
                if (prefs.getYouTubeFallbackEnabled()) {
                    Log.d(TAG, "[BeatAnalysis] Trying YouTube NewPipe fallback for '${track.title}'")
                    val ytUrl = try { resolveViaNewPipe(context, track) } catch (_: Exception) { null }
                    if (ytUrl != null) {
                        Log.d(TAG, "[BeatAnalysis] Got YouTube stream for '${track.title}'")
                        return@withContext ResolvedStream(ytUrl)
                    }
                }

                // 3. Other providers (Deezer, Qobuz, Tidal)
                val providerStream = try {
                    resolveViaProviders(context, track, forDownload = true)
                } catch (_: Exception) { null }
                if (providerStream != null) {
                    Log.d(TAG, "[BeatAnalysis] Using provider stream for '${track.title}'")
                    return@withContext providerStream
                }

                Log.d(TAG, "[BeatAnalysis] No stream found for '${track.title}'")
                null
            }
        }

        /**
         * Resolves a full-bandwidth, non-DRM stream suitable for ArtifactNet AI detection,
         * matching KittyTuneDesktop's stream resolution (`aac_160k` HLS / progressive first).
         */
        suspend fun resolveStreamForAiAnalysis(context: Context, track: Track): ResolvedStream? {
            return withContext(Dispatchers.IO) {
                if (isYoutubeTrack(track)) {
                    return@withContext resolveFromYoutubeDirect(context, track)?.let { ResolvedStream(it, source = track.source ?: "youtube") }
                }
                val scStream = try {
                    resolveFromSoundCloudWithDrm(
                        context = context,
                        track = track,
                        forDownload = false,
                        forceHighQualityNonDrm = true
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "[AiAnalysis] Failed resolving SoundCloud stream: ${e.message}")
                    null
                }
                if (scStream != null && !scStream.isDrmProtected) {
                    return@withContext scStream
                }

                val providerStream = try {
                    resolveViaProviders(context, track, forDownload = true)
                } catch (_: Exception) { null }
                if (providerStream != null) {
                    return@withContext providerStream
                }

                val prefs = PlayerPreferences(context)
                if (prefs.getYouTubeFallbackEnabled()) {
                    val ytUrl = try { resolveViaNewPipe(context, track) } catch (_: Exception) { null }
                    if (ytUrl != null) {
                        return@withContext ResolvedStream(ytUrl, source = "youtube")
                    }
                }

                null
            }
        }

        suspend fun resolveStreamWithDrm(context: Context, track: Track, forDownload: Boolean = false): ResolvedStream? {
            return withContext(Dispatchers.IO) {
                val resolved: ResolvedStream? = run {
                    try {
                        val localTrack = DownloadManager.getLocalTrack(track.id)?.takeIf { it.matchesPlayback(track) }
                        val savedAudio = localTrack?.let { DownloadHealth.playablePath(context, it) }
                        if (savedAudio != null) {
                            if (savedAudio.startsWith(HlsDownload.SCHEME)) {
                                OfflineDrmLicenses.resolve(context, savedAudio)?.let { download ->
                                    Log.d(TAG, "Offline mode: Playing from ExoCache -> ${download.url}")
                                    return@run ResolvedStream(download.url, licenseAuthToken = download.license, source = "local")
                                }
                            } else {
                                Log.d(TAG, "Offline mode: Playing from local storage -> $savedAudio")
                                return@run ResolvedStream(savedAudio, source = "local")
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error checking local file", e)
                    }
                    if (track.playbackKey().source == "local") return@run null
                    if (!forDownload && !com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context)) {
                        OfflineBackup.stream(context, track)?.let { return@run it }
                    }
                    if (isYoutubeTrack(track)) {
                        Log.d(TAG, "Resolving YouTube track: ${track.title}")
                        val url = resolveFromYoutubeDirect(context, track)
                        return@run url?.let {
                            ResolvedStream(it, source = if (track.source == "youtube_music") "youtube_music" else "youtube")
                        } ?: if (track.source == "youtube_music") resolveViaProviders(context, track, forDownload) else null
                    }

                    if (track.source == "vk") {
                        Log.d(TAG, "Resolving VKontakte track: ${track.title} (${track.id})")
                        val vkUrl = com.alananasss.kittytune.data.vk.VkRepository.resolveStream(context, track)
                        if (vkUrl != null) {
                            return@run ResolvedStream(vkUrl, source = "vk")
                        }
                        // Only reach for YouTube when the user opted into that fallback: silently
                        // playing a different recording is worse than reporting the failure.
                        if (PlayerPreferences(context).getYouTubeFallbackEnabled()) {
                            Log.w(TAG, "VK reload failed, trying the YouTube fallback for: ${track.title}")
                            val fallbackUrl = resolveViaNewPipe(context, track)
                            if (fallbackUrl != null) {
                                return@run ResolvedStream(fallbackUrl, source = "youtube")
                            }
                        }
                        Log.w(TAG, "Could not resolve a VK stream for: ${track.title}")
                        return@run null
                    }

                    if (track.source == "spotify" || track.spotifyCatalogTrackId() != null) {
                        return@run resolveViaProviders(context, track, forDownload)
                    }

                    if (track.source in listOf("deezer", "tidal", "qobuz") ||
                        track.permalink?.startsWith("deezer:") == true ||
                        track.permalink?.startsWith("tidal:") == true ||
                        track.permalink?.startsWith("qobuz:") == true) {
                        Log.d(TAG, "Resolving direct provider track (${track.source}): ${track.title} by ${track.displayArtist}")
                        val providerStream = resolveViaProviders(context, track, forDownload)
                        if (providerStream != null) {
                            return@run providerStream
                        }
                        // Provider failed (or account is free and only a 30s preview was returned).
                        // Fall back to YouTube first:
                        val allowYoutubeFallback = PlayerPreferences(context).getYouTubeFallbackEnabled()
                        if (allowYoutubeFallback) {
                            Log.w(TAG, "Provider track (${track.source}) resolution failed, trying YouTube fallback for: ${track.title}")
                            val ytFallback = resolveViaNewPipe(context, track)
                            if (ytFallback != null) {
                                return@run ResolvedStream(ytFallback, source = "youtube")
                            }
                        }

                        resolveSoundCloudMatch(context, track, forDownload)?.let { return@run it }

                        // As a last resort for Qobuz tracks: if no full track fallback succeeded anywhere,
                        // allow the 30s sample preview rather than complete silence.
                        if (track.source == "qobuz" || track.permalink?.startsWith("qobuz:") == true) {
                            try {
                                val quality = DataSaver.effectiveQobuzQuality(context)
                                val prefs = PlayerPreferences(context)
                                val qQuery = QobuzAudioProvider.Query(
                                    mediaId = track.permalink?.takeIf { it.isNotBlank() } ?: track.id.toString(),
                                    title = track.title.orEmpty(),
                                    artists = listOf(track.displayArtist),
                                    album = (track.publisherMetadata?.albumTitle ?: track.publisherMetadata?.releaseTitle).orEmpty().ifBlank { null },
                                    isrc = ProviderIsrc.normalize(track.publisherMetadata?.isrc),
                                    durationMs = track.actualDurationMs,
                                    countryCode = prefs.getQobuzCountry(),
                                    qualityCode = quality,
                                    customInstances = prefs.getQobuzCustomInstances(),
                                    userAuthToken = prefs.getQobuzUserAuthToken(),
                                    allowPreview = true,
                                )
                                val previewResolved = QobuzAudioProvider.resolve(qQuery)
                                if (previewResolved != null && previewResolved.mediaUri.isNotBlank()) {
                                    Log.w(TAG, "Playing 30s preview as last resort for Qobuz track: ${track.title}")
                                    return@run ResolvedStream(previewResolved.mediaUri, mimeType = previewResolved.mimeType, source = "qobuz")
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Preview resolution failed as last resort: ${e.message}")
                            }
                        }

                        Log.w(TAG, "Could not resolve provider track (${track.source}): ${track.title}")
                        return@run null
                    }

                    var trackToUse = track
                    var alreadyHydrated = false
                    if (track.isSoundCloudCatalogTrack) {
                        if (track.media == null || track.media.transcodings.isNullOrEmpty() || track.title.isNullOrBlank() || track.user == null ||
                            ((track.isGoPlus || track.isSnipped || (track.durationMs != null && track.durationMs in 1..45000L)) && track.fullDuration == null)) {
                            alreadyHydrated = true
                            try {
                                val api = RetrofitClient.create(context)
                                api.fetchTrackByIdMobile(track.id, track.secretToken)?.let { trackToUse = it }
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed hydrating track ${track.id}: ${e.message}")
                            }
                        }
                    }

                    val prefs = PlayerPreferences(context)
                    val allowYoutube = prefs.getYouTubeFallbackEnabled()

                    // Only the account policy can refuse playback. Monetization metadata,
                    // a local subscription flag, or an earlier failed analysis cannot.
                    if (isBlockedForAccount(trackToUse)) {
                        markRestricted(trackToUse.id)
                        markRestricted(track.id)
                        val providerStream = resolveViaProviders(context, trackToUse, forDownload)
                        if (providerStream != null) {
                            return@run providerStream
                        }
                        if (allowYoutube) {
                            val streamUrl = resolveViaNewPipe(context, trackToUse)
                            if (streamUrl != null) {
                                return@run ResolvedStream(streamUrl, source = "youtube")
                            }
                        }
                        return@run null
                    }

                    val scStream = resolveFromSoundCloudWithDrm(context, trackToUse, forDownload, alreadyHydrated = alreadyHydrated)
                    if (scStream != null) {
                        scStream
                    } else {
                        val providerFallback = resolveViaProviders(context, trackToUse, forDownload)
                        if (providerFallback != null) {
                            providerFallback
                        } else if (allowYoutube) {
                            // Last resort: YouTube fallback when both SoundCloud and all
                            // providers have failed (issue #33).
                            Log.w(TAG, "All sources failed for '${trackToUse.title}', trying final YouTube fallback")
                            val ytUrl = resolveViaNewPipe(context, trackToUse)
                            ytUrl?.let { ResolvedStream(it, source = "youtube") }
                        } else {
                            null
                        }
                    }
                }

                if (forDownload) return@withContext resolved
                // A network that is there but answers nothing is as good as none.
                val playable = resolved?.also { OfflineBackup.remember(context, track, it) } ?: OfflineBackup.stream(context, track)
                playable?.let { com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker.onStreamSource(track.id, it.source) }
                playable
            }
        }

        suspend fun resolveViaProviders(
            context: Context,
            track: Track,
            forDownload: Boolean = false
        ): ResolvedStream? {
            val prefs = PlayerPreferences(context)
            val configuredOrder = prefs.getAudioProviderOrder()

            // Traffic saver: providers switched off by the user are never queried. When the
            // metered-network mode is on, the Hi-Res providers (Qobuz / TIDAL / Deezer) are
            // skipped on top of that while the device is on mobile data, and come back on Wi-Fi.
            val disabledProviders = prefs.getDisabledAudioProviders()
            val meteredSaverActive = prefs.getDisableProvidersOnMetered() && NetworkUtils.isMobileData(context)
            // The master data saver pins every provider to the bottom of its quality ladder;
            // the per-provider metered switch above just silences them on mobile data.
            val dataSaverActive = DataSaver.isActive(context)
            val effectiveDisabled = if (meteredSaverActive) {
                disabledProviders + com.alananasss.kittytune.audio.providers.AudioProviderOrder.Disableable
            } else {
                disabledProviders
            }
            if (effectiveDisabled.isNotEmpty()) {
                Log.d(TAG, "Skipping audio providers: ${effectiveDisabled.joinToString(", ") { it.name }}" +
                        if (meteredSaverActive) " (mobile data saver)" else "")
            }

            val order = when {
                track.source == "deezer" || track.permalink?.startsWith("deezer:") == true -> {
                    listOf(AudioProviderOrderItem.DEEZER) + (configuredOrder - AudioProviderOrderItem.DEEZER)
                }
                track.source == "tidal" || track.permalink?.startsWith("tidal:") == true -> {
                    listOf(AudioProviderOrderItem.TIDAL) + (configuredOrder - AudioProviderOrderItem.TIDAL)
                }
                track.source == "qobuz" || track.permalink?.startsWith("qobuz:") == true -> {
                    listOf(AudioProviderOrderItem.QOBUZ) + (configuredOrder - AudioProviderOrderItem.QOBUZ)
                }
                else -> configuredOrder
            }
            val mediaId = track.spotifyCatalogTrackId()?.let { "spotify:track:$it" }
                ?: track.permalink?.takeIf { it.isNotBlank() }
                ?: track.permalinkUrl?.takeIf { it.isNotBlank() }
                ?: track.id.toString()
            val title = track.title?.trim().orEmpty()
            val artist = (track.displayArtist.ifBlank { track.user?.username.orEmpty() }).trim()
            val album = (track.publisherMetadata?.albumTitle ?: track.publisherMetadata?.releaseTitle).orEmpty()
            val durationMs = track.actualDurationMs

            val recording = fallbackRecording(track)
            val isrc = ProviderIsrc.normalize(track.publisherMetadata?.isrc)
            val explicitArtists = track.artists?.map { it.name.trim() }?.filter { it.isNotBlank() }.orEmpty()
            val splitArtists = artist.split(Regex(""",\s*|&\s*|\s+feat\.?\s+|\s+ft\.?\s+""", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val artists = (explicitArtists + listOf(artist) + splitArtists).filter { it.isNotBlank() }.distinct()

            val enabled = order.distinct().filter { it !in effectiveDisabled }

            suspend fun resolveWith(provider: AudioProviderOrderItem): ResolvedStream? {
                try {
                    when (provider) {
                        AudioProviderOrderItem.QOBUZ -> {
                            val country = prefs.getQobuzCountry()
                            val customInstances = prefs.getQobuzCustomInstances()
                            val quality = DataSaver.effectiveQobuzQuality(context)
                            if (dataSaverActive) Log.d(TAG, "Data saver: pinning Qobuz quality to MP3 320")
                            val query = QobuzAudioProvider.Query(
                                mediaId = mediaId,
                                title = title,
                                artists = artists,
                                album = album.ifBlank { null },
                                isrc = isrc,
                                recording = recording,
                                durationMs = durationMs,
                                countryCode = country,
                                qualityCode = quality,
                                customInstances = customInstances,
                                userAuthToken = prefs.getQobuzUserAuthToken()
                            )
                            val resolved = QobuzAudioProvider.resolve(query)
                            if (resolved != null && resolved.mediaUri.isNotBlank()) {
                                Log.i(TAG, "Using Qobuz stream for '${track.title}': ${resolved.label}")
                                return ResolvedStream(resolved.mediaUri, mimeType = resolved.mimeType, source = "qobuz")
                            }
                        }
                        AudioProviderOrderItem.TIDAL -> {
                            val quality = DataSaver.effectiveTidalQuality(context)
                            if (dataSaverActive) Log.d(TAG, "Data saver: pinning TIDAL quality to AAC 320")
                            val endpoints = prefs.getTidalResolverEndpoints()
                            val query = TidalAudioProvider.Query(
                                mediaId = mediaId,
                                title = title,
                                artists = artists,
                                album = album.ifBlank { null },
                                isrc = isrc,
                                recording = recording,
                                durationMs = durationMs
                            )
                            val resolved = TidalAudioProvider.resolve(
                                query = query,
                                cacheDir = context.cacheDir,
                                preferAtmos = false,
                                preferLiveDash = true,
                                audioQuality = quality,
                                resolverEndpoints = endpoints
                            )
                            if (resolved != null && resolved.mediaUri.isNotBlank()) {
                                Log.i(TAG, "Using Tidal stream for '${track.title}': ${resolved.label}")
                                return ResolvedStream(resolved.mediaUri, mimeType = resolved.mimeType, source = "tidal")
                            }
                        }
                        AudioProviderOrderItem.DEEZER -> {
                            val resolverUrl = prefs.getDeezerResolverUrl()
                            val quality = DataSaver.effectiveDeezerQuality(context)
                            if (dataSaverActive) Log.d(TAG, "Data saver: pinning Deezer quality to MP3 128")
                            val fastMode = prefs.getDeezerFastMode()
                            val configuredProxyUrl = prefs.getDeezerProxyUrl()
                            val proxyMode = prefs.getDeezerProxyMode()
                            val globalProxyEnabled = prefs.getProxyEnabled()
                            val effectiveProxyUrl = DeezerAudioProvider.effectiveProxyUrl(
                                configuredProxyMode = proxyMode,
                                configuredProxyUrl = configuredProxyUrl,
                                globalProxyEnabled = globalProxyEnabled
                            )
                            val cookie = prefs.getDeezerCookie()
                            val useAccount = prefs.getDeezerUseAccount()
                            val query = DeezerAudioProvider.Query(
                                mediaId = mediaId,
                                title = title,
                                artists = artists,
                                album = album.ifBlank { null },
                                isrc = isrc,
                                recording = recording,
                                durationMs = durationMs,
                                resolverUrl = resolverUrl,
                                quality = quality,
                                fastMode = fastMode,
                                proxyUrl = effectiveProxyUrl,
                                cookie = cookie,
                                useAccount = useAccount
                            )
                            val resolved = DeezerAudioProvider.resolve(query)
                            if (resolved != null && resolved.mediaUri.isNotBlank()) {
                                Log.i(TAG, "Using Deezer stream for '${track.title}': ${resolved.label}")
                                val mimeType = if (resolved.mediaUri.contains(".flac", ignoreCase = true) || resolved.label.contains("FLAC", ignoreCase = true)) "audio/flac" else "audio/mpeg"
                                return ResolvedStream(resolved.mediaUri, mimeType = mimeType, source = "deezer")
                            }
                        }
                        AudioProviderOrderItem.YOUTUBE_MUSIC -> {
                            val ytUrl = resolveViaNewPipe(context, track)
                            if (ytUrl != null) {
                                Log.i(TAG, "Using YouTube stream for '${track.title}'")
                                return ResolvedStream(ytUrl, source = "youtube_music")
                            }
                        }
                        AudioProviderOrderItem.SOUNDCLOUD -> {
                            if (track.source in listOf("deezer", "tidal", "qobuz")) return null
                            return if (isNativeSoundCloud(track)) {
                                resolveFromSoundCloudWithDrm(context, track, forDownload)
                            } else {
                                resolveSoundCloudMatch(context, track, forDownload)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w(TAG, "Provider $provider failed for '${track.title}': ${e.message}")
                }
                return null
            }

            return raceInOrder(enabled.map { provider -> suspend { resolveWith(provider) } })
        }

        /**
         * Runs [attempts] at once and returns the result of the first one, in list order, that answers with
         * something, without waiting forever on the ones ahead of an answer: once a later attempt has answered,
         * those ahead of it get [PROVIDER_PRIORITY_GRACE_MS] more. The rest are cancelled.
         */
        internal suspend fun <T : Any> raceInOrder(
            attempts: List<suspend () -> T?>,
            graceMs: Long = PROVIDER_PRIORITY_GRACE_MS,
        ): T? {
            // Not coroutineScope {}: that returns only once every loser has ended, and one stuck in a blocking
            // call (Qobuz, NewPipe) does not hear the cancellation.
            val running = attempts.map { attempt -> providerRaceScope.async { attempt() } }
            var answeredBelowAtMs: Long? = null
            try {
                while (true) {
                    var waitingAbove = false
                    for (attempt in running) {
                        if (!attempt.isCompleted) {
                            waitingAbove = true
                            continue
                        }
                        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                        val result = runCatching { attempt.getCompleted() }.getOrNull() ?: continue
                        if (!waitingAbove) return result
                        val since = answeredBelowAtMs ?: System.currentTimeMillis().also { answeredBelowAtMs = it }
                        if (System.currentTimeMillis() - since >= graceMs) return result
                        break
                    }
                    if (running.all { it.isCompleted }) return null
                    kotlinx.coroutines.delay(RACE_POLL_MS)
                }
            } finally {
                running.forEach { it.cancel() }
            }
        }

        /** How long sources above an answer still get to answer, so the user's order mostly holds. */
        private const val PROVIDER_PRIORITY_GRACE_MS = 1_500L

        private const val RACE_POLL_MS = 40L

        fun matchSongCandidate(
            songs: List<SongItem>,
            wantedSec: Long,
            isRestricted: Boolean = false,
            isSnippetDuration: Boolean = (isRestricted && wantedSec in 1..45),
            track: Track? = null
        ): SongItem? {
            if (songs.isEmpty()) return null
            if (track != null) {
                return YoutubeAudioResolver.rankSongs(fallbackRecording(track), songs).firstOrNull()
            }
            if (wantedSec <= 0 || isSnippetDuration) {
                return songs.firstOrNull { (it.duration ?: 0) > 45 } ?: songs.first()
            }
            return songs.filter { (it.duration ?: 0) > 0 && kotlin.math.abs((it.duration ?: 0) - wantedSec) <= DURATION_TOLERANCE_SEC }
                .minByOrNull { kotlin.math.abs((it.duration ?: 0) - wantedSec) }
                ?: songs.filter { (it.duration ?: 0) > 0 && kotlin.math.abs((it.duration ?: 0) - wantedSec) <= 25L }
                    .minByOrNull { kotlin.math.abs((it.duration ?: 0) - wantedSec) }
                ?: if (isRestricted) {
                    songs.filter { (it.duration ?: 0) > 45 && kotlin.math.abs((it.duration ?: 0) - wantedSec) <= 60L }
                        .minByOrNull { kotlin.math.abs((it.duration ?: 0) - wantedSec) }
                } else null
        }

        fun matchVideoCandidate(
            videoResults: List<StreamInfoItem>,
            wantedSec: Long,
            isRestricted: Boolean = false,
            isSnippetDuration: Boolean = (isRestricted && wantedSec in 1..45),
            track: Track? = null
        ): StreamInfoItem? {
            if (videoResults.isEmpty()) return null
            if (track != null) {
                val selected = YoutubeAudioResolver.matchedVideos(fallbackRecording(track), videoResults).firstOrNull()
                    ?: return null
                return videoResults.firstOrNull { it.url == selected }
            }
            if (wantedSec <= 0 || isSnippetDuration) {
                return videoResults.firstOrNull { it.duration > 45 } ?: videoResults.first()
            }
            return videoResults
                .filter { it.duration > 0 && kotlin.math.abs(it.duration - wantedSec) <= DURATION_TOLERANCE_SEC }
                .minByOrNull { kotlin.math.abs(it.duration - wantedSec) }
                ?: videoResults
                    .filter { it.duration > 0 && kotlin.math.abs(it.duration - wantedSec) <= 25L }
                    .minByOrNull { kotlin.math.abs(it.duration - wantedSec) }
                ?: if (isRestricted) {
                    videoResults
                        .filter { it.duration > 45 && kotlin.math.abs(it.duration - wantedSec) <= 60L }
                        .minByOrNull { kotlin.math.abs(it.duration - wantedSec) }
                } else null
        }

        fun cleanSearchTitle(title: String?): String {
            val rawTitle = title?.trim() ?: return ""
            val stripped = rawTitle.replace(Regex("(?i)(\\[.*?\\]|\\(.*?\\))"), "")
                .replace(Regex("^[\\s\\-_/|:]+"), "")
                .replace(Regex("[\\s\\-_/|:]+$"), "")
                .trim()
            if (stripped.isNotBlank()) return stripped

            return rawTitle.replace(Regex("[\\[\\]()]"), "")
                .replace(Regex("^[\\s\\-_/|:]+"), "")
                .replace(Regex("[\\s\\-_/|:]+$"), "")
                .trim()
        }

        private fun fallbackRecording(track: Track): YoutubeFallbackMatcher.Recording {
            val duration = track.actualDurationMs
            val restricted = isRestricted(track) || isKnownRestricted(track)
            val snippet = restricted && duration in 0..45_000L && track.fullDuration == null
            return YoutubeFallbackMatcher.Recording(
                track.title.orEmpty(), track.displayArtist, duration / 1000,
                restricted, snippet, catalogArtists(track),
            )
        }

        internal suspend fun findYoutubeFallbackSong(
            track: Track,
            search: suspend (String) -> List<SongItem> = { query ->
                YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>()
            },
        ): SongItem? = YoutubeAudioResolver.findSongs(fallbackRecording(track), search).firstOrNull()

        private suspend fun resolveViaNewPipe(context: Context, track: Track): String? =
            YoutubeAudioResolver.resolveMatch(fallbackRecording(track)) { url -> extractYoutube(context, url) }

        private suspend fun extractYoutube(context: Context, url: String): String? = try {
            YoutubeAudioResolver.extract(url, client, DataSaver.prefersSmallestStream(context))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "Could not open YouTube video $url: ${e.message}")
            null
        }

        internal fun isYoutubeTrack(track: Track): Boolean =
            track.source in listOf("youtube", "youtube_music") ||
                ((track.source.isNullOrBlank() || track.source == "soundcloud") &&
                    YoutubeAudioResolver.isYoutubeUrl(track.permalinkUrl))

        private suspend fun resolveFromYoutubeDirect(context: Context, track: Track): String? {
            val url = YoutubeAudioResolver.videoUrl(track.permalinkUrl)
                ?: YoutubeAudioResolver.videoUrl(track.permalink)
                ?: return null
            return extractYoutube(context, url)
        }

        private fun isNativeSoundCloud(track: Track): Boolean =
            track.isSoundCloudCatalogTrack && !isYoutubeTrack(track) && track.spotifyCatalogTrackId() == null

        private fun catalogArtists(track: Track): List<String> =
            track.artists.orEmpty().map { it.name }.filter { it.isNotBlank() }.ifEmpty {
                if (track.source == "spotify" || track.spotifyCatalogTrackId() != null) {
                    track.displayArtist.split(',').map { it.trim() }.filter { it.isNotBlank() }
                } else emptyList()
            }

        internal fun soundCloudMatches(track: Track, candidates: List<Track>): List<Track> {
            val playable = candidates.filterNot(::isBlockedForAccount)
            if (isNativeSoundCloud(track)) {
                return playable.filter { it.id == track.id && isNativeSoundCloud(it) }.take(1)
            }
            val byId = playable.associateBy { it.id.toString() }
            return YoutubeFallbackMatcher.rankedMatches(fallbackRecording(track), playable.map {
                YoutubeFallbackMatcher.Candidate(
                    it.id.toString(), it.title.orEmpty(),
                    catalogArtists(it).ifEmpty { listOf(it.displayArtist) },
                    it.actualDurationMs / 1000,
                    it.publisherMetadata?.albumTitle.orEmpty(),
                )
            }).mapNotNull { byId[it.id] }
        }

        private suspend fun resolveSoundCloudMatch(context: Context, track: Track, forDownload: Boolean): ResolvedStream? {
            val query = YoutubeFallbackMatcher.queries(fallbackRecording(track)).firstOrNull() ?: return null
            return try {
                val results = RetrofitClient.create(context).searchTracks(query, limit = 10)
                for (candidate in soundCloudMatches(track, results.collection).take(3)) {
                    resolveFromSoundCloudWithDrm(context, candidate, forDownload)?.let { return it }
                }
                null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "SoundCloud match failed for '${track.title}': ${e.message}")
                null
            }
        }

        private suspend fun resolveFromSoundCloud(context: Context, track: Track, forDownload: Boolean): String? {
            return resolveFromSoundCloudWithDrm(context, track, forDownload)?.url
        }

        private suspend fun resolveFromSoundCloudWithDrm(
            context: Context,
            track: Track,
            forDownload: Boolean,
            forceHighQualityNonDrm: Boolean = false,
            alreadyHydrated: Boolean = false
        ): ResolvedStream? {
            // Only a SoundCloud id can be resolved on SoundCloud. Anything else - a YouTube or
            // provider track's hashed id - names an unrelated upload whose audio (often DRM
            // protected) would be played or analysed in place of the real song (issue #82).
            if (!isNativeSoundCloud(track)) return null

            val prefs = PlayerPreferences(context)
            val api = RetrofitClient.create(context)
            var trackToUse = track

            if (!alreadyHydrated && (track.media == null || track.media.transcodings.isNullOrEmpty() || track.title.isNullOrBlank() || track.user == null ||
                ((track.isGoPlus || track.isSnipped || (track.durationMs != null && track.durationMs in 1..45000L)) && track.fullDuration == null))) {
                try {
                    trackToUse = api.fetchTrackByIdMobile(track.id, track.secretToken) ?: return null
                } catch (e: Exception) {
                    return null
                }
            }

            // A track that arrived without media - from a station, a radio payload or a lean
            // search result - carries no policy either, so the check upstream saw nothing to act
            // on. Now that it has been fetched in full, re-read the per-account verdict: when
            // SoundCloud refuses this account outright, no transcoding here will play, and
            // working through them all only delays the fallback the caller is about to reach.
            if (isBlockedForAccount(trackToUse)) {
                Log.d(
                    TAG,
                    "Track ${track.id} - restricted on payload " +
                        "(policy=${trackToUse.policy}, isSnipped=${trackToUse.isSnipped}, monetization=${trackToUse.monetizationModel}), going to the fallbacks"
                )
                restrictedTrackIds.add(track.id)
                // Nothing to add here: the caller already falls through to the providers and then
                // to the final YouTube fallback when this returns null. Repeating that search here
                // would only run it twice on a track that is nowhere to be found.
                return null
            }

            val transcodings = trackToUse.media?.transcodings ?: return null
            // The data saver overrides the user's quality choice: when it is active every
            // SoundCloud track goes through the eco ladder below, whatever the settings say.
            val qualityPref = if (forceHighQualityNonDrm) "HIGH" else DataSaver.effectiveSoundCloudQuality(context)

            Log.d(TAG, "Track ${track.id} — ${transcodings.size} transcodings available:")
            transcodings.forEachIndexed { i, t ->
                Log.d(TAG, "  [$i] preset=${t.preset}, protocol=${t.format?.protocol}, mime=${t.format?.mimeType}, url=${t.url}")
            }
            Log.d(TAG, "Track ${track.id} — policy=${trackToUse.policy}, monetization=${trackToUse.monetizationModel}")

            // Ad-supported tracks also use Widevine. Subscription state is not DRM
            // capability: the API policy and license server enforce account entitlement.
            val allowDrm = !forceHighQualityNonDrm && isWidevineSupported &&
                (!forDownload || prefs.getDownloadDrmStreamsEnabled())
            val candidates = buildTranscodingCandidates(
                transcodings, qualityPref, forDownload, allowDrm,
                bestProtectedPlays = ProtectedRenditions.canPlayBest(context),
            )

            if (candidates.isEmpty()) {
                Log.w(TAG, "Track ${trackToUse.id} — no matching transcoding found!")
                // A caller requiring clear audio (e.g. analysis) may have no candidate
                // for a playable encrypted track. Do not poison subsequent playback.
                return null
            }

            Log.d(TAG, "Track ${track.id} — ${candidates.size} candidates to try: ${candidates.map { "${it.preset}/${it.format?.protocol}" }}")

            val tokenManager = TokenManager(context)
            var token = SessionManager.awaitFreshAccessToken(
                context = context,
                force = tokenManager.shouldRefreshAccessToken()
            ) ?: tokenManager.getAccessToken()

            val streamClient = client.newBuilder().followRedirects(false).build()

            for (candidate in candidates) {
                val protocol = candidate.format?.protocol ?: continue
                val apiUrl = toMobileMediaUrl(candidate.url ?: continue)

                val isMobileApi = apiUrl.contains("api-mobile.soundcloud.com")
                if (isMobileApi && candidate.preset == "abr_sq" && protocol == "hls") continue
                fun urlWithClientId(cid: String): String =
                    if (apiUrl.contains("?")) "$apiUrl&client_id=$cid" else "$apiUrl?client_id=$cid"
                val targetClientId = if (isMobileApi || !token.isNullOrEmpty()) {
                    Config.OFFICIAL_CLIENT_ID
                } else {
                    Config.CLIENT_ID
                }
                val urlWithParams = urlWithClientId(targetClientId)

                Log.d(TAG, "Track ${track.id} — trying transcoding: preset=${candidate.preset}, protocol=$protocol")

                var streamInfoResponse: okhttp3.Response? = null
                try {
                    streamInfoResponse = streamClient.newCall(buildStreamInfoRequest(urlWithParams, token)).execute()

                    if (!streamInfoResponse.isSuccessful && streamInfoResponse.code !in 300..399 && isAuthFailure(streamInfoResponse.code)) {
                        Log.w(TAG, "Track ${track.id} — refused (${streamInfoResponse.code})")
                        // A 403 is about this track, not about the session.
                        val refreshedToken = if (streamInfoResponse.code == 401) {
                            SessionManager.awaitFreshAccessToken(context = context, staleToken = token, force = true)
                        } else token

                        if (!refreshedToken.isNullOrEmpty() && refreshedToken != token) {
                            streamInfoResponse.close()
                            streamInfoResponse = null
                            token = refreshedToken
                            streamInfoResponse = streamClient.newCall(buildStreamInfoRequest(urlWithClientId(Config.OFFICIAL_CLIENT_ID), token)).execute()
                        } else if (!token.isNullOrEmpty()) {
                            streamInfoResponse.close()
                            streamInfoResponse = null
                            token = null
                            val unauthClientId = if (isMobileApi) Config.OFFICIAL_CLIENT_ID else Config.CLIENT_ID
                            streamInfoResponse = streamClient.newCall(buildStreamInfoRequest(urlWithClientId(unauthClientId), null)).execute()
                        } else {
                            streamInfoResponse.close()
                            streamInfoResponse = null
                            continue
                        }
                    }

                    val response = streamInfoResponse
                    if (!response.isSuccessful && response.code !in 300..399) {
                        Log.w(TAG, "Track ${track.id} — transcoding ${candidate.preset}/$protocol failed: code=${response.code}")
                        response.close()
                        streamInfoResponse = null
                        continue
                    }

                    var streamInfoUrl: String? = null
                    var licenseAuthToken: String? = null

                    if (response.isRedirect || response.code in 300..399) {
                        // Direct HTTP redirect (standard for api-mobile.soundcloud.com, exactly like official SoundCloud app)
                        val rawLocation = response.header("Location")
                        streamInfoUrl = if (!rawLocation.isNullOrEmpty()) {
                            response.request.url.resolve(rawLocation)?.toString() ?: rawLocation
                        } else {
                            null
                        }
                        licenseAuthToken = response.header("x-sc-license-auth-token")
                        response.close()
                        streamInfoResponse = null
                        Log.d(TAG, "Track ${track.id} — redirect stream URL: $streamInfoUrl")
                    } else {
                        // Check if redirect was already followed by an upstream interceptor/proxy
                        val prior = response.priorResponse
                        if (prior != null && (prior.isRedirect || prior.code in 300..399)) {
                            streamInfoUrl = response.request.url.toString()
                            licenseAuthToken = prior.header("x-sc-license-auth-token") ?: response.header("x-sc-license-auth-token")
                            response.close()
                            streamInfoResponse = null
                            Log.d(TAG, "Track ${track.id} — followed redirect stream URL: $streamInfoUrl")
                        } else {
                            val body = response.body.string()
                            response.close()
                            streamInfoResponse = null
                            Log.d(TAG, "Track ${track.id} — stream API response received")
                            val trimmed = body.trim()
                            if (trimmed.startsWith("{")) {
                                try {
                                    val json = JSONObject(trimmed)
                                    streamInfoUrl = if (json.has("url") && !json.isNull("url")) json.getString("url") else null
                                    licenseAuthToken = if (json.has("licenseAuthToken") && !json.isNull("licenseAuthToken")) {
                                        json.getString("licenseAuthToken")
                                    } else {
                                        response.header("x-sc-license-auth-token")
                                    }
                                } catch (e: org.json.JSONException) {
                                    Log.w(TAG, "Track ${track.id} — JSON parse error on stream body: ${e.message}")
                                }
                            } else {
                                // Body is not JSON (e.g. #EXTM3U playlist or direct audio bytes after redirect)
                                streamInfoUrl = response.request.url.toString()
                                licenseAuthToken = response.header("x-sc-license-auth-token")
                            }
                        }
                    }

                    if (streamInfoUrl.isNullOrEmpty()) {
                        Log.w(TAG, "Track ${track.id} — no stream URL found for ${candidate.preset}/$protocol")
                        continue
                    }

                    if (protocol == "ctr-encrypted-hls" && licenseAuthToken.isNullOrBlank()) {
                        Log.w(TAG, "Track ${track.id} — encrypted stream has no license authorization token")
                        continue
                    }

                    if (!licenseAuthToken.isNullOrEmpty()) {
                        Log.d(TAG, "Track ${track.id} — CENC DRM license token received")
                    }

                    val isHlsLike = protocol == "hls" || protocol.contains("encrypted-hls") || streamInfoUrl.contains(".m3u8")
                    if (isHlsLike) {
                        Log.d(TAG, "Track ${track.id} — HLS resolved: $streamInfoUrl (drm=${!licenseAuthToken.isNullOrEmpty()}, protocol=$protocol)")
                        com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker.onStreamResolved(track.id, candidate.preset, protocol, candidate.quality)
                        return ResolvedStream(
                            streamInfoUrl, licenseAuthToken, source = "soundcloud",
                            soundCloudPreset = candidate.preset, transcodingUrl = apiUrl,
                        )
                    }

                    // Progressive stream: if already a CDN media URL, return directly without extra network request
                    if (streamInfoUrl.contains("sndcdn.com") || streamInfoUrl.contains(".mp3") || streamInfoUrl.contains("media-streaming.soundcloud.cloud")) {
                        Log.d(TAG, "Track ${track.id} — Final Progressive CDN URL: $streamInfoUrl")
                        com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker.onStreamResolved(track.id, candidate.preset, protocol, candidate.quality)
                        val progressiveMime = if (streamInfoUrl.contains(".mp3")) "audio/mpeg" else candidate.format?.mimeType
                        return ResolvedStream(streamInfoUrl, licenseAuthToken, mimeType = progressiveMime, source = "soundcloud", soundCloudPreset = candidate.preset)
                    }

                    Log.d(TAG, "Resolving progressive stream URL: $streamInfoUrl")
                    val finalRequest = okhttp3.Request.Builder().url(streamInfoUrl).head().build()
                    val finalResponse = try {
                        client.newCall(finalRequest).execute()
                    } catch (e: Exception) {
                        client.newCall(okhttp3.Request.Builder().url(streamInfoUrl).build()).execute()
                    }
                    val finalUrl = finalResponse.use { resp ->
                        if (!resp.isSuccessful && resp.code !in 300..399) {
                            Log.e(TAG, "Final resolution of progressive URL failed: ${resp.code}")
                            null
                        } else {
                            resp.request.url.toString()
                        }
                    } ?: continue

                    Log.d(TAG, "Final Progressive CDN URL: $finalUrl")
                    com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker.onStreamResolved(track.id, candidate.preset, protocol, candidate.quality)
                    val progressiveMime = if (finalUrl.contains(".mp3")) "audio/mpeg" else candidate.format?.mimeType
                    return ResolvedStream(finalUrl, licenseAuthToken, mimeType = progressiveMime, source = "soundcloud", soundCloudPreset = candidate.preset)

                } catch (e: Exception) {
                    Log.e(TAG, "Track ${track.id} — exception trying ${candidate.preset}/$protocol", e)
                    continue
                } finally {
                    runCatching { streamInfoResponse?.close() }
                }
            }

            Log.e(TAG, "Track ${track.id} — all ${candidates.size} transcoding candidates failed!")
            if (forDownload && prefs.getYouTubeFallbackEnabled()) {
                Log.w(TAG, "Falling back to NewPipe after transcoding failures")
                val url = resolveViaNewPipe(context, track)
                return url?.let { ResolvedStream(it, source = "youtube") }
            }
            return null
        }

        private val isWidevineSupported: Boolean by lazy {
            runCatching { android.media.MediaDrm.isCryptoSchemeSupported(androidx.media3.common.C.WIDEVINE_UUID) }
                .getOrDefault(true)
        }

        /** An authorization for [token] able to ask [transcodingUrl] for the next ones. */
        internal fun drmAuthorization(context: Context, token: String, transcodingUrl: String?): DrmAuthorization {
            val app = context.applicationContext
            return DrmAuthorization(
                initialToken = token,
                oauthToken = { TokenManager(app).getAccessToken() },
                refresh = transcodingUrl?.let { url -> { fetchLicenseToken(app, url) } },
            )
        }

        /**
         * A new license token for the stream behind [transcodingUrl], or null when SoundCloud gives none.
         * Blocking: called from MediaDrm's request thread.
         */
        internal fun fetchLicenseToken(context: Context, transcodingUrl: String): String? {
            val resolvedTranscodingUrl = toMobileMediaUrl(transcodingUrl)
            val clientId = if (resolvedTranscodingUrl.contains("api-mobile.soundcloud.com") || TokenManager(context).hasAccessToken()) {
                Config.OFFICIAL_CLIENT_ID
            } else {
                Config.CLIENT_ID
            }
            val url = resolvedTranscodingUrl + (if (resolvedTranscodingUrl.contains("?")) "&" else "?") + "client_id=$clientId"
            val streamClient = client.newBuilder().followRedirects(false).build()

            fun request(oauthToken: String?): Pair<Int, String?> =
                streamClient.newCall(buildStreamInfoRequest(url, oauthToken)).execute().use { response ->
                    val fromHeader = response.header("x-sc-license-auth-token")
                        ?: response.priorResponse?.header("x-sc-license-auth-token")
                    response.code to (fromHeader ?: licenseTokenIn(if (response.isSuccessful) response.body.string() else null))
                }

            val oauthToken = kotlinx.coroutines.runBlocking { SessionManager.awaitFreshAccessToken(context) }
            var (code, token) = request(oauthToken)
            if (token == null && code == 401) {
                val refreshed = kotlinx.coroutines.runBlocking {
                    SessionManager.awaitFreshAccessToken(context, staleToken = oauthToken, force = true)
                }
                if (refreshed != null && refreshed != oauthToken) {
                    val retried = request(refreshed)
                    code = retried.first
                    token = retried.second
                }
            }
            if (token == null) Log.w(TAG, "No license token from the transcoding endpoint (code=$code)")
            return token
        }

        private fun licenseTokenIn(body: String?): String? = try {
            body?.takeIf { it.trimStart().startsWith("{") }
                ?.let { JSONObject(it).optString("licenseAuthToken") }
                ?.takeIf { it.isNotBlank() && it != "null" }
        } catch (_: org.json.JSONException) {
            null
        }

        /**
         * What can renew the license of a download of [trackId] stored from [manifestUrl], best match
         * first. Each rendition has its own keys, and the manifest address names the one downloaded.
         * Empty when SoundCloud no longer lets this account play the track.
         */
        internal suspend fun offlineLicenseAuthorizations(
            context: Context,
            trackId: Long,
            manifestUrl: String,
        ): Sequence<DrmAuthorization> {
            val track = RetrofitClient.create(context).fetchTrackByIdMobile(trackId)
            if (track == null || isBlockedForAccount(track)) return emptySequence()
            return renewalCandidates(track.media?.transcodings.orEmpty(), manifestUrl).asSequence().mapNotNull { transcoding ->
                fetchLicenseToken(context, transcoding.url)?.let { drmAuthorization(context, it, transcoding.url) }
            }
        }

        internal fun renewalCandidates(
            transcodings: List<com.alananasss.kittytune.domain.Transcoding>,
            manifestUrl: String,
        ): List<com.alananasss.kittytune.domain.Transcoding> =
            buildTranscodingCandidates(transcodings, "HIGH", forDownload = true, allowDrm = true)
                .filter { it.format?.protocol == "ctr-encrypted-hls" }
                .sortedByDescending { manifestUrl.contains(it.preset) }

        internal fun buildTranscodingCandidates(
            transcodings: List<com.alananasss.kittytune.domain.Transcoding>,
            qualityPref: String,
            forDownload: Boolean,
            allowDrm: Boolean,
            bestProtectedPlays: Boolean = true,
        ): List<com.alananasss.kittytune.domain.Transcoding> {
            val candidates = mutableListOf<com.alananasss.kittytune.domain.Transcoding>()
            // Exclude snipped transcodings so preview teasers (~30s) are never played as full tracks
            val playableTranscodings = transcodings.filter { !it.snipped && (it.type == null || it.type == "stream") }

            if (qualityPref == "LOW") {
                // Real eco: the smallest transcoding wins, not just "anything but progressive".
                // Opus 64k ≈ 64 kbps, AAC 64k/96k next, the HLS MP3 after that; the progressive
                // MP3 (128 kbps) comes last, only when nothing lighter exists at all.
                for (preset in listOf("opus_64k", "aac_64k", "aac_96k")) {
                    playableTranscodings.filter { it.preset == preset && it.format?.protocol == "hls" }.forEach {
                        if (it !in candidates) candidates.add(it)
                    }
                }
                playableTranscodings.filter { it.format?.protocol == "hls" && it.format.mimeType?.contains("mpeg") == true }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
                playableTranscodings.filter { it.format?.protocol == "hls" }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
                playableTranscodings.filter { it.format?.protocol == "progressive" }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
            } else {
                // High: prefer progressive (direct MP3/AAC), then all HLS renditions in quality order (aac_160k, aac_96k, abr_sq)
                playableTranscodings.filter { it.format?.protocol == "progressive" }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
                for (preset in listOf("aac_256k", "aac_160k", "aac_96k", "opus_64k", "abr_sq")) {
                    playableTranscodings.filter { it.preset == preset && it.format?.protocol == "hls" }.forEach {
                        if (it !in candidates) candidates.add(it)
                    }
                }
                playableTranscodings.filter { it.format?.protocol == "hls" }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
            }

            if (allowDrm) {
                // For Android Widevine DRM, ctr-encrypted-hls MUST come first because
                // SoundCloud only includes Widevine PSSH in ctr-encrypted-hls manifests
                // (cbc-encrypted-hls is FairPlay for Apple).
                val cencPresets = if (qualityPref == "LOW") listOf("aac_96k", "aac_160k", "abr_sq") else listOf("aac_256k", "aac_160k", "aac_96k", "abr_sq")
                    .filter { bestProtectedPlays || it != ProtectedRenditions.BEST }
                for (preset in cencPresets) {
                    playableTranscodings.filter { it.preset == preset && it.format?.protocol == "ctr-encrypted-hls" }.forEach {
                        if (it !in candidates) candidates.add(it)
                    }
                }
                // Retain new presets, but never select FairPlay's CBC rendition. The best one is among them when
                // this device cannot play it: last, for the song that has no other.
                playableTranscodings.filter { it.format?.protocol == "ctr-encrypted-hls" }.sortedBy { it.preset == ProtectedRenditions.BEST }.forEach {
                    if (it !in candidates) candidates.add(it)
                }
            }

            return candidates
        }

        private fun buildStreamInfoRequest(url: String, token: String?): okhttp3.Request {
            val isMobileApi = url.contains("api-mobile.soundcloud.com")
            val userAgent = if (isMobileApi) {
                val androidRelease = try { android.os.Build.VERSION.RELEASE ?: "14" } catch (_: Exception) { "14" }
                val deviceModel = try { android.os.Build.MODEL ?: "Pixel 8" } catch (_: Exception) { "Pixel 8" }
                "SoundCloud/2026.12.04-beta (Android $androidRelease; $deviceModel)"
            } else {
                Config.USER_AGENT
            }

            val builder = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", if (isMobileApi) "*/*" else "application/json")

            if (isMobileApi) {
                builder.header("App-Version", "384071")
            }

            if (!isMobileApi) {
                builder.header("Origin", "https://soundcloud.com")
                builder.header("Referer", "https://soundcloud.com/")
            }

            if (!token.isNullOrEmpty() && token != "null") {
                builder.header("Authorization", "OAuth $token")
            }

            return builder.build()
        }

        private fun isAuthFailure(code: Int): Boolean = code == 401 || code == 403
    }

