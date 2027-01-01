package com.alananasss.kittytune.data.discord

import android.content.Context
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DiscordRPC
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps the Discord status in step with the player. Shared with the iOS app. */
class DiscordPresencePublisher(
    private val context: Context,
    private val prefs: PlayerPreferences,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var rpc: DiscordRPC? = null
    private val artwork by lazy {
        DiscordArtwork(
            loads = { DiscordArtwork.loads(com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient(context), it) },
            current = {
                com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                    .fetchTracksByIds(com.alananasss.kittytune.data.network.RetrofitClient.create(context), listOf(it)).firstOrNull()
            },
            saved = { com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao().getTrack(it)?.artworkUrl },
        )
    }
    private val anonymousClock = DiscordAnonymousClock()

    /** Shows the current state, then follows the settings and the screen being browsed. */
    fun start() {
        refresh()
        scope.launch { prefs.discordPresenceChanges().collect { refresh() } }
        scope.launch {
            DiscordBrowsingPresence.current.collect {
                if (prefs.getDiscordPresenceOption(DiscordPresenceOption.BROWSING)) refresh()
            }
        }
    }

    private fun connect() {
        com.alananasss.kittytune.data.together.Together.syncDiscordAvatarIfNeeded(context)
        val token = prefs.getDiscordToken()
        val enabled = prefs.getDiscordRpcEnabled()
        if (enabled && !token.isNullOrEmpty()) {
            // Another account was connected since.
            if (rpc?.token != token) close()
            if (rpc == null) rpc = DiscordRPC(token)
        } else close()
    }

    fun close() { rpc?.closeRPC(); rpc = null }

    fun refresh() {
        job?.cancel()
        if (!prefs.getDiscordRpcEnabled() || prefs.getDiscordToken().isNullOrBlank()) {
            anonymousClock.reset()
            close()
            return
        }

        val options = DiscordPresenceOption.entries.filterTo(mutableSetOf(), prefs::getDiscordPresenceOption)
        val anonymousMode = DiscordPresenceOption.ANONYMOUS in options
        val track = MusicManager.currentTrack
        val player = MusicManager.player
        val playing = player.isPlaying
        val browsing = DiscordBrowsingPresence.current.value.takeIf { DiscordPresenceOption.BROWSING in options }
        val showTrack = track != null && DiscordPresenceOption.TRACK in options &&
            (playing || browsing == null && DiscordPresenceOption.HIDE_PAUSED !in options)
        if (!anonymousMode || track == null) {
            anonymousClock.reset()
        } else if (!showTrack || !playing) {
            anonymousClock.onPaused()
        }
        if (!showTrack && browsing == null) {
            anonymousClock.onPaused()
            rpc?.clearActivity()
            return
        }

        val mode = prefs.getDiscordStatusDisplay()
        val together = com.alananasss.kittytune.data.together.Together
        if (!anonymousMode && showTrack && track != null && playing && prefs.getDiscordAutoLiveEnabled() && together.active.value == null) {
            together.startLiveBroadcast(
                sessionName = context.getString(R.string.together_live_session_name, together.myName),
                seedTracks = listOf(com.alananasss.kittytune.data.together.SharedTrack.of(track)),
                lockControls = true,
            )
        }
        val invite = if (anonymousMode) null else {
            together.active.value?.takeIf { prefs.getDiscordListenAlongEnabled() }?.let { code ->
                context.getString(R.string.discord_rpc_btn_listen_along) to
                    com.alananasss.kittytune.data.together.TogetherLinks.inviteUrl(code)
            }
        }
        connect()
        val current = rpc ?: return
        val contextName = MusicManager.contextFlow.value?.displayText
        val positionMs = player.currentPosition
        val durationMs = player.duration.takeIf { it > 0L } ?: track?.actualDurationMs ?: 0L
        val speed = player.playbackParameters.speed
        val anonymousStartMs = if (anonymousMode && showTrack && playing) anonymousClock.startTimestampMs() else null
        val anonymousLabel = context.getString(R.string.discord_presence_anonymous_listening)
        val anonymousStateLabel = context.getString(R.string.discord_presence_anonymous_state)
        val sampledAtMs = System.currentTimeMillis()

        job = scope.launch(Dispatchers.IO) {
            delay(500)
            fun activity(cover: String?) = if (showTrack && track != null) {
                val effects = if (!anonymousMode && DiscordPresenceOption.EFFECTS in options) {
                    summarizeDiscordEffects(prefs.getLastEffects(), prefs.getEqualizerState())
                } else null
                buildDiscordTrackPresence(
                    track, contextName, playing, positionMs, durationMs, speed, mode, options,
                    invite, effects, context.getString(R.string.discord_presence_paused), context.getString(R.string.discord_presence_listen),
                    anonymousStartMs = anonymousStartMs,
                    anonymousLabel = anonymousLabel,
                    anonymousStateLabel = anonymousStateLabel,
                    nowMs = sampledAtMs,
                    cover = cover,
                )
            } else if (browsing != null) {
                buildDiscordBrowsingPresence(
                    context.getString(browsing.title), browsing, options, mode, context.getString(R.string.discord_browsing_label),
                    anonymousLabel = anonymousLabel,
                    anonymousStateLabel = anonymousStateLabel,
                )
            } else null

            suspend fun publish(cover: String?): Boolean {
                val next = activity(cover) ?: return true
                return withTimeoutOrNull(8_000) { current.updatePresence(next) } ?: false
            }
            if (!showTrack || track == null || anonymousMode || DiscordPresenceOption.COVER !in options) {
                publish(null)
                return@launch
            }
            // A slow search does not hold the status back; the cover follows.
            var searched = false
            var found = withTimeoutOrNull(1_500) { artwork.resolve(track).also { searched = true } }
            var shown = if (searched) found else DiscordArtwork.named(track)
            var complete = publish(shown)
            for (wait in longArrayOf(0, 5_000, 20_000, 60_000)) {
                if (found != null && complete) break
                if (wait == 0L && searched && complete) continue
                delay(wait)
                if (found == null) found = artwork.resolve(track)
                if (found != shown || !complete) complete = publish(found)
                shown = found
            }
        }
    }
}
