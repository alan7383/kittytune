package com.alananasss.kittytune.data

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.AudioEffectsState
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.audio.EightDAudioProcessor
import com.alananasss.kittytune.ui.player.audio.FxAudioProcessor
import com.alananasss.kittytune.ui.player.audio.ReverbAudioProcessor
import com.alananasss.kittytune.ui.player.audio.EarrapeAudioProcessor
import com.alananasss.kittytune.ui.player.audio.MonoAudioProcessor
import com.alananasss.kittytune.audio.normalization.NormalizingAudioRenderer
import com.alananasss.kittytune.audio.normalization.SafetyLimiterProcessor
import com.alananasss.kittytune.audio.normalization.TrackNormalizerProcessor
import com.alananasss.kittytune.ui.player.audio.VintageMp3AudioProcessor
import com.alananasss.kittytune.ui.player.audio.VocalRemoverAudioProcessor
import com.alananasss.kittytune.ui.player.audio.VocalBoostAudioProcessor
import com.alananasss.kittytune.ui.player.audio.FlangerAudioProcessor
import com.alananasss.kittytune.ui.player.audio.PartyNextDoorAudioProcessor
import com.alananasss.kittytune.ui.player.audio.SuperWideAudioProcessor
import com.alananasss.kittytune.ui.player.audio.VinylLoFiAudioProcessor
import com.alananasss.kittytune.ui.player.audio.PhaserAudioProcessor
import com.alananasss.kittytune.ui.player.audio.MegaphoneRadioAudioProcessor
import com.alananasss.kittytune.ui.player.audio.RobotVocoderAudioProcessor
import com.alananasss.kittytune.ui.player.audio.ChorusAudioProcessor
import com.alananasss.kittytune.ui.player.audio.UnderwaterAudioProcessor
import com.alananasss.kittytune.ui.player.audio.TranceGateAudioProcessor
import com.alananasss.kittytune.ui.player.audio.PingPongDelayAudioProcessor
import com.alananasss.kittytune.ui.player.audio.ChiptuneAudioProcessor
import com.alananasss.kittytune.ui.player.audio.ShimmerReverbAudioProcessor
import com.alananasss.kittytune.ui.player.audio.RotarySpeakerAudioProcessor
import com.alananasss.kittytune.ui.player.audio.TapeSaturationAudioProcessor
import com.alananasss.kittytune.ui.player.audio.SubOctaverAudioProcessor
import com.alananasss.kittytune.ui.player.audio.EmptyMallAudioProcessor
import com.alananasss.kittytune.ui.player.audio.GramophoneAudioProcessor
import com.alananasss.kittytune.ui.player.audio.ReverseEchoAudioProcessor
import com.alananasss.kittytune.ui.player.audio.StadiumAudioProcessor
import com.alananasss.kittytune.ui.player.audio.CassetteWalkmanAudioProcessor
import com.alananasss.kittytune.ui.player.audio.AsmrVocalAudioProcessor
import com.alananasss.kittytune.ui.player.audio.NightDriveAudioProcessor
import com.alananasss.kittytune.ui.player.EqualizerState
import com.alananasss.kittytune.ui.player.audio.EqualizerAudioProcessor
import com.alananasss.kittytune.ui.player.audio.FxDeck
import com.alananasss.kittytune.audio.ai.AiDetectionAudioProcessor
import com.alananasss.kittytune.audio.ai.AiDetectionManager
import com.alananasss.kittytune.audio.silence.SilenceDetectorAudioProcessor
import com.alananasss.kittytune.audio.usb.UsbAudioManager
import com.alananasss.kittytune.audio.usb.BitPerfectContainerAudioProcessor
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.trustedAnchorMs
import com.alananasss.kittytune.data.local.trustedAnchorNear
import android.os.HandlerThread
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal data class CrossfadePlayback(val id: Long, val incomingTrack: PlaybackTrackKey?, val progress: Float = 0f)

object MusicManager {

    private var appContext: Context? = null

    private const val CROSSFADE_REQUEST_TIMEOUT_MS = 5_000L
    private const val CROSSFADE_STALL_TIMEOUT_MS = 10_000L
    private const val DRIFT_CHECK_STEPS = 16
    private const val PHASE_LOCK_READY_TIMEOUT_MS = 3_000L
    private const val PHASE_LOCK_SETTLE_TIMEOUT_MS = 800L
    private const val PHASE_LOCK_MAX_SEEKS = 1

    private const val MIN_MELT_SPEED = 0.35f

    private var _player1: ExoPlayer? = null
    private var _player2: ExoPlayer? = null
    private var activePlayerIndex = 1

    var lastPlayer: ExoPlayer? = null
    val onPlayerSwappedFlow = MutableStateFlow(0)

    private val _isCrossfadingOut = MutableStateFlow(false)
    val isCrossfadingOutFlow = _isCrossfadingOut.asStateFlow()

    var isCrossfadingOut: Boolean
        get() = _isCrossfadingOut.value
        set(value) {
            _isCrossfadingOut.value = value
            if (!value) {
                crossfadeRequestWatchdog?.cancel()
                crossfadeRequestWatchdog = null
            }
        }

    private var crossfadeRequestWatchdog: Job? = null
    private var fadingPlayer: ExoPlayer? = null

    @Volatile
    var pendingTransitionStyle: com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle? = null

    @Volatile
    var pendingTransitionDurationMs: Long? = null

    @Volatile
    var pendingTransitionPair: Pair<Long, Long>? = null

    @Volatile
    var pendingPairPlan: com.alananasss.kittytune.audio.automix.TransitionPlan? = null

    private var transitionSeq = 0L
    private var crossfadeJob: Job? = null
    private val crossfadeLimiters = mutableSetOf<SafetyLimiterProcessor>()
    private val crossfadeLimiterJobs = mutableListOf<Job>()
    private val _crossfadePlayback = MutableStateFlow<CrossfadePlayback?>(null)
    internal val crossfadePlayback = _crossfadePlayback.asStateFlow()

    fun isTransitionRunning(): Boolean = _crossfadePlayback.value != null

    private var activeCrossfadeIncoming: ExoPlayer? = null
    private var activeCrossfadeOutgoing: ExoPlayer? = null

    private val bitPerfectBlocksResample: Boolean
        get() = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()

    @Volatile
    private var sinkReconfigurePending: Boolean = false

    @Volatile
    var isReconfiguringSink: Boolean = false
        private set

    private var lastEffectsState: AudioEffectsState? = null

    fun cancelCrossfade() {
        crossfadeRequestWatchdog?.cancel()
        crossfadeRequestWatchdog = null
        transitionSeq++
        val cancelSeq = transitionSeq
        crossfadeJob?.cancel()
        crossfadeJob = null
        val incoming = activeCrossfadeIncoming
        val inactive = if (activePlayerIndex == 1) _player2 else _player1
        val outgoing = activeCrossfadeOutgoing ?: inactive
        seamPrepareJob?.cancel()
        seamPrepareJob = null
        cancelSilentPreroll()
        prebuffered = null
        try {
            outgoing?.volume = 0f
            outgoing?.playWhenReady = false
            outgoing?.stop()
            outgoing?.clearMediaItems()
        } catch (_: Exception) {}
        try { seamPrerenderProcessors.forEach { it.clearSeam() } } catch (_: Exception) {}
        try { signalsmithProcessors.forEach { it.clearReleaseOverride() } } catch (_: Exception) {}
        try { mixDspProcessors.forEach { it.automation = null } } catch (_: Exception) {}
        try { transitionEffectsProcessors.forEach { it.resetTail() } } catch (_: Exception) {}
        try { beatLoopProcessors.forEach { it.disarm() } } catch (_: Exception) {}
        com.alananasss.kittytune.audio.automix.AutomixManager.setLiveMixBadge(null)
        try {
            val incomingDeck = incoming
            if (incomingDeck != null) {
                val startVol = incomingDeck.volume
                if (startVol < 0.99f && !bitPerfectBlocksResample) {
                    scope.launch {
                        try {
                            val steps = 6
                            for (s in 1..steps) {
                                if (transitionSeq != cancelSeq) return@launch
                                if (bitPerfectBlocksResample) {
                                    incomingDeck.volume = 1f
                                    return@launch
                                }
                                val t = s.toFloat() / steps
                                incomingDeck.volume = startVol + (1f - startVol) * (t * t * (3f - 2f * t))
                                if (s < steps) delay(16L)
                            }
                            if (transitionSeq == cancelSeq) incomingDeck.volume = 1f
                        } catch (_: Exception) {}
                    }
                } else {
                    incomingDeck.volume = 1f
                }
            }
            val resetParams = requestedPlaybackParameters(PlaybackParameters.DEFAULT)
            incoming?.playbackParameters = resetParams
            outgoing?.playbackParameters = resetParams
        } catch (_: Exception) {}
        clearStagedTransition()
        clearMixPlayback()
        updateRainPlayback()
    }

    private fun clearStagedTransition() {
        pendingTransitionStyle = null
        pendingTransitionPair = null
        pendingTransitionDurationMs = null
        pendingPairPlan = null
    }

    private fun clearMixPlayback() {
        activeCrossfadeIncoming = null
        activeCrossfadeOutgoing = null
        fadingPlayer = null
        mixDspProcessors.forEach {
            it.automation = null
            it.midDuckGain = 1f
        }
        normalizerProcessors.forEach { it.setMeteringFrozen(false) }
        automixDuckProcessors.forEach { it.resetGain() }
        mixSweepProcessors.forEach { it.resetSweep() }
        beatLoopProcessors.forEach { it.disarm() }
        transitionEffectsProcessors.forEach { it.resetTail() }
        com.alananasss.kittytune.audio.automix.AutomixManager.setMixProgress(0f)
        crossfadeLimiterJobs.forEach { it.cancel() }
        crossfadeLimiterJobs.clear()
        crossfadeLimiters.forEach { runCatching { it.setEnabled(false) } }
        crossfadeLimiters.clear()
        setGlobalStemLevels(1.0f, 1.0f, 1.0f)
        com.alananasss.kittytune.audio.automix.AutomixManager.setLiveMixBadge(null)
        com.alananasss.kittytune.audio.automix.AutomixManager.setIsAutomixing(false)
        com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
        _crossfadePlayback.value = null
        isCrossfadingOut = false
        applySkipSilenceSettings()
    }

    private suspend fun rampPlayerVolume(player: Player, target: Float) {
        val start = player.volume
        if (kotlin.math.abs(start - target) < 0.01f) {
            player.volume = target
            return
        }
        val steps = 6
        for (s in 1..steps) {
            val t = s.toFloat() / steps
            val eased = t * t * (3f - 2f * t)
            player.volume = start + (target - start) * eased
            if (s < steps) delay(16L)
        }
        player.volume = target
    }

    fun beginCrossfadeRequest() {
        isCrossfadingOut = true
        val seqAtRequest = transitionSeq
        crossfadeRequestWatchdog?.cancel()
        crossfadeRequestWatchdog = scope.launch {
            delay(CROSSFADE_REQUEST_TIMEOUT_MS)
            if (transitionSeq == seqAtRequest && !isTransitionRunning() && _isCrossfadingOut.value) {
                Log.w(
                    "MusicManager",
                    "Crossfade request timed out after ${CROSSFADE_REQUEST_TIMEOUT_MS}ms without a transition; clearing latch"
                )
                _isCrossfadingOut.value = false
                val active = try { player } catch (_: Exception) { null }
                if (active != null && (active.playbackState == Player.STATE_ENDED || (active.duration > 0L && active.currentPosition >= active.duration - 200L))) {
                    Log.i("MusicManager", "Active player reached end of track during request timeout; triggering watchdog recovery")
                    onCrossfadeWatchdogRecovery?.invoke() ?: onNextClick?.invoke()
                }
            }
            crossfadeRequestWatchdog = null
        }
    }

    private var exoPlayerFactory: ((Int) -> ExoPlayer)? = null

    var exportDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null
        private set

    val player: ExoPlayer
        get() = if (activePlayerIndex == 1) _player1!! else getOrInitPlayer2()

    private fun getOrInitPlayer2(): ExoPlayer {
        if (_player2 == null) {
            _player2 = exoPlayerFactory?.invoke(1)
            _player2?.setSeekParameters(SeekParameters.EXACT)
            _player2?.addListener(createPlayerListener(1))
            _player2?.setPreferredAudioDevice(UsbAudioManager.preferredAudioDeviceForPlayback())
            if (alarmRouting) _player2?.let(::applyAlarmRouting)
            applySkipSilenceSettings()
        }
        return _player2!!
    }

    private val _currentTrackFlow = MutableStateFlow<Track?>(null)
    val currentTrackFlow = _currentTrackFlow.asStateFlow()

    var currentTrack: Track?
        get() = _currentTrackFlow.value
        set(value) {
            _currentTrackFlow.value = value
        }

    val isLoadingTrackFlow = MutableStateFlow(false)
    var isLoadingTrack: Boolean
        get() = isLoadingTrackFlow.value
        set(value) {
            isLoadingTrackFlow.value = value
        }

    val playWhenReadyRequestedFlow = MutableStateFlow(true)
    var playWhenReadyRequested: Boolean
        get() = playWhenReadyRequestedFlow.value
        set(value) {
            playWhenReadyRequestedFlow.value = value
            if (!value) {
                try {
                    _player1?.playWhenReady = false
                    _player1?.pause()
                    _player2?.playWhenReady = false
                    _player2?.pause()
                } catch (_: Exception) {}
            }
        }
    var pendingSeekPositionMs: Long? = null

    private val drmTokenCache = ConcurrentHashMap<Long, DrmAuthorization>()

    fun putDrmToken(trackId: Long, token: String, transcodingUrl: String? = null) {
        drmTokenCache[trackId] = appContext?.let { StreamResolver.drmAuthorization(it, token, transcodingUrl) }
            ?: DrmAuthorization(token)
    }

    fun getDrmToken(trackId: Long): String? = drmTokenCache[trackId]?.token

    fun clearDrmToken(trackId: Long) {
        drmTokenCache.remove(trackId)
    }

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusPreferences: PlayerPreferences? = null
    private var audioFocusPreferenceJob: Job? = null
    private var hasAudioFocus = false
    private var androidAutoProjected = false
    private var playersPausedForFocus = emptyList<ExoPlayer>()

    private fun shouldManageAudioFocus(): Boolean =
        alarmRouting || androidAutoProjected || audioFocusPreferences?.getPauseOnAudioFocusLoss() == true

    private var alarmRouting = false

    fun setAlarmRouting(enabled: Boolean) {
        if (alarmRouting == enabled) return
        alarmRouting = enabled
        listOfNotNull(_player1, _player2).forEach(::applyAlarmRouting)
        if (!enabled) abandonAudioFocus()
        updateAudioFocus()
    }

    private fun applyAlarmRouting(deck: ExoPlayer) {
        deck.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(if (alarmRouting) C.USAGE_ALARM else C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            false,
        )
        deck.setHandleAudioBecomingNoisy(!alarmRouting)
        deck.setPreferredAudioDevice(if (alarmRouting) null else UsbAudioManager.preferredAudioDeviceForPlayback())
    }

    val isAudible: Boolean get() = _player1 != null && player.isPlaying && player.currentPosition > 0

    val isQueueOver: Boolean get() = _player1 != null && !isLoadingTrack && player.playbackState == Player.STATE_ENDED

    fun pauseIfPlaying() {
        if (listOfNotNull(_player1, _player2).any { it.playWhenReady }) playWhenReadyRequested = false
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (alarmRouting || !hasAudioFocus || !shouldManageAudioFocus()) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                cancelSilentPreroll()
                playersPausedForFocus = emptyList()
                playWhenReadyRequested = false
                try {
                    _player1?.pause()
                    _player2?.pause()
                } catch (_: Exception) {}
                abandonAudioFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                cancelSilentPreroll()
                val playing = listOfNotNull(_player1, _player2).filter { it.playWhenReady }
                playersPausedForFocus = (playersPausedForFocus + playing).distinct()
                playing.forEach { it.pause() }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val resumePlayers = playersPausedForFocus
                playersPausedForFocus = emptyList()
                resumePlayers.filter { it === _player1 || it === _player2 }
                    .filter { it.playbackState == Player.STATE_READY || it.playbackState == Player.STATE_BUFFERING }
                    .forEach { it.play() }
                updateAudioFocus()
            }
        }
    }

    private fun updateAudioFocus() {
        if (!shouldManageAudioFocus()) {
            playersPausedForFocus = emptyList()
            abandonAudioFocus()
            return
        }
        if (playersPausedForFocus.isNotEmpty()) return
        val wantsFocus = listOfNotNull(_player1, _player2).any {
            it.playWhenReady && (it.playbackState == Player.STATE_BUFFERING || it.playbackState == Player.STATE_READY)
        }
        if (wantsFocus) {
            requestAudioFocus()
        } else {
            abandonAudioFocus()
        }
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val am = audioManager ?: return
        val request = audioFocusRequest ?: return
        hasAudioFocus = am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun setAndroidAutoProjected(projected: Boolean) {
        if (androidAutoProjected == projected) return
        androidAutoProjected = projected
        updateAudioFocus()
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        hasAudioFocus = false
        audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
    }

    fun applySkipSilenceSettings() {
        val ctx = appContext ?: return
        val prefs = PlayerPreferences(ctx)
        val skipSilence = prefs.getSkipSilence()
        val mixProtectsSilence = isCrossfadingOut || isTransitionRunning() || activePrerollTrackKey != null
        val instant = skipSilence && prefs.getInstantSkipSilence() && !bitPerfectBlocksResample && !mixProtectsSilence
        instantSilenceSkipEnabled = instant
        val effectiveSkipSilence = skipSilence && !bitPerfectBlocksResample && !mixProtectsSilence
        try {
            _player1?.let { p -> if (p.skipSilenceEnabled != effectiveSkipSilence) p.skipSilenceEnabled = effectiveSkipSilence }
            _player2?.let { p -> if (p.skipSilenceEnabled != effectiveSkipSilence) p.skipSilenceEnabled = effectiveSkipSilence }
        } catch (_: Exception) {}
        silenceDetectorProcessors.forEach { proc ->
            proc.instantModeEnabled = instant
            if (!instant) proc.resetTracking()
        }
        if (!instant) silenceSkipJob?.cancel()
    }

    private fun handleLongSilenceDetected() {
        if (!instantSilenceSkipEnabled) return
        if (silenceSkipJob?.isActive == true) return
        silenceSkipJob = scope.launch {
            delay(200)
            performInstantSilenceSkip()
        }
    }

    private suspend fun performInstantSilenceSkip() {
        val p = try { player } catch (_: Exception) { return }
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return
        isSilenceSkipping = true
        try {
            var hops = 0
            val silenceProcessor = silenceDetectorProcessors.getOrNull(if (activePlayerIndex == 1) 0 else 1) ?: return
            while (kotlin.coroutines.coroutineContext.isActive && instantSilenceSkipEnabled && silenceProcessor.isCurrentlySilent()) {
                val current = p.currentPosition
                val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)
                if (target <= current) break
                silenceProcessor.resetTracking()
                p.seekTo(target)
                hops++
                if (hops >= INSTANT_SILENCE_SKIP_MAX_HOPS || target >= duration - 500) break
                delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
            }
            if (hops > 0) {
                Log.i("MusicManager", "Instant silence skip: jumped $hops times")
            }
        } finally {
            isSilenceSkipping = false
        }
    }

    private fun registerPlaybackDeviceCallbacks(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                val hasBluetooth = addedDevices?.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                } == true
                if (!hasBluetooth) return
                val prefs = PlayerPreferences(context)
                if (!prefs.getResumeOnBluetoothConnect()) return
                try {
                    val p = player
                    if (p.playbackState == Player.STATE_READY && !p.isPlaying) {
                        p.play()
                    }
                } catch (_: Exception) {}
            }
        }
        audioDeviceCallback = callback
        am.registerAudioDeviceCallback(callback, null)

        if (mVolumeChangeReceiver == null) {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: android.content.Intent?) {
                    handleVolumeChanged(ctx ?: context)
                }
            }
            mVolumeChangeReceiver = receiver
            try {
                context.registerReceiver(
                    receiver,
                    android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION")
                )
            } catch (_: Exception) {}
        }
    }

    private fun handleVolumeChanged(context: Context) {
        val prefs = PlayerPreferences(context)
        if (!prefs.getPauseOnMute()) {
            wasPlayingBeforeMute = false
            return
        }
        val am = audioManager ?: return
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val p = player
            if (max > 0 && current == 0) {
                if (p.isPlaying) {
                    wasPlayingBeforeMute = true
                    p.pause()
                }
            } else if (current > 0 && wasPlayingBeforeMute) {
                wasPlayingBeforeMute = false
                if (prefs.getResumeOnUnmute() && p.playbackState == Player.STATE_READY) {
                    p.play()
                }
            }
        } catch (_: Exception) {}
    }

    private var mVolumeChangeReceiver: android.content.BroadcastReceiver? = null

    private val _contextFlow = MutableStateFlow<PlaybackContext?>(null)
    val contextFlow = _contextFlow.asStateFlow()

    fun updateContext(context: PlaybackContext?) {
        _contextFlow.value = context
    }

    private val _trackUpdatedFlow = MutableSharedFlow<Track>(extraBufferCapacity = 1)
    val trackUpdatedFlow = _trackUpdatedFlow.asSharedFlow()

    private val _trackDeletedFlow = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    val trackDeletedFlow = _trackDeletedFlow.asSharedFlow()

    private val _playlistDeletedFlow = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val playlistDeletedFlow = _playlistDeletedFlow.asSharedFlow()

    val currentLyricsFlow = MutableStateFlow<List<com.alananasss.kittytune.ui.player.lyrics.LyricLine>>(emptyList())
    @Volatile var lyricsOffsetMs: Long = 0L

    val currentAudioFormatFlow = MutableStateFlow<androidx.media3.common.Format?>(null)

    fun updateTrackMetadata(updatedTrack: Track) {
        if (currentTrack?.id == updatedTrack.id) {
            currentTrack = updatedTrack
            val title = updatedTrack.title ?: "Unknown"
            val artist = updatedTrack.displayArtist.ifBlank { updatedTrack.user?.username ?: "Unknown" }
            val albumTitle = updatedTrack.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: updatedTrack.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
            try {
                player.currentMediaItem?.let { currentMediaItem ->
                    val mediaMetadata = currentMediaItem.mediaMetadata.buildUpon()
                        .setTitle(title)
                        .setDisplayTitle(title)
                        .setArtist(artist)
                        .setSubtitle(artist)
                        .setIsPlayable(true)
                        .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                        .apply {
                            if (updatedTrack.artworkUrl != null) {
                                setArtworkUri(android.net.Uri.parse(updatedTrack.artworkUrl))
                            }
                            if (albumTitle != null) {
                                setAlbumTitle(albumTitle)
                            }
                            if (updatedTrack.actualDurationMs > 0L) {
                                setDurationMs(updatedTrack.actualDurationMs)
                            }
                        }
                        .build()
                    val updatedMediaItem = currentMediaItem.buildUpon()
                        .setMediaMetadata(mediaMetadata)
                        .build()
                    player.replaceMediaItem(player.currentMediaItemIndex, updatedMediaItem)
                }
            } catch (_: Exception) {}
        }
        _trackUpdatedFlow.tryEmit(updatedTrack)
    }

    fun updateArtwork(request: MediaItem, bytes: ByteArray) {
        for (deck in listOfNotNull(_player1, _player2)) {
            for (index in 0 until deck.mediaItemCount) {
                val item = deck.getMediaItemAt(index)
                if (item !== request) continue
                val metadata = item.mediaMetadata.buildUpon()
                    .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                deck.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
            }
        }
    }

    fun notifyTrackDeleted(trackId: Long) {
        _trackDeletedFlow.tryEmit(trackId)
    }

    fun notifyPlaylistDeleted(playlistId: Long) {
        _playlistDeletedFlow.tryEmit(playlistId)
    }

    var onTrackChange: ((Track) -> Unit)? = null

    private var preloadedTrack: Track? = null

    internal fun retainsDownloadedTrack(trackId: Long): Boolean = listOfNotNull(_player1, _player2).any { deck ->
        (0 until deck.mediaItemCount).any { index ->
            deck.getMediaItemAt(index).mediaId.removePrefix("yt_").toLongOrNull() == trackId
        }
    }

    private val aiDetectionProcessors = listOf(AiDetectionAudioProcessor(), AiDetectionAudioProcessor())
    private val fxDecks = listOf(FxDeck(), FxDeck())
    private val eightDProcessors = fxDecks.map { it.eightD }
    private val fxProcessors = fxDecks.map { it.fx }
    private val reverbProcessors = fxDecks.map { it.reverb }
    private val earrapeProcessors = fxDecks.map { it.earrape }
    private val monoProcessors = fxDecks.map { it.mono }
    private val normalizerProcessors = listOf(TrackNormalizerProcessor(), TrackNormalizerProcessor())
    private val safetyLimiterProcessors = listOf(SafetyLimiterProcessor(), SafetyLimiterProcessor())
    private val vintageMp3Processors = fxDecks.map { it.vintageMp3 }
    private val vocalRemoverProcessors = fxDecks.map { it.vocalRemover }
    private val vocalBoostProcessors = fxDecks.map { it.vocalBoost }
    private val flangerProcessors = fxDecks.map { it.flanger }
    private val partyNextDoorProcessors = fxDecks.map { it.partyNextDoor }
    private val superWideProcessors = fxDecks.map { it.superWide }
    private val vinylLoFiProcessors = fxDecks.map { it.vinylLoFi }
    private val phaserProcessors = fxDecks.map { it.phaser }
    private val megaphoneProcessors = fxDecks.map { it.megaphone }
    private val robotVocoderProcessors = fxDecks.map { it.robotVocoder }
    private val chorusProcessors = fxDecks.map { it.chorus }
    private val underwaterProcessors = fxDecks.map { it.underwater }
    private val tranceGateProcessors = fxDecks.map { it.tranceGate }
    private val pingPongDelayProcessors = fxDecks.map { it.pingPongDelay }
    private val chiptuneProcessors = fxDecks.map { it.chiptune }
    private val shimmerReverbProcessors = fxDecks.map { it.shimmerReverb }
    private val rotarySpeakerProcessors = fxDecks.map { it.rotarySpeaker }
    private val tapeSaturationProcessors = fxDecks.map { it.tapeSaturation }
    private val subOctaverProcessors = fxDecks.map { it.subOctaver }
    private val emptyMallProcessors = fxDecks.map { it.emptyMall }
    private val gramophoneProcessors = fxDecks.map { it.gramophone }
    private val reverseEchoProcessors = fxDecks.map { it.reverseEcho }
    private val stadiumProcessors = fxDecks.map { it.stadium }
    private val cassetteWalkmanProcessors = fxDecks.map { it.cassetteWalkman }
    private val asmrVocalProcessors = fxDecks.map { it.asmrVocal }
    private val nightDriveProcessors = fxDecks.map { it.nightDrive }
    private val equalizerProcessors = fxDecks.map { it.equalizer }
    private val automixDuckProcessors = listOf(
        com.alananasss.kittytune.audio.automix.AutomixDuckAudioProcessor(),
        com.alananasss.kittytune.audio.automix.AutomixDuckAudioProcessor()
    )
    private val mixSweepProcessors = listOf(
        com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor(),
        com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor()
    )
    private val beatLoopProcessors = listOf(
        com.alananasss.kittytune.audio.automix.BeatLoopAudioProcessor(),
        com.alananasss.kittytune.audio.automix.BeatLoopAudioProcessor()
    )
    private val transitionEffectsProcessors = listOf(
        com.alananasss.kittytune.audio.automix.TransitionEffectsAudioProcessor(),
        com.alananasss.kittytune.audio.automix.TransitionEffectsAudioProcessor()
    )
    private val mixDspProcessors = listOf(
        com.alananasss.kittytune.audio.automix.MixDspProcessor(),
        com.alananasss.kittytune.audio.automix.MixDspProcessor()
    )
    private val seamPrerenderProcessors = listOf(
        com.alananasss.kittytune.audio.automix.PrerenderedSeamAudioProcessor(),
        com.alananasss.kittytune.audio.automix.PrerenderedSeamAudioProcessor()
    )
    private val signalsmithProcessors = listOf(
        com.alananasss.kittytune.audio.automix.SignalsmithStretchProcessor(),
        com.alananasss.kittytune.audio.automix.SignalsmithStretchProcessor()
    )
    private val djStemProcessors = listOf(
        com.alananasss.kittytune.audio.automix.DjStemAudioProcessor(),
        com.alananasss.kittytune.audio.automix.DjStemAudioProcessor()
    )
    private var hapticProcessors: List<com.alananasss.kittytune.audio.haptics.HapticAudioProcessor>? = null

    private val liveBeatTrackers = List(2) { com.alananasss.kittytune.audio.beat.LiveBeatTracker() }
    private val liveBeatProcessors = liveBeatTrackers.map { com.alananasss.kittytune.audio.beat.LiveBeatAudioProcessor(it) }

    val liveBeat: com.alananasss.kittytune.audio.beat.LiveBeatTracker
        get() = liveBeatTrackers[if (activePlayerIndex == 1) 0 else 1]

    private val silenceDetectorProcessors = listOf(
        SilenceDetectorAudioProcessor { handleLongSilenceDetected() },
        SilenceDetectorAudioProcessor { handleLongSilenceDetected() }
    )

    private var instantSilenceSkipEnabled = false
    private var silenceSkipJob: Job? = null
    private var isSilenceSkipping = false

    private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L
    private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L
    private const val INSTANT_SILENCE_SKIP_MAX_HOPS = 80

    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var wasPlayingBeforeMute: Boolean = false

    var onNextClick: (() -> Unit)? = null

    var onCrossfadeWatchdogRecovery: (() -> Unit)? = null

    var onAutomixAdvance: ((playedFraction: Float) -> Unit)? = null
    var onPreviousClick: (() -> Unit)? = null
    var onShuffleClick: (() -> Unit)? = null
    var onRepeatClick: (() -> Unit)? = null

    var shuffleState: (() -> Boolean)? = null
    var repeatState: (() -> String)? = null
    private var rainPlayer: RainPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun pause() {
        try {
            _player1?.pause()
            _player2?.pause()
        } catch (_: Exception) {}
    }

    fun init(context: Context) {
        if (_player1 != null) return

        appContext = context.applicationContext
        val playerPrefs = PlayerPreferences(appContext!!)

        com.alananasss.kittytune.audio.normalization.LoudnessStore.init(context)
        AiDetectionManager.init(appContext!!)
        com.alananasss.kittytune.audio.automix.AutomixManager.init(context)
        
        UsbAudioManager.init(appContext!!, playerPrefs)
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        UsbAudioManager.onUsbDacDisconnectedWhileActive = {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                pause()
            } else {
                mainHandler.post { pause() }
            }
        }
        UsbAudioManager.onReconfigureRequested = { reconfigureActiveSink() }
        UsbAudioManager.onPreferredDeviceChanged = { dac ->
            val apply = {
                if (!alarmRouting) try {
                    _player1?.setPreferredAudioDevice(dac)
                    _player2?.setPreferredAudioDevice(dac)
                } catch (e: Exception) {
                    Log.w("MusicManager", "Failed updating preferred audio device", e)
                }
            }
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                apply()
            } else {
                mainHandler.post { apply() }
            }
        }

        scope.launch {
            var lastBitPerfect = false
            UsbAudioManager.isEffectsSuspendedByBitPerfect.collect { suspended ->
                if (suspended && !lastBitPerfect) {
                    if (isTransitionRunning()) {
                        Log.i("MusicManager", "Bit-Perfect engaged mid-crossfade: cancelling the automix transition")
                        try { cancelCrossfade() } catch (_: Exception) {}
                    }
                    try {
                        _player1?.playbackParameters = PlaybackParameters(1f, 1f)
                        _player2?.playbackParameters = PlaybackParameters(1f, 1f)
                        _player1?.volume = 1f
                        _player2?.volume = 1f
                    } catch (_: Exception) {}
                    try { rainPlayer?.setEnabled(false) } catch (_: Exception) {}
                    try { updateRainPlayback() } catch (_: Exception) {}
                    try { applySkipSilenceSettings() } catch (_: Exception) {}
                } else if (!suspended && lastBitPerfect) {
                    lastEffectsState?.let { state ->
                        try { applyEffects(state) } catch (_: Exception) {}
                    }
                    try { applySkipSilenceSettings() } catch (_: Exception) {}
                }
                lastBitPerfect = suspended
            }
        }

        registerPlaybackDeviceCallbacks(appContext!!)
        applySkipSilenceSettings()
        
        val haptics = listOf(
            com.alananasss.kittytune.audio.haptics.HapticAudioProcessor(appContext!!),
            com.alananasss.kittytune.audio.haptics.HapticAudioProcessor(appContext!!)
        )
        hapticProcessors = haptics

        rainPlayer = RainPlayer(appContext!!)

        aiDetectionProcessors.forEach { it.setPreferences(playerPrefs) }
        val lastContext = playerPrefs.getLastContext()
        _contextFlow.value = lastContext

        val tokenManager = com.alananasss.kittytune.data.TokenManager(appContext!!)
        val token = com.alananasss.kittytune.data.SessionManager.harvestStoredSession(appContext!!) ?: tokenManager.getAccessToken()
        val customUserAgent = "SoundCloud/2025.12.10-release (Android 10; Android)"

        val okHttpClient = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient().newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val urlStr = request.url.toString()
                val builder = request.newBuilder()
                val youtubeHeaders = YoutubeAudioResolver.requestHeaders(urlStr)
                if (youtubeHeaders.isNotEmpty()) {
                    youtubeHeaders.forEach { (name, value) -> builder.header(name, value) }
                } else if (request.header("User-Agent") == null) {
                    builder.header("User-Agent", customUserAgent)
                }
                chain.proceed(builder.build())
            }
            .build()

        val httpDataSourceFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(okHttpClient)
        val defaultDataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val deezerAwareDataSourceFactory = com.alananasss.kittytune.audio.providers.deezer.DeezerAudioAwareDataSourceFactory(defaultDataSourceFactory)

        val tieredCacheDataSourceFactory = com.alananasss.kittytune.data.local.ExoCacheManager
            .getPlaybackCacheFactory(context, deezerAwareDataSourceFactory)

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(tieredCacheDataSourceFactory, object : ResolvingDataSource.Resolver {
            override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                val uri = dataSpec.uri

                if (uri.scheme == "soundtune" && uri.host == "track") {
                    val trackId = uri.lastPathSegment?.toLongOrNull()

                    if (trackId != null) {
                        var streamUrl: String? = null

                        try {
                            runBlocking(Dispatchers.IO) {
                                try {
                                    val db = AppDatabase.getDatabase(context).downloadDao()
                                    val selected = currentTrack?.takeIf { it.id == trackId }
                                        ?: preloadedTrack?.takeIf { it.id == trackId }
                                    val localTrack = selected?.let { track ->
                                        db.getTrack(trackId)?.takeIf { it.matchesPlayback(track) }
                                    }
                                    val savedAudio = localTrack?.let { DownloadHealth.playablePath(context, it) }
                                    if (savedAudio != null) {
                                        streamUrl = if (savedAudio.startsWith(HlsDownload.SCHEME)) {
                                            OfflineDrmLicenses.resolve(context, savedAudio)?.url
                                        } else savedAudio
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }

                                if (streamUrl == null) {
                                    try {
                                        var trackToResolve = if (currentTrack?.id == trackId) currentTrack
                                        else if (preloadedTrack?.id == trackId) preloadedTrack
                                        else null

                                        val hasMediaInfo = trackToResolve?.media?.transcodings?.isNotEmpty() == true
                                        val needsFullTrack = trackToResolve == null ||
                                            !hasMediaInfo ||
                                            trackToResolve.title.isNullOrBlank() ||
                                            trackToResolve.user == null ||
                                            ((trackToResolve.isGoPlus || trackToResolve.isSnipped || (trackToResolve.durationMs != null && trackToResolve.durationMs in 1..45000L)) && trackToResolve.fullDuration == null)

                                        val idIsSoundCloud = trackToResolve?.isSoundCloudCatalogTrack ?: true
                                        if (needsFullTrack && trackId > 0 && idIsSoundCloud) {
                                            val api = RetrofitClient.create(context)
                                            val fetchedTrack = api.fetchTrackByIdMobile(trackId, trackToResolve?.secretToken)

                                            if (fetchedTrack != null) {
                                                trackToResolve = fetchedTrack
                                                if (currentTrack?.id == trackId) currentTrack = fetchedTrack
                                                preloadedTrack = fetchedTrack
                                            }
                                        }

                                        if (trackToResolve != null) {
                                            preloadedTrack = trackToResolve
                                            val resolved = StreamResolver.resolveStreamWithDrm(context, trackToResolve)
                                            streamUrl = resolved?.url

                                            if (resolved?.isDrmProtected == true && resolved.licenseAuthToken != null) {
                                                putDrmToken(trackId, resolved.licenseAuthToken, resolved.transcodingUrl)
                                                Log.d("MusicManager", "DRM token cached for track $trackId")
                                            } else {
                                                clearDrmToken(trackId)
                                            }
                                        }
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w("MusicManager", "Resolution cancelled or interrupted: ${t.message}")
                        }

                        val finalUrl = streamUrl
                        if (finalUrl != null) {
                            val uri = if (finalUrl.contains("://")) {
                                Uri.parse(finalUrl)
                            } else {
                                Uri.fromFile(java.io.File(finalUrl))
                            }
                            return dataSpec.buildUpon().setUri(uri).build()
                        }
                    }
                }
                return dataSpec
            }
        })

        val drmSessionManagerProvider = object : DrmSessionManagerProvider {
            override fun get(mediaItem: MediaItem): DrmSessionManager {
                val trackId = mediaItem.mediaId.toLongOrNull()
                val finalToken = trackId?.let { getDrmToken(it) }
                val configuration = mediaItem.localConfiguration
                val finalKeySetId = PlaybackSetup.offlineKey(
                    prepared = configuration?.tag === PlaybackSetup.Prepared || configuration?.tag is SoundCloudAudioRendition,
                    embedded = configuration?.drmConfiguration?.keySetId,
                ) {
                    if (trackId == null) null else try {
                        runBlocking(Dispatchers.IO) {
                            val localTrack = AppDatabase.getDatabase(context).downloadDao().getTrack(trackId)
                            OfflineDrmLicenses.resolve(context, localTrack?.localAudioPath, waitForRenewal = false)?.license?.let {
                                android.util.Base64.decode(it, android.util.Base64.NO_WRAP)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        null
                    }
                }

                if (finalKeySetId != null) {
                    val manager = DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(
                            androidx.media3.common.C.WIDEVINE_UUID,
                            FrameworkMediaDrm.DEFAULT_PROVIDER
                        )
                        .build(androidx.media3.exoplayer.drm.LocalMediaDrmCallback(ByteArray(0)))
                    manager.setMode(DefaultDrmSessionManager.MODE_PLAYBACK, finalKeySetId)
                    return manager
                } else if (finalToken != null ||
                    (mediaItem.localConfiguration?.uri?.scheme == "soundtune" &&
                        mediaItem.localConfiguration?.uri?.host == "track")) {
                    val prepared = trackId?.let { drmTokenCache[it] }
                    val callback = SoundCloudDrmCallback(
                        authorization = { trackId?.let { drmTokenCache[it] } ?: prepared }
                    )
                    return DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(
                            androidx.media3.common.C.WIDEVINE_UUID,
                            FrameworkMediaDrm.DEFAULT_PROVIDER
                        )
                        .setMultiSession(true)
                        .build(callback)
                }

                return androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider().get(mediaItem)
            }
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        this.audioManager = am
        this.audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()

        exportDataSourceFactory = resolvingDataSourceFactory
        val createExoPlayer = { index: Int ->
            ExoPlayer.Builder(context.applicationContext)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context)
                        .setDataSourceFactory(resolvingDataSourceFactory)
                        .setDrmSessionManagerProvider(drmSessionManagerProvider)
                )
                .setRenderersFactory(
                    object : DefaultRenderersFactory(context) {
                        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
                            val hapticProc = hapticProcessors?.getOrNull(index) ?: com.alananasss.kittytune.audio.haptics.HapticAudioProcessor(context)
                            val duckProc = automixDuckProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.AutomixDuckAudioProcessor()
                            val stemProc = djStemProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.DjStemAudioProcessor()
                            val mixSweepProc = mixSweepProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor()
                            val beatLoopProc = beatLoopProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.BeatLoopAudioProcessor()
                            val transitionEffectsProc = transitionEffectsProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.TransitionEffectsAudioProcessor()
                            val seamProc = seamPrerenderProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.PrerenderedSeamAudioProcessor()
                            val mixDspProc = mixDspProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.MixDspProcessor()
                            val signalsmithProc = signalsmithProcessors.getOrNull(index) ?: com.alananasss.kittytune.audio.automix.SignalsmithStretchProcessor()
                            val silenceProc = silenceDetectorProcessors.getOrNull(index) ?: SilenceDetectorAudioProcessor { handleLongSilenceDetected() }
                            val bitPerfectContainerProc = BitPerfectContainerAudioProcessor()

                            val dspList = arrayOf<androidx.media3.common.audio.AudioProcessor>(
                                seamProc, normalizerProcessors[index], silenceProc, aiDetectionProcessors[index], hapticProc,
                                liveBeatProcessors[index], mixDspProc, signalsmithProc, beatLoopProc, duckProc, stemProc, mixSweepProc,
                                transitionEffectsProc, equalizerProcessors[index],
                                com.alananasss.kittytune.ui.player.audio.PlayerEffectsAudioProcessor(arrayOf(
                                    vocalRemoverProcessors[index], vocalBoostProcessors[index], tapeSaturationProcessors[index],
                                    subOctaverProcessors[index], chorusProcessors[index], flangerProcessors[index],
                                    phaserProcessors[index], rotarySpeakerProcessors[index], robotVocoderProcessors[index],
                                    tranceGateProcessors[index], underwaterProcessors[index], partyNextDoorProcessors[index],
                                    emptyMallProcessors[index], superWideProcessors[index], pingPongDelayProcessors[index],
                                    reverseEchoProcessors[index], stadiumProcessors[index], cassetteWalkmanProcessors[index],
                                    asmrVocalProcessors[index], nightDriveProcessors[index], fxProcessors[index],
                                    reverbProcessors[index], shimmerReverbProcessors[index], eightDProcessors[index],
                                    earrapeProcessors[index], monoProcessors[index], vinylLoFiProcessors[index],
                                    gramophoneProcessors[index], megaphoneProcessors[index], chiptuneProcessors[index],
                                    vintageMp3Processors[index]
                                ), fxDecks[index]), safetyLimiterProcessors[index]
                            )

                            val baseSink = DefaultAudioSink.Builder(context)
                                .setAudioProcessorChain(
                                    com.alananasss.kittytune.audio.usb.BitPerfectAudioProcessorChain(
                                        userProcessors = dspList,
                                        tail = bitPerfectContainerProc,
                                        signalsmith = signalsmithProc,
                                        useSignalsmith = { com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch() },
                                    )
                                )
                                .setEnableFloatOutput(
                                    enableFloatOutput || UsbAudioManager.wantsFloatOutput
                                )
                                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                                .setAudioTrackBufferSizeProvider(
                                    androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                                        .setMinPcmBufferDurationUs(400_000)
                                        .setMaxPcmBufferDurationUs(800_000)
                                        .build()
                                )
                                .build()
                            return com.alananasss.kittytune.audio.automix.MixTimingAudioSink(baseSink, mixDspProc, seamProc)
                        }

                        override fun buildAudioRenderers(
                            context: Context,
                            extensionRendererMode: Int,
                            mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                            enableDecoderFallback: Boolean,
                            audioSink: AudioSink,
                            eventHandler: android.os.Handler,
                            eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
                            out: ArrayList<androidx.media3.exoplayer.Renderer>,
                        ) {
                            val normalizer = normalizerProcessors[index]
                            val codecAdapterFactory = androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory()
                            val audioRenderer = NormalizingAudioRenderer(
                                context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback,
                                eventHandler, eventListener, audioSink,
                            ) { mediaId -> normalizer.onTrackStarted(mediaId) }
                            out.add(
                                com.alananasss.kittytune.audio.automix.AutoMixAudioClockRenderer(audioRenderer) {
                                    isCrossfadingOut || activePrerollLock != null
                                }
                            )
                        }

                        override fun buildVideoRenderers(
                            context: Context,
                            extensionRendererMode: Int,
                            mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                            enableDecoderFallback: Boolean,
                            eventHandler: android.os.Handler,
                            eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                            allowedVideoJoiningTimeMs: Long,
                            out: ArrayList<androidx.media3.exoplayer.Renderer>,
                        ) {}
                    }
                )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    false
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
                .also { it.addAnalyticsListener(createAudioTrackAnalytics(index)) }
        }

        this.exoPlayerFactory = createExoPlayer
        _player1 = createExoPlayer(0)
        _player1?.setSeekParameters(SeekParameters.EXACT)
        _player1?.addListener(createPlayerListener(0))
        _player1?.setPreferredAudioDevice(UsbAudioManager.preferredAudioDeviceForPlayback())
        applySkipSilenceSettings()
        audioFocusPreferences = playerPrefs
        audioFocusPreferenceJob = scope.launch {
            playerPrefs.pauseOnAudioFocusLossFlow().collect { updateAudioFocus() }
        }
    }

    private fun createAudioTrackAnalytics(playerIndex: Int) =
        object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onAudioTrackInitialized(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                val isActivePlayer = (activePlayerIndex == 1 && playerIndex == 0) ||
                    (activePlayerIndex == 2 && playerIndex == 1)
                if (!isActivePlayer) return
                UsbAudioManager.onAudioTrackInitialized(
                    audioTrackConfig.sampleRate,
                    audioTrackConfig.channelConfig,
                    audioTrackConfig.encoding
                )
            }

            override fun onAudioUnderrun(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long,
            ) {
                val urMsg = "AUDIO_UNDERRUN deck=$playerIndex bufMs=${bufferSizeMs}ms stallMs=${elapsedSinceLastFeedMs}ms xfade=$isCrossfadingOut preroll=${activePrerollLock != null}"
                Log.w("AutomixDiag", urMsg)
                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', urMsg)
            }
        }

    private fun reconfigureActiveSink() {
        if (sinkReconfigurePending) return
        sinkReconfigurePending = true
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        handler.post(object : Runnable {
            override fun run() {
                if (isTransitionRunning() || isCrossfadingOut) {
                    handler.postDelayed(this, 500L)
                    return
                }
                sinkReconfigurePending = false
                try {
                    val activeIdx = if (activePlayerIndex == 1) 0 else 1
                    val inactiveIdx = 1 - activeIdx
                    isReconfiguringSink = true
                    try {
                        rebuildDeck(activeIdx, isActiveDeck = true)
                        if ((inactiveIdx == 0 && _player1 != null) || (inactiveIdx == 1 && _player2 != null)) {
                            rebuildDeck(inactiveIdx, isActiveDeck = false)
                        }
                        applySkipSilenceSettings()
                        updateRainPlayback()
                    } finally {
                        isReconfiguringSink = false
                    }
                } catch (e: Exception) {
                    Log.w("MusicManager", "Sink reconfiguration failed", e)
                }
            }
        })
    }

    private fun rebuildDeck(index: Int, isActiveDeck: Boolean) {
        val factory = exoPlayerFactory ?: return
        val oldDeck = if (index == 0) _player1 else _player2
        if (oldDeck == null) return

        val hadItem = oldDeck.mediaItemCount > 0 && oldDeck.currentMediaItem != null
        val savedItem = if (isActiveDeck && hadItem) oldDeck.currentMediaItem else null
        val savedPos = if (isActiveDeck && hadItem) oldDeck.currentPosition.coerceAtLeast(0L) else 0L
        val savedResume = if (isActiveDeck && hadItem) oldDeck.playWhenReady else false
        val savedRepeat = oldDeck.repeatMode
        val savedVolume = if (bitPerfectBlocksResample) 1f else if (hadItem) oldDeck.volume else 1f
        val savedParams = if (bitPerfectBlocksResample) {
            PlaybackParameters.DEFAULT
        } else {
            requestedPlaybackParameters(PlaybackParameters.DEFAULT)
        }
        signalsmithProcessors.getOrNull(index)?.clearReleaseOverride()

        if (prebuffered?.player === oldDeck) releasePrebuffered()
        if (lastPlayer === oldDeck) lastPlayer = null

        try {
            oldDeck.stop()
            oldDeck.clearMediaItems()
            oldDeck.release()
        } catch (_: Exception) {}

        val fresh = factory(index)
        fresh.setSeekParameters(SeekParameters.EXACT)
        fresh.addListener(createPlayerListener(index))
        fresh.repeatMode = savedRepeat
        fresh.volume = savedVolume
        fresh.playbackParameters = savedParams
        fresh.setPreferredAudioDevice(UsbAudioManager.preferredAudioDeviceForPlayback())

        if (index == 0) _player1 = fresh else _player2 = fresh

        if (isActiveDeck) {
            lastPlayer = oldDeck
            onPlayerSwappedFlow.value += 1
            if (savedItem != null) {
                Log.i("MusicManager", "Rebuilt active deck $index for Bit-Perfect at ${savedPos}ms")
                fresh.setMediaItem(savedItem, savedPos)
                fresh.prepare()
                fresh.playWhenReady = savedResume
            }
        }
    }

    private fun publishPlaybackFormat(player: Player) {
        val mediaItem = player.currentMediaItem
        val rendition = mediaItem?.localConfiguration?.tag as? SoundCloudAudioRendition
        val format = player.currentTracks.selectedAudioFormat(rendition)
        currentAudioFormatFlow.value = format
        format?.let {
            val trackKey = mediaItem?.mediaId?.takeIf { id -> id.isNotBlank() }
            UsbAudioManager.onPlaybackFormatChanged(it.sampleRate, it.channelCount, it.pcmEncoding, trackKey)
        }
    }

    private fun createPlayerListener(playerIndex: Int) = object : Player.Listener {
        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            super.onTracksChanged(tracks)
            val isActivePlayer = (activePlayerIndex == 1 && playerIndex == 0) || (activePlayerIndex == 2 && playerIndex == 1)
            if (!isActivePlayer) return
            publishPlaybackFormat(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            super.onIsPlayingChanged(isPlaying)
            val isActivePlayer = (activePlayerIndex == 1 && playerIndex == 0) || (activePlayerIndex == 2 && playerIndex == 1)
            if (isActivePlayer && !isPlaying && !isCrossfadingOut) {
                appContext?.let { com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(it).stopAllHaptics() }
            }
            updateRainPlayback()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            super.onPlaybackStateChanged(playbackState)
            val isActivePlayer = (activePlayerIndex == 1 && playerIndex == 0) || (activePlayerIndex == 2 && playerIndex == 1)
            if (isActivePlayer && (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) && !isCrossfadingOut) {
                appContext?.let { com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(it).stopAllHaptics() }
            }
            updateRainPlayback()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            super.onPlayWhenReadyChanged(playWhenReady, reason)
            updateRainPlayback()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (activePlayerIndex == playerIndex + 1 &&
                events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)
            ) {
                publishPlaybackFormat(player)
            }
            if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
                updateAudioFocus()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            super.onMediaItemTransition(mediaItem, reason)
            if (isReconfiguringSink) return
            val isActivePlayer = (activePlayerIndex == 1 && playerIndex == 0) || (activePlayerIndex == 2 && playerIndex == 1)
            if (!isActivePlayer) return
            appContext?.let { com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(it).stopAllHaptics() }
            aiDetectionProcessors.forEach { it.resetForNewTrack() }
            if (mediaItem == null) {
                AiDetectionManager.resetResult()
                return
            }

            if (isCrossfadingOut && fadingPlayer != null) {
                if (player.currentMediaItem != mediaItem) return
            }

            val rawId = mediaItem.mediaId
            val cleanIdString = rawId.substringBefore(':').removePrefix("yt_")
            val trackId = cleanIdString.toLongOrNull() ?: rawId.hashCode().toLong()
            com.alananasss.kittytune.audio.automix.AutomixManager
                .cancelImmediateBeatAnalyses(keepSongId = trackId.toString())

            if (preloadedTrack != null && preloadedTrack?.id == trackId) {
                currentTrack = preloadedTrack
            } else if (currentTrack?.id != trackId) {
                val meta = mediaItem.mediaMetadata
                val source = if (mediaItem.mediaId.startsWith("yt_") || mediaItem.requestMetadata.mediaUri?.toString()?.contains("youtube") == true) "youtube" else "soundcloud"

                currentTrack = Track(
                    id = trackId,
                    title = meta.title?.toString() ?: "Unknown",
                    durationMs = 0L,
                    artworkUrl = meta.artworkUri?.toString(),
                    user = User(0, meta.artist?.toString() ?: "Unknown", null),
                    permalinkUrl = "",
                    playbackCount = 0,
                    likesCount = 0,
                    repostsCount = 0,
                    commentCount = 0,
                    source = source
                )
            }

            val resolvedUri = mediaItem.localConfiguration?.uri?.toString()
            AiDetectionManager.onTrackChanged(trackId, currentTrack, appContext, resolvedUri)

            currentTrack?.let { track ->
                scope.launch {
                    onTrackChange?.invoke(track)
                }
            }
        }
    }

    fun setRepeatMode(mode: Int) {
        _player1?.repeatMode = mode
        _player2?.repeatMode = mode
    }

    private data class PrebufferedTransition(
        val player: ExoPlayer,
        val playerIndex: Int,
        val trackKey: PlaybackTrackKey,
        val plan: com.alananasss.kittytune.audio.automix.AutomixPlan?,
        val basePlaybackParams: PlaybackParameters,
        val beatLockSync: com.alananasss.kittytune.audio.automix.BeatLockSync? = null,
        val refinedInStartMs: Long? = null,
        val preparedSeam: com.alananasss.kittytune.audio.automix.SeamPrerenderer.PreparedSeam? = null,
        val seamLeadSilenceMs: Long = 0L,
        val seamExtraLagMs: Long = 0L,
        val preparedOutgoingStem: com.alananasss.kittytune.audio.automix.SeamPrerenderer.PreparedOutgoingStem? = null,
        val configFingerprint: Int = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.fingerprint(),
    )

    @Volatile
    private var prebuffered: PrebufferedTransition? = null

    private var seamPrepareJob: Job? = null
    private var prerollJob: Job? = null
    @Volatile
    private var activePrerollLock: com.alananasss.kittytune.audio.automix.BeatLock? = null
    @Volatile
    private var activePrerollTrackKey: PlaybackTrackKey? = null

    fun isPrebuffered(track: Track): Boolean {
        val pb = prebuffered ?: return false
        return pb.trackKey == track.playbackKey() && pb.player.playbackState != Player.STATE_IDLE
    }

    fun invalidatePrebufferIfConfigChanged(): Boolean {
        if (isCrossfadingOut || activePrerollTrackKey != null) return false
        val pb = prebuffered ?: return false
        val nowFp = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.fingerprint()
        if (pb.configFingerprint != nowFp) {
            releasePrebuffered()
            return true
        }
        return false
    }

    fun beginSilentPreroll(
        nextTrack: Track,
        plan: com.alananasss.kittytune.audio.automix.AutomixPlan,
        triggerTimeMs: Long,
    ) {
        if (isCrossfadingOut || bitPerfectBlocksResample || plan.isHardCut) return
        val pb = prebuffered ?: return
        if (pb.trackKey != nextTrack.playbackKey()) return
        val sync = pb.beatLockSync ?: return
        if (prerollJob?.isActive == true && activePrerollTrackKey == pb.trackKey) return
        val inState = try { pb.player.playbackState } catch (_: Exception) { Player.STATE_IDLE }
        if (inState != Player.STATE_READY) return

        cancelSilentPreroll()
        val outgoingIdx = if (activePlayerIndex == 1) 0 else 1
        val outgoingPlayer = player
        val incomingPlayer = pb.player
        val effectiveSync = if (sync.outPointMs == triggerTimeMs) sync else sync.copy(outPointMs = triggerTimeMs)
        val outNowMs = try { outgoingPlayer.currentPosition } catch (_: Exception) { return }
        val leadToTriggerMs = effectiveSync.outPointMs - outNowMs
        val startupLeadMs = com.alananasss.kittytune.audio.automix.BeatLock.startupLeadMs()
        if (leadToTriggerMs > effectiveSync.prerollMs + startupLeadMs + 260L) {
            return
        }
        com.alananasss.kittytune.audio.automix.AutomixManager.cancelLookaheadAnalysis()
        val prMsg = "PREROLL_START leadMs=$leadToTriggerMs prerollMs=${effectiveSync.prerollMs} inStart=${effectiveSync.inStartMs}ms speed=${"%.4f".format(effectiveSync.speed)}"
        Log.i("AutomixDiag", prMsg)
        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', prMsg)
        val isPrerenderSeamPreroll = pb.preparedSeam != null &&
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled()
        val outBaseSpeed = requestedPlaybackParameters(pb.basePlaybackParams).speed.coerceIn(0.5f, 2.0f)
        val basePitch = if (isPrerenderSeamPreroll) {
            pb.basePlaybackParams.pitch.coerceIn(0.5f, 2.0f)
        } else {
            (pb.basePlaybackParams.pitch * plan.pitchRatio).coerceIn(0.5f, 2.0f)
        }
        val gridBpmForPreroll = plan.outBpm?.takeIf { it in 40f..240f }
            ?: plan.outPeriodMs.takeIf { it > 0.0 }?.let { (60_000.0 / it).toFloat() }?.takeIf { it in 40f..240f }
            ?: if (plan.totalBeats > 0 && plan.overlapMs > 0L) {
                (plan.totalBeats * 60_000f / plan.overlapMs).coerceIn(60f, 200f)
            } else 120f

        val inSeamProcForPreroll = seamPrerenderProcessors.getOrNull(pb.playerIndex)
        if (!isPrerenderSeamPreroll) {
            inSeamProcForPreroll?.preparePrerollRing()
        }

        val lock = com.alananasss.kittytune.audio.automix.BeatLock(
            sync = effectiveSync,
            outgoing = outgoingPlayer,
            incoming = incomingPlayer,
            baseSpeed = outBaseSpeed,
            basePitch = basePitch,
            logTag = "MusicManager",
            bidirectionalLeadLock = isPrerenderSeamPreroll,
            onScrubbedBack = { cancelSilentPreroll() },
            canApplyLeadShift = if (isPrerenderSeamPreroll && inSeamProcForPreroll != null) { totalShiftMs ->
                inSeamProcForPreroll.canApplyTotalLeadShift(totalShiftMs)
            } else null,
            onLockDelayMs = if (inSeamProcForPreroll != null) { shiftMs ->
                if (isPrerenderSeamPreroll) {
                    inSeamProcForPreroll.adjustSeamLeadMs(shiftMs)
                } else {
                    inSeamProcForPreroll.setPrerollDelayMs(shiftMs)
                }
                val stemActiveNow = prebuffered?.preparedOutgoingStem != null &&
                    seamPrerenderProcessors.getOrNull(outgoingIdx)?.isOutgoingStemActive() == true
                val shiftedInStartMs = (effectiveSync.inStartMs + Math.round(shiftMs)).coerceAtLeast(0L)
                if (stemActiveNow) {
                    mixDspProcessors.getOrNull(pb.playerIndex)?.automation =
                        com.alananasss.kittytune.audio.automix.MixDspBridge.buildStemIncomingAutomation(
                            windowStartMs = shiftedInStartMs,
                            windowDurationMs = plan.overlapMs,
                            incomingSpeed = effectiveSync.speed,
                        )
                } else {
                    plan.exactCurves?.let { exact ->
                        mixDspProcessors.getOrNull(pb.playerIndex)?.automation =
                            com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                                plan = exact,
                                outgoing = false,
                                windowStartMs = shiftedInStartMs,
                                windowDurationMs = plan.overlapMs,
                                bpm = gridBpmForPreroll,
                                incomingSpeed = effectiveSync.speed,
                                measuredBassSwapFraction = plan.bassSwapFraction,
                                styleOverride = plan.transitionStyle,
                                driveGainInDsp = true,
                            )
                    }
                }
            } else null,
        )

        val prerollStemActive = pb.preparedOutgoingStem != null &&
            seamPrerenderProcessors.getOrNull(outgoingIdx)?.isOutgoingStemActive() == true
        plan.exactCurves?.let { exact ->
            val gridBpm = plan.outBpm?.takeIf { it in 40f..240f }
                ?: plan.outPeriodMs.takeIf { it > 0.0 }?.let { (60_000.0 / it).toFloat() }?.takeIf { it in 40f..240f }
            val bpm = gridBpm
                ?: if (plan.totalBeats > 0 && plan.overlapMs > 0L) {
                    (plan.totalBeats * 60_000f / plan.overlapMs).coerceIn(60f, 200f)
                } else 120f
            val loopSpanMs = if (plan.loopBeats > 0) {
                val halfBeats = (plan.overlapMs / (2f * (60_000f / bpm))).toInt()
                val eff = plan.loopBeats.coerceAtMost(halfBeats)
                if (eff >= 1) (eff * (60_000f / bpm)).toLong() else 0L
            } else 0L
            mixDspProcessors.getOrNull(outgoingIdx)?.automation = if (prerollStemActive) {
                null
            } else {
                com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                    plan = exact,
                    outgoing = true,
                    windowStartMs = triggerTimeMs,
                    windowDurationMs = plan.overlapMs,
                    bpm = bpm,
                    loopSpanMs = loopSpanMs,
                    measuredBassSwapFraction = plan.bassSwapFraction,
                    styleOverride = plan.transitionStyle,
                    driveGainInDsp = true,
                )
            }
            mixDspProcessors.getOrNull(pb.playerIndex)?.automation = if (prerollStemActive) {
                com.alananasss.kittytune.audio.automix.MixDspBridge.buildStemIncomingAutomation(
                    windowStartMs = effectiveSync.inStartMs,
                    windowDurationMs = plan.overlapMs,
                    incomingSpeed = effectiveSync.speed,
                )
            } else {
                com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                    plan = exact,
                    outgoing = false,
                    windowStartMs = effectiveSync.inStartMs,
                    windowDurationMs = plan.overlapMs,
                    bpm = bpm,
                    incomingSpeed = effectiveSync.speed,
                    measuredBassSwapFraction = plan.bassSwapFraction,
                    styleOverride = plan.transitionStyle,
                    driveGainInDsp = true,
                )
            }
        }

        activePrerollLock = lock
        activePrerollTrackKey = pb.trackKey
        applySkipSilenceSettings()
        try {
            incomingPlayer.volume = 0f
            incomingPlayer.playbackParameters = PlaybackParameters(lock.matchedSpeed, basePitch)
            if (outgoingPlayer.isPlaying) {
                incomingPlayer.playWhenReady = true
                lock.markPlayIssued()
                incomingPlayer.play()
            }
        } catch (_: Exception) {
            cancelSilentPreroll()
            return
        }

        prerollJob = scope.launch {
            while (isActive && !isCrossfadingOut && activePrerollTrackKey == pb.trackKey) {
                val outPos = try { outgoingPlayer.currentPosition } catch (_: Exception) { break }
                if (outPos >= effectiveSync.outPointMs) break
                try {
                    if (!outgoingPlayer.isPlaying) {
                        if (!outgoingPlayer.playWhenReady) {
                            cancelSilentPreroll()
                            break
                        }
                        if (incomingPlayer.isPlaying) incomingPlayer.pause()
                    } else {
                        lock.step()
                    }
                } catch (_: Exception) {
                    break
                }
                delay(16L)
            }
        }
    }

    fun cancelSilentPreroll() {
        prerollJob?.cancel()
        prerollJob = null
        val pb = prebuffered
        val hadLock = activePrerollLock != null
        activePrerollLock = null
        activePrerollTrackKey = null
        if (hadLock) applySkipSilenceSettings()
        if (hadLock && pb != null && !isCrossfadingOut) {
            try {
                pb.player.pause()
                pb.player.volume = 0f
                val targetPos = pb.beatLockSync?.prerollStartMs ?: pb.plan?.incomingStartMs ?: 0L
                val pbSeam = pb.preparedSeam
                if (pbSeam != null && com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled()) {
                    seamPrerenderProcessors.getOrNull(pb.playerIndex)?.armForNextFlush(
                        seam = pbSeam,
                        leadSilenceMs = pb.seamLeadSilenceMs,
                        extraHandoffLagMs = pb.seamExtraLagMs,
                    )
                } else {
                    seamPrerenderProcessors.getOrNull(pb.playerIndex)?.clearSeam()
                }
                pb.player.seekTo(targetPos)
                mixDspProcessors.forEach {
            it.automation = null
            it.midDuckGain = 1f
        }
        normalizerProcessors.forEach { it.setMeteringFrozen(false) }
            } catch (_: Exception) {}
        }
    }

    fun releasePrebuffered() {
        seamPrepareJob?.cancel()
        seamPrepareJob = null
        cancelSilentPreroll()
        val pb = prebuffered ?: return
        prebuffered = null
        try {
            val activeIdx = if (activePlayerIndex == 1) 0 else 1
            normalizerProcessors.getOrNull(activeIdx)?.setMeteringFrozen(false)
            seamPrerenderProcessors.getOrNull(activeIdx)?.clearOutgoingStem()
            seamPrerenderProcessors.getOrNull(pb.playerIndex)?.clearSeam()
            mixDspProcessors.getOrNull(pb.playerIndex)?.automation = null
            pb.player.playWhenReady = false
            pb.player.stop()
            pb.player.clearMediaItems()
        } catch (_: Exception) {}
    }

    fun notifySeek(positionMs: Long) {
        aiDetectionProcessors.forEach { it.notifySeek(positionMs) }
    }

    fun seekActiveForStressTest(positionMs: Long) {
        if (isCrossfadingOut || isTransitionRunning()) return
        try {
            player.seekTo(positionMs.coerceAtLeast(0L))
            notifySeek(positionMs.coerceAtLeast(0L))
        } catch (_: Exception) {}
    }

    fun prebufferTransition(
        mediaItem: MediaItem,
        nextTrack: Track,
        automixPlan: com.alananasss.kittytune.audio.automix.AutomixPlan? = null
    ) {
        if (isCrossfadingOut) return
        if (isPrebuffered(nextTrack)) return
        if (bitPerfectBlocksResample) return

        cancelSilentPreroll()
        val inactiveIdx = if (activePlayerIndex == 1) 1 else 0
        val inactivePlayer = if (activePlayerIndex == 1) getOrInitPlayer2() else _player1!!
        try {
            signalsmithProcessors.getOrNull(inactiveIdx)?.clearReleaseOverride()
            seamPrerenderProcessors.getOrNull(inactiveIdx)?.clearSeam()
            inactivePlayer.playWhenReady = false
            inactivePlayer.stop()
            inactivePlayer.clearMediaItems()
            inactivePlayer.volume = 0f

            val effectiveTriggerAtPrebuf = automixPlan?.let { p ->
                com.alananasss.kittytune.audio.automix.AutomixManager.heldTriggerTimeMs.value ?: p.triggerTimeMs
            }
            val prebufPlan = if (automixPlan != null && effectiveTriggerAtPrebuf != null &&
                effectiveTriggerAtPrebuf != automixPlan.triggerTimeMs
            ) {
                automixPlan.copy(triggerTimeMs = effectiveTriggerAtPrebuf)
            } else automixPlan

            val baseParams = requestedPlaybackParameters(PlaybackParameters.DEFAULT)
            val lockSync = if (prebufPlan != null && !prebufPlan.isHardCut && !bitPerfectBlocksResample) {
                com.alananasss.kittytune.audio.automix.BeatLock.syncFor(
                    outPointMs = prebufPlan.triggerTimeMs,
                    inStartMs = prebufPlan.incomingStartMs,
                    speed = prebufPlan.tempoRatio.toDouble(),
                    incomingDelayMs = prebufPlan.incomingDelayMs,
                )
            } else null

            val parkPosMs = lockSync?.prerollStartMs ?: automixPlan?.incomingStartMs ?: 0L
            inactivePlayer.setMediaItem(mediaItem, parkPosMs)

            if (automixPlan != null && !bitPerfectBlocksResample &&
                (automixPlan.tempoRatio != 1f || automixPlan.pitchRatio != 1f)
            ) {
                val adjSpeed = (baseParams.speed * automixPlan.tempoRatio).coerceIn(0.5f, 2.0f)
                val adjPitch = (baseParams.pitch * automixPlan.pitchRatio).coerceIn(0.5f, 2.0f)
                inactivePlayer.playbackParameters = PlaybackParameters(adjSpeed, adjPitch)
            } else {
                inactivePlayer.playbackParameters = baseParams
            }

            inactivePlayer.prepare()
            prebuffered = PrebufferedTransition(
                player = inactivePlayer,
                playerIndex = inactiveIdx,
                trackKey = nextTrack.playbackKey(),
                plan = prebufPlan,
                basePlaybackParams = baseParams,
                beatLockSync = lockSync,
            )

            seamPrepareJob?.cancel()
            seamPrepareJob = null
            val ctx = appContext
            val rawOutUrl = try { player.currentMediaItem?.localConfiguration?.uri?.toString() } catch (_: Exception) { null } ?: ""
            val rawInUrl = mediaItem.localConfiguration?.uri?.toString() ?: ""
            val outTrackSnap = currentTrack
            val outId = outTrackSnap?.id
            val effectivePlanForPrep = prebufPlan
            if (ctx != null && effectivePlanForPrep != null && !effectivePlanForPrep.isHardCut && rawInUrl.isNotBlank()) {
                val targetKey = nextTrack.playbackKey()
                val initialOutToken = outId?.let { getDrmToken(it) }
                val initialInToken = getDrmToken(nextTrack.id)
                val enablePrerender = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled()
                val enableStemMix = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isStemMixReady()
                val pairLabel = "${effectivePlanForPrep.currentId}->${effectivePlanForPrep.nextId}"
                seamPrepareJob = scope.launch(Dispatchers.IO) {
                    com.alananasss.kittytune.audio.automix.AutomixManager.cancelLookaheadAnalysis()

                    suspend fun resolveIfNeeded(rawUrl: String, rawTok: String?, track: Track?): Pair<String, String?> {
                        if (rawUrl.isNotBlank() && !rawUrl.startsWith("soundtune://")) return rawUrl to rawTok
                        if (track == null) return "" to rawTok
                        val local = runCatching { DownloadManager.getLocalTrack(track.id) }.getOrNull()
                        val lp = local?.localAudioPath.orEmpty()
                        if (lp.isNotEmpty()) {
                            if (lp.startsWith("exo_cache://")) {
                                OfflineDrmLicenses.resolve(ctx, lp)?.let { dl ->
                                    return dl.url to (dl.license ?: rawTok)
                                }
                            } else if (lp.startsWith("content://") || java.io.File(lp).exists()) {
                                return lp to rawTok
                            }
                        }
                        val rs = runCatching { StreamResolver.resolveStreamWithDrm(ctx, track) }.getOrNull()
                        if (rs != null && rs.url.isNotBlank()) {
                            return rs.url to (rs.licenseAuthToken ?: rawTok)
                        }
                        return "" to rawTok
                    }

                    val (resolvedOutUrl, resolvedOutToken) = resolveIfNeeded(rawOutUrl, initialOutToken, outTrackSnap)
                    val (resolvedInUrl, resolvedInToken) = resolveIfNeeded(rawInUrl, initialInToken, nextTrack)
                    if (resolvedInUrl.isBlank()) return@launch

                    fun applyStage1OnMain(stage1: com.alananasss.kittytune.audio.automix.SeamPrerenderer.PrepareOutcome) {
                        val currentPb = prebuffered ?: return
                        if (isCrossfadingOut || currentPb.trackKey != targetKey || activePrerollTrackKey == targetKey) {
                            if (stage1.preparedSeam != null) {
                                val lateMsg = "SEAM_PRERENDER_SKIP pair=$pairLabel reason=too_late_preroll_active"
                                Log.i("AutomixDiag", lateMsg)
                                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', lateMsg)
                            }
                            return
                        }
                        val liveTrigMs = com.alananasss.kittytune.audio.automix.AutomixManager.heldTriggerTimeMs.value
                            ?: effectivePlanForPrep.triggerTimeMs
                        val remainingToTrigMs = liveTrigMs -
                            (runCatching { player.currentPosition }.getOrDefault(0L))
                        if (remainingToTrigMs < 600L) {
                            if (stage1.preparedSeam != null) {
                                val lateMsg = "SEAM_PRERENDER_SKIP pair=$pairLabel reason=too_late_rem=${remainingToTrigMs}ms"
                                Log.i("AutomixDiag", lateMsg)
                                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', lateMsg)
                            }
                            return
                        }
                        val seam = stage1.preparedSeam
                        if (seam != null && com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled()) {
                            val maxExtraLagMs = ((com.alananasss.kittytune.audio.automix.PrerenderedSeamAudioProcessor.maxHandoffLagFrames(seam.sampleRate) -
                                seam.expectedLagFrames) * 1000L / seam.sampleRate.coerceAtLeast(8000) - 650L).coerceAtLeast(0L)
                            val desiredLeadMs = if (effectivePlanForPrep.incomingDelayMs <= 0L && remainingToTrigMs >= 2_400L) {
                                1_800L
                            } else if (effectivePlanForPrep.incomingDelayMs <= 0L && remainingToTrigMs >= 1_900L) {
                                1_400L
                            } else 0L
                            val canFitLead = desiredLeadMs >= 600L && ((desiredLeadMs - seam.parkPosMs).coerceAtLeast(0L) <= maxExtraLagMs)
                            val leadMs = if (canFitLead) desiredLeadMs else 0L
                            val decodeParkMs = (seam.parkPosMs - leadMs).coerceAtLeast(0L)
                            val decoderAtSeamStartMs = decodeParkMs + leadMs
                            val extraLagMs = decoderAtSeamStartMs - seam.parkPosMs
                            val seamLockSync = if (leadMs >= 600L) {
                                com.alananasss.kittytune.audio.automix.BeatLockSync(
                                    outPointMs = liveTrigMs,
                                    inStartMs = decoderAtSeamStartMs,
                                    speed = 1.0,
                                    prerollMs = leadMs,
                                )
                            } else null

                            try {
                                currentPb.player.playbackParameters = currentPb.basePlaybackParams
                                effectivePlanForPrep.exactCurves?.let { exact ->
                                    if (!bitPerfectBlocksResample) {
                                        val gridBpm = effectivePlanForPrep.outBpm?.takeIf { it in 40f..240f }
                                            ?: effectivePlanForPrep.outPeriodMs.takeIf { it > 0.0 }?.let { (60_000.0 / it).toFloat() }?.takeIf { it in 40f..240f }
                                            ?: 120f
                                        mixDspProcessors.getOrNull(currentPb.playerIndex)?.automation =
                                            com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                                                plan = exact,
                                                outgoing = false,
                                                windowStartMs = (decoderAtSeamStartMs - effectivePlanForPrep.incomingDelayMs).coerceAtLeast(0L),
                                                windowDurationMs = effectivePlanForPrep.overlapMs,
                                                bpm = gridBpm,
                                                incomingSpeed = 1.0,
                                                measuredBassSwapFraction = effectivePlanForPrep.bassSwapFraction,
                                                styleOverride = effectivePlanForPrep.transitionStyle,
                                                driveGainInDsp = leadMs >= 600L,
                                            )
                                    }
                                }
                                seamPrerenderProcessors.getOrNull(currentPb.playerIndex)?.armForNextFlush(
                                    seam = seam,
                                    leadSilenceMs = leadMs,
                                    extraHandoffLagMs = extraLagMs,
                                )
                                currentPb.player.seekTo(decodeParkMs)
                            } catch (_: Exception) {}
                            prebuffered = currentPb.copy(
                                beatLockSync = seamLockSync,
                                refinedInStartMs = seam.refinedInStartMs,
                                preparedSeam = seam,
                                seamLeadSilenceMs = leadMs,
                                seamExtraLagMs = extraLagMs,
                            )
                        } else if (stage1.refinedInStartMs != effectivePlanForPrep.incomingStartMs) {
                            val newLockSync = com.alananasss.kittytune.audio.automix.BeatLock.syncFor(
                                outPointMs = liveTrigMs,
                                inStartMs = stage1.refinedInStartMs,
                                speed = effectivePlanForPrep.tempoRatio.toDouble(),
                                incomingDelayMs = effectivePlanForPrep.incomingDelayMs,
                            )
                            val newParkMs = newLockSync?.prerollStartMs ?: stage1.refinedInStartMs
                            try {
                                if (kotlin.math.abs(currentPb.player.currentPosition - newParkMs) > 15L) {
                                    currentPb.player.seekTo(newParkMs)
                                }
                            } catch (_: Exception) {}
                            prebuffered = currentPb.copy(
                                beatLockSync = newLockSync,
                                refinedInStartMs = stage1.refinedInStartMs,
                            )
                        }
                    }

                    val outcome = runCatching {
                        com.alananasss.kittytune.audio.automix.SeamPrerenderer.prepare(
                            context = ctx,
                            pairLabel = pairLabel,
                            outUrl = resolvedOutUrl,
                            outDrmToken = resolvedOutToken,
                            inUrl = resolvedInUrl,
                            inDrmToken = resolvedInToken,
                            plan = effectivePlanForPrep,
                            enablePrerender = enablePrerender,
                            enableStemMix = enableStemMix,
                            shouldCancel = { !isActive || isCrossfadingOut || prebuffered?.trackKey != targetKey },
                            onStage1Ready = { s1 ->
                                scope.launch(Dispatchers.Main) { applyStage1OnMain(s1) }
                            },
                        )
                    }.onFailure { t ->
                        val errMsg = "SEAM_PRERENDER_SKIP pair=$pairLabel reason=exc:${t.javaClass.simpleName}:${t.message}"
                        Log.w("AutomixDiag", errMsg)
                        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', errMsg)
                    }.getOrNull() ?: return@launch

                    val outStem = outcome.preparedOutgoingStem
                    if (outStem != null) {
                        withContext(Dispatchers.Main) {
                            val currentPb = prebuffered ?: return@withContext
                            if (isCrossfadingOut || currentPb.trackKey != targetKey) return@withContext
                            val liveTrigMs = com.alananasss.kittytune.audio.automix.AutomixManager.heldTriggerTimeMs.value
                                ?: effectivePlanForPrep.triggerTimeMs
                            if (kotlin.math.abs(liveTrigMs - outStem.startTimeMs) > 250L) {
                                val shiftMsg = "SEAM_STEM_SKIP pair=$pairLabel reason=trig_shifted:${outStem.startTimeMs}->$liveTrigMs"
                                Log.i("AutomixDiag", shiftMsg)
                                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', shiftMsg)
                                return@withContext
                            }
                            val remMs = liveTrigMs -
                                (runCatching { player.currentPosition }.getOrDefault(0L))
                            if (remMs < 850L) {
                                val lateStemMsg = "SEAM_STEM_SKIP pair=$pairLabel reason=too_late_rem=${remMs}ms"
                                Log.i("AutomixDiag", lateStemMsg)
                                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', lateStemMsg)
                                return@withContext
                            }
                            val outIdxNow = if (activePlayerIndex == 1) 0 else 1
                            mixDspProcessors.getOrNull(outIdxNow)?.automation = null
                            val lockedShiftMs = if (activePrerollTrackKey == targetKey) {
                                Math.round(activePrerollLock?.lockedDelayMs ?: 0.0)
                            } else 0L
                            val inWinStartMs = ((currentPb.beatLockSync?.inStartMs
                                ?: currentPb.preparedSeam?.parkPosMs
                                ?: currentPb.refinedInStartMs
                                ?: effectivePlanForPrep.incomingStartMs) + lockedShiftMs).coerceAtLeast(0L)
                            val inWinSpeed = if (currentPb.preparedSeam != null) 1.0 else effectivePlanForPrep.tempoRatio.toDouble()
                            mixDspProcessors.getOrNull(currentPb.playerIndex)?.automation =
                                com.alananasss.kittytune.audio.automix.MixDspBridge.buildStemIncomingAutomation(
                                    windowStartMs = inWinStartMs,
                                    windowDurationMs = effectivePlanForPrep.overlapMs,
                                    incomingSpeed = inWinSpeed,
                                )
                            normalizerProcessors.getOrNull(outIdxNow)?.setMeteringFrozen(true)
                            seamPrerenderProcessors.getOrNull(outIdxNow)?.armOutgoingStem(outStem)
                            prebuffered = currentPb.copy(preparedOutgoingStem = outStem)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("MusicManager", "Failed to prebuffer transition for track ${nextTrack.id}: ${e.message}")
        }
    }

    private suspend fun awaitRendering(player: ExoPlayer, timeoutMs: Long): Boolean {
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val playing = try { player.isPlaying } catch (_: Exception) { return false }
            if (playing) {
                val before = try { player.currentPosition } catch (_: Exception) { return false }
                delay(30)
                val after = try { player.currentPosition } catch (_: Exception) { return false }
                if (after > before) return true
            } else {
                delay(20)
            }
        }
        return false
    }

    private fun parseTrackId(mediaId: String?): Long? {
        if (mediaId.isNullOrBlank()) return null
        var clean = mediaId.removePrefix("yt_")
        if (clean.startsWith(KittyTuneMediaLibrarySessionCallback.TRACK_PREFIX)) {
            clean = clean.removePrefix(KittyTuneMediaLibrarySessionCallback.TRACK_PREFIX)
        }
        if (clean.contains(KittyTuneMediaLibrarySessionCallback.CONTEXT_SEPARATOR)) {
            clean = clean.substringBefore(KittyTuneMediaLibrarySessionCallback.CONTEXT_SEPARATOR)
        }
        clean = clean.substringBefore(':')
        return clean.toLongOrNull()
    }

    fun crossfadeToMediaItem(
        mediaItem: MediaItem,
        startPositionMs: Long,
        crossfadeDurationMs: Long,
        automixPlan: com.alananasss.kittytune.audio.automix.AutomixPlan? = null,
        isDjConstantEnergy: Boolean = false,
        djFlowActive: Boolean = false,
        djTempoRatio: Float = 1.0f,
        djPhaseOffsetMs: Long = 0L,
        outgoingGrid: com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid? = null,
        incomingGrid: com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid? = null,
        transitionStyle: com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle? = null,
    ) {
        val oldPlayer = player

        val isLoopExtensionEnabled = appContext?.let {
            PlayerPreferences(it).getDjFlowLoopExtension()
        } ?: false

        while (oldPlayer.mediaItemCount > 1) {
            try { oldPlayer.removeMediaItem(1) } catch (_: Exception) {}
        }

        val oldPlayerIndex = if (activePlayerIndex == 1) 0 else 1
        activePlayerIndex = if (activePlayerIndex == 1) 2 else 1
        val newPlayerIndex = if (activePlayerIndex == 1) 0 else 1
        val newPlayer = player
        newPlayer.repeatMode = oldPlayer.repeatMode
        oldPlayer.repeatMode = Player.REPEAT_MODE_OFF

        isCrossfadingOut = true
        applySkipSilenceSettings()
        crossfadeRequestWatchdog?.cancel()
        crossfadeRequestWatchdog = null
        crossfadeJob?.cancel()
        transitionSeq++
        val myTransition = transitionSeq
        fadingPlayer = oldPlayer
        activeCrossfadeIncoming = newPlayer
        activeCrossfadeOutgoing = oldPlayer

        lastPlayer = oldPlayer
        onPlayerSwappedFlow.value += 1

        val pb = prebuffered
        val targetTrackId = parseTrackId(mediaItem.mediaId)
        val outgoingTrackId = parseTrackId(oldPlayer.currentMediaItem?.mediaId)
            ?: currentTrack?.id?.takeIf { it != targetTrackId }
        val stagedPair = pendingTransitionPair
        val stagedHintValid = stagedPair != null && targetTrackId != null &&
            stagedPair.second == targetTrackId &&
            (outgoingTrackId == null || stagedPair.first == outgoingTrackId)
        val stagedSourcePlan = pendingPairPlan?.takeIf { stagedHintValid }
        val stagedDurationHintMs = pendingTransitionDurationMs
        val stagedPairPlan = stagedSourcePlan?.let { staged ->
            val rawOff = staged.offsetMs.takeIf { it != -1L }
            val stagedDelay = if (rawOff != null && rawOff <= -2L) -rawOff else 0L
            val stagedStart = rawOff?.coerceAtLeast(0L) ?: 0L
            com.alananasss.kittytune.audio.automix.AutomixPlan(
                currentId = stagedPair!!.first.toString(),
                nextId = targetTrackId.toString(),
                triggerTimeMs = oldPlayer.currentPosition,
                incomingStartMs = stagedStart,
                overlapMs = if (staged.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE) 0L
                    else (stagedDurationHintMs ?: crossfadeDurationMs),
                transitionStyle = pendingTransitionStyle
                    ?: staged.toEngineStyle()
                    ?: com.alananasss.kittytune.audio.automix.MixTransitionPresets.DEFAULT_STYLE,
                tempoSyncEnabled = when (staged.tempoMatch) {
                    com.alananasss.kittytune.audio.automix.TempoMatchMode.MATCH -> true
                    com.alananasss.kittytune.audio.automix.TempoMatchMode.ORIGINAL -> false
                    else -> appContext?.let {
                        com.alananasss.kittytune.data.local.PlayerPreferences(it).getAutomixTempoMatchEnabled()
                    } ?: false
                },
                exactCurves = staged.takeIf { !it.isAuto },
                loopBeats = staged.loop.beats,
                totalBeats = staged.bars.beats,
                anchorIsHandPlaced = staged.zoneStartMs >= 0L,
                incomingStartIsHandPlaced = rawOff != null,
                isHardCut = staged.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE,
                incomingDelayMs = stagedDelay,
            )
        }
        val effectivePlan = listOfNotNull(automixPlan, pb?.plan, stagedPairPlan).firstOrNull { plan ->
            targetTrackId != null && plan.nextId == targetTrackId.toString() &&
                (outgoingTrackId == null || plan.currentId == outgoingTrackId.toString())
        }
        val basePlaybackParams: PlaybackParameters
        val isAdopted: Boolean
        val effectiveTempoRatio = if (djTempoRatio in 0.90f..1.10f && djTempoRatio != 1.0f) {
            djTempoRatio
        } else {
            effectivePlan?.tempoRatio ?: 1.0f
        }
        val synchronizedStartMs = (startPositionMs + (djPhaseOffsetMs * effectiveTempoRatio).toLong()).coerceAtLeast(0L)

        val targetTrackKey = currentTrack?.takeIf { it.id == targetTrackId }?.playbackKey()
        val adoptedPrerollLock = if (targetTrackKey != null && activePrerollTrackKey == targetTrackKey) {
            activePrerollLock
        } else null
        prerollJob?.cancel()
        prerollJob = null
        activePrerollLock = null
        activePrerollTrackKey = null
        val wasPrerolled = adoptedPrerollLock != null && pb != null && pb.player == newPlayer &&
            targetTrackId != null && pb.trackKey == targetTrackKey

        seamPrepareJob?.cancel()
        seamPrepareJob = null
        var didPrerollRescueSeek = false
        var adoptedPreparedSeam = if (pb != null && pb.player == newPlayer && targetTrackId != null &&
            pb.trackKey == targetTrackKey && !djFlowActive && !bitPerfectBlocksResample &&
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled()
        ) pb.preparedSeam else null

        val adoptedOutgoingStem = if (pb != null && pb.player == newPlayer && targetTrackId != null &&
            pb.trackKey == targetTrackKey && !djFlowActive && !bitPerfectBlocksResample &&
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isStemMixReady() &&
            seamPrerenderProcessors.getOrNull(oldPlayerIndex)?.isOutgoingStemActive() == true
        ) pb.preparedOutgoingStem else null

        _crossfadePlayback.value = CrossfadePlayback(myTransition, targetTrackKey)
        if (pb != null && pb.player == newPlayer && targetTrackId != null && pb.trackKey == targetTrackKey) {
            isAdopted = true
            basePlaybackParams = pb.basePlaybackParams
            prebuffered = null
            aiDetectionProcessors.forEach { it.resetForNewTrack() }
            val resolvedUri = newPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
                ?: mediaItem.localConfiguration?.uri?.toString()
            AiDetectionManager.onTrackChanged(targetTrackId, currentTrack ?: preloadedTrack, appContext, resolvedUri)
            val djDrivesStartPosition = djFlowActive && (djPhaseOffsetMs != 0L || effectiveTempoRatio != 1.0f)
            val seamForAdopt = adoptedPreparedSeam
            if (seamForAdopt != null) {
                if (wasPrerolled) {
                    adoptedPrerollLock!!.settle()
                    if (kotlin.math.abs(adoptedPrerollLock.effectiveErrorMs) > 120.0) {
                        val rescuePosMs = when {
                            pb.refinedInStartMs != null -> pb.refinedInStartMs
                            effectivePlan != null -> effectivePlan.incomingStartMs
                            else -> startPositionMs
                        }
                        didPrerollRescueSeek = true
                        adoptedPreparedSeam = null
                        seamPrerenderProcessors.getOrNull(newPlayerIndex)?.clearSeam()
                        mixDspProcessors.getOrNull(newPlayerIndex)?.automation = null
                        mixDspProcessors.getOrNull(oldPlayerIndex)?.automation = null
                        if (effectivePlan != null && !bitPerfectBlocksResample) {
                            val adjSpeed = (basePlaybackParams.speed * effectivePlan.tempoRatio).coerceIn(0.5f, 2.0f)
                            val adjPitch = (basePlaybackParams.pitch * effectivePlan.pitchRatio).coerceIn(0.5f, 2.0f)
                            try { newPlayer.playbackParameters = PlaybackParameters(adjSpeed, adjPitch) } catch (_: Exception) {}
                        }
                        try { newPlayer.seekTo(rescuePosMs) } catch (_: Exception) {}
                        val rMsg = "PREROLL_RESCUE_SEEK seam=true errMs=${"%.1f".format(adoptedPrerollLock.effectiveErrorMs)} targetMs=$rescuePosMs"
                        Log.w("AutomixDiag", rMsg)
                        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', rMsg)
                    }
                } else {
                    try { newPlayer.playbackParameters = basePlaybackParams } catch (_: Exception) {}
                    val inSeamProc = seamPrerenderProcessors.getOrNull(newPlayerIndex)
                    if (inSeamProc == null || !inSeamProc.isSeamPlaying()) {
                        inSeamProc?.armForNextFlush(seamForAdopt)
                        try { newPlayer.seekTo(seamForAdopt.parkPosMs) } catch (_: Exception) {}
                    }
                }
            } else if (wasPrerolled) {
                adoptedPrerollLock!!.settle()
                if (kotlin.math.abs(adoptedPrerollLock.effectiveErrorMs) > 120.0) {
                    val rescuePosMs = when {
                        djDrivesStartPosition -> synchronizedStartMs
                        pb.refinedInStartMs != null -> pb.refinedInStartMs
                        effectivePlan != null -> effectivePlan.incomingStartMs
                        else -> startPositionMs
                    }
                    didPrerollRescueSeek = true
                    seamPrerenderProcessors.getOrNull(newPlayerIndex)?.clearSeam()
                    mixDspProcessors.getOrNull(newPlayerIndex)?.automation = null
                    mixDspProcessors.getOrNull(oldPlayerIndex)?.automation = null
                    try { newPlayer.seekTo(rescuePosMs) } catch (_: Exception) {}
                    val rMsg = "PREROLL_RESCUE_SEEK errMs=${"%.1f".format(adoptedPrerollLock.effectiveErrorMs)} targetMs=$rescuePosMs"
                    Log.w("AutomixDiag", rMsg)
                    com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', rMsg)
                }
            } else {
                if (djFlowActive && effectiveTempoRatio != 1.0f && !bitPerfectBlocksResample) {
                    val maxDjStretch = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.effectiveMaxTempoStretch()
                    val clampedDjRatio = effectiveTempoRatio.coerceIn(1f - maxDjStretch, 1f + maxDjStretch)
                    val adjSpeed = (basePlaybackParams.speed * clampedDjRatio).coerceIn(0.5f, 2.0f)
                    newPlayer.playbackParameters = PlaybackParameters(adjSpeed, basePlaybackParams.pitch)
                } else if (effectivePlan != null && !bitPerfectBlocksResample) {
                    val adjSpeed = (basePlaybackParams.speed * effectivePlan.tempoRatio).coerceIn(0.5f, 2.0f)
                    val adjPitch = (basePlaybackParams.pitch * effectivePlan.pitchRatio).coerceIn(0.5f, 2.0f)
                    try { newPlayer.playbackParameters = PlaybackParameters(adjSpeed, adjPitch) } catch (_: Exception) {}
                }
                val targetInPosMs = when {
                    djDrivesStartPosition -> synchronizedStartMs
                    pb.refinedInStartMs != null -> pb.refinedInStartMs
                    effectivePlan != null -> effectivePlan.incomingStartMs
                    else -> startPositionMs
                }
                if (kotlin.math.abs(newPlayer.currentPosition - targetInPosMs) > 120L) {
                    newPlayer.seekTo(targetInPosMs)
                }
            }
            newPlayer.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
                ?.getTrackFormat(0)?.let { fmt ->
                    currentAudioFormatFlow.value = fmt
                    val trackKey = newPlayer.currentMediaItem?.mediaId?.takeIf { id -> id.isNotBlank() }
                    UsbAudioManager.onPlaybackFormatChanged(fmt.sampleRate, fmt.channelCount, fmt.pcmEncoding, trackKey)
                }
        } else {
            isAdopted = false
            releasePrebuffered()
            signalsmithProcessors.getOrNull(newPlayerIndex)?.clearReleaseOverride()
            seamPrerenderProcessors.getOrNull(newPlayerIndex)?.clearSeam()
            newPlayer.playWhenReady = playWhenReadyRequested
            val plannedEntryMs: Long? = when {
                effectivePlan === stagedPairPlan && (stagedSourcePlan?.offsetMs ?: -1L) != -1L ->
                    effectivePlan?.incomingStartMs ?: 0L
                effectivePlan != null && !djFlowActive ->
                    effectivePlan.incomingStartMs
                else -> null
            }
            newPlayer.setMediaItem(mediaItem, plannedEntryMs ?: synchronizedStartMs)
            val base = requestedPlaybackParameters(PlaybackParameters.DEFAULT)
            basePlaybackParams = base
            if (djFlowActive && effectiveTempoRatio != 1.0f && !bitPerfectBlocksResample) {
                val adjSpeed = (base.speed * effectiveTempoRatio).coerceIn(0.85f, 1.15f)
                newPlayer.playbackParameters = PlaybackParameters(adjSpeed, base.pitch)
            } else if (effectivePlan != null && !bitPerfectBlocksResample) {
                val adjSpeed = (base.speed * effectivePlan.tempoRatio).coerceIn(0.5f, 2.0f)
                val adjPitch = (base.pitch * effectivePlan.pitchRatio).coerceIn(0.5f, 2.0f)
                newPlayer.playbackParameters = PlaybackParameters(adjSpeed, adjPitch)
            }
            newPlayer.prepare()
        }

        val targetVolume = 1f
        newPlayer.volume = 0f

        val mixDspOwnsBlend = (effectivePlan?.exactCurves != null || adoptedOutgoingStem != null) && !bitPerfectBlocksResample
        if (djFlowActive && !mixDspOwnsBlend) {
            setPlayerStemLevels(oldPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 1.0f)
            setPlayerStemLevels(newPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 0.0f)
        }

        val plannedIncomingDelayMs = (effectivePlan?.incomingDelayMs ?: 0L).coerceAtLeast(0L)
        val shouldPlayInitial = playWhenReadyRequested && plannedIncomingDelayMs <= 0L
        newPlayer.playWhenReady = shouldPlayInitial
        if (shouldPlayInitial) {
            newPlayer.play()
        } else {
            newPlayer.pause()
        }
        val transitionWallStartMs = android.os.SystemClock.elapsedRealtime()

        if (effectivePlan != null) {
            com.alananasss.kittytune.audio.automix.AutomixManager.setIsAutomixing(true)
        }

        val outLooper = beatLoopProcessors.getOrNull(oldPlayerIndex)
        val inLooper = beatLoopProcessors.getOrNull(newPlayerIndex)
        val outDuck = automixDuckProcessors.getOrNull(oldPlayerIndex)
        val inDuck = automixDuckProcessors.getOrNull(newPlayerIndex)
        val outSweep = mixSweepProcessors.getOrNull(oldPlayerIndex)
        val inSweep = mixSweepProcessors.getOrNull(newPlayerIndex)
        val outEffects = transitionEffectsProcessors.getOrNull(oldPlayerIndex)
        val inEffects = transitionEffectsProcessors.getOrNull(newPlayerIndex)
        val outMixDsp = mixDspProcessors.getOrNull(oldPlayerIndex)
        val inMixDsp = mixDspProcessors.getOrNull(newPlayerIndex)
        if (!wasPrerolled || adoptedOutgoingStem != null) {
            outMixDsp?.automation = null
            if (adoptedPreparedSeam == null && adoptedOutgoingStem == null) {
                inMixDsp?.automation = null
            }
        }

        var preset: com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle? =
            transitionStyle
                ?: effectivePlan?.transitionStyle
                ?: pendingTransitionStyle.takeIf { stagedHintValid }
        pendingTransitionStyle = null
        pendingTransitionPair = null
        pendingPairPlan = null

        var presetBpm = 0f

        var stagedBarsDurationMs: Long? = null

        outLooper?.disarm()
        inLooper?.disarm()
        outSweep?.resetSweep()
        inSweep?.resetSweep()
        outDuck?.resetGain()
        inDuck?.resetGain()
        outEffects?.resetTail()
        inEffects?.resetTail()

        var stemBassOnOut = true
        var stemBassOnIn = false
        val heldLimiterJobs = mutableListOf<Job>()
        val heldLimiters = mutableListOf<SafetyLimiterProcessor>()

        val playStateSyncListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isCrossfadingOut && fadingPlayer != null) {
                    try {
                        if (isPlaying) {
                            if (fadingPlayer?.isPlaying == false && fadingPlayer?.playbackState == Player.STATE_READY) {
                                fadingPlayer?.play()
                            }
                        } else if (!newPlayer.playWhenReady) {
                            fadingPlayer?.pause()
                        }
                    } catch (_: Exception) {}
                }
                updateRainPlayback()
            }
        }
        newPlayer.addListener(playStateSyncListener)

        fun equalPowerIn(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return kotlin.math.sin(t * (Math.PI / 2.0).toFloat())
        }
        fun equalPowerOut(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return kotlin.math.cos(t * (Math.PI / 2.0).toFloat())
        }

        var outgoingPlayedFraction = 1f
        crossfadeJob = scope.launch {
            try {
                if (!isAdopted) {
                    var waitCount = 0
                    while (newPlayer.playbackState == Player.STATE_BUFFERING && waitCount < 50) {
                        delay(100)
                        waitCount++
                    }
                }

                var effOutgoingGrid = outgoingGrid
                var effIncomingGrid = incomingGrid
                var pairOutBeatInfo: com.alananasss.kittytune.data.local.BeatInfoEntity? = null
                var pairInBeatInfo: com.alananasss.kittytune.data.local.BeatInfoEntity? = null
                val stagedNeedsInRow = effectivePlan === stagedPairPlan && stagedSourcePlan != null
                val skipBlockingDbLookup = effectivePlan != null &&
                    effectivePlan !== stagedPairPlan &&
                    (effectivePlan.anchorIsHandPlaced || effectivePlan.incomingStartIsHandPlaced) &&
                    effectivePlan.exactCurves != null
                if (effectivePlan != null && !skipBlockingDbLookup &&
                    (effOutgoingGrid == null || effIncomingGrid == null || stagedNeedsInRow)
                ) {
                    runCatching {
                        val ctx = appContext ?: return@runCatching
                        val dao = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(ctx).beatInfoDao()
                        val (outB, inB) = withContext(Dispatchers.IO) {
                            val b1 = if (effOutgoingGrid == null) dao.getBeatInfo(effectivePlan.currentId) else null
                            val b2 = if (effIncomingGrid == null || stagedNeedsInRow) dao.getBeatInfo(effectivePlan.nextId) else null
                            b1 to b2
                        }
                        pairOutBeatInfo = outB
                        pairInBeatInfo = inB
                        if (effOutgoingGrid == null && outB != null && outB.bpm > 0f && outB.confidence >= 0.3f) {
                            val outDurMs = runCatching { oldPlayer.duration }.getOrDefault(0L)
                            effOutgoingGrid = com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid.of(
                                outB.trustedAnchorNear(effectivePlan.triggerTimeMs, outDurMs), outB.bpm
                            )
                        }
                        if (effIncomingGrid == null && inB != null && inB.bpm > 0f && inB.confidence >= 0.3f) {
                            effIncomingGrid = com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid.of(inB.trustedAnchorMs, inB.bpm)
                        }
                    }
                }

                if (stagedNeedsInRow && stagedSourcePlan != null &&
                    stagedSourcePlan.offsetMs == -1L && !djFlowActive
                ) {
                    val stagedMixIn = pairInBeatInfo?.mixInPointMs?.takeIf { it > 0L } ?: 0L
                    if (stagedMixIn > 0L) {
                        runCatching {
                            if (kotlin.math.abs(newPlayer.currentPosition - stagedMixIn) > 250L) {
                                newPlayer.seekTo(stagedMixIn)
                            }
                        }
                    }
                }

                val outGridBpm = effOutgoingGrid?.periodMs?.takeIf { it > 1.0 }?.let { (60_000.0 / it).toFloat() } ?: 0f
                val planDerivedBpm = effectivePlan?.let { pl ->
                    if (pl.totalBeats > 0 && pl.overlapMs > 0L) (pl.totalBeats * 60_000f / pl.overlapMs) else null
                }?.takeIf { it in 40f..240f }
                presetBpm = outGridBpm.takeIf { it > 0f }
                    ?: pairOutBeatInfo?.bpm?.takeIf { it > 0f }
                    ?: planDerivedBpm
                    ?: 0f

                if (effectivePlan === stagedPairPlan && stagedSourcePlan != null &&
                    stagedDurationHintMs == null
                ) {
                    stagedBarsDurationMs = when {
                        stagedSourcePlan.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE -> 0L
                        presetBpm > 0f ->
                            (stagedSourcePlan.bars.beats * (60_000f / presetBpm)).toLong()
                                .coerceIn(2_000L, 30_000L)
                        else -> null
                    }
                }

                if (effectivePlan === stagedPairPlan && stagedSourcePlan != null && !bitPerfectBlocksResample) {
                    val outInfo = pairOutBeatInfo
                    val inInfo = pairInBeatInfo
                    if (stagedSourcePlan.isAuto && outInfo != null && inInfo != null &&
                        outInfo.bpm > 0f && inInfo.bpm > 0f
                    ) {
                        val resolvedStyle = stagedSourcePlan.resolveAuto(
                            outInfo.bpm,
                            inInfo.bpm,
                            com.alananasss.kittytune.audio.automix.AutomixManager.camelotCode(outInfo.keyPitchClass, outInfo.keyIsMinor),
                            com.alananasss.kittytune.audio.automix.AutomixManager.camelotCode(inInfo.keyPitchClass, inInfo.keyIsMinor),
                        ).toEngineStyle()
                        if (resolvedStyle != null) preset = resolvedStyle
                    }
                    val outBpmForMatch = outInfo?.bpm?.takeIf { it > 0f }
                        ?: outGridBpm.takeIf { it > 0f }
                    val inBpmForMatch = inInfo?.bpm?.takeIf { it > 0f }
                        ?: effIncomingGrid?.periodMs?.takeIf { it > 1.0 }?.let { (60_000.0 / it).toFloat() }
                    if (outBpmForMatch != null && inBpmForMatch != null) {
                        val stagedWantsMatch = when (stagedSourcePlan.tempoMatch) {
                            com.alananasss.kittytune.audio.automix.TempoMatchMode.MATCH -> true
                            com.alananasss.kittytune.audio.automix.TempoMatchMode.AUTO ->
                                stagedPairPlan?.tempoSyncEnabled == true
                            else -> false
                        }
                        if (stagedWantsMatch) {
                            val (canMatch, ratio) =
                                if (stagedSourcePlan.tempoMatch == com.alananasss.kittytune.audio.automix.TempoMatchMode.MATCH) {
                                    com.alananasss.kittytune.ui.player.mix.TransitionPreviewPlayer
                                        .calculateForcedBpmMatch(outBpmForMatch, inBpmForMatch)
                                } else {
                                    com.alananasss.kittytune.ui.player.mix.TransitionPreviewPlayer
                                        .calculateSpotifyBpmMatch(outBpmForMatch, inBpmForMatch)
                                }
                            val sonicTinyStagedShift = !com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch() &&
                                stagedSourcePlan.tempoMatch != com.alananasss.kittytune.audio.automix.TempoMatchMode.MATCH &&
                                kotlin.math.abs(ratio - 1f) < 0.04f
                            if (canMatch && ratio != 1f && !sonicTinyStagedShift) {
                                val base = try { newPlayer.playbackParameters } catch (_: Exception) { PlaybackParameters.DEFAULT }
                                val adjSpeed = (base.speed * ratio).coerceIn(0.5f, 2.0f)
                                newPlayer.playbackParameters = PlaybackParameters(adjSpeed, base.pitch)
                            }
                        }
                        if (stagedSourcePlan.isAuto &&
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch() &&
                            appContext?.let {
                                com.alananasss.kittytune.data.local.PlayerPreferences(it).getAutomixHarmonicMixEnabled()
                            } == true
                        ) {
                            val outCam = com.alananasss.kittytune.audio.automix.AutomixManager.camelotCode(outInfo?.keyPitchClass, outInfo?.keyIsMinor)
                            val inCam = com.alananasss.kittytune.audio.automix.AutomixManager.camelotCode(inInfo?.keyPitchClass, inInfo?.keyIsMinor)
                            val keyFit = if (outCam != null && inCam != null) {
                                com.alananasss.kittytune.audio.automix.KeyHarmony.between(outCam, inCam)
                            } else com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.UNKNOWN
                            if (keyFit == com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.CLASH ||
                                keyFit == com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.UNKNOWN
                            ) {
                                val outKeyClass = outInfo?.keyPitchClass
                                val inKeyClass = inInfo?.keyPitchClass
                                if (outKeyClass != null && inKeyClass != null) {
                                    val outEffective = if (outInfo?.keyIsMinor == true) (outKeyClass + 3) % 12 else outKeyClass
                                    val inEffective = if (inInfo?.keyIsMinor == true) (inKeyClass + 3) % 12 else inKeyClass
                                    var semitoneShift = (outEffective - inEffective) % 12
                                    if (semitoneShift > 6) semitoneShift -= 12
                                    if (semitoneShift < -6) semitoneShift += 12
                                    if (semitoneShift != 0 && kotlin.math.abs(semitoneShift) <= 3) {
                                        val pitchRatio = Math.pow(2.0, semitoneShift / 12.0).toFloat()
                                        val base = try { newPlayer.playbackParameters } catch (_: Exception) { PlaybackParameters.DEFAULT }
                                        val adjPitch = (base.pitch * pitchRatio).coerceIn(0.5f, 2.0f)
                                        newPlayer.playbackParameters = PlaybackParameters(base.speed, adjPitch)
                                    }
                                }
                            }
                        }
                    }
                }
                val lockBaseSpeed = try {
                    newPlayer.playbackParameters.speed
                } catch (_: Exception) {
                    1f
                }
                val outGrid = effOutgoingGrid
                val inGrid = effIncomingGrid
                val stagedManualSeam = (effectivePlan === stagedPairPlan && stagedSourcePlan != null &&
                    (stagedSourcePlan.offsetMs != -1L || stagedSourcePlan.zoneStartMs >= 0L)) ||
                    effectivePlan?.anchorIsHandPlaced == true ||
                    effectivePlan?.incomingStartIsHandPlaced == true
                val prerollSettledCleanly = wasPrerolled &&
                    kotlin.math.abs(adoptedPrerollLock?.errorMs ?: Double.MAX_VALUE) <= 180.0
                val canPhaseLock = (djFlowActive || effectivePlan != null) && !stagedManualSeam && !prerollSettledCleanly &&
                    outGrid != null && inGrid != null &&
                    outGrid.isUsable && inGrid.isUsable

                if (canPhaseLock && !wasPrerolled) {
                    awaitRendering(newPlayer, PHASE_LOCK_READY_TIMEOUT_MS)
                }

                val transitionDuration = stagedBarsDurationMs
                    ?: effectivePlan?.overlapMs
                    ?: pendingTransitionDurationMs.takeIf { stagedHintValid }
                    ?: crossfadeDurationMs
                pendingTransitionDurationMs = null
                pendingTransitionPair = null
                pendingPairPlan = null

                val hardSwitchOnly = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive() ||
                    effectivePlan?.isHardCut == true ||
                    stagedSourcePlan?.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE
                val oldDuration = oldPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: lastPlayer?.let { it.duration.takeIf { d -> d > 0L && d != C.TIME_UNSET } }
                    ?: currentTrack?.actualDurationMs
                    ?: 0L
                val oldPos = oldPlayer.currentPosition.coerceAtLeast(0L)
                outgoingPlayedFraction = if (oldDuration > 0L) {
                    (oldPos.toFloat() / oldDuration.toFloat()).coerceIn(0f, 1f)
                } else 1f
                val remainingMs = if (oldDuration > 0L) (oldDuration - oldPos).coerceAtLeast(0L) else transitionDuration

                val allowPastOutEnd = effectivePlan?.anchorIsHandPlaced == true ||
                    plannedIncomingDelayMs > 0L
                var actualCrossfadeMs = if (hardSwitchOnly) {
                    0L
                } else if (!allowPastOutEnd && oldPlayer.isPlaying && remainingMs > 0 && remainingMs < transitionDuration) {
                    remainingMs
                } else if (!oldPlayer.isPlaying || (oldDuration > 0L && remainingMs == 0L)) {
                    0L
                } else {
                    transitionDuration
                }

                if (actualCrossfadeMs <= 0L) {
                    oldPlayer.playWhenReady = false
                    oldPlayer.stop()
                    oldPlayer.clearMediaItems()

                    newPlayer.volume = targetVolume
                    val shouldPlayNow = playWhenReadyRequested && newPlayer.playWhenReady
                    newPlayer.playWhenReady = shouldPlayNow
                    if (shouldPlayNow) {
                        newPlayer.play()
                    } else {
                        newPlayer.pause()
                    }
                } else {
                    val delayMs = 24L

                    if (plannedIncomingDelayMs <= 0L && !wasPrerolled && playWhenReadyRequested) {
                        val wakeDeadline = android.os.SystemClock.elapsedRealtime() + 2500L
                        while (!newPlayer.isPlaying &&
                            android.os.SystemClock.elapsedRealtime() < wakeDeadline &&
                            isActive && transitionSeq == myTransition
                        ) {
                            delay(15L)
                        }
                        if (!allowPastOutEnd && actualCrossfadeMs > 1200L) {
                            val remainingNowMs = if (oldDuration > 0L) {
                                (oldDuration - oldPlayer.currentPosition).coerceAtLeast(0L)
                            } else actualCrossfadeMs
                            if (remainingNowMs in 1..actualCrossfadeMs) {
                                actualCrossfadeMs = remainingNowMs.coerceAtLeast(1200L)
                            }
                        }
                    }

                    val presetBeats = if (presetBpm > 0f) {
                        ((actualCrossfadeMs / 60_000f) * presetBpm).roundToInt().coerceAtLeast(1)
                    } else preset?.defaultPhraseBeats ?: 16

                    val fadeStartMs = oldPlayer.currentPosition
                    val fadeMidMs = fadeStartMs + actualCrossfadeMs / 2
                    val swapWindowStart = fadeStartMs + (actualCrossfadeMs * 15) / 100
                    val swapWindowEnd = fadeStartMs + (actualCrossfadeMs * 85) / 100
                    var swapGrid = "midpoint"
                    val heuristicSwapAtMs: Long = if (canPhaseLock) {
                        val grid = outGrid
                        if (grid == null) {
                            swapGrid = "midpoint (no beat grid)"
                            fadeMidMs
                        } else {
                            val phrase = grid.nearestLineWithin(
                                fadeMidMs, com.alananasss.kittytune.audio.automix.BeatAnalyzer.BEATS_PER_PHRASE, swapWindowStart, swapWindowEnd
                            )
                            val bar = phrase ?: grid.nearestLineWithin(
                                fadeMidMs, com.alananasss.kittytune.audio.automix.BeatAnalyzer.BEATS_PER_BAR, swapWindowStart, swapWindowEnd
                            )
                            val beat = bar ?: grid.nearestBeat(fadeMidMs)
                            swapGrid = when {
                                phrase != null -> "phrase"
                                bar != null -> "bar"
                                beat != null -> "beat"
                                else -> "midpoint (no line fits the fade)"
                            }
                            beat ?: fadeMidMs
                        }
                    } else {
                        swapGrid = "midpoint (no beat grid)"
                        fadeMidMs
                    }
                    val measuredBassSwapAtMs = effectivePlan?.let { plan ->
                        com.alananasss.kittytune.audio.automix.AutomixManager.chooseBassSwapAtMs(
                            outSongId = plan.currentId,
                            inSongId = plan.nextId,
                            fadeStartMs = fadeStartMs,
                            fadeMs = actualCrossfadeMs,
                            outGrid = outGrid,
                            inStartMs = runCatching { newPlayer.currentPosition }.getOrDefault(0L),
                            inRatio = lockBaseSpeed,
                        )
                    }
                    val bassSwapAtMs: Long = measuredBassSwapAtMs ?: heuristicSwapAtMs
                    if (measuredBassSwapAtMs != null) swapGrid = "measured bass" 
                    var bassSwapped = false

                    var lastTailWet = 0f
                    var lastTailDelayMs = 95f
                    var lastTailFeedback = 0.30f
                    var tailOwnsOutDeck = false

                    val pairLoopBeats = effectivePlan?.loopBeats ?: 0
                    val pairLoopTotalBeats = effectivePlan?.totalBeats ?: 0
                    val loopBeatMs = if (presetBpm > 0f) 60_000f / presetBpm else 0f
                    val pairLoopSpanMs: Long = run {
                        if (pairLoopBeats <= 0) return@run 0L
                        val rawSpanMs = if (loopBeatMs > 0f) {
                            (pairLoopBeats * loopBeatMs).toLong()
                        } else if (pairLoopTotalBeats > 0 && actualCrossfadeMs > 0L) {
                            actualCrossfadeMs * pairLoopBeats / pairLoopTotalBeats
                        } else 0L
                        if (rawSpanMs <= 0L) return@run 0L
                        val maxSpanMs = (actualCrossfadeMs / 2L).coerceAtLeast(0L)
                        val onGridSpanMs = if (rawSpanMs <= maxSpanMs) {
                            rawSpanMs
                        } else if (loopBeatMs > 0f) {
                            val beats = kotlin.math.floor(maxSpanMs / loopBeatMs).toInt()
                            if (beats >= 1) (beats * loopBeatMs).toLong() else 0L
                        } else {
                            maxSpanMs
                        }
                        val roomToTrackEnd = if (oldDuration > 0L) {
                            (oldDuration - 400L - fadeStartMs).coerceAtLeast(0L)
                        } else Long.MAX_VALUE
                        val span = if (loopBeatMs > 0f) {
                            val beatsThatFit = kotlin.math.floor(roomToTrackEnd / loopBeatMs).toInt()
                            if (beatsThatFit >= 1) {
                                onGridSpanMs.coerceAtMost((beatsThatFit * loopBeatMs).toLong())
                            } else 0L
                        } else {
                            onGridSpanMs.coerceAtMost(roomToTrackEnd)
                        }
                        if (span >= 250L) span else 0L
                    }

                    val loudnessGain = run {
                        if (lastEffectsState?.isNormalizationEnabled == true) return@run 1f
                        runCatching {
                            val inLufs = com.alananasss.kittytune.audio.normalization.LoudnessStore
                                .get(targetTrackId?.toString())?.lufs
                            val outLufs = com.alananasss.kittytune.audio.normalization.LoudnessStore
                                .get(outgoingTrackId?.toString())?.lufs
                            if (inLufs != null) {
                                com.alananasss.kittytune.audio.automix.MixTransitionPresets.loudnessMatchGain(
                                    targetLufs = outLufs,
                                    actualLufs = inLufs,
                                )
                            } else 1f
                        }.getOrDefault(1f)
                    }

                    val exactPlanForDsp = effectivePlan?.exactCurves
                    val useMixDsp = exactPlanForDsp != null && !bitPerfectBlocksResample && adoptedOutgoingStem == null
                    normalizerProcessors.getOrNull(oldPlayerIndex)?.setMeteringFrozen(adoptedOutgoingStem != null)
                    if (adoptedOutgoingStem != null && !bitPerfectBlocksResample) {
                        outMixDsp?.automation = null
                        if (!wasPrerolled || didPrerollRescueSeek || inMixDsp?.automation == null) {
                            val inStartMs = try { newPlayer.currentPosition.coerceAtLeast(0L) } catch (_: Exception) {
                                effectivePlan?.incomingStartMs ?: 0L
                            }
                            val dspInSpeed = if (adoptedPreparedSeam != null) 1.0 else effectiveTempoRatio.toDouble()
                            val inDspStartMs = (adoptedPreparedSeam?.parkPosMs ?: inStartMs) - (plannedIncomingDelayMs * dspInSpeed).toLong()
                            inMixDsp?.automation = com.alananasss.kittytune.audio.automix.MixDspBridge.buildStemIncomingAutomation(
                                windowStartMs = inDspStartMs,
                                windowDurationMs = actualCrossfadeMs,
                                incomingSpeed = dspInSpeed,
                            )
                        }
                    } else if (exactPlanForDsp != null && !bitPerfectBlocksResample && (!wasPrerolled || didPrerollRescueSeek)) {
                        val outStartMs = fadeStartMs.coerceAtLeast(0L)
                        val inStartMs = try { newPlayer.currentPosition.coerceAtLeast(0L) } catch (_: Exception) {
                            effectivePlan?.incomingStartMs ?: 0L
                        }
                        outMixDsp?.automation = com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                            plan = exactPlanForDsp,
                            outgoing = true,
                            windowStartMs = outStartMs,
                            windowDurationMs = actualCrossfadeMs,
                            bpm = presetBpm,
                            loopSpanMs = pairLoopSpanMs,
                            measuredBassSwapFraction = effectivePlan?.bassSwapFraction,
                            styleOverride = effectivePlan?.transitionStyle,
                        )
                        val dspInSpeed = if (adoptedPreparedSeam != null) 1.0 else effectiveTempoRatio.toDouble()
                        val inDspStartMs = (adoptedPreparedSeam?.parkPosMs ?: inStartMs) - (plannedIncomingDelayMs * dspInSpeed).toLong()
                        inMixDsp?.automation = com.alananasss.kittytune.audio.automix.MixDspBridge.buildAutomation(
                            plan = exactPlanForDsp,
                            outgoing = false,
                            windowStartMs = inDspStartMs,
                            windowDurationMs = actualCrossfadeMs,
                            bpm = presetBpm,
                            incomingSpeed = dspInSpeed,
                            measuredBassSwapFraction = effectivePlan?.bassSwapFraction,
                            styleOverride = effectivePlan?.transitionStyle,
                        )
                    } else if (!useMixDsp) {
                        outMixDsp?.midDuckGain = 1f
                        inMixDsp?.midDuckGain = 1f
                        outMixDsp?.automation = null
                        inMixDsp?.automation = null
                    }
                    val outDspDrivesGain = useMixDsp && wasPrerolled && !didPrerollRescueSeek &&
                        outMixDsp?.automation?.drivesGain == true
                    val inDspDrivesGain = useMixDsp && wasPrerolled && !didPrerollRescueSeek &&
                        inMixDsp?.automation?.drivesGain == true
                    val mixDspOwnsGain = outDspDrivesGain || inDspDrivesGain

                    var fadeClockStartMs = android.os.SystemClock.elapsedRealtime()
                    val xsMsg = "XFADE_START style=${effectivePlan?.transitionStyle ?: preset} useMixDsp=$useMixDsp dspGain=$mixDspOwnsGain " +
                        "wasPrerolled=$wasPrerolled prerollErrMs=${"%.1f".format(adoptedPrerollLock?.effectiveErrorMs ?: 0.0)} " +
                        "speed=${"%.4f".format(lockBaseSpeed)} overlapMs=$actualCrossfadeMs prerender=${adoptedPreparedSeam != null} " +
                        "stemMix=${adoptedOutgoingStem?.mode?.name ?: "false"} " +
                        "stretcher=${if (com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch()) "Signalsmith" else "Sonic"}"
                    Log.i("AutomixDiag", xsMsg)
                    com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', xsMsg)
                    val activeStyleName = (effectivePlan?.transitionStyle ?: preset)?.title ?: "Микс"
                    val liveBadgeText = buildString {
                        if (adoptedOutgoingStem != null) {
                            append(
                                if (adoptedOutgoingStem.mode == com.alananasss.kittytune.audio.automix.OnnxStemSeparator.StemMode.VOCAL) {
                                    "VOCAL STEM · ЭХО"
                                } else {
                                    "MELODY STEM · ЭХО"
                                },
                            )
                        } else if (effectivePlan?.aiReason?.contains("[CHORUS-DROP]") == true) {
                            append("ПРИПЕВ → ДРОП · ")
                            append(activeStyleName)
                        } else if (kotlin.math.abs((effectivePlan?.pitchRatio ?: 1f) - 1f) >= 0.03f) {
                            val sign = if ((effectivePlan?.pitchRatio ?: 1f) > 1f) "+1" else "-1"
                            append("${sign} пт · ")
                            append(activeStyleName)
                        } else if (kotlin.math.abs(effectiveTempoRatio - 1f) >= 0.055f) {
                            val pct = (kotlin.math.abs(effectiveTempoRatio - 1f) * 100f).toInt()
                            append("TEMPO RAMP ${pct}% · ")
                            append(activeStyleName)
                        } else if (adoptedPreparedSeam != null) {
                            append("BASS SWAP · ")
                            append(activeStyleName)
                        } else {
                            append(activeStyleName)
                        }
                    }
                    com.alananasss.kittytune.audio.automix.AutomixManager.setLiveMixBadge(liveBadgeText)
                    val useOnnxVocalScale = com.alananasss.kittytune.audio.automix
                        .AutomixEngineConfig.useOnnxModels()
                    val vocalDuckThreshold = if (useOnnxVocalScale) {
                        0.50f
                    } else {
                        com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.ACTIVE_THRESHOLD
                    }
                    val outVocalSegments = effectivePlan?.currentId?.let {
                        com.alananasss.kittytune.audio.automix.AutomixManager.vocalSegmentsFor(it)
                    } ?: emptyList()
                    val inVocalSegments = effectivePlan?.nextId?.let {
                        com.alananasss.kittytune.audio.automix.AutomixManager.vocalSegmentsFor(it)
                    } ?: emptyList()
                    val outLyricSpans = outgoingTrackId?.let {
                        com.alananasss.kittytune.audio.automix.LyricsVocalBridge.spansForTrack(it)
                    } ?: emptyList()
                    val inLyricSpans = targetTrackId?.let {
                        com.alananasss.kittytune.audio.automix.LyricsVocalBridge.spansForTrack(it)
                    } ?: emptyList()
                    val hasOutVocalEvidence = outVocalSegments.isNotEmpty() || outLyricSpans.isNotEmpty()
                    val hasInVocalEvidence = inVocalSegments.isNotEmpty() || inLyricSpans.isNotEmpty()
                    var lastOutVocalLevel = 1f
                    var outVocalDuck = 1f

                    var incomingReleased = plannedIncomingDelayMs <= 0L
                    var incomingReleaseAtMs = if (incomingReleased) fadeClockStartMs else 0L
                    var loopArmed = false
                    var lastAppliedNewVol = -1f
                    var lastAppliedOldVol = -1f
                    var i = 0
                    while (isActive && transitionSeq == myTransition && !bitPerfectBlocksResample) {
                        val preElapsed = (android.os.SystemClock.elapsedRealtime() - fadeClockStartMs).coerceAtLeast(0L)
                        val oldFinishedEarly = oldPlayer.playbackState == Player.STATE_ENDED ||
                            oldPlayer.playbackState == Player.STATE_IDLE
                        if (!incomingReleased && (preElapsed >= plannedIncomingDelayMs || oldFinishedEarly)) {
                            incomingReleased = true
                            incomingReleaseAtMs = android.os.SystemClock.elapsedRealtime()
                            try {
                                newPlayer.playWhenReady = playWhenReadyRequested
                                if (playWhenReadyRequested) newPlayer.play()
                            } catch (_: Exception) {}
                        }

                        var stalledMs = 0L
                        var pausedStalledMs = 0L
                        val maxPausedStallMs = 600_000L
                        val waitStartedAt = android.os.SystemClock.elapsedRealtime()
                        if (incomingReleased) {
                            while (!newPlayer.isPlaying && isActive && transitionSeq == myTransition) {
                                if (newPlayer.playWhenReady) {
                                    val oldDoneNow = oldPlayer.playbackState == Player.STATE_ENDED ||
                                        oldPlayer.playbackState == Player.STATE_IDLE
                                    if (oldDoneNow && stalledMs >= 2_500L) {
                                        inMixDsp?.midDuckGain = 1f
                                        inMixDsp?.automation = null
                                        break
                                    }
                                    if (stalledMs >= 1_200L && outMixDsp?.automation?.drivesGain == true) {
                                        outMixDsp.midDuckGain = 1f
                                        outMixDsp.automation = null
                                    }
                                    if (stalledMs >= 4_500L) break
                                    stalledMs += 50
                                } else {
                                    if (pausedStalledMs >= maxPausedStallMs) break
                                    pausedStalledMs += 50
                                }
                                delay(50)
                            }
                        } else {
                            while (!oldPlayer.isPlaying &&
                                oldPlayer.playbackState != Player.STATE_ENDED &&
                                isActive && transitionSeq == myTransition
                            ) {
                                if (pausedStalledMs >= maxPausedStallMs) break
                                pausedStalledMs += 50
                                delay(50)
                            }
                        }
                        val waitedMs = (android.os.SystemClock.elapsedRealtime() - waitStartedAt).coerceAtLeast(0L)
                        if (waitedMs > 25L) {
                            fadeClockStartMs += waitedMs
                        }
                        if (transitionSeq != myTransition) break

                        if (djFlowActive && isLoopExtensionEnabled &&
                            oldPlayer.isPlaying && oldPlayer.duration > 4000L &&
                            oldPlayer.currentPosition >= oldPlayer.duration - 400L
                        ) {
                            val loopBack = (oldPlayer.duration - 4000L).coerceAtLeast(0L)
                            try { oldPlayer.seekTo(loopBack) } catch (_: Exception) {}
                        }

                        if (!useMixDsp && adoptedOutgoingStem == null && !loopArmed && pairLoopSpanMs > 0L) {
                            loopArmed = true
                            outLooper?.armLoop(pairLoopSpanMs)
                        }

                        val oldEnded = oldPlayer.playbackState == Player.STATE_ENDED ||
                            oldPlayer.playbackState == Player.STATE_IDLE
                        if (oldEnded && !allowPastOutEnd) {
                            inMixDsp?.midDuckGain = 1f
                            inMixDsp?.automation = null
                            if (!newPlayer.isPlaying && newPlayer.playWhenReady) {
                                val endedWaitDeadline = android.os.SystemClock.elapsedRealtime() + 2500L
                                while (!newPlayer.isPlaying &&
                                    android.os.SystemClock.elapsedRealtime() < endedWaitDeadline &&
                                    isActive && transitionSeq == myTransition
                                ) {
                                    delay(25L)
                                }
                            }
                            val fromVolume = newPlayer.volume
                            val rampDeadline = android.os.SystemClock.elapsedRealtime() + 250L
                            while (android.os.SystemClock.elapsedRealtime() < rampDeadline &&
                                isActive && transitionSeq == myTransition
                            ) {
                                val frac = 1f - (rampDeadline - android.os.SystemClock.elapsedRealtime()) / 250f
                                newPlayer.volume = (fromVolume + (targetVolume - fromVolume) * frac.coerceIn(0f, 1f))
                                delay(25L)
                            }
                            newPlayer.volume = targetVolume
                            break
                        }

                        val elapsedMs = (android.os.SystemClock.elapsedRealtime() - fadeClockStartMs).coerceAtLeast(0L)
                        val progress = (elapsedMs.toFloat() / actualCrossfadeMs.toFloat()).coerceIn(0f, 1f)
                        com.alananasss.kittytune.audio.automix.AutomixManager.setMixProgress(progress)
                        _crossfadePlayback.value = _crossfadePlayback.value?.copy(progress = progress)
                        val fadeOut: Float
                        val fadeIn: Float

                        val planFrame = effectivePlan?.exactCurves?.let { exact ->
                            com.alananasss.kittytune.audio.automix.planFrameAt(
                                exact, progress, presetBeats, presetBpm,
                            )
                        }

                        if (planFrame != null) {
                            fadeOut = planFrame.fadeOut
                            fadeIn = planFrame.fadeIn

                            lastTailWet = planFrame.effectWet
                            lastTailDelayMs = planFrame.effectDelayMs
                            lastTailFeedback = planFrame.effectFeedback
                            if (adoptedOutgoingStem == null && lastTailWet > 0.2f && lastTailWet > fadeOut + 0.05f) tailOwnsOutDeck = true

                            if (useMixDsp || adoptedOutgoingStem != null) {
                                outDuck?.resetGain()
                                inDuck?.resetGain()
                                outSweep?.resetSweep()
                                inSweep?.resetSweep()
                                outEffects?.resetTail()
                                inEffects?.resetTail()
                            } else {
                                outDuck?.setMix(planFrame.bassDuckOut)
                                inDuck?.setMix(planFrame.bassDuckIn)

                                outSweep?.setMode(
                                    planFrame.sweepModeOut
                                        ?: com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BYPASS
                                )
                                inSweep?.setMode(
                                    planFrame.sweepModeIn
                                        ?: com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BYPASS
                                )
                                planFrame.sweepHz?.let { outSweep?.setSweep(it, planFrame.sweepQ) }
                                planFrame.sweepHzIn?.let { inSweep?.setSweep(it, planFrame.sweepQ) }

                                if (lastTailWet > 0.001f) {
                                    val tailCarrier = if (tailOwnsOutDeck) maxOf(fadeOut, lastTailWet * 0.85f) else fadeOut
                                    outEffects?.setTail(
                                        lastTailWet,
                                        lastTailDelayMs,
                                        lastTailFeedback,
                                        dryLevel = if (tailCarrier > 0.02f) (fadeOut / tailCarrier).coerceIn(0f, 1f) else 0f,
                                    )
                                } else {
                                    outEffects?.resetTail()
                                }
                                inEffects?.resetTail()
                            }

                            if (!mixDspOwnsBlend && planFrame.bassSwapOut != stemBassOnOut) {
                                stemBassOnOut = planFrame.bassSwapOut
                                setPlayerStemLevels(oldPlayerIndex, vocal = lastOutVocalLevel, drum = 1f, bass = if (stemBassOnOut) 1f else 0f)
                            }
                            if (!mixDspOwnsBlend && planFrame.bassSwapIn != stemBassOnIn) {
                                stemBassOnIn = planFrame.bassSwapIn
                                setPlayerStemLevels(newPlayerIndex, vocal = 1f, drum = 1f, bass = if (stemBassOnIn) 1f else 0f)
                            }
                            val platterSpeed = when {
                                planFrame.speedOut != 1f -> planFrame.speedOut
                                effectivePlan?.transitionStyle == com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.MELT ||
                                    effectivePlan?.exactCurves?.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.MELT ->
                                    com.alananasss.kittytune.audio.automix.MixTransitionPresets.frame(
                                        com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.MELT,
                                        progress, presetBeats, presetBpm,
                                    ).speedOut
                                effectivePlan?.transitionStyle == com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.TAPE_STOP ||
                                    effectivePlan?.exactCurves?.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.TAPE_STOP ->
                                    com.alananasss.kittytune.audio.automix.MixTransitionPresets.frame(
                                        com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
                                        progress, presetBeats, presetBpm,
                                    ).speedOut
                                else -> 1f
                            }
                            if (platterSpeed != 1f) {
                                try {
                                    val s = platterSpeed.coerceAtLeast(MIN_MELT_SPEED)
                                    oldPlayer.playbackParameters = PlaybackParameters(s, s)
                                } catch (_: Exception) {}
                            }
                            if (planFrame.limiterHoldMs > 0) {
                                for (deckIndex in intArrayOf(oldPlayerIndex, newPlayerIndex)) {
                                    val limiter = safetyLimiterProcessors.getOrNull(deckIndex) ?: continue
                                    if (limiter.isLimiterEngaged()) continue
                                    limiter.setEnabled(true)
                                    if (!heldLimiters.contains(limiter)) {
                                        heldLimiters.add(limiter)
                                        crossfadeLimiters.add(limiter)
                                        val limJob = scope.launch {
                                            delay(planFrame.limiterHoldMs.toLong())
                                            limiter.setEnabled(false)
                                            crossfadeLimiters.remove(limiter)
                                        }
                                        heldLimiterJobs.add(limJob)
                                        crossfadeLimiterJobs.add(limJob)
                                    }
                                }
                            }
                        } else if (preset != null) {
                            val frame = com.alananasss.kittytune.audio.automix.MixTransitionPresets.frame(
                                preset, progress, presetBeats, presetBpm,
                            )
                            fadeOut = frame.fadeOut
                            fadeIn = frame.fadeIn

                            outDuck?.setMix(frame.bassDuckOut)
                            inDuck?.setMix(frame.bassDuckIn)

                            val legacyModeOut = when (preset) {
                                com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.RISE -> com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.HIGH_PASS
                                com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.WAVE -> com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BAND_PASS
                                com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.MUFFLE -> com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.LOW_PASS
                                else -> com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BYPASS
                            }
                            val legacyModeIn = if (preset == com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle.WAVE) {
                                com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BAND_PASS
                            } else {
                                com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode.BYPASS
                            }
                            outSweep?.setMode(frame.sweepModeOut ?: legacyModeOut)
                            inSweep?.setMode(frame.sweepModeIn ?: legacyModeIn)
                            frame.sweepHz?.let { outSweep?.setSweep(it, frame.sweepQ) }
                            frame.sweepHzIn?.let { inSweep?.setSweep(it, frame.sweepQ) }

                            if (frame.speedOut != 1f) {
                                try {
                                    val s = frame.speedOut.coerceAtLeast(MIN_MELT_SPEED)
                                    oldPlayer.playbackParameters = PlaybackParameters(s, s)
                                } catch (_: Exception) {}
                            }

                            lastTailWet = frame.effectWet
                            lastTailDelayMs = frame.effectDelayMs
                            lastTailFeedback = frame.effectFeedback
                            if (lastTailWet > 0.2f && lastTailWet > fadeOut + 0.05f) tailOwnsOutDeck = true
                            if (lastTailWet > 0.001f) {
                                val tailCarrier = if (tailOwnsOutDeck) maxOf(fadeOut, lastTailWet * 0.85f) else fadeOut
                                outEffects?.setTail(
                                    lastTailWet,
                                    lastTailDelayMs,
                                    lastTailFeedback,
                                    dryLevel = if (tailCarrier > 0.02f) (fadeOut / tailCarrier).coerceIn(0f, 1f) else 0f,
                                )
                            } else {
                                outEffects?.resetTail()
                            }
                            inEffects?.resetTail()

                            if (!mixDspOwnsBlend && frame.bassSwapOut != stemBassOnOut) {
                                stemBassOnOut = frame.bassSwapOut
                                setPlayerStemLevels(oldPlayerIndex, vocal = lastOutVocalLevel, drum = 1f, bass = if (stemBassOnOut) 1f else 0f)
                            }
                            if (!mixDspOwnsBlend && frame.bassSwapIn != stemBassOnIn) {
                                stemBassOnIn = frame.bassSwapIn
                                setPlayerStemLevels(newPlayerIndex, vocal = 1f, drum = 1f, bass = if (stemBassOnIn) 1f else 0f)
                            }

                            if (frame.limiterHoldMs > 0) {
                                for (deckIndex in intArrayOf(oldPlayerIndex, newPlayerIndex)) {
                                    val limiter = safetyLimiterProcessors.getOrNull(deckIndex) ?: continue
                                    if (limiter.isLimiterEngaged()) continue
                                    limiter.setEnabled(true)
                                    if (!heldLimiters.contains(limiter)) {
                                        heldLimiters.add(limiter)
                                        crossfadeLimiters.add(limiter)
                                        val limJob = scope.launch {
                                            delay(frame.limiterHoldMs.toLong())
                                            limiter.setEnabled(false)
                                            crossfadeLimiters.remove(limiter)
                                        }
                                        heldLimiterJobs.add(limJob)
                                        crossfadeLimiterJobs.add(limJob)
                                    }
                                }
                            }
                        } else if (isDjConstantEnergy) {
                            fadeOut = if (progress < 0.4f) 1.0f else equalPowerOut(0.4f, 1f, progress)
                            fadeIn = if (progress > 0.6f) 1.0f else equalPowerIn(0f, 0.6f, progress)
                        } else if (effectivePlan != null) {
                            fadeOut = equalPowerOut(0f, 1f, progress)
                            fadeIn = equalPowerIn(0f, 1f, progress)
                        } else {
                            fadeOut = kotlin.math.cos(progress * (Math.PI / 2.0).toFloat())
                            fadeIn = kotlin.math.sin(progress * (Math.PI / 2.0).toFloat())
                            outDuck?.setMix(equalPowerIn(0.45f, 1f, progress))
                            inDuck?.setMix(1f - equalPowerIn(0f, 0.55f, progress))
                        }

                        if (hasOutVocalEvidence && hasInVocalEvidence) {
                            val outPosMs = oldPlayer.currentPosition
                            val inPosMs = newPlayer.currentPosition
                            val outLyricActive = outLyricSpans.any { outPosMs >= it.first && outPosMs <= it.last }
                            val inLyricActive = inLyricSpans.any { inPosMs >= it.first && inPosMs <= it.last }
                            val outSpectralActive = outVocalSegments.isNotEmpty() &&
                                (com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer
                                    .valueAt(outVocalSegments, outPosMs.toDouble()) ?: 0f) > vocalDuckThreshold
                            val inSpectralActive = inVocalSegments.isNotEmpty() &&
                                (com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer
                                    .valueAt(inVocalSegments, inPosMs.toDouble()) ?: 0f) > vocalDuckThreshold
                            val outSingsNow = if (!useOnnxVocalScale && outLyricSpans.isNotEmpty()) {
                                outLyricActive
                            } else {
                                outLyricActive || outSpectralActive
                            }
                            val inSingsNow = if (!useOnnxVocalScale && inLyricSpans.isNotEmpty()) {
                                inLyricActive
                            } else {
                                inLyricActive || inSpectralActive
                            }
                            val collision = outSingsNow && inSingsNow
                            val yieldScale = (effectivePlan?.vocalYield ?: 1f).coerceIn(0.35f, 1f)
                            val targetVocalDuck = if (collision) {
                                1f - (0.30f + 0.325f * progress) * yieldScale
                            } else 1f
                            outVocalDuck += (targetVocalDuck - outVocalDuck).coerceIn(-0.08f, 0.08f)
                        } else {
                            outVocalDuck += (1f - outVocalDuck).coerceAtMost(0.08f)
                        }

                        val powerSum = fadeIn * fadeIn + fadeOut * fadeOut
                        val overlapTrim = if (!useMixDsp && powerSum > 1.08f) {
                            (1f / kotlin.math.sqrt(powerSum)).coerceAtLeast(0.72f)
                        } else 1f

                        val inMatchFactor = if (loudnessGain < 1f) {
                            1f + (loudnessGain - 1f) *
                                (1f - com.alananasss.kittytune.audio.automix.MixTransitionPresets
                                    .smoothstep(0.85f, 1f, progress))
                        } else 1f
                        val outMatchFactor = if (loudnessGain > 1f) {
                            1f - (1f - 1f / loudnessGain) *
                                com.alananasss.kittytune.audio.automix.MixTransitionPresets
                                    .smoothstep(0f, 0.15f, progress)
                        } else 1f

                        val releaseRamp = if (!incomingReleased) {
                            0f
                        } else if (plannedIncomingDelayMs > 0L && incomingReleaseAtMs > 0L) {
                            ((android.os.SystemClock.elapsedRealtime() - incomingReleaseAtMs) / 250f).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        val useMidPocketDuck = useMixDsp && outMixDsp?.automation != null
                        if (useMidPocketDuck) {
                            outMixDsp?.midDuckGain = outVocalDuck.coerceIn(0.42f, 1f)
                        } else {
                            outMixDsp?.midDuckGain = 1f
                        }
                        val volVocalDuck = if (useMidPocketDuck) 1f else outVocalDuck

                        val nextNewVol: Float
                        val nextOldVol: Float
                        if (adoptedOutgoingStem != null) {
                            val stemIn = equalPowerIn(0.02f, 0.32f, progress)
                            nextNewVol = if (incomingReleased) targetVolume * stemIn * inMatchFactor * releaseRamp else 0f
                            nextOldVol = targetVolume * outMatchFactor
                        } else {
                            val unmuteRamp = (elapsedMs / 16f).coerceIn(0f, 1f)
                            nextNewVol = if (!incomingReleased) {
                                0f
                            } else if (inDspDrivesGain) {
                                targetVolume * inMatchFactor * releaseRamp * unmuteRamp
                            } else {
                                targetVolume * fadeIn * inMatchFactor * releaseRamp * overlapTrim
                            }
                            nextOldVol = if (outDspDrivesGain) {
                                targetVolume * outMatchFactor * volVocalDuck
                            } else if (tailOwnsOutDeck) {
                                targetVolume * outMatchFactor * maxOf(fadeOut, lastTailWet * 0.85f) * overlapTrim * volVocalDuck
                            } else {
                                targetVolume * outMatchFactor * fadeOut * overlapTrim * volVocalDuck
                            }
                        }
                        if (lastAppliedNewVol < 0f || kotlin.math.abs(nextNewVol - lastAppliedNewVol) >= 0.004f || nextNewVol == 0f || nextNewVol >= targetVolume) {
                            newPlayer.volume = nextNewVol
                            lastAppliedNewVol = nextNewVol
                        }
                        if (lastAppliedOldVol < 0f || kotlin.math.abs(nextOldVol - lastAppliedOldVol) >= 0.004f || nextOldVol == 0f) {
                            oldPlayer.volume = nextOldVol
                            lastAppliedOldVol = nextOldVol
                        }

                        if (preset == null) {
                            if (isDjConstantEnergy) {
                                outDuck?.setMix(0f)
                                inDuck?.setMix(0f)

                                if (!bassSwapped && oldPlayer.currentPosition >= bassSwapAtMs) {
                                    bassSwapped = true
                                }

                                if (!mixDspOwnsBlend) {
                                    if (!bassSwapped) {
                                        setPlayerStemLevels(oldPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 1.0f)
                                        setPlayerStemLevels(newPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 0.0f)
                                    } else {
                                        setPlayerStemLevels(oldPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 0.0f)
                                        setPlayerStemLevels(newPlayerIndex, vocal = 1.0f, drum = 1.0f, bass = 1.0f)
                                    }
                                }
                            } else if (effectivePlan != null) {
                                outDuck?.setMix(equalPowerIn(0.45f, 1f, progress))
                                inDuck?.setMix(1f - equalPowerIn(0f, 0.55f, progress))
                            }
                        }

                        if (elapsedMs >= actualCrossfadeMs) break
                        i++
                        delay(delayMs)
                    }
                    val xeMsg = "XFADE_END elapsedMs=${android.os.SystemClock.elapsedRealtime() - fadeClockStartMs} plannedMs=$actualCrossfadeMs"
                    Log.i("AutomixDiag", xeMsg)
                    com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', xeMsg)

                    val dspTailRingMs = if (outDspDrivesGain) (outMixDsp?.automation?.tailRingUs ?: 0L) / 1_000L else -1L
                    val shouldRunRingOut = if (outDspDrivesGain) {
                        dspTailRingMs > 0L
                    } else {
                        tailOwnsOutDeck && lastTailWet > 0.05f
                    }
                    if (transitionSeq == myTransition && shouldRunRingOut &&
                        oldPlayer.playbackState != Player.STATE_ENDED && oldPlayer.playbackState != Player.STATE_IDLE
                    ) {
                        val outMatchRingFactor = if (loudnessGain > 1f) 1f / loudnessGain else 1f
                        val ringMs = if (outDspDrivesGain) {
                            dspTailRingMs.coerceIn(200L, 1_400L)
                        } else {
                            ((lastTailDelayMs + 150f) * 3f).coerceIn(400f, 1_400f).toLong()
                        }
                        val ringSteps = (ringMs / 40L).coerceAtLeast(1)
                        for (r in 1..ringSteps) {
                            if (transitionSeq != myTransition || !isActive) break
                            if (oldPlayer.playbackState == Player.STATE_ENDED ||
                                oldPlayer.playbackState == Player.STATE_IDLE
                            ) break
                            val phase = r.toFloat() / ringSteps
                            if (!outDspDrivesGain) {
                                if (!useMixDsp) {
                                    outEffects?.setTail(
                                        lastTailWet * (1f - phase),
                                        lastTailDelayMs,
                                        lastTailFeedback,
                                        dryLevel = 0f,
                                    )
                                }
                                oldPlayer.volume = targetVolume * outMatchRingFactor *
                                    lastTailWet * 0.85f * (1f - phase * 0.7f)
                            }
                            delay(40)
                        }
                        outEffects?.resetTail()
                    }
                }
            } finally {
                newPlayer.removeListener(playStateSyncListener)
                val stillOwnsTransition = transitionSeq == myTransition
                try {
                    if (stillOwnsTransition) {
                        val shouldPlayEnd = playWhenReadyRequested && newPlayer.playWhenReady
                        newPlayer.playWhenReady = shouldPlayEnd
                        if (shouldPlayEnd) {
                            newPlayer.play()
                        } else {
                            newPlayer.pause()
                        }
                        if (outMixDsp?.automation?.drivesGain == true) {
                            oldPlayer.volume = 0f
                        } else {
                            rampPlayerVolume(oldPlayer, 0f)
                        }
                        oldPlayer.playWhenReady = false
                        oldPlayer.stop()
                        oldPlayer.clearMediaItems()
                        outMixDsp?.midDuckGain = 1f
                        inMixDsp?.midDuckGain = 1f
                        outMixDsp?.automation = null
                        inMixDsp?.automation = null
                        outEffects?.resetTail()
                        inEffects?.resetTail()
                        rampPlayerVolume(newPlayer, targetVolume)
                    }
                } catch (_: Exception) {}

                if (stillOwnsTransition) {
                    onAutomixAdvance?.invoke(outgoingPlayedFraction)
                }

                val releaseTarget = requestedPlaybackParameters(basePlaybackParams)
                try {
                    if (stillOwnsTransition) {
                        signalsmithProcessors.getOrNull(oldPlayerIndex)?.clearReleaseOverride()
                        seamPrerenderProcessors.getOrNull(oldPlayerIndex)?.clearSeam()
                        if (oldPlayer.playbackParameters != releaseTarget) {
                            oldPlayer.playbackParameters = releaseTarget
                        }
                    }
                } catch (_: Exception) {}

                if (stillOwnsTransition) {
                    crossfadeJob = null
                    heldLimiterJobs.forEach { it.cancel() }
                    heldLimiters.forEach { runCatching { it.setEnabled(false) } }
                    heldLimiters.clear()
                    beatLoopProcessors.forEach { it.disarm() }
                    transitionEffectsProcessors.forEach { it.resetTail() }
                    clearMixPlayback()
                }

                if (stillOwnsTransition) {
                    if (bitPerfectBlocksResample) {
                        try {
                            newPlayer.playbackParameters = PlaybackParameters(1f, 1f)
                        } catch (_: Exception) {}
                    } else {
                        val currentParams = newPlayer.playbackParameters
                        if (currentParams != releaseTarget) {
                            val speedDelta = kotlin.math.abs(currentParams.speed - releaseTarget.speed)
                            val usingSignalsmithRelease = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch()
                            val inSignalsmith = signalsmithProcessors.getOrNull(newPlayerIndex)
                            if (!usingSignalsmithRelease || inSignalsmith == null) {
                                try {
                                    newPlayer.playbackParameters = releaseTarget
                                } catch (_: Exception) {}
                            } else {
                                val pitchDelta = kotlin.math.abs(currentParams.pitch - releaseTarget.pitch)
                                val glideMs = when {
                                    speedDelta >= 0.115f -> 3_200L
                                    speedDelta >= 0.080f -> 2_400L
                                    pitchDelta >= 0.08f -> 2_800L
                                    pitchDelta >= 0.03f -> 2_000L
                                    speedDelta <= 0.02f -> 900L
                                    else -> 1_800L
                                }
                                inSignalsmith.startReleaseGlide(releaseTarget.speed, releaseTarget.pitch, glideMs)
                            }
                        }
                    }
                    fadingPlayer = null
                    activeCrossfadeIncoming = null
                    activeCrossfadeOutgoing = null
                }
            }
        }
    }

    private fun requestedPlaybackParameters(fallback: PlaybackParameters): PlaybackParameters {
        if (bitPerfectBlocksResample) return PlaybackParameters.DEFAULT
        val effects = lastEffectsState ?: return fallback
        return PlaybackParameters(effects.speed, effects.playbackPitch)
    }

    fun applyEffects(state: AudioEffectsState) {
        lastEffectsState = state
        if (isTransitionRunning()) {
        } else if (bitPerfectBlocksResample) {
            try {
                _player1?.playbackParameters = PlaybackParameters(1f, 1f)
                _player2?.playbackParameters = PlaybackParameters(1f, 1f)
            } catch (_: Exception) {}
        } else {
            val pitch = state.playbackPitch
            fun applyTo(player: androidx.media3.common.Player?, idx: Int) {
                val current = player?.playbackParameters ?: return
                val ss = signalsmithProcessors.getOrNull(idx)
                ss?.clearReleaseOverride()
                if (current.speed != state.speed || current.pitch != pitch) {
                    player.playbackParameters = PlaybackParameters(state.speed, pitch)
                } else if (ss != null && com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch()) {
                    ss.applyPlaybackParameters(state.speed, pitch)
                }
            }
            applyTo(_player1, 0)
            applyTo(_player2, 1)
        }

        appContext?.let { ctx ->
            val hapticMgr = com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(ctx)
            hapticMgr.playbackSpeedFactor = state.speed
            hapticMgr.bassBoostMultiplier = if (state.isBassBoostEnabled) (1.0f + state.bassBoostIntensity * 0.8f) else 1.0f
        }

        fxDecks.forEach { it.publish(state) }
        normalizerProcessors.forEach {
            it.setParameters(state.isNormalizationEnabled, state.normalizationLevel)
        }
        safetyLimiterProcessors.forEach {
            it.setEnabled(state.isNormalizationEnabled)
        }

        rainPlayer?.setEnabled(state.isRainEnabled && !bitPerfectBlocksResample)
        rainPlayer?.setVolume(state.rainVolume)
        rainPlayer?.setAmbientType(state.ambientType)
        updateRainPlayback()
    }

    fun updateRainPlayback() {
        val action: () -> Unit = {
            val isMusicPlaying = if (bitPerfectBlocksResample) false else try {
                val p1 = _player1
                val p2 = _player2
                val fp = fadingPlayer
                (p1?.isPlaying == true) || (p2?.isPlaying == true) || (fp?.isPlaying == true)
            } catch (_: Exception) {
                false
            }
            val rp = rainPlayer
            if (rp != null) rp.setMusicPlaying(isMusicPlaying)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            scope.launch { action() }
        }
    }

    fun applyEqualizer(state: EqualizerState) {
        fxDecks.forEach { it.applyEqualizer(state) }
    }

    fun setGlobalStemLevels(vocal: Float, drum: Float, bass: Float) {
        djStemProcessors.forEach {
            it.setStemLevels(vocal = vocal, drum = drum, bass = bass)
        }
    }

    fun setPlayerStemLevels(playerIndex: Int, vocal: Float, drum: Float, bass: Float) {
        djStemProcessors.getOrNull(playerIndex)?.setStemLevels(vocal = vocal, drum = drum, bass = bass)
    }

    fun triggerStemDropCut(outgoingPlayerIndex: Int = -1) {
        val targetIdx = if (outgoingPlayerIndex >= 0) outgoingPlayerIndex else (activePlayerIndex - 1)
        djStemProcessors.getOrNull(targetIdx)?.triggerDropBassCut()
    }

}
