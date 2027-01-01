package com.alananasss.kittytune.data

import android.content.Context
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.SupervisorJob
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class RepostOutcome { DONE, CAPTION_REFUSED, FAILED }

/** SoundCloud can keep a repost and refuse its words, for one when the account's email is not verified. */
internal fun repostOutcome(accepted: Boolean, caption: String?, answer: String?): RepostOutcome {
    if (!accepted) return RepostOutcome.FAILED
    if (caption.isNullOrEmpty()) return RepostOutcome.DONE
    val refusal = runCatching { JsonParser.parseString(answer.orEmpty()).asJsonObject.get("caption_failure")?.takeIf { !it.isJsonNull }?.asString }.getOrNull()
    return if (refusal.isNullOrBlank()) RepostOutcome.DONE else RepostOutcome.CAPTION_REFUSED
}

object RepostRepository {
    private lateinit var api: SoundCloudApi
    private lateinit var appContext: Context
    private var currentUserId: Long = 0L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _repostedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val repostedTrackIds = _repostedTrackIds.asStateFlow()

    private val _repostedPlaylistIds = MutableStateFlow<Set<Long>>(emptySet())
    val repostedPlaylistIds = _repostedPlaylistIds.asStateFlow()

    /** What the listener wrote with their own reposts; empty text when a caption was taken away. */
    private val _repostCaptions = MutableStateFlow<Map<Long, String>>(emptyMap())
    val repostCaptions = _repostCaptions.asStateFlow()

    @Volatile
    private var playlistsLoaded = false

    fun init(context: Context) {
        appContext = context.applicationContext
        api = RetrofitClient.create(context)
    }

    fun clear() {
        currentUserId = 0L
        _repostedTrackIds.value = emptySet()
        _repostedPlaylistIds.value = emptySet()
        _repostCaptions.value = emptyMap()
        playlistsLoaded = false
    }

    fun clearUser() {
        clear()
    }

    fun refreshReposts() {
        scope.launch {
            try {
                val tokenManager = TokenManager(appContext)
                if (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrEmpty()) {
                    return@launch
                }
                if (currentUserId == 0L) {
                    val me: User = api.getMePreferMobile()
                    currentUserId = me.id
                }
                if (currentUserId == 0L) return@launch

                val allRepostTrackIds = mutableSetOf<Long>()
                val captions = mutableMapOf<Long, String>()
                val loadedFromMobile = runCatching {
                    var nextUrl: String? = null
                    var initialCall = true
                    var guard = 0
                    while ((initialCall || nextUrl != null) && guard < 25) {
                        val response = if (initialCall) {
                            initialCall = false
                            api.getUserRepostsMobile(userId = currentUserId, limit = 100)
                        } else {
                            api.getUserRepostsMobileNextPage(nextUrl!!)
                        }
                        response.collection.forEach { item ->
                            val trackId = item.track?.id?.takeIf { it > 0L }
                                ?: parseSoundCloudUrnId(item.track?.urn ?: item.targetUrn)
                            if (trackId > 0L) {
                                allRepostTrackIds.add(trackId)
                                captions[trackId] = item.caption.orEmpty()
                            }
                        }
                        nextUrl = response.nextUrl
                        guard++
                    }
                    true
                }.getOrDefault(false)

                if (!loadedFromMobile) {
                    var nextUrl: String? = null
                    var initialCall = true
                    while (initialCall || nextUrl != null) {
                        val response = if (initialCall) {
                            initialCall = false
                            api.getUserReposts(userId = currentUserId, limit = 200)
                        } else {
                            api.getRepostsNextPage(nextUrl!!)
                        }

                        val idsFromPage = response.collection.mapNotNull { it.track?.id }
                        allRepostTrackIds.addAll(idsFromPage)

                        nextUrl = response.next_href
                    }
                }

                _repostedTrackIds.value = allRepostTrackIds
                if (loadedFromMobile) _repostCaptions.value = captions

            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun repostTrack(trackId: Long, caption: String?) {
        val text = caption?.trim().orEmpty()
        syncLocalState(trackId, true)
        _repostCaptions.update { it + (trackId to text) }
        scope.launch {
            when (sendRepost(trackId, text.takeIf { it.isNotEmpty() })) {
                RepostOutcome.DONE -> Unit
                RepostOutcome.CAPTION_REFUSED -> captionRefused(trackId)
                RepostOutcome.FAILED -> {
                    syncLocalState(trackId, false)
                    _repostCaptions.update { it - trackId }
                    Toaster.show(appContext.getString(R.string.error_generic))
                }
            }
        }
    }

    /** Changes, adds or (left empty) takes away the words on a repost: the same request as reposting, sent again. */
    fun editRepostCaption(trackId: Long, caption: String) {
        val text = caption.trim()
        val before = _repostCaptions.value[trackId]
        _repostCaptions.update { it + (trackId to text) }
        scope.launch {
            when (sendRepost(trackId, text)) {
                RepostOutcome.DONE -> Toaster.show(appContext.getString(R.string.repost_caption_saved))
                RepostOutcome.CAPTION_REFUSED -> captionRefused(trackId)
                RepostOutcome.FAILED -> {
                    _repostCaptions.update { if (before == null) it - trackId else it + (trackId to before) }
                    Toaster.show(appContext.getString(R.string.error_generic))
                }
            }
        }
    }

    private fun captionRefused(trackId: Long) {
        _repostCaptions.update { it + (trackId to "") }
        Toaster.show(appContext.getString(R.string.repost_caption_refused))
    }

    private suspend fun sendRepost(trackId: Long, caption: String?): RepostOutcome = runCatching {
        val answer = api.repostTrack(trackId, if (caption != null) mapOf("caption" to caption) else emptyMap())
        repostOutcome(answer.isSuccessful, caption, answer.body()?.string())
    }.getOrDefault(RepostOutcome.FAILED)

    fun removeRepost(trackId: Long) {
        _repostedTrackIds.update { it - trackId }
        scope.launch {
            try {
                api.deleteRepost(trackId)
            } catch (e: Exception) {
                e.printStackTrace()
                _repostedTrackIds.update { it + trackId }
            }
        }
    }

    /** Once per session, when a playlist's menu needs it; a failure is tried again the next time. */
    fun loadPlaylistReposts() {
        val tokens = TokenManager(appContext)
        if (playlistsLoaded || tokens.isGuestMode() || tokens.getAccessToken().isNullOrEmpty()) return
        playlistsLoaded = true
        scope.launch {
            try {
                val ids = mutableSetOf<Long>()
                var page = api.getMyPlaylistPostsMobile()
                var pages = 1
                while (true) {
                    page.collection.mapNotNullTo(ids) { item -> parseSoundCloudUrnId(item.playlistRepost?.targetUrn).takeIf { it > 0L } }
                    val next = page.nextUrl?.takeIf { it.isNotBlank() } ?: break
                    if (++pages > 25) break
                    page = api.getMyPlaylistPostsMobileNextPage(next)
                }
                if (playlistsLoaded) _repostedPlaylistIds.update { it + ids }
            } catch (e: Exception) {
                playlistsLoaded = false
            }
        }
    }

    fun repostPlaylist(playlistId: Long, caption: String?) = changePlaylistRepost(playlistId, reposted = true) {
        val text = caption?.trim()?.takeIf { it.isNotEmpty() }
        api.repostPlaylist(playlistId, if (text != null) mapOf("caption" to text) else emptyMap())
    }

    fun removePlaylistRepost(playlistId: Long) = changePlaylistRepost(playlistId, reposted = false) { api.deletePlaylistRepost(playlistId) }

    private fun changePlaylistRepost(playlistId: Long, reposted: Boolean, send: suspend () -> retrofit2.Response<Unit>) {
        fun show(on: Boolean) = _repostedPlaylistIds.update { if (on) it + playlistId else it - playlistId }
        show(reposted)
        scope.launch {
            val done = runCatching { send().isSuccessful }.getOrDefault(false)
            if (!done) show(!reposted)
            Toaster.show(appContext.getString(if (!done) R.string.error_generic else if (reposted) R.string.playlist_repost_done else R.string.success_generic))
        }
    }

    fun syncLocalState(trackId: Long, isReposted: Boolean) {
        if (isReposted) {
            _repostedTrackIds.update { it + trackId }
        } else {
            _repostedTrackIds.update { it - trackId }
        }
    }
}

