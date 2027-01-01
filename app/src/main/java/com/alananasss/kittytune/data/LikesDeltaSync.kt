package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.network.ApiCollection
import com.alananasss.kittytune.data.network.MobileApiTrack
import com.alananasss.kittytune.data.network.MobileDeltaSyncCursor
import com.alananasss.kittytune.data.network.MobileDeltaSyncCursors
import com.alananasss.kittytune.data.network.MobileDeltaSyncEntities
import com.alananasss.kittytune.data.network.MobileDeltaSyncEntity
import com.alananasss.kittytune.data.network.MobileDeltaSyncRequest
import com.alananasss.kittytune.data.network.MobileDeltaSyncResponse
import com.alananasss.kittytune.data.network.MobileDeltaSyncSnapshot
import com.alananasss.kittytune.data.network.MobileDeltaUpdate
import com.alananasss.kittytune.data.network.MobileUrnsFetchRequest
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.Track
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * SoundCloud official mobile delta sync for liked tracks (`api-mobile.soundcloud.com`):
 *   1. `POST /you/update_collections/v2` (or paginated `/v3` in 1,000-like slices for huge libraries)
 *      sends only `{ target_urn, timestamp }` pairs of what we already hold locally.
 *   2. The server responds only with diffs (`add`, `remove`, `update`).
 *   3. `POST /tracks/fetch` (100 URNs per request, up to 4 concurrent) hydrates ONLY newly added
 *      tracks that are not already in our local library.
 */
internal object LikesDeltaSync {
    const val V2_MAX_SNAPSHOT_ITEMS = 8_000
    const val V3_BATCH_SIZE = 1_000
    const val FETCH_TRACKS_BATCH_SIZE = 100
    private const val FETCH_TRACKS_CONCURRENCY = 4
    private const val MAX_V3_PAGES = 100

    private val ENTITY_TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).withZone(ZoneOffset.UTC)

    private val LEGACY_SPACE_FORMATTER: DateTimeFormatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("yyyy/MM/dd HH:mm:ss")
        .optionalStart()
        .appendLiteral(' ')
        .appendOffset("+HHMM", "+0000")
        .optionalEnd()
        .parseDefaulting(ChronoField.OFFSET_SECONDS, 0)
        .toFormatter(Locale.US)

    private val ISO_NO_OFFSET_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.US).withZone(ZoneOffset.UTC)

    data class Outcome(
        val addedTracks: List<Track>,
        val updatedTimestamps: Map<Long, Long>,
        val removedIds: Set<Long>,
        private val removalBaseline: Map<Long, Track>,
        val baselineMatchedUser: Boolean,
        val usedPaginated: Boolean,
        val deltaCalls: Int,
        val fetchCalls: Int,
        val missingCount: Int,
        val elapsedMs: Long,
    ) {
        // The repository re-reads the live list in its atomic update. A re-like is a new
        // Track instance, even if it happens in the same millisecond as the snapshot.
        fun canRemove(current: Track): Boolean = removalBaseline[current.id] === current

        val hasChanges: Boolean
            get() = !baselineMatchedUser ||
                addedTracks.isNotEmpty() ||
                updatedTimestamps.isNotEmpty() ||
                removedIds.isNotEmpty()
    }

    fun formatEntityTimestamp(millis: Long): String {
        val safeMillis = if (millis > 0L) millis else 1_000L
        return ENTITY_TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(safeMillis))
    }

    fun parseTimestamp(raw: String?): Long {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return 0L
        runCatching { return Instant.parse(text).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        runCatching { return OffsetDateTime.parse(text, LEGACY_SPACE_FORMATTER).toInstant().toEpochMilli() }
        runCatching { return ISO_NO_OFFSET_FORMATTER.parse(text, Instant::from).toEpochMilli() }
        runCatching { return LocalDate.parse(text.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        return 0L
    }

    suspend fun sync(
        api: SoundCloudApi,
        localTracks: List<Track>,
        blacklist: Set<Long>,
        previousSyncedUserId: Long?,
        currentUserId: Long,
        onSlimTrack: (Track) -> Track = { it },
    ): Outcome = syncWithTransport(
        deltaV2 = { api.deltaSyncCollectionsV2(it) },
        deltaV3 = { api.deltaSyncCollectionsV3(it) },
        fetchTracks = { urns -> api.fetchTracksMobile(MobileUrnsFetchRequest(urns)) },
        localTracks = localTracks,
        blacklist = blacklist,
        previousSyncedUserId = previousSyncedUserId,
        currentUserId = currentUserId,
        onSlimTrack = onSlimTrack,
    )

    internal suspend fun syncWithTransport(
        deltaV2: suspend (MobileDeltaSyncRequest) -> MobileDeltaSyncResponse,
        deltaV3: suspend (MobileDeltaSyncRequest) -> MobileDeltaSyncResponse,
        fetchTracks: suspend (List<String>) -> ApiCollection<MobileApiTrack>,
        localTracks: List<Track>,
        blacklist: Set<Long>,
        previousSyncedUserId: Long?,
        currentUserId: Long,
        onSlimTrack: (Track) -> Track = { it },
    ): Outcome {
        val startedNs = System.nanoTime()
        val baselineMatchedUser =
            previousSyncedUserId == null || previousSyncedUserId <= 0L || previousSyncedUserId == currentUserId

        val baseline = if (!baselineMatchedUser) {
            emptyList()
        } else {
            localTracks.asSequence()
                .filter { it.id > 0L && (it.source == null || it.source == "soundcloud") && it.id !in blacklist }
                .distinctBy { it.id }
                .sortedByDescending { it.likedAt ?: 0L }
                .toList()
        }
        val localById = baseline.associateBy { it.id }

        var usedPaginated = false
        var deltaCalls = 0
        val updates: List<MobileDeltaUpdate> = if (baseline.size <= V2_MAX_SNAPSHOT_ITEMS) {
            val v2Attempt = try {
                deltaCalls++
                val entities = baseline.map {
                    MobileDeltaSyncEntity("soundcloud:tracks:${it.id}", formatEntityTimestamp(it.likedAt ?: 0L))
                }
                val resp = deltaV2(
                    MobileDeltaSyncRequest(
                        snapshot = MobileDeltaSyncSnapshot(likes = MobileDeltaSyncEntities(tracks = entities)),
                        cursor = null,
                    )
                )
                val err = resp.meta?.errors?.likes?.tracks
                if (err != null) {
                    throw IllegalStateException("Mobile delta v2 error ${err.code}: ${err.description}")
                }
                resp.updates?.likes?.tracks.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (v2Attempt != null) {
                v2Attempt
            } else {
                usedPaginated = true
                val (v3Updates, calls) = runPaginatedV3(deltaV3, baseline)
                deltaCalls += calls
                v3Updates
            }
        } else {
            usedPaginated = true
            val (v3Updates, calls) = runPaginatedV3(deltaV3, baseline)
            deltaCalls += calls
            v3Updates
        }

        val removedIds = HashSet<Long>()
        val updatedTimestamps = HashMap<Long, Long>()
        val neededLikedAt = LinkedHashMap<Long, Long?>()

        for (update in updates) {
            if (!update.targetUrn.contains(":tracks:")) continue
            val trackId = parseSoundCloudUrnId(update.targetUrn)
            if (trackId <= 0L) continue
            val ts = parseTimestamp(update.updatedAt).takeIf { it > 0L }

            when (update.action.uppercase(Locale.ROOT)) {
                "REMOVE" -> {
                    neededLikedAt.remove(trackId)
                    updatedTimestamps.remove(trackId)
                    removedIds.add(trackId)
                }
                "ADD", "UPDATE" -> {
                    if (trackId in blacklist) continue
                    removedIds.remove(trackId)
                    val existing = localById[trackId]
                    if (existing != null) {
                        if (ts != null && ts != existing.likedAt) {
                            updatedTimestamps[trackId] = ts
                        }
                    } else {
                        neededLikedAt[trackId] = ts
                    }
                }
            }
        }

        val fetchedTracks = ArrayList<Track>(neededLikedAt.size)
        var fetchCalls = 0
        var missingCount = 0
        if (neededLikedAt.isNotEmpty()) {
            val semaphore = Semaphore(FETCH_TRACKS_CONCURRENCY)
            val chunks = neededLikedAt.keys.chunked(FETCH_TRACKS_BATCH_SIZE)
            fetchCalls = chunks.size
            val results = coroutineScope {
                chunks.map { chunk ->
                    async {
                        semaphore.withPermit {
                            val urns = chunk.map { "soundcloud:tracks:$it" }
                            fetchChunkWithRetry(fetchTracks, urns)
                        }
                    }
                }.awaitAll()
            }
            val seenIds = HashSet<Long>(neededLikedAt.size)
            for (collection in results) {
                for (mobileTrack in collection.collection) {
                    val domain = mobileTrack.toDomainTrack() ?: continue
                    val id = domain.id
                    if (!seenIds.add(id)) continue
                    val likedAt = neededLikedAt[id]
                    val hydrated = domain.copy(isLiked = true, likedAt = likedAt)
                    fetchedTracks.add(onSlimTrack(hydrated))
                }
            }
            missingCount = (neededLikedAt.size - seenIds.size).coerceAtLeast(0)
        }

        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
        return Outcome(
            addedTracks = fetchedTracks,
            updatedTimestamps = updatedTimestamps,
            removedIds = removedIds,
            removalBaseline = removedIds.mapNotNull { id -> localById[id]?.let { id to it } }.toMap(),
            baselineMatchedUser = baselineMatchedUser,
            usedPaginated = usedPaginated,
            deltaCalls = deltaCalls,
            fetchCalls = fetchCalls,
            missingCount = missingCount,
            elapsedMs = elapsedMs,
        )
    }

    private suspend fun runPaginatedV3(
        deltaV3: suspend (MobileDeltaSyncRequest) -> MobileDeltaSyncResponse,
        baseline: List<Track>,
    ): Pair<List<MobileDeltaUpdate>, Int> {
        val collected = ArrayList<MobileDeltaUpdate>()
        val sentIds = HashSet<Long>(baseline.size)
        var cursor: MobileDeltaSyncCursor? = null
        var calls = 0

        do {
            if (calls >= MAX_V3_PAGES) {
                throw IllegalStateException("Mobile delta v3 exceeded $MAX_V3_PAGES pages")
            }
            val batch = if (cursor == null) {
                baseline.take(V3_BATCH_SIZE)
            } else {
                val cutoffMs = parseTimestamp(cursor.timestamp)
                val upperBound = if (cutoffMs > 0L) cutoffMs + 999L else Long.MAX_VALUE
                baseline.asSequence()
                    .filter { it.id !in sentIds && (it.likedAt ?: 0L) <= upperBound }
                    .take(V3_BATCH_SIZE)
                    .toList()
            }
            for (t in batch) sentIds.add(t.id)
            val entities = batch.map {
                MobileDeltaSyncEntity("soundcloud:tracks:${it.id}", formatEntityTimestamp(it.likedAt ?: 0L))
            }
            calls++
            val resp = deltaV3(
                MobileDeltaSyncRequest(
                    snapshot = MobileDeltaSyncSnapshot(likes = MobileDeltaSyncEntities(tracks = entities)),
                    cursor = cursor?.let { MobileDeltaSyncCursors(tracks = it) },
                )
            )
            val err = resp.meta?.errors?.likes?.tracks
            if (err != null) {
                throw IllegalStateException("Mobile delta v3 error ${err.code}: ${err.description}")
            }
            collected.addAll(resp.updates?.likes?.tracks.orEmpty())
            cursor = resp.cursor?.tracks
        } while (cursor != null)

        return collected to calls
    }

    private suspend fun fetchChunkWithRetry(
        fetchTracks: suspend (List<String>) -> ApiCollection<MobileApiTrack>,
        urns: List<String>,
    ): ApiCollection<MobileApiTrack> {
        return try {
            fetchTracks(urns)
        } catch (e: CancellationException) {
            throw e
        } catch (first: Exception) {
            delay(300L)
            try {
                fetchTracks(urns)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw first
            }
        }
    }
}
