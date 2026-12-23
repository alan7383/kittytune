package com.alananasss.kittytune.ui.home

import android.content.Context
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.StreamItem
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.profile.ArtistRelease
import com.alananasss.kittytune.ui.profile.forShelf
import com.google.gson.Gson
import java.io.File
import java.time.LocalDate

/**
 * Persistent disk cache for the "From your artists" release shelf (`artist_releases_v1.json`).
 *
 * Avoids scanning hundreds of artist profiles on every app launch while keeping recent
 * SoundCloud uploads fresh via `/stream` and limiting full per-artist refreshes to new
 * artists or after [REFRESH_TTL_MS].
 */
internal object ArtistReleasesCache {
    const val REFRESH_TTL_MS = 6L * 60 * 60 * 1000L
    const val MAX_CACHED_RELEASES_PER_TARGET = 12
    private const val CACHE_FILE_NAME = "artist_releases_v1.json"

    data class Entry(
        val fetchedAtMs: Long,
        val releases: List<ArtistRelease>,
    )

    data class PersistedEntry(
        val fetchedAtMs: Long = 0L,
        val songs: List<Track> = emptyList(),
        val records: List<Playlist> = emptyList(),
    )

    data class Snapshot(
        val version: Int = 1,
        val byTargetKey: Map<String, PersistedEntry> = emptyMap(),
    )

    private val gson = Gson()
    @Volatile
    private var cacheFile: File? = null

    fun init(context: Context) {
        if (cacheFile == null) {
            cacheFile = File(context.applicationContext.cacheDir, CACHE_FILE_NAME)
        }
    }

    @Synchronized
    fun read(): Map<String, Entry> {
        val target = cacheFile ?: return emptyMap()
        val snapshot = runCatching {
            target.takeIf { it.exists() }?.bufferedReader()?.use { reader ->
                gson.fromJson(reader, Snapshot::class.java)
            }
        }.onFailure {
            runCatching { android.util.Log.e("ArtistReleasesCache", "Failed to read cache", it) }
        }.getOrNull() ?: return emptyMap()
        return fromSnapshot(snapshot)
    }

    internal fun serializeSnapshot(entries: Map<String, Entry>): String =
        gson.toJson(toSnapshot(entries))

    internal fun deserializeSnapshot(rawJson: String): Map<String, Entry> {
        val snapshot = gson.fromJson(rawJson, Snapshot::class.java) ?: return emptyMap()
        return fromSnapshot(snapshot)
    }

    @Synchronized
    fun write(entries: Map<String, Entry>) {
        val target = cacheFile ?: return
        runCatching {
            val parent = target.parentFile ?: return
            parent.mkdirs()
            val snapshot = toSnapshot(entries)
            val tmp = File(parent, CACHE_FILE_NAME + ".tmp")
            tmp.bufferedWriter().use { writer -> gson.toJson(snapshot, writer) }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    @Synchronized
    fun clear() {
        val target = cacheFile ?: return
        runCatching { target.delete() }
        target.parentFile?.let { parent ->
            runCatching { File(parent, CACHE_FILE_NAME + ".tmp").delete() }
        }
    }

    fun toSnapshot(entries: Map<String, Entry>): Snapshot {
        val persisted = LinkedHashMap<String, PersistedEntry>(entries.size)
        for ((key, entry) in entries) {
            val capped = entry.releases.take(MAX_CACHED_RELEASES_PER_TARGET).forShelf()
            val songs = capped.filterIsInstance<ArtistRelease.Song>()
                .map { it.track.copy(media = null) }
            val records = capped.filterIsInstance<ArtistRelease.Record>()
                .map { it.playlist }
            persisted[key] = PersistedEntry(
                fetchedAtMs = entry.fetchedAtMs,
                songs = songs,
                records = records,
            )
        }
        return Snapshot(version = 1, byTargetKey = persisted)
    }

    fun fromSnapshot(snapshot: Snapshot): Map<String, Entry> {
        val restored = LinkedHashMap<String, Entry>(snapshot.byTargetKey.size)
        for ((key, raw) in snapshot.byTargetKey) {
            val releases = ArtistRelease.latestOf(raw.songs.orEmpty(), raw.records.orEmpty())
                .forShelf()
                .take(MAX_CACHED_RELEASES_PER_TARGET)
            restored[key] = Entry(
                fetchedAtMs = raw.fetchedAtMs,
                releases = releases,
            )
        }
        return restored
    }

    /**
     * Merges original creator uploads (never reposts) from `/stream` into existing cached
     * artist entries, returning true if at least one artist entry changed.
     */
    fun mergeStreamItems(
        streamItems: List<StreamItem>,
        knownSoundCloudIds: Set<Long>,
        entries: MutableMap<String, Entry>,
        today: LocalDate = LocalDate.now(),
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (streamItems.isEmpty() || knownSoundCloudIds.isEmpty()) return false

        val songsByArtist = HashMap<Long, MutableList<Track>>()
        val recordsByArtist = HashMap<Long, MutableList<Playlist>>()

        for (item in streamItems) {
            when (item.type) {
                "track" -> {
                    val track = item.track ?: continue
                    val creatorId = track.user?.id?.takeIf { it > 0L }
                        ?: parseSoundCloudUrnId(track.user?.urn).takeIf { it > 0L }
                        ?: continue
                    if (creatorId !in knownSoundCloudIds) continue
                    songsByArtist.getOrPut(creatorId) { mutableListOf() }.add(track)
                }
                "playlist" -> {
                    val playlist = item.playlist ?: continue
                    if (!playlist.isRealAlbum) continue
                    val creatorId = playlist.user?.id?.takeIf { it > 0L }
                        ?: parseSoundCloudUrnId(playlist.user?.urn).takeIf { it > 0L }
                        ?: continue
                    if (creatorId !in knownSoundCloudIds) continue
                    recordsByArtist.getOrPut(creatorId) { mutableListOf() }.add(playlist)
                }
            }
        }

        val affectedArtists = songsByArtist.keys + recordsByArtist.keys
        if (affectedArtists.isEmpty()) return false

        var changed = false
        for (artistId in affectedArtists) {
            val key = "sc:$artistId"
            val existing = entries[key]
            val existingSongs = existing?.releases?.filterIsInstance<ArtistRelease.Song>()?.map { it.track }.orEmpty()
            val existingRecords = existing?.releases?.filterIsInstance<ArtistRelease.Record>()?.map { it.playlist }.orEmpty()
            val incomingSongs = songsByArtist[artistId].orEmpty()
            val incomingRecords = recordsByArtist[artistId].orEmpty()

            val merged = ArtistRelease.latestOf(
                tracks = incomingSongs + existingSongs,
                records = incomingRecords + existingRecords,
            )
                .filter { release -> release.day?.isAfter(today.plusDays(1)) != true }
                .forShelf()
                .take(MAX_CACHED_RELEASES_PER_TARGET)

            val prevKeys = existing?.releases?.map { it.key }.orEmpty()
            val nextKeys = merged.map { it.key }
            if (prevKeys != nextKeys) {
                changed = true
            }
            if (existing == null || prevKeys != nextKeys) {
                entries[key] = Entry(
                    fetchedAtMs = existing?.fetchedAtMs ?: 0L,
                    releases = merged,
                )
            }
        }
        return changed
    }
}
