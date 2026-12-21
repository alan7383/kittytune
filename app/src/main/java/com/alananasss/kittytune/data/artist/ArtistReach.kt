package com.alananasss.kittytune.data.artist

import com.alananasss.kittytune.data.LyricsMatcher
import com.alananasss.kittytune.data.spotify.SpotifyArtist
import com.alananasss.kittytune.data.spotify.SpotifyRepository
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * An artist's reach: how many people listen to them monthly, follow them, and what they look like, from
 * Spotify's public pages (ported from desktop, PR #77) — the one number every artist page is judged by.
 */
object ArtistReach {

    data class Profile(
        val spotifyId: String,
        val name: String,
        val monthlyListeners: Long?,
        val followers: Long?,
        val avatarUrl: String?,
        val headerImageUrl: String?,
        val biography: String?,
        val isVerified: Boolean,
        val details: SpotifyArtist,
    )

    private const val CACHE_SIZE = 256
    private const val MAX_PARALLEL = 4

    /** Recent lookups, most recent last; nobody's monthly listeners move fast enough to matter. */
    private val cache = object : LinkedHashMap<String, Profile?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Profile?>) = size > CACHE_SIZE
    }

    /** Four searches at a time is plenty; the calls are cheap and the result cached either way. */
    private val gate = Semaphore(MAX_PARALLEL)

    suspend fun profileOf(name: String?): Profile? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val key = LyricsMatcher.normalize(trimmed).replace(" ", "")
        if (key.isEmpty()) return null
        synchronized(cache) { cache[key] }?.let { return it }
        val profile = withContext(Dispatchers.IO) { gate.withPermit { fetchProfile(trimmed) } }
        synchronized(cache) { cache[key] = profile }
        return profile
    }

    /** The artist's streaming header image, or a duo member's when they share the page. */
    suspend fun bannerOf(name: String?): String? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        profileOf(trimmed)?.headerImageUrl?.let { return it }
        val members = com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(trimmed.replace('/', '&')).filter { it.isNotBlank() }
        for (member in members) {
            profileOf(member)?.headerImageUrl?.let { return it }
        }
        return null
    }

    /**
     * The profile for the SoundCloud account [user], only when it is that account's artist and not a homonym's. A
     * name alone is not enough: "ginius", an unverified account of Russian rap uploads, showed the banner, portrait,
     * biography and listeners of the British singer of that name. The account must be verified on SoundCloud, or one
     * of its [trackTitles] must be among the streaming artist's songs and releases. [trusted] is for a page that
     * already is the streaming artist's.
     */
    suspend fun profileFor(user: User, trackTitles: Collection<String>, trusted: Boolean): Profile? {
        val profile = profileOf(user.username) ?: return null
        return profile.takeIf { trusted || belongsTo(it, user, trackTitles) }
    }

    /** [bannerOf] for the SoundCloud account [user], each profile it could come from checked as in [profileFor]. */
    suspend fun bannerFor(user: User, trackTitles: Collection<String>, trusted: Boolean): String? {
        val name = user.username?.trim().orEmpty()
        if (name.isEmpty()) return null
        profileFor(user, trackTitles, trusted)?.headerImageUrl?.let { return it }
        val members = com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(name.replace('/', '&')).filter { it.isNotBlank() }
        if (members.size < 2) return null
        return members.firstNotNullOfOrNull { member ->
            profileOf(member)?.takeIf { trusted || sharesCatalog(it, trackTitles) }?.headerImageUrl
        }
    }

    /**
     * Whether a profile found by name can stand for [user] where there are no tracks to compare, as in a search
     * result: not for an account that never chose its address ("user-782294461"), which no artist keeps.
     */
    fun plausibleFor(user: User): Boolean = user.verified || !isDefaultPermalink(user.permalink)

    internal fun belongsTo(profile: Profile, user: User, trackTitles: Collection<String>): Boolean =
        user.verified || sharesCatalog(profile, trackTitles)

    private fun sharesCatalog(profile: Profile, trackTitles: Collection<String>): Boolean {
        val details = profile.details
        val catalog = (details.topTracks.map { it.name } +
            (details.popularReleases + details.albums + details.singles + details.compilations).map { it.name })
            .map(::keyOf)
            .filter { it.length >= MIN_TITLE_KEY }
            .toSet()
        if (catalog.isEmpty()) return false
        return trackTitles.any { raw ->
            // An upload is often titled "Artist - Song (Remix)": the song is the part after the last dash.
            val keys = listOf(raw, raw.substringAfterLast(" - ")).map(::keyOf).filter { it.length >= MIN_TITLE_KEY }
            keys.any { key -> key in catalog || catalog.any { it.length >= MIN_CONTAINED_KEY && key.contains(it) } }
        }
    }

    private fun keyOf(name: String): String = LyricsMatcher.normalize(name).replace(" ", "")

    private fun isDefaultPermalink(permalink: String?): Boolean =
        permalink != null && DEFAULT_PERMALINK.matches(permalink)

    private val DEFAULT_PERMALINK = Regex("user-?\\d+")
    private const val MIN_TITLE_KEY = 2
    private const val MIN_CONTAINED_KEY = 5

    private suspend fun fetchProfile(name: String): Profile? {
        val found = runCatching { SpotifyRepository.search(name, limit = 8).artists }.getOrDefault(emptyList())
        val keyOf = { candidate: SpotifyArtist -> LyricsMatcher.normalize(candidate.name).replace(" ", "") }
        val wanted = LyricsMatcher.normalize(name).replace(" ", "")
        val match = found.filter { keyOf(it) == wanted }.maxByOrNull { if (it.verified) 1 else 0 }
            ?: return null
        val details = runCatching { SpotifyRepository.getArtist(match.id) }.getOrNull() ?: match
        return Profile(
            spotifyId = details.id,
            name = details.name,
            monthlyListeners = details.monthlyListeners?.takeIf { it > 0 },
            followers = details.followers?.takeIf { it > 0 },
            avatarUrl = details.avatarUrl,
            headerImageUrl = details.headerImageUrl,
            biography = details.biography,
            isVerified = details.verified,
            details = details,
        )
    }
}
