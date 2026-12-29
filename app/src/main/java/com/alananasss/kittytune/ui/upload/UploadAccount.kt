package com.alananasss.kittytune.ui.upload

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.studio.AmplifyCredits
import com.alananasss.kittytune.data.studio.ArtistStudioSource
import com.alananasss.kittytune.data.studio.StudioPlan
import com.alananasss.kittytune.data.studio.UploadQuota
import com.alananasss.kittytune.data.upload.SOUNDCLOUD_AUDIO_GENRES
import com.alananasss.kittytune.data.upload.SOUNDCLOUD_MUSIC_GENRES
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Why SoundCloud takes no upload from this account now. */
enum class UploadBlock {
    EMAIL, TRACKS, DURATION, DAILY, OTHER;

    companion object {
        fun of(reasons: List<String>): UploadBlock = when {
            reasons.any { it.contains("email") } -> EMAIL
            reasons.any { it.contains("daily") || it.contains("rate") } -> DAILY
            reasons.any { it.contains("duration") } -> DURATION
            reasons.any { it.contains("track") || it.contains("limit") || it.contains("quota") } -> TRACKS
            else -> OTHER
        }
    }
}

/** What an account may upload and amplify, asked for when the page opens. What is not known never stops anybody. */
class UploadAccount(private val scope: CoroutineScope, private val source: ArtistStudioSource, private val eligibility: suspend () -> List<String>?) {
    var block by mutableStateOf<UploadBlock?>(null)
        private set
    var plan by mutableStateOf(StudioPlan.FREE)
        private set
    private var planKnown by mutableStateOf(false)

    /** Without a subscription SoundCloud ignores or refuses some options. A plan that could not be read locks nothing. */
    val lacksPlan: Boolean get() = planKnown && plan == StudioPlan.FREE

    /** Scheduling and the storefront are not in the cheaper of the two subscriptions either. */
    val lacksPro: Boolean get() = planKnown && plan != StudioPlan.PRO
    var quota by mutableStateOf<UploadQuota?>(null)
        private set
    var credits by mutableStateOf<AmplifyCredits?>(null)
        private set
    var musicGenres by mutableStateOf(SOUNDCLOUD_MUSIC_GENRES.drop(1))
        private set
    var audioGenres by mutableStateOf(SOUNDCLOUD_AUDIO_GENRES)
        private set
    var linkTaken by mutableStateOf(false)
        private set
    private var linkJob: Job? = null

    /** Whether Amplify can be offered for a new track. */
    val canAmplify: Boolean get() = plan != StudioPlan.FREE && credits.let { it != null && it.left > 0 }

    fun load() {
        // Null says the account may upload; the reasons say why not.
        scope.launch { block = eligibility()?.let(UploadBlock::of) }
        scope.launch { source.quota()?.let { quota = it } }
        scope.launch { source.plan()?.let { plan = it; planKnown = true } }
        scope.launch { credits = source.credits() }
        scope.launch { source.genres()?.let { (music, audio) -> musicGenres = music; audioGenres = audio } }
    }

    /** Asked for once the typing stops. [own] is the link the track already has. */
    fun checkLink(user: String, link: String, own: String?) {
        linkJob?.cancel()
        linkTaken = false
        if (user.isBlank() || link.isBlank() || link == own) return
        linkJob = scope.launch {
            delay(600)
            linkTaken = source.linkTaken(user, link) == true
        }
    }

    suspend fun amplify(trackId: Long): Boolean = source.amplify(trackId) != null
}
