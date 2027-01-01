package com.alananasss.kittytune.data.alarm

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.DownloadHealth
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository
import com.alananasss.kittytune.data.network.playlistUrnForId
import com.alananasss.kittytune.data.wave.MyWave
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.utils.NetworkUtils
import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The songs an alarm plays, found in time or found elsewhere. */
object AlarmMusic {
    private const val FETCH_TIMEOUT_MS = 7_000L
    private const val KEPT_SONGS = 200

    class Playable(val tracks: List<Track>, val context: PlaybackContext)

    private val app get() = KittyTuneApp.instance
    private val dao get() = AppDatabase.getDatabase(app).downloadDao()

    /**
     * What [alarm] plays now. Offline, only what is on this phone; and when its own music cannot be had, other
     * downloaded songs rather than nothing. Null leaves the ringing to the built-in sound.
     */
    suspend fun resolve(alarm: MusicAlarm): Playable? = withContext(Dispatchers.IO) {
        val source = alarm.source
        app.ensurePlayerDependencies()
        val online = NetworkUtils.isInternetAvailable(app)
        val saved = attempt { dao.getAllTracksList() }.orEmpty().filter { DownloadHealth.playablePath(app, it) != null }
        val savedIds = saved.mapTo(HashSet()) { it.id }

        val wanted = when (source.kind) {
            AlarmSourceKind.CHIME -> return@withContext null
            AlarmSourceKind.WAVE ->
                if (online) withTimeoutOrNull(FETCH_TIMEOUT_MS) { attempt { MyWave.quickBatch(PlayerPreferences(app).getWaveMode(), emptySet()) } }.orEmpty()
                    .ifEmpty { likes() }
                else likes()
            AlarmSourceKind.LIKES -> likes()
            AlarmSourceKind.DOWNLOADS -> saved.map { it.toTrack() }
            AlarmSourceKind.PLAYLIST -> playlist(source.id, online)
            AlarmSourceKind.TRACK -> listOfNotNull(decodeTrack(source.track))
        }
        val playable = BlockManager.filterBlocked(wanted).filter { online || it.id in savedIds }
        val tracks = playable.ifEmpty { BlockManager.filterBlocked(saved.map { it.toTrack() }) }
        if (tracks.isEmpty()) return@withContext null
        val mixes = source.kind != AlarmSourceKind.TRACK && source.kind != AlarmSourceKind.WAVE
        val fallback = playable.isEmpty()
        Playable(
            tracks = if (fallback || (alarm.shuffle && mixes)) tracks.shuffled() else tracks,
            context = if (fallback) PlaybackContext(str("lib_downloads"), "downloads") else source.playbackContext(),
        )
    }

    /** Has the songs of [alarm]'s playlist at hand before it rings, so that a slow network costs nothing then. */
    suspend fun warmUp(alarm: MusicAlarm) = withContext(Dispatchers.IO) {
        attempt { app.ensurePlayerDependencies() }
        if (alarm.source.kind == AlarmSourceKind.PLAYLIST && NetworkUtils.isInternetAvailable(app)) {
            attempt { playlist(alarm.source.id, online = true) }
        }
    }

    fun encodeTrack(track: Track): String = Gson().toJson(track)

    fun decodeTrack(json: String): Track? =
        if (json.isBlank()) null else runCatching { Gson().fromJson(json, Track::class.java) }.getOrNull()

    private suspend fun likes(): List<Track> {
        withTimeoutOrNull(FETCH_TIMEOUT_MS) { LikeRepository.awaitReady() }
        return LikeRepository.likedTracks.value
    }

    private suspend fun playlist(id: Long, online: Boolean): List<Track> {
        val stored = attempt { dao.getTracksForPlaylistSync(id) }.orEmpty().map { it.toTrack() }
        val kept = File(app.filesDir, "alarms/playlist-$id.json")
        if (online && id > 0) {
            val fetched = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                attempt {
                    SoundCloudPlaylistRepository.fetcher
                        .fetchPlaylistResult(RetrofitClient.create(app), playlistUrnForId(id))
                        .playlist.let { DownloadManager.joinPlaylistParts(it) }.tracks
                }
            }.orEmpty()
            if (fetched.isNotEmpty()) {
                runCatching {
                    kept.parentFile?.mkdirs()
                    kept.writeText(Gson().toJson(fetched.take(KEPT_SONGS)))
                }
                return fetched
            }
        }
        return stored.ifEmpty {
            runCatching { Gson().fromJson(kept.readText(), Array<Track>::class.java).toList() }.getOrDefault(emptyList())
        }
    }

    private fun AlarmSource.playbackContext() = when (kind) {
        AlarmSourceKind.WAVE -> PlaybackContext(str("wave_title"), "my_wave")
        AlarmSourceKind.LIKES -> PlaybackContext(str("lib_liked_tracks"), "likes")
        AlarmSourceKind.DOWNLOADS -> PlaybackContext(str("lib_downloads"), "downloads")
        AlarmSourceKind.PLAYLIST -> PlaybackContext(title, id.toString(), imageUrl = artwork.ifBlank { null })
        else -> PlaybackContext(str("alarms_title"), "alarms")
    }

    internal fun LocalTrack.toTrack() = Track(
        id = id,
        title = title,
        artworkUrl = artworkUrl.ifBlank { localArtworkPath },
        durationMs = duration,
        user = User(0, artist, null),
        source = source?.takeIf { it.isNotBlank() } ?: if (id < 0) "local" else "soundcloud",
        permalinkUrl = permalinkUrl,
    )

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
