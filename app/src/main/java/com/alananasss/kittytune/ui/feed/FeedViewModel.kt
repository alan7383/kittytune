package com.alananasss.kittytune.ui.feed

import com.alananasss.kittytune.data.followed
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.mix.MixRanking
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.data.wave.DiscoverFeed
import com.alananasss.kittytune.data.wave.soundCloudFeedCursor
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One post of the vertical feed: a track, who shared it and why it is here. */
data class FeedPost(
    val track: Track,
    val author: User?,
    val caption: String? = null,
    val isRepost: Boolean = false,
)

/**
 * The SoundCloud-style feed. Discover is the app's own endless smart feed — fresh
 * finds picked from likes, history and subscriptions through [DiscoverFeed] (which learns
 * from skips and never runs dry: taste mixer → paginated charts → related frontier);
 * Following is the chronological stream of uploads and captioned reposts from the artists
 * the user follows.
 */
class FeedViewModel(application: Application) : AndroidViewModel(application) {

    private val api = RetrofitClient.create(application)
    private val tokenManager = TokenManager(application)
    private var discoverSource = DiscoverFeed()
    private var discoverJob: Job? = null
    private var followingJob: Job? = null
    private val prefs = PlayerPreferences(application)

    val isLoggedIn: Boolean
        get() = !tokenManager.isGuestMode() && !tokenManager.getAccessToken().isNullOrEmpty()

    enum class FeedTab { DISCOVER, FOLLOWING }

    val discover = mutableStateListOf<FeedPost>()
    val following = mutableStateListOf<FeedPost>()

    /**
     * "Official artists only": the feed keeps just the tracks the Official mix station means by
     * that — a verified or Pro account, or a release carrying an ISRC. Lives in the view model so
     * paging stops wasting batches on rows the filter would hide, and re-reads the preference on
     * [applyOfficialOnly] so changing it in settings applies the moment the user comes back.
     */
    var officialOnly by mutableStateOf(prefs.getFeedOfficialOnlyEnabled())
        private set

    /** Renamed away from `setOfficialOnly` so it does not clash with the property's JVM setter. */
    fun applyOfficialOnly(enabled: Boolean) {
        if (enabled == officialOnly) return
        officialOnly = enabled
        prefs.setFeedOfficialOnlyEnabled(enabled)
        // Rebuild the stream the filter applies to, so nothing hidden stays visible. The
        // source starts from scratch too: its taste tier is re-primed and the chart walk
        // restarts, so tracks the old setting filtered out can finally surface.
        discoverJob?.cancel()
        discoverLoading = false
        discoverSource = DiscoverFeed()
        discover.clear()
        discoverExhausted = false
        seenDiscoverIds.clear()
        loadDiscoverMore()
        if (isLoggedIn && followingJob != null) loadFollowingPage(reset = true)
    }

    /** Whether a track survives the "official artists only" feed filter. */
    private fun Track.isOfficialForFeed(): Boolean = !officialOnly || MixRanking.isOfficialArtist(this)

    /** When the official filter hides whole batches, keep pulling up to this many before waiting for a scroll. */
    private companion object {
        const val MAX_FILTERED_BATCHES = 5
        const val MAX_FILTERED_PAGES = 3
    }

    var discoverLoading by mutableStateOf(false)
        private set
    var followingLoading by mutableStateOf(false)
        private set
    var followingError by mutableStateOf(false)
        private set

    private var discoverExhausted = false
    private var followingNextHref: String? = null
    private val followingCursors = mutableSetOf<String>()
    private val seenFollowing = mutableSetOf<Triple<Long, Long?, String>>()
    private val seenDiscoverIds = mutableSetOf<Long>()

    /** Per-author follow state; absent = not checked yet. */
    var followState by mutableStateOf<Map<Long, Boolean>>(emptyMap())
        private set
    private val followChangesInFlight = mutableSetOf<Long>()
    private val followChecksInFlight = mutableSetOf<Long>()

    init {
        loadDiscoverMore()
    }

    /**
     * A fresh page of the smart feed: fresh finds only, nothing the user already saw.
     * An empty batch is no longer the end — [DiscoverFeed] only reports [DiscoverFeed.exhausted]
     * when every source tier is drained for good; otherwise the next scroll simply retries.
     * With the official filter on, a batch can surface nothing visible, so up to
     * [MAX_FILTERED_BATCHES] are pulled before the page gives up until the next scroll.
     */
    fun loadDiscoverMore() {
        if (discoverLoading || discoverExhausted) return
        discoverLoading = true
        val source = discoverSource
        discoverJob = viewModelScope.launch {
            try {
                repeat(MAX_FILTERED_BATCHES) {
                    if (discoverExhausted) return@launch
                    val fresh = source.nextBatch(exclude = seenDiscoverIds.toSet())
                    if (fresh.isEmpty()) {
                        // Transient "nothing right now" waits for the next scroll; only the
                        // source's own verdict ends the feed for good.
                        if (source.exhausted) {
                            discoverExhausted = true
                            return@launch
                        }
                        return@repeat
                    }
                    fresh.forEach { seenDiscoverIds += it.id }
                    val posts = fresh.filter { it.isOfficialForFeed() }
                        .map { FeedPost(track = it, author = it.user) }
                    discover.addAll(posts)
                    if (posts.isNotEmpty()) return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                if (source === discoverSource) discoverLoading = false
            }
        }
    }

    private fun loadFollowingPage(reset: Boolean) {
        if (followingLoading && !reset) return
        followingJob?.cancel()
        followingLoading = true
        followingError = false
        followingJob = viewModelScope.launch {
            var cancelled = false
            try {
                if (reset) {
                    following.clear()
                    followingCursors.clear()
                    seenFollowing.clear()
                    followingNextHref = null
                }
                // With the official filter on, a page can surface nothing visible; pull the next
                // one right away, but only while the server has more and nothing is showing yet.
                repeat(MAX_FILTERED_PAGES) {
                    val response = if (followingNextHref == null) {
                        api.getActivities(limit = 40)
                    } else {
                        api.getActivitiesNextPage(followingNextHref!!)
                    }
                    followingNextHref = response.next_href?.let(::soundCloudFeedCursor)
                        ?.takeIf { followingCursors.add(it) }
                    val posts = response.collection.mapNotNull { item ->
                        val track = item.track ?: return@mapNotNull null
                        if (!track.isOfficialForFeed() || !seenFollowing.add(Triple(track.id, item.user?.id, item.createdAt))) {
                            return@mapNotNull null
                        }
                        FeedPost(
                            track = track,
                            author = item.user ?: track.user,
                            caption = item.caption?.takeIf { it.isNotBlank() },
                            isRepost = item.type == "track-repost",
                        )
                    }
                    following.addAll(posts)
                    if (posts.isNotEmpty() || followingNextHref == null || !officialOnly) return@launch
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                followingError = true
            } finally {
                if (!cancelled) followingLoading = false
            }
        }
    }

    /** The Following tab hits the network only when the user actually opens it. */
    fun ensureFollowingLoaded() {
        if (!isLoggedIn) return
        if (following.isEmpty() && !followingLoading) loadFollowingPage(reset = true)
    }

    fun loadMoreFollowing() {
        if (!isLoggedIn) return
        if (followingNextHref != null && !followingLoading) loadFollowingPage(reset = false)
    }

    fun resetFollowing() {
        if (!isLoggedIn) return
        loadFollowingPage(reset = true)
    }

    private var mobileFollowedIds: Set<Long>? = null
    private var mobileFollowingsLoading = false

    /** Follow state is checked lazily, one call per author, only for cards actually shown. */
    fun checkFollowState(userId: Long) {
        if (!isLoggedIn || userId <= 0L) return
        if (followState.containsKey(userId) || userId in followChecksInFlight) return
        mobileFollowedIds?.let { followed ->
            followState = followState + (userId to (userId in followed))
            return
        }
        followChecksInFlight += userId
        viewModelScope.launch {
            val isFollowing = try {
                if (mobileFollowedIds == null && !mobileFollowingsLoading) {
                    mobileFollowingsLoading = true
                    val fetched = runCatching {
                        api.getMyFollowingUrnsMobile().collection
                            .mapNotNull { parseSoundCloudUrnId(it.targetUrn).takeIf { uid -> uid > 0L } }
                            .toSet()
                    }.getOrNull()
                    mobileFollowingsLoading = false
                    if (fetched != null) {
                        mobileFollowedIds = fetched
                        followState = followState + (userId to (userId in fetched))
                        return@launch
                    }
                }
                val response = api.checkFollowState(userId)
                when {
                    response.isSuccessful -> true
                    response.code() == 404 -> false
                    else -> return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                return@launch
            } finally {
                followChecksInFlight -= userId
            }
            followState = followState + (userId to isFollowing)
        }
    }

    /** Optimistic toggle; rolls back if the server rejects it. */
    fun toggleFollow(userId: Long, name: String? = null) {
        val isFollowing = followState[userId] ?: return
        if (!followChangesInFlight.add(userId)) return
        followState = followState + (userId to !isFollowing)
        mobileFollowedIds = mobileFollowedIds?.let { if (isFollowing) it - userId else it + userId }
        viewModelScope.launch {
            val ok = try {
                if (isFollowing) api.unfollowUser(userId).isSuccessful else api.followUser(userId).followed(name)
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            followChangesInFlight -= userId
            if (!ok) {
                followState = followState + (userId to isFollowing)
                mobileFollowedIds = mobileFollowedIds?.let { if (isFollowing) it + userId else it - userId }
            } else {
                com.alananasss.kittytune.data.DownloadManager.refreshFollowings()
            }
        }
    }
}
