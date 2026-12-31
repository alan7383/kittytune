package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository
import com.alananasss.kittytune.data.network.artistStationUrn
import com.alananasss.kittytune.data.network.playlistUrnForId
import com.alananasss.kittytune.data.network.trackStationUrn
import com.alananasss.kittytune.domain.PlaylistCopyRequest
import com.alananasss.kittytune.domain.PlaylistCreatePayload
import com.alananasss.kittytune.domain.PlaylistCreateRequest
import com.alananasss.kittytune.domain.Track
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Copies a playlist into the account. SoundCloud does it itself where it can (`POST /playlists/{urn}/copy`, as in the
 * official app); for anything else, an album or somebody else's playlist, a new playlist is made with the same songs.
 */
object PlaylistCopy {
    sealed interface Outcome {
        data class Copied(val id: Long, val title: String) : Outcome
        data object Offline : Outcome
        data object Refused : Outcome
    }

    internal data class Copy(val id: Long, val title: String?, val artworkUrl: String?, val trackCount: Int)

    private val SYSTEM_URN = Regex("soundcloud:system-playlists:[^?&/\\s]+")

    /**
     * Whether the page at [route] is a playlist. Likes, downloads and local files are not: copying a few thousand likes
     * would make ten playlists in a row on the account.
     */
    fun isPlaylist(route: String): Boolean =
        route !in setOf("likes", "downloads", "local_files", "vk_likes") && !route.startsWith("liked_by:")

    /**
     * What SoundCloud copies itself for the page at [route], or null where it would refuse: it takes only the account's
     * own playlists, not its albums, and SoundCloud's mixes and stations. It answers 403 for anybody else's playlist.
     */
    fun sourceUrn(route: String, id: Long, mine: Boolean, album: Boolean, urn: String?): String? = when {
        route.startsWith("station_artist:") -> if (id > 0) artistStationUrn(id) else null
        route.startsWith("station:") -> if (id > 0) trackStationUrn(id) else null
        else -> SYSTEM_URN.find(route)?.value
            ?: urn?.let { SYSTEM_URN.matchEntire(it)?.value }
            ?: if (id > 0 && mine && !album && ':' !in route) playlistUrnForId(id) else null
    }

    internal fun read(body: JsonElement?): Copy? {
        val root = body?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val playlist = root.get("playlist")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
        fun JsonObject.text(name: String) = get(name)?.takeIf { it.isJsonPrimitive }?.asString
        val id = playlist.text("urn")?.substringAfterLast(':')?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return Copy(id, playlist.text("title"), playlist.text("artwork_url"), playlist.text("track_count")?.toIntOrNull() ?: 0)
    }

    /**
     * Copies the page's playlist under [title] and puts the copy in the library.
     *
     * @param source what [sourceUrn] says, null when the copy has to be made here.
     * @param songs every song of the page, in order. SoundCloud keeps at most 500 songs in a playlist; past them, and
     *   for the songs of other services, they are added after it like any others (issues #128 and #208).
     */
    suspend fun copy(api: SoundCloudApi, source: String?, title: String, isPublic: Boolean, songs: List<Track>): Outcome = try {
        val name = title.trim()
        if (TokenManager(com.alananasss.kittytune.KittyTuneApp.instance).isGuestMode()) copyOnDevice(name, songs)
        else source?.let { copyOnSoundCloud(api, it, name, isPublic, songs) } ?: rebuild(api, name, isPublic, songs)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        Outcome.Offline
    } catch (e: Exception) {
        android.util.Log.e("PlaylistCopy", "could not copy a playlist", e)
        Outcome.Refused
    }

    private suspend fun copyOnDevice(name: String, songs: List<Track>): Outcome {
        val id = DownloadManager.createUserPlaylist(name)
        if (songs.isNotEmpty()) DownloadManager.addTracksToPlaylistBulk(id, songs)
        return Outcome.Copied(id, name)
    }

    /** Null when SoundCloud will not copy [urn], which leaves making the copy here; its own failures are reported. */
    private suspend fun copyOnSoundCloud(api: SoundCloudApi, urn: String, name: String, isPublic: Boolean, songs: List<Track>): Outcome? {
        val response = api.copyPlaylist(urn, PlaylistCopyRequest(name, isPublic))
        if (response.code() in listOf(400, 403, 404, 422) && songs.isNotEmpty()) return null
        val copy = (if (response.isSuccessful) read(response.body()) else null) ?: return Outcome.Refused
        val kept = copy.title?.takeIf { it.isNotBlank() } ?: name
        keep(copy.id, kept, copy.artworkUrl.orEmpty(), copy.trackCount)
        val original = urn.takeIf { it.startsWith("soundcloud:playlists:") }?.substringAfterLast(':')?.toLongOrNull()
        val local = songs.filterNot(::onSoundCloud)
        val parts = original?.let(PlaylistPartsStore::partsOf).orEmpty()
        if (parts.isNotEmpty()) {
            val left = try {
                parts.flatMap { SoundCloudPlaylistRepository.fetcher.fetchPlaylistResult(api, playlistUrnForId(it)).playlist.tracks.orEmpty() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                songs.filter(::onSoundCloud).drop(copy.trackCount)
            }
            DownloadManager.addPartsToCopy(copy.id, kept, isPublic, left.map { it.id }.distinct(), always = true)
        }
        if (local.isNotEmpty()) DownloadManager.addTracksToPlaylistBulk(copy.id, local)
        return Outcome.Copied(copy.id, kept)
    }

    /** SoundCloud has made the copy by now: failing to note it here must not read as a copy that failed, and be done twice. */
    private suspend fun keep(id: Long, title: String, artworkUrl: String, trackCount: Int) {
        try {
            DownloadManager.keepCopiedPlaylist(id, title, artworkUrl, trackCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("PlaylistCopy", "copy $id is on SoundCloud but not in the library yet", e)
        }
    }

    private suspend fun rebuild(api: SoundCloudApi, name: String, isPublic: Boolean, songs: List<Track>): Outcome {
        val first = firstSongs(songs)
        // Nothing SoundCloud could hold: a playlist of this device, rather than an empty one there.
        if (first.isEmpty()) return copyOnDevice(name, songs)
        val response = api.createPlaylist(PlaylistCreateRequest(PlaylistCreatePayload(name, isPublic), first.map { "soundcloud:tracks:${it.id}" }))
        val made = (if (response.isSuccessful) read(response.body()) else null) ?: return Outcome.Refused
        keep(made.id, name, made.artworkUrl.orEmpty(), first.size)
        val (more, local) = songsLeft(songs, first.map { it.id }).partition(::onSoundCloud)
        DownloadManager.addPartsToCopy(made.id, name, isPublic, more.map { it.id }.distinct(), always = false)
        if (local.isNotEmpty()) DownloadManager.addTracksToPlaylistBulk(made.id, local)
        return Outcome.Copied(made.id, name)
    }

    private fun onSoundCloud(it: Track) = it.isSoundCloudCatalogTrack

    /** The songs a new SoundCloud playlist is made with: at most 500, and only those SoundCloud has. */
    internal fun firstSongs(songs: List<Track>): List<Track> =
        songs.filter(::onSoundCloud).distinctBy { it.id }.take(PlaylistTrackEdits.MAX_TRACKS)

    /** The songs that are not in [held] yet, in order. */
    internal fun songsLeft(songs: List<Track>, held: List<Long>): List<Track> {
        val ids = held.toHashSet()
        return songs.filter { it.id !in ids }
    }
}
