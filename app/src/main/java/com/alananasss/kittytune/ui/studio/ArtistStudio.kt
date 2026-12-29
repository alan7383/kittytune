package com.alananasss.kittytune.ui.studio

import com.alananasss.kittytune.data.followed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.studio.Amplify
import com.alananasss.kittytune.data.studio.AmplifyCredits
import com.alananasss.kittytune.data.studio.ArtistStudioSource
import com.alananasss.kittytune.data.studio.Insights
import com.alananasss.kittytune.data.studio.StudioAccess
import com.alananasss.kittytune.data.studio.StudioFan
import com.alananasss.kittytune.data.studio.StudioHome
import com.alananasss.kittytune.data.studio.StudioMetric
import com.alananasss.kittytune.data.studio.StudioTrack
import com.alananasss.kittytune.data.studio.StudioWindow
import com.alananasss.kittytune.data.studio.UploadQuota
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the Studio's buttons lead; each app has its own pages for them. */
class StudioLinks(
    val back: (() -> Unit)?,
    val tracks: (StudioAccess?) -> Unit,
    val insights: (StudioMetric, StudioWindow, trackId: Long, title: String) -> Unit,
    val track: (Long) -> Unit,
    val edit: (Long) -> Unit,
    val share: (Long) -> Unit,
    val user: (Long) -> Unit,
    val message: (Long) -> Unit,
    val messages: () -> Unit,
    val upload: () -> Unit,
    val newPlaylist: () -> Unit,
    val web: (String) -> Unit,
    val play: (Long) -> Unit,
    val playAll: (List<Long>, shuffled: Boolean) -> Unit,
)

internal const val DISTRIBUTION_URL = "https://artists.soundcloud.com/releases"
internal const val EARNINGS_URL = "https://artists.soundcloud.com/earnings"
internal const val WEB_INSIGHTS_URL = "https://soundcloud.com/n/you/insights"

enum class StudioSort { RECENT, OLDEST, TITLE, PLAYS, LIKES, COMMENTS }

/** What can be done to several tracks in one go. */
sealed interface TrackChange {
    data object Delete : TrackChange
    data class Access(val access: StudioAccess) : TrackChange
    data class Details(val edit: BatchEdit) : TrackChange
}

/** How far a change to several tracks is. */
data class ChangeProgress(val done: Int, val total: Int)

/**
 * What the Studio's pages show. [failed] is said when something the artist asked for was refused. [apply] does one
 * change on SoundCloud and says whether it was accepted, and [changed] is told how many were and how many were not.
 */
class ArtistStudio(
    private val scope: CoroutineScope,
    private val api: SoundCloudApi,
    private val userId: Long,
    private val apply: suspend (StudioTrack, TrackChange) -> Boolean = { _, _ -> false },
    private val changed: (TrackChange, done: Int, refused: Int) -> Unit = { _, _, _ -> },
    private val failed: () -> Unit,
) {
    private val source = ArtistStudioSource(api)

    /** The tracks picked in the list, or null while none is being picked. */
    var selection by mutableStateOf<Set<Long>?>(null)
        private set
    var changing by mutableStateOf<ChangeProgress?>(null)
        private set

    /** Deleted from here. SoundCloud's own list can name them for a while longer. */
    private val gone = mutableSetOf<Long>()

    fun select(ids: Collection<Long> = emptyList()) {
        if (changing == null) selection = selection.orEmpty() + ids
    }

    fun toggle(id: Long) {
        if (changing == null) selection = selection.orEmpty().let { if (id in it) it - id else it + id }
    }

    fun stopSelecting() {
        if (changing == null) selection = null
    }

    /** One track after the other. Those SoundCloud refuses stay picked, to try again. */
    fun change(targets: List<StudioTrack>, change: TrackChange) {
        if (changing != null || targets.isEmpty()) return
        changing = ChangeProgress(0, targets.size)
        scope.launch {
            val refused = mutableSetOf<Long>()
            try {
                targets.forEachIndexed { index, track ->
                    if (!apply(track, change)) {
                        refused += track.id
                    } else when (change) {
                        TrackChange.Delete -> {
                            gone += track.id
                            tracks = tracks.filter { it.id != track.id }
                            show(home?.copy(tracks = home?.tracks?.filter { it.id != track.id }))
                        }
                        is TrackChange.Access -> replace(track.id) { it.copy(access = change.access) }
                        is TrackChange.Details -> replace(track.id) { it.copy(title = change.edit.titleOf(it.title)) }
                    }
                    changing = ChangeProgress(index + 1, targets.size)
                }
            } finally {
                changing = null
                if (selection != null) selection = refused.takeIf { it.isNotEmpty() }
            }
            changed(change, targets.size - refused.size, refused.size)
            // The next newest take the place of those that left, and the minutes they used are given back.
            if (change == TrackChange.Delete && refused.size < targets.size) {
                loadHome()
                loadAllowance()
            }
            // For the new covers.
            if (change is TrackChange.Details && change.edit.artwork != null) loadTracks()
        }
    }

    private fun show(shown: StudioHome?) {
        home = shown
        lastHome = shown
    }

    private fun replace(id: Long, with: (StudioTrack) -> StudioTrack) {
        tracks = tracks.map { if (it.id == id) with(it) else it }
        home?.let { shown -> show(shown.copy(tracks = shown.tracks?.map { if (it.id == id) with(it) else it })) }
    }

    var home by mutableStateOf(lastHome?.takeIf { it.userId == userId })
        private set
    var homeLoading by mutableStateOf(false)
        private set

    var tracks by mutableStateOf<List<StudioTrack>>(emptyList())
        private set
    var tracksLoading by mutableStateOf(false)
        private set
    var tracksFailed by mutableStateOf(false)
        private set

    var insights by mutableStateOf<Insights?>(null)
        private set
    var insightsLoading by mutableStateOf(false)
        private set
    private var insightsJob: Job? = null
    private var insightsOf = 0L

    var credits by mutableStateOf<AmplifyCredits?>(null)
        private set
    var quota by mutableStateOf<UploadQuota?>(null)
        private set
    var amplifying by mutableStateOf(false)
        private set

    /** Follows changed here, over what SoundCloud said when the page was loaded. */
    private val follows = mutableStateMapOf<Long, Boolean>()
    private val following = mutableSetOf<Long>()

    /** Null until SoundCloud has said it. */
    var showsFans by mutableStateOf<Boolean?>(null)
        private set
    private var changingFans = false

    fun showFans(show: Boolean) {
        val before = showsFans
        if (changingFans || before == null) return
        changingFans = true
        showsFans = show
        scope.launch {
            try {
                val now = source.showFans(show)
                showsFans = now ?: before
                if (now == null) failed()
            } finally {
                changingFans = false
            }
        }
    }

    fun loadHome() {
        if (homeLoading) return
        homeLoading = true
        if (!changingFans) scope.launch { source.showsFans(userId)?.let { if (!changingFans) showsFans = it } }
        scope.launch {
            try {
                source.home()?.let { now -> show(now.copy(tracks = now.tracks?.filter { it.id !in gone })) }
            } finally {
                homeLoading = false
            }
        }
    }

    /** Every page of them: the list is sorted and searched here, which half a list would get wrong. */
    fun loadTracks() {
        if (tracksLoading) return
        tracksLoading = true
        tracksFailed = false
        // Coming back to the list keeps it whole while it is read again; the first time, pages show as they come.
        val first = tracks.isEmpty()
        scope.launch {
            try {
                var cursor: String? = null
                var all = emptyList<StudioTrack>()
                for (page in 1..MAX_PAGES) {
                    val next = source.tracks(cursor)
                    if (next == null) {
                        tracksFailed = true
                        break
                    }
                    val before = all.size
                    all = (all + next.tracks).distinctBy { it.id }.filter { it.id !in gone }
                    if (first) tracks = all
                    // A page with nothing new ends the list, whatever the cursor says.
                    cursor = next.cursor?.takeIf { all.size > before } ?: break
                }
                // Some may have been deleted while the last page was on its way.
                if (!tracksFailed) tracks = all.filter { it.id !in gone }
            } finally {
                tracksLoading = false
            }
        }
    }

    fun loadInsights(metric: StudioMetric, window: StudioWindow, trackId: Long) {
        insightsJob?.cancel()
        insightsLoading = true
        // The answer before stays on screen while the next one comes, unless it is about another track.
        if (insightsOf != trackId) insights = null
        insightsOf = trackId
        insightsJob = scope.launch {
            insights = source.insights(metric, window, trackId)
            insightsLoading = false
        }
    }

    /** What the plan has left: upload minutes and Amplify credits. */
    fun loadAllowance() {
        scope.launch { source.quota()?.let { quota = it } }
        scope.launch { source.credits()?.let { credits = it } }
    }

    fun loadCredits() {
        if (credits == null) scope.launch { credits = source.credits() }
    }

    fun amplify(track: StudioTrack, done: () -> Unit) {
        if (amplifying) return
        amplifying = true
        scope.launch {
            try {
                // Just asked for: it is on its way even while SoundCloud still checks the track.
                val now = source.amplify(track.id)?.let { if (it.amplify == Amplify.NONE) it.copy(amplify = Amplify.PENDING) else it }
                if (now == null) {
                    failed()
                } else {
                    replace(now.id) { now }
                    credits = source.credits()
                }
                done()
            } finally {
                amplifying = false
            }
        }
    }

    fun follows(fan: StudioFan): Boolean = follows[fan.id] ?: fan.followed

    fun toggleFollow(fan: StudioFan) {
        if (!following.add(fan.id)) return
        val before = follows(fan)
        follows[fan.id] = !before
        scope.launch {
            try {
                val done = if (before) api.unfollowUser(fan.id).isSuccessful else api.followUser(fan.id).followed(fan.name)
                if (!done) error("refused")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                follows[fan.id] = before
                failed()
            } finally {
                following.remove(fan.id)
            }
        }
    }

    private companion object {
        const val MAX_PAGES = 40

        /** Shown at once when coming back to the page, while it is asked for again. */
        var lastHome: StudioHome? = null
    }
}

/** The tracks to list: of one access when [access] is set, matching [query], in the order of [sort]. */
internal fun List<StudioTrack>.shown(access: StudioAccess?, query: String, sort: StudioSort): List<StudioTrack> {
    val words = query.trim()
    val kept = filter { (access == null || it.access == access) && (words.isEmpty() || it.title.contains(words, ignoreCase = true)) }
    return when (sort) {
        StudioSort.RECENT -> kept.sortedByDescending { it.createdAtMs ?: 0L }
        StudioSort.OLDEST -> kept.sortedBy { it.createdAtMs ?: Long.MAX_VALUE }
        StudioSort.TITLE -> kept.sortedWith(compareBy(java.text.Collator.getInstance()) { it.title })
        StudioSort.PLAYS -> kept.sortedByDescending { it.counts.plays }
        StudioSort.LIKES -> kept.sortedByDescending { it.counts.likes }
        StudioSort.COMMENTS -> kept.sortedByDescending { it.counts.comments }
    }
}
