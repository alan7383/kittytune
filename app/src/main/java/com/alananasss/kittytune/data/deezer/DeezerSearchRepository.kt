package com.alananasss.kittytune.data.deezer

import android.net.Uri
import com.alananasss.kittytune.data.search.ProviderSearchRanker
import com.alananasss.kittytune.domain.ExternalArtistProfile
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.TrackPublisherMetadata
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import com.alananasss.kittytune.data.zapret.ZapretManager

data class DeezerSearchResult(
    val tracks: List<Track> = emptyList(),
    val albums: List<Playlist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val artists: List<User> = emptyList()
)

object DeezerSearchRepository {
    private const val API_BASE = "https://api.deezer.com"

    private val client = ZapretManager.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun search(query: String, limit: Int = 50): DeezerSearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext DeezerSearchResult()
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")

        coroutineScope {
            val tracksDeferred = async { fetchJson("$API_BASE/search/track?q=$encodedQuery&limit=$limit") }
            val albumsDeferred = async { fetchJson("$API_BASE/search/album?q=$encodedQuery&limit=$limit") }
            val playlistsDeferred = async { fetchJson("$API_BASE/search/playlist?q=$encodedQuery&limit=$limit") }
            val artistsDeferred = async { fetchJson("$API_BASE/search/artist?q=$encodedQuery&limit=$limit") }

            val tracksJson = tracksDeferred.await()
            val albumsJson = albumsDeferred.await()
            val playlistsJson = playlistsDeferred.await()
            val artistsJson = artistsDeferred.await()

            val tracks = tracksJson?.optJSONArray("data")?.mapObjects { it.toDeezerTrack() } ?: emptyList()
            val albums = albumsJson?.optJSONArray("data")?.mapObjects { it.toDeezerAlbum() } ?: emptyList()
            val playlists = playlistsJson?.optJSONArray("data")?.mapObjects { it.toDeezerPlaylist() } ?: emptyList()
            val artists = artistsJson?.optJSONArray("data")?.mapObjects { it.toDeezerArtist() } ?: emptyList()

            DeezerSearchResult(
                tracks = ProviderSearchRanker.rankTracks(query, tracks),
                albums = albums,
                playlists = playlists,
                artists = artists
            )
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 10): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
        val json = fetchJson("$API_BASE/search/track?q=$encodedQuery&limit=$limit")
        json?.optJSONArray("data")?.mapObjects { it.toDeezerTrack() } ?: emptyList()
    }

    /** Resolves one exact Deezer track from a pasted link. */
    suspend fun getTrack(trackId: String): Track? = withContext(Dispatchers.IO) {
        val cleanId = trackId.removePrefix("deezer:track:").trim()
        if (cleanId.isBlank()) return@withContext null
        fetchJson("$API_BASE/track/$cleanId")?.toDeezerTrack()
    }

    /**
     * Deezer's own artist radio: the endpoint behind the "Radio" tab of an artist
     * page. It answers with a real station — the artist mixed with tracks from
     * the same neighbourhood — not just the artist's own catalogue, so it is
     * worth starting a radio from a single Deezer track.
     */
    suspend fun getRadio(artistId: String, limit: Int = 25): List<Track> = withContext(Dispatchers.IO) {
        val cleanId = artistId.removePrefix("deezer:artist:").trim()
        if (cleanId.isBlank()) return@withContext emptyList()

        val station = fetchJson("$API_BASE/artist/$cleanId/radio?limit=$limit")
            ?.optJSONArray("data")
            ?.mapObjects { it.toDeezerTrack() }
            ?: emptyList()

        val topTracks = fetchJson("$API_BASE/artist/$cleanId/top?limit=$limit")
            ?.optJSONArray("data")
            ?.mapObjects { it.toDeezerTrack() }
            ?: emptyList()

        (station + topTracks).distinctBy { it.id }
    }

    suspend fun getAlbum(albumId: String): Playlist? = withContext(Dispatchers.IO) {
        val cleanId = albumId.removePrefix("deezer:album:").trim()
        val json = fetchJson("$API_BASE/album/$cleanId") ?: return@withContext null
        val tracksArray = json.optJSONObject("tracks")?.optJSONArray("data")
        val tracks = tracksArray?.mapObjects { it.toDeezerTrack(albumOverride = json) } ?: emptyList()

        val idLong = json.optLong("id")
        val stableId = abs(("deezer:album:$idLong").hashCode().toLong())
        val artistObj = json.optJSONObject("artist")
        val cover = json.optString("cover_xl").ifBlank { json.optString("cover_medium") }

        Playlist(
            id = stableId,
            title = json.optString("title"),
            artworkUrl = cover,
            calculatedArtworkUrl = cover,
            trackCount = json.optInt("nb_tracks", tracks.size),
            user = User(
                id = artistObj?.optLong("id") ?: 0L,
                username = artistObj?.optString("name") ?: "Deezer",
                avatarUrl = artistObj?.optString("picture_medium"),
                urn = artistObj?.optLong("id")?.let { "deezer:artist:$it" }
            ),
            tracks = tracks,
            isAlbum = true,
            releaseDate = json.optString("release_date"),
            permalink = idLong.toString(),
            permalinkUrl = json.optString("link").ifBlank { "https://www.deezer.com/album/$idLong" },
            urn = "deezer:album:$idLong"
        )
    }

    suspend fun getPlaylist(playlistId: String): Playlist? = withContext(Dispatchers.IO) {
        val cleanId = playlistId.removePrefix("deezer:playlist:").trim()
        val json = fetchJson("$API_BASE/playlist/$cleanId") ?: return@withContext null
        val tracksArray = json.optJSONObject("tracks")?.optJSONArray("data")
        val tracks = tracksArray?.mapObjects { it.toDeezerTrack() } ?: emptyList()

        val idLong = json.optLong("id")
        val stableId = abs(("deezer:playlist:$idLong").hashCode().toLong())
        val creatorObj = json.optJSONObject("creator")
        val cover = json.optString("picture_xl").ifBlank { json.optString("picture_medium") }

        Playlist(
            id = stableId,
            title = json.optString("title"),
            artworkUrl = cover,
            calculatedArtworkUrl = cover,
            trackCount = json.optInt("nb_tracks", tracks.size),
            user = User(
                id = creatorObj?.optLong("id") ?: 0L,
                username = creatorObj?.optString("name") ?: "Deezer",
                avatarUrl = null
            ),
            tracks = tracks,
            isAlbum = false,
            description = json.optString("description"),
            permalink = idLong.toString(),
            permalinkUrl = json.optString("link").ifBlank { "https://www.deezer.com/playlist/$idLong" },
            urn = "deezer:playlist:$idLong"
        )
    }

    suspend fun getArtistProfile(artistId: String): ExternalArtistProfile? = withContext(Dispatchers.IO) {
        val cleanId = artistId.removePrefix("deezer:artist:").removePrefix("deezer_artist:").trim()
        if (cleanId.isBlank()) return@withContext null
        coroutineScope {
            val artistDef = async { fetchJson("$API_BASE/artist/$cleanId") }
            val topDef = async { fetchJson("$API_BASE/artist/$cleanId/top?limit=50") }
            val albumsDef = async { fetchJson("$API_BASE/artist/$cleanId/albums?limit=50") }
            val relatedDef = async { fetchJson("$API_BASE/artist/$cleanId/related?limit=20") }

            val artistJson = artistDef.await() ?: return@coroutineScope null
            if (artistJson.has("error")) return@coroutineScope null
            val idLong = artistJson.optLong("id")
            val name = artistJson.optString("name")
            if (idLong == 0L || name.isBlank()) return@coroutineScope null

            val stableId = abs(("deezer:artist:$idLong").hashCode().toLong())
            val picture = artistJson.optString("picture_xl").ifBlank { artistJson.optString("picture_medium") }
            val tracks = topDef.await()?.optJSONArray("data")?.mapObjects { it.toDeezerTrack() }.orEmpty()
            val allReleases = albumsDef.await()?.optJSONArray("data")?.mapObjects { it.toDeezerAlbum() }.orEmpty()
                .distinctBy { it.urn ?: it.permalink ?: it.id.toString() }
            val albums = mutableListOf<Playlist>()
            val singles = mutableListOf<Playlist>()
            val compilations = mutableListOf<Playlist>()
            for (release in allReleases) {
                when (release.setType?.lowercase()) {
                    "single", "ep" -> singles.add(release)
                    "compile", "compilation" -> compilations.add(release)
                    else -> albums.add(release)
                }
            }
            val similar = relatedDef.await()?.optJSONArray("data")?.mapObjects { it.toDeezerArtist() }.orEmpty()
                .distinctBy { it.urn ?: it.id.toString() }

            ExternalArtistProfile(
                user = User(
                    id = stableId,
                    username = name,
                    avatarUrl = picture,
                    followersCount = artistJson.optInt("nb_fan", 0),
                    trackCount = tracks.size,
                    permalink = idLong.toString(),
                    permalinkUrl = artistJson.optString("link").ifBlank { "https://www.deezer.com/artist/$idLong" },
                    urn = "deezer:artist:$idLong",
                ),
                topTracks = tracks,
                albums = albums,
                singles = singles,
                compilations = compilations,
                similarArtists = similar,
            )
        }
    }

    suspend fun getArtist(artistId: String): Playlist? = withContext(Dispatchers.IO) {
        val cleanId = artistId.removePrefix("deezer:artist:").trim()
        val artistJson = fetchJson("$API_BASE/artist/$cleanId") ?: return@withContext null
        val topTracksJson = fetchJson("$API_BASE/artist/$cleanId/top?limit=50")
        var tracks = topTracksJson?.optJSONArray("data")?.mapObjects { it.toDeezerTrack() } ?: emptyList()
        if (tracks.isEmpty()) {
            val albumsJson = fetchJson("$API_BASE/artist/$cleanId/albums?limit=5")
            val albumsData = albumsJson?.optJSONArray("data")
            if (albumsData != null) {
                val fallbackTracks = mutableListOf<Track>()
                for (i in 0 until albumsData.length()) {
                    val albumObj = albumsData.optJSONObject(i) ?: continue
                    val albumId = albumObj.optLong("id")
                    if (albumId == 0L) continue
                    val albumDetails = getAlbum(albumId.toString())
                    val albumTracks = albumDetails?.tracks
                    if (!albumTracks.isNullOrEmpty()) {
                        fallbackTracks.addAll(albumTracks)
                        if (fallbackTracks.size >= 30) break
                    }
                }
                if (fallbackTracks.isNotEmpty()) {
                    tracks = fallbackTracks.distinctBy { it.id }
                }
            }
        }

        val idLong = artistJson.optLong("id")
        val stableId = abs(("deezer:artist:$idLong").hashCode().toLong())
        val picture = artistJson.optString("picture_xl").ifBlank { artistJson.optString("picture_medium") }

        Playlist(
            id = stableId,
            title = artistJson.optString("name"),
            artworkUrl = picture,
            calculatedArtworkUrl = picture,
            trackCount = tracks.size,
            user = User(
                id = idLong,
                username = artistJson.optString("name"),
                avatarUrl = picture,
                permalink = idLong.toString(),
                urn = "deezer:artist:$idLong"
            ),
            tracks = tracks,
            isAlbum = false,
            permalink = idLong.toString(),
            permalinkUrl = artistJson.optString("link").ifBlank { "https://www.deezer.com/artist/$idLong" },
            urn = "deezer:artist:$idLong"
        )
    }

    private fun JSONObject.toDeezerTrack(albumOverride: JSONObject? = null): Track? {
        val idLong = optLong("id")
        if (idLong == 0L) return null
        val title = optString("title").ifBlank { optString("title_short") }
        if (title.isBlank()) return null

        val artistObj = optJSONObject("artist")
        val albumObj = albumOverride ?: optJSONObject("album")
        val artistName = artistObj?.optString("name") ?: "Unknown Artist"
        val artistId = artistObj?.optLong("id") ?: 0L
        val albumTitle = albumObj?.optString("title")
        val albumId = albumObj?.optLong("id")?.toString()
        val cover = albumObj?.optString("cover_xl")
            ?: albumObj?.optString("cover_medium")
            ?: optString("cover_xl")
            ?: optString("cover_medium")
        val durationSec = optLong("duration")
        val isrc = optString("isrc").takeIf { it.isNotBlank() }
        val explicit = optBoolean("explicit_lyrics", false)
        val permalink = "deezer:track:$idLong"

        val stableId = abs(permalink.hashCode().toLong())

        return Track(
            id = stableId,
            title = title,
            artworkUrl = cover,
            durationMs = durationSec * 1000L,
            user = User(
                id = artistId,
                username = artistName,
                avatarUrl = artistObj?.optString("picture_medium"),
                permalink = artistId.toString(),
                urn = "deezer:artist:$artistId"
            ),
            publisherMetadata = TrackPublisherMetadata(
                artist = artistName,
                albumTitle = albumTitle,
                albumId = albumId,
                isrc = isrc,
                explicit = explicit
            ),
            permalink = permalink,
            permalinkUrl = optString("link").ifBlank { "https://www.deezer.com/track/$idLong" },
            source = "deezer",
            streamable = true
        )
    }

    private fun JSONObject.toDeezerAlbum(): Playlist? {
        val idLong = optLong("id")
        if (idLong == 0L) return null
        val title = optString("title")
        if (title.isBlank()) return null
        val cover = optString("cover_xl").ifBlank { optString("cover_medium") }
        val artistObj = optJSONObject("artist")
        val artistName = artistObj?.optString("name") ?: "Unknown Artist"
        val artistId = artistObj?.optLong("id") ?: 0L
        val nbTracks = optInt("nb_tracks")
        val stableId = abs(("deezer:album:$idLong").hashCode().toLong())

        return Playlist(
            id = stableId,
            title = title,
            artworkUrl = cover,
            calculatedArtworkUrl = cover,
            trackCount = nbTracks,
            user = User(
                id = artistId,
                username = artistName,
                avatarUrl = artistObj?.optString("picture_medium"),
                urn = "deezer:artist:$artistId"
            ),
            isAlbum = true,
            setType = optString("record_type").takeIf { it.isNotBlank() },
            releaseDate = optString("release_date").takeIf { it.isNotBlank() },
            permalink = idLong.toString(),
            permalinkUrl = optString("link").ifBlank { "https://www.deezer.com/album/$idLong" },
            urn = "deezer:album:$idLong"
        )
    }

    private fun JSONObject.toDeezerPlaylist(): Playlist? {
        val idLong = optLong("id")
        if (idLong == 0L) return null
        val title = optString("title")
        if (title.isBlank()) return null
        val cover = optString("picture_xl").ifBlank { optString("picture_medium") }
        val creatorObj = optJSONObject("creator")
        val creatorName = creatorObj?.optString("name") ?: "Deezer"
        val creatorId = creatorObj?.optLong("id") ?: 0L
        val nbTracks = optInt("nb_tracks")
        val stableId = abs(("deezer:playlist:$idLong").hashCode().toLong())

        return Playlist(
            id = stableId,
            title = title,
            artworkUrl = cover,
            calculatedArtworkUrl = cover,
            trackCount = nbTracks,
            user = User(
                id = creatorId,
                username = creatorName,
                avatarUrl = null
            ),
            isAlbum = false,
            likesCount = optInt("fans", 0),
            permalink = idLong.toString(),
            permalinkUrl = optString("link").ifBlank { "https://www.deezer.com/playlist/$idLong" },
            urn = "deezer:playlist:$idLong"
        )
    }

    private fun JSONObject.toDeezerArtist(): User? {
        val idLong = optLong("id")
        if (idLong == 0L) return null
        val name = optString("name")
        if (name.isBlank()) return null
        val picture = optString("picture_xl").ifBlank { optString("picture_medium") }
        val stableId = abs(("deezer:artist:$idLong").hashCode().toLong())

        return User(
            id = stableId,
            username = name,
            avatarUrl = picture,
            followersCount = optInt("nb_fan", 0),
            trackCount = optInt("nb_album", 0),
            permalink = idLong.toString(),
            urn = "deezer:artist:$idLong"
        )
    }

    private fun fetchJson(url: String): JSONObject? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro)")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                JSONObject(body)
            }
        }.getOrNull()
    }

    private inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T?): List<T> {
        val list = mutableListOf<T>()
        for (i in 0 until length()) {
            optJSONObject(i)?.let { obj ->
                transform(obj)?.let { list.add(it) }
            }
        }
        return list
    }
}
