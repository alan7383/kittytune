package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.core.BoundedCache
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.UserPlaylistsResponse
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * SoundCloud official mobile API (`api-mobile.soundcloud.com`) playlist/station loading,
 * secret-token tracking (matching the official APK's `SecretTokenProvider`), batch track
 * hydration (`POST /tracks/fetch`), and lightweight cache revalidation (`POST /playlists/fetch`).
 *
 * There is intentionally no fallback to the deprecated web `api-v2` playlist endpoints.
 */
object PlaylistSecretTokenStore {
    private val secretTokenRegex = Regex("""(?:^|[/?&])(?:secret_token=)?(s-[A-Za-z0-9_-]{4,})(?:$|[/?&#])""")
    private val pathSecretTokenRegex = Regex("""/s-[A-Za-z0-9_-]{4,}(?:$|[/?#])""")
    private val tokens = ConcurrentHashMap<String, String>()

    fun extractFromUrl(rawUrl: String?): String? {
        val raw = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val queryIdx = raw.indexOf('?')
        if (queryIdx >= 0) {
            val query = raw.substring(queryIdx + 1).substringBefore('#')
            for (part in query.split('&')) {
                val eq = part.indexOf('=')
                if (eq > 0 && part.substring(0, eq).equals("secret_token", ignoreCase = true)) {
                    val value = decodeSegment(part.substring(eq + 1)).trim()
                    if (value.startsWith("s-") && value.length >= 6) return value
                }
            }
        }
        val pathOnly = raw.substringBefore('?').substringBefore('#').trimEnd('/')
        val match = pathSecretTokenRegex.find(pathOnly)
        if (match != null) {
            val segment = match.value.trim('/', '?', '#')
            if (segment.startsWith("s-") && segment.length >= 6) return segment
        }
        val fallback = secretTokenRegex.find(raw)?.groupValues?.getOrNull(1)
        return fallback?.takeIf { it.startsWith("s-") && it.length >= 6 }
    }

    /** Preserves `secret_token` query parameter while stripping tracking params (utm_*, si, etc.). */
    fun sanitizeResolveUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val withScheme = if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            trimmed.contains("soundcloud.com", ignoreCase = true)
        ) {
            "https://${trimmed.removePrefix("/")}"
        } else {
            trimmed
        }
        val base = withScheme.substringBefore('?').substringBefore('#')
        val queryIdx = withScheme.indexOf('?')
        if (queryIdx < 0) return base
        val query = withScheme.substring(queryIdx + 1).substringBefore('#')
        val secretParam = query.split('&').firstOrNull { part ->
            val eq = part.indexOf('=')
            eq > 0 && part.substring(0, eq).equals("secret_token", ignoreCase = true) && part.substring(eq + 1).isNotBlank()
        }
        return if (secretParam != null) "$base?$secretParam" else base
    }

    fun remember(playlistId: Long, secretToken: String?) {
        if (playlistId <= 0L) return
        rememberUrn("soundcloud:playlists:$playlistId", secretToken)
    }

    fun rememberUrn(urn: String?, secretToken: String?) {
        val normalizedUrn = normalizePlaylistUrnOrNull(urn) ?: return
        val clean = secretToken?.trim()?.takeIf { it.isNotEmpty() } ?: return
        tokens[normalizedUrn] = clean
    }

    fun rememberFromUrl(playlistId: Long, url: String?) {
        if (playlistId <= 0L) return
        extractFromUrl(url)?.let { remember(playlistId, it) }
    }

    fun rememberFromPlaylist(playlist: Playlist?) {
        if (playlist == null) return
        val urn = playlist.urn?.takeIf { it.isNotBlank() }
            ?: playlist.id.takeIf { it > 0L }?.let { "soundcloud:playlists:$it" }
            ?: return
        val token = playlist.secretToken?.takeIf { it.isNotBlank() }
            ?: extractFromUrl(playlist.permalinkUrl)
        rememberUrn(urn, token)
    }

    fun get(urn: String): String? =
        normalizePlaylistUrnOrNull(urn)?.let { tokens[it] }

    fun getForId(playlistId: Long): String? =
        if (playlistId > 0L) tokens["soundcloud:playlists:$playlistId"] else null

    fun clear() {
        tokens.clear()
    }

    private fun decodeSegment(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}

fun isSystemPlaylistUrn(urn: String?): Boolean =
    urn?.startsWith("soundcloud:system-playlists:") == true

private const val LEGACY_MEDIA_HTTPS_PREFIX = "https://api-v2.soundcloud.com/media/"
private const val LEGACY_MEDIA_HTTP_PREFIX = "http://api-v2.soundcloud.com/media/"
private const val MOBILE_MEDIA_HTTPS_PREFIX = "https://api-mobile.soundcloud.com/media/"

/** Rewrites legacy `api-v2` media transcoding URLs to `api-mobile.soundcloud.com` (302 direct redirect). */
fun toMobileMediaUrl(rawUrl: String): String = when {
    rawUrl.startsWith(LEGACY_MEDIA_HTTPS_PREFIX, ignoreCase = true) ->
        MOBILE_MEDIA_HTTPS_PREFIX + rawUrl.substring(LEGACY_MEDIA_HTTPS_PREFIX.length)
    rawUrl.startsWith(LEGACY_MEDIA_HTTP_PREFIX, ignoreCase = true) ->
        MOBILE_MEDIA_HTTPS_PREFIX + rawUrl.substring(LEGACY_MEDIA_HTTP_PREFIX.length)
    else -> rawUrl
}

fun normalizePlaylistUrnOrNull(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val decoded = if (trimmed.contains("%3A", ignoreCase = true)) {
        runCatching { URLDecoder.decode(trimmed, "UTF-8") }.getOrDefault(trimmed)
    } else {
        trimmed
    }.substringBefore('?').substringBefore('#').trim()
    return when {
        decoded.startsWith("soundcloud:playlists:") -> decoded
        decoded.startsWith("soundcloud:system-playlists:") -> decoded
        decoded.toLongOrNull()?.let { it > 0L } == true -> "soundcloud:playlists:$decoded"
        else -> null
    }
}

fun playlistUrnForId(playlistId: Long): String = "soundcloud:playlists:$playlistId"

fun trackStationUrn(trackId: Long): String = "soundcloud:system-playlists:track-stations:$trackId"

fun artistStationUrn(userId: Long): String = "soundcloud:system-playlists:artist-stations:$userId"

/**
 * What SoundCloud calls a liked playlist or station. The number of a station is read in its link: the library may
 * file it under one of its own.
 */
fun likeTargetUrn(playlistId: Long, permalink: String?): String {
    val station = permalink?.let { Regex("(track|artist)-stations(?::|%3A)(\\d+)", RegexOption.IGNORE_CASE).find(it) }
    if (station != null) return "soundcloud:system-playlists:${station.groupValues[1].lowercase()}-stations:${station.groupValues[2]}"
    return when {
        permalink?.contains("artist-stations") == true -> artistStationUrn(playlistId)
        permalink?.contains("track-stations") == true -> trackStationUrn(playlistId)
        else -> playlistUrnForId(playlistId)
    }
}

/**
 * Extracts a system-playlist URN directly from a `soundcloud.com/discover/sets/...` URL when the
 * slug is already a canonical station/playback identifier, avoiding an extra `/resolve` round-trip.
 */
internal fun extractSystemPlaylistUrnFromUrl(rawUrl: String): String? {
    val path = rawUrl.substringBefore('?').substringBefore('#').trimEnd('/')
    val marker = "/discover/sets/"
    val idx = path.indexOf(marker, ignoreCase = true)
    if (idx < 0) return null
    val slug = runCatching { URLDecoder.decode(path.substring(idx + marker.length), "UTF-8") }
        .getOrDefault(path.substring(idx + marker.length))
        .trim('/')
    return when {
        slug.startsWith("track-stations:") ||
            slug.startsWith("artist-stations:") ||
            slug.startsWith("your-playback:") -> "soundcloud:system-playlists:$slug"
        slug.startsWith("soundcloud:system-playlists:") -> slug
        else -> null
    }
}

data class PlaylistMetadataFingerprint(
    val updatedAt: String? = null,
    val trackCount: Int = 0,
    val durationMs: Long = 0L,
    val sharing: String? = null,
) {
    /**
     * SoundCloud returns the Unix epoch (`1970/01/01 00:00:00 +0000`) as `updated_at` on
     * system-playlists/stations, so only regular playlists with a real timestamp can be
     * reliably validated via `POST /playlists/fetch`.
     */
    fun isReliableForRevalidation(isSystemPlaylist: Boolean): Boolean {
        if (isSystemPlaylist) return false
        val ts = updatedAt?.trim().orEmpty()
        if (ts.isEmpty()) return false
        if (ts.startsWith("1970/01/01") || ts.startsWith("1970-01-01")) return false
        return true
    }

    /**
     * Checks whether [remote] guarantees the track list is still identical (no add, remove, swap,
     * reorder, or visibility flip). Comparing all four fields protects against both same-length
     * reorders/swaps (`updated_at`) and brief server timestamp lag (`track_count` / `duration`).
     */
    fun matchesTracks(remote: MobileApiPlaylist): Boolean {
        val localTs = updatedAt?.trim()
        val remoteTs = remote.updatedAt?.trim()
        if (localTs.isNullOrEmpty() || remoteTs.isNullOrEmpty()) return false
        return localTs == remoteTs &&
            trackCount == remote.trackCount &&
            durationMs == remote.duration &&
            sharing == remote.sharing
    }

    companion object {
        fun from(meta: MobileApiPlaylist): PlaylistMetadataFingerprint = PlaylistMetadataFingerprint(
            updatedAt = meta.updatedAt?.trim()?.takeIf { it.isNotEmpty() },
            trackCount = meta.trackCount,
            durationMs = meta.duration,
            sharing = meta.sharing,
        )
    }
}

data class CachedPlaylistEntry(
    val version: Int = SCHEMA_VERSION,
    val urn: String = "",
    val secretToken: String? = null,
    val isSystemPlaylist: Boolean = false,
    val fingerprint: PlaylistMetadataFingerprint = PlaylistMetadataFingerprint(),
    val cachedAtMs: Long = 0L,
    val playlist: Playlist? = null,
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/**
 * Bounded two-tier (memory LRU + optional gzipped JSON disk directory) cache for SoundCloud
 * playlists loaded from `api-mobile.soundcloud.com/playlists/{urn}/info`.
 *
 * Every cached entry is strictly validated against `POST /playlists/fetch` before reuse.
 */
class SoundCloudPlaylistCache(
    private val maxMemoryEntries: Int = 32,
    private val maxDiskEntries: Int = 24,
    initialDiskDir: File? = null,
) {
    private val memory = BoundedCache<String, CachedPlaylistEntry>(maxMemoryEntries)
    private val gson = Gson()
    private val diskLock = Any()

    @Volatile
    private var diskDir: File? = initialDiskDir

    fun init(cacheRootDir: File) {
        synchronized(diskLock) {
            diskDir = File(cacheRootDir, CACHE_DIR_NAME)
        }
    }

    fun get(urn: String): CachedPlaylistEntry? {
        val key = normalizePlaylistUrnOrNull(urn) ?: return null
        memory[key]?.let { entry ->
            if (isUsable(entry, key)) return entry
            memory.remove(key)
        }
        val fromDisk = readFromDisk(key) ?: return null
        if (!isUsable(fromDisk, key)) {
            deleteFromDisk(key)
            return null
        }
        memory[key] = fromDisk
        return fromDisk
    }

    fun peekInMemory(urn: String): CachedPlaylistEntry? {
        val key = normalizePlaylistUrnOrNull(urn) ?: return null
        return memory[key]?.takeIf { isUsable(it, key) }
    }

    fun put(entry: CachedPlaylistEntry) {
        val key = normalizePlaylistUrnOrNull(entry.urn) ?: return
        if (entry.isSystemPlaylist || isSystemPlaylistUrn(key)) return
        val normalized = if (entry.urn == key) entry else entry.copy(urn = key)
        if (!isUsable(normalized, key)) return
        memory[key] = normalized
        writeToDisk(key, normalized)
    }

    fun invalidate(playlistId: Long) {
        if (playlistId <= 0L) return
        invalidateUrn(playlistUrnForId(playlistId))
    }

    fun invalidateUrn(urn: String) {
        val key = normalizePlaylistUrnOrNull(urn) ?: return
        memory.remove(key)
        deleteFromDisk(key)
    }

    fun clear() {
        memory.clear()
        synchronized(diskLock) {
            val dir = diskDir ?: return
            runCatching {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun isUsable(entry: CachedPlaylistEntry, expectedUrn: String): Boolean {
        if (entry.version != CachedPlaylistEntry.SCHEMA_VERSION) return false
        if (entry.urn != expectedUrn) return false
        val pl = entry.playlist ?: return false
        val tracks = pl.tracks ?: return false
        if (tracks.isEmpty() && entry.fingerprint.trackCount > 0) return false
        return true
    }

    private fun fileForKey(dir: File, key: String): File = File(dir, "${sha256Hex(key)}.json.gz")

    private fun readFromDisk(key: String): CachedPlaylistEntry? {
        synchronized(diskLock) {
            val dir = diskDir ?: return null
            val file = fileForKey(dir, key)
            if (!file.isFile) return null
            return runCatching {
                InputStreamReader(GZIPInputStream(FileInputStream(file)), Charsets.UTF_8).use { reader ->
                    gson.fromJson(reader, CachedPlaylistEntry::class.java)
                }
            }.getOrNull().also { parsed ->
                if (parsed == null) runCatching { file.delete() }
            }
        }
    }

    private fun writeToDisk(key: String, entry: CachedPlaylistEntry) {
        synchronized(diskLock) {
            val dir = diskDir ?: return
            runCatching {
                if (!dir.exists()) dir.mkdirs()
                val target = fileForKey(dir, key)
                val tmp = File(dir, "${target.name}.tmp.${System.nanoTime()}")
                try {
                    OutputStreamWriter(GZIPOutputStream(FileOutputStream(tmp)), Charsets.UTF_8).use { writer ->
                        gson.toJson(entry, writer)
                    }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
                pruneDiskLocked(dir)
            }
        }
    }

    private fun deleteFromDisk(key: String) {
        synchronized(diskLock) {
            val dir = diskDir ?: return
            runCatching { fileForKey(dir, key).delete() }
        }
    }

    private fun pruneDiskLocked(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json.gz") } ?: return
        if (files.size <= maxDiskEntries) return
        files.sortBy { it.lastModified() }
        val toRemove = files.size - maxDiskEntries
        for (i in 0 until toRemove) {
            runCatching { files[i].delete() }
        }
    }

    companion object {
        private const val CACHE_DIR_NAME = "sc_playlist_cache_v1"

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    append("0123456789abcdef"[v ushr 4])
                    append("0123456789abcdef"[v and 0x0F])
                }
            }
        }
    }
}

data class PlaylistFetchResult(
    val playlist: Playlist,
    val fromCache: Boolean,
    val metadataChanged: Boolean,
    val fingerprint: PlaylistMetadataFingerprint? = null,
)

data class TimedPlaylist(
    val playlist: Playlist,
    val urn: String,
    val isSystemPlaylist: Boolean,
    val timestampMs: Long,
)

data class MyPlaylistsAndReposts(
    val created: List<TimedPlaylist> = emptyList(),
    val reposted: List<TimedPlaylist> = emptyList(),
)

private val LEGACY_SC_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatterBuilder()
    .parseCaseInsensitive()
    .appendPattern("yyyy/MM/dd HH:mm:ss")
    .optionalStart()
    .appendLiteral(' ')
    .appendOffset("+HHMM", "+0000")
    .optionalEnd()
    .parseDefaulting(ChronoField.OFFSET_SECONDS, 0)
    .toFormatter(Locale.US)

private val ISO_NO_OFFSET_SC_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.US).withZone(ZoneOffset.UTC)

private val ISO_SPACE_NO_OFFSET_SC_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US).withZone(ZoneOffset.UTC)

fun parseSoundCloudTimestampMs(raw: String?): Long {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return 0L
    try { return Instant.parse(text).toEpochMilli() } catch (_: Exception) {}
    try { return OffsetDateTime.parse(text).toInstant().toEpochMilli() } catch (_: Exception) {}
    try { return OffsetDateTime.parse(text, LEGACY_SC_TIMESTAMP_FORMATTER).toInstant().toEpochMilli() } catch (_: Exception) {}
    try { return ISO_NO_OFFSET_SC_TIMESTAMP_FORMATTER.parse(text, Instant::from).toEpochMilli() } catch (_: Exception) {}
    try { return ISO_SPACE_NO_OFFSET_SC_TIMESTAMP_FORMATTER.parse(text, Instant::from).toEpochMilli() } catch (_: Exception) {}
    try { return LocalDate.parse(text.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() } catch (_: Exception) {}
    return 0L
}

/**
 * Returns [raw] trimmed when it represents a valid SoundCloud timestamp after Unix epoch 0, or
 * `null` when missing, unparseable, or the 1970-01-01 sentinel used on system playlists.
 */
fun normalizeSoundCloudTimestampOrNull(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed.takeIf { parseSoundCloudTimestampMs(it) > 0L }
}

/** Picks the first valid, non-epoch playlist timestamp from [lastModified] then [createdAt]. */
fun resolvePlaylistUpdatedTimestamp(lastModified: String?, createdAt: String?): String? =
    normalizeSoundCloudTimestampOrNull(lastModified) ?: normalizeSoundCloudTimestampOrNull(createdAt)

class SoundCloudPlaylistFetcher(
    val cache: SoundCloudPlaylistCache,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val tokenLookup: (String) -> String? = PlaylistSecretTokenStore::get,
    private val tokenRemember: (String?, String?) -> Unit = PlaylistSecretTokenStore::rememberUrn,
) {
    suspend fun fetchPlaylistResult(
        api: SoundCloudApi,
        rawUrn: String,
        secretToken: String? = null,
        forceRefresh: Boolean = false,
    ): PlaylistFetchResult {
        val urn = normalizePlaylistUrnOrNull(rawUrn)
            ?: throw IllegalArgumentException("Invalid SoundCloud playlist URN: $rawUrn")
        val isSystem = isSystemPlaylistUrn(urn)
        val effectiveToken = secretToken?.trim()?.takeIf { it.isNotEmpty() } ?: tokenLookup(urn)

        if (!forceRefresh && !isSystem) {
            val cached = withContext(Dispatchers.IO) { cache.get(urn) }
            val tokenMatches = cached != null && (effectiveToken == null || cached.secretToken == effectiveToken)
            if (cached != null && tokenMatches && cached.fingerprint.isReliableForRevalidation(isSystem)) {
                val cachedPlaylist = cached.playlist
                if (cachedPlaylist != null && cachedPlaylist.tracks != null) {
                    val remoteMeta = try {
                        api.fetchPlaylistsMobile(MobileUrnsFetchRequest(listOf(urn)))
                            .collection
                            .firstOrNull { normalizePlaylistUrnOrNull(it.urn) == urn }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (remoteMeta != null && cached.fingerprint.matchesTracks(remoteMeta)) {
                        val mergedToken = remoteMeta.secretToken?.takeIf { it.isNotBlank() }
                            ?: effectiveToken
                            ?: cached.secretToken
                        tokenRemember(urn, mergedToken)
                        val merged = remoteMeta.toDomainPlaylist(tracks = cachedPlaylist.tracks)
                            ?.let { mapped ->
                                if (mapped.secretToken.isNullOrBlank() && !mergedToken.isNullOrBlank()) {
                                    mapped.copy(secretToken = mergedToken)
                                } else {
                                    mapped
                                }
                            }
                            ?: cachedPlaylist
                        val metadataChanged = hasMetadataChanged(cachedPlaylist, merged)
                        val updatedFingerprint = PlaylistMetadataFingerprint.from(remoteMeta)
                        if (metadataChanged || mergedToken != cached.secretToken) {
                            withContext(Dispatchers.IO) {
                                cache.put(
                                    CachedPlaylistEntry(
                                        urn = urn,
                                        secretToken = mergedToken,
                                        isSystemPlaylist = false,
                                        fingerprint = updatedFingerprint,
                                        cachedAtMs = nowMs(),
                                        playlist = merged,
                                    )
                                )
                            }
                        }
                        return PlaylistFetchResult(
                            playlist = merged,
                            fromCache = true,
                            metadataChanged = metadataChanged,
                            fingerprint = updatedFingerprint,
                        )
                    }
                }
            }
        }

        val response = try {
            api.getPlaylistInfoMobile(urn, effectiveToken)
        } catch (http: HttpException) {
            if (http.code() == 403 || http.code() == 404 || http.code() == 410) {
                withContext(Dispatchers.IO) { cache.invalidateUrn(urn) }
            }
            throw http
        }

        val meta = response.playlist
            ?: throw NoSuchElementException("Empty playlist metadata returned for $urn")

        val allTracks = mutableListOf<Track>()
        response.tracks?.collection.orEmpty().mapNotNullTo(allTracks) { it.toDomainTrack() }
        var nextUrl = response.tracks?.nextUrl
        var extraPages = 0
        while (!nextUrl.isNullOrBlank() && extraPages < MAX_EXTRA_PAGES) {
            val page = api.getMobileTracksPage(nextUrl)
            page.collection.mapNotNullTo(allTracks) { it.toDomainTrack() }
            val candidate = page.nextUrl
            if (candidate == nextUrl) break
            nextUrl = candidate
            extraPages++
        }

        val resolvedToken = meta.secretToken?.takeIf { it.isNotBlank() }
            ?: PlaylistSecretTokenStore.extractFromUrl(meta.permalinkUrl)
            ?: effectiveToken
        val resolvedUrn = normalizePlaylistUrnOrNull(meta.urn) ?: urn
        val resolvedIsSystem = isSystem || meta.isSystemPlaylist || isSystemPlaylistUrn(resolvedUrn)
        tokenRemember(resolvedUrn, resolvedToken)
        if (resolvedUrn != urn) tokenRemember(urn, resolvedToken)

        val domain = meta.toDomainPlaylist(tracks = allTracks)
            ?.let { mapped ->
                val withToken = if (mapped.secretToken.isNullOrBlank() && !resolvedToken.isNullOrBlank()) {
                    mapped.copy(secretToken = resolvedToken)
                } else {
                    mapped
                }
                if (withToken.urn.isNullOrBlank()) withToken.copy(urn = resolvedUrn) else withToken
            }
            ?: throw NoSuchElementException("Failed to map playlist for $urn")

        val fingerprint = PlaylistMetadataFingerprint.from(meta)
        if (!resolvedIsSystem) {
            withContext(Dispatchers.IO) {
                cache.put(
                    CachedPlaylistEntry(
                        urn = resolvedUrn,
                        secretToken = resolvedToken,
                        isSystemPlaylist = false,
                        fingerprint = fingerprint,
                        cachedAtMs = nowMs(),
                        playlist = domain,
                    )
                )
            }
        }

        return PlaylistFetchResult(
            playlist = domain,
            fromCache = false,
            metadataChanged = true,
            fingerprint = fingerprint,
        )
    }

    suspend fun resolvePlaylist(
        api: SoundCloudApi,
        rawUrl: String,
        forceRefresh: Boolean = false,
    ): Playlist {
        val sanitized = PlaylistSecretTokenStore.sanitizeResolveUrl(rawUrl)
        val urlToken = PlaylistSecretTokenStore.extractFromUrl(rawUrl)
        extractSystemPlaylistUrnFromUrl(sanitized)?.let { directUrn ->
            return fetchPlaylistResult(api, directUrn, secretToken = urlToken, forceRefresh = forceRefresh).playlist
        }
        val resolved = api.resolveMobile(sanitized)
        val targetUrn = resolved.urn?.takeIf { it.isNotBlank() }
            ?: resolved.playlist?.urn?.takeIf { it.isNotBlank() }
            ?: resolved.playlist?.id?.takeIf { it > 0L }?.let { playlistUrnForId(it) }
            ?: throw NoSuchElementException("Could not resolve playlist URL: $sanitized")
        val resolvedToken = resolved.playlist?.secretToken?.takeIf { it.isNotBlank() }
            ?: PlaylistSecretTokenStore.extractFromUrl(resolved.playlist?.permalinkUrl)
            ?: urlToken
        tokenRemember(targetUrn, resolvedToken)
        return fetchPlaylistResult(api, targetUrn, secretToken = resolvedToken, forceRefresh = forceRefresh).playlist
    }

    suspend fun fetchPlaylistsMetadata(
        api: SoundCloudApi,
        urns: Collection<String>,
        chunkSize: Int = METADATA_BATCH_SIZE,
        maxConcurrency: Int = TRACK_BATCH_CONCURRENCY,
    ): Map<String, Playlist> {
        val distinct = urns.mapNotNull { normalizePlaylistUrnOrNull(it) }.distinct()
        if (distinct.isEmpty()) return emptyMap()
        val chunks = distinct.chunked(chunkSize)
        val responses = if (chunks.size == 1) {
            listOf(api.fetchPlaylistsMobile(MobileUrnsFetchRequest(chunks[0])))
        } else {
            val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
            coroutineScope {
                chunks.map { chunk ->
                    async {
                        semaphore.withPermit {
                            api.fetchPlaylistsMobile(MobileUrnsFetchRequest(chunk))
                        }
                    }
                }.awaitAll()
            }
        }
        val result = LinkedHashMap<String, Playlist>(distinct.size)
        for (response in responses) {
            for (item in response.collection) {
                val key = normalizePlaylistUrnOrNull(item.urn) ?: continue
                val token = item.secretToken?.takeIf { it.isNotBlank() }
                    ?: PlaylistSecretTokenStore.extractFromUrl(item.permalinkUrl)
                token?.let { tokenRemember(key, it) }
                item.toDomainPlaylist()?.let { result[key] = it }
            }
        }
        return result
    }

    suspend fun searchPlaylists(
        api: SoundCloudApi,
        query: String,
        limit: Int = 20,
    ): UserPlaylistsResponse = mapMobilePlaylistsPage(api.searchPlaylistsMobile(query, limit))

    suspend fun searchAlbums(
        api: SoundCloudApi,
        query: String,
        limit: Int = 20,
    ): UserPlaylistsResponse = mapMobilePlaylistsPage(api.searchAlbumsMobile(query, limit))

    suspend fun getPlaylistsNextPage(
        api: SoundCloudApi,
        url: String,
    ): UserPlaylistsResponse = mapMobilePlaylistsPage(api.getMobilePlaylistsNextPage(url))

    suspend fun fetchUserPlaylists(
        api: SoundCloudApi,
        userId: Long,
        limit: Int = 200,
    ): UserPlaylistsResponse = mapMobilePlaylistPostsPage(api.getUserPlaylistsMobile(userId, limit))

    suspend fun fetchUserAlbums(
        api: SoundCloudApi,
        userId: Long,
        limit: Int = 20,
    ): UserPlaylistsResponse = mapMobilePlaylistPostsPage(api.getUserAlbumsMobile(userId, limit))

    suspend fun fetchMyPlaylistsAndReposts(
        api: SoundCloudApi,
    ): MyPlaylistsAndReposts {
        val createdByUrn = LinkedHashMap<String, Long>()
        val repostedByUrn = LinkedHashMap<String, Long>()

        var page = api.getMyPlaylistPostsMobile()
        var pageCount = 0
        var lastNextUrl: String? = null
        while (true) {
            for (item in page.collection) {
                item.playlistPost?.let { record ->
                    val urn = normalizePlaylistUrnOrNull(record.targetUrn)
                    if (urn != null && !createdByUrn.containsKey(urn)) {
                        createdByUrn[urn] = parseSoundCloudTimestampMs(record.createdAt)
                    }
                }
                item.playlistRepost?.let { record ->
                    val urn = normalizePlaylistUrnOrNull(record.targetUrn)
                    if (urn != null && !repostedByUrn.containsKey(urn)) {
                        repostedByUrn[urn] = parseSoundCloudTimestampMs(record.createdAt)
                    }
                }
            }
            val nextUrl = page.nextUrl?.takeIf { it.isNotBlank() } ?: break
            if (nextUrl == lastNextUrl) break
            lastNextUrl = nextUrl
            pageCount++
            if (pageCount >= MAX_EXTRA_PAGES) break
            page = api.getMyPlaylistPostsMobileNextPage(nextUrl)
        }

        val allUrns = LinkedHashSet<String>(createdByUrn.size + repostedByUrn.size).apply {
            addAll(createdByUrn.keys)
            addAll(repostedByUrn.keys)
        }
        if (allUrns.isEmpty()) return MyPlaylistsAndReposts()

        val metadata = fetchPlaylistsMetadata(api, allUrns)
        val created = createdByUrn.entries.mapNotNull { (urn, ts) ->
            val pl = metadata[urn] ?: return@mapNotNull null
            TimedPlaylist(pl, urn, isSystemPlaylistUrn(urn), ts)
        }.sortedByDescending { it.timestampMs }
        val reposted = repostedByUrn.entries.mapNotNull { (urn, ts) ->
            val pl = metadata[urn] ?: return@mapNotNull null
            TimedPlaylist(pl, urn, isSystemPlaylistUrn(urn), ts)
        }.sortedByDescending { it.timestampMs }

        return MyPlaylistsAndReposts(created = created, reposted = reposted)
    }

    suspend fun fetchMyLikedPlaylists(
        api: SoundCloudApi,
    ): List<TimedPlaylist> {
        val updates: List<MobileDeltaUpdate> = try {
            val resp = api.deltaSyncCollectionsV2(
                MobileDeltaSyncRequest(
                    snapshot = MobileDeltaSyncSnapshot(likes = MobileDeltaSyncEntities(playlists = emptyList())),
                    cursor = null,
                )
            )
            val err = resp.meta?.errors?.likes?.playlists
            if (err != null) {
                throw IllegalStateException("Mobile playlist delta v2 error ${err.code}: ${err.description}")
            }
            resp.updates?.likes?.playlists.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            val collected = ArrayList<MobileDeltaUpdate>()
            var cursor: MobileDeltaSyncCursor? = null
            var pages = 0
            do {
                if (pages >= MAX_DELTA_V3_PAGES) {
                    throw IllegalStateException("Mobile playlist delta v3 exceeded $MAX_DELTA_V3_PAGES pages")
                }
                pages++
                val resp = api.deltaSyncCollectionsV3(
                    MobileDeltaSyncRequest(
                        snapshot = MobileDeltaSyncSnapshot(likes = MobileDeltaSyncEntities(playlists = emptyList())),
                        cursor = cursor?.let { MobileDeltaSyncCursors(playlists = it) },
                    )
                )
                val err = resp.meta?.errors?.likes?.playlists
                if (err != null) {
                    throw IllegalStateException("Mobile playlist delta v3 error ${err.code}: ${err.description}")
                }
                collected.addAll(resp.updates?.likes?.playlists.orEmpty())
                val nextCursor = resp.cursor?.playlists
                if (nextCursor == cursor) break
                cursor = nextCursor
            } while (cursor != null)
            collected
        }

        val likedAtByUrn = LinkedHashMap<String, Long>()
        for (update in updates) {
            val urn = normalizePlaylistUrnOrNull(update.targetUrn) ?: continue
            when (update.action.uppercase(Locale.ROOT)) {
                "REMOVE" -> likedAtByUrn.remove(urn)
                "ADD", "UPDATE" -> likedAtByUrn[urn] = parseSoundCloudTimestampMs(update.updatedAt)
            }
        }
        if (likedAtByUrn.isEmpty()) return emptyList()

        val metadata = fetchPlaylistsMetadata(api, likedAtByUrn.keys)
        return likedAtByUrn.entries.mapNotNull { (urn, likedAtMs) ->
            val pl = metadata[urn] ?: return@mapNotNull null
            TimedPlaylist(pl, urn, isSystemPlaylistUrn(urn), likedAtMs)
        }.sortedByDescending { it.timestampMs }
    }

    private fun mapMobilePlaylistsPage(page: ApiCollection<MobileApiPlaylist>): UserPlaylistsResponse =
        UserPlaylistsResponse(
            collection = page.collection.mapNotNull { item ->
                item.toDomainPlaylist()?.also(::rememberPlaylistToken)
            },
            next_href = page.nextUrl,
        )

    private fun mapMobilePlaylistPostsPage(page: ApiCollection<MobileApiPlaylistPost>): UserPlaylistsResponse =
        UserPlaylistsResponse(
            collection = page.collection.mapNotNull { post ->
                post.playlist?.toDomainPlaylist()?.also(::rememberPlaylistToken)
            },
            next_href = page.nextUrl,
        )

    private fun rememberPlaylistToken(playlist: Playlist) {
        val urn = playlist.urn?.takeIf { it.isNotBlank() }
            ?: playlist.id.takeIf { it > 0L }?.let(::playlistUrnForId)
            ?: return
        val token = playlist.secretToken?.takeIf { it.isNotBlank() }
            ?: PlaylistSecretTokenStore.extractFromUrl(playlist.permalinkUrl)
        token?.let { tokenRemember(urn, it) }
    }

    suspend fun fetchTrackById(
        api: SoundCloudApi,
        trackId: Long,
        secretToken: String? = null,
    ): Track? {
        if (trackId <= 0L) return null
        return api.getTrackMobile(trackId, secretToken?.takeIf { it.isNotBlank() }).toDomainTrack()
    }

    suspend fun fetchTracksByIds(
        api: SoundCloudApi,
        ids: Collection<Long>,
        chunkSize: Int = TRACK_BATCH_SIZE,
        maxConcurrency: Int = TRACK_BATCH_CONCURRENCY,
    ): List<Track> {
        val distinct = ids.filter { it > 0L }.distinct()
        if (distinct.isEmpty()) return emptyList()
        val chunks = distinct.chunked(chunkSize)
        val fetched = if (chunks.size == 1) {
            api.fetchTracksMobile(MobileUrnsFetchRequest(chunks[0].map { "soundcloud:tracks:$it" }))
                .collection
                .mapNotNull { it.toDomainTrack() }
        } else {
            val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
            coroutineScope {
                chunks.map { chunk ->
                    async {
                        semaphore.withPermit {
                            try {
                                api.fetchTracksMobile(MobileUrnsFetchRequest(chunk.map { "soundcloud:tracks:$it" }))
                                    .collection
                                    .mapNotNull { it.toDomainTrack() }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }
                }.awaitAll().flatten()
            }
        }
        val byId = fetched.associateBy { it.id }
        return distinct.mapNotNull { byId[it] }
    }

    suspend fun peekCached(rawUrn: String): Playlist? {
        val urn = normalizePlaylistUrnOrNull(rawUrn) ?: return null
        if (isSystemPlaylistUrn(urn)) return null
        val cached = withContext(Dispatchers.IO) { cache.get(urn) } ?: return null
        val effectiveToken = tokenLookup(urn)
        if (effectiveToken != null && cached.secretToken != effectiveToken) return null
        return cached.playlist
    }

    companion object {
        const val TRACK_BATCH_SIZE = 200
        const val TRACK_BATCH_CONCURRENCY = 4
        const val METADATA_BATCH_SIZE = 100
        private const val MAX_EXTRA_PAGES = 20
        private const val MAX_DELTA_V3_PAGES = 100

        internal fun hasMetadataChanged(old: Playlist, fresh: Playlist): Boolean =
            old.title != fresh.title ||
                old.description != fresh.description ||
                old.artworkUrl != fresh.artworkUrl ||
                old.likesCount != fresh.likesCount ||
                old.repostsCount != fresh.repostsCount ||
                old.sharing != fresh.sharing ||
                old.genre != fresh.genre ||
                old.tagList != fresh.tagList ||
                old.setType != fresh.setType ||
                old.playlistType != fresh.playlistType ||
                old.releaseDate != fresh.releaseDate ||
                old.releaseCountdown != fresh.releaseCountdown ||
                old.lastModified != fresh.lastModified ||
                old.permalinkUrl != fresh.permalinkUrl ||
                old.user?.username != fresh.user?.username ||
                old.user?.avatarUrl != fresh.user?.avatarUrl
    }
}

object SoundCloudPlaylistRepository {
    val cache = SoundCloudPlaylistCache()
    val fetcher = SoundCloudPlaylistFetcher(cache)

    fun init(cacheRootDir: File) {
        cache.init(cacheRootDir)
    }

    fun invalidate(playlistId: Long) {
        cache.invalidate(playlistId)
    }

    fun invalidateUrn(urn: String) {
        cache.invalidateUrn(urn)
    }

    fun clear() {
        cache.clear()
        PlaylistSecretTokenStore.clear()
    }
}

suspend fun SoundCloudApi.getPlaylistMobile(
    playlistId: Long,
    secretToken: String? = null,
    forceRefresh: Boolean = false,
): Playlist = SoundCloudPlaylistRepository.fetcher
    .fetchPlaylistResult(this, playlistUrnForId(playlistId), secretToken, forceRefresh)
    .playlist

suspend fun SoundCloudApi.getPlaylistResultMobile(
    urn: String,
    secretToken: String? = null,
    forceRefresh: Boolean = false,
): PlaylistFetchResult = SoundCloudPlaylistRepository.fetcher
    .fetchPlaylistResult(this, urn, secretToken, forceRefresh)

suspend fun SoundCloudApi.getPlaylistByUrnMobile(
    urn: String,
    secretToken: String? = null,
    forceRefresh: Boolean = false,
): Playlist = SoundCloudPlaylistRepository.fetcher
    .fetchPlaylistResult(this, urn, secretToken, forceRefresh)
    .playlist

suspend fun SoundCloudApi.getTrackStationMobile(trackId: Long): Playlist =
    SoundCloudPlaylistRepository.fetcher
        .fetchPlaylistResult(this, trackStationUrn(trackId))
        .playlist

suspend fun SoundCloudApi.getArtistStationMobile(userId: Long): Playlist =
    SoundCloudPlaylistRepository.fetcher
        .fetchPlaylistResult(this, artistStationUrn(userId))
        .playlist

suspend fun SoundCloudApi.resolvePlaylistMobile(
    url: String,
    forceRefresh: Boolean = false,
): Playlist = SoundCloudPlaylistRepository.fetcher.resolvePlaylist(this, url, forceRefresh)

suspend fun SoundCloudApi.fetchPlaylistsMetadataMobile(
    urns: Collection<String>,
): Map<String, Playlist> = SoundCloudPlaylistRepository.fetcher.fetchPlaylistsMetadata(this, urns)

suspend fun SoundCloudApi.fetchTrackByIdMobile(
    trackId: Long,
    secretToken: String? = null,
): Track? = SoundCloudPlaylistRepository.fetcher.fetchTrackById(this, trackId, secretToken)

suspend fun SoundCloudApi.fetchTracksByIdsMobile(
    ids: Collection<Long>,
): List<Track> = SoundCloudPlaylistRepository.fetcher.fetchTracksByIds(this, ids)

suspend fun SoundCloudApi.fetchTracksByIdStringMobile(
    idsCsv: String,
): List<Track> {
    val ids = idsCsv.split(',').mapNotNull { it.trim().toLongOrNull() }
    return SoundCloudPlaylistRepository.fetcher.fetchTracksByIds(this, ids)
}

suspend fun SoundCloudApi.searchPlaylistsPageMobile(
    query: String,
    limit: Int = 20,
): UserPlaylistsResponse = SoundCloudPlaylistRepository.fetcher.searchPlaylists(this, query, limit)

suspend fun SoundCloudApi.searchAlbumsPageMobile(
    query: String,
    limit: Int = 20,
): UserPlaylistsResponse = SoundCloudPlaylistRepository.fetcher.searchAlbums(this, query, limit)

suspend fun SoundCloudApi.getPlaylistsPageMobile(
    url: String,
): UserPlaylistsResponse = SoundCloudPlaylistRepository.fetcher.getPlaylistsNextPage(this, url)

suspend fun SoundCloudApi.fetchUserPlaylistsPageMobile(
    userId: Long,
    limit: Int = 200,
): UserPlaylistsResponse = SoundCloudPlaylistRepository.fetcher.fetchUserPlaylists(this, userId, limit)

suspend fun SoundCloudApi.fetchUserAlbumsPageMobile(
    userId: Long,
    limit: Int = 20,
): UserPlaylistsResponse = SoundCloudPlaylistRepository.fetcher.fetchUserAlbums(this, userId, limit)

suspend fun SoundCloudApi.fetchMyPlaylistsAndRepostsMobile(): MyPlaylistsAndReposts =
    SoundCloudPlaylistRepository.fetcher.fetchMyPlaylistsAndReposts(this)

suspend fun SoundCloudApi.fetchMyLikedPlaylistsMobile(): List<TimedPlaylist> =
    SoundCloudPlaylistRepository.fetcher.fetchMyLikedPlaylists(this)
