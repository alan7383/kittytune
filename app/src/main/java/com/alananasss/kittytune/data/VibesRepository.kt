package com.alananasss.kittytune.data

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.Vibe
import com.alananasss.kittytune.domain.vibeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The genres and moods SoundCloud sorts the account's likes into, the largest first. */
object VibesRepository {
    private const val REFRESH_MS = 15_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _vibes = MutableStateFlow<List<Vibe>>(emptyList())
    val vibes: StateFlow<List<Vibe>> = _vibes.asStateFlow()

    /** When SoundCloud last answered; zero while all there is comes from [vibesFromTags]. */
    @Volatile private var loadedAt = 0L
    private var loading: Job? = null

    /** Changes with the account, so that an answer for the previous one is not shown to the next. */
    @Volatile private var session = 0

    fun clear() {
        session++
        loading?.cancel()
        loading = null
        loadedAt = 0L
        _vibes.value = emptyList()
    }

    fun loadVibes(likes: List<Track>) {
        val tokens = TokenManager(KittyTuneApp.instance)
        if (tokens.isGuestMode() || tokens.getAccessToken().isNullOrEmpty()) return clear()
        if (_vibes.value.isNotEmpty() && System.currentTimeMillis() - loadedAt < REFRESH_MS) return
        if (loading?.isActive == true) return
        val asked = session
        // Copied here: the page goes on adding to its list while this runs.
        val songs = likes.toList()
        loading = scope.launch {
            val sorted = try {
                RetrofitClient.create(KittyTuneApp.instance).getMyLikesCollectionsGraphQL().data?.myLikesCollections?.collections.orEmpty().mapNotNull { collection ->
                    val id = collection.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val ids = collection.tracks.orEmpty().mapNotNullTo(HashSet()) { it.urn?.substringAfterLast(':')?.toLongOrNull() }
                    if (ids.isEmpty()) null else Vibe(id, collection.displayName ?: id, ids)
                }.distinctBy { it.id }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            // Kept rather than replaced by a guess when a refresh fails.
            val result = sorted.ifEmpty { if (loadedAt == 0L) vibesFromTags(songs) else _vibes.value }
            if (asked != session) return@launch
            _vibes.value = result
            if (sorted.isNotEmpty()) loadedAt = System.currentTimeMillis()
        }
    }
}

private val TAGS = listOf(
    "Hip-Hop" to listOf("hip hop", "hip-hop", "hiphop", "rap", "trap", "drill", "boom bap"),
    "Electronic" to listOf("electronic", "edm", "house", "techno", "electro", "trance", "dubstep", "drum & bass", "dnb", "bass"),
    "Pop" to listOf("pop", "synthpop", "electropop", "k-pop", "j-pop"),
    "R&B" to listOf("r&b", "rnb", "soul", "neo-soul", "funk"),
    "Rock" to listOf("rock", "metal", "punk", "grunge"),
    "Chill" to listOf("chill", "chillout", "ambient", "lo-fi", "lofi", "downtempo", "acoustic"),
    "Dancy" to listOf("dance", "club", "disco", "afrobeats", "reggaeton", "dancehall"),
    "Euphoric" to listOf("future bass", "hyperpop", "melodic", "euphoric", "progressive"),
    "Happy" to listOf("happy", "sunshine", "funky", "feel good", "upbeat", "summer"),
    "Majestic" to listOf("cinematic", "orchestral", "soundtrack", "epic", "classical", "piano"),
).map { (name, words) -> name to Regex(words.joinToString("|", "(?<![a-z])(?:", ")(?![a-z])") { Regex.escape(it) }) }

/** A rough version from the genre and tags of the songs, for when SoundCloud has not sorted them. */
internal fun vibesFromTags(likes: List<Track>): List<Vibe> = TAGS.mapNotNull { (name, words) ->
    val ids = likes.filter { words.containsMatchIn("${it.genre.orEmpty()} ${it.tagList.orEmpty()}".lowercase()) }.mapTo(HashSet()) { it.id }
    if (ids.isEmpty()) null else Vibe(vibeKey(name), name, ids)
}.sortedByDescending { it.trackIds.size }
