package com.alananasss.kittytune.data.search

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.fetchMyLikedPlaylistsMobile
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.TopResultRanker
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Something of the listener's own that answers to what is being typed. */
internal sealed interface LibraryHit {
    val key: String

    data class Artist(val user: User) : LibraryHit { override val key get() = "artist_${user.id}" }
    data class Song(val track: Track) : LibraryHit { override val key get() = "track_${track.id}" }
    data class Collection(val playlist: Playlist) : LibraryHit { override val key get() = "playlist_${playlist.id}" }
}

/** What the listener follows, likes and made, ready to be looked through at every key: the names are folded once. */
internal class LibraryIndex(artists: List<User>, tracks: List<Track>, playlists: List<Playlist>) {
    private class Entry(val hit: LibraryHit, val name: String, val by: String)

    private val entries: List<Entry> = buildList {
        artists.distinctBy { it.id }.forEach { add(Entry(LibraryHit.Artist(it), fold(it.username), "")) }
        tracks.distinctBy { it.id }.forEach { add(Entry(LibraryHit.Song(it), fold(it.title), fold(it.user?.username))) }
        playlists.distinctBy { it.id }.forEach { add(Entry(LibraryHit.Collection(it), fold(it.title), fold(it.user?.username))) }
    }

    /**
     * The [limit] nearest to [query]: a name that starts with it, then a name with a word that does, then what is by
     * someone so called. Within each, artists come before songs and songs before playlists, the latest first.
     */
    fun find(query: String, limit: Int = MAX_HITS): List<LibraryHit> {
        val wanted = fold(query)
        if (wanted.isEmpty()) return emptyList()
        return entries.mapNotNull { entry -> rank(entry, wanted)?.let { it to entry.hit } }
            .sortedBy { it.first }.take(limit).map { it.second }
    }

    private fun rank(entry: Entry, wanted: String): Int? = when {
        entry.name == wanted -> 0
        entry.name.startsWith(wanted) -> 1
        " $wanted" in entry.name -> 2
        entry.by.startsWith(wanted) || " $wanted" in entry.by -> 3
        // One or two letters are in the middle of nearly every word.
        wanted.length >= 3 && wanted in entry.name -> 4
        else -> null
    }

    companion object {
        const val MAX_HITS = 3
        private fun fold(text: String?) = TopResultRanker.normalize(text.orEmpty())
    }
}

/**
 * What shows between the search field and the results while words are being typed: first what the listener already has,
 * found here and at once, then the searches SoundCloud proposes. The results keep coming underneath on their own.
 */
internal class SearchSuggester(
    private val scope: CoroutineScope,
    private val loadIndex: suspend () -> LibraryIndex,
    private val propose: suspend (String) -> List<String>,
) {
    var hits by mutableStateOf<List<LibraryHit>>(emptyList()); private set
    var proposals by mutableStateOf<List<String>>(emptyList()); private set

    /** What was typed, as the suggestions answer to it. */
    var query by mutableStateOf(""); private set

    /** The row the arrow keys are on: the hits first, then the proposals; -1 for none. */
    var selected by mutableStateOf(-1); private set
    private var open by mutableStateOf(false)
    private var job: Job? = null
    private var index: LibraryIndex? = null

    val isVisible: Boolean get() = open && (hits.isNotEmpty() || proposals.isNotEmpty())

    fun typed(text: String) {
        val wanted = text.trim()
        job?.cancel()
        selected = -1
        if (wanted.isEmpty()) return reset()
        // Read again at each new search, so that a like of a minute ago is there.
        if (query.isEmpty()) index = null
        query = wanted
        open = true
        // Those that still fit stay while the next ones are on their way, instead of blinking out at every key.
        proposals = keep(proposals, wanted)
        job = scope.launch {
            launch {
                val known = index ?: loadIndex().also { index = it }
                hits = withContext(Dispatchers.Default) { known.find(wanted) }
            }
            delay(TYPING_PAUSE_MS)
            val proposed = try {
                propose(wanted)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (proposed.isNotEmpty() || proposals.isEmpty()) proposals = tidy(proposed, wanted)
        }
    }

    /** The words are settled, or something was chosen: the results have the page to themselves until the next key. */
    fun close() {
        job?.cancel()
        open = false
        selected = -1
    }

    fun reset() {
        close()
        query = ""
        hits = emptyList()
        proposals = emptyList()
    }

    /** Moves the arrow keys' choice by [step]; past either end is back in the field. */
    fun move(step: Int): Boolean {
        if (!isVisible) return false
        val count = hits.size + proposals.size
        selected = when (val next = selected + step) {
            -2 -> count - 1
            count -> -1
            else -> next
        }
        return true
    }

    companion object {
        private const val TYPING_PAUSE_MS = 120L
        private const val MAX_PROPOSALS = 9

        private fun keep(old: List<String>, wanted: String) = old.filter { it.startsWith(wanted, ignoreCase = true) && !it.equals(wanted, ignoreCase = true) }

        /** Without what says no more than the field does, nor the same words twice. */
        internal fun tidy(proposed: List<String>, wanted: String): List<String> = proposed.map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(wanted, ignoreCase = true) }.distinctBy { it.lowercase() }.take(MAX_PROPOSALS)
    }
}

/** Gathers what the listener has: nothing is asked of SoundCloud but the liked playlists, and those once in a while. */
internal object SearchLibrary {
    private const val FRESH_MS = 10 * 60 * 1000L
    private var likedPlaylists: List<Playlist> = emptyList()
    private var account: String? = null
    private var askedAt = 0L

    fun clear() {
        likedPlaylists = emptyList()
        account = null
        askedAt = 0L
    }

    suspend fun load(context: Context, api: SoundCloudApi, token: String?): LibraryIndex = withContext(Dispatchers.IO) {
        val artists = DownloadManager.getSavedArtists().first().sortedByDescending { it.savedAt }.map { User(it.id, it.username, it.avatarUrl) }
        val tracks = LikeRepository.likedTracks.value + quietly { com.alananasss.kittytune.ui.library.LibraryUploadsCache.get(context).read() }
        val gone = DownloadManager.deletedPlaylistIds.value
        val likedIds = LikeRepository.likedPlaylists.value
        val local = quietly { com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao().getAllPlaylistsList() }
            .filter { it.id !in gone && (it.id < 0 || it.isUserCreated || it.isDownloaded || it.id in likedIds) }
            .sortedByDescending { it.addedAt }
            .map {
                Playlist(it.id, it.title, it.localCoverPath?.ifEmpty { null } ?: it.artworkUrl, null, it.trackCount,
                    user = User(0, it.artist, null), isAlbum = it.isAlbum, permalinkUrl = it.permalinkUrl)
            }
        val recent = LikeRepository.recentPlaylistLikes.map { it.playlist }
        LibraryIndex(artists, tracks, (recent + local + liked(api, token)).filter { it.id !in gone })
    }

    private suspend fun liked(api: SoundCloudApi, token: String?): List<Playlist> {
        if (token.isNullOrEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        if (account == token && now - askedAt in 0 until FRESH_MS) return likedPlaylists
        if (account != token) likedPlaylists = emptyList()
        try {
            likedPlaylists = api.fetchMyLikedPlaylistsMobile().map { item ->
                if (!item.isSystemPlaylist) item.playlist
                else item.playlist.copy(id = item.playlist.id.takeIf { it != 0L } ?: abs(item.urn.hashCode().toLong()), urn = item.urn, tracks = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        account = token
        askedAt = now
        return likedPlaylists
    }

    private suspend fun <T> quietly(read: suspend () -> List<T>): List<T> = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}

/** Where a playlist of the library opens, as the rest of the search names it. */
internal fun Playlist.searchDestination(): String {
    val link = permalinkUrl.orEmpty() + " " + urn.orEmpty()
    val numericId = Regex("stations:(\\d+)").find(link)?.groupValues?.get(1)?.toLongOrNull() ?: id
    return when {
        permalinkUrl?.startsWith("yt_radio:") == true || permalinkUrl?.startsWith("spotify_radio:") == true -> id.toString()
        urn?.startsWith("spotify:") == true -> urn.orEmpty()
        permalinkUrl?.startsWith("spotify:") == true -> permalinkUrl.orEmpty()
        "spotify.com/playlist/" in link -> "spotify:playlist:" + link.substringAfter("spotify.com/playlist/").takeWhile { it.isLetterOrDigit() }
        "spotify.com/album/" in link -> "spotify:album:" + link.substringAfter("spotify.com/album/").takeWhile { it.isLetterOrDigit() }
        "track-stations" in link -> "station:$numericId"
        "artist-stations" in link -> "station_artist:$numericId"
        urn?.startsWith("soundcloud:system-playlists:") == true -> "system_playlist:$urn"
        id < 0 -> "local_playlist:$id"
        else -> id.toString()
    }
}
