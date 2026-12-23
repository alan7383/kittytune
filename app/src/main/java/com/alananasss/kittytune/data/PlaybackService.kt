package com.alananasss.kittytune.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.widget.MusicWidget
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.NotificationExtraButton
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.sync.ConnectManager
import com.alananasss.kittytune.data.sync.ConnectSessionPlayer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import com.alananasss.kittytune.data.coloros.ColorOSIntegration
import com.alananasss.kittytune.data.coloros.ColorOSLyricsBridgeState
import com.alananasss.kittytune.data.coloros.ColorOSLyricsContract
import com.alananasss.kittytune.data.discord.DiscordBrowsingPresence
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import com.alananasss.kittytune.data.discord.buildDiscordBrowsingPresence
import com.alananasss.kittytune.data.discord.buildDiscordTrackPresence
import com.alananasss.kittytune.data.discord.summarizeDiscordEffects
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import android.app.PendingIntent
import androidx.core.net.toUri

class PlaybackService : MediaLibraryService() {

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "soundtune_playback_channel"
        const val ACTION_FORCE_UPDATE = "com.alananasss.kittytune.ACTION_FORCE_UPDATE"
        const val ACTION_WIDGET_PLAY_PAUSE = "com.alananasss.kittytune.ACTION_WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.alananasss.kittytune.ACTION_WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.alananasss.kittytune.ACTION_WIDGET_PREV"
        const val ACTION_WIDGET_LIKE = "com.alananasss.kittytune.ACTION_WIDGET_LIKE"
        const val CUSTOM_ACTION_LIKE = "com.alananasss.kittytune.CUSTOM_ACTION_LIKE"
        const val CUSTOM_ACTION_REPEAT = "com.alananasss.kittytune.CUSTOM_ACTION_REPEAT"
        const val CUSTOM_ACTION_DISLIKE = "com.alananasss.kittytune.CUSTOM_ACTION_DISLIKE"
        const val CUSTOM_ACTION_SHUFFLE = "com.alananasss.kittytune.CUSTOM_ACTION_SHUFFLE"
        const val CUSTOM_ACTION_ADD_TO_PLAYLIST = "com.alananasss.kittytune.CUSTOM_ACTION_ADD_TO_PLAYLIST"
        const val CUSTOM_ACTION_HAPTICS = "com.alananasss.kittytune.CUSTOM_ACTION_HAPTICS"
        const val CUSTOM_ACTION_SHARE = "com.alananasss.kittytune.CUSTOM_ACTION_SHARE"
        const val CUSTOM_ACTION_DOWNLOAD = "com.alananasss.kittytune.CUSTOM_ACTION_DOWNLOAD"
    }

    private var mediaSession: MediaLibrarySession? = null
    private var librarySessionCallback: KittyTuneMediaLibrarySessionCallback? = null
    // SupervisorJob so one failed collector cannot silently kill the others; cancelled in
    // onDestroy so a destroyed service stops multiplying every player event.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var serviceListener: Player.Listener? = null
    private var mediaController: androidx.media3.session.MediaController? = null

    private var updateJob: Job? = null
    private var discordJob: Job? = null
    private var discordRpc: DiscordRPC? = null
    private val discordAnonymousClock = com.alananasss.kittytune.data.discord.DiscordAnonymousClock()
    private var automotiveLyricsJob: Job? = null
    private var automotiveLyricsGeneration = 0
    private var connectSessionPlayer: ConnectSessionPlayer? = null
    private var remoteWakeLock: PowerManager.WakeLock? = null
    private var currentForwardingPlayer: KittyTuneForwardingPlayer? = null
    private lateinit var prefs: PlayerPreferences
    private var wearPositionSyncJob: Job? = null
    private var volumeReceiver: BroadcastReceiver? = null
    private val colorOsBridgeState = ColorOSLyricsBridgeState()
    private var colorOsBgLyricsJob: Job? = null
    private var lastColorOsHasTranslations = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        prefs = PlayerPreferences(this)
        MusicManager.init(this)
        LikeRepository.init(this)
        SocialProofRepository.init(this)
        HistoryRepository.init(this)
        com.alananasss.kittytune.data.RecognitionHistoryRepository.init(this)
        com.alananasss.kittytune.data.QueueHistoryRepository.init(this)
        RepostRepository.init(this)
        DownloadManager.init(this)
        BlockManager.init(this)
        com.alananasss.kittytune.data.together.Together.init(this)

        // Use KittyTuneMediaNotificationProvider — pure Media3, strips ColorOS lock-screen-only
        // translation toggle from notification shade while keeping it in PlaybackState.CustomActions.
        val defaultNotificationProvider = KittyTuneMediaNotificationProvider(
            this,
            { NOTIFICATION_ID },
            CHANNEL_ID,
            R.string.channel_name
        ).apply {
            setSmallIcon(R.drawable.ic_notification)
        }

        setMediaNotificationProvider(defaultNotificationProvider)
        initVolumeObserver()
        com.alananasss.kittytune.wear.WearableStatePublisher.ensurePhoneCapability(this)
        com.alananasss.kittytune.wear.WearableStatePublisher.startDesktopObserver(this)

        // Watch for like changes to update custom layout (like button state)
        serviceScope.launch {
            LikeRepository.likedTracks.collect {
                requestUpdate(delayed = false)
                MusicWidget.update(this@PlaybackService)
            }
        }

        serviceScope.launch {
            MusicManager.isLoadingTrackFlow.collect { isLoading ->
                currentForwardingPlayer?.notifyLoadingStateChanged()
                requestUpdate(delayed = false)
            }
        }

        serviceScope.launch {
            MusicManager.playWhenReadyRequestedFlow.collect {
                currentForwardingPlayer?.notifyLoadingStateChanged()
                requestUpdate(delayed = false)
            }
        }

        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, sessionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)


        librarySessionCallback = KittyTuneMediaLibrarySessionCallback(
            context = this,
            likeRepository = LikeRepository,
            api = RetrofitClient.create(this),
            serviceScope = serviceScope,
            onControllerConnected = { requestUpdate(delayed = false) }
        )

        mediaSession = MediaLibrarySession.Builder(this, createForwardingPlayer(), librarySessionCallback!!)
            .setId("KittyTuneSession")
            .setSessionActivity(pendingIntent)
            .build()

        val serviceListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    syncColorOSMetadataDuration()
                }
                requestUpdate(delayed = true)
                syncPeriodicPositionTicker()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                requestUpdate(delayed = false)
                syncPeriodicPositionTicker()
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                syncColorOSMetadataDuration()
                requestUpdate(delayed = false)
                syncPeriodicPositionTicker()
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                super.onPositionDiscontinuity(oldPosition, newPosition, reason)
                requestUpdate(delayed = false)
            }
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                super.onPlaybackParametersChanged(playbackParameters)
                requestUpdate(delayed = false)
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                super.onRepeatModeChanged(repeatMode)
                requestUpdate(delayed = false)
            }
        }

        this.serviceListener = serviceListener
        MusicManager.player.addListener(serviceListener)

        serviceScope.launch {
            MusicManager.onPlayerSwappedFlow.collect { swappedCount ->
                if (swappedCount > 0) {
                    MusicManager.lastPlayer?.removeListener(serviceListener)
                    MusicManager.player.addListener(serviceListener)
                    val localPlayer = createForwardingPlayer()
                    if (mediaSession?.player !== connectSessionPlayer) mediaSession?.player = localPlayer
                }
            }
        }

        val remotePlayer = ConnectSessionPlayer()
        connectSessionPlayer = remotePlayer
        serviceScope.launch {
            combine(ConnectManager.selectedDevice, ConnectManager.peers) { id, peers -> id to id?.let(peers::get) }
                .distinctUntilChanged().collect { (id, peer) ->
                    val session = mediaSession ?: return@collect
                    val activePlayer = if (id == null) {
                        currentForwardingPlayer ?: return@collect
                    } else {
                        remotePlayer.update(peer)
                        remotePlayer
                    }
                    if (session.player !== activePlayer) session.player = activePlayer
                    setRemoteWakeLock(peer?.isPlaying == true)
                    syncPeriodicPositionTicker()
                    requestUpdate(delayed = false)
                }
        }

        // Keep a connected controller so that Media3 automatically posts the notification
        val sessionToken = androidx.media3.session.SessionToken(this, android.content.ComponentName(this, PlaybackService::class.java))
        val controllerFuture = androidx.media3.session.MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture.addListener({
            mediaController = try { controllerFuture.get() } catch (_: Exception) { null }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))

        // ColorOS Live Lyrics Bridge state observers (metadata lyricInfo + lock-screen translation toggle)
        serviceScope.launch {
            ColorOSIntegration.settings(this@PlaybackService).collect { applyColorOSLyricsSetting() }
        }

        serviceScope.launch {
            MusicManager.currentTrackFlow.collect { track ->
                if (!ColorOSIntegration.publishesLyrics(this@PlaybackService)) return@collect
                val changed = colorOsBridgeState.onTrackUpdated(track, currentResolvedDurationMs(track))
                if (changed) {
                    currentForwardingPlayer?.notifyMediaMetadataChanged()
                }
                syncColorOSTranslationActionIfNeeded()
                scheduleColorOSBackgroundLyricsIfNeeded(track)
            }
        }

        serviceScope.launch {
            combine(
                MusicManager.currentLyricsFlow,
                MusicManager.currentLyricsSyncFlow
            ) { lines, sync -> lines to sync }.collect { (lines, sync) ->
                if (!ColorOSIntegration.publishesLyrics(this@PlaybackService)) return@collect
                val track = MusicManager.currentTrack
                val changed = colorOsBridgeState.onLyricsUpdated(
                    track = track,
                    lines = lines,
                    sync = sync,
                    durationMs = currentResolvedDurationMs(track),
                )
                if (changed) {
                    currentForwardingPlayer?.notifyMediaMetadataChanged()
                }
                syncColorOSTranslationActionIfNeeded()
            }
        }

        // Android Auto synchronized lyrics observer
        serviceScope.launch {
            combine(
                com.alananasss.kittytune.data.auto.AndroidAutoLyricsGate.carConnectionTypeFlow(this@PlaybackService)
                    .onEach {
                        MusicManager.setAndroidAutoProjected(
                            it == androidx.car.app.connection.CarConnection.CONNECTION_TYPE_PROJECTION
                        )
                    },
                librarySessionCallback!!.isAutomotiveControllerConnected,
                prefs.getAndroidAutoSyncedLyricsFlow()
            ) { carConnectionType, automotiveConnected, lyricsEnabled ->
                android.util.Log.d("KittyTuneAA", "lyrics gate: car=$carConnectionType, controller=$automotiveConnected, enabled=$lyricsEnabled")
                com.alananasss.kittytune.data.auto.AndroidAutoLyricsGate.shouldShowLyrics(
                    carConnectionType = carConnectionType,
                    automotiveControllerConnected = automotiveConnected,
                    lyricsEnabled = lyricsEnabled,
                )
            }.distinctUntilChanged().collectLatest { shouldRun ->
                automotiveLyricsJob?.cancel()
                if (!shouldRun) {
                    automotiveLyricsJob = null
                    val currentTrack = MusicManager.currentTrack
                    if (currentTrack != null) {
                        val original = currentTrack.displayArtist.ifBlank { currentTrack.user?.username ?: getString(R.string.unknown_artist) }
                        replaceCurrentMediaSubtitle(currentTrack.id.toString(), original)
                    }
                    return@collectLatest
                }

                automotiveLyricsJob = launch {
                    runAutomotiveLyricsWorker()
                }
            }
        }

        refreshDiscordPresence()

        serviceScope.launch {
            com.alananasss.kittytune.data.together.Together.active.collect {
                requestUpdate(delayed = false)
            }
        }
        serviceScope.launch {
            prefs.discordPresenceChanges().collect { refreshDiscordPresence() }
        }
        serviceScope.launch {
            DiscordBrowsingPresence.current.collect {
                if (prefs.getDiscordPresenceOption(DiscordPresenceOption.BROWSING)) refreshDiscordPresence()
            }
        }
    }

    private fun initDiscordRpc() {
        com.alananasss.kittytune.data.together.Together.syncDiscordAvatarIfNeeded(this)
        val token = prefs.getDiscordToken()
        val enabled = prefs.getDiscordRpcEnabled()
        if (enabled && !token.isNullOrEmpty()) {
            if (discordRpc == null) discordRpc = DiscordRPC(token)
        } else closeDiscordRpc()
    }

    private fun closeDiscordRpc() { discordRpc?.closeRPC(); discordRpc = null }

    private fun refreshDiscordPresence() {
        discordJob?.cancel()
        if (!prefs.getDiscordRpcEnabled() || prefs.getDiscordToken().isNullOrBlank()) {
            discordAnonymousClock.reset()
            closeDiscordRpc()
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
            discordAnonymousClock.reset()
        } else if (!showTrack || !playing) {
            discordAnonymousClock.onPaused()
        }
        if (!showTrack && browsing == null) {
            discordAnonymousClock.onPaused()
            val rpc = discordRpc ?: return
            discordJob = serviceScope.launch(Dispatchers.IO) {
                try {
                    withTimeoutOrNull(1_500) { rpc.clearActivity() }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.w("PlaybackService", "Unable to clear Discord activity", error)
                }
            }
            return
        }

        val mode = prefs.getDiscordStatusDisplay()
        val together = com.alananasss.kittytune.data.together.Together
        if (!anonymousMode && showTrack && track != null && playing && prefs.getDiscordAutoLiveEnabled() && together.active.value == null) {
            together.startLiveBroadcast(
                sessionName = getString(R.string.together_live_session_name, together.myName),
                seedTracks = listOf(com.alananasss.kittytune.data.together.SharedTrack.of(track)),
                lockControls = true,
            )
        }
        val invite = if (anonymousMode) null else {
            together.active.value?.takeIf { prefs.getDiscordListenAlongEnabled() }?.let { code ->
                getString(R.string.discord_rpc_btn_listen_along) to
                    com.alananasss.kittytune.data.together.TogetherLinks.inviteUrl(code)
            }
        }
        initDiscordRpc()
        val rpc = discordRpc ?: return
        val contextName = MusicManager.contextFlow.value?.displayText
        val positionMs = player.currentPosition
        val durationMs = player.duration.takeIf { it > 0L } ?: track?.actualDurationMs ?: 0L
        val speed = player.playbackParameters.speed
        val anonymousStartMs = if (anonymousMode && showTrack && playing) discordAnonymousClock.startTimestampMs() else null
        val anonymousLabel = getString(R.string.discord_presence_anonymous_listening)
        val anonymousStateLabel = getString(R.string.discord_presence_anonymous_state)

        discordJob = serviceScope.launch(Dispatchers.IO) {
            delay(500)
            val activity = if (showTrack && track != null) {
                val effects = if (!anonymousMode && DiscordPresenceOption.EFFECTS in options) {
                    summarizeDiscordEffects(prefs.getLastEffects(), prefs.getEqualizerState())
                } else null
                buildDiscordTrackPresence(
                    track, contextName, playing, positionMs, durationMs, speed, mode, options,
                    invite, effects, getString(R.string.discord_presence_paused), getString(R.string.discord_presence_listen),
                    anonymousStartMs = anonymousStartMs,
                    anonymousLabel = anonymousLabel,
                    anonymousStateLabel = anonymousStateLabel,
                )
            } else if (browsing != null) {
                buildDiscordBrowsingPresence(
                    getString(browsing.title), browsing, options, mode, getString(R.string.discord_browsing_label),
                    anonymousLabel = anonymousLabel,
                    anonymousStateLabel = anonymousStateLabel,
                )
            } else return@launch
            withTimeoutOrNull(8_000) { rpc.updatePresence(activity) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_FORCE_UPDATE -> requestUpdate(delayed = false)
            ACTION_WIDGET_PLAY_PAUSE -> {
                if (MusicManager.player.isPlaying) MusicManager.player.pause() else MusicManager.player.play()
                MusicWidget.update(this)
            }
            ACTION_WIDGET_NEXT -> { MusicManager.onNextClick?.invoke(); MusicWidget.update(this) }
            ACTION_WIDGET_PREV -> { MusicManager.onPreviousClick?.invoke(); MusicWidget.update(this) }
            ACTION_WIDGET_LIKE -> { handleLikeToggle() }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun handleLikeToggle() {
        val track = MusicManager.currentTrack ?: return
        if (LikeRepository.isTrackLiked(track.id)) LikeRepository.removeLike(track.id)
        else LikeRepository.addLike(track)
    }

    private fun requestUpdate(delayed: Boolean = true) {
        if (!delayed) { updateJob?.cancel(); performUpdate(); return }
        updateJob?.cancel()
        updateJob = serviceScope.launch { delay(50); performUpdate() }
    }

    @OptIn(UnstableApi::class)
    private fun performUpdate() {
        // Update custom layout (like/repeat buttons) for the Media3 session
        updateMedia3CustomLayout()
        refreshDiscordPresence()

        // Widget update
        MusicWidget.update(this)

        // Wear OS companion state sync
        com.alananasss.kittytune.wear.WearableStatePublisher.publishCurrentState(this)
    }

    private fun syncPeriodicPositionTicker() {
        if (mediaSession?.player?.isPlaying == true) {
            if (wearPositionSyncJob?.isActive != true) {
                wearPositionSyncJob = serviceScope.launch {
                    while (isActive) {
                        delay(10_000L) // 10-second throttled position sync ticker
                        com.alananasss.kittytune.wear.WearableStatePublisher.publishCurrentState(this@PlaybackService, immediate = true)
                    }
                }
            }
        } else {
            wearPositionSyncJob?.cancel()
            wearPositionSyncJob = null
        }
    }

    @android.annotation.SuppressLint("WakelockTimeout")
    private fun setRemoteWakeLock(playing: Boolean) {
        if (playing && remoteWakeLock == null) {
            remoteWakeLock = getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:connect")
                ?.apply { acquire() }
        } else if (!playing) {
            remoteWakeLock?.release()
            remoteWakeLock = null
        }
    }

    private fun initVolumeObserver() {
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        volumeReceiver = object : BroadcastReceiver() {
            private var lastVolume = -1
            override fun onReceive(context: Context?, intent: Intent?) {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val current = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                if (current != lastVolume) {
                    lastVolume = current
                    com.alananasss.kittytune.wear.WearableStatePublisher.publishCurrentState(this@PlaybackService, immediate = false)
                }
            }
        }
        ContextCompat.registerReceiver(
            this,
            volumeReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    @OptIn(UnstableApi::class)
    private fun updateMedia3CustomLayout() {
        val session = mediaSession ?: return
        if (session.player === connectSessionPlayer) {
            session.setCustomLayout(emptyList())
            session.connectedControllers.forEach { session.setCustomLayout(it, emptyList()) }
            return
        }
        val currentTrack = MusicManager.currentTrack ?: return
        val player = MusicManager.player
        val isLiked = LikeRepository.isTrackLiked(currentTrack.id)
        val likeIcon = if (isLiked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
        val likeLabel = if (isLiked) R.string.action_unlike else R.string.desc_like

        val likeButton = CommandButton.Builder()
            .setDisplayName(getString(likeLabel))
            .setIconResId(likeIcon)
            .setSessionCommand(SessionCommand(CUSTOM_ACTION_LIKE, Bundle.EMPTY))
            .setEnabled(true)
            .build()

        val repeatMode = player.repeatMode
        val (repeatIcon, repeatLabel) = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> Pair(R.drawable.ic_repeat_one, R.string.menu_repeat_one)
            Player.REPEAT_MODE_ALL -> Pair(R.drawable.ic_repeat, R.string.menu_repeat_all)
            else -> Pair(R.drawable.ic_repeat_off, R.string.menu_repeat)
        }

        val repeatButton = CommandButton.Builder()
            .setDisplayName(getString(repeatLabel))
            .setIconResId(repeatIcon)
            .setSessionCommand(SessionCommand(CUSTOM_ACTION_REPEAT, Bundle.EMPTY))
            .setEnabled(true)
            .build()

        val extraSetting = prefs.getNotificationExtraButton()
        val extraButton: CommandButton? = when (extraSetting) {
            NotificationExtraButton.DISLIKE -> {
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.notif_btn_dislike))
                    .setIconResId(R.drawable.ic_heart_broken)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_DISLIKE, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.SHUFFLE -> {
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.notif_btn_shuffle))
                    .setIconResId(R.drawable.rounded_shuffle_24)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_SHUFFLE, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.REPEAT -> {
                repeatButton
            }
            NotificationExtraButton.ADD_TO_LAST_PLAYLIST -> {
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.notif_btn_add_playlist))
                    .setIconResId(R.drawable.ic_playlist_add)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_ADD_TO_PLAYLIST, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.HAPTICS -> {
                // The button is a switch: it says which state it puts the haptics in.
                val hapticsOn = prefs.getHapticsEnabled()
                CommandButton.Builder()
                    .setDisplayName(
                        getString(
                            if (hapticsOn) R.string.notif_btn_haptics_on
                            else R.string.notif_btn_haptics_off
                        )
                    )
                    .setIconResId(R.drawable.ic_vibration)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_HAPTICS, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.SHARE -> {
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.notif_btn_share))
                    .setIconResId(R.drawable.ic_share)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_SHARE, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.DOWNLOAD -> {
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.notif_btn_download))
                    .setIconResId(R.drawable.ic_download)
                    .setSessionCommand(SessionCommand(CUSTOM_ACTION_DOWNLOAD, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            }
            NotificationExtraButton.OFF -> null
        }

        val defaultLayoutBuilder = ImmutableList.builder<CommandButton>()
            .add(likeButton)
        if (extraButton != null) {
            defaultLayoutBuilder.add(extraButton)
        }
        if (colorOsBridgeState.current.hasTranslations && ColorOSLyricsContract.isBridgeInstalled(this)) {
            defaultLayoutBuilder.add(
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.coloros_action_toggle_translation))
                    .setIconResId(R.drawable.ic_coloros_translate)
                    .setSessionCommand(SessionCommand(ColorOSLyricsContract.ACTION_TOGGLE_TRANSLATION, Bundle.EMPTY))
                    .setEnabled(true)
                    .build()
            )
        }
        val defaultLayout = defaultLayoutBuilder.build()
        val autoLayout = ImmutableList.of(likeButton, repeatButton)

        session.setCustomLayout(defaultLayout)

        for (controller in session.connectedControllers) {
            val pkg = controller.packageName ?: ""
            if (pkg.contains("gearhead") || pkg.contains("automotive")) {
                session.setCustomLayout(controller, autoLayout)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Clearing the phone's task must not end the session controlling another renderer.
        if (ConnectManager.selectedDevice.value != null) return
        if (prefs.getStopOnTaskClear()) {
            wearPositionSyncJob?.cancel()
            wearPositionSyncJob = null
            com.alananasss.kittytune.wear.WearableStatePublisher.publishStoppedState(this)
            val player = MusicManager.player
            player.stop()
            player.clearMediaItems()
            MusicManager.currentTrack = null
            KittyTuneApp.instance.clearPlaybackViewModels()
            MusicManager.updateRainPlayback()
            MusicWidget.update(this)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        super.onTaskRemoved(rootIntent)
        // User removed the task while paused: drop foreground promotion so the process can idle
        if (MusicManager.player.isPlaying.not()) {
            wearPositionSyncJob?.cancel()
            wearPositionSyncJob = null
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        }
    }

    private fun replaceCurrentMediaSubtitle(
        mediaId: String,
        subtitle: CharSequence?,
        isLyric: Boolean = false,
    ) {
        val player = MusicManager.player
        val index = player.currentMediaItemIndex
        if (index == androidx.media3.common.C.INDEX_UNSET || index !in 0 until player.mediaItemCount) return

        val mediaItem = player.getMediaItemAt(index)
        val rawItemMediaId = mediaItem.mediaId
        val matchesId = rawItemMediaId == mediaId ||
                rawItemMediaId.contains(mediaId) ||
                rawItemMediaId.removePrefix("track:").substringBefore(":context:") == mediaId

        if (!matchesId) return
        if (mediaItem.mediaMetadata.subtitle == subtitle && mediaItem.mediaMetadata.artist == subtitle) return

        try {
            val title = mediaItem.mediaMetadata.title
            val metaBuilder = mediaItem.mediaMetadata.buildUpon()
                .setSubtitle(subtitle)
                .setArtist(subtitle)
            if (isLyric && title != null) {
                metaBuilder.setDisplayTitle(title)
            }
            player.replaceMediaItem(
                index,
                mediaItem.buildUpon()
                    .setMediaMetadata(metaBuilder.build())
                    .build()
            )
        } catch (e: Exception) {
            android.util.Log.w("KittyTuneAA", "replaceMediaItem failed: ${e.message}")
        }
    }

    private suspend fun runAutomotiveLyricsWorker() {
        val generation = ++automotiveLyricsGeneration
        android.util.Log.d("KittyTuneAA", "runAutomotiveLyricsWorker started (gen=$generation)")
        try {
            var lastSegmentKey: Pair<Int, Int>? = null
            var lastSubtitle: CharSequence? = null
            var currentMediaId: String? = null
            var originalSubtitle: String? = null
            // Network resolution is attempted at most ONCE per track: retrying every second in a
            // loop was hammering the lyrics providers (and the radio's data plan) forever on
            // tracks that simply have no lyrics. A track change resets the attempt.
            var networkFetchAttemptedForMediaId: String? = null

            while (serviceScope.isActive && generation == automotiveLyricsGeneration) {
                val currentTrack = MusicManager.currentTrack
                val player = MusicManager.player
                if (currentTrack == null || !player.isPlaying) {
                    delay(400)
                    continue
                }

                val mediaId = currentTrack.id.toString()
                if (mediaId != currentMediaId) {
                    currentMediaId = mediaId
                    originalSubtitle = currentTrack.displayArtist.ifBlank { currentTrack.user?.username ?: getString(R.string.unknown_artist) }
                    lastSegmentKey = null
                    lastSubtitle = null
                }

                var lines = MusicManager.currentLyricsFlow.value
                if (lines.isEmpty()) {
                    val cached = LyricsCache.get(currentTrack.id, null, null, false)
                    if (cached != null && cached.found && cached.lines.isNotEmpty()) {
                        MusicManager.currentLyricsFlow.value = cached.lines
                        lines = cached.lines
                    } else if (networkFetchAttemptedForMediaId != mediaId) {
                        networkFetchAttemptedForMediaId = mediaId
                        withContext(Dispatchers.IO) {
                            try {
                                val automotiveSources = DataSaver.restrictLyricsProviders(
                                    this@PlaybackService,
                                    listOf(
                                        com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.BETTER_LYRICS,
                                        com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.LRCLIB,
                                    ),
                                )
                                val provider = automotiveSources.firstOrNull()?.let {
                                    com.alananasss.kittytune.data.lyrics.providers.LyricsProviders.get(it)
                                }
                                val durationSec = ((currentTrack.durationMs ?: 0L) / 1000L).toInt()
                                val res = provider?.getLyrics(
                                    id = currentTrack.id.toString(),
                                    title = currentTrack.title ?: "",
                                    artist = currentTrack.displayArtist,
                                    album = null,
                                    duration = durationSec
                                )
                                val lrc = res?.getOrNull()
                                    if (!lrc.isNullOrBlank()) {
                                        val parsed = com.alananasss.kittytune.ui.player.lyrics.LyricsUtils.parseLyricsContent(lrc, currentTrack.durationMs ?: 0L)
                                        if (parsed.isNotEmpty()) {
                                            LyricsCache.put(
                                                currentTrack.id,
                                                LyricsCache.Entry(found = true, lines = parsed, plain = null)
                                            )
                                            MusicManager.currentLyricsFlow.value = parsed
                                        }
                                    }
                            } catch (_: Exception) {}
                        }
                        lines = MusicManager.currentLyricsFlow.value
                    }
                }

                if (lines.isEmpty()) {
                    if (lastSubtitle != originalSubtitle) {
                        replaceCurrentMediaSubtitle(mediaId, originalSubtitle, isLyric = false)
                        lastSubtitle = originalSubtitle
                    }
                    delay(1000)
                    continue
                }

                val lyricsOffsetMs = MusicManager.lyricsOffsetMs
                val trackDurationMs = player.duration.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
                val positionMs = player.currentPosition.coerceAtLeast(0L)

                val currentLine = com.alananasss.kittytune.data.auto.AndroidAutoLyrics.currentLine(
                    lines = lines,
                    positionMs = positionMs,
                    offsetMs = lyricsOffsetMs,
                    trackDurationMs = trackDurationMs
                )

                val isLyric = currentLine != null
                val subtitle = currentLine?.text ?: originalSubtitle
                val segmentKey = currentLine?.let { it.index to it.segmentIndex }

                if (segmentKey != lastSegmentKey || subtitle != lastSubtitle) {
                    replaceCurrentMediaSubtitle(mediaId, subtitle, isLyric = isLyric)
                    lastSegmentKey = segmentKey
                    lastSubtitle = subtitle
                }

                delay(com.alananasss.kittytune.data.auto.AndroidAutoLyrics.UPDATE_INTERVAL_MS)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("PlaybackService", "Automotive lyrics update error: ${e.message}")
        } finally {
            if (generation == automotiveLyricsGeneration) {
                val currentTrack = MusicManager.currentTrack
                if (currentTrack != null) {
                    val original = currentTrack.displayArtist.ifBlank { currentTrack.user?.username ?: getString(R.string.unknown_artist) }
                    replaceCurrentMediaSubtitle(currentTrack.id.toString(), original, isLyric = false)
                }
            }
        }
    }

    private fun currentResolvedDurationMs(track: com.alananasss.kittytune.domain.Track?): Long? {
        val playerDuration = try {
            MusicManager.player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        } catch (_: Exception) {
            null
        }
        return playerDuration ?: track?.actualDurationMs?.takeIf { it > 0L }
    }

    /** Applies the lock-screen lyrics switch to the track already playing, in either direction. */
    private fun applyColorOSLyricsSetting() {
        val track = MusicManager.currentTrack
        val changed = if (track != null && ColorOSIntegration.publishesLyrics(this)) {
            val duration = currentResolvedDurationMs(track)
            scheduleColorOSBackgroundLyricsIfNeeded(track)
            val trackChanged = colorOsBridgeState.onTrackUpdated(track, duration)
            colorOsBridgeState.onLyricsUpdated(
                track, MusicManager.currentLyricsFlow.value, MusicManager.currentLyricsSyncFlow.value, duration
            ) || trackChanged
        } else {
            colorOsBgLyricsJob?.cancel()
            colorOsBgLyricsJob = null
            colorOsBridgeState.clear()
        }
        if (changed) currentForwardingPlayer?.notifyMediaMetadataChanged()
        syncColorOSTranslationActionIfNeeded()
    }

    private fun syncColorOSMetadataDuration() {
        if (!ColorOSIntegration.publishesLyrics(this)) return
        val track = MusicManager.currentTrack ?: return
        if (colorOsBridgeState.onTrackUpdated(track, currentResolvedDurationMs(track))) {
            currentForwardingPlayer?.notifyMediaMetadataChanged()
        }
        syncColorOSTranslationActionIfNeeded()
    }

    private fun syncColorOSTranslationActionIfNeeded() {
        val hasTranslations = colorOsBridgeState.current.hasTranslations
        if (hasTranslations != lastColorOsHasTranslations) {
            lastColorOsHasTranslations = hasTranslations
            requestUpdate(delayed = false)
        }
    }

    /**
     * Ensures ColorOS lock-screen lyrics still resolve during headless background playback
     * (e.g., skipping tracks from lockscreen, widget, or media resumption when PlayerViewModel
     * is not actively managing lyrics for this track).
     */
    private fun scheduleColorOSBackgroundLyricsIfNeeded(track: com.alananasss.kittytune.domain.Track?) {
        colorOsBgLyricsJob?.cancel()
        colorOsBgLyricsJob = null
        if (track == null) return

        val targetTrackId = track.id
        colorOsBgLyricsJob = serviceScope.launch(Dispatchers.IO) {
            val savedSync = try {
                LyricsOffsetRepository.get(targetTrackId)
            } catch (_: Exception) {
                LyricsSync.NONE
            }

            // Fast path: disk/memory lyrics cache hit immediately populates lock-screen lyrics.
            val cachedLines = try {
                LyricsCache.getAnySyncedLines(targetTrackId)
            } catch (_: Exception) {
                null
            }
            if (!cachedLines.isNullOrEmpty()) {
                withContext(Dispatchers.Main) {
                    if (MusicManager.currentTrack?.id == targetTrackId && MusicManager.currentLyricsFlow.value.isEmpty()) {
                        MusicManager.currentLyricsSyncFlow.value = savedSync
                        MusicManager.lyricsOffsetMs = savedSync.offsetAt(0L)
                        MusicManager.currentLyricsFlow.value = cachedLines
                    }
                }
                return@launch
            }

            // Give PlayerViewModel time to take ownership when the UI is alive.
            delay(800L)
            val shouldFetch = withContext(Dispatchers.Main) {
                MusicManager.currentTrack?.id == targetTrackId &&
                    MusicManager.currentLyricsFlow.value.isEmpty() &&
                    MusicManager.lyricsManagedByViewModelTrackId != targetTrackId
            }
            if (!shouldFetch) return@launch

            val sources = DataSaver.restrictLyricsProviders(
                this@PlaybackService,
                listOf(
                    com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.BETTER_LYRICS,
                    com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.YOULY_PLUS,
                    com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.LRCLIB,
                ),
            )
            if (sources.isEmpty()) return@launch

            val title = track.title?.trim().orEmpty()
            if (title.isBlank()) return@launch
            val artist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }.trim()
            val album = track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
            val durationMs = track.actualDurationMs
            val durationSec = (durationMs / 1000L).toInt()

            for (source in sources) {
                if (!isActive) return@launch
                try {
                    val provider = com.alananasss.kittytune.data.lyrics.providers.LyricsProviders.get(source) ?: continue
                    val content = provider.getLyrics(
                        id = targetTrackId.toString(),
                        title = title,
                        artist = artist,
                        album = album,
                        duration = durationSec,
                    ).getOrNull()
                    if (content.isNullOrBlank()) continue
                    val parsed = com.alananasss.kittytune.ui.player.lyrics.LyricsUtils.parseLyricsContent(content, durationMs)
                    if (parsed.isNotEmpty()) {
                        LyricsCache.put(
                            targetTrackId,
                            LyricsCache.Entry(
                                found = true,
                                lines = parsed,
                                plain = null,
                                provider = source.name,
                            )
                        )
                        withContext(Dispatchers.Main) {
                            if (MusicManager.currentTrack?.id == targetTrackId && MusicManager.currentLyricsFlow.value.isEmpty()) {
                                MusicManager.currentLyricsSyncFlow.value = savedSync
                                MusicManager.lyricsOffsetMs = savedSync.offsetAt(0L)
                                MusicManager.currentLyricsFlow.value = parsed
                            }
                        }
                        return@launch
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                }
            }
        }
    }

    @UnstableApi
    private class KittyTuneMediaNotificationProvider(
        context: Context,
        notificationIdProvider: NotificationIdProvider,
        channelId: String,
        channelNameResourceId: Int,
    ) : DefaultMediaNotificationProvider(context, notificationIdProvider, channelId, channelNameResourceId) {
        override fun getMediaButtons(
            session: MediaSession,
            playerCommands: Player.Commands,
            mediaButtonPreferences: ImmutableList<CommandButton>,
            showPauseButton: Boolean,
        ): ImmutableList<CommandButton> {
            val filtered = ImmutableList.builder<CommandButton>()
            for (button in mediaButtonPreferences) {
                if (button.sessionCommand?.customAction != ColorOSLyricsContract.ACTION_TOGGLE_TRANSLATION) {
                    filtered.add(button)
                }
            }
            return super.getMediaButtons(session, playerCommands, filtered.build(), showPauseButton)
        }
    }

    private fun createForwardingPlayer(): KittyTuneForwardingPlayer {
        return KittyTuneForwardingPlayer(MusicManager.player).also {
            currentForwardingPlayer = it
        }
    }

    inner class KittyTuneForwardingPlayer(delegate: Player) : ForwardingPlayer(delegate) {
        private val wrappedListeners = java.util.concurrent.CopyOnWriteArrayList<Player.Listener>()
        private val listenerMap = java.util.concurrent.ConcurrentHashMap<Player.Listener, Player.Listener>()

        override fun getDuration(): Long {
            val superDuration = super.getDuration()
            if (superDuration > 0L && superDuration != C.TIME_UNSET) {
                return superDuration
            }
            val trackDuration = MusicManager.currentTrack?.actualDurationMs ?: 0L
            if (trackDuration > 0L) {
                return trackDuration
            }
            return superDuration
        }

        override fun isCurrentMediaItemSeekable(): Boolean {
            if (super.isCurrentMediaItemSeekable()) return true
            return MusicManager.currentTrack != null
        }

        override fun isCurrentMediaItemDynamic(): Boolean {
            if (MusicManager.currentTrack != null) return false
            return super.isCurrentMediaItemDynamic()
        }

        override fun isCurrentMediaItemLive(): Boolean {
            if (MusicManager.currentTrack != null) return false
            return super.isCurrentMediaItemLive()
        }

        override fun getMediaMetadata(): androidx.media3.common.MediaMetadata {
            return enrichColorOSMetadata(super.getMediaMetadata(), MusicManager.currentTrack)
        }

        override fun getCurrentMediaItem(): androidx.media3.common.MediaItem? {
            val superItem = super.getCurrentMediaItem()
            val track = MusicManager.currentTrack
            if (superItem != null) {
                if (track == null) return superItem
                val enrichedMeta = enrichColorOSMetadata(superItem.mediaMetadata, track)
                return if (enrichedMeta == superItem.mediaMetadata) {
                    superItem
                } else {
                    superItem.buildUpon().setMediaMetadata(enrichedMeta).build()
                }
            }
            if (track == null) return null
            val meta = enrichColorOSMetadata(androidx.media3.common.MediaMetadata.EMPTY, track)
            return androidx.media3.common.MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri("soundtune://track/${track.id}".toUri())
                .setMediaMetadata(meta)
                .build()
        }

        private fun enrichColorOSMetadata(
            base: androidx.media3.common.MediaMetadata,
            track: com.alananasss.kittytune.domain.Track?,
        ): androidx.media3.common.MediaMetadata {
            if (track == null) {
                val baseExtras = base.extras
                if (baseExtras != null && baseExtras.containsKey(ColorOSLyricsContract.METADATA_KEY_LYRIC_INFO)) {
                    val cleaned = Bundle(baseExtras).apply {
                        remove(ColorOSLyricsContract.METADATA_KEY_LYRIC_INFO)
                    }
                    return base.buildUpon().setExtras(cleaned).setDiscSubtitle(null).build()
                }
                return base
            }

            val title = base.title?.takeIf { it.isNotEmpty() }
                ?: track.title?.takeIf { it.isNotBlank() }
                ?: getString(R.string.untitled_track)
            val fallbackArtist = track.displayArtist.ifBlank {
                track.user?.username ?: getString(R.string.unknown_artist)
            }
            val artist = base.artist?.takeIf { it.isNotEmpty() } ?: fallbackArtist
            val subtitle = base.subtitle?.takeIf { it.isNotEmpty() } ?: artist
            val albumTitle = base.albumTitle?.takeIf { it.isNotEmpty() }
                ?: track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
            val resolvedDuration = getDuration().takeIf { it > 0L && it != C.TIME_UNSET }
                ?: base.durationMs?.takeIf { it > 0L }
                ?: track.actualDurationMs.takeIf { it > 0L }

            val snapshot = colorOsBridgeState.current
            val publishes = ColorOSIntegration.publishesLyrics(this@PlaybackService)
            val extras = Bundle().apply {
                base.extras?.let { putAll(it) }
                if (publishes) {
                    putString(
                        ColorOSLyricsContract.METADATA_KEY_OPLUS_MEDIA_CONFIG,
                        ColorOSLyricsContract.OPLUS_MEDIA_CONFIG_ENABLED,
                    )
                } else {
                    remove(ColorOSLyricsContract.METADATA_KEY_OPLUS_MEDIA_CONFIG)
                }
                if (publishes && snapshot.trackId == track.id && snapshot.payload != null) {
                    putString(ColorOSLyricsContract.METADATA_KEY_LYRIC_INFO, snapshot.payload.json)
                } else {
                    remove(ColorOSLyricsContract.METADATA_KEY_LYRIC_INFO)
                }
            }

            val builder = base.buildUpon()
                .setTitle(title)
                .setDisplayTitle(title)
                .setArtist(artist)
                .setSubtitle(subtitle)
                .setIsPlayable(true)
                .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                .setArtworkUri(base.artworkUri ?: track.fullResArtwork.toUri())
                .setExtras(extras)
                // Media3's MediaMetadata.equals() ignores Bundle contents; discSubtitle is unused by
                // MediaSessionLegacyStub / DefaultMediaNotificationProvider and guarantees every
                // lyricInfo update triggers platform MediaSession.setMetadata().
                .setDiscSubtitle("cll:${snapshot.revision}")

            if (albumTitle != null) {
                builder.setAlbumTitle(albumTitle)
            }
            if (resolvedDuration != null && resolvedDuration > 0L) {
                builder.setDurationMs(resolvedDuration)
            }
            return builder.build()
        }

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_GET_METADATA)
                .add(Player.COMMAND_PLAY_PAUSE)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA,
                Player.COMMAND_PLAY_PAUSE -> true
                else -> super.isCommandAvailable(command)
            }
        }

        override fun getPlaybackState(): Int {
            val base = super.getPlaybackState()
            return if (MusicManager.isLoadingTrack || (MusicManager.currentTrack != null && base == Player.STATE_IDLE)) {
                Player.STATE_BUFFERING
            } else {
                base
            }
        }

        override fun getPlayWhenReady(): Boolean {
            return if (MusicManager.isLoadingTrack) {
                MusicManager.playWhenReadyRequested
            } else {
                super.getPlayWhenReady()
            }
        }

        override fun isPlaying(): Boolean {
            return if (MusicManager.isLoadingTrack) {
                false
            } else {
                super.isPlaying()
            }
        }

        override fun getCurrentPosition(): Long {
            return if (MusicManager.isLoadingTrack) {
                MusicManager.pendingSeekPositionMs ?: 0L
            } else {
                super.getCurrentPosition()
            }
        }

        override fun seekTo(positionMs: Long) {
            if (MusicManager.isLoadingTrack) {
                MusicManager.pendingSeekPositionMs = positionMs
                notifyPositionDiscontinuity(positionMs)
            } else {
                super.seekTo(positionMs)
            }
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            if (MusicManager.isLoadingTrack) {
                MusicManager.pendingSeekPositionMs = positionMs
                notifyPositionDiscontinuity(positionMs)
            } else {
                super.seekTo(mediaItemIndex, positionMs)
            }
        }

        override fun play() {
            MusicManager.playWhenReadyRequested = true
            if (MusicManager.isLoadingTrack) {
                notifyLoadingStateChanged()
            } else {
                super.play()
            }
        }

        override fun pause() {
            MusicManager.playWhenReadyRequested = false
            if (MusicManager.isLoadingTrack) {
                notifyLoadingStateChanged()
            } else {
                super.pause()
            }
        }

        override fun seekToNext() { MusicManager.onNextClick?.invoke() }
        override fun seekToPrevious() { MusicManager.onPreviousClick?.invoke() }
        override fun seekToNextMediaItem() { MusicManager.onNextClick?.invoke() }
        override fun seekToPreviousMediaItem() { MusicManager.onPreviousClick?.invoke() }

        override fun addListener(listener: Player.Listener) {
            val wrapped = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    val effectiveState = if (MusicManager.isLoadingTrack || (MusicManager.currentTrack != null && playbackState == Player.STATE_IDLE)) {
                        Player.STATE_BUFFERING
                    } else {
                        playbackState
                    }
                    listener.onPlaybackStateChanged(effectiveState)
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    val effective = if (MusicManager.isLoadingTrack) MusicManager.playWhenReadyRequested else playWhenReady
                    listener.onPlayWhenReadyChanged(effective, reason)
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val effective = if (MusicManager.isLoadingTrack) false else isPlaying
                    listener.onIsPlayingChanged(effective)
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    listener.onMediaItemTransition(mediaItem, reason)
                }

                override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                    listener.onTimelineChanged(timeline, reason)
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    listener.onEvents(this@KittyTuneForwardingPlayer, events)
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    listener.onPositionDiscontinuity(oldPosition, newPosition, reason)
                }

                override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                    listener.onMediaMetadataChanged(getMediaMetadata())
                }

                override fun onPlaylistMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                    listener.onPlaylistMetadataChanged(mediaMetadata)
                }

                override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                    listener.onPlaybackParametersChanged(playbackParameters)
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    listener.onRepeatModeChanged(repeatMode)
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    listener.onShuffleModeEnabledChanged(shuffleModeEnabled)
                }

                override fun onAudioAttributesChanged(audioAttributes: androidx.media3.common.AudioAttributes) {
                    listener.onAudioAttributesChanged(audioAttributes)
                }

                override fun onDeviceInfoChanged(deviceInfo: androidx.media3.common.DeviceInfo) {
                    listener.onDeviceInfoChanged(deviceInfo)
                }

                override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
                    listener.onDeviceVolumeChanged(volume, muted)
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    listener.onAvailableCommandsChanged(getAvailableCommands())
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    listener.onPlayerError(error)
                }

                override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
                    listener.onPlayerErrorChanged(error)
                }

                override fun onIsLoadingChanged(isLoading: Boolean) {
                    listener.onIsLoadingChanged(isLoading)
                }

                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    listener.onTracksChanged(tracks)
                }

                override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
                    listener.onSeekBackIncrementChanged(seekBackIncrementMs)
                }

                override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
                    listener.onSeekForwardIncrementChanged(seekForwardIncrementMs)
                }

                override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
                    listener.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
                }
            }
            listenerMap[listener] = wrapped
            wrappedListeners.add(wrapped)
            super.addListener(wrapped)
        }

        override fun removeListener(listener: Player.Listener) {
            val wrapped = listenerMap.remove(listener) ?: listener
            wrappedListeners.remove(wrapped)
            super.removeListener(wrapped)
        }

        fun notifyMediaMetadataChanged() {
            val meta = getMediaMetadata()
            for (l in wrappedListeners) {
                try {
                    l.onMediaMetadataChanged(meta)
                } catch (_: Exception) {}
            }
        }

        fun notifyLoadingStateChanged() {
            val state = getPlaybackState()
            val pwr = getPlayWhenReady()
            val playing = isPlaying
            for (l in wrappedListeners) {
                try {
                    l.onPlaybackStateChanged(state)
                    l.onPlayWhenReadyChanged(pwr, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    l.onIsPlayingChanged(playing)
                } catch (_: Exception) {}
            }
        }

        private fun notifyPositionDiscontinuity(positionMs: Long) {
            val oldPos = Player.PositionInfo(null, 0, null, null, 0, 0L, 0L, 0, 0)
            val newPos = Player.PositionInfo(null, 0, null, null, 0, positionMs, positionMs, 0, 0)
            for (l in wrappedListeners) {
                try {
                    l.onPositionDiscontinuity(oldPos, newPos, Player.DISCONTINUITY_REASON_SEEK)
                } catch (_: Exception) {}
            }
        }
    }

    override fun onDestroy() {
        setRemoteWakeLock(false)
        wearPositionSyncJob?.cancel()
        wearPositionSyncJob = null
        volumeReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Throwable) {}
            volumeReceiver = null
        }
        com.alananasss.kittytune.wear.WearableStatePublisher.publishStoppedState(this)
        com.alananasss.kittytune.wear.WearableStatePublisher.stopDesktopObserver()
        closeDiscordRpc()
        automotiveLyricsJob?.cancel()
        colorOsBgLyricsJob?.cancel()
        colorOsBgLyricsJob = null
        colorOsBridgeState.clear()
        // Release everything registered in onCreate: the player listener, the session-keeping
        // controller, and the service scope. Without this, every service recreation stacked a
        // new listener/collector pair on the singletons, progressively amplifying each player
        // event into duplicated widget updates, notifications and Discord RPC calls.
        serviceListener?.let { MusicManager.player.removeListener(it) }
        mediaController?.release()
        mediaController = null
        serviceScope.cancel()
        MusicManager.setAndroidAutoProjected(false)
        AchievementManager.flushPendingWrites()
        librarySessionCallback?.release()
        mediaSession?.run { release(); mediaSession = null }
        super.onDestroy()
    }
}
