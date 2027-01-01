package com.alananasss.kittytune.ui.widget

import android.content.Context
import androidx.core.content.edit
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.SocialProofRepository
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.sections.HomeSdui
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.home.HomeSection
import com.alananasss.kittytune.utils.AppUtils
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Fetches, prioritizes, caches, and cycles community discovery tracks for [CommunityWidget].
 *
 * Mirrors SoundCloud's 3 community sources and weights (`home-hot-for-you` x1,
 * `home-liked-by-your-crew` x5, `home-trending-by-genre` x3) while querying the live GraphQL
 * `HomeSduiQuery` endpoint (since SoundCloud's legacy `/home/query` single-section resolver now
 * returns a placeholder track).
 */
object CommunityWidgetRepo {

    enum class Source(
        val urnFragment: String,
        val maxTracks: Int,
        val pillRes: Int,
        val contextRes: Int,
    ) {
        HOT_FOR_YOU(
            urnFragment = "home-hot-for-you",
            maxTracks = 1,
            pillRes = R.string.widget_community_section_subtitle_hot_for_you,
            contextRes = R.string.widget_community_context_hot_for_you,
        ),
        LIKED_BY_CREW(
            urnFragment = "home-liked-by-your-crew",
            maxTracks = 5,
            pillRes = R.string.widget_community_section_subtitle_liked_by_crew,
            contextRes = R.string.widget_community_context_liked_by_crew,
        ),
        TRENDING_BY_GENRE(
            urnFragment = "home-trending-by-genre",
            maxTracks = 3,
            pillRes = R.string.widget_community_section_subtitle_trending,
            contextRes = R.string.widget_community_context_trending,
        );

        companion object {
            fun fromSectionUrn(urn: String?): Source? {
                val id = urn ?: return null
                return entries.firstOrNull { id.contains(it.urnFragment, ignoreCase = true) }
            }
        }
    }

    data class CommunityWidgetTrack(
        val trackId: Long,
        val title: String,
        val artistName: String,
        val artworkUrl: String?,
        val contextText: String,
        val source: Source,
        val sectionSubtitle: String,
        val durationMs: Long = 0L,
        val permalinkUrl: String? = null,
        val artistId: Long = 0L,
        val artistAvatarUrl: String? = null,
    ) {
        fun toDomainTrack(): Track = Track(
            id = trackId,
            title = title,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            user = User(
                id = artistId,
                username = artistName,
                avatarUrl = artistAvatarUrl,
            ),
            permalinkUrl = permalinkUrl,
            source = "soundcloud",
        )
    }

    sealed class State {
        data object NotLoggedIn : State()
        data object Empty : State()
        data class Content(
            val track: CommunityWidgetTrack,
            val currentIndex: Int,
            val totalTracks: Int,
        ) : State()
    }

    private const val PREF_NAME = "community_widget_cache"
    private const val KEY_TRACKS_JSON = "cached_tracks"
    private const val KEY_LAST_FETCH_MS = "last_fetch_timestamp"
    private const val KEY_CURRENT_INDEX = "current_display_index"
    private const val KEY_USER_TOKEN_SIG = "user_sig"
    internal const val STALENESS_THRESHOLD_MS = 6L * 60 * 60 * 1000L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun loadCachedTracks(context: Context): List<CommunityWidgetTrack> {
        val raw = prefs(context).getString(KEY_TRACKS_JSON, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<CommunityWidgetTrack>>() {}.type
            AppUtils.gson.fromJson<List<CommunityWidgetTrack>>(raw, type).orEmpty()
        }.getOrDefault(emptyList())
    }

    internal fun saveCachedTracks(context: Context, tracks: List<CommunityWidgetTrack>, fetchedAtMs: Long = System.currentTimeMillis()) {
        val p = prefs(context)
        val currentIdx = p.getInt(KEY_CURRENT_INDEX, 0)
        val clampedIdx = if (tracks.isEmpty()) 0 else currentIdx.coerceIn(0, tracks.lastIndex)
        p.edit {
            putString(KEY_TRACKS_JSON, AppUtils.gson.toJson(tracks))
            putLong(KEY_LAST_FETCH_MS, fetchedAtMs)
            putInt(KEY_CURRENT_INDEX, clampedIdx)
        }
    }

    fun isStale(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = prefs(context).getLong(KEY_LAST_FETCH_MS, 0L)
        return last <= 0L || (nowMs - last) > STALENESS_THRESHOLD_MS
    }

    fun clear(context: Context) {
        prefs(context).edit { clear() }
    }

    fun getState(context: Context): State {
        val tokenManager = TokenManager(context)
        if (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrBlank()) {
            return State.NotLoggedIn
        }
        val tracks = loadCachedTracks(context)
        if (tracks.isEmpty()) return State.Empty
        val index = prefs(context).getInt(KEY_CURRENT_INDEX, 0).coerceIn(0, tracks.lastIndex)
        return State.Content(
            track = tracks[index],
            currentIndex = index + 1,
            totalTracks = tracks.size,
        )
    }

    /**
     * Picks a different cached community track (mirroring SoundCloud's random non-repeating index
     * picker) and persists the new index.
     */
    fun cycleNextTrack(context: Context, random: Random = Random.Default): Int {
        val tracks = loadCachedTracks(context)
        if (tracks.size <= 1) return 0
        val p = prefs(context)
        val current = p.getInt(KEY_CURRENT_INDEX, 0).coerceIn(0, tracks.lastIndex)
        val candidates = (0 until tracks.size).filter { it != current }
        val next = candidates.random(random)
        p.edit { putInt(KEY_CURRENT_INDEX, next) }
        return next
    }

    suspend fun refreshIfNeeded(context: Context, force: Boolean = false): State = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val tokenManager = TokenManager(appContext)
        if (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrBlank()) {
            return@withContext State.NotLoggedIn
        }

        val currentSig = tokenManager.getAccessToken()?.takeLast(12).orEmpty()
        val p = prefs(appContext)
        val savedSig = p.getString(KEY_USER_TOKEN_SIG, null)
        val accountChanged = savedSig != null && savedSig != currentSig
        if (accountChanged) {
            p.edit { remove(KEY_TRACKS_JSON); remove(KEY_LAST_FETCH_MS); putInt(KEY_CURRENT_INDEX, 0) }
        }

        val cached = loadCachedTracks(appContext)
        if (!force && !accountChanged && cached.isNotEmpty() && !isStale(appContext)) {
            return@withContext getState(appContext)
        }

        val sections = runCatching { HomeSdui.fetch() }.getOrNull()
        if (sections != null) {
            val extracted = extractTracks(
                sections = sections,
                pillText = { appContext.getString(it.pillRes) },
                defaultContextText = { appContext.getString(it.contextRes) },
                friendLikedLabel = { username ->
                    appContext.getString(R.string.widget_community_liked_by_friend, username)
                },
                friendLookup = { trackId ->
                    SocialProofRepository.getLikersForTrack(trackId)?.firstOrNull()?.username
                },
            )
            if (extracted.isNotEmpty()) {
                p.edit { putString(KEY_USER_TOKEN_SIG, currentSig) }
                saveCachedTracks(appContext, extracted)
                // Ask SocialProofRepository to warm friend names for next render without blocking.
                runCatching {
                    SocialProofRepository.requestSocialProof(
                        extracted.filter { it.source == Source.LIKED_BY_CREW }.map { it.trackId },
                    )
                }
            }
        }
        getState(appContext)
    }

    /**
     * Pure extraction/deduplication helper used by [refreshIfNeeded] and unit tests.
     */
    internal fun extractTracks(
        sections: List<HomeSection>,
        pillText: (Source) -> String,
        defaultContextText: (Source) -> String,
        friendLikedLabel: (String) -> String,
        friendLookup: (Long) -> String? = { null },
    ): List<CommunityWidgetTrack> {
        val seenTrackIds = HashSet<Long>()
        val result = ArrayList<CommunityWidgetTrack>()

        for (source in Source.entries) {
            val section = sections.firstOrNull { Source.fromSectionUrn(it.urn) == source } ?: continue
            val subtitle = pillText(source)
            var taken = 0
            section.content.forEachIndexed { index, item ->
                if (taken >= source.maxTracks) return@forEachIndexed
                val track = item as? Track ?: return@forEachIndexed
                if (track.id <= 0L || !seenTrackIds.add(track.id)) return@forEachIndexed

                val noteText = section.notes?.getOrNull(index)?.text?.takeIf { it.isNotBlank() }
                val friendName = if (source == Source.LIKED_BY_CREW) {
                    friendLookup(track.id)?.takeIf { it.isNotBlank() }
                } else null

                val contextText = when {
                    friendName != null -> friendLikedLabel(friendName)
                    noteText != null -> noteText
                    else -> defaultContextText(source)
                }

                result += CommunityWidgetTrack(
                    trackId = track.id,
                    title = track.title?.takeIf { it.isNotBlank() } ?: "SoundCloud",
                    artistName = track.displayArtist.ifBlank { track.user?.username ?: "SoundCloud" },
                    artworkUrl = track.artworkUrl,
                    contextText = contextText,
                    source = source,
                    sectionSubtitle = subtitle,
                    durationMs = track.actualDurationMs,
                    permalinkUrl = track.permalinkUrl,
                    artistId = track.user?.id ?: 0L,
                    artistAvatarUrl = track.user?.avatarUrl,
                )
                taken++
            }
        }
        return result
    }
}
