package com.alananasss.kittytune.ui.player

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.CopyOnWriteArrayList
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.*
import com.alananasss.kittytune.data.sync.SyncLog
import com.alananasss.kittytune.data.sync.ConnectManager
import com.alananasss.kittytune.data.sync.ConnectPeerState
import com.alananasss.kittytune.data.sync.ConnectMessage
import com.alananasss.kittytune.data.sync.PlaybackSnapshot
import com.alananasss.kittytune.data.sync.SyncPlayback
import com.alananasss.kittytune.data.sync.SyncScheduler
import com.alananasss.kittytune.data.sync.SyncPeers
import kotlinx.coroutines.flow.first
import com.alananasss.kittytune.data.spotify.SpotifyArtistRef
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.savedArtworkUri
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.RadioEligibility
import com.alananasss.kittytune.ui.common.AchievementNotificationManager
import com.alananasss.kittytune.ui.common.AchievementNotification
import com.alananasss.kittytune.data.local.LyricsAlignment
import com.alananasss.kittytune.data.local.LyricsDisplayState
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.together.TOGETHER_SYNC_TOLERANCE_MS
import com.alananasss.kittytune.data.together.TogetherSyncPlayback
import com.alananasss.kittytune.data.local.gridTrust
import com.alananasss.kittytune.data.local.trustedAnchorMs
import com.alananasss.kittytune.data.network.LrcLibClient
import com.alananasss.kittytune.data.ListeningStatsRepository
import com.alananasss.kittytune.data.network.LrcLibResponse
import com.alananasss.kittytune.data.network.MusixmatchClient
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker
import com.alananasss.kittytune.data.network.MAX_SOUNDCLOUD_COMMENT_LENGTH
import com.alananasss.kittytune.data.network.MobileCreateCommentRequest
import com.alananasss.kittytune.data.network.SoundCloudCommentError
import com.alananasss.kittytune.data.network.classifySoundCloudCommentError
import com.alananasss.kittytune.data.network.ensureReplyMention
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.data.network.fetchTracksByIdStringMobile
import com.alananasss.kittytune.data.network.normalizeMobileCommentBody
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.data.network.resolveMobileCommentTrackTime
import com.alananasss.kittytune.domain.*
import com.alananasss.kittytune.data.sync.ConnectAiVerdict
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import com.alananasss.kittytune.ui.player.lyrics.isLeadVocal
import com.alananasss.kittytune.ui.player.lyrics.parseLrcLibLyrics
import com.alananasss.kittytune.ui.player.lyrics.parseLyrics
import com.google.gson.Gson
import kotlinx.coroutines.*
import androidx.compose.runtime.snapshotFlow
import com.alananasss.kittytune.data.translation.LyricsToTranslate
import com.alananasss.kittytune.data.translation.LyricsTranslation
import com.alananasss.kittytune.data.translation.LyricsTranslationStatus
import com.alananasss.kittytune.data.translation.TranslationAsk
import com.alananasss.kittytune.data.translation.TranslationConfig
import com.alananasss.kittytune.data.translation.TranslationFailure
import com.alananasss.kittytune.data.translation.TranslationLanguages
import com.alananasss.kittytune.data.translation.TranslationSettings
import com.alananasss.kittytune.data.translation.Translator
import com.alananasss.kittytune.core.str
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

import com.alananasss.kittytune.data.lyrics.providers.*
import com.alananasss.kittytune.data.lyrics.clients.*
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.audio.ai.AiDetectionManager
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.filter

enum class CommentSort(val value: String, @param:StringRes val labelResId: Int) {
    NEWEST("newest", R.string.sort_newest),
    TIMESTAMP("track-timestamp", R.string.sort_timestamp),
    OLDEST("oldest", R.string.sort_oldest),
    POPULAR("popular", R.string.profile_tab_popular),
}

enum class LyricsMode { SYNCED, PLAIN }


private const val MIX_AFTER_SEEK_MS = 500L
private const val LYRICS_MIX_LEAD_MS = 700L

class PlayerViewModel(application: Application) : AndroidViewModel(application),
    com.alananasss.kittytune.data.together.TogetherPlayer {

    private var lastSeekTimestamp: Long = 0L
    private var remoteDeviceId by mutableStateOf<String?>(null)
    val isRemotePlayback: Boolean get() = remoteDeviceId != null
    private var remotePeer by mutableStateOf<ConnectPeerState?>(null)
    private var connectAiVerdict by mutableStateOf<Pair<PlaybackTrackKey, ConnectAiVerdict>?>(null)
    private var localAiResult by mutableStateOf<AiDetectionManager.Result?>(null)
    private var remotePosition by mutableLongStateOf(0L)
    private var remoteScrubPosition by mutableLongStateOf(0L)
    private var remoteTrackLiked by mutableStateOf(false)
    private var remoteTicker: Job? = null
    private var remoteVolumeJob: Job? = null
    private var applyingConnectCommand = false
    private var retryAttempts = 0
    val playbackDeviceLabel: String?
        get() = remoteDeviceId?.let { id ->
            val peer = remotePeer
            val name = peer?.name ?: com.alananasss.kittytune.data.sync.SyncPeers.find(id)?.label.orEmpty()
            val app = com.alananasss.kittytune.KittyTuneApp.instance
            if (peer?.connected == true) app.getString(R.string.connect_playing_on, name)
            else "$name · ${app.getString(R.string.connect_offline)}"
        }
    val uiIsLiked: Boolean get() = if (isRemotePlayback) remotePeer?.snapshot?.isLiked ?: remoteTrackLiked else isLiked
    var uiCurrentTrack: Track?
        get() = if (isRemotePlayback) com.alananasss.kittytune.data.sync.RemoteQueueArtwork.withCover(remotePeer?.snapshot?.currentTrack) else currentTrack
        set(value) { currentTrack = value }
    var uiIsPlaying: Boolean
        get() = if (isRemotePlayback) remotePeer?.isPlaying == true else (isPlaying || (isLoading && playWhenReady))
        set(value) { isPlaying = value }
    var uiDuration: Long
        get() = if (isRemotePlayback) remotePeer?.snapshot?.playbackDurationMs ?: 0L else duration
        set(value) { duration = value }
    var uiCurrentPosition: Long
        get() = if (isRemotePlayback) { if (isScrubbing) remoteScrubPosition else remotePosition } else currentPosition
        set(value) { if (isRemotePlayback) remoteScrubPosition = value else currentPosition = value }
    var uiQueueState: List<Track>
        get() = if (isRemotePlayback) com.alananasss.kittytune.data.sync.RemoteQueueArtwork.withCovers(remotePeer?.snapshot?.queue.orEmpty()) else queueState
        set(value) { queueState = value }
    var uiCurrentQueueIndex: Int
        get() = if (isRemotePlayback) remotePeer?.snapshot?.currentIndex ?: -1 else currentQueueIndex
        set(value) { currentQueueIndex = value }
    var uiShuffleEnabled: Boolean
        get() = remotePeer?.snapshot?.shuffleEnabled ?: shuffleEnabled
        set(value) { shuffleEnabled = value }
    var uiRepeatMode: RepeatMode
        get() = remotePeer?.snapshot?.repeatMode?.let { runCatching { RepeatMode.valueOf(it) }.getOrDefault(RepeatMode.NONE) } ?: repeatMode
        set(value) { repeatMode = value }

    val supportsPitchControl: Boolean
        get() = !isRemotePlayback || remotePeer?.snapshot?.pitchEnabled != null

    val playbackControls: AudioEffectsState
        get() {
            if (!isRemotePlayback) return effectsState
            val remote = remotePeer?.snapshot
            return effectsState.copy(
                speed = uiPlaybackSpeed,
                isPitchEnabled = remote?.pitchEnabled == true,
                fixedPitch = remote?.fixedPitch?.takeIf { it in 0.5f..2f },
            )
        }

    val uiPlaybackSpeed: Float
        get() = if (isRemotePlayback) remotePeer?.snapshot?.playbackSpeed ?: 1f else effectsState.speed

    val uiAiDetectionResult: AiDetectionManager.Result?
        get() = aiVerdictFor(uiCurrentTrack)?.let {
            AiDetectionManager.Result(it.score, it.isAi, AiDetectionManager.Status.DONE)
        } ?: localAiResult.takeUnless { isRemotePlayback || it?.status == AiDetectionManager.Status.DONE }

    private fun aiVerdictFor(track: Track?): ConnectAiVerdict? =
        connectAiVerdict?.takeIf { it.first == track?.playbackKey() }?.second

    private fun rememberAiVerdict(track: Track?, verdict: ConnectAiVerdict?) {
        if (track != null && verdict != null && verdict.score in 0f..1f) {
            connectAiVerdict = track.playbackKey() to verdict
        }
    }

    internal fun remotePositionForLyrics(): Long =
        if (isScrubbing) uiCurrentPosition else remotePeer?.position() ?: 0L

    private fun routeRemote(action: String, value: Long = 0, value2: Long = 0, state: PlaybackSnapshot? = null): Boolean {
        if (applyingConnectCommand) return false
        val id = ConnectManager.selectedDevice.value ?: return false
        ConnectManager.command(id, action, value, state, value2, remotePeer?.takeIf { it.deviceId == id })
        return true
    }

    private fun observeConnectPlayer() {
        viewModelScope.launch {
            AiDetectionManager.result.collect { result ->
                localAiResult = result
                if (result?.status == AiDetectionManager.Status.DONE && ConnectManager.selectedDevice.value == null) {
                    val track = currentTrack ?: return@collect
                    rememberAiVerdict(track, ConnectAiVerdict(result.score, result.isAi))
                    ConnectManager.publish(connectSnapshot())
                }
            }
        }
        viewModelScope.launch {
            ConnectManager.feedback.collect { message ->
                if (message.isNotBlank() && message != "✓") _uiEvent.emit(message)
            }
        }
        viewModelScope.launch {
            DownloadManager.playlistEditEvents.collect { event ->
                if (event !is DownloadManager.PlaylistEditEvent.SpilledToPart) stopQuickAdding(event.playlistId)
                when {
                    event is DownloadManager.PlaylistEditEvent.Full && !playerPrefs.getPlaylistOverflowPartsEnabled() ->
                        _playlistFullNotice.emit(
                            getQuantityString(R.plurals.playlist_full_enable_parts, event.rejected, event.rejected)
                        )
                    event is DownloadManager.PlaylistEditEvent.Full ->
                        _uiEvent.emit(getQuantityString(R.plurals.playlist_full_tracks_not_added, event.rejected, event.rejected))
                    event is DownloadManager.PlaylistEditEvent.SpilledToPart ->
                        _uiEvent.emit(getString(R.string.playlist_spilled_to_part, event.partTitle))
                    else -> _uiEvent.emit(getString(R.string.playlist_sync_failed))
                }
            }
        }
        viewModelScope.launch {
            com.alananasss.kittytune.audio.automix.AutomixManager.automixNotices.collect { notice ->
                val text = when (notice.reason) {
                    com.alananasss.kittytune.audio.automix.AutomixManager.AutomixNotice.Reason.LOW_CONFIDENCE ->
                        getString(R.string.automix_notice_low_confidence)
                    com.alananasss.kittytune.audio.automix.AutomixManager.AutomixNotice.Reason.TRIGGER_OUT_OF_RANGE ->
                        getString(R.string.automix_notice_trigger_out_of_range)
                    com.alananasss.kittytune.audio.automix.AutomixManager.AutomixNotice.Reason.HAND_ANCHOR_ABANDONED ->
                        getString(R.string.automix_notice_hand_anchor_abandoned)
                    com.alananasss.kittytune.audio.automix.AutomixManager.AutomixNotice.Reason.ANALYSIS_PENDING ->
                        getString(R.string.automix_notice_analysis_pending)
                    com.alananasss.kittytune.audio.automix.AutomixManager.AutomixNotice.Reason.PAIR_REFUSED ->
                        getString(R.string.automix_notice_pair_refused)
                }
                emitUiEvent(text)
            }
        }
        viewModelScope.launch {
            combine(ConnectManager.peers, ConnectManager.selectedDevice, ConnectManager.visible) { peers, id, visible ->
                Triple(id, id?.let(peers::get), visible)
            }.collect { (id, peer, visible) ->
                val previousTrack = uiCurrentTrack
                val previousDuration = uiDuration
                remoteDeviceId = id
                remotePeer = peer
                peer?.snapshot?.let { remote ->
                    viewModelScope.launch(Dispatchers.IO) {
                        com.alananasss.kittytune.data.sync.RemoteQueueArtwork.fill(remote.queue, remote.currentIndex) { ids -> api.fetchTracksByIdStringMobile(ids) }
                    }
                }
                remotePosition = peer?.position() ?: 0L
                if (id != null && MusicManager.player.isPlaying) MusicManager.player.pause()
                val displayedTrack = uiCurrentTrack
                rememberAiVerdict(peer?.track, peer?.snapshot?.aiVerdict)
                val remoteLiked = peer?.snapshot?.isLiked
                remoteTrackLiked = remoteLiked ?: (displayedTrack?.let { LikeRepository.isTrackLiked(it.id) } == true)
                if (remoteLiked != null && displayedTrack != null) {
                    val localLiked = LikeRepository.isTrackLiked(displayedTrack.id)
                    if (remoteLiked != localLiked) {
                        if (remoteLiked) LikeRepository.addLike(displayedTrack) else LikeRepository.removeLike(displayedTrack.id)
                    }
                }
                val learnedFullDuration = isRemotePlayback && previousDuration <= 45_000L && uiDuration > 45_000L &&
                    (displayedTrack?.actualDurationMs ?: 0L) <= 45_000L
                if (displayedTrack?.playbackKey() != previousTrack?.playbackKey() || learnedFullDuration) {
                    loadLyrics(displayedTrack)
                }
                remoteTicker?.cancel()
                if (visible && peer?.isPlaying == true) {
                    remoteTicker = viewModelScope.launch {
                        while (isActive) { if (!isScrubbing) remotePosition = peer.position(); delay(250) }
                    }
                }
            }
        }
    }

    private val gson = com.alananasss.kittytune.utils.AppUtils.gson
    val api = RetrofitClient.create(application)
    private val context get() = getApplication<Application>().applicationContext
    val playerPrefs = PlayerPreferences(context)
    private val pendingFxSaves = kotlinx.coroutines.channels.Channel<AudioFxPreset>(
        kotlinx.coroutines.channels.Channel.CONFLATED
    ).also { queue ->
        val prefs = playerPrefs
        CoroutineScope(Dispatchers.IO).launch {
            for (snapshot in queue) {
                delay(120)
                val latest = queue.tryReceive().getOrNull() ?: snapshot
                prefs.saveAudioControls(latest.effects, latest.equalizer)
            }
        }
    }

    private val tokenManager = TokenManager(context)

    suspend fun getWaveformForTrack(track: Track): FloatArray? {
        return com.alananasss.kittytune.data.WaveformRepository.getWaveform(context, track, api)
    }

    fun prefetchWaveformsForQueue(centerIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val start = (centerIndex - 2).coerceAtLeast(0)
            val end = (centerIndex + 5).coerceAtMost(_queue.size - 1)
            for (i in start..end) {
                _queue.getOrNull(i)?.let { t ->
                    com.alananasss.kittytune.data.WaveformRepository.prefetchWaveform(context, t, api)
                }
            }
        }
    }

    private val _uiEvent = MutableSharedFlow<String>()
    val uiEvent = _uiEvent.asSharedFlow()

    private val _playlistFullNotice = MutableSharedFlow<String>()
    val playlistFullNotice = _playlistFullNotice.asSharedFlow()

    var currentUserId by mutableLongStateOf(playerPrefs.getCachedUserId())
    var currentUser by mutableStateOf<User?>(
        if (playerPrefs.getCachedUserId() != 0L) {
            User(playerPrefs.getCachedUserId(), playerPrefs.getCachedUsername() ?: "", null)
        } else null
    )
    var currentTrack by mutableStateOf<Track?>(null)
    var currentStreamSource by mutableStateOf<String?>(null)
    var fullPlayerSourceIndicatorEnabled by mutableStateOf(playerPrefs.getFullPlayerSourceIndicatorEnabled())
        private set

    fun updateFullPlayerSourceIndicatorEnabled(enabled: Boolean) {
        fullPlayerSourceIndicatorEnabled = enabled
        playerPrefs.setFullPlayerSourceIndicatorEnabled(enabled)
    }

    var isPlaying by mutableStateOf(false)
    var playWhenReady by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var duration by mutableLongStateOf(0L)
    var currentPosition by mutableLongStateOf(0L)
    var isScrubbing by mutableStateOf(false)
    var isPlayerExpanded by mutableStateOf(false)
    var isTransitionEditorActive by mutableStateOf(false)
    var isSidePlayerOpen by mutableStateOf(false)
    var isTabletSplitMode by mutableStateOf(true)
    var isLiked by mutableStateOf(false)
    var backgroundColor by mutableStateOf(Color(0xFF1E1E1E))
    var currentAnimatedCoverUrl by mutableStateOf<String?>(null)
    var currentAnimatedCoverTallUrl by mutableStateOf<String?>(null)
    val hasLyrics by derivedStateOf { lyricsLines.isNotEmpty() || !rawPlainLyrics.isNullOrBlank() }
    var commentSort by mutableStateOf(CommentSort.NEWEST)

    data class WaveformReactionParticle(
        val id: String = java.util.UUID.randomUUID().toString(),
        val emoji: String,
        val avatarUrl: String?,
        val timestamp: Long
    )

    var activeWaveformReaction by mutableStateOf<WaveformReactionParticle?>(null)
    var trackReactionCounts by mutableStateOf<Map<String, Int>>(emptyMap())
    var trackReactionUsers by mutableStateOf<Map<String, List<TrackReactionUserItem>>>(emptyMap())
    var isReactionsLoading by mutableStateOf(false)

    var currentContext by mutableStateOf<PlaybackContext?>(null)

    val automixDebugInfo = com.alananasss.kittytune.audio.automix.AutomixManager.automixDebugInfo
    val isAutomixing = com.alananasss.kittytune.audio.automix.AutomixManager.isAutomixing
    val mixBeatsLeft = com.alananasss.kittytune.audio.automix.AutomixManager.mixBeatsLeft

    @Volatile
    private var isRestoringSession = true
    @Volatile
    private var sessionSuperseded = false
    private var syncPlaybackReady = false
    private var lastAppliedRemotePlaybackAtMs = 0L

    val player: ExoPlayer
        get() {
            try {
                return MusicManager.player
            } catch (_: IllegalStateException) {
                MusicManager.init(context)
                MusicManager.player.addListener(playerListener)
                MusicManager.applyEffects(effectsState)
                MusicManager.applyEqualizer(equalizerState)
                return MusicManager.player
            }
        }

    var effectsState by mutableStateOf(
        runCatching {
            playerPrefs.getLastEffects().copy(isEqualizerEnabled = playerPrefs.getEqualizerState().isEnabled)
        }.getOrElse { AudioEffectsState() }
    )
    var equalizerState by mutableStateOf(
        runCatching { playerPrefs.getEqualizerState() }.getOrElse { EqualizerState() }
    )

    var audioFxPresets by mutableStateOf(playerPrefs.getAudioFxPresets())
        private set
    private var audioFxPresetActivation by mutableStateOf(playerPrefs.getAudioFxPresetActivation())

    val currentAudioFxPreset: AudioFxPreset
        get() = AudioFxPreset(effectsState.copy(isEqualizerEnabled = equalizerState.isEnabled), equalizerState)

    val activeAudioFxPresetName: String?
        get() {
            val current = currentAudioFxPreset.portable()
            audioFxPresetActivation?.name?.let { if (audioFxPresets[it] == current) return it }
            return audioFxPresets.entries.firstOrNull { it.value == current }?.key
        }

    fun isAudioFxPresetActive(name: String): Boolean = audioFxPresets[name] == currentAudioFxPreset.portable()
    var speedDivisions by mutableStateOf(playerPrefs.getSpeedDivisions())
        private set
    val isPreciseSpeedEnabled: Boolean get() = speedDivisions != 10

    var isHapticsEnabled by mutableStateOf(playerPrefs.getHapticsEnabled())
        private set
    var hapticsStrength by mutableStateOf(playerPrefs.getHapticsStrength())
        private set

    fun toggleHaptics(enabled: Boolean? = null) {
        val newState = enabled ?: !isHapticsEnabled
        isHapticsEnabled = newState
        playerPrefs.setHapticsEnabled(newState)
        com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context).setHapticsEnabled(newState)
    }

    fun updateHapticsStrength(strength: Float) {
        val clamped = strength.coerceIn(0f, 100f)
        hapticsStrength = clamped
        playerPrefs.setHapticsStrength(clamped)
        com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context).setVibrationStrength(clamped)
    }

    var repeatMode by mutableStateOf(playerPrefs.getLastRepeatMode())
    var shuffleEnabled by mutableStateOf(playerPrefs.getLastShuffleEnabled())
    var isQueuePreserveUpcomingEnabled by mutableStateOf(playerPrefs.getQueuePreserveUpcomingOnJump())
    var isQueueAutoArchiveEnabled by mutableStateOf(playerPrefs.getQueueAutoArchiveEnabled())
    private val radioOwner = QueueRadioOwner()
    private var boundPlayer: ExoPlayer? = null

    fun toggleQueuePreserveUpcoming(enabled: Boolean? = null) {
        val newState = enabled ?: !isQueuePreserveUpcomingEnabled
        isQueuePreserveUpcomingEnabled = newState
        playerPrefs.setQueuePreserveUpcomingOnJump(newState)
    }

    fun toggleQueueAutoArchive(enabled: Boolean? = null) {
        val newState = enabled ?: !isQueueAutoArchiveEnabled
        isQueueAutoArchiveEnabled = newState
        playerPrefs.setQueueAutoArchiveEnabled(newState)
    }

    var repostedTrackIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    var dismissedTrack by mutableStateOf<Track?>(null)
    var dismissedQueue by mutableStateOf<List<Track>>(emptyList())
    var dismissedQueueIndex by mutableIntStateOf(-1)
    var dismissedPosition by mutableLongStateOf(0L)
    var showDismissUndoBar by mutableStateOf(false)
    var isMiniPlayerDismissing by mutableStateOf(false)

    var showAiSkipUndoBar by mutableStateOf(false)
    var aiSkippedTrack by mutableStateOf<Track?>(null)
    private var aiSkippedQueueIndex = -1
    private var aiSkippedWasBlocked = false
    val whitelistedAiTrackIds = mutableSetOf<Long>()

    var showMenuSheet by mutableStateOf(false)
    var showAiDetectionSheet by mutableStateOf(false)
    var showConnectSheet by mutableStateOf(false)
    var showConnectDialog by mutableStateOf(false)
    var showLiveListenSheet by mutableStateOf(false)
    var showQueueHistorySheet by mutableStateOf(false)
    var showQueueArchivedUndoBar by mutableStateOf(false)
    var lastArchivedQueueId by mutableStateOf<String?>(null)
    private var queueArchivedUndoJob: Job? = null

    var shareCardTrack by mutableStateOf<Track?>(null)
        private set

    var shareCardArtwork by mutableStateOf<Bitmap?>(null)
        private set

    var shareCardLyrics by mutableStateOf<List<String>>(emptyList())
        private set

    var shareCardAllLyrics by mutableStateOf<List<String>>(emptyList())
        private set

    fun openShareCard(track: Track) {
        shareCardTrack = track
        shareCardArtwork = null
        shareCardAllLyrics = lyricsLines.filter { it.text.isNotBlank() }.map { it.text }
        shareCardLyrics = lyricsSnippetAt(currentPosition)
        showMenuSheet = false
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { loadBitmap(track.fullResArtwork) }
            if (shareCardTrack?.id == track.id) shareCardArtwork = bitmap
        }
    }

    fun dismissShareCard() {
        shareCardTrack = null
        shareCardArtwork = null
        shareCardLyrics = emptyList()
        shareCardAllLyrics = emptyList()
    }

    private fun lyricsSnippetAt(positionMs: Long): List<String> {
        val lines = lyricsLines.filter { it.text.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val start = lines.indexOfLast { it.startTime <= positionMs }.coerceAtLeast(0)
        return lines.drop(start).take(2).map { it.text }
    }
    var navigateToPlaylistId by mutableStateOf<String?>(null)
    var trackForMenu by mutableStateOf<Track?>(null)
    var playlistForMenu by mutableStateOf<Playlist?>(null)
    var showPlaylistOptionsSheet by mutableStateOf(false)
    var menuContextPlaylistId by mutableStateOf<Long?>(null)
    var menuContextQueueIndex by mutableStateOf<Int?>(null)
    var isMenuContextFromPlayer by mutableStateOf(false)

    var socialLikers by mutableStateOf<List<User>>(emptyList())
    var isSocialLikersLoading by mutableStateOf(false)
    private var socialProofTrackId: Long? = null

    var selectedTrackForSheet by mutableStateOf<Track?>(null)
    var isLocalDetailsMode by mutableStateOf(false)
    var localFilePathForDetails by mutableStateOf<String?>(null)

    var showDetailsSheet by mutableStateOf(false)

    var showSelectArtistDialog by mutableStateOf(false)
    var selectedArtistDialogTrack by mutableStateOf<Track?>(null)
    var selectArtistOptions by mutableStateOf<List<SpotifyArtistRef>>(emptyList())

    var showCommentsSheet by mutableStateOf(false)
    val commentsList = mutableStateListOf<Comment>()
    var isCommentsLoading by mutableStateOf(false)
    var commentsErrorMessage by mutableStateOf<String?>(null)
    var commentsErrorNeedsLogin by mutableStateOf(false)
    var commentsActionError by mutableStateOf<String?>(null)
    var commentsActionErrorNeedsLogin by mutableStateOf(false)
    var showConfirmEmailDialog by mutableStateOf(false)
    var isResendingConfirmationEmail by mutableStateOf(false)
    var confirmEmailErrorMessage by mutableStateOf<String?>(null)
    var commentNextHref: String? = null
    private var commentNextCursor: String? = null
    private val commentPageRequests = CommentPageRequests()
    internal var commentPageTrack by mutableStateOf<Track?>(null)
        private set
    private val drafts = mutableMapOf<Long, androidx.compose.runtime.MutableState<String>>()
    internal fun commentDraft(id: Long) = drafts.getOrPut(id) { mutableStateOf("") }
    private val commentWrites = mutableSetOf<Long>()
    private val postsDuringLoad = mutableListOf<Pair<Comment, Long?>>()
    private val deletedComments = mutableSetOf<Long>()
    private val confirmedLikes = mutableMapOf<Long, Pair<Boolean, Int>>()
    var isPostingComment by mutableStateOf(false)

    var replyingToComment by mutableStateOf<Comment?>(null)
    private var commentsComposerTrackId: Long? = null

    private var _showAddToPlaylistSheet by mutableStateOf(false)
    var showAddToPlaylistSheet: Boolean
        get() = _showAddToPlaylistSheet
        set(value) {
            _showAddToPlaylistSheet = value
            if (value) {
                fetchOnlinePlaylistsForAdd()
            } else {
                targetPlaylistForBulkAdd = null
                tracksToAddInBulk = null
                noticeToMove = null
            }
        }

    private val quickAddPlaylist = QuickAddPlaylist()
    var playlistAddNotice by mutableStateOf<PlaylistAddNotice?>(null)
        private set
    private var playlistAddCount = 0

    var trackRemovalNotice by mutableStateOf<com.alananasss.kittytune.data.TrackRemovalNotice?>(null)
        private set
    private var trackRemovalCount = 0

    private var noticeToMove: PlaylistAddNotice? = null
    var tracksToAddInBulk by mutableStateOf<List<Track>?>(null)
    var targetPlaylistForBulkAdd by mutableStateOf<LocalPlaylist?>(null)
    val userPlaylists = mutableStateListOf<LocalPlaylist>()

    private fun fetchOnlinePlaylistsForAdd() {
        if (TokenManager(context).isGuestMode() || !com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(
                context
            )
        ) return
        viewModelScope.launch {
            try {
                val api = RetrofitClient.create(context)
                val online = com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                    .fetchMyPlaylistsAndReposts(api)
                    .created
                    .map { it.playlist }
                val onlineMap = online.associateBy { it.id }

                for (i in userPlaylists.indices) {
                    val current = userPlaylists[i]
                    val onlinePl = onlineMap[current.id]
                    if (onlinePl != null) {
                        val realCount = onlinePl.trackCount ?: current.trackCount
                        val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${current.id}.jpg")
                        val localCoverPath = current.localCoverPath ?: if (localCoverFile.exists()) localCoverFile.absolutePath else null
                        val realArt = localCoverPath ?: onlinePl.fullResArtwork.takeIf { it.isNotBlank() } ?: current.artworkUrl
                        val realTitle = onlinePl.title.takeIf { !it.isNullOrBlank() } ?: current.title
                        if (realCount != current.trackCount || realArt != current.artworkUrl || realTitle != current.title || localCoverPath != current.localCoverPath) {
                            userPlaylists[i] = current.copy(
                                trackCount = realCount,
                                artworkUrl = realArt,
                                localCoverPath = localCoverPath,
                                title = realTitle
                            )
                        }
                    }
                }

                val currentLocalIds = userPlaylists.map { it.id }.toSet()
                val newPlaylists = online.filter { !currentLocalIds.contains(it.id) }.map {
                    val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${it.id}.jpg")
                    val localCover = if (localCoverFile.exists()) localCoverFile.absolutePath else null
                    LocalPlaylist(
                        id = it.id,
                        title = it.title ?: "",
                        artist = it.user?.username ?: "",
                        artworkUrl = localCover ?: it.fullResArtwork,
                        localCoverPath = localCover,
                        trackCount = it.trackCount ?: 0,
                        isUserCreated = true
                    )
                }
                userPlaylists.addAll(newPlaylists)
            } catch (_: Exception) {
            }
        }
    }

    private val _originalQueue = CopyOnWriteArrayList<Track>()
    private val _queue = CopyOnWriteArrayList<Track>()
    val queue: List<Track> get() = _queue
    var queueState by mutableStateOf<List<Track>>(emptyList())
        private set
    var currentQueueIndex by mutableIntStateOf(-1)

    var isPreciseLyricsSearchEnabled by mutableStateOf(playerPrefs.getPreciseLyricsSearchEnabled())
    var showLyricsSheet by mutableStateOf(false)
    var showEqualizerScreen by mutableStateOf(false)
    var isSleepScreenOpen by mutableStateOf(false)
    var lyricsLines = mutableStateListOf<LyricLine>()
    private val rawLyricsLines = mutableListOf<LyricLine>()

    private fun setAndFilterLyricsLines(lines: List<LyricLine>) {
        rawLyricsLines.clear()
        rawLyricsLines.addAll(lines)
        val words = LyricWords(
            texts = lines.map { it.text.trim() }.filter { it.isNotEmpty() }.distinct(),
            translations = lines.filter { !it.translation.isNullOrBlank() }.associate { it.text.trim() to it.translation!!.trim() },
        )
        if (words != lyricWords) {
            lyricWords = words
            lyricTranslations = emptyMap()
            lyricRomanizations = emptyMap()
        }
        applyTrimToLyricsLines()
    }

    private fun clearLyricsLinesAll() {
        setAndFilterLyricsLines(emptyList())
    }

    private fun applyTrimToLyricsLines() {
        val dur = uiDuration.takeIf { it > 0L }
            ?: uiCurrentTrack?.actualDurationMs
            ?: 0L
        val filtered = LyricsUtils.filterLyricsForTrim(rawLyricsLines, currentTrim, dur).map { line ->
            val text = line.text.trim()
            line.copy(
                translation = lyricTranslations[text],
                romanization = if (anyRomanizationEnabled) line.romanization ?: lyricRomanizations[text] else null,
            )
        }
        if (filtered.size == lyricsLines.size) {
            filtered.forEachIndexed { i, line -> if (lyricsLines[i] != line) lyricsLines[i] = line }
        } else {
            lyricsLines.clear()
            lyricsLines.addAll(filtered)
        }
        MusicManager.currentLyricsFlow.value = filtered
    }

    private fun reapplyTrimToLyricsLines(trackId: Long?) {
        if (trackId != null && uiCurrentTrack?.id == trackId && rawLyricsLines.isNotEmpty()) {
            applyTrimToLyricsLines()
            lyricsRevision++
        }
    }

    private fun healSnippetDurationIfNeeded(realDurationMs: Long) {
        if (realDurationMs <= 45_000L) return
        val track = currentTrack ?: return
        if (track.actualDurationMs > 45_000L) return
        val healed = track.copy(fullDuration = realDurationMs, durationMs = realDurationMs)
        currentTrack = healed
        MusicManager.currentTrack = healed
        val idx = currentQueueIndex
        if (idx in _queue.indices && _queue[idx].id == healed.id) {
            _queue[idx] = healed
        }
        LikeRepository.healSnippetDuration(healed.id, realDurationMs)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val dao = AppDatabase.getDatabase(getApplication()).downloadDao()
                val existing = dao.getTrack(healed.id)
                if (existing != null && existing.duration <= 45_000L) {
                    dao.updateTrackDuration(existing.id, realDurationMs)
                }
            } catch (_: Exception) {}
        }
    }
    var lyricsRevision by mutableIntStateOf(0)
    var isLyricsLoading by mutableStateOf(false)
    var isSearchingLyrics by mutableStateOf(false)
    var isManualSearchLoading by mutableStateOf(false)
    var manualSearchQuery by mutableStateOf("")
    val lyricSearchResults = mutableStateListOf<LrcLibResponse>()
    var manualSearchProvider by mutableStateOf("ALL")
    val unifiedLyricSearchResults = mutableStateListOf<UnifiedLyricResult>()
    val pendingLyricSources = mutableStateListOf<com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider>()
    var lyricSearchTrackId by mutableStateOf<Long?>(null)
    private var lyricsSelection by mutableStateOf<LyricsPayload?>(null)
    val currentLyricsSource: String? get() = lyricsSelection?.provider
    val currentLyricsResultKey: String?
        get() = lyricsSelection?.let { selection ->
            selection.resultId?.let { "${PreferredLyricsProvider.fromName(selection.provider)?.name ?: selection.provider}/$it" }
        }
    val hasSelectedResultWithoutLyrics: Boolean get() = lyricsSelection?.noLyrics == true
    private var hasManualLyricsSelection = false
    private var manualSearchGeneration = 0
    private var lyricsMxmTrackId by mutableStateOf<Long?>(null)

    private var lyricsAreOwn by mutableStateOf(false)

    var lyricsFontSize by mutableFloatStateOf(playerPrefs.getLyricsFontSize())
    var quickLyricsTab by mutableIntStateOf(playerPrefs.getQuickLyricsTab())
        private set

    fun updateQuickLyricsTab(tabIndex: Int) {
        quickLyricsTab = tabIndex
        playerPrefs.setQuickLyricsTab(tabIndex)
    }

    var lyricsAlignment by mutableStateOf(playerPrefs.getLyricsAlignment())
    var lyricsProvider by mutableStateOf(playerPrefs.getLyricsProvider())
        private set
    var isLyricsTranslationEnabled by mutableStateOf(playerPrefs.getLyricsTranslationEnabled())
        private set
    var lyricsFullScreenTranslationEnabled by mutableStateOf(playerPrefs.getLyricsTranslationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarTranslationEnabled by mutableStateOf(playerPrefs.getLyricsTranslationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set
    val anyTranslationEnabled: Boolean
        get() = isLyricsTranslationEnabled || lyricsFullScreenTranslationEnabled || lyricsSidebarTranslationEnabled

    var lyricsTranslationLang by mutableStateOf(playerPrefs.getLyricsTranslationLang())
        private set
    var isRomanizationEnabled by mutableStateOf(playerPrefs.getLyricsRomanizationEnabled())
        private set
    var lyricsFullScreenRomanizationEnabled by mutableStateOf(playerPrefs.getLyricsRomanizationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarRomanizationEnabled by mutableStateOf(playerPrefs.getLyricsRomanizationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set
    val anyRomanizationEnabled: Boolean
        get() = isRomanizationEnabled || lyricsFullScreenRomanizationEnabled || lyricsSidebarRomanizationEnabled

    var isWordSyncEnabled by mutableStateOf(playerPrefs.getLyricsWordSyncEnabled())
        private set
    var lyricsFullScreenWordSyncEnabled by mutableStateOf(playerPrefs.getLyricsWordSyncEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarWordSyncEnabled by mutableStateOf(playerPrefs.getLyricsWordSyncEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var isAppleMusicEffectEnabled by mutableStateOf(playerPrefs.getLyricsAppleEffectEnabled())
        private set
    var lyricsFullScreenAppleMusicEffectEnabled by mutableStateOf(playerPrefs.getLyricsAppleEffectEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarAppleMusicEffectEnabled by mutableStateOf(playerPrefs.getLyricsAppleEffectEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var isDuetViewEnabled by mutableStateOf(playerPrefs.getLyricsDuetViewEnabled())
        private set
    var lyricsFullScreenDuetViewEnabled by mutableStateOf(playerPrefs.getLyricsDuetViewEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarDuetViewEnabled by mutableStateOf(playerPrefs.getLyricsDuetViewEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var isSplitBackingVocalsEnabled by mutableStateOf(playerPrefs.getLyricsSplitBackingVocalsEnabled())
        private set
    var lyricsFullScreenSplitBackingVocalsEnabled by mutableStateOf(playerPrefs.getLyricsSplitBackingVocalsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarSplitBackingVocalsEnabled by mutableStateOf(playerPrefs.getLyricsSplitBackingVocalsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var isRevealWordsEnabled by mutableStateOf(playerPrefs.getLyricsRevealWordsEnabled())
        private set
    var lyricsFullScreenRevealWordsEnabled by mutableStateOf(playerPrefs.getLyricsRevealWordsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarRevealWordsEnabled by mutableStateOf(playerPrefs.getLyricsRevealWordsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var duetBlacklist by mutableStateOf(playerPrefs.getLyricsDuetBlacklist())
        private set
    var lyricsUiStyle by mutableStateOf(playerPrefs.getLyricsUiStyle())
        private set
    var lyricsLineBlurEnabled by mutableStateOf(playerPrefs.getLyricsLineBlurEnabled())
        private set
    var lyricsLrcBounceEnabled by mutableStateOf(playerPrefs.getLyricsLrcBounceEnabled())
        private set
    var lyricsFullScreenLrcBounceEnabled by mutableStateOf(playerPrefs.getLyricsLrcBounceEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarLrcBounceEnabled by mutableStateOf(playerPrefs.getLyricsLrcBounceEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var lyricsBounceFactor by mutableFloatStateOf(playerPrefs.getLyricsBounceFactor())
        private set
    var lyricsFullScreenBounceFactor by mutableFloatStateOf(playerPrefs.getLyricsBounceFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarBounceFactor by mutableFloatStateOf(playerPrefs.getLyricsBounceFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var lyricsGlowFactor by mutableFloatStateOf(playerPrefs.getLyricsGlowFactor())
        private set
    var lyricsFullScreenGlowFactor by mutableFloatStateOf(playerPrefs.getLyricsGlowFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarGlowFactor by mutableFloatStateOf(playerPrefs.getLyricsGlowFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var lyricsFillTransitionWidth by mutableFloatStateOf(playerPrefs.getLyricsFillTransitionWidth())
        private set
    var lyricsFullScreenFillTransitionWidth by mutableFloatStateOf(playerPrefs.getLyricsFillTransitionWidth(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarFillTransitionWidth by mutableFloatStateOf(playerPrefs.getLyricsFillTransitionWidth(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set

    var lyricsLineSpacing by mutableFloatStateOf(playerPrefs.getLyricsLineSpacing())
        private set
    var lyricsFont by mutableStateOf(playerPrefs.getLyricsFont())
        private set
    var lyricsFullScreenFont by mutableStateOf(playerPrefs.getLyricsFont(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
        private set
    var lyricsSidebarFont by mutableStateOf(playerPrefs.getLyricsFont(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
        private set
    var lyricsMode by mutableStateOf(LyricsMode.SYNCED)
    var rawPlainLyrics by mutableStateOf<String?>(null)
    var lyricsDisplayState by mutableStateOf(LyricsDisplayState.OFF)
    var showInlineLyrics: Boolean
        get() = lyricsDisplayState == LyricsDisplayState.COVER_REPLACED
        set(value) {
            if (!value) lyricsViaTitleCycle = false
            lyricsDisplayState = if (value) LyricsDisplayState.COVER_REPLACED else LyricsDisplayState.OFF
        }
    var lyricsViaTitleCycle by mutableStateOf(false)
        private set
    val isLyricsUnderCoverActive: Boolean
        get() = (lyricsDisplayState == LyricsDisplayState.UNDER_COVER || playerPrefs.getLyricsUnderCoverAlwaysVisible()) &&
                hasLyrics && lyricsLines.isNotEmpty() && lyricsDisplayState != LyricsDisplayState.COVER_REPLACED
    var lyricsSync by mutableStateOf(com.alananasss.kittytune.data.LyricsSync.NONE)
        private set

    val lyricsOffset: Long get() = lyricsSync.offsetAt(uiCurrentPosition)

    var oneLineLyricsEnabled by mutableStateOf(playerPrefs.getOneLineLyricsEnabled())
    var oneLineIdleNote by mutableStateOf(playerPrefs.getOneLineIdleNote())
    var hidePlainSectionTags by mutableStateOf(playerPrefs.getHidePlainSectionTags())
    var fullPlayerCoverFeather by mutableStateOf(playerPrefs.getFullPlayerCoverFeather())
    var fullPlayerCoverFeatherAmount by mutableFloatStateOf(playerPrefs.getFullPlayerCoverFeatherAmount())
    var fullPlayerCoverScale by mutableFloatStateOf(playerPrefs.getFullPlayerCoverScale())
    var fullPlayerBgStyle by mutableStateOf(playerPrefs.getFullPlayerBgStyle())
    var fullPlayerLayout by mutableStateOf(playerPrefs.getFullPlayerLayout())
    var fullPlayerInfoAlign by mutableStateOf(playerPrefs.getFullPlayerInfoAlign())
    var fullPlayerHeartSide by mutableStateOf(playerPrefs.getFullPlayerHeartSide())
    var lyricsDisplayStyle by mutableStateOf(playerPrefs.getLyricsDisplayStyle())
    var lyricsHorizontalMargin by mutableFloatStateOf(playerPrefs.getLyricsHorizontalMargin())
    var lyricsVerticalOffset by mutableFloatStateOf(playerPrefs.getLyricsVerticalOffset())
    var lyricsActiveScale by mutableFloatStateOf(playerPrefs.getLyricsActiveScale())
    var lyricsWheelLines by mutableFloatStateOf(playerPrefs.getLyricsWheelLines())

    var lyricsSweepEnabled by mutableStateOf(playerPrefs.getLyricsSweepEnabled())
    var lyricsFullScreenSweepEnabled by mutableStateOf(playerPrefs.getLyricsSweepEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarSweepEnabled by mutableStateOf(playerPrefs.getLyricsSweepEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))

    var instrumentalIndicatorStyle by mutableStateOf(playerPrefs.getInstrumentalIndicatorStyle())
    var lyricsFullScreenInstrumentalIndicatorStyle by mutableStateOf(playerPrefs.getInstrumentalIndicatorStyle(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarInstrumentalIndicatorStyle by mutableStateOf(playerPrefs.getInstrumentalIndicatorStyle(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))

    fun updateLyricsSweepEnabled(enabled: Boolean) {
        lyricsSweepEnabled = enabled
        playerPrefs.setLyricsSweepEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun updateLyricsFullScreenSweepEnabled(enabled: Boolean) {
        lyricsFullScreenSweepEnabled = enabled
        playerPrefs.setLyricsSweepEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun updateLyricsSidebarSweepEnabled(enabled: Boolean) {
        lyricsSidebarSweepEnabled = enabled
        playerPrefs.setLyricsSweepEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun updateInstrumentalIndicatorStyle(style: com.alananasss.kittytune.data.local.InstrumentalIndicatorStyle) {
        instrumentalIndicatorStyle = style
        playerPrefs.setInstrumentalIndicatorStyle(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, style)
    }

    fun updateLyricsFullScreenInstrumentalIndicatorStyle(style: com.alananasss.kittytune.data.local.InstrumentalIndicatorStyle) {
        lyricsFullScreenInstrumentalIndicatorStyle = style
        playerPrefs.setInstrumentalIndicatorStyle(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, style)
    }

    fun updateLyricsSidebarInstrumentalIndicatorStyle(style: com.alananasss.kittytune.data.local.InstrumentalIndicatorStyle) {
        lyricsSidebarInstrumentalIndicatorStyle = style
        playerPrefs.setInstrumentalIndicatorStyle(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, style)
    }

    var isPlainAutoScrollEnabled by mutableStateOf(true)
    var plainAutoScrollSpeed by mutableFloatStateOf(1.5f)
    var trackAutoScrollSpeed by mutableStateOf<Float?>(null)
    val effectivePlainAutoScrollSpeed: Float get() = trackAutoScrollSpeed ?: plainAutoScrollSpeed

    var lyricsFullScreenFontSize by mutableFloatStateOf(playerPrefs.getLyricsFontSize(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarFontSize by mutableFloatStateOf(playerPrefs.getLyricsFontSize(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenUiStyle by mutableStateOf(playerPrefs.getLyricsUiStyle())
    var lyricsSidebarUiStyle by mutableStateOf(playerPrefs.getLyricsUiStyle())
    var lyricsFullScreenAlignment by mutableStateOf(playerPrefs.getLyricsAlignment(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarAlignment by mutableStateOf(playerPrefs.getLyricsAlignment(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenDisplayStyle by mutableStateOf(playerPrefs.getLyricsDisplayStyle())
    var lyricsSidebarDisplayStyle by mutableStateOf(playerPrefs.getLyricsDisplayStyle())
    var lyricsFullScreenLineSpacing by mutableFloatStateOf(playerPrefs.getLyricsLineSpacing(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarLineSpacing by mutableFloatStateOf(playerPrefs.getLyricsLineSpacing(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenHorizontalMargin by mutableFloatStateOf(playerPrefs.getLyricsHorizontalMargin(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarHorizontalMargin by mutableFloatStateOf(playerPrefs.getLyricsHorizontalMargin(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenVerticalOffset by mutableFloatStateOf(playerPrefs.getLyricsVerticalOffset(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarVerticalOffset by mutableFloatStateOf(playerPrefs.getLyricsVerticalOffset(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenActiveScale by mutableFloatStateOf(playerPrefs.getLyricsActiveScale(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarActiveScale by mutableFloatStateOf(playerPrefs.getLyricsActiveScale(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var lyricsFullScreenLineBlurEnabled by mutableStateOf(playerPrefs.getLyricsLineBlurEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN))
    var lyricsSidebarLineBlurEnabled by mutableStateOf(playerPrefs.getLyricsLineBlurEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR))
    var fullPlayerScreensaverEnabled by mutableStateOf(false)

    val lyricsSplitBackingVocals: Boolean get() = isSplitBackingVocalsEnabled
    val lyricsRevealWords: Boolean get() = isRevealWordsEnabled

    fun lyricsOffsetAtLyricTime(lyricTimeMs: Long): Long =
        lyricTimeMs - lyricsSync.audioPositionFor(lyricTimeMs)

    var showLyricsOffsetControls by mutableStateOf(false)

    private var listenSession: com.alananasss.kittytune.data.stats.ListenSessionAccumulator? = null
    private var listenSessionTrack: Track? = null

    val currentSessionListenMs: Long get() = listenSession?.listenedMs ?: 0L

    private fun beginListenSession(track: Track?, startPositionMs: Long = 0L) {
        flushListenSession("TRACK_CHANGE")
        listenSessionTrack = track
        listenSession = track?.let {
            com.alananasss.kittytune.data.stats.ListenSessionAccumulator(startPositionMs)
        }
    }

    private fun ensureListenSession() {
        val track = currentTrack ?: return
        if (listenSession != null && listenSessionTrack?.id == track.id) return
        beginListenSession(track, currentPosition)
        listenSession?.onPlaying(currentPosition)
    }

    private var _sessionListenMs = mutableLongStateOf(0L)
    private var _sessionPlaysCount = mutableIntStateOf(0)

    val sessionTotalListenMs: Long
        get() = _sessionListenMs.longValue + (listenSession?.listenedMs ?: 0L)

    val currentTrackCountsAsPlay: Boolean
        get() = currentTrack?.let {
            com.alananasss.kittytune.data.stats.ListenRules.countsAsPlay(
                listenSession?.listenedMs ?: 0L,
                it.durationMs ?: 0L
            )
        } ?: false

    val effectiveSessionPlays: Int
        get() = _sessionPlaysCount.intValue + if (currentTrackCountsAsPlay) 1 else 0

    fun flushListenSession(reason: String) {
        val session = listenSession ?: return
        val track = listenSessionTrack
        listenSession = null
        listenSessionTrack = null
        if (track == null) return

        val wasPlay = com.alananasss.kittytune.data.stats.ListenRules.countsAsPlay(session.listenedMs, track.durationMs ?: 0L)
        if (wasPlay) {
            _sessionPlaysCount.intValue += 1
        }
        _sessionListenMs.longValue += session.listenedMs

        if (currentContext?.navigationId == MY_WAVE_NAV_ID) {
            when (reason) {
                "PLAY_COMPLETE" -> {
                    com.alananasss.kittytune.data.wave.WaveFeedback.onCompleted(track)
                    waveEvent(track, com.alananasss.kittytune.data.wave.WaveTaste.Event.COMPLETED)
                }
                "REPEAT_ONE_LOOP" -> waveEvent(track, com.alananasss.kittytune.data.wave.WaveTaste.Event.REPEATED)
                "SKIP_NEXT", "SKIP_PREVIOUS", "MANUAL_REPLAY" -> {
                    com.alananasss.kittytune.data.wave.WaveFeedback.onSkipped(track, session.listenedMs, track.durationMs ?: 0L)
                    if (reason == "SKIP_NEXT") {
                        val total = track.durationMs ?: 0L
                        val heard = session.listenedMs
                        when {
                            heard < 10_000L || (total > 0 && heard < total / 10) -> waveEvent(track, com.alananasss.kittytune.data.wave.WaveTaste.Event.SKIPPED_EARLY)
                            heard < 30_000L || (total > 0 && heard < total / 3) -> waveEvent(track, com.alananasss.kittytune.data.wave.WaveTaste.Event.SKIPPED)
                        }
                    }
                }
            }
        }

        if (!playerPrefs.getListeningStatsEnabled()) return
        if (playerPrefs.getPauseListenHistory()) return

        if (session.listenedMs <= 0L) return

        ListeningStatsRepository.recordEvent(
            track = track,
            eventType = reason,
            listenDurationMs = session.listenedMs,
            furthestPositionMs = session.furthestPositionMs,
        )
    }

    private var hasPushedRecentlyPlayed = false
    var sleepTimerRemainingMs by mutableLongStateOf(0L)
    var sleepTimerEndOfTrack by mutableStateOf(false)
    var showSleepTimerDialog by mutableStateOf(false)
    var showNightScreen by mutableStateOf(false)
    val isSleepTimerActive: Boolean
        get() = if (remotePeer?.snapshot != null) {
            (remotePeer?.snapshot?.sleepTimerRemainingMs ?: 0L) > 0L || remotePeer?.snapshot?.sleepTimerEndOfTrack == true
        } else {
            sleepTimerRemainingMs > 0L || sleepTimerEndOfTrack
        }
    private var sleepTimerJob: Job? = null
    private var preFadeVolume: Float = 1f

    private var pendingSeekPosition: Long? = null
    private var saveQueueJob: Job? = null
    private companion object {
        val STATION_STEM_REGEX = Regex("""(?i)\s*([\(\[\-]\s*(slowed(\s*\+\s*reverb)?|sped\s*up|nightcore|hardstyle\s*edit)\s*[\)\]]?)""")
        fun normalizeStationTitle(title: String?): String {
            if (title.isNullOrBlank()) return ""
            return STATION_STEM_REGEX.replace(title, "").trim().lowercase()
        }

        const val TRIM_TICK_MS = 20L
        const val TOGETHER_NAV_PREFIX = "together:"
        const val TRAILER_NAV_PREFIX = "trailer:"
        private const val TRAILER_SONGS = 10
        private const val TRAILER_SNIPPET_MS = 20_000L
        private const val TRAILER_TICK_MS = 100L
        private const val TRAILER_SETTLE_MS = 900L
        private const val TRAILER_SLACK_MS = 1_500L
        private const val TRAILER_START = 0.3
        const val MY_WAVE_NAV_ID = "my_wave"

        private const val PLAYBACK_HEALTHY_MS = 3_000L

        private const val RETRIES_RESTORED_MS = 30_000L

        private const val UPCOMING_ERROR_WINDOW_MS = 3_000L
        private const val WAVE_LOW_WATER = 4

        private const val LYRICS_SOURCE_TIMEOUT_MS = 7_000L

        const val TRIM_FADE_MS = 90L

        const val TRIM_FADE_STEPS = 9

        const val TRIM_SILENT_SEEK_MS = 600L

        const val TRIM_RESUME_TIMEOUT_MS = 1_500L
    }


    var currentTrim by mutableStateOf(com.alananasss.kittytune.audio.TrackTrim.none())
        private set

    var showTrimDialog by mutableStateOf(false)

    private var lastSkipRequestAt: Long = 0L

    var isDjBeatUiVisible by mutableStateOf(false)

    var showDjDebugSheet by mutableStateOf(false)

    private var djCustomCrossfadeDurationMs: Long? = null
    private var djCustomStartPositionMs: Long? = null
    private var djCustomTempoRatio: Float? = null
    private var djCustomPhaseOffsetMs: Long? = null

    val djFlowController: DjFlowController = DjFlowController(
        context = getApplication<Application>().applicationContext,
        scope = viewModelScope,
        prefs = playerPrefs,
        onSeekTo = { pos ->
            try {
                player.seekTo(pos)
                currentPosition = pos
            } catch (_: Exception) {}
        }
    ).apply {
        onExecuteTransition = { targetTrack, crossfadeDurationMs ->
            if (targetTrack != null) {
                val existingIdx = _queue.indexOfFirst { it.id == targetTrack.id }
                if (existingIdx > currentQueueIndex + 1) {
                    val item = _queue.removeAt(existingIdx)
                    _queue.add(currentQueueIndex + 1, item)
                    queueState = _queue.toList()
                } else if (existingIdx < 0) {
                    _queue.add(currentQueueIndex + 1, targetTrack)
                    queueState = _queue.toList()
                }
            }
            val djState = flowState.value
            djCustomCrossfadeDurationMs = crossfadeDurationMs
            djCustomStartPositionMs = djState.incomingDropPointMs
            djCustomTempoRatio = djState.sync.tempoRatio
            djCustomPhaseOffsetMs = djFlowController.livePhaseOffsetMs
            MusicManager.beginCrossfadeRequest()
            com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
            playNext(manual = false, isCrossfade = true)
        }
        onRequestAutonomousTransition = { targetTrack, startPositionMs, crossfadeDurationMs, tempoRatio, phaseOffsetMs ->
            if (djFlowController.flowState.value.isAutoReorderEnabled) {
                val existingIdx = _queue.indexOfFirst { it.id == targetTrack.id }
                if (existingIdx > currentQueueIndex + 1) {
                    val item = _queue.removeAt(existingIdx)
                    _queue.add(currentQueueIndex + 1, item)
                    queueState = _queue.toList()
                } else if (existingIdx < 0) {
                    _queue.add(currentQueueIndex + 1, targetTrack)
                    queueState = _queue.toList()
                }
            }
            djCustomCrossfadeDurationMs = crossfadeDurationMs
            djCustomStartPositionMs = startPositionMs
            djCustomTempoRatio = tempoRatio
            djCustomPhaseOffsetMs = phaseOffsetMs
            MusicManager.beginCrossfadeRequest()
            com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
            playNext(manual = false, isCrossfade = true)
        }
        onRequestPromoteTrack = { fromIdx, toIdx ->
            moveQueueItem(fromIdx, toIdx)
        }
        onRequestPrebuffer = { targetTrack, startPos ->
            if (!MusicManager.isCrossfadingOut && !MusicManager.isPrebuffered(targetTrack)) {
                val automixPlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                triggerPrebuffer(targetTrack, automixPlan)
            }
        }
        onRequestAppendToQueue = { tracks ->
            addToQueue(tracks)
        }
        onRequestPlayTracks = { tracks ->
            playPlaylist(tracks)
        }
    }

    private var trimJob: Job? = null
    private var trimWatchJob: Job? = null

    @Volatile
    private var trimJumpInProgress = false

    private fun loadTrimFor(trackId: Long?) {
        trimJob?.cancel()
        if (trackId == null) {
            currentTrim = com.alananasss.kittytune.audio.TrackTrim.none()
            reapplyTrimToLyricsLines(null)
            return
        }
        trimJob = viewModelScope.launch {
            currentTrim = com.alananasss.kittytune.data.TrackTrimRepository.get(trackId)
            reapplyTrimToLyricsLines(trackId)
        }
    }

    fun saveCurrentTrim(trim: com.alananasss.kittytune.audio.TrackTrim) {
        val trackId = currentTrack?.id ?: return
        currentTrim = trim
        reapplyTrimToLyricsLines(trackId)
        viewModelScope.launch {
            com.alananasss.kittytune.data.TrackTrimRepository.put(trackId, trim)
            applyTrimNow()
        }
    }

    fun clearCurrentTrim() {
        val trackId = currentTrack?.id ?: return
        currentTrim = com.alananasss.kittytune.audio.TrackTrim.none()
        reapplyTrimToLyricsLines(trackId)
        viewModelScope.launch { com.alananasss.kittytune.data.TrackTrimRepository.remove(trackId) }
    }

    private fun startTrimWatcher() {
        if (trimWatchJob != null) return
        trimWatchJob = viewModelScope.launch {
            while (isActive) {
                if (!isPlaying || trimJumpInProgress || currentTrim.isEmpty) {
                    delay(500L)
                    continue
                }
                delay(TRIM_TICK_MS)
                if (!isPlaying || trimJumpInProgress || currentTrim.isEmpty) continue
                applyTrimNow()
            }
        }
    }

    private suspend fun applyTrimNow() {
        val trim = currentTrim
        if (trim.isEmpty) return
        val duration = if (player.duration > 0) player.duration else (currentTrack?.actualDurationMs ?: 0L)
        when (val action = trim.actionFor(player.currentPosition, duration)) {
            is com.alananasss.kittytune.audio.TrimAction.Continue -> Unit

            is com.alananasss.kittytune.audio.TrimAction.JumpTo -> jumpWithFade(action.positionMs)

            is com.alananasss.kittytune.audio.TrimAction.Finished -> {
                trimJumpInProgress = true
                val restore = player.volume
                try {
                    fadeVolumeTo(0f)
                    flushListenSession("PLAY_COMPLETE")
                    playNext(manual = false)
                } finally {
                    player.volume = restore
                    trimJumpInProgress = false
                }
            }
        }
    }

    private suspend fun jumpWithFade(positionMs: Long) {
        trimJumpInProgress = true
        val restore = player.volume
        try {
            val canFade = !isSleepTimerActive

            val fromTheTop = player.currentPosition < TRIM_SILENT_SEEK_MS
            if (canFade && !fromTheTop) fadeVolumeTo(0f) else if (canFade) player.volume = 0f

            player.seekTo(positionMs)
            currentPosition = positionMs
            listenSession?.onSeek(positionMs)

            if (canFade) {
                awaitPlaybackResumed(positionMs)
                fadeVolumeTo(restore)
            }
        } finally {
            if (!isSleepTimerActive) player.volume = restore
            trimJumpInProgress = false
        }
    }

    private suspend fun awaitPlaybackResumed(seekedToMs: Long) {
        val deadline = System.currentTimeMillis() + TRIM_RESUME_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!isPlaying) return
            if (player.currentPosition > seekedToMs) return
            delay(TRIM_TICK_MS)
        }
    }

    private suspend fun fadeVolumeTo(target: Float) {
        val from = player.volume
        for (step in 1..TRIM_FADE_STEPS) {
            val fraction = step.toFloat() / TRIM_FADE_STEPS
            player.volume = (from + (target - from) * fraction).coerceIn(0f, 1f)
            delay(TRIM_FADE_MS / TRIM_FADE_STEPS)
        }
        player.volume = target.coerceIn(0f, 1f)
    }

    private var lyricsJob: Job? = null

    private var lyricsPrefetchJob: Job? = null

    private val PROVIDER_PREFERENCE_BONUS = 0.05f
    private var queueChunkingJob: Job? = null
    private var trackInitJob: Job? = null
    private var playJob: Job? = null
    private val currentArtworkLoader = DeferredPlaybackArtwork<MediaItem>()
    private val prebufferArtworkLoader = DeferredPlaybackArtwork<MediaItem>()
    private val playbackRecoveryBudget = PlaybackRecoveryBudget()

    private var skippedFailuresInARow = 0
    private var playbackErrorPositionMs = 0L
    private var playbackFailureJob: Job? = null
    private var progressJob: Job? = null

    private val syncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.alananasss.kittytune.ACTION_FORCE_UPDATE") {
                syncStateFromPreferences()
            }
        }
    }

    private fun getString(resId: Int): String =
        com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).getString(resId)

    private fun getString(resId: Int, vararg args: Any): String =
        com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).getString(resId, *args)

    private fun getQuantityString(resId: Int, quantity: Int, vararg args: Any): String =
        com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).resources.getQuantityString(resId, quantity, *args)

    private fun parseIdFromMediaId(mediaId: String): Long {
        var cleanId = mediaId.removePrefix("yt_")
        if (cleanId.startsWith(KittyTuneMediaLibrarySessionCallback.TRACK_PREFIX)) {
            cleanId = cleanId.removePrefix(KittyTuneMediaLibrarySessionCallback.TRACK_PREFIX)
        }
        if (cleanId.contains(KittyTuneMediaLibrarySessionCallback.CONTEXT_SEPARATOR)) {
            cleanId = cleanId.substringBefore(KittyTuneMediaLibrarySessionCallback.CONTEXT_SEPARATOR)
        }
        return cleanId.toLongOrNull() ?: mediaId.hashCode().toLong()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReadyState: Boolean, reason: Int) {
            if (MusicManager.isLoadingTrack) {
                if (!playWhenReadyState && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    playWhenReady = false
                    MusicManager.playWhenReadyRequested = false
                }
                return
            }
            playWhenReady = playWhenReadyState
            MusicManager.playWhenReadyRequested = playWhenReadyState
        }

        override fun onIsPlayingChanged(isPlayingState: Boolean) {
            val transitionActive = MusicManager.isCrossfadingOut || MusicManager.isTransitionRunning()
            if (!isPlayingState && transitionActive && MusicManager.playWhenReadyRequested) {
                return
            }
            isPlaying = isPlayingState
            if (isPlayingState) listenSession?.onPlaying(currentPosition) else listenSession?.onPaused()
            if (isPlayingState) {
                restoreDismissedPlayerStateIfNeeded()
                if (MusicManager.playWhenReadyRequested) {
                    playWhenReady = true
                    startProgressUpdate()
                    SoundCloudTelemetryTracker.onPlaying(currentPosition)
                } else {
                    try { player.pause() } catch (_: Exception) {}
                }
            } else {
                val playerState = MusicManager.player.playbackState
                when {
                    playerState == Player.STATE_ENDED -> Unit
                    playerState == Player.STATE_BUFFERING && MusicManager.player.playWhenReady ->
                        SoundCloudTelemetryTracker.onPaused(currentPosition, SoundCloudTelemetryTracker.StopReason.BUFFERING)
                    else -> SoundCloudTelemetryTracker.onPaused(currentPosition)
                }
            }
            saveStateAsync(saveQueue = false)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            super.onTimelineChanged(timeline, reason)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                syncQueueFromPlayer()
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) {
                retryAttempts = 0
                isLoading = false
                currentPosition = MusicManager.player.currentPosition.coerceAtLeast(0L)
                if (MusicManager.player.duration > 0) {
                    val exoDuration = MusicManager.player.duration
                    val trackDuration = currentTrack?.actualDurationMs ?: 0L
                    duration = exoDuration
                    if (exoDuration > 45_000L && trackDuration <= 45_000L) {
                        healSnippetDurationIfNeeded(exoDuration)
                    }

                    if (trackDuration > 60_000L && exoDuration > 0L) {
                        val ratio = exoDuration.toDouble() / trackDuration.toDouble()
                        if (ratio < 0.3 || ratio > 5.0) {
                            Log.w(
                                "PlayerViewModel",
                                "Duration mismatch: ExoPlayer=${exoDuration}ms vs Track=${trackDuration}ms " +
                                        "(ratio=${String.format("%.2f", ratio)}) for '${currentTrack?.title}' — " +
                                        "possible preview or wrong stream"
                            )
                        }
                    }
                }
                pendingSeekPosition?.let {
                    MusicManager.player.seekTo(it)
                    currentPosition = it
                    pendingSeekPosition = null
                }
                ConnectManager.publish(connectSnapshot())
            }
            if (state == Player.STATE_BUFFERING) isLoading = true

            if (state == Player.STATE_ENDED) {
                SoundCloudTelemetryTracker.onTrackCompleted(
                    hasNext = repeatMode != RepeatMode.NONE || currentQueueIndex < _queue.size - 1
                )
                AchievementManager.increment("no_skip_50")
                incrementPlayCount()
                flushListenSession(
                    if (repeatMode == RepeatMode.ONE) "REPEAT_ONE_LOOP" else "PLAY_COMPLETE"
                )
                if (sleepTimerEndOfTrack) {
                    cancelSleepTimer()
                    MusicManager.player.pause()
                    showSleepTimerIslandNotification(isStarted = false)
                    emitUiEvent(getString(R.string.sleep_timer_cancelled))
                    return
                }

                if (repeatMode == RepeatMode.ONE) {
                    AchievementManager.increment("obsessed_50")
                    AchievementManager.increment("obsessed_200")
                    currentPosition = 0L
                    MusicManager.player.seekTo(0)
                    MusicManager.player.play()
                } else {
                    if (MusicManager.isTransitionRunning()) {
                        Log.d("PlayerViewModel", "STATE_ENDED ignored: crossfade transition is actively executing")
                    } else if (trackInitJob?.isActive == true || playJob?.isActive == true) {
                        Log.d("PlayerViewModel", "STATE_ENDED while next track is loading; awaiting resolution completion")
                    } else {
                        MusicManager.cancelCrossfade()
                        playNext(manual = false, isCrossfade = false)
                    }
                }
            }
        }

        @UnstableApi
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val failedItem = player.currentMediaItem
            val failedSource = failedItem?.localConfiguration?.uri?.toString()?.substringBefore('?')
            com.alananasss.kittytune.utils.AppLogManager.recordError(
                "PlayerViewModel", "ExoPlayer error: ${error.errorCodeName} on ${failedItem?.mediaId} ($failedSource)", error
            )
            SoundCloudTelemetryTracker.onPlaybackError(currentPosition)

            val cause = error.cause
            val isAuthError = cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                    (cause.responseCode == 403 || cause.responseCode == 401)
            val isGone = cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                cause.responseCode in setOf(404, 410)
            val isNetworkError = cause is androidx.media3.datasource.HttpDataSource.HttpDataSourceException
            val isSourceError = cause is androidx.media3.exoplayer.source.UnrecognizedInputFormatException

            val isDecodeOrDrmError = error.errorCode in listOf(
                androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
            ) || cause is androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException ||
               cause is androidx.media3.exoplayer.drm.DrmSession.DrmSessionException

            val track = currentTrack ?: return
            val retryIndex = currentQueueIndex
            val selectedKey = track.playbackKey()
            val playerTrackId = player.currentMediaItem?.mediaId?.let(::parseIdFromMediaId)
            if (playerTrackId != null && playerTrackId != track.id) return
            if (recoverFromUpcomingItemError(isAuthError || isGone, error.errorCode in 6000..6999)) return
            val isParseError = error.errorCode in 3000..3999
            val playsFile = player.currentMediaItem?.localConfiguration?.uri?.scheme in setOf("file", "content", null) &&
                player.currentMediaItem?.localConfiguration != null
            val retryable = isAuthError || isNetworkError || isSourceError || isDecodeOrDrmError || isParseError || playsFile
            val isDrmError = error.errorCode in 6000..6999 ||
                cause is androidx.media3.exoplayer.drm.DrmSession.DrmSessionException
            val isProtected = player.currentMediaItem?.localConfiguration?.drmConfiguration != null
            val isProtectedAudioError = isProtected && (isDrmError || isDecodeOrDrmError)
            val isLicenseError = error.errorCode in listOf(
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
            )
            if (isProtectedAudioError && !isLicenseError) {
                com.alananasss.kittytune.data.ProtectedRenditions.onFailure(
                    context, track.id, player.currentMediaItem?.localConfiguration?.uri?.toString()
                )
            }
            suspend fun noteDownloadFailure(): Boolean =
                noteDownloadFailure(track, playsFile, isAuthError || isGone || isSourceError || isParseError, isDrmError || isProtectedAudioError)
            playbackErrorPositionMs = currentPosition
            if (retryable && MusicManager.playWhenReadyRequested &&
                _queue.getOrNull(retryIndex)?.playbackKey() == selectedKey &&
                playbackRecoveryBudget.tryRecover(track.id)
            ) {
                if (isAuthError || isDecodeOrDrmError) MusicManager.clearDrmToken(track.id)
                val retryPosition = player.currentPosition.coerceAtLeast(0L)
                val wasMeantToPlay = player.playWhenReady
                playbackFailureJob?.cancel()
                playbackFailureJob = viewModelScope.launch {
                    val anotherSource = noteDownloadFailure()
                    if (currentQueueIndex != retryIndex || currentTrack?.playbackKey() != selectedKey) return@launch
                    if (!anotherSource) {
                        reportPlaybackFailure(track)
                        return@launch
                    }
                    playRobustly(retryIndex, autoPlay = wasMeantToPlay, startPosition = retryPosition)
                }
            } else {
                viewModelScope.launch { noteDownloadFailure() }
                reportPlaybackFailure(track)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            super.onPositionDiscontinuity(oldPosition, newPosition, reason)

            com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context)
                .onPositionDiscontinuity(newPosition.positionMs)

            if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                currentPosition = MusicManager.player.currentPosition
                listenSession?.onSeek(currentPosition)
                saveStateAsync(saveQueue = false)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            super.onMediaItemTransition(mediaItem, reason)
            if (mediaItem == null) return

            com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context)
                .onPositionDiscontinuity(0L)

            if (MusicManager.isCrossfadingOut) {
                return
            }

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                if (repeatMode == RepeatMode.ALL && MusicManager.player.mediaItemCount == 1) {
                    MusicManager.player.pause()
                    playNext(manual = false)
                    return
                }
            }

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                if (repeatMode == RepeatMode.ONE) {
                    return
                }
                val shiftCount = MusicManager.player.currentMediaItemIndex
                if (shiftCount > 0) {
                    currentQueueIndex += shiftCount
                    if (currentQueueIndex >= _queue.size && repeatMode == RepeatMode.ALL && _queue.isNotEmpty()) {
                        currentQueueIndex %= _queue.size
                    }
                    repeat(shiftCount) {
                        try {
                            MusicManager.player.removeMediaItem(0)
                        } catch (_: Exception) {
                        }
                    }
                    preloadNextTrack()
                }
            }

            val trackId = parseIdFromMediaId(mediaItem.mediaId)
            if (trackId != 0L && BlockManager.isTrackBlocked(trackId)) {
                playNext(manual = false)
                return
            }

            val expectedTrackId = _queue.getOrNull(currentQueueIndex)?.id
            if (expectedTrackId != null && expectedTrackId != trackId) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    Log.w("PlayerViewModel", "Player advanced to $trackId but the queue expects $expectedTrackId; resyncing")
                    flushListenSession("TRACK_CHANGE")
                    playTrackAtIndex(currentQueueIndex, addToHistory = false, autoPlay = MusicManager.playWhenReadyRequested)
                }
                return
            }

            val trackChanged = currentTrack?.id != trackId
            if (trackChanged) {
                flushListenSession("TRACK_CHANGE")
                loadTrimFor(trackId)
                hasPushedRecentlyPlayed = false
                pendingSeekPosition = null
                currentPosition = MusicManager.player.currentPosition.coerceAtLeast(0L)
                duration = MusicManager.player.duration.takeIf { it > 0L }
                    ?: _queue.getOrNull(currentQueueIndex)?.actualDurationMs ?: 0L
            }

            val queuedTrack = _queue.getOrNull(currentQueueIndex)?.takeIf { it.id == trackId }
            if (queuedTrack != null && currentTrack?.id != trackId) {
                currentTrack = queuedTrack
                MusicManager.currentTrack = queuedTrack
            } else if (MusicManager.currentTrack?.id == trackId) {
                currentTrack = MusicManager.currentTrack
            } else if (currentTrack?.id != trackId) {
                val meta = mediaItem.mediaMetadata
                val source = if (mediaItem.mediaId.startsWith("yt_") || mediaItem.requestMetadata.mediaUri?.toString()
                        ?.contains("youtube") == true
                ) "youtube" else "soundcloud"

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
        }
    }

    fun resetPlaybackState(closePlayer: Boolean = true) {
        if (playerPrefs.getQueueAutoArchiveEnabled()) {
            val tracksToArchive = if (_queue.isNotEmpty()) _queue.toList() else _originalQueue.toList()
            if (tracksToArchive.isNotEmpty() && (tracksToArchive.size >= 2 || currentContext != null)) {
                com.alananasss.kittytune.data.QueueHistoryRepository.saveQueue(
                    queue = tracksToArchive,
                    currentIndex = currentQueueIndex,
                    currentPositionMs = currentPosition,
                    context = currentContext
                )
            }
        }
        playJob?.cancel()
        isLoading = false
        isPlaying = false
        currentPosition = 0L
        currentQueueIndex = -1
        currentTrack = null
        MusicManager.currentTrack = null
        currentStreamSource = null
        MusicManager.isLoadingTrack = false
        MusicManager.pendingSeekPositionMs = null
        currentContext = null
        _queue.clear()
        _originalQueue.clear()
        updateQueueState()
        try {
            MusicManager.player.stop()
            MusicManager.player.clearMediaItems()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (closePlayer) {
            isPlayerExpanded = false
            showMenuSheet = false
            showDetailsSheet = false
            showCommentsSheet = false
            showLyricsSheet = false
            showEqualizerScreen = false
        }
    }

    fun dismissMiniPlayerAndShowUndo() {
        val track = currentTrack ?: return
        dismissedTrack = track
        dismissedQueue = queueState.toList()
        dismissedQueueIndex = currentQueueIndex
        dismissedPosition = currentPosition
        showDismissUndoBar = true
        isMiniPlayerDismissing = false

        try {
            MusicManager.player.pause()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        currentTrack = null
        MusicManager.currentTrack = null
        currentStreamSource = null
        isPlaying = false
    }

    fun undoDismissMiniPlayer() {
        val track = dismissedTrack ?: return
        currentTrack = track
        MusicManager.currentTrack = track
        currentStreamSource = track.source
        if (dismissedQueue.isNotEmpty()) {
            _queue.clear()
            _queue.addAll(dismissedQueue)
            updateQueueState()
        }
        currentQueueIndex = dismissedQueueIndex
        currentPosition = dismissedPosition
        seekTo(dismissedPosition)
        togglePlayPause()
        showDismissUndoBar = false
        dismissedTrack = null
    }

    fun hideDismissUndoBar() {
        showDismissUndoBar = false
    }

    fun hideQueueArchivedUndoBar() {
        showQueueArchivedUndoBar = false
        queueArchivedUndoJob?.cancel()
        queueArchivedUndoJob = null
    }

    fun undoQueueArchived() {
        val id = lastArchivedQueueId ?: return
        hideQueueArchivedUndoBar()
        restoreQueueFromHistory(id)
    }

    private fun triggerQueueArchivedUndoBar(id: String) {
        lastArchivedQueueId = id
        showQueueArchivedUndoBar = true
        queueArchivedUndoJob?.cancel()
        queueArchivedUndoJob = viewModelScope.launch {
            kotlinx.coroutines.delay(4500L)
            showQueueArchivedUndoBar = false
        }
    }

    fun restoreDismissedPlayerStateIfNeeded(): Boolean {
        if (currentTrack != null) return false
        val trackToRestore = dismissedTrack
            ?: _queue.getOrNull(currentQueueIndex)
            ?: dismissedQueue.getOrNull(dismissedQueueIndex)
        if (trackToRestore != null) {
            currentTrack = trackToRestore
            MusicManager.currentTrack = trackToRestore
            if (_queue.isEmpty() && dismissedQueue.isNotEmpty()) {
                _queue.addAll(dismissedQueue)
                updateQueueState()
            }
            if (currentQueueIndex < 0 && dismissedQueueIndex >= 0) {
                currentQueueIndex = dismissedQueueIndex
            }
            showDismissUndoBar = false
            dismissedTrack = null
            return true
        }
        return false
    }

    fun onAiTrackSkipped(track: Track, queueIndex: Int, wasBlocked: Boolean) {
        aiSkippedTrack = track
        aiSkippedQueueIndex = queueIndex
        aiSkippedWasBlocked = wasBlocked
        showAiSkipUndoBar = true
    }

    fun undoAiSkip() {
        val track = aiSkippedTrack ?: return
        val queueIdx = aiSkippedQueueIndex
        showAiSkipUndoBar = false
        whitelistedAiTrackIds.add(track.id)
        viewModelScope.launch {
            if (aiSkippedWasBlocked) {
                BlockManager.unblockTrack(track.id)
            }
            if (queueIdx in 0 until _queue.size && _queue[queueIdx].id == track.id) {
                skipToQueueItem(queueIdx)
            } else {
                playTrackAtPosition(track, 0L)
            }
        }
        aiSkippedTrack = null
    }

    fun hideAiSkipUndoBar() {
        showAiSkipUndoBar = false
        aiSkippedTrack = null
    }

    private fun observeArtworkColors() {
        viewModelScope.launch {
            snapshotFlow { uiCurrentTrack }
                .distinctUntilChangedBy { it?.fullResArtwork }
                .collectLatest { track ->
                    val url = track?.fullResArtwork
                    val cached = com.alananasss.kittytune.ui.theme.CoverSeed.cachedColors(url)
                    val artworkColors = cached
                        ?: com.alananasss.kittytune.ui.theme.CoverSeed.extractColors(context, url)
                    com.alananasss.kittytune.ui.theme.ThemeState.coverSeedColor = artworkColors.seedColor
                    com.alananasss.kittytune.ui.theme.ThemeState.coverMeshColors = artworkColors.meshColors
                    val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    backgroundColor = Color(
                        if (nightMode == Configuration.UI_MODE_NIGHT_YES) artworkColors.darkPlayerColor
                        else artworkColors.lightPlayerColor,
                    )
                }
        }
    }

    private fun observeAnimatedCovers() {
        viewModelScope.launch {
            combine(
                snapshotFlow { currentTrack },
                playerPrefs.getAnimatedCoversFlow()
            ) { track: Track?, enabled: Boolean ->
                track to enabled
            }
            .distinctUntilChanged()
            .collectLatest { (track, enabled) ->
                Log.d("PlayerViewModel", "observeAnimatedCovers triggered: enabled=$enabled, track=${track?.title} by ${track?.displayArtist}")
                currentAnimatedCoverUrl = null
                currentAnimatedCoverTallUrl = null
                if (!enabled || track == null || com.alananasss.kittytune.data.DataSaver.isActive(getApplication())) return@collectLatest

                val title = track.title?.trim().orEmpty()
                val artist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }.trim()
                val album = track.publisherMetadata?.albumTitle
                val durationSec = (track.actualDurationMs / 1000L).toInt().takeIf { it > 0 }
                val isrc = track.publisherMetadata?.isrc

                val resolved = com.alananasss.kittytune.data.cover.AnimatedCoverResolver.resolve(
                    title = title,
                    artist = artist,
                    album = album,
                    durationSeconds = durationSec,
                    isrc = isrc
                )
                if (currentTrack?.id == track.id) {
                    currentAnimatedCoverUrl = resolved.squareUrl
                    currentAnimatedCoverTallUrl = resolved.tallUrl
                }
            }
        }
    }

    init {
        val filter = IntentFilter("com.alananasss.kittytune.ACTION_FORCE_UPDATE")
        ContextCompat.registerReceiver(context, syncReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        SoundCloudTelemetryTracker.init(context)
        MusicManager.init(context)
        BlockManager.init(context)
        com.alananasss.kittytune.data.audio.HeadphoneDetector.start(context)
        viewModelScope.launch {
            com.alananasss.kittytune.data.audio.HeadphoneDetector.device.collect { device ->
                maybeRestoreAutoEq(device)
            }
        }
        viewModelScope.launch {
            MusicManager.playWhenReadyRequestedFlow.collect { req ->
                playWhenReady = req
            }
        }
        com.alananasss.kittytune.data.together.Together.init(context)
        com.alananasss.kittytune.data.together.Together.start(this)
        if (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrEmpty()) {
            com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = null
        }

        BlockManager.onCurrentTrackBlocked = {
            viewModelScope.launch(Dispatchers.Main) {
                djFlowController.cancelTransition()
                playNext(manual = false, isCrossfade = false, ignoreRepeatOne = true)
            }
        }

        BlockManager.onTrackBlocked = { blockedTrackId ->
            viewModelScope.launch(Dispatchers.Main) {
                if (currentTrack?.id == blockedTrackId) {
                    djFlowController.cancelTransition()
                    playNext(manual = false, isCrossfade = false, ignoreRepeatOne = true)
                }
                val removed = _queue.removeAll { it.id == blockedTrackId }
                if (removed) {
                    queueState = _queue.toList()
                }
            }
        }

        BlockManager.onArtistBlocked = { blockedArtistId ->
            viewModelScope.launch(Dispatchers.Main) {
                if (currentTrack?.user?.id == blockedArtistId) {
                    djFlowController.cancelTransition()
                    playNext(manual = false, isCrossfade = false, ignoreRepeatOne = true)
                }
                val removed = _queue.removeAll { it.user?.id == blockedArtistId }
                if (removed) {
                    queueState = _queue.toList()
                }
            }
        }

        viewModelScope.launch {
            AiDetectionManager.result
                .filterNotNull()
                .filter { it.status == AiDetectionManager.Status.DONE }
                .collect { result ->
                    val prefs = PlayerPreferences(context)
                    val isAi = result.score >= prefs.aiScoreThreshold
                    if (isAi && prefs.aiAutoSkip) {
                        val track = currentTrack ?: return@collect
                        if (whitelistedAiTrackIds.contains(track.id)) {
                            return@collect
                        }
                        if (prefs.aiSpareFavorites && (isLiked || LikeRepository.likedTracks.value.any { it.id == track.id })) {
                            android.util.Log.d("PlayerViewModel", "Track '${track.title}' is liked; sparing from AI auto-skip")
                            return@collect
                        }

                        val skippedTrack = track
                        val queueIdx = currentQueueIndex
                        val wasBlocked = prefs.aiAutoBlock
                        if (wasBlocked) {
                            BlockManager.blockTrack(
                                skippedTrack,
                                reason = BlockManager.REASON_AI_GENERATED,
                                skipIfCurrent = true,
                                currentlyPlayingId = skippedTrack.id
                            )
                        } else {
                            djFlowController.cancelTransition()
                            playNext(manual = false, isCrossfade = false, ignoreRepeatOne = true)
                        }
                        onAiTrackSkipped(skippedTrack, queueIdx, wasBlocked)
                    }
                }
        }

        viewModelScope.launch(Dispatchers.Default) {
            snapshotFlow {
                val trackId = currentTrack?.id ?: 0L
                val queueSize = queueState.size
                val idx = currentQueueIndex
                Triple(trackId, queueSize, idx)
            }.collect { (_, _, idx) ->
                if (AiDetectionManager.isModelReady(context)) {
                    val q = queueState
                    if (idx in q.indices) {
                        val next1 = q.getOrNull(idx + 1)
                        val next2 = q.getOrNull(idx + 2)
                        val candidates = listOfNotNull(next1, next2)
                        if (candidates.isNotEmpty()) {
                            AiDetectionManager.preAnalyzeQueue(context, candidates)
                        }
                    }
                }
            }
        }

        bindToActivePlayer()
        MusicManager.applyEffects(effectsState)
        MusicManager.applyEqualizer(equalizerState)
        applyRepeatMode()
        observeArtworkColors()
        observeAnimatedCovers()
        startTrimWatcher()

        viewModelScope.launch {
            MusicManager.onPlayerSwappedFlow.collect {
                bindToActivePlayer()
            }
        }

        viewModelScope.launch {
            MusicManager.trackUpdatedFlow.collect { updatedTrack ->
                if (currentTrack?.id == updatedTrack.id) {
                    currentTrack = updatedTrack
                    cachePlayerArtwork(updatedTrack)
                }
                val idx = _queue.indexOfFirst { it.id == updatedTrack.id }
                if (idx != -1) {
                    _queue[idx] = updatedTrack
                    updateQueueState()
                }
                val origIdx = _originalQueue.indexOfFirst { it.id == updatedTrack.id }
                if (origIdx != -1) {
                    _originalQueue[origIdx] = updatedTrack
                }
            }
        }

        viewModelScope.launch {
            MusicManager.trackDeletedFlow.collect { deletedTrackId ->
                val removal = QueueRemoval.of(_queue.map { it.id }, currentQueueIndex, deletedTrackId)
                _originalQueue.removeAll { it.id == deletedTrackId }
                if (removal.removed.isEmpty()) return@collect
                val idx = currentQueueIndex - removal.removed.count { it < currentQueueIndex }
                removal.removed.forEach { _queue.removeAt(it) }
                currentQueueIndex = removal.currentIndex.coerceAtLeast(0)
                updateQueueState()

                if (_queue.isEmpty()) {
                    resetPlaybackState(closePlayer = true)
                    return@collect
                }

                if (removal.currentRemoved) {
                    if (!playWhenReady) {
                        playTrackAtIndex(currentQueueIndex, addToHistory = false, autoPlay = false)
                    } else if (idx < _queue.size) {
                        val crossfadeEnabled = playerPrefs.getTransitionEnabled()
                        playTrackAtIndex(idx, addToHistory = false, isCrossfade = crossfadeEnabled)
                    } else {
                        if (repeatMode == RepeatMode.ALL) {
                            val crossfadeEnabled = playerPrefs.getTransitionEnabled()
                            playTrackAtIndex(0, addToHistory = false, isCrossfade = crossfadeEnabled)
                        } else {
                            val radioKind = RadioEligibility.radioKind(currentTrack)
                            if (RadioEligibility.mayAutoplay(playerPrefs.getAutoplayEnabled(), radioKind)) {
                                queueAutoplayRadio(radioKind)
                            } else {
                                resetPlaybackState(closePlayer = true)
                            }
                        }
                    }
                } else {
                    refreshPreloadedNext()
                }
                saveStateAsync(saveQueue = true)
            }
        }

        viewModelScope.launch {
            MusicManager.playlistDeletedFlow.collect { deletedPlaylistId ->
                stopQuickAdding(deletedPlaylistId)
                val navId = currentContext?.navigationId
                val cleanNav = navId?.removePrefix("playlist:")
                    ?.removePrefix("downloaded_section:")
                    ?.removePrefix("local_playlist:")
                    ?.removePrefix("system_playlist:") ?: ""

                val matchesContext = navId != null && (
                        cleanNav == deletedPlaylistId.toString() ||
                                cleanNav.contains(deletedPlaylistId.toString()) ||
                                (cleanNav.isNotEmpty() && kotlin.math.abs(
                                    cleanNav.hashCode().toLong()
                                ) == deletedPlaylistId) ||
                                navId.contains(deletedPlaylistId.toString())
                        )

                if (matchesContext || _queue.isEmpty()) {
                    resetPlaybackState(closePlayer = true)
                }
            }
        }

        MusicManager.onNextClick = { requestSkipNext() }
        MusicManager.onCrossfadeWatchdogRecovery = { handleCrossfadeWatchdogRecovery() }
        MusicManager.onAutomixAdvance = { playedFraction ->
            if (playedFraction >= 0.9f) {
                SoundCloudTelemetryTracker.onTrackCompleted(hasNext = true)
                AchievementManager.increment("no_skip_50")
                incrementPlayCount()
                flushListenSession("PLAY_COMPLETE")
            } else {
                flushListenSession("TRACK_CHANGE")
            }
        }
        MusicManager.onPreviousClick = { smartPrevious() }
        MusicManager.onShuffleClick = { toggleShuffle() }
        MusicManager.onRepeatClick = { toggleRepeatMode() }
        MusicManager.shuffleState = { shuffleEnabled }
        MusicManager.repeatState = { repeatMode.name }

        MusicManager.onTrackChange = trackChangeHandler@{ newTrack ->
            if (sleepTimerEndOfTrack) {
                cancelSleepTimer()
                viewModelScope.launch(Dispatchers.Main) {
                    MusicManager.player.pause()
                    isPlaying = false
                    showSleepTimerIslandNotification(isStarted = false)
                }
                emitUiEvent(getString(R.string.sleep_timer_cancelled))
                return@trackChangeHandler
            }

            if (!isRemotePlayback) {
                showInlineLyrics = false
            }

            val expectedTrackId = _queue.getOrNull(currentQueueIndex)?.id
            if (expectedTrackId != null && expectedTrackId != newTrack.id) {
                return@trackChangeHandler
            }

            var finalTrack = newTrack

            val currentMediaItem = MusicManager.player.currentMediaItem
            if (currentMediaItem != null) {
                val realId = parseIdFromMediaId(currentMediaItem.mediaId)
                if (realId != newTrack.id) {
                    finalTrack = newTrack.copy(id = realId)
                }
            }
            val foundInQueue = _queue.getOrNull(currentQueueIndex)?.takeIf { it.id == finalTrack.id }
            if (foundInQueue != null) {
                finalTrack = foundInQueue
            }

            currentTrack = finalTrack
            MusicManager.currentTrack = finalTrack

            cachePlayerArtwork(finalTrack)

            viewModelScope.launch {
                isLiked = LikeRepository.isTrackLiked(finalTrack.id)
                loadLyrics(finalTrack)
                AchievementManager.checkTrackNameSecret(finalTrack.title ?: "")

                if (finalTrack.localArtworkUri == null && finalTrack.isSoundCloudCatalogTrack &&
                    (finalTrack.permalinkUrl.isNullOrEmpty() || finalTrack.user?.avatarUrl.isNullOrEmpty() || finalTrack.playbackCount == 0)
                ) {
                    try {
                        val fullTrack = api.fetchTrackByIdMobile(finalTrack.id, finalTrack.secretToken)

                        if (fullTrack != null && currentTrack?.playbackKey() == finalTrack.playbackKey() &&
                            currentTrack?.localArtworkUri == null
                        ) {
                            currentTrack = fullTrack
                            MusicManager.currentTrack = fullTrack
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            try {
                isPlaying = MusicManager.player.isPlaying
                duration = MusicManager.player.duration.coerceAtLeast(0L)
                currentPosition = MusicManager.player.currentPosition
                if (isPlaying) startProgressUpdate()
            } catch (_: Exception) {
            }
            saveStateAsync(saveQueue = false)
        }

        viewModelScope.launch {
            MusicManager.contextFlow.collect { ctx ->
                currentContext = ctx
                saveStateAsync(saveQueue = false)
            }
        }

        viewModelScope.launch {
            LikeRepository.likedTracks.collect { likedList ->
                currentTrack?.let { track ->
                    isLiked = likedList.any { it.id == track.id }
                }
            }
        }

        viewModelScope.launch {
            RepostRepository.repostedTrackIds.collect { ids ->
                repostedTrackIds = ids
            }
        }

        viewModelScope.launch {
            DownloadManager.getUserPlaylistsFlow().collect { playlists ->
                userPlaylists.clear()
                val sorted =
                    playlists.sortedWith(compareByDescending<LocalPlaylist> { it.isUserCreated || it.id < 0 }.thenByDescending { it.addedAt })
                        .map { pl ->
                            if (pl.localCoverPath.isNullOrEmpty()) {
                                val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${pl.id}.jpg")
                                if (localCoverFile.exists()) {
                                    pl.copy(localCoverPath = localCoverFile.absolutePath)
                                } else pl
                            } else pl
                        }
                userPlaylists.addAll(sorted)
            }
        }
        ConnectManager.configure(::connectSnapshot, ::handleConnectCommand)
        observeConnectPlayer()
        restoreSession()
        syncWithCurrentPlayback()
        viewModelScope.launch {
            SyncPlayback.latest.collect { snapshot ->
                if (syncPlaybackReady && SyncPlayback.enabled && snapshot != null &&
                    snapshot.deviceId != SyncLog.deviceId && snapshot.isPlaying && isPlaying && !ConnectManager.hasLivePeer()) {
                    playWhenReady = false
                    player.pause()
                }
            }
        }
    }

    private fun bindToActivePlayer() {
        try {
            boundPlayer?.removeListener(playerListener)
        } catch (_: Exception) {
        }

        val activePlayer = MusicManager.player
        activePlayer.addListener(playerListener)
        boundPlayer = activePlayer

        try {
            val transitionActive = MusicManager.isCrossfadingOut || MusicManager.isTransitionRunning()
            isPlaying = activePlayer.isPlaying || (transitionActive && MusicManager.playWhenReadyRequested)
            duration = activePlayer.duration.coerceAtLeast(0L)
            currentPosition = activePlayer.currentPosition
            if (isPlaying) startProgressUpdate()
        } catch (_: Exception) {
        }
    }

    fun toggleInlineLyrics() {
        lyricsViaTitleCycle = false
        val multiStateEnabled = playerPrefs.getLyricsMultiStateToggle()
        val underCoverEnabled = playerPrefs.getLyricsUnderCoverEnabled()
        val hasSyncedLyrics = lyricsLines.isNotEmpty()

        if (multiStateEnabled && underCoverEnabled && hasSyncedLyrics) {
            lyricsDisplayState = when (lyricsDisplayState) {
                LyricsDisplayState.OFF -> LyricsDisplayState.UNDER_COVER
                LyricsDisplayState.UNDER_COVER -> LyricsDisplayState.COVER_REPLACED
                LyricsDisplayState.COVER_REPLACED -> LyricsDisplayState.OFF
            }
        } else {
            lyricsDisplayState = if (lyricsDisplayState == LyricsDisplayState.COVER_REPLACED) {
                LyricsDisplayState.OFF
            } else {
                LyricsDisplayState.COVER_REPLACED
            }
        }
    }

    fun cycleLyricsFromTitle() {
        val hasSyncedLyrics = lyricsLines.isNotEmpty()
        val underCoverEnabled = playerPrefs.getLyricsUnderCoverEnabled()

        lyricsDisplayState = when (lyricsDisplayState) {
            LyricsDisplayState.OFF ->
                if (hasSyncedLyrics && underCoverEnabled) {
                    lyricsViaTitleCycle = false
                    LyricsDisplayState.UNDER_COVER
                } else {
                    lyricsViaTitleCycle = true
                    LyricsDisplayState.COVER_REPLACED
                }
            LyricsDisplayState.UNDER_COVER -> {
                lyricsViaTitleCycle = true
                LyricsDisplayState.COVER_REPLACED
            }
            LyricsDisplayState.COVER_REPLACED -> {
                lyricsViaTitleCycle = false
                LyricsDisplayState.OFF
            }
        }
    }

    override fun onCleared() {
        pendingFxSaves.close()
        remoteTicker?.cancel()
        remoteVolumeJob?.cancel()
        ConnectManager.releaseRenderer(::connectSnapshot)
        super.onCleared()
        flushListenSession("APP_EXIT")
        context.unregisterReceiver(syncReceiver)
        try {
            MusicManager.player.removeListener(playerListener)
        } catch (_: IllegalStateException) {
        }
    }

    private fun syncStateFromPreferences() {
        viewModelScope.launch {
            val lastTrack = playerPrefs.getLastTrack()
            val lastQueue = playerPrefs.getLastQueue()
            val cleanQueue = BlockManager.filterBlocked(lastQueue)
            val cleanTrack = if (lastTrack != null && !BlockManager.isBlocked(lastTrack)) lastTrack else null
            val lastContext = playerPrefs.getLastContext()
            val lastShuffle = playerPrefs.getLastShuffleEnabled()
            val lastRepeat = playerPrefs.getLastRepeatMode()

            _queue.clear()
            _queue.addAll(cleanQueue)
            _originalQueue.clear()
            _originalQueue.addAll(cleanQueue)
            updateQueueState()

            currentTrack = cleanTrack
            currentContext = lastContext
            shuffleEnabled = lastShuffle
            repeatMode = lastRepeat
            applyRepeatMode()

            if (cleanTrack != null) {
                isLiked = LikeRepository.isTrackLiked(cleanTrack.id)
                currentQueueIndex = resolveQueueIndex(cleanQueue, cleanTrack.id,
                    filteredQueueIndex(lastQueue, playerPrefs.getLastQueueIndex()) { !BlockManager.isBlocked(it) })
            }

            try {
                isPlaying = player.isPlaying
                duration = player.duration.coerceAtLeast(0L)
                currentPosition = player.currentPosition
                if (isPlaying) startProgressUpdate()
            } catch (_: Exception) {
            }
        }
    }

    fun isTrackReposted(trackId: Long): Boolean {
        return repostedTrackIds.contains(trackId)
    }

    fun repostTrack(track: Track, caption: String?) {
        com.alananasss.kittytune.audio.haptics.HapticUtil.performConfirmHaptic(context)
        RepostRepository.repostTrack(track.id, caption)
        emitUiEvent(getString(R.string.repost_success))
    }

    fun deleteRepost(trackId: Long) {
        com.alananasss.kittytune.audio.haptics.HapticUtil.performRejectHaptic(context)
        RepostRepository.removeRepost(trackId)
        emitUiEvent(getString(R.string.success_generic))
    }

    fun updateLyricsFontSize(size: Float) {
        lyricsFontSize = size
        playerPrefs.setLyricsFontSize(size)
    }

    fun updateLyricsAlignment(alignment: LyricsAlignment) {
        lyricsAlignment = alignment
        playerPrefs.setLyricsAlignment(alignment)
    }

    fun togglePreciseLyricsSearch(enabled: Boolean) {
        isPreciseLyricsSearchEnabled = enabled
        playerPrefs.setPreciseLyricsSearchEnabled(enabled)
        uiCurrentTrack?.let { loadLyrics(it) }
    }

    fun updateLyricsProvider(provider: com.alananasss.kittytune.ui.player.LyricsProvider) {
        lyricsProvider = provider; playerPrefs.setLyricsProvider(provider); reloadLyrics()
    }

    fun toggleLyricsTranslation(enabled: Boolean) {
        isLyricsTranslationEnabled = enabled
        playerPrefs.setLyricsTranslationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun toggleFullScreenLyricsTranslation(enabled: Boolean) {
        lyricsFullScreenTranslationEnabled = enabled
        playerPrefs.setLyricsTranslationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun toggleSidebarLyricsTranslation(enabled: Boolean) {
        lyricsSidebarTranslationEnabled = enabled
        playerPrefs.setLyricsTranslationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun updateLyricsTranslationLang(lang: String) {
        lyricsTranslationLang = lang
        playerPrefs.setLyricsTranslationLang(lang)
    }

    fun setLyricsTranslationLanguage(lang: String) = updateLyricsTranslationLang(lang)

    fun toggleRomanization(enabled: Boolean) {
        isRomanizationEnabled = enabled
        playerPrefs.setLyricsRomanizationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun toggleFullScreenRomanization(enabled: Boolean) {
        lyricsFullScreenRomanizationEnabled = enabled
        playerPrefs.setLyricsRomanizationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun toggleSidebarRomanization(enabled: Boolean) {
        lyricsSidebarRomanizationEnabled = enabled
        playerPrefs.setLyricsRomanizationEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun toggleWordSync(enabled: Boolean) {
        isWordSyncEnabled = enabled
        playerPrefs.setLyricsWordSyncEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun toggleFullScreenWordSync(enabled: Boolean) {
        lyricsFullScreenWordSyncEnabled = enabled
        playerPrefs.setLyricsWordSyncEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun toggleSidebarWordSync(enabled: Boolean) {
        lyricsSidebarWordSyncEnabled = enabled
        playerPrefs.setLyricsWordSyncEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun toggleAppleMusicEffect(enabled: Boolean) {
        isAppleMusicEffectEnabled = enabled
        playerPrefs.setLyricsAppleEffectEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun toggleFullScreenAppleMusicEffect(enabled: Boolean) {
        lyricsFullScreenAppleMusicEffectEnabled = enabled
        playerPrefs.setLyricsAppleEffectEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun toggleSidebarAppleMusicEffect(enabled: Boolean) {
        lyricsSidebarAppleMusicEffectEnabled = enabled
        playerPrefs.setLyricsAppleEffectEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun toggleDuetView(enabled: Boolean) {
        isDuetViewEnabled = enabled
        playerPrefs.setLyricsDuetViewEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
        if (enabled) currentTrack?.let { refineLyricVoices(it) }
    }

    fun toggleFullScreenDuetView(enabled: Boolean) {
        lyricsFullScreenDuetViewEnabled = enabled
        playerPrefs.setLyricsDuetViewEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
        if (enabled) currentTrack?.let { refineLyricVoices(it) }
    }

    fun toggleSidebarDuetView(enabled: Boolean) {
        lyricsSidebarDuetViewEnabled = enabled
        playerPrefs.setLyricsDuetViewEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
        if (enabled) currentTrack?.let { refineLyricVoices(it) }
    }

    fun toggleSplitBackingVocals(enabled: Boolean) {
        isSplitBackingVocalsEnabled = enabled
        playerPrefs.setLyricsSplitBackingVocalsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun updateLyricsFullScreenSplitBackingVocals(enabled: Boolean) {
        lyricsFullScreenSplitBackingVocalsEnabled = enabled
        playerPrefs.setLyricsSplitBackingVocalsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun updateLyricsSidebarSplitBackingVocals(enabled: Boolean) {
        lyricsSidebarSplitBackingVocalsEnabled = enabled
        playerPrefs.setLyricsSplitBackingVocalsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun toggleRevealWords(enabled: Boolean) {
        isRevealWordsEnabled = enabled
        playerPrefs.setLyricsRevealWordsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun updateLyricsFullScreenRevealWords(enabled: Boolean) {
        lyricsFullScreenRevealWordsEnabled = enabled
        playerPrefs.setLyricsRevealWordsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun updateLyricsSidebarRevealWords(enabled: Boolean) {
        lyricsSidebarRevealWordsEnabled = enabled
        playerPrefs.setLyricsRevealWordsEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun isTrackDuetBlacklisted(trackId: Long): Boolean = duetBlacklist.contains(trackId.toString())

    fun toggleTrackDuetBlacklist(trackId: Long) {
        val currentlyBlacklisted = isTrackDuetBlacklisted(trackId)
        playerPrefs.setTrackDuetBlacklisted(trackId, !currentlyBlacklisted)
        duetBlacklist = playerPrefs.getLyricsDuetBlacklist()
    }

    fun isDuetActiveForTrack(track: Track?, isFullScreen: Boolean = false, isSidebar: Boolean = false): Boolean =
        duetViewEnabledFor(isFullScreen, isSidebar) && (track == null || !isTrackDuetBlacklisted(track.id))

    fun updateLyricsUiStyle(style: com.alananasss.kittytune.data.local.LyricsUiStyle) {
        lyricsUiStyle = com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED
        playerPrefs.setLyricsUiStyle(com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED)
    }

    fun updateLyricsLineBlurEnabled(enabled: Boolean) {
        lyricsLineBlurEnabled = enabled
        playerPrefs.setLyricsLineBlurEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun updateLyricsLrcBounceEnabled(enabled: Boolean) {
        lyricsLrcBounceEnabled = enabled
        playerPrefs.setLyricsLrcBounceEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, enabled)
    }

    fun updateLyricsFullScreenLrcBounceEnabled(enabled: Boolean) {
        lyricsFullScreenLrcBounceEnabled = enabled
        playerPrefs.setLyricsLrcBounceEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun updateLyricsSidebarLrcBounceEnabled(enabled: Boolean) {
        lyricsSidebarLrcBounceEnabled = enabled
        playerPrefs.setLyricsLrcBounceEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun updateLyricsBounceFactor(factor: Float) {
        lyricsBounceFactor = factor
        playerPrefs.setLyricsBounceFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, factor)
    }

    fun updateLyricsFullScreenBounceFactor(factor: Float) {
        lyricsFullScreenBounceFactor = factor
        playerPrefs.setLyricsBounceFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, factor)
    }

    fun updateLyricsSidebarBounceFactor(factor: Float) {
        lyricsSidebarBounceFactor = factor
        playerPrefs.setLyricsBounceFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, factor)
    }

    fun updateLyricsGlowFactor(factor: Float) {
        lyricsGlowFactor = factor
        playerPrefs.setLyricsGlowFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, factor)
    }

    fun updateLyricsFullScreenGlowFactor(factor: Float) {
        lyricsFullScreenGlowFactor = factor
        playerPrefs.setLyricsGlowFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, factor)
    }

    fun updateLyricsSidebarGlowFactor(factor: Float) {
        lyricsSidebarGlowFactor = factor
        playerPrefs.setLyricsGlowFactor(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, factor)
    }

    fun updateLyricsFillTransitionWidth(width: Float) {
        lyricsFillTransitionWidth = width
        playerPrefs.setLyricsFillTransitionWidth(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, width)
    }

    fun updateLyricsFullScreenFillTransitionWidth(width: Float) {
        lyricsFullScreenFillTransitionWidth = width
        playerPrefs.setLyricsFillTransitionWidth(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, width)
    }

    fun updateLyricsSidebarFillTransitionWidth(width: Float) {
        lyricsSidebarFillTransitionWidth = width
        playerPrefs.setLyricsFillTransitionWidth(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, width)
    }

    fun updateLyricsLineSpacing(spacing: Float) {
        lyricsLineSpacing = spacing
        playerPrefs.setLyricsLineSpacing(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, spacing)
    }

    fun updateLyricsFont(font: com.alananasss.kittytune.data.local.LyricsFont) {
        lyricsFont = font
        playerPrefs.setLyricsFont(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, font)
    }

    fun updateLyricsFullScreenFont(font: com.alananasss.kittytune.data.local.LyricsFont) {
        lyricsFullScreenFont = font
        playerPrefs.setLyricsFont(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, font)
    }

    fun updateLyricsSidebarFont(font: com.alananasss.kittytune.data.local.LyricsFont) {
        lyricsSidebarFont = font
        playerPrefs.setLyricsFont(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, font)
    }

    fun updateLyricsSplitBackingVocals(enabled: Boolean) = toggleSplitBackingVocals(enabled)
    fun updateLyricsRevealWords(enabled: Boolean) = toggleRevealWords(enabled)

    fun setTrackAutoScrollSpeed(speed: Float) { trackAutoScrollSpeed = speed.coerceIn(0.25f, 4.0f) }
    fun clearTrackAutoScrollSpeed() { trackAutoScrollSpeed = null }
    fun updatePlainAutoScrollSpeed(speed: Float) { plainAutoScrollSpeed = speed.coerceIn(0.25f, 4.0f) }

    fun updateOneLineLyricsEnabled(enabled: Boolean) {
        oneLineLyricsEnabled = enabled
        playerPrefs.setOneLineLyricsEnabled(enabled)
    }

    fun updateOneLineIdleNote(enabled: Boolean) {
        oneLineIdleNote = enabled
        playerPrefs.setOneLineIdleNote(enabled)
    }

    fun updateHidePlainSectionTags(enabled: Boolean) {
        hidePlainSectionTags = enabled
        playerPrefs.setHidePlainSectionTags(enabled)
    }

    fun updateFullPlayerCoverFeather(enabled: Boolean) {
        fullPlayerCoverFeather = enabled
        playerPrefs.setFullPlayerCoverFeather(enabled)
    }

    fun updateFullPlayerCoverFeatherAmount(amount: Float) {
        fullPlayerCoverFeatherAmount = amount.coerceIn(0f, 1f)
        playerPrefs.setFullPlayerCoverFeatherAmount(fullPlayerCoverFeatherAmount)
    }

    fun updateFullPlayerCoverScale(scale: Float) {
        val clamped = scale.coerceIn(0.9f, 2.0f)
        fullPlayerCoverScale = clamped
        playerPrefs.setFullPlayerCoverScale(clamped)
    }

    fun updateFullPlayerBgStyle(style: com.alananasss.kittytune.data.local.FullPlayerBgStyle) {
        fullPlayerBgStyle = style
        playerPrefs.setFullPlayerBgStyle(style)
    }

    fun updateFullPlayerLayout(layout: com.alananasss.kittytune.data.local.FullPlayerLayout) {
        fullPlayerLayout = layout
        playerPrefs.setFullPlayerLayout(layout)
    }

    fun updateFullPlayerInfoAlign(align: com.alananasss.kittytune.data.local.FullPlayerInfoAlign) {
        fullPlayerInfoAlign = align
        playerPrefs.setFullPlayerInfoAlign(align)
    }

    fun updateFullPlayerHeartSide(side: com.alananasss.kittytune.data.local.FullPlayerHeartSide) {
        fullPlayerHeartSide = side
        playerPrefs.setFullPlayerHeartSide(side)
    }

    fun updateLyricsDisplayStyle(style: com.alananasss.kittytune.data.local.LyricsDisplayStyle) {
        lyricsDisplayStyle = style
        playerPrefs.setLyricsDisplayStyle(style)
    }

    fun updateLyricsHorizontalMargin(margin: Float) {
        lyricsHorizontalMargin = margin
        playerPrefs.setLyricsHorizontalMargin(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, margin)
    }

    fun updateLyricsVerticalOffset(offset: Float) {
        lyricsVerticalOffset = offset
        playerPrefs.setLyricsVerticalOffset(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, offset)
    }

    fun updateLyricsActiveScale(scale: Float) {
        lyricsActiveScale = scale
        playerPrefs.setLyricsActiveScale(com.alananasss.kittytune.data.local.LyricsSurfaceMode.CENTRAL, scale)
    }

    fun updateLyricsWheelLines(lines: Float) {
        lyricsWheelLines = lines
        playerPrefs.setLyricsWheelLines(lines)
    }

    fun updateFullPlayerScreensaverEnabled(enabled: Boolean) {
        fullPlayerScreensaverEnabled = enabled
    }

    fun updateLyricsFullScreenFontSize(size: Float) {
        lyricsFullScreenFontSize = size
        playerPrefs.setLyricsFontSize(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, size)
    }

    fun updateLyricsSidebarFontSize(size: Float) {
        lyricsSidebarFontSize = size
        playerPrefs.setLyricsFontSize(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, size)
    }

    fun updateLyricsFullScreenUiStyle(style: com.alananasss.kittytune.data.local.LyricsUiStyle) {
        lyricsFullScreenUiStyle = com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED
        playerPrefs.setLyricsUiStyle(com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED)
    }

    fun updateLyricsSidebarUiStyle(style: com.alananasss.kittytune.data.local.LyricsUiStyle) {
        lyricsSidebarUiStyle = com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED
        playerPrefs.setLyricsUiStyle(com.alananasss.kittytune.data.local.LyricsUiStyle.ENHANCED)
    }

    fun updateLyricsFullScreenAlignment(alignment: com.alananasss.kittytune.data.local.LyricsAlignment) {
        lyricsFullScreenAlignment = alignment
        playerPrefs.setLyricsAlignment(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, alignment)
    }

    fun updateLyricsSidebarAlignment(alignment: com.alananasss.kittytune.data.local.LyricsAlignment) {
        lyricsSidebarAlignment = alignment
        playerPrefs.setLyricsAlignment(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, alignment)
    }

    fun updateLyricsFullScreenDisplayStyle(style: com.alananasss.kittytune.data.local.LyricsDisplayStyle) {
        lyricsFullScreenDisplayStyle = style
    }

    fun updateLyricsSidebarDisplayStyle(style: com.alananasss.kittytune.data.local.LyricsDisplayStyle) {
        lyricsSidebarDisplayStyle = style
    }

    fun updateLyricsFullScreenLineSpacing(spacing: Float) {
        lyricsFullScreenLineSpacing = spacing
        playerPrefs.setLyricsLineSpacing(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, spacing)
    }

    fun updateLyricsSidebarLineSpacing(spacing: Float) {
        lyricsSidebarLineSpacing = spacing
        playerPrefs.setLyricsLineSpacing(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, spacing)
    }

    fun updateLyricsFullScreenHorizontalMargin(margin: Float) {
        lyricsFullScreenHorizontalMargin = margin
        playerPrefs.setLyricsHorizontalMargin(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, margin)
    }

    fun updateLyricsSidebarHorizontalMargin(margin: Float) {
        lyricsSidebarHorizontalMargin = margin
        playerPrefs.setLyricsHorizontalMargin(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, margin)
    }

    fun updateLyricsFullScreenVerticalOffset(offset: Float) {
        lyricsFullScreenVerticalOffset = offset
        playerPrefs.setLyricsVerticalOffset(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, offset)
    }

    fun updateLyricsSidebarVerticalOffset(offset: Float) {
        lyricsSidebarVerticalOffset = offset
        playerPrefs.setLyricsVerticalOffset(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, offset)
    }

    fun updateLyricsFullScreenActiveScale(scale: Float) {
        lyricsFullScreenActiveScale = scale
        playerPrefs.setLyricsActiveScale(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, scale)
    }

    fun updateLyricsSidebarActiveScale(scale: Float) {
        lyricsSidebarActiveScale = scale
        playerPrefs.setLyricsActiveScale(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, scale)
    }

    fun updateLyricsFullScreenLineBlurEnabled(enabled: Boolean) {
        lyricsFullScreenLineBlurEnabled = enabled
        playerPrefs.setLyricsLineBlurEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.FULLSCREEN, enabled)
    }

    fun updateLyricsSidebarLineBlurEnabled(enabled: Boolean) {
        lyricsSidebarLineBlurEnabled = enabled
        playerPrefs.setLyricsLineBlurEnabled(com.alananasss.kittytune.data.local.LyricsSurfaceMode.SIDEBAR, enabled)
    }

    fun lyricsFontFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenFont
        isSidebar -> lyricsSidebarFont
        else -> lyricsFont
    }

    fun fontSizeFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenFontSize
        isSidebar -> lyricsSidebarFontSize
        else -> lyricsFontSize
    }

    fun alignmentFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenAlignment
        isSidebar -> lyricsSidebarAlignment
        else -> lyricsAlignment
    }

    fun lineBlurFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenLineBlurEnabled
        isSidebar -> lyricsSidebarLineBlurEnabled
        else -> lyricsLineBlurEnabled
    }

    fun lineSpacingFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenLineSpacing
        isSidebar -> lyricsSidebarLineSpacing
        else -> lyricsLineSpacing
    }

    fun activeScaleFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenActiveScale
        isSidebar -> lyricsSidebarActiveScale
        else -> lyricsActiveScale
    }

    fun horizontalMarginFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenHorizontalMargin
        isSidebar -> lyricsSidebarHorizontalMargin
        else -> lyricsHorizontalMargin
    }

    fun verticalOffsetFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenVerticalOffset
        isSidebar -> lyricsSidebarVerticalOffset
        else -> lyricsVerticalOffset
    }

    fun wordSyncEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenWordSyncEnabled
        isSidebar -> lyricsSidebarWordSyncEnabled
        else -> isWordSyncEnabled
    }

    fun appleMusicEffectEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenAppleMusicEffectEnabled
        isSidebar -> lyricsSidebarAppleMusicEffectEnabled
        else -> isAppleMusicEffectEnabled
    }

    fun duetViewEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenDuetViewEnabled
        isSidebar -> lyricsSidebarDuetViewEnabled
        else -> isDuetViewEnabled
    }

    fun splitBackingVocalsFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenSplitBackingVocalsEnabled
        isSidebar -> lyricsSidebarSplitBackingVocalsEnabled
        else -> isSplitBackingVocalsEnabled
    }

    fun revealWordsFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenRevealWordsEnabled
        isSidebar -> lyricsSidebarRevealWordsEnabled
        else -> isRevealWordsEnabled
    }

    fun sweepEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenSweepEnabled
        isSidebar -> lyricsSidebarSweepEnabled
        else -> lyricsSweepEnabled
    }

    fun instrumentalIndicatorStyleFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenInstrumentalIndicatorStyle
        isSidebar -> lyricsSidebarInstrumentalIndicatorStyle
        else -> instrumentalIndicatorStyle
    }

    fun lrcBounceEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenLrcBounceEnabled
        isSidebar -> lyricsSidebarLrcBounceEnabled
        else -> lyricsLrcBounceEnabled
    }

    fun bounceFactorFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenBounceFactor
        isSidebar -> lyricsSidebarBounceFactor
        else -> lyricsBounceFactor
    }

    fun glowFactorFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenGlowFactor
        isSidebar -> lyricsSidebarGlowFactor
        else -> lyricsGlowFactor
    }

    fun fillTransitionWidthFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenFillTransitionWidth
        isSidebar -> lyricsSidebarFillTransitionWidth
        else -> lyricsFillTransitionWidth
    }

    fun translationEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenTranslationEnabled
        isSidebar -> lyricsSidebarTranslationEnabled
        else -> isLyricsTranslationEnabled
    }

    fun romanizationEnabledFor(isFullScreen: Boolean = false, isSidebar: Boolean = false) = when {
        isFullScreen -> lyricsFullScreenRomanizationEnabled
        isSidebar -> lyricsSidebarRomanizationEnabled
        else -> isRomanizationEnabled
    }

    fun resetLyricsTypography(isFullScreen: Boolean, isSidebar: Boolean = false) {
        if (isFullScreen) {
            updateLyricsFullScreenFontSize(42f)
            updateLyricsFullScreenLineSpacing(0f)
            updateLyricsFullScreenHorizontalMargin(0f)
            updateLyricsFullScreenVerticalOffset(0.38f)
            updateLyricsFullScreenActiveScale(1.00f)
        } else if (isSidebar) {
            updateLyricsSidebarFontSize(22f)
            updateLyricsSidebarLineSpacing(0f)
            updateLyricsSidebarHorizontalMargin(0f)
            updateLyricsSidebarVerticalOffset(0.38f)
            updateLyricsSidebarActiveScale(1.00f)
        } else {
            updateLyricsFontSize(26f)
            updateLyricsLineSpacing(1.3f)
            updateLyricsHorizontalMargin(0f)
            updateLyricsVerticalOffset(0.38f)
            updateLyricsActiveScale(1.00f)
        }
    }

    private data class LyricWords(val texts: List<String> = emptyList(), val translations: Map<String, String> = emptyMap())

    private var lyricWords by mutableStateOf(LyricWords())

    var lyricTranslations by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    private var lyricRomanizations = emptyMap<String, String>()

    var lyricsTranslationStatus by mutableStateOf(LyricsTranslationStatus())
        private set

    private var translationJob: Job? = null

    private data class TranslationInput(
        val words: LyricWords,
        val plain: String?,
        val target: String?,
        val own: Boolean,
        val mxmTrackId: Long?,
        val config: TranslationConfig,
    ) {
        val texts: List<String>
            get() = words.texts.ifEmpty {
                plain?.let { LyricsUtils.formatPlainLyricsForDisplay(it, hideSectionTags = true).lines().map(String::trim).filter(String::isNotEmpty).distinct() }.orEmpty()
            }
    }

    private fun translationInput() = TranslationInput(
        words = lyricWords,
        plain = rawPlainLyrics.takeIf { lyricWords.texts.isEmpty() },
        target = lyricsTranslationLang.takeIf { anyTranslationEnabled },
        own = lyricsAreOwn,
        mxmTrackId = lyricsMxmTrackId,
        config = translationConfig,
    )

    private var translationConfig by mutableStateOf(TranslationSettings.config.value)

    private fun followLyricsForTranslation() {
        viewModelScope.launch { TranslationSettings.config.collect { translationConfig = it } }
        viewModelScope.launch {
            snapshotFlow { translationInput() }.distinctUntilChanged().collect { translateLyrics(it, ask = null) }
        }
        viewModelScope.launch {
            snapshotFlow { Triple(translationInput().texts, anyRomanizationEnabled, translationConfig) }
                .distinctUntilChanged()
                .collectLatest { (texts, enabled, _) ->
                    lyricRomanizations = emptyMap()
                    applyTrimToLyricsLines()
                    if (!enabled || texts.isEmpty()) return@collectLatest
                    val show: suspend (Map<String, String>) -> Unit = { lines ->
                        withContext(Dispatchers.Main) {
                            lyricRomanizations = lines.filter { (line, reading) -> !LyricsUtils.isDuplicateTranslation(line, reading) }
                            applyTrimToLyricsLines()
                        }
                    }
                    show(Translator.engine.romanize(texts, onPartial = show).lines)
                }
        }
    }

    private fun translateLyrics(input: TranslationInput, ask: TranslationAsk?) {
        translationJob?.cancel()
        val texts = input.texts
        if (input.target == null || texts.isEmpty()) {
            showTranslations(emptyMap(), LyricsTranslationStatus(providerId = input.config.providerId))
            return
        }
        translationJob = viewModelScope.launch {
            LyricsTranslation.run(lyricsToTranslate(texts, input.words.translations, input.own, input.mxmTrackId, input.target), input.target, ask) { lines, status ->
                withContext(Dispatchers.Main) {
                    val keepsOld = ask != null && lines.isEmpty() && status.stage != LyricsTranslationStatus.Stage.NOTHING
                    showTranslations(if (keepsOld) lyricTranslations else lines, status)
                    noticeTranslationFailure(status, asked = ask != null)
                }
            }
        }
    }

    private fun lyricsToTranslate(texts: List<String>, source: Map<String, String>, own: Boolean, mxmTrackId: Long?, target: String) =
        LyricsToTranslate(texts, source, own) {
            mxmTrackId?.let { MusixmatchClient.communityTranslations(context, it, TranslationLanguages.base(target)) }.orEmpty()
        }

    private fun showTranslations(lines: Map<String, String>, status: LyricsTranslationStatus) {
        lyricsTranslationStatus = status
        if (lyricTranslations == lines) return
        lyricTranslations = lines
        applyTrimToLyricsLines()
    }

    private var noticedFailure: Pair<String, TranslationFailure>? = null

    private fun noticeTranslationFailure(status: LyricsTranslationStatus, asked: Boolean) {
        val failure = status.failure
        if (failure == null) {
            if (status.stage == LyricsTranslationStatus.Stage.DONE && !status.allFromSource) noticedFailure = null
            return
        }
        val notice = status.providerId to failure
        if (!asked && noticedFailure == notice) return
        noticedFailure = notice
        viewModelScope.launch { emitUiEvent(str(failure.messageKey, status.serviceLabel)) }
    }

    fun translateLyricsNow() {
        translateLyrics(translationInput(), lyricsTranslationStatus.nextAsk)
    }

    fun openLyrics(targetTrack: Track? = null, forceSheet: Boolean = false) {
        val target = targetTrack ?: currentTrack ?: return
        if (target.id != currentTrack?.id) playPlaylist(listOf(target), 0)

        if (!forceSheet && playerPrefs.getInlineLyricsEnabled()) {
            toggleInlineLyrics()
        } else {
            lyricsMode = if (lyricsLines.isNotEmpty()) {
                LyricsMode.SYNCED
            } else {
                LyricsMode.PLAIN
            }
            showMenuSheet = false
            showLyricsSheet = true
        }
    }

    private fun parseArtistAndTitle(title: String, uploader: String): Pair<String, String> {
        val pairs = LyricsMatcher.generateCandidatePairs(title, uploader)
        val best = pairs.firstOrNull() ?: return Pair(uploader.trim(), title.trim())
        return Pair(best.second, best.first)
    }

    private fun generateSearchQueries(title: String, uploader: String, rawUploader: String? = null): List<String> {
        val queries = mutableSetOf<String>()
        val cleanArtist = uploader.replace(Regex("[^\\p{L}\\p{Nd}\\s\\-&'$]"), "").trim()
        val cleanTitle = title.replace(Regex("(?i)\\[.*?\\]|\\(.*?\\)"), "").trim()

        var parsedArtist = cleanArtist
        var parsedTitle = cleanTitle
        if (cleanTitle.contains("-")) {
            val parts = cleanTitle.split("-", limit = 2)
            parsedArtist = parts[0].replace(Regex("[^\\p{L}\\p{Nd}\\s\\-&'$]"), "").trim()
            parsedTitle = parts[1].trim()
        } else if (title.contains("-")) {
            val parts = title.split("-", limit = 2)
            parsedArtist = parts[0].replace(Regex("[^\\p{L}\\p{Nd}\\s\\-&'$]"), "").trim()
            parsedTitle = parts[1].replace(Regex("(?i)\\[.*?\\]|\\(.*?\\)"), "").trim()
        }
        val ultraCleanTitle = parsedTitle.replace(Regex("(?i)\\s+(w/|feat\\.?|ft\\.?|prod\\.?|x(?=\\s)).*"), "").trim()

        if (ultraCleanTitle.isNotBlank() && parsedArtist.isNotBlank()) queries.add("$ultraCleanTitle $parsedArtist")
        if (ultraCleanTitle.isNotBlank() && cleanArtist.isNotBlank() && cleanArtist != parsedArtist) queries.add("$ultraCleanTitle $cleanArtist")
        if (parsedTitle.isNotBlank() && parsedArtist.isNotBlank()) queries.add("$parsedTitle $parsedArtist")
        if (ultraCleanTitle.isNotBlank()) queries.add(ultraCleanTitle)
        if (parsedTitle.isNotBlank()) queries.add(parsedTitle)
        queries.add(cleanTitle)

        if (!rawUploader.isNullOrBlank()) {
            val cleanRaw = rawUploader.replace(Regex("[^\\p{L}\\p{Nd}\\s\\-&'$]"), "").trim()
            if (cleanRaw.isNotBlank() && cleanRaw != cleanArtist && cleanRaw != parsedArtist) {
                if (ultraCleanTitle.isNotBlank()) queries.add("$ultraCleanTitle $cleanRaw")
                if (parsedTitle.isNotBlank()) queries.add("$parsedTitle $cleanRaw")
            }
        }

        return queries.filter { it.length > 2 }.toList()
    }

    private fun loadLyrics(displayedTrack: Track?) {
        if (displayedTrack?.playbackKey() != uiCurrentTrack?.playbackKey()) return
        val track = displayedTrack?.let {
            if (isRemotePlayback && uiDuration > it.actualDurationMs) it.copy(fullDuration = uiDuration) else it
        }
        lyricsJob?.cancel()
        lyricsSync = com.alananasss.kittytune.data.LyricsSync.NONE
        MusicManager.lyricsOffsetMs = 0L
        showLyricsOffsetControls = false
        isLyricsLoading = track != null
        isSearchingLyrics = false
        hasManualLyricsSelection = false
        lyricsMxmTrackId = null
        lyricsAreOwn = false
        if (lyricSearchTrackId != track?.id || track == null) {
            manualLyricSearchJob?.cancel()
            pendingLyricSources.clear()
            manualSearchGeneration++
            unifiedLyricSearchResults.clear()
            lyricSearchTrackId = null
            isManualSearchLoading = false
        }

        if (track == null) {
            clearLyricsLinesAll()
            rawPlainLyrics = null
            lyricsSelection = null
            lyricsRevision++
            manualSearchQuery = ""
            return
        }
        val effectiveArtist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }
        val (parsedArtist, parsedTitle) = parseArtistAndTitle(track.title ?: "", effectiveArtist)
        val queries = generateSearchQueries(track.title ?: "", effectiveArtist, track.user?.username)
        manualSearchQuery = if (parsedTitle.isNotBlank() && parsedArtist.isNotBlank()) "$parsedTitle $parsedArtist" else (queries.firstOrNull() ?: "")

        lyricsJob = viewModelScope.launch(Dispatchers.IO) {
            val savedSync = com.alananasss.kittytune.data.LyricsOffsetRepository.get(track.id)
            withContext(Dispatchers.Main) {
                lyricsSync = savedSync
                MusicManager.lyricsOffsetMs = savedSync.offsetAt(uiCurrentPosition)
            }

            val custom = com.alananasss.kittytune.data.lyrics.CustomLyricsStore.get(track.id)
            if (custom != null) {
                withContext(Dispatchers.Main) { loadCustomLyrics(custom, persist = false) }
                return@launch
            }

            val preference = lyricsProvider.name

            val cached = LyricsCache.get(track.id, preference)
            if (cached != null && cached.found) {
                withContext(Dispatchers.Main) {
                    applyLyricsPayload(LyricsPayload(cached.lines, cached.plain, cached.provider, cached.resultId, cached.noLyrics))
                }
                prefetchQueueLyrics()
                return@launch
            }

            val local = loadEmbeddedLyrics(track)
            if (local != null) {
                withContext(Dispatchers.Main) { applyLyricsPayload(local) }
                prefetchQueueLyrics()
                return@launch
            }

            withContext(Dispatchers.Main) {
                if (isActive && track.playbackKey() == uiCurrentTrack?.playbackKey()) {
                    clearLyricsLinesAll()
                    rawPlainLyrics = null
                    lyricsSelection = null
                    lyricsRevision++
                }
            }

            val payload = resolveLyrics(track, queries)
            if (!isActive) return@launch

            LyricsCache.put(
                track.id,
                LyricsCache.Entry(
                    found = payload != null && (!payload.isEmpty || payload.noLyrics),
                    lines = payload?.lines.orEmpty(),
                    plain = payload?.plain,
                    provider = payload?.provider,
                    resultId = payload?.resultId,
                    noLyrics = payload?.noLyrics == true,
                    providerPreference = preference,
                ),
            )

            withContext(Dispatchers.Main) {
                applyLyricsPayload(payload ?: LyricsPayload(emptyList(), null, null))
            }
            prefetchQueueLyrics()
        }
    }

    private data class LyricsPayload(
        val lines: List<LyricLine>,
        val plain: String?,
        val provider: String?,
        val resultId: String? = null,
        val noLyrics: Boolean = false,
    ) {
        val isEmpty: Boolean get() = lines.isEmpty() && plain.isNullOrBlank()

        val mxmTrackId: Long?
            get() = resultId?.toLongOrNull().takeIf { provider == PreferredLyricsProvider.MUSIXMATCH.name && !noLyrics }
    }

    private data class LyricsCandidate(
        val lines: List<LyricLine>,
        val plain: String?,
        val provider: String,
        val matchScore: Float,
        val titleSimilarity: Float = 0f,
        val providerBonus: Float = 0f,
        val resultId: String? = null,
        val instrumental: Boolean = false,
    ) {
        val rank: Float get() = LyricsMatcher.rank(syncTier, matchScore, titleSimilarity, providerBonus)

        val syncTier: Int get() = LyricsMatcher.syncTier(lines, plain)

        val isUsable: Boolean get() = instrumental || syncTier > LyricsMatcher.SYNC_TIER_NONE
    }

    private fun applyLyricsPayload(payload: LyricsPayload, preloadOptions: Boolean = true) {
        setAndFilterLyricsLines(payload.lines)
        rawPlainLyrics = payload.plain?.takeUnless { LyricsUtils.looksLikeTtml(it) }
        lyricsMode = if (payload.lines.isNotEmpty()) LyricsMode.SYNCED else LyricsMode.PLAIN
        isLyricsLoading = false
        lyricsRevision++
        lyricsSelection = payload
        lyricsAreOwn = false
        lyricsMxmTrackId = payload.mxmTrackId
        val tr = uiCurrentTrack
        if (tr != null) {
            refineLyricVoices(tr)
            if (preloadOptions) searchLyricsInBackground(tr, manualSearchQuery)
        }
    }


    private val lyricVoicesCache = com.alananasss.kittytune.core.BoundedCache<Pair<PlaybackTrackKey, List<String?>>, List<LyricSinger>>(64)
    private var lyricVoicesJob: Job? = null

    private fun lyricVoicesKey(trackKey: PlaybackTrackKey, lines: List<LyricLine>) =
        trackKey to lines.map { line -> line.text.takeIf { line.isLeadVocal() } }

    private fun wantsLyricVoices(track: Track): Boolean =
        !isTrackDuetBlacklisted(track.id) && (isDuetViewEnabled || lyricsFullScreenDuetViewEnabled || lyricsSidebarDuetViewEnabled)

    private fun refineLyricVoices(track: Track) {
        lyricVoicesJob?.cancel()
        if (rawLyricsLines.isEmpty() || isTrackDuetBlacklisted(track.id)) return
        if (!isDuetViewEnabled && !lyricsFullScreenDuetViewEnabled && !lyricsSidebarDuetViewEnabled) return
        val lines = rawLyricsLines.toList()
        val trackKey = track.playbackKey()
        val key = lyricVoicesKey(trackKey, lines)
        lyricVoicesCache[key]?.let { voices ->
            if (voices.size == lines.size) setAndFilterLyricsLines(lines.mapIndexed { i, line -> line.copy(singer = voices[i], agent = null) })
            return
        }
        lyricVoicesJob = viewModelScope.launch(Dispatchers.IO) {
            val voices = lyricVoicesCache[key] ?: findLyricVoices(track, lines).also { lyricVoicesCache[key] = it }
            if (voices.size != lines.size) return@launch
            withContext(Dispatchers.Main) {
                if (uiCurrentTrack?.playbackKey() != track.playbackKey() || rawLyricsLines.toList() != lines) return@withContext
                val voiced = lines.mapIndexed { i, line -> line.copy(singer = voices[i], agent = null) }
                setAndFilterLyricsLines(voiced)
                lyricsRevision++
            }
        }
    }

    private suspend fun findLyricVoices(track: Track, lines: List<LyricLine>): List<LyricSinger> {
        val effectiveArtist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }
        val (artist, title) = parseArtistAndTitle(track.title ?: "", effectiveArtist)
        val songTitle = LyricsMatcher.titleParts(title).firstOrNull() ?: title
        val target = LyricsMatcher.Target(
            title = songTitle,
            artist = artist,
            durationMs = track.actualDurationMs,
            alternativeArtists = listOfNotNull(track.displayArtist, track.user?.username).filter { it.isNotBlank() },
        )
        val hit = com.alananasss.kittytune.data.network.GeniusClient.search("$songTitle $artist".trim())
            .filter { LyricsMatcher.isAcceptable(it.title, it.artist, target) }
            .maxByOrNull { LyricsMatcher.score(it.title, it.artist, 0.0, target) }
            ?: return emptyList()
        val page = com.alananasss.kittytune.data.network.GeniusClient.lyricsHtml(hit.id)
            ?.let(com.alananasss.kittytune.data.lyrics.GeniusVoices::parseHtml)
            ?: com.alananasss.kittytune.data.network.GeniusClient.lyrics(hit.id)
                ?.let(com.alananasss.kittytune.data.lyrics.GeniusVoices::parsePlain)
            ?: return emptyList()
        val featured = Regex("""(?i)(?:\(|\[|\s)(?:feat\.?|ft\.?|featuring|with)\s+([^)\]]+)""")
            .findAll(track.title.orEmpty()).flatMap { com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(it.groupValues[1]).asSequence() }.toList()
        val credited = com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(artist) +
            com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(effectiveArtist) +
            com.alananasss.kittytune.data.lyrics.GeniusVoices.splitNames(hit.artistNames.orEmpty()) + featured
        return com.alananasss.kittytune.data.lyrics.GeniusVoices.voicesFor(lines, page, credited).orEmpty()
    }

    private suspend fun loadEmbeddedLyrics(track: Track): LyricsPayload? {
        if (!playerPrefs.getLyricsPreferLocal()) return null
        val localTrack = DownloadManager.getLocalTrack(track.id) ?: return null
        if (localTrack.localAudioPath.isEmpty()) return null
        val raw = LyricsUtils.extractLocalLyrics(localTrack.localAudioPath)
        if (raw.isNullOrBlank()) return null
        val trackDurationMs = track.actualDurationMs
        val parsed = LyricsUtils.parseLyricsContent(raw, trackDurationMs)
        if (parsed.isEmpty() && LyricsUtils.looksLikeTtml(raw)) return null
        return LyricsPayload(
            lines = parsed.ifEmpty { listOf(LyricLine(raw, 0, trackDurationMs)) },
            plain = raw.takeIf { parsed.isEmpty() },
            provider = "LOCAL",
        )
    }

    private fun prefetchQueueLyrics() {
        val next = _queue.getOrNull(currentQueueIndex + 1) ?: return
        if (next.id == currentTrack?.id) return
        val preference = lyricsProvider.name
        val cached = LyricsCache.get(next.id, preference)
        val wantsVoices = wantsLyricVoices(next)
        val wantsWords = anyTranslationEnabled || anyRomanizationEnabled
        if (cached != null && (!wantsWords || cached.lines.isEmpty()) && (!wantsVoices || cached.lines.isEmpty() || lyricVoicesCache[lyricVoicesKey(next.playbackKey(), cached.lines)] != null)) {
            return
        }

        lyricsPrefetchJob?.cancel()
        lyricsPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            var found = cached?.let { LyricsPayload(it.lines, it.plain, it.provider, it.resultId, it.noLyrics) }
            val lines = if (cached != null) cached.lines else {
                val effectiveArtist = next.displayArtist.ifBlank { next.user?.username.orEmpty() }
                val queries = generateSearchQueries(next.title ?: "", effectiveArtist, next.user?.username)
                val payload = runCatching { resolveLyrics(next, queries) }.getOrNull()
                if (!isActive) return@launch
                LyricsCache.put(
                    next.id,
                    LyricsCache.Entry(
                        found = payload != null && (!payload.isEmpty || payload.noLyrics),
                        lines = payload?.lines.orEmpty(),
                        plain = payload?.plain,
                        provider = payload?.provider,
                        resultId = payload?.resultId,
                        noLyrics = payload?.noLyrics == true,
                        providerPreference = preference,
                    ),
                )
                found = payload
                payload?.lines.orEmpty()
            }
            val words = lines.map { it.text.trim() }.filter { it.isNotEmpty() }.distinct()
            if (words.isNotEmpty()) launch {
                val target = lyricsTranslationLang.takeIf { anyTranslationEnabled }
                val source = lines.filter { !it.translation.isNullOrBlank() }.associate { it.text.trim() to it.translation!!.trim() }
                if (target != null) LyricsTranslation.run(lyricsToTranslate(words, source, own = false, found?.mxmTrackId, target), target) { _, _ -> }
                if (anyRomanizationEnabled) Translator.engine.romanize(words)
            }
            if (wantsVoices && lines.isNotEmpty()) {
                val key = lyricVoicesKey(next.playbackKey(), lines)
                if (lyricVoicesCache[key] == null) {
                    val voices = runCatching { findLyricVoices(next, lines) }.getOrNull() ?: return@launch
                    if (isActive) lyricVoicesCache[key] = voices
                }
            }
        }
    }

    private suspend fun searchGenericProviderCandidate(
        prefProvider: PreferredLyricsProvider,
        target: LyricsMatcher.Target,
        trackDurationMs: Long,
        trackId: String,
        albumTitle: String?,
    ): LyricsCandidate? {
        val provider = LyricsProviders.all[prefProvider] ?: return null
        val candidates = LyricsMatcher.generateCandidatePairs(target.title, target.artist)
        for ((candTitle, candArtist) in candidates) {
            if (!currentCoroutineContext().isActive) return null
            try {
                val result = provider.getLyrics(
                    id = trackId,
                    title = candTitle,
                    artist = candArtist,
                    album = albumTitle,
                    duration = (trackDurationMs / 1000).toInt(),
                )
                val raw = result.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
                val lineSynced = if (prefProvider == PreferredLyricsProvider.LRCLIB) {
                    parseLrcLibLyrics(raw, null, null, trackDurationMs)
                } else null
                val parsed = lineSynced?.lines ?: LyricsUtils.parseLyricsContent(raw, trackDurationMs)
                if (lineSynced != null && lineSynced.rawContent == null) continue
                if (parsed.isEmpty() && LyricsUtils.looksLikeTtml(raw)) continue
                val instrumental = ManualLyricsSearch.isInstrumental(raw, parsed)
                val plain = if (instrumental) null else lineSynced?.plain ?: raw.takeIf { parsed.isEmpty() }
                val matchScore = LyricsMatcher.score(candTitle, candArtist, (trackDurationMs / 1000.0), target)
                val titleSim = LyricsMatcher.titleSimilarity(candTitle, target)
                return LyricsCandidate(
                    lines = if (instrumental) emptyList() else parsed,
                    plain = plain,
                    provider = prefProvider.name,
                    resultId = ManualLyricsSearch.genericResultId(candTitle, candArtist, raw),
                    instrumental = instrumental &&
                        LyricsMatcher.titleSimilarity(candTitle, target) >= LyricsMatcher.CONFIDENT_MATCH &&
                        LyricsMatcher.artistSimilarity(candArtist, target) >= LyricsMatcher.CONFIDENT_MATCH,
                    matchScore = matchScore.coerceAtLeast(0.85f),
                    titleSimilarity = titleSim.coerceAtLeast(0.85f),
                )
            } catch (e: Exception) {
            }
        }
        return null
    }

    private suspend fun resolveLyrics(
        track: Track,
        queries: List<String>,
    ): LyricsPayload? = coroutineScope {
        PaxsenixClient.setApiKey(playerPrefs.getPaxsenixApiKey())
        val effectiveArtist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }
        val (parsedArtist, parsedTitle) = parseArtistAndTitle(track.title ?: "", effectiveArtist)
        val target = LyricsMatcher.Target(
            title = parsedTitle.ifBlank { track.title ?: "" },
            artist = parsedArtist.ifBlank { effectiveArtist },
            durationMs = track.actualDurationMs,
            alternativeTitles = listOfNotNull(track.title, parsedTitle, track.title?.let { LyricsMatcher.cleanNoiseAndBrackets(it) }).filter { it.isNotBlank() }.distinct(),
            alternativeArtists = listOfNotNull(
                track.displayArtist,
                parsedArtist,
                track.publisherMetadata?.artist,
                track.user?.username,
            ).filter { it.isNotBlank() }.distinct(),
        )
        val trackDurationMs = track.actualDurationMs
        val enabledProviders = playerPrefs.getLyricsProviderOrder()
            .filter { playerPrefs.getLyricsProviderEnabled(it) }
        val orderedProviders = DataSaver.restrictLyricsProviders(context, enabledProviders)
            .ifEmpty { if (DataSaver.isLyricsRestrictionActive(context)) emptyList() else DefaultLyricsProviderOrder }

        suspend fun candidateFrom(providerId: PreferredLyricsProvider): LyricsCandidate? = when (providerId) {
            PreferredLyricsProvider.MUSIXMATCH -> {
                val query = queries.firstOrNull() ?: "${target.title} ${target.artist}".trim()
                var found: LyricsCandidate? = null
                for (spelling in LyricsMatcher.queryVariants(query, track.title.orEmpty())) {
                    found = searchMusixmatchCandidates(spelling, target, trackDurationMs).firstOrNull()
                    if (found != null) break
                }
                found ?: com.alananasss.kittytune.data.lyrics.TitleSpellings.respelled(query)?.let { respelled ->
                    searchMusixmatchCandidates(respelled, target, trackDurationMs).firstOrNull()
                }
            }
            PreferredLyricsProvider.LRCLIB -> {
                val lrcLibQueries = (queries.firstOrNull()?.let { LyricsMatcher.queryVariants(it, track.title.orEmpty()) }.orEmpty() +
                    LyricsMatcher.titleParts(target.title).map { "$it ${target.artist}".trim() })
                    .ifEmpty { listOf("${target.title} ${target.artist}".trim()) }
                var found: LyricsCandidate? = null
                for (q in lrcLibQueries) {
                    found = searchLrcLibCandidates(q, target, trackDurationMs)
                        .filter { it.isUsable }
                        .maxWithOrNull(compareBy<LyricsCandidate> { it.instrumental }.thenBy { it.rank })
                    if (found != null) break
                }
                found ?: queries.firstOrNull()
                    ?.let { com.alananasss.kittytune.data.lyrics.TitleSpellings.respelled(it) }
                    ?.let { respelled ->
                        searchLrcLibCandidates(respelled, target, trackDurationMs).filter { it.isUsable }.maxWithOrNull(compareBy<LyricsCandidate> { it.instrumental }.thenBy { it.rank })
                    }
            }
            PreferredLyricsProvider.UNISON, PreferredLyricsProvider.SIMPMUSIC -> {
                val lookup = LyricsSearchTrack(track.id.toString(), target.title, target.artist,
                    track.publisherMetadata?.albumTitle, trackDurationMs)
                val results = if (providerId == PreferredLyricsProvider.UNISON) {
                    listOfNotNull(ManualLyricsSearch.lookupUnison(lookup, target.title, target.artist))
                } else {
                    ManualLyricsSearch.searchSimpMusic(
                        query = "${target.title} ${target.artist}",
                        durationMs = trackDurationMs,
                        target = target,
                        videoId = track.id.toString(),
                    )
                }
                ManualLyricsSearch.merge(emptyList(), results, target)
                    .firstOrNull {
                        LyricsMatcher.isAcceptable(it.name, it.artistName, target) &&
                            LyricsMatcher.durationMatches(it.durationSec, trackDurationMs) &&
                            (!it.noLyrics || ManualLyricsSearch.isConfirmedInstrumental(it, target))
                    }?.let { result ->
                        val raw = result.rawContent
                        val lines = if (raw != null && !result.noLyrics) {
                            LyricsUtils.parseLyricsContent(raw, trackDurationMs)
                        } else emptyList()
                        LyricsCandidate(
                            lines = lines,
                            plain = raw.takeIf { lines.isEmpty() && !result.noLyrics },
                            provider = providerId.name,
                            matchScore = LyricsMatcher.score(result.name, result.artistName, result.durationSec, target),
                            titleSimilarity = LyricsMatcher.titleSimilarity(result.name, target),
                            resultId = result.id,
                            instrumental = result.instrumental,
                        )
                    }
            }
            PreferredLyricsProvider.GENIUS -> {
                null
            }
            else -> {
                searchGenericProviderCandidate(
                    prefProvider = providerId,
                    target = target,
                    trackDurationMs = trackDurationMs,
                    trackId = track.id.toString(),
                    albumTitle = track.publisherMetadata?.albumTitle,
                )
            }
        }

        val answers = orderedProviders.map { providerId ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(LYRICS_SOURCE_TIMEOUT_MS) { runCatching { candidateFrom(providerId) }.getOrNull() }
            }
        }.awaitAll()

        val best = answers.withIndex()
            .mapNotNull { (i, c) -> c?.takeIf { it.isUsable }?.let { i to it } }
            .maxWithOrNull(
                compareBy<Pair<Int, LyricsCandidate>> { (_, c) -> c.instrumental }
                    .thenBy { (_, c) -> c.matchScore >= LyricsMatcher.CONFIDENT_MATCH }
                    .thenBy { (_, c) -> c.syncTier }
                    .thenBy { (_, c) -> c.rank }
                    .thenByDescending { (i, _) -> i }
            )?.second

        val geniusAllowed = playerPrefs.getLyricsProviderEnabled(PreferredLyricsProvider.GENIUS) &&
            DataSaver.isLyricsProviderAllowed(context, PreferredLyricsProvider.GENIUS)
        val candidate = best
            ?: (if (geniusAllowed) searchGeniusCandidate(queries, target) else null)
            ?: return@coroutineScope null
        val syncedLines =
            if (candidate.syncTier >= LyricsMatcher.SYNC_TIER_LINE) candidate.lines else emptyList()
        LyricsPayload(
            lines = syncedLines,
            plain = candidate.plain
                ?: candidate.lines.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.text },
            provider = candidate.provider,
            resultId = candidate.resultId,
            noLyrics = candidate.instrumental,
        )
    }

    private suspend fun searchLrcLibCandidates(
        query: String,
        target: LyricsMatcher.Target,
        trackDurationMs: Long,
    ): List<LyricsCandidate> {
        val results = try {
            LrcLibClient.api.searchLyrics(query)
        } catch (e: Exception) {
            emptyList()
        }
        return results
            .filter { LyricsMatcher.isAcceptable(it.name, it.artistName, target) &&
                LyricsMatcher.durationMatches(it.duration, target.durationMs) }
            .map { result ->
                val instrumental = result.instrumental &&
                    LyricsMatcher.titleSimilarity(result.name, target) >= LyricsMatcher.CONFIDENT_MATCH &&
                    LyricsMatcher.artistSimilarity(result.artistName, target) >= LyricsMatcher.CONFIDENT_MATCH
                val parsed = result.parseLyrics(trackDurationMs)
                val candTitle = result.name
                val titleSim = LyricsMatcher.titleSimilarity(candTitle, target)
                LyricsCandidate(
                    lines = parsed.lines,
                    plain = parsed.plain,
                    provider = "LRCLIB",
                    resultId = result.id.toString(),
                    instrumental = instrumental,
                    matchScore = LyricsMatcher.score(result.name, result.artistName, result.duration, target),
                    titleSimilarity = titleSim,
                )
            }
    }

    private suspend fun searchMusixmatchCandidates(
        query: String,
        target: LyricsMatcher.Target,
        trackDurationMs: Long,
    ): List<LyricsCandidate> {
        val results = try {
            MusixmatchClient.search(context, query)
        } catch (e: Exception) {
            emptyList()
        }
        fun isInstrumental(hit: com.alananasss.kittytune.data.network.MxmTrack) =
            hit.instrumental == 1 &&
                LyricsMatcher.titleSimilarity(hit.trackName, target) >= LyricsMatcher.CONFIDENT_MATCH &&
                LyricsMatcher.artistSimilarity(hit.artistName, target) >= LyricsMatcher.CONFIDENT_MATCH
        val pick = results
            .filter {
                LyricsMatcher.isAcceptable(it.trackName, it.artistName, target) &&
                    LyricsMatcher.durationMatches(it.trackLength.toDouble(), target.durationMs) &&
                    (isInstrumental(it) || (it.instrumental == 0 &&
                        (it.hasLyrics != 0 || it.hasSubtitles == 1 || it.hasRichSync == 1)))
            }
            .maxWithOrNull(compareBy<com.alananasss.kittytune.data.network.MxmTrack> { isInstrumental(it) }.thenBy { hit ->
                val syncTier = when {
                    hit.hasRichSync == 1 -> LyricsMatcher.SYNC_TIER_WORD
                    hit.hasSubtitles == 1 -> LyricsMatcher.SYNC_TIER_LINE
                    else -> LyricsMatcher.SYNC_TIER_PLAIN
                }
                val score = LyricsMatcher.score(
                    hit.trackName, hit.artistName, hit.trackLength.toDouble(), target
                )
                val titleSim = LyricsMatcher.titleSimilarity(hit.trackName, target)
                LyricsMatcher.rank(
                    syncTier = syncTier,
                    matchScore = score,
                    titleSimilarity = titleSim,
                )
            }) ?: return emptyList()

        val data = if (isInstrumental(pick)) (emptyList<LyricLine>() to null) else try {
            MusixmatchClient.getLyricsData(context, pick.trackId, trackDurationMs)
        } catch (e: Exception) {
            return emptyList()
        }
        return listOf(
            LyricsCandidate(
                lines = data.first,
                plain = data.second,
                provider = "MUSIXMATCH",
                resultId = pick.trackId.toString(),
                instrumental = isInstrumental(pick),
                matchScore = LyricsMatcher.score(
                    pick.trackName,
                    pick.artistName,
                    pick.trackLength.toDouble(),
                    target,
                ),
                titleSimilarity = LyricsMatcher.titleSimilarity(pick.trackName, target),
            )
        )
    }

    private suspend fun searchGeniusCandidate(
        queries: List<String>,
        target: LyricsMatcher.Target,
    ): LyricsCandidate? {
        for (query in queries.take(3)) {
            if (!currentCoroutineContext().isActive) return null
            val pick = com.alananasss.kittytune.data.network.GeniusClient.search(query)
                .filter { LyricsMatcher.isAcceptable(it.title, it.artist, target) }
                .maxByOrNull { LyricsMatcher.score(it.title, it.artist, 0.0, target) }
                ?: continue
            val plain = com.alananasss.kittytune.data.network.GeniusClient.lyrics(pick.id) ?: continue
            return LyricsCandidate(
                lines = emptyList(),
                plain = plain,
                provider = "GENIUS",
                resultId = pick.id.toString(),
                matchScore = LyricsMatcher.score(pick.title, pick.artist, 0.0, target),
                titleSimilarity = LyricsMatcher.titleSimilarity(pick.title, target),
            )
        }
        return null
    }

    fun reloadLyrics() {
        uiCurrentTrack?.let { loadLyrics(it) }
    }


    var lyricsEditor by mutableStateOf<com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorState?>(null)
        private set

    var lyricsEditorPreview by mutableStateOf(false)
        private set

    val lyricsEditorHold: Boolean get() = lyricsEditor != null

    fun openLyricsEditor() {
        val track = currentTrack ?: return
        val synced = lyricsLines.filter { !it.isInstrumental }
        lyricsEditor = if (lyricsMode == LyricsMode.SYNCED && synced.isNotEmpty()) {
            val lines = com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorText.fromLyrics(synced)
            com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorState(track.id, lines.joinToString("\n") { if (it.isBackground) "(${it.text})" else it.text }, lines)
        } else {
            com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorState(track.id, com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorText.clean(rawPlainLyrics.orEmpty()))
        }
        lyricsEditorPreview = false
        isSearchingLyrics = false
        refreshPreloadedNext()
    }

    fun closeLyricsEditor(keepPreview: Boolean = false) {
        val wasPreviewing = lyricsEditorPreview
        lyricsEditor = null
        lyricsEditorPreview = false
        refreshPreloadedNext()
        if (wasPreviewing && !keepPreview) uiCurrentTrack?.let { loadLyrics(it) }
    }

    fun previewLyricsEditor() {
        val editor = lyricsEditor ?: return
        val lines = editor.build(duration)
        if (lines.isEmpty()) return
        setAndFilterLyricsLines(lines)
        lyricsMxmTrackId = null
        lyricsAreOwn = true
        rawPlainLyrics = lines.joinToString("\n") { it.text }
        lyricsMode = LyricsMode.SYNCED
        lyricsRevision++
        lyricsEditorPreview = true
        showLyricsSheet = true
    }

    fun endLyricsPreview() {
        lyricsEditorPreview = false
    }

    fun saveLyricsEditor() {
        val editor = lyricsEditor ?: return
        if (!editor.prepareOutput(requireComplete = false)) {
            lyricsEditorPreview = false
            emitUiEvent(getString(R.string.lyrics_editor_retime_before_save))
            return
        }
        val lines = editor.build(duration)
        if (lines.isEmpty()) return
        val yaml = com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorExport.toYaml(lines)
        val trackId = editor.trackId
        viewModelScope.launch {
            com.alananasss.kittytune.data.lyrics.CustomLyricsStore.put(trackId, yaml)
            if (uiCurrentTrack?.id == trackId) {
                setAndFilterLyricsLines(lines)
                lyricsMxmTrackId = null
                lyricsAreOwn = true
                rawPlainLyrics = lines.joinToString("\n") { it.text }
                lyricsMode = LyricsMode.SYNCED
                lyricsRevision++
            }
            closeLyricsEditor(keepPreview = true)
            emitUiEvent(getString(R.string.lyrics_editor_saved))
        }
    }

    fun deleteCustomLyrics() {
        val track = uiCurrentTrack ?: return
        viewModelScope.launch {
            com.alananasss.kittytune.data.lyrics.CustomLyricsStore.remove(track.id)
            loadLyrics(track)
        }
    }

    fun loadCustomLyrics(content: String, persist: Boolean = true) {
        val forTrack = uiCurrentTrack
        viewModelScope.launch {
            val trackDuration = uiCurrentTrack?.actualDurationMs ?: 0L
            lyricsJob?.cancel()
            hasManualLyricsSelection = true
            val readable = if (Regex("""^\s*\d+\s*\n\s*\d{1,2}:\d{2}:\d{2}[,.]\d+\s*-->""").containsMatchIn(content.replace("\r\n", "\n")))
                com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorExport.srtToLrc(content) ?: content else content
            val resultLines = LyricsUtils.parseLyricsContent(readable, trackDuration)
            if (persist && forTrack != null && resultLines.isNotEmpty()) {
                com.alananasss.kittytune.data.lyrics.CustomLyricsStore.put(forTrack.id, readable)
            }
            withContext(Dispatchers.Main) {
                setAndFilterLyricsLines(resultLines)
                lyricsSelection = null
                lyricsMxmTrackId = null
                lyricsAreOwn = true
                lyricsRevision++
                rawPlainLyrics = when {
                    resultLines.isNotEmpty() -> resultLines.joinToString("\n") { it.text }
                    LyricsUtils.looksLikeTtml(content) -> null
                    else -> content
                }
                lyricsMode = if (resultLines.isNotEmpty()) LyricsMode.SYNCED else LyricsMode.PLAIN
                isSearchingLyrics = false
                isLyricsLoading = false
            }
        }
    }

    fun adjustLyricsOffset(amount: Long) {
        updateLyricsSync(lyricsSync.adjustedAt(uiCurrentPosition, amount))
    }

    fun resetLyricsOffset() {
        updateLyricsSync(com.alananasss.kittytune.data.LyricsSync.NONE)
    }

    fun pinLyricsSyncStart() {
        updateLyricsSync(lyricsSync.withStartAt(uiCurrentPosition))
    }

    fun pinLyricsSyncEnd(): Boolean {
        val pinned = lyricsSync.withEndAt(uiCurrentPosition) ?: return false
        updateLyricsSync(pinned)
        return true
    }

    fun clearLyricsSyncEnd() {
        updateLyricsSync(lyricsSync.singleAt(uiCurrentPosition))
    }

    private fun updateLyricsSync(sync: com.alananasss.kittytune.data.LyricsSync) {
        lyricsSync = sync
        MusicManager.lyricsOffsetMs = sync.offsetAt(uiCurrentPosition)
        val trackId = uiCurrentTrack?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            com.alananasss.kittytune.data.LyricsOffsetRepository.put(trackId, sync)
        }
    }

    private suspend fun processLyricsResponse(response: LrcLibResponse?, trackDuration: Long) {
        val parsed = response?.parseLyrics(trackDuration)
        val resultLines = parsed?.lines.orEmpty()

        withContext(Dispatchers.Main) {
            setAndFilterLyricsLines(resultLines)
            lyricsMxmTrackId = null
            lyricsAreOwn = false

            rawPlainLyrics = parsed?.plain

            lyricsMode = if (resultLines.isNotEmpty()) {
                LyricsMode.SYNCED
            } else {
                LyricsMode.PLAIN
            }
            isLyricsLoading = false
            uiCurrentTrack?.let { refineLyricVoices(it) }
        }
    }

    private var manualLyricSearchJob: Job? = null

    fun searchLyricsManual(query: String, provider: String = manualSearchProvider) =
        startManualLyricsSearch(query, provider, onSettled = null)

    private fun startManualLyricsSearch(query: String, provider: String, onSettled: ((LyricsMatcher.Target) -> Unit)?) {
        manualSearchProvider = provider
        if (query.isBlank()) return
        val track = uiCurrentTrack ?: return
        manualLyricSearchJob?.cancel()
        val generation = ++manualSearchGeneration
        unifiedLyricSearchResults.clear()
        lyricSearchTrackId = track.id
        val sources = ManualLyricsSearch.providersFor(provider, playerPrefs, context)
        pendingLyricSources.clear()
        pendingLyricSources.addAll(sources)
        isManualSearchLoading = sources.isNotEmpty()

        val effectiveArtist = track.displayArtist.ifBlank { track.user?.username.orEmpty() }
        val searchTrack = LyricsSearchTrack(
            id = track.id.toString(),
            title = track.title.orEmpty(),
            artist = effectiveArtist.trim(),
            album = track.publisherMetadata?.albumTitle,
            durationMs = maxOf(track.actualDurationMs, uiDuration),
        )
        val (parsedArtist, parsedTitle) = parseArtistAndTitle(track.title ?: "", effectiveArtist)
        val target = LyricsMatcher.Target(
            title = parsedTitle.ifBlank { track.title.orEmpty() },
            artist = parsedArtist.ifBlank { effectiveArtist },
            durationMs = searchTrack.durationMs,
            alternativeTitles = (listOfNotNull(track.title) + LyricsMatcher.titleParts(parsedTitle)).filter { it.isNotBlank() },
            alternativeArtists = listOfNotNull(track.displayArtist, track.user?.username).filter { it.isNotBlank() },
        )

        manualLyricSearchJob = viewModelScope.launch {
            PaxsenixClient.setApiKey(playerPrefs.getPaxsenixApiKey())
            val merger = ProgressiveLyricsMerger()
            try {
                supervisorScope {
                    sources.forEach { source ->
                        launch(Dispatchers.IO) {
                            val found = withTimeoutOrNull(ManualLyricsSearch.PROVIDER_TIMEOUT_MS) {
                                ManualLyricsSearch.search(source, query, searchTrack)
                            }.orEmpty()
                            withContext(Dispatchers.Main) {
                                merger.merge(found, target,
                                    current = { unifiedLyricSearchResults.toList() },
                                    activeKey = { currentLyricsResultKey },
                                    isCurrent = { generation == manualSearchGeneration },
                                ) { merged ->
                                    unifiedLyricSearchResults.clear()
                                    unifiedLyricSearchResults.addAll(merged)
                                    pendingLyricSources.remove(source)
                                }
                            }
                        }
                    }
                }
                onSettled?.invoke(target)
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    if (generation == manualSearchGeneration) {
                        pendingLyricSources.clear()
                        isManualSearchLoading = false
                    }
                }
            }
        }
    }

    private fun searchLyricsInBackground(track: Track, query: String) {
        viewModelScope.launch {
            lyricsJob?.join()
            delay(600L)
            if (uiCurrentTrack?.id != track.id) return@launch
            if (lyricSearchTrackId == track.id &&
                (isManualSearchLoading || unifiedLyricSearchResults.isNotEmpty())) return@launch
            startManualLyricsSearch(query, ManualLyricsSearch.ALL) { target -> upgradeToSyncedLyrics(track, target) }
        }
    }

    internal fun upgradeToSyncedLyrics(track: Track, target: LyricsMatcher.Target) {
        if (uiCurrentTrack?.id != track.id || hasManualLyricsSelection || hasSelectedResultWithoutLyrics ||
            isLyricsLoading) return
        val currentTier = LyricsMatcher.syncTier(lyricsLines, rawPlainLyrics)
        val best = unifiedLyricSearchResults.firstOrNull {
            ManualLyricsSearch.syncTier(it) >= LyricsMatcher.SYNC_TIER_LINE &&
                ManualLyricsSearch.syncTier(it) > currentTier && ManualLyricsSearch.isConfidentMatch(it, target)
        } ?: return
        selectUnifiedLyricResult(best, isManualPick = false)
    }

    fun selectLyricResult(result: LrcLibResponse) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch(Dispatchers.IO) { processLyricsResponse(result, uiDuration) }
    }

    fun selectUnifiedLyricResult(result: UnifiedLyricResult, isManualPick: Boolean = true) {
        val track = uiCurrentTrack ?: return
        lyricsJob?.cancel()
        if (isManualPick) hasManualLyricsSelection = true
        val trackDuration = maxOf(track.actualDurationMs, uiDuration)
        val preference = lyricsProvider.name
        isLyricsLoading = true
        lyricsJob = viewModelScope.launch(Dispatchers.IO) {
            var finalLines = emptyList<LyricLine>()
            var finalPlain: String? = null

            if (!result.noLyrics && result.rawContent != null) {
                if (PreferredLyricsProvider.fromName(result.provider) == PreferredLyricsProvider.LRCLIB) {
                    val parsed = parseLrcLibLyrics(result.rawContent, null, result.plainContent, trackDuration)
                    finalLines = parsed.lines
                    finalPlain = parsed.plain
                } else {
                    finalLines = LyricsUtils.parseLyricsContent(result.rawContent, trackDuration)
                    if (finalLines.isEmpty() && !LyricsUtils.looksLikeTtml(result.rawContent)) {
                        finalPlain = result.rawContent
                    }
                }
            } else if (!result.noLyrics) {
                when (result.provider.uppercase()) {
                    "LRCLIB" -> {
                        try {
                            val parsed = LrcLibClient.api.getLyricsById(result.id.toLong()).parseLyrics(trackDuration)
                            finalLines = parsed.lines
                            finalPlain = parsed.plain
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    "GENIUS" -> {
                        finalPlain = com.alananasss.kittytune.data.network.GeniusClient
                            .lyrics(result.id.toLongOrNull() ?: 0L)
                    }

                    "MUSIXMATCH" -> {
                        val trackId = result.id.toLongOrNull()
                        if (trackId != null) {
                            val data = MusixmatchClient.getLyricsData(context, trackId, trackDuration)
                            finalLines = data.first
                            finalPlain = data.second
                        }
                    }

                    else -> {
                        val p = LyricsProviders.all[PreferredLyricsProvider.fromName(result.provider)]
                        if (p != null) {
                            val raw = p.getLyrics(
                                id = result.id,
                                title = result.name,
                                artist = result.artistName,
                                album = result.albumName,
                                duration = (trackDuration / 1000).toInt()
                            ).getOrNull()
                            if (!raw.isNullOrBlank()) {
                                finalLines = LyricsUtils.parseLyricsContent(raw, trackDuration)
                                if (finalLines.isEmpty() && !LyricsUtils.looksLikeTtml(raw)) finalPlain = raw
                            }
                        }
                    }
                }
            }

            val instrumental = result.instrumental || ManualLyricsSearch.isInstrumental(finalPlain, finalLines)
            if (instrumental) {
                finalLines = emptyList()
                finalPlain = null
            }
            val payload = LyricsPayload(
                lines = finalLines,
                plain = finalPlain?.takeIf { it.isNotBlank() },
                provider = PreferredLyricsProvider.fromName(result.provider)?.name ?: result.provider,
                resultId = result.id,
                noLyrics = finalLines.isEmpty() && finalPlain.isNullOrBlank(),
            )
            val applied = withContext(Dispatchers.Main) {
                if (uiCurrentTrack?.id != track.id) return@withContext false
                if (!isManualPick && (payload.isEmpty ||
                        LyricsMatcher.syncTier(payload.lines, payload.plain) <=
                            LyricsMatcher.syncTier(lyricsLines, rawPlainLyrics))
                ) {
                    isLyricsLoading = false
                    return@withContext false
                }
                applyLyricsPayload(payload, preloadOptions = false)
                if (isManualPick) isSearchingLyrics = false
                true
            }
            if (!applied) return@launch
            if (isManualPick) {
                LyricsCache.invalidate(track.id)
            } else if (!payload.isEmpty) {
                LyricsCache.put(
                    track.id,
                    LyricsCache.Entry(
                        found = true,
                        lines = payload.lines,
                        plain = payload.plain,
                        provider = payload.provider,
                        resultId = payload.resultId,
                        providerPreference = preference,
                    )
                )
            }
        }
    }

    fun navigateToTrackDetails(trackId: Long, initialTab: Int = 0) {
        showMenuSheet = false
        showDetailsSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "track_detail:$trackId?tab=$initialTab"
    }

    fun toggleFollowArtist(user: User?) {
        if (user == null || user.id <= 0) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performConfirmHaptic(context)
        viewModelScope.launch {
            try {
                com.alananasss.kittytune.data.DownloadManager.toggleSaveArtist(user)
                val isSaved = com.alananasss.kittytune.data.DownloadManager.isArtistSaved(user.id)
                val artistName = user.username ?: getString(R.string.the_artist)
                if (isSaved) {
                    emitUiEvent(getString(R.string.toast_subscribed_to, artistName))
                } else {
                    emitUiEvent(getString(R.string.toast_unsubscribed_from, artistName))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun navigateToTrackInsights(track: Track) {
        if (track.id <= 0) return
        showDetailsSheet = false
        showMenuSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "studio_insights/PLAYS/ALL_TIME/${track.id}/${com.alananasss.kittytune.ui.studio.encodeTitle(track.title.orEmpty())}"
    }

    fun navigateToEditTrack(track: Track) {
        showMenuSheet = false
        showDetailsSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "edit_track:${track.id}"
    }

    fun shareTrack(track: Track) {
        val appContext = getApplication<Application>().applicationContext
        com.alananasss.kittytune.ui.share.ShareLink.track(appContext, track)
        showMenuSheet = false
        AchievementManager.increment("social_star")
    }

    fun openTrackDetails(target: Track, onOffline: () -> Unit) {
        viewModelScope.launch {
            val isLocalFile = target.source == "local" || (target.id < 0 && target.source != "youtube")
            val isOffline = !com.alananasss.kittytune.utils.NetworkUtils.hasValidatedInternet(context)
            val useLocalDetails = isLocalFile || isOffline
            val localAudioPath = if (useLocalDetails) {
                DownloadManager.getLocalTrack(target.id)?.localAudioPath?.takeIf { it.isNotEmpty() }
            } else null
            if (isOffline && !isLocalFile && localAudioPath == null) {
                onOffline()
                return@launch
            }

            selectedTrackForSheet = target
            isLocalDetailsMode = useLocalDetails
            localFilePathForDetails = if (useLocalDetails) {
                localAudioPath ?: target.description?.removePrefix(getString(R.string.prefix_local_file_marker))
            } else null
            showMenuSheet = false
            showDetailsSheet = true

            if (!useLocalDetails && target.isSoundCloudCatalogTrack &&
                (target.user?.id == 0L || target.playbackCount == 0)
            ) {
                try {
                    val fullTrack = api.fetchTrackByIdMobile(target.id, target.secretToken)
                    if (fullTrack != null && selectedTrackForSheet === target) {
                        selectedTrackForSheet = fullTrack
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun openComments(targetTrack: Track? = null) {
        val target = targetTrack ?: selectedTrackForSheet ?: trackForMenu ?: currentTrack ?: return
        if (!target.hasSoundCloudComments()) return
        selectedTrackForSheet = target
        showMenuSheet = false
        showDetailsSheet = false
        showCommentsSheet = true
        if (currentUserId == 0L || currentUser == null) fetchUserProfile()
        loadComments(true, target)
    }

    fun onCommentSortChanged(sort: CommentSort) {
        if (commentSort == sort) return
        commentSort = sort
        loadComments(refresh = true, specificTrack = commentPageTrack)
    }

    fun navigateToExpandedQueue() {
        showMenuSheet = false
        showDetailsSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "expanded_queue"
    }

    fun resolveAndNavigateToArtist(username: String, artistId: Long? = null) {
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false

        if (artistId != null && artistId > 0) {
            navigateToPlaylistId = "profile:$artistId"
            return
        }

        val cleanName = username.replace("@", "")
            .replace(Regex("[\\p{C}\\p{Zl}\\p{Zp}]"), "")
            .trim()

        if (cleanName.isBlank()) return

        viewModelScope.launch {
            if (!cleanName.contains(Regex("\\s"))) {
                try {
                    val resolvedObject = api.resolveUrl("https://soundcloud.com/$cleanName")
                    val user = gson.fromJson(resolvedObject, User::class.java)
                    if (user.id > 0) {
                        navigateToPlaylistId = "profile:${user.id}"
                        return@launch
                    }
                } catch (_: Exception) {}
            }

            var fallbackScUser: User? = null
            try {
                val users = api.searchUsers(cleanName, limit = 5).collection
                val exactMatch = users.firstOrNull {
                    it.id > 0 && (
                        it.username.equals(cleanName, ignoreCase = true) ||
                            it.permalink.equals(cleanName, ignoreCase = true)
                        )
                }
                if (exactMatch != null) {
                    navigateToPlaylistId = "profile:${exactMatch.id}"
                    return@launch
                }
                fallbackScUser = users.firstOrNull { it.id > 0 }
            } catch (_: Exception) {}

            try {
                val search = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(cleanName)
                val match = search.artists.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
                    ?: search.artists.firstOrNull()
                if (match != null && match.id.isNotBlank()) {
                    navigateToSpotifyArtist(match.id)
                    return@launch
                }
            } catch (_: Exception) {}

            if (fallbackScUser != null) {
                navigateToPlaylistId = "profile:${fallbackScUser.id}"
                return@launch
            }

            emitUiEvent(getString(R.string.error_generic))
        }
    }

    suspend fun resolveArtistAvatar(artistName: String): String? {
        val cleanName = artistName.replace("@", "")
            .replace(Regex("[\\p{C}\\p{Zl}\\p{Zp}]"), "")
            .trim()
        if (cleanName.isBlank()) return null

        if (!cleanName.contains(Regex("\\s"))) {
            runCatching {
                val resolvedObject = api.resolveUrl("https://soundcloud.com/$cleanName")
                val user = gson.fromJson(resolvedObject, User::class.java)
                if (user.id > 0 && !user.avatarUrl.isNullOrBlank()) {
                    return user.avatarUrl
                }
            }
        }

        runCatching {
            val users = api.searchUsers(cleanName, limit = 5).collection
            val match = users.firstOrNull {
                it.id > 0 && (
                    it.username.equals(cleanName, ignoreCase = true) ||
                        it.permalink.equals(cleanName, ignoreCase = true)
                    )
            } ?: users.firstOrNull { it.id > 0 }
            if (!match?.avatarUrl.isNullOrBlank()) {
                return match?.avatarUrl
            }
        }

        return runCatching {
            val search = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(cleanName)
            val match = search.artists.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
                ?: search.artists.firstOrNull()
            match?.avatarUrl?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun navigateToTag(tagName: String) {
        showDetailsSheet = false; isPlayerExpanded = false; navigateToPlaylistId = "tag:$tagName"
    }

    fun openSelectArtistDialog(
        artists: List<SpotifyArtistRef>,
        track: Track?
    ) {
        showMenuSheet = false
        showDetailsSheet = false
        showCommentsSheet = false
        selectArtistOptions = artists
        selectedArtistDialogTrack = track
        showSelectArtistDialog = true
    }

    fun dismissSelectArtistDialog() {
        showSelectArtistDialog = false
        selectedArtistDialogTrack = null
        selectArtistOptions = emptyList()
    }

    private fun navigableArtists(
        artists: List<SpotifyArtistRef>?
    ): List<SpotifyArtistRef> =
        artists.orEmpty().filter { it.id.isNotBlank() || it.name.isNotBlank() }.distinctBy { it.id.ifBlank { it.name } }

    private fun navigableTrackArtists(track: Track): List<SpotifyArtistRef> {
        val explicit = navigableArtists(track.artists)
        if (explicit.size > 1) return explicit

        val hasSingleResolvedArtist = explicit.size == 1 && explicit.first().id.isNotBlank()
        if (!hasSingleResolvedArtist) {
            val uploader = track.user
            val names = com.alananasss.kittytune.domain.splitCreditedArtistNames(
                raw = track.displayArtist,
                uploaderUsername = uploader?.username,
            )
            if (names.size > 1) {
                return names.map { name ->
                    val matchesUploader = uploader != null && (
                        uploader.username.equals(name, ignoreCase = true) ||
                            uploader.permalink.equals(name, ignoreCase = true)
                        )
                    val uploaderUrn = uploader?.urn
                    when {
                        matchesUploader && !uploaderUrn.isNullOrBlank() &&
                            (uploaderUrn.startsWith("vk:") ||
                                uploaderUrn.startsWith("spotify:artist:") ||
                                uploaderUrn.startsWith("deezer:") ||
                                uploaderUrn.startsWith("tidal:") ||
                                uploaderUrn.startsWith("qobuz:")) -> {
                            SpotifyArtistRef(
                                id = uploaderUrn,
                                name = name,
                                avatarUrl = uploader.avatarUrl,
                                verified = uploader.verified
                            )
                        }
                        matchesUploader && uploader.id > 0 &&
                            (track.source == null || track.source == "soundcloud") -> {
                            SpotifyArtistRef(
                                id = "sc:${uploader.id}",
                                name = name,
                                avatarUrl = uploader.avatarUrl,
                                verified = uploader.verified
                            )
                        }
                        else -> SpotifyArtistRef(id = "", name = name)
                    }
                }
            }
        }
        return explicit
    }

    fun navigateToArtistChoice(
        artists: List<SpotifyArtistRef>?,
        fallbackUserId: Long? = null
    ) {
        val navigable = navigableArtists(artists)
        when {
            navigable.size > 1 -> openSelectArtistDialog(navigable, null)
            navigable.size == 1 -> onArtistSelected(navigable.first())
            else -> fallbackUserId?.takeIf { it > 0 }?.let { navigateToArtist(it) }
        }
    }

    fun onArtistSelected(artist: SpotifyArtistRef) {
        val track = selectedArtistDialogTrack
        dismissSelectArtistDialog()
        navigateToCreditedArtist(artist, track)
    }

    private fun navigateToCreditedArtist(artist: SpotifyArtistRef, track: Track?) {
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false

        if (artist.id.startsWith("sc:")) {
            val scId = artist.id.removePrefix("sc:").toLongOrNull()
            if (scId != null && scId > 0) {
                navigateToPlaylistId = "profile:$scId"
                return
            }
        }

        if (artist.id.startsWith("deezer:") || artist.id.startsWith("tidal:") || artist.id.startsWith("qobuz:")) {
            navigateToPlaylistId = artist.id
            return
        }

        val isVk = track?.source == "vk"
            || track?.user?.urn?.startsWith("vk:") == true
            || track?.permalinkUrl?.contains("vk.com") == true
            || artist.id.startsWith("vk:")

        if (isVk) {
            val slug = artist.id.removePrefix("vk:artist:").removePrefix("vk:").trim()
            val target = if (slug.isNotBlank()) slug else artist.name.trim()
            if (target.isNotBlank()) {
                navigateToPlaylistId = "profile:vk:artist:$target"
            }
            return
        }

        val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(
            artist.id.ifBlank { artist.uri ?: "" }
        )
        if (cleanId.isNotBlank()) {
            navigateToSpotifyArtist(cleanId)
        } else if (artist.name.isNotBlank()) {
            resolveAndNavigateToArtist(artist.name)
        }
    }

    fun navigateToTrackArtist(track: Track?, artist: SpotifyArtistRef? = null) {
        if (track == null) return
        if (artist != null) {
            navigateToCreditedArtist(artist, track)
            return
        }
        val navigable = navigableTrackArtists(track)
        if (navigable.size > 1) {
            openSelectArtistDialog(navigable, track)
            return
        }

        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false

        if (navigable.size == 1) {
            val single = navigable.first()
            val isVk = track.source == "vk"
                || track.user?.urn?.startsWith("vk:") == true
                || track.permalinkUrl?.contains("vk.com") == true
                || single.id.startsWith("vk:")
            if (isVk) {
                val slug = single.id.removePrefix("vk:artist:").removePrefix("vk:").trim()
                val target = if (slug.isNotBlank()) slug else single.name.trim()
                if (target.isNotBlank()) {
                    navigateToPlaylistId = "profile:vk:artist:$target"
                }
                return
            }
            val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(
                single.id.ifBlank { single.uri ?: "" }
            )
            if (cleanId.isNotBlank()) {
                navigateToSpotifyArtist(cleanId)
                return
            }
        }

        if (track.source == "vk" || track.user?.urn?.startsWith("vk:") == true || track.permalinkUrl?.contains("vk.com") == true) {
            val artistName = track.displayArtist.ifBlank { track.user?.username ?: "" }.trim()
            val userId = track.user?.id ?: 0L
            val navId = when {
                track.user?.urn?.startsWith("vk:") == true -> "profile:${track.user?.urn}"
                artistName.isNotBlank() -> "profile:vk:artist:$artistName"
                userId != 0L -> "profile:vk:user:$userId"
                else -> "profile:vk:artist:${track.title}"
            }
            navigateToPlaylistId = navId
            return
        }

        if (track.source == "spotify" || track.user?.urn?.startsWith("spotify:artist:") == true) {
            val artistId = track.artists?.firstOrNull()?.id
                ?: track.user?.permalink
                ?: track.user?.urn?.removePrefix("spotify:artist:")
                ?: ""
            if (artistId.isNotBlank()) {
                navigateToSpotifyArtist(artistId)
                return
            }
        }

        if (track.source in listOf("deezer", "tidal", "qobuz") ||
            track.user?.urn?.startsWith("deezer:") == true ||
            track.user?.urn?.startsWith("tidal:") == true ||
            track.user?.urn?.startsWith("qobuz:") == true
        ) {
            val artistUrn = track.user?.urn ?: track.user?.permalink ?: track.artists?.firstOrNull()?.id?.let { "${track.source}:artist:$it" }
            if (!artistUrn.isNullOrBlank()) {
                navigateToPlaylistId = artistUrn
                return
            }
        }

        if (track.user != null && track.user!!.id > 0) {
            navigateToUser(track.user)
        } else if (track.displayArtist.isNotBlank()) {
            resolveAndNavigateToArtist(track.displayArtist)
        }
    }

    fun navigateToArtist(userId: Long) {
        val currentT = currentTrack
        val targetsCurrentTrackArtist = currentT != null && (
            userId == 0L || currentT.user?.id == userId || currentT.user?.numericId == userId
        )
        if (targetsCurrentTrackArtist && currentT != null) {
            val navigable = navigableTrackArtists(currentT)
            if (navigable.size > 1) {
                openSelectArtistDialog(navigable, currentT)
                return
            }
        }
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        val currentU = currentTrack?.user
        if (targetsCurrentTrackArtist && (currentTrack?.source == "vk" || currentU?.urn?.startsWith("vk:") == true)) {
            val artistName = currentTrack?.displayArtist?.ifBlank { currentU?.username ?: "" }?.trim() ?: ""
            val navId = when {
                currentU?.urn?.startsWith("vk:") == true -> "profile:${currentU.urn}"
                artistName.isNotBlank() -> "profile:vk:artist:$artistName"
                userId != 0L -> "profile:vk:user:$userId"
                else -> "profile:vk:artist:${currentTrack?.title}"
            }
            navigateToPlaylistId = navId
            return
        }
        if (userId == 0L) {
            currentTrack?.let { navigateToTrackArtist(it) }
            return
        }
        if (currentU != null && (currentU.id == userId || currentU.numericId == userId)) {
            val urn = currentU.urn
            if (urn != null) {
                when {
                    urn.startsWith("spotify:artist:") -> {
                        navigateToPlaylistId = "profile:$urn"
                        return
                    }
                    urn.startsWith("deezer:artist:") || urn.startsWith("tidal:artist:") || urn.startsWith("qobuz:artist:") -> {
                        navigateToPlaylistId = urn
                        return
                    }
                }
            }
        }
        if (targetsCurrentTrackArtist && currentTrack?.source in listOf("deezer", "tidal", "qobuz")) {
            currentTrack?.let {
                navigateToTrackArtist(it)
                return
            }
        }
        navigateToPlaylistId = "profile:$userId"
    }

    fun navigateToUser(user: User?) {
        if (user == null) return
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        val navId = user.profileNavId
        if (navId.isNotBlank()) {
            navigateToPlaylistId = navId
            return
        }
        if (user.id in 1..999999999999L) {
            navigateToPlaylistId = "profile:${user.id}"
        } else if (!user.username.isNullOrBlank()) {
            resolveAndNavigateToArtist(user.username)
        }
    }

    fun navigateToSpotifyArtist(artistId: String) {
        val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(artistId)
        if (cleanId.isBlank()) return
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "spotify_artist:$cleanId"
    }

    fun navigateToAlbum(albumId: String) {
        if (albumId.startsWith("deezer:album:") || albumId.startsWith("tidal:album:") || albumId.startsWith("qobuz:album:")) {
            showDetailsSheet = false
            showMenuSheet = false
            showCommentsSheet = false
            isPlayerExpanded = false
            navigateToPlaylistId = albumId
            return
        }
        val cleanId = albumId.removePrefix("spotify:album:").removePrefix("spotify_album:").removePrefix("spotify:")
        if (cleanId.isBlank()) return
        showDetailsSheet = false
        showMenuSheet = false
        showCommentsSheet = false
        isPlayerExpanded = false
        navigateToPlaylistId = "spotify:album:$cleanId"
    }

    fun navigateToContext() {
        val context = currentContext
        if (context != null) {
            var destination = context.navigationId
            if (destination.isBlank()) return
            if (destination.startsWith("playlist_detail:")) {
                destination = destination.removePrefix("playlist_detail:")
            } else if (destination.startsWith("playlist_detail/")) {
                destination = destination.removePrefix("playlist_detail/")
            } else if (destination.startsWith("playlist_")) {
                destination = destination.removePrefix("playlist_")
            }
            destination = destination.removePrefix(TRAILER_NAV_PREFIX)
            isPlayerExpanded = false
            navigateToPlaylistId = destination
            return
        }

        val track = currentTrack ?: uiCurrentTrack ?: return
        val albumId = track.publisherMetadata?.albumId
        if (!albumId.isNullOrBlank()) {
            isPlayerExpanded = false
            navigateToPlaylistId = albumId
            return
        }
        val userId = track.user?.id
        if (userId != null && userId > 0L) {
            isPlayerExpanded = false
            navigateToPlaylistId = "profile:$userId"
            return
        }
    }

    fun onNavigationHandled() {
        navigateToPlaylistId = null
    }

    private fun unseenComments(page: List<Comment>): List<Comment> {
        fun confirmed(row: Comment): Comment = confirmedLikes[row.id]?.let { (liked, count) ->
            row.copy(isLiked = liked, likesCount = count)
        } ?: row
        val seen = commentsList.mapTo(HashSet()) { it.id }
        return page.filter { it.id !in deletedComments && seen.add(it.id) }.map { row ->
            val replies = row.replies?.filterNot { it.id in deletedComments }?.distinctBy { it.id }?.map(::confirmed)
            confirmed(if (replies == row.replies) row else row.copy(replies = replies))
        }
    }

    fun loadComments(refresh: Boolean = false, specificTrack: Track? = null) {
        val t = specificTrack ?: (if (refresh) null else commentPageTrack)
            ?: selectedTrackForSheet ?: trackForMenu ?: currentTrack ?: return
        val nextHref = commentNextHref
        if (!refresh && (nextHref == null || commentPageTrack?.id != t.id)) return

        val requestId = commentPageRequests.start(refresh) ?: return
        val cursor = if (refresh) null else commentNextCursor
        val sort = commentSort
        isCommentsLoading = true
        commentsErrorMessage = null
        if (refresh) {
            commentsErrorNeedsLogin = false
            clearCommentsActionError()
            if (commentPageTrack?.id != t.id) postsDuringLoad.clear()
            commentPageTrack = t
            deletedComments.clear()
            confirmedLikes.clear()
            commentsList.clear()
            commentNextHref = null
            commentNextCursor = null
            loadTrackReactions(t.id)
            loadBlockedUsers()
        }

        viewModelScope.launch {
            try {
                android.util.Log.d("PlayerViewModel", "loadComments: trackId=${t.id}, refresh=$refresh")
                val trackUrn = "soundcloud:tracks:${t.id}"
                val creatorId = t.user?.id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(t.user?.urn)
                val creatorUrn = if (creatorId > 0) "soundcloud:users:$creatorId" else null
                val creatorArtwork = t.user?.avatarUrl ?: t.artworkUrl
                val creatorName = t.displayArtist.ifBlank { t.user?.username ?: "" }

                val gqlSort = when (sort) {
                    CommentSort.NEWEST -> "NEWEST"
                    CommentSort.OLDEST -> "OLDEST"
                    CommentSort.TIMESTAMP -> "TIMESTAMP"
                    CommentSort.POPULAR -> null
                }

                if (refresh || (cursor != null && nextHref?.startsWith("graphql_cursor:") == true)) {
                    try {
                        val options = GraphQlCommentsOptionsInput(
                            sort = gqlSort,
                            first = 20,
                            repliesSort = "DESCENDING",
                            repliesFirst = 5,
                            after = cursor,
                            token = t.secretToken
                        )
                        val variables = GraphQlCommentsVariables(
                            trackUrn = trackUrn,
                            creatorUrn = creatorUrn,
                            options = options
                        )
                        val request = commentsRequest(sort, variables, replies = sort != CommentSort.POPULAR || popularComments.withReplies)
                        val responseJson = api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                        if (!commentPageRequests.isCurrent(requestId)) return@launch
                        val data = gson.fromJson(responseJson, GraphQlCommentsResponse::class.java)
                        val trackComments = data.data?.trackComments
                        val rawComments = trackComments?.comments

                        if (rawComments != null) {
                            android.util.Log.d("PlayerViewModel", "loadComments: GraphQL returned ${rawComments.size} comments")
                            val mappedComments = rawComments.map { it.toComment(creatorArtwork, creatorName) }
                            val newComments = unseenComments(mappedComments)
                            commentsList.addAll(newComments)
                            if (rawComments.isNotEmpty()) popularComments.check(trackUrn, t.secretToken)

                            val pageInfo = trackComments.pageInfo
                            if (pageInfo?.hasNextPage == true && !pageInfo.endCursor.isNullOrBlank()) {
                                commentNextCursor = pageInfo.endCursor
                                commentNextHref = "graphql_cursor:${pageInfo.endCursor}"
                            } else {
                                commentNextCursor = null
                                commentNextHref = null
                            }
                        } else {
                            val error = classifyGraphQlCommentError(data.errors)
                            val msg = commentErrorText(error)
                            if (commentsList.isEmpty()) {
                                commentsErrorMessage = msg
                                commentsErrorNeedsLogin = (error == SoundCloudCommentError.Unauthorized)
                            } else {
                                setCommentActionError(error)
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("PlayerViewModel", "loadComments: GraphQL error: ${e.message}", e)
                        val error = classifySoundCloudCommentError(e, t)
                        val msg = commentErrorText(error)
                        if (commentsList.isEmpty()) {
                            commentsErrorMessage = msg
                            commentsErrorNeedsLogin = (error == SoundCloudCommentError.Unauthorized)
                        } else {
                            setCommentActionError(error)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                if (commentPageRequests.finish(requestId)) {
                    isCommentsLoading = false
                    for ((posted, parent) in postsDuringLoad) {
                        if (posted.id !in deletedComments && (parent == null || parent !in deletedComments)) {
                            commentsList.acceptPost(posted, parent, sort, commentNextHref != null)
                        }
                    }
                    postsDuringLoad.clear()
                }
            }
        }
    }

    private fun updateCommentInList(commentId: Long, isLiked: Boolean, count: Int?) {
        val artist = commentPageTrack?.user
        val byArtist = currentUserId != 0L && artist?.id == currentUserId
        val change = { c: Comment ->
            c.copy(
                isLiked = isLiked,
                likesCount = count ?: c.likesCount,
                isLikedByCreator = if (byArtist) isLiked else c.isLikedByCreator,
                creatorArtworkUrl = if (byArtist) artist?.avatarUrl else c.creatorArtworkUrl,
                creatorUsername = if (byArtist) artist?.username else c.creatorUsername,
            )
        }
        commentsList.updateComment(commentId, change)
    }

    private fun parseTimestampFromUrn(urn: String?): Long {
        if (urn == null) return 0L
        val clean = urn.removePrefix("ts:").trim()
        if (clean.contains("#")) {
            val fragment = clean.substringAfter("#")
            if (fragment.contains("=")) {
                val value = fragment.substringAfter("=").toLongOrNull() ?: 0L
                return if (fragment.contains("seconds", ignoreCase = true)) value * 1000L else value
            }
            val raw = fragment.toLongOrNull() ?: 0L
            return if (raw in 1..9999L) raw * 1000L else raw
        }
        val raw = clean.toLongOrNull() ?: 0L
        return if (raw in 1..9999L) raw * 1000L else raw
    }

    private var reactionsTrackId = 0L

    private val nextReactionUsers = mutableMapOf<String, String>()
    private val loadingMoreReactionUsers = mutableSetOf<String>()
    val reactionMoments = ReactionMoments(viewModelScope, api)
    val repostReactions = RepostReactions(viewModelScope, api)
    val popularComments = PopularComments(viewModelScope) { api.postGraphQl("https://graph.soundcloud.com/graphql", it) }
    val topFanSteps = TopFanSteps(viewModelScope, api, onMe = { currentUser = it }, onFailed = ::sayItFailed)

    internal fun newTrackHonours() = TrackHonours(viewModelScope, api, ::sayItFailed)

    private fun sayItFailed() = android.widget.Toast.makeText(getApplication(), getString(R.string.error_generic), android.widget.Toast.LENGTH_SHORT).show()

    val artistSupport: ArtistSupport = ArtistSupport(
        viewModelScope, api,
        openPage = ::openSupportPage,
        pending = { PendingSupport.of(playerPrefs.getPendingSupport()) },
        keepPending = { playerPrefs.setPendingSupport(it?.toString()) },
        onEnd = { end ->
            sayHowSupportEnded(end)
            if (reactionsTrackId > 0L) loadTrackReactions(reactionsTrackId)
        },
    )

    private fun sayHowSupportEnded(end: ArtistSupport.Outcome) {
        val text = when (end) {
            ArtistSupport.Outcome.NOT_OPENED -> R.string.error_generic
            ArtistSupport.Outcome.PAID -> R.string.support_thanks
            ArtistSupport.Outcome.NOT_PAID -> R.string.support_not_paid
            ArtistSupport.Outcome.FAILED -> R.string.support_unchecked
        }
        android.widget.Toast.makeText(getApplication(), getString(text), android.widget.Toast.LENGTH_LONG).show()
    }

    val trackSupport: TrackSupport = TrackSupport(
        viewModelScope, api,
        openPage = ::openSupportPage,
        pending = { playerPrefs.getPendingPurchase() },
        keepPending = { playerPrefs.setPendingPurchase(it) },
        onEnd = ::sayHowSupportEnded,
        onDownloadFailed = ::trackSupportFailed,
    )

    internal fun trackSupportFailed() = sayItFailed()

    fun buyTrack(trackId: Long, extra: Int, onOpened: () -> Unit) {
        if (requireSignedInForCommentAction(getString(R.string.login_to_interact))) trackSupport.buy(trackId, extra, onOpened)
    }

    private fun openSupportPage(url: String) {
        val tab = androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true).build()
        tab.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(getApplication(), android.net.Uri.parse(url))
    }

    fun supportArtist(creatorId: Long, trackId: Long, amount: Int, onOpened: () -> Unit) {
        if (!requireSignedInForCommentAction(getString(R.string.login_to_interact))) return
        val second = if (trackId > 0L && trackId == uiCurrentTrack?.id) (currentPosition / 1000L).coerceAtLeast(0L) else 0L
        artistSupport.pay(PendingSupport(creatorId, trackId, second), amount, onOpened)
    }

    fun reactionsFor(trackId: Long): List<String> =
        shownReactions(if (trackId == reactionsTrackId) trackReactionCounts else emptyMap())

    fun toggleRepostReaction(repost: Repost, loaded: RepostEmoji, emoji: String) {
        if (!requireSignedInForCommentAction(getString(R.string.login_to_interact))) return
        repostReactions.toggle(repost, loaded, emoji) { android.widget.Toast.makeText(getApplication(), commentErrorText(classifySoundCloudCommentError(it, null)), android.widget.Toast.LENGTH_SHORT).show() }
    }

    fun loadMoreReactionUsers(trackId: Long, emoji: String) {
        val cursor = nextReactionUsers[emoji] ?: return
        if (trackId == reactionsTrackId && loadingMoreReactionUsers.add(emoji)) loadReactionUsersForEmoji(trackId, emoji, cursor)
    }

    fun loadTrackReactions(trackId: Long) {
        if (trackId != reactionsTrackId) {
            reactionsTrackId = trackId
            trackReactionCounts = emptyMap()
            trackReactionUsers = emptyMap()
            nextReactionUsers.clear()
            loadingMoreReactionUsers.clear()
        }
        viewModelScope.launch {
            try {
                val parentUrn = "soundcloud:tracks:$trackId"
                val query =
                    "query InteractionCountsByParent(" + '$' + "parentUrn: String!, " + '$' + "interactionTypeUrn: String!) { interactionCountsByParent(parentUrn: " + '$' + "parentUrn, interactionTypeUrn: " + '$' + "interactionTypeUrn) { interactionCounts { count, interactionTypeValueUrn } } }"
                val variables = GraphQlVariablesReactionCounts(parentUrn = parentUrn)
                val request = GraphQlRequest("InteractionCountsByParent", query, variables)
                val responseJson = api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                if (trackId != reactionsTrackId) return@launch
                val countsMap = responseJson.reactionCounts()
                trackReactionCounts = countsMap
                if (countsMap.isEmpty()) {
                    trackReactionUsers = emptyMap()
                } else {
                    countsMap.keys.forEach { emoji ->
                        loadReactionUsersForEmoji(trackId, emoji)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun loadReactionUsersForEmoji(trackId: Long, emoji: String, cursor: String = "") {
        viewModelScope.launch {
            try {
                isReactionsLoading = true
                val parentUrn = "soundcloud:tracks:$trackId"
                val interactionTypeValueUrn = emoji.reactionUrn()
                val query =
                    "query PaginatedReactionUsers(" + '$' + "interactionTypeValueUrn: String!, " + '$' + "parentUrn: String!, " + '$' + "interactionTypeUrn: String!, " + '$' + "cursor: String!, " + '$' + "limit: Int!) { parentInteractions(interactionTypeValueUrn: " + '$' + "interactionTypeValueUrn, parentUrn: " + '$' + "parentUrn, interactionTypeUrn: " + '$' + "interactionTypeUrn, limit: " + '$' + "limit, cursor: " + '$' + "cursor) { pageInfo { endCursor, hasNextPage } interactions { targetUrn, user { urn, username, userAvatarUrlTemplate } } } }"
                val variables = GraphQlVariablesReactionUsers(
                    parentUrn = parentUrn,
                    interactionTypeValueUrn = interactionTypeValueUrn,
                    limit = 50,
                    cursor = cursor,
                )
                val request = GraphQlRequest("PaginatedReactionUsers", query, variables)
                val responseJson = api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                val parentObj = responseJson.getAsJsonObject("data")?.getAsJsonObject("parentInteractions")
                val interactionsArray = parentObj?.getAsJsonArray("interactions")
                val users = mutableListOf<TrackReactionUserItem>()
                interactionsArray?.forEachIndexed { index, el ->
                    val obj = el.asJsonObject
                    val targetUrn = obj.get("targetUrn")?.asString ?: ""
                    val userObj = obj.getAsJsonObject("user")
                    val username = userObj?.get("username")?.asString ?: "Utilisateur"
                    val avatarTemplate = userObj?.get("userAvatarUrlTemplate")?.asString
                    val avatarUrl = if (!avatarTemplate.isNullOrBlank()) {
                        avatarTemplate.replace("{size}", "t50x50")
                    } else null
                    val urn = userObj?.get("urn")?.asString ?: "user_$index"
                    val timestampMs = parseTimestampFromUrn(targetUrn)
                    users.add(
                        TrackReactionUserItem(
                            id = "${urn}_$targetUrn",
                            username = username,
                            avatarUrl = avatarUrl,
                            timestampSeconds = timestampMs
                        )
                    )
                }
                if (trackId != reactionsTrackId) return@launch
                val updated = trackReactionUsers.toMutableMap()
                val next = responseJson.nextReactionCursor("parentInteractions")
                if (next == null || next == cursor) nextReactionUsers.remove(emoji) else nextReactionUsers[emoji] = next
                updated[emoji] = (if (cursor.isEmpty()) users else updated[emoji].orEmpty() + users).distinctBy { it.id }
                trackReactionUsers = updated
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                loadingMoreReactionUsers.remove(emoji)
                isReactionsLoading = false
            }
        }
    }

    fun startReplying(comment: Comment) {
        replyingToComment = comment
    }

    fun cancelReplying() {
        replyingToComment = null
    }

    fun dismissConfirmEmailDialog() {
        showConfirmEmailDialog = false
        confirmEmailErrorMessage = null
    }

    fun clearCommentsActionError() {
        commentsActionError = null
        commentsActionErrorNeedsLogin = false
    }

    private fun setCommentActionError(error: SoundCloudCommentError) {
        val msg = commentErrorText(error)
        commentsActionError = msg
        commentsActionErrorNeedsLogin = (error == SoundCloudCommentError.Unauthorized)
        emitUiEvent(msg)
    }

    fun promptLoginForComment(message: String = getString(R.string.login_to_comment)) {
        commentsActionError = message
        commentsActionErrorNeedsLogin = true
        emitUiEvent(message)
    }

    private fun requireSignedInForCommentAction(message: String = getString(R.string.login_to_comment)): Boolean {
        if (!tokenManager.isGuestMode() && (currentUserId != 0L || tokenManager.hasAccessToken())) {
            return true
        }
        promptLoginForComment(message)
        return false
    }

    fun requestLogin() {
        showCommentsSheet = false
        showConfirmEmailDialog = false
        confirmEmailErrorMessage = null
        isPlayerExpanded = false
        isSidePlayerOpen = false
        clearCommentsActionError()
        navigateToPlaylistId = "login"
    }

    fun resendConfirmationEmail() {
        if (isResendingConfirmationEmail) return
        isResendingConfirmationEmail = true
        confirmEmailErrorMessage = null
        viewModelScope.launch {
            try {
                val response = api.resendEmailConfirmation()
                if (response.isSuccessful) {
                    showConfirmEmailDialog = false
                    confirmEmailErrorMessage = null
                    emitUiEvent(getString(R.string.confirm_primary_email_sent))
                } else {
                    confirmEmailErrorMessage = getString(R.string.confirm_primary_email_error)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                confirmEmailErrorMessage = if (e is java.io.IOException) {
                    getString(R.string.error_comment_network)
                } else {
                    getString(R.string.confirm_primary_email_error)
                }
            } finally {
                isResendingConfirmationEmail = false
            }
        }
    }

    fun bindCommentsComposer(trackId: Long) {
        if (commentsComposerTrackId == trackId) return
        commentsComposerTrackId = trackId
        cancelReplying()
        clearCommentsActionError()
    }

    private fun commentErrorText(error: SoundCloudCommentError): String = when (error) {
        SoundCloudCommentError.Network -> getString(R.string.error_comment_network)
        SoundCloudCommentError.Disabled -> getString(R.string.error_comments_disabled)
        SoundCloudCommentError.NotAllowed -> getString(R.string.error_comment_not_allowed)
        SoundCloudCommentError.SecurityCheck -> getString(R.string.error_comment_security_check)
        SoundCloudCommentError.RateLimited -> getString(R.string.error_comment_rate_limited)
        SoundCloudCommentError.TooLong -> getString(R.string.error_comment_too_long)
        SoundCloudCommentError.Unauthorized -> getString(R.string.error_comment_auth)
        SoundCloudCommentError.Server -> getString(R.string.error_generic)
    }

    private fun classifyGraphQlCommentError(errors: List<GraphQlError>?): SoundCloudCommentError {
        val first = errors?.firstOrNull()
        val combined = listOfNotNull(first?.extensions?.code, first?.message).joinToString(" ")
        val isAuth = combined.contains("LOGIN_REQUIRED", ignoreCase = true) ||
            combined.contains("UNAUTHENTICATED", ignoreCase = true)
        return if (isAuth) SoundCloudCommentError.Unauthorized else SoundCloudCommentError.Server
    }

    fun postComment(body: String, timestamp: Long?, targetTrack: Track): Boolean {
        clearCommentsActionError()
        if (!requireSignedInForCommentAction()) return false
        if (targetTrack.commentable == false) {
            setCommentActionError(SoundCloudCommentError.Disabled)
            return false
        }
        val normalizedBody = normalizeMobileCommentBody(body)
        if (normalizedBody.isBlank() || isPostingComment || commentsComposerTrackId != targetTrack.id) return false
        val reply = replyingToComment
        if (ensureReplyMention(normalizedBody, reply).length > MAX_SOUNDCLOUD_COMMENT_LENGTH) {
            setCommentActionError(SoundCloudCommentError.TooLong)
            return false
        }
        val request = commentPostRequest(
            trackId = targetTrack.id,
            secretToken = targetTrack.secretToken,
            body = body,
            explicitTimestamp = timestamp,
            playingTrackId = uiCurrentTrack?.id,
            playingPosition = uiCurrentPosition,
            parentId = reply?.let { child ->
                commentsList.firstOrNull { root -> root.replies.orEmpty().any { it.id == child.id } }?.id ?: child.id
            },
            parentTimestamp = reply?.trackTimestamp,
        )
        submitComment(request, targetTrack)
        return true
    }

    private fun submitComment(request: CommentPostRequest, targetTrack: Track? = null) {
        val submittedReply = replyingToComment
        if (isPostingComment) return
        isPostingComment = true
        viewModelScope.launch {
            try {
                val wireBody = ensureReplyMention(request.body, submittedReply)
                val wireTrackTime = resolveMobileCommentTrackTime(request.timestamp)
                val response = api.postComment(
                    trackId = request.trackId,
                    body = MobileCreateCommentRequest(body = wireBody, trackTime = wireTrackTime),
                    secretToken = request.secretToken,
                )
                val newComment = response.toDomainComment(
                    sentTrackTimeMs = wireTrackTime,
                    fallbackUser = currentUser,
                ) ?: Comment(
                    id = System.currentTimeMillis(),
                    body = wireBody,
                    createdAt = java.time.Instant.now().toString(),
                    trackTimestamp = wireTrackTime,
                    user = currentUser,
                    _likesCount = 0,
                    isLiked = false,
                    replies = emptyList(),
                )
                val draft = drafts[request.trackId]
                val unchanged = draft != null && draft.value == request.body
                if (unchanged) draft.value = ""
                clearCommentsActionError()
                if (commentPageTrack?.id == request.trackId) {
                    if (isCommentsLoading) {
                        postsDuringLoad.add(newComment to request.parentId)
                    } else if (!commentsList.acceptPost(newComment, request.parentId, commentSort, commentNextHref != null)) {
                        loadComments(refresh = true, specificTrack = commentPageTrack)
                    }
                }
                if (unchanged && commentsComposerTrackId == request.trackId && replyingToComment === submittedReply) cancelReplying()
                emitUiEvent(getString(R.string.success_generic))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                val error = classifySoundCloudCommentError(e, targetTrack ?: commentPageTrack)
                if (error == SoundCloudCommentError.NotAllowed) {
                    confirmEmailErrorMessage = null
                    showConfirmEmailDialog = true
                } else {
                    setCommentActionError(error)
                }
            } finally {
                isPostingComment = false
            }
        }
    }

    private val reactionSentAt = mutableMapOf<Pair<Long, String>, Long>()

    fun sendQuickReaction(emoji: String, targetTrack: Track? = null) {
        if (!requireSignedInForCommentAction(getString(R.string.login_to_interact))) return
        val t = targetTrack ?: selectedTrackForSheet ?: trackForMenu ?: currentTrack ?: return
        val key = t.id to emoji
        val now = android.os.SystemClock.elapsedRealtime()
        if (reactionSentAt[key]?.let { now - it < REACTION_COOLDOWN_MS } == true) return
        reactionSentAt[key] = now
        val pos = currentPosition
        val seconds = (pos / 1000L).coerceAtLeast(0L)
        val userAvatar = currentUser?.avatarUrl

        activeWaveformReaction = WaveformReactionParticle(
            emoji = emoji,
            avatarUrl = userAvatar,
            timestamp = pos
        )

        viewModelScope.launch {
            try {
                api.writeReaction(true, TRACK_REACTION, "soundcloud:tracks:${t.id}", reactionTarget(seconds), emoji)
                loadTrackReactions(t.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reactionSentAt.remove(key)
                setCommentActionError(classifySoundCloudCommentError(e, t))
            }
        }
    }

    fun removeQuickReaction(emoji: String, targetTrack: Track? = null, timestampSeconds: Long? = null) {
        val t = targetTrack ?: selectedTrackForSheet ?: trackForMenu ?: currentTrack ?: return
        val pos = currentPosition
        val seconds = timestampSeconds ?: (pos / 1000L).coerceAtLeast(0L)

        viewModelScope.launch {
            try {
                val parentUrn = "soundcloud:tracks:${t.id}"
                val legacyUrn = "$parentUrn#secondsTimestamp=$seconds"
                val isLegacy = trackReactionUsers[emoji].orEmpty().any { it.id == "soundcloud:users:${currentUserId}_$legacyUrn" }
                api.writeReaction(false, TRACK_REACTION, parentUrn, if (isLegacy) legacyUrn else reactionTarget(seconds), emoji)
                loadTrackReactions(t.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setCommentActionError(classifySoundCloudCommentError(e, t))
                loadTrackReactions(t.id)
            }
        }
    }

    var loadingReplies by mutableStateOf<Set<Long>>(emptySet())
        private set
    var reportedComments by mutableStateOf(playerPrefs.getReportedComments())
        private set
    val blockedUsers: Set<Long> get() = com.alananasss.kittytune.data.AccountBlocks.ids

    private fun creatorUrn(t: Track): String? =
        (t.user?.id?.takeIf { it > 0L } ?: parseSoundCloudUrnId(t.user?.urn)).takeIf { it > 0L }?.let { "soundcloud:users:$it" }

    private suspend fun commentsQuery(request: GraphQlRequest): GraphQlCommentsResponse =
        gson.fromJson(api.postGraphQl("https://graph.soundcloud.com/graphql", request), GraphQlCommentsResponse::class.java)

    private fun GraphQlApiComment.onTrack(t: Track): Comment =
        toComment(t.user?.avatarUrl ?: t.artworkUrl, t.displayArtist.ifBlank { t.user?.username ?: "" })

    internal fun rightsOver(comment: Comment): CommentRights =
        commentRights(if (tokenManager.isGuestMode()) 0L else currentUserId, comment.user?.id, commentPageTrack?.user?.id)

    fun playFromComment(positionMs: Long) {
        val t = commentPageTrack
        if (t != null && t.id != uiCurrentTrack?.id) playTrackAtPosition(t, positionMs) else seekTo(positionMs)
    }

    fun loadMoreReplies(comment: Comment) {
        val t = commentPageTrack ?: return
        val cursor = comment.repliesCursor ?: return
        if (comment.id in loadingReplies) return
        loadingReplies = loadingReplies + comment.id
        viewModelScope.launch {
            try {
                val response = commentsQuery(
                    commentRepliesRequest("soundcloud:tracks:${t.id}", comment.id, creatorUrn(t), cursor, t.secretToken),
                )
                if (commentPageTrack?.id != t.id) return@launch
                val page = response.data?.trackCommentReplies
                val rows = page?.comments
                if (rows == null) {
                    setCommentActionError(classifyGraphQlCommentError(response.errors))
                    return@launch
                }
                commentsList.updateComment(comment.id) {
                    it.withMoreReplies(rows.map { row -> row.onTrack(t) }, page.pageInfo?.nextCursor(), deletedComments)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setCommentActionError(classifySoundCloudCommentError(e, t))
            } finally {
                loadingReplies = loadingReplies - comment.id
            }
        }
    }

    private fun loadBlockedUsers() =
        com.alananasss.kittytune.data.AccountBlocks.load(if (tokenManager.isGuestMode()) 0L else currentUserId)

    private fun changeComment(comment: Comment, send: suspend () -> retrofit2.Response<Unit>, onDone: () -> Unit) {
        if (!requireSignedInForCommentAction()) return
        if (!commentWrites.add(comment.id)) return
        clearCommentsActionError()
        viewModelScope.launch {
            try {
                val response = send()
                if (!response.isSuccessful) throw retrofit2.HttpException(response)
                onDone()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setCommentActionError(classifySoundCloudCommentError(e, commentPageTrack))
            } finally {
                commentWrites.remove(comment.id)
            }
        }
    }

    private fun dropComment(comment: Comment) {
        deletedComments.add(comment.id)
        commentsList.removeComment(comment.id)
        if (replyingToComment?.id == comment.id) cancelReplying()
    }

    fun deleteComment(comment: Comment) = changeComment(comment, { api.deleteComment(comment.id) }) {
        dropComment(comment)
        emitUiEvent(getString(R.string.comment_deleted))
    }

    fun reportComment(comment: Comment) {
        val delete = rightsOver(comment).reportDeletes
        val request = com.alananasss.kittytune.data.network.ReportCommentRequest("soundcloud:comments:${comment.id}", delete)
        changeComment(comment, { api.reportComment(request) }) {
            reportedComments = reportedComments + comment.id.toString()
            playerPrefs.setReportedComments(reportedComments)
            if (delete) dropComment(comment)
            emitUiEvent(getString(R.string.comment_reported))
        }
    }

    fun setCommentAuthorBlocked(comment: Comment, blocked: Boolean) {
        val author = comment.user?.id?.takeIf { it > 0L } ?: return
        if (requireSignedInForCommentAction()) com.alananasss.kittytune.data.AccountBlocks.set(author, blocked)
    }

    fun toggleCommentLike(comment: Comment) {
        if (!requireSignedInForCommentAction()) return
        val trackId = commentPageTrack?.id ?: return
        if (!commentWrites.add(comment.id)) return
        clearCommentsActionError()
        val newLikedState = !comment.isLiked
        val newCount = if (newLikedState) comment.likesCount + 1 else (comment.likesCount - 1).coerceAtLeast(0)
        updateCommentInList(comment.id, newLikedState, newCount)
        viewModelScope.launch {
            try {
                val parentUrn = "soundcloud:tracks:$trackId"
                val targetUrn = "soundcloud:comments:${comment.id}"
                val input = InteractionInput(parentUrn, targetUrn)
                val result = if (newLikedState) {
                    val query =
                        "mutation UpsertInteraction(" + '$' + "input: InteractionInput!) { upsertInteraction(input: " + '$' + "input) { interactionTypeUrn } }"
                    val request = GraphQlRequest("UpsertInteraction", query, GraphQlVariablesInteraction(input))
                    api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                } else {
                    val query =
                        "mutation RemoveInteraction(" + '$' + "input: InteractionInput!) { removeInteraction(input: " + '$' + "input) }"
                    val request = GraphQlRequest("RemoveInteraction", query, GraphQlVariablesInteraction(input))
                    api.postGraphQl("https://graph.soundcloud.com/graphql", request)
                }
                check(result.commentLikeAccepted(newLikedState))
                if (commentPageTrack?.id == trackId) {
                    confirmedLikes[comment.id] = newLikedState to newCount
                    updateCommentInList(comment.id, newLikedState, newCount)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (commentPageTrack?.id == trackId) updateCommentInList(comment.id, comment.isLiked, comment.likesCount)
                setCommentActionError(classifySoundCloudCommentError(e, commentPageTrack))
            } finally {
                commentWrites.remove(comment.id)
            }
        }
    }

    fun fetchUserProfile() {
        if (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrEmpty()) {
            com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = null
            com.alananasss.kittytune.data.AccountBlocks.load(0L)
            return
        }

        viewModelScope.launch {
            try {
                val me = api.getMePreferMobile()
                currentUserId = me.id
                loadBlockedUsers()
                currentUser = me
                playerPrefs.setCachedUserId(me.id)
                playerPrefs.setCachedUsername(me.username)
                playerPrefs.setCachedAvatarUrl(me.avatarUrl)
                com.alananasss.kittytune.data.together.Together.defaultName = me.username
                com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = me.avatarUrl
                SoundCloudTelemetryTracker.updateCurrentUserId(me.id)
                com.alananasss.kittytune.ui.widget.LikesWidget.refresh(getApplication())
                com.alananasss.kittytune.ui.widget.CommunityWidget.refresh(getApplication())
            } catch (_: Exception) {
            }
        }
    }

    fun startRadioFromTrack(track: Track) {
        showMenuSheet = false
        when (RadioEligibility.radioKind(track)) {
            RadioEligibility.Kind.SPOTIFY -> {
                val trackId = track.permalink?.takeIf { it.isNotBlank() && !it.contains("/") }
                    ?: track.permalinkUrl?.let {
                        com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(it)
                    }
                    ?: track.user?.urn?.let {
                        com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(it)
                    }
                    ?: track.id.toString()
                navigateToPlaylistId = "spotify_radio:$trackId"
            }
            RadioEligibility.Kind.TIDAL -> {
                val trackId = com.alananasss.kittytune.data.tidal.TidalSearchRepository.extractTrackId(track) ?: return
                navigateToPlaylistId = "tidal_radio:$trackId"
            }
            RadioEligibility.Kind.DEEZER -> {
                val artistId = deezerArtistId(track) ?: return
                navigateToPlaylistId = "deezer_radio:$artistId"
            }
            RadioEligibility.Kind.QOBUZ -> {
                val trackId = qobuzTrackId(track) ?: return
                navigateToPlaylistId = "qobuz_radio:$trackId"
            }
            RadioEligibility.Kind.YOUTUBE -> startYoutubeRadio(track)
            RadioEligibility.Kind.SOUND_CLOUD -> {
                navigateToPlaylistId = "station:${track.id}"
            }
            RadioEligibility.Kind.NONE -> return
        }
    }

    private fun deezerArtistId(track: Track): String? {
        track.user?.urn?.removePrefix("deezer:artist:")?.trim()
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { return it }
        val id = track.user?.id ?: 0L
        return if (id > 0L) id.toString() else null
    }

    private fun qobuzTrackId(track: Track): String? {
        track.permalink?.removePrefix("qobuz:track:")?.trim()
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { return it }
        val candidate = track.permalinkUrl?.substringAfterLast('/')?.substringBefore('?')?.trim().orEmpty()
        return candidate.takeIf { it.isNotBlank() }
    }

    fun startYoutubeRadio(track: Track) {
        showMenuSheet = false
        track.permalinkUrl?.let {
            navigateToPlaylistId = "yt_radio:${Uri.encode(it)}"
        }
    }

    fun playPlaylist(
        tracks: List<Track>,
        startIndex: Int = 0,
        context: PlaybackContext? = null,
        maintainPlayerState: Boolean = false,
        autoPlay: Boolean = true,
        respectShuffle: Boolean = true,
        startAtPositionMs: Long? = null,
    ) {
        if (!applyingConnectCommand && autoPlay && ConnectManager.selectedDevice.value != null && tracks.isNotEmpty()) {
            val index = startIndex.coerceIn(0, tracks.lastIndex)
            val state = PlaybackSnapshot(SyncLog.deviceId, System.currentTimeMillis(), tracks,
                index, startAtPositionMs ?: pendingSeekPosition ?: 0L, true, false, uiRepeatMode.name)
            ConnectManager.command(ConnectManager.selectedDevice.value!!, "transfer", state = state)
            pendingSeekPosition = null
            return
        }

        val activeTogetherCode = com.alananasss.kittytune.data.together.Together.active.value
        if (!applyingTogether && activeTogetherCode != null && context?.navigationId?.startsWith(TOGETHER_NAV_PREFIX) != true) {
            if (!com.alananasss.kittytune.data.together.Together.isHostOf(activeTogetherCode)) {
                com.alananasss.kittytune.data.together.Together.stopListening()
            }
        }

        SyncPlayback.claimLocal()
        sessionSuperseded = true
        val cleanTracks = BlockManager.filterBlocked(tracks)
        if (cleanTracks.isEmpty()) return
        if (!maintainPlayerState) {
            isPlayerExpanded = false
        }
        SoundCloudTelemetryTracker.onQueueReset()
        archiveQueueIfNeeded(cleanTracks)
        _originalQueue.clear(); _originalQueue.addAll(cleanTracks)
        _queue.clear()
        this.currentContext = context
        MusicManager.updateContext(context)

        val effectiveStartIndex = filteredQueueIndex(tracks, startIndex) { !BlockManager.isBlocked(it) }
            .takeIf { it >= 0 } ?: 0

        val isHistoryContext =
            context?.navigationId == "history" || context?.navigationId?.startsWith("history") == true

        if (shuffleEnabled && respectShuffle) {
            val clickedTrack = cleanTracks[effectiveStartIndex]
            val rest =
                cleanTracks.filterIndexed { index, _ -> index != effectiveStartIndex }.shuffled()
            _queue.add(clickedTrack)
            _queue.addAll(rest)
            playTrackAtIndex(
                0,
                addToHistory = context == null || isHistoryContext,
                autoPlay = autoPlay,
                startAtPositionMs = startAtPositionMs,
            )
        } else {
            _queue.addAll(cleanTracks)
            playTrackAtIndex(
                effectiveStartIndex,
                addToHistory = context == null || isHistoryContext,
                autoPlay = autoPlay,
                startAtPositionMs = startAtPositionMs,
            )
        }

        updateQueueState(); saveStateAsync(saveQueue = true)
        prefetchWaveformsForQueue(effectiveStartIndex)

        val contextHistoryRoute = context?.navigationId?.let(com.alananasss.kittytune.domain.HistoryRoute::unwrap)
        if (context != null && contextHistoryRoute != null && !isHistoryContext &&
            !com.alananasss.kittytune.domain.HistoryRoute.isGeneratedMixId(contextHistoryRoute)
        ) {
            val historyRoute = contextHistoryRoute
            val isStation =
                historyRoute.contains("station") || historyRoute.contains("yt_radio") || historyRoute.contains("spotify_radio")
            val isProfile = historyRoute.contains("profile") || historyRoute.contains("spotify_artist")
            val idLong = when (historyRoute) {
                "likes" -> -1L
                "downloads" -> -2L
                else -> com.alananasss.kittytune.domain.HistoryRoute.numericId(historyRoute) ?: 0L
            }
            val cleanTitle = context.displayText.substringAfter("•").trim()

            val playlistCreator = if (context.artistName != null) User(
                0,
                context.artistName,
                null,
                verified = context.isVerified
            ) else null
            val historyPlaylist = Playlist(
                id = if (idLong != 0L) idLong else kotlin.math.abs(historyRoute.hashCode().toLong()),
                title = cleanTitle,
                artworkUrl = context.imageUrl,
                calculatedArtworkUrl = null,
                trackCount = tracks.size,
                user = playlistCreator,
                tracks = null,
                permalinkUrl = historyRoute,
                urn = historyRoute
            )

            HistoryRepository.addToHistory(historyPlaylist, isStation, isProfile)
        }
    }

    fun playTrackAtPosition(track: Track, position: Long) {
        com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(context)
        pendingSeekPosition = position; playPlaylist(listOf(track), 0); showCommentsSheet = false; isPlayerExpanded =
            true
    }

    fun playTrackInQueue(trackId: Long, startAtPositionMs: Long? = null): Boolean {
        if (!applyingConnectCommand && ConnectManager.selectedDevice.value != null) return false
        val index = _queue.indexOfFirst { it.id == trackId }
        if (index < 0 || BlockManager.isBlocked(_queue[index])) return false
        SyncPlayback.claimLocal()
        sessionSuperseded = true
        com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(context)
        playTrackAtIndex(index, addToHistory = false, autoPlay = true, startAtPositionMs = startAtPositionMs)
        return true
    }

    fun playPlaylistShuffled(tracks: List<Track>, context: PlaybackContext? = null) {
        if (tracks.isEmpty()) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performHeavyHaptic(getApplication<Application>())
        val bitPerfectNow = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()
        val navId = context?.navigationId
        val playlistMixMode = navId?.let {
            runCatching {
                com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(this.context, it)
            }.getOrNull()
        }
        val djSetActive = !bitPerfectNow && tracks.size >= 3 &&
            (playlistMixMode == true || (playlistMixMode != false && playerPrefs.getAutomixEnabled()))
        if (djSetActive) {
            playPlaylistAsDjSet(tracks, context)
            return
        }
        if (!shuffleEnabled) {
            shuffleEnabled = true
        }
        playPlaylist(tracks, startIndex = tracks.indices.random(), context = context)
    }

    fun playPlaylistAsDjSet(
        tracks: List<Track>,
        context: PlaybackContext? = null,
        onOrderBuilt: ((List<Track>) -> Unit)? = null,
    ) {
        val cleanTracks = BlockManager.filterBlocked(tracks)
        if (cleanTracks.isEmpty()) return
        if (cleanTracks.size < 3) {
            shuffleEnabled = false
            playPlaylist(cleanTracks, startIndex = 0, context = context, respectShuffle = false)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.getDatabase(this@PlayerViewModel.context).beatInfoDao()
            var analyzedCount = 0
            val unanalyzed = ArrayList<Track>()
            val items = cleanTracks.map { t ->
                val idStr = t.id.toString()
                val info = runCatching { dao.getBeatInfo(idStr) }.getOrNull()
                if (info != null && info.bpm > 1f) {
                    analyzedCount++
                } else if (unanalyzed.size < 6) {
                    unanalyzed.add(t)
                }
                com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem(
                    id = idStr,
                    bpm = info?.bpm?.takeIf { it > 1f },
                    camelotCode = com.alananasss.kittytune.audio.automix.AutomixManager.camelotCode(
                        info?.keyPitchClass,
                        info?.keyIsMinor,
                    ),
                    energy = info?.energy,
                    styleEmbedding = com.alananasss.kittytune.audio.automix.AutomixManager.cachedStyleEmbeddingOrNull(idStr),
                )
            }
            val ordered = if (analyzedCount >= 2) {
                com.alananasss.kittytune.audio.automix.DjSetSequencer.orderTracks(cleanTracks, items)
            } else {
                null
            }
            for (missing in unanalyzed) {
                com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(
                    missing,
                    com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.LOOKAHEAD,
                )
            }
            withContext(Dispatchers.Main) {
                if (ordered != null) {
                    shuffleEnabled = false
                    onOrderBuilt?.invoke(ordered)
                    playPlaylist(ordered, startIndex = 0, context = context, respectShuffle = false)
                    emitUiEvent(getString(R.string.automix_dj_set_ready, ordered.size))
                } else {
                    if (!shuffleEnabled) shuffleEnabled = true
                    playPlaylist(cleanTracks, startIndex = cleanTracks.indices.random(), context = context)
                    emitUiEvent(getString(R.string.automix_dj_set_analyzing))
                }
            }
        }
    }

    fun reorderUpcomingAsDjSet() {
        val snapshot = _queue.toList()
        val curIdx = currentQueueIndex
        if (curIdx !in snapshot.indices || curIdx + 2 >= snapshot.size) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performMediumHaptic(context)
        val played = snapshot.subList(0, curIdx)
        val tail = snapshot.subList(curIdx, snapshot.size)
        val currentId = snapshot[curIdx].id
        viewModelScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.getDatabase(this@PlayerViewModel.context).beatInfoDao()
            val meta = tail.map { t ->
                val idStr = t.id.toString()
                val info = runCatching { dao.getBeatInfo(idStr) }.getOrNull()
                com.alananasss.kittytune.audio.automix.HarmonicSetOptimizer.TrackMeta(
                    id = idStr,
                    bpm = info?.bpm?.takeIf { it > 1f },
                    keyPitchClass = info?.keyPitchClass,
                    keyIsMinor = info?.keyIsMinor,
                    energy = info?.energy,
                    styleEmbedding = com.alananasss.kittytune.audio.automix.AutomixManager.cachedStyleEmbeddingOrNull(idStr),
                )
            }
            val result = com.alananasss.kittytune.audio.automix.HarmonicSetOptimizer.optimize(
                tracks = tail,
                meta = meta,
                lockFirst = true,
                allowHarmonicPitchShift = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isHarmonicPitchShiftEnabled(),
                allowTempoRamp = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isTempoRampEnabled(),
            )
            val orderedTail = result.tracks
            withContext(Dispatchers.Main) {
                if (currentQueueIndex == curIdx && _queue.getOrNull(curIdx)?.id == currentId) {
                    shuffleEnabled = false
                    _queue.clear()
                    _queue.addAll(played)
                    _queue.addAll(orderedTail)
                    com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                    updateQueueState()
                    refreshPreloadedNext()
                    saveStateAsync(saveQueue = true)
                    val msg = if (result.totalPairs > 0 && result.analyzedCount >= 2) {
                        "DJ-сет: ${result.beatmatchedPairs}/${result.totalPairs} в бит · ${result.harmonicPairs} в гармонию"
                    } else {
                        getString(R.string.automix_dj_set_ready, orderedTail.size)
                    }
                    emitUiEvent(msg)
                }
            }
        }
    }

    private fun areTrackListsEquivalent(list1: List<Track>, list2: List<Track>): Boolean {
        if (list1.size != list2.size) return false
        for (i in list1.indices) {
            if (list1[i].id != list2[i].id) return false
        }
        return true
    }

    private fun archiveQueueIfNeeded(incomingTracks: List<Track>) {
        if (!playerPrefs.getQueueAutoArchiveEnabled()) return
        val currentTracks = if (_queue.isNotEmpty()) _queue.toList() else _originalQueue.toList()
        if (currentTracks.isNotEmpty() && !areTrackListsEquivalent(currentTracks, incomingTracks)) {
            if (currentTracks.size >= 2 || currentContext != null) {
                com.alananasss.kittytune.data.QueueHistoryRepository.saveQueue(
                    queue = currentTracks,
                    currentIndex = currentQueueIndex,
                    currentPositionMs = currentPosition,
                    context = currentContext
                ) { savedId ->
                    triggerQueueArchivedUndoBar(savedId)
                }
            }
        }
    }

    fun restoreQueueFromHistory(historyId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val entry = com.alananasss.kittytune.data.QueueHistoryRepository.getQueueById(historyId) ?: return@launch
            val tracks = com.alananasss.kittytune.data.QueueHistoryRepository.deserializeTracks(entry.tracksJson)
            val cleanTracks = BlockManager.filterBlocked(tracks)
            if (cleanTracks.isEmpty()) return@launch
            val context = com.alananasss.kittytune.data.QueueHistoryRepository.deserializeContext(entry.contextJson)
            val (targetIndex, targetPosition) = historyPlaybackTarget(tracks, entry.currentIndex, entry.currentPositionMs) {
                !BlockManager.isBlocked(it)
            } ?: return@launch

            withContext(Dispatchers.Main) {
                val currentTracks = if (_queue.isNotEmpty()) _queue.toList() else _originalQueue.toList()
                if (currentTracks.isNotEmpty() && !areTrackListsEquivalent(currentTracks, cleanTracks)) {
                    if (currentTracks.size >= 2 || currentContext != null) {
                        com.alananasss.kittytune.data.QueueHistoryRepository.saveQueue(
                            queue = currentTracks,
                            currentIndex = currentQueueIndex,
                            currentPositionMs = currentPosition,
                            context = currentContext
                        )
                    }
                }

                SoundCloudTelemetryTracker.onQueueReset()
                _originalQueue.clear()
                _originalQueue.addAll(cleanTracks)
                _queue.clear()
                _queue.addAll(cleanTracks)
                currentContext = context
                MusicManager.updateContext(context)

                playTrackAtIndex(targetIndex, addToHistory = false, autoPlay = true, startAtPositionMs = targetPosition)
                updateQueueState()
                saveStateAsync(saveQueue = true)
                showQueueHistorySheet = false
            }
        }
    }

    fun saveCurrentQueueToHistory(customTitle: String? = null) {
        val tracks = if (_queue.isNotEmpty()) _queue.toList() else _originalQueue.toList()
        if (tracks.isEmpty()) return
        com.alananasss.kittytune.data.QueueHistoryRepository.saveQueue(
            queue = tracks,
            currentIndex = currentQueueIndex,
            currentPositionMs = currentPosition,
            context = currentContext,
            customTitle = customTitle
        )
    }

    fun skipToQueueItem(index: Int, autoPlay: Boolean = true) {
        if (routeRemote("queue", index.toLong())) return
        SyncPlayback.claimLocal()
        sessionSuperseded = true
        pendingSeekPosition = null
        if (isQueuePreserveUpcomingEnabled && index > currentQueueIndex && currentQueueIndex >= 0 && index < _queue.size) {
            val targetIndex = currentQueueIndex + 1
            moveQueueItem(index, targetIndex)
            playTrackAtIndex(
                targetIndex,
                addToHistory = false,
                autoPlay = autoPlay
            )
        } else {
            playTrackAtIndex(
                index,
                addToHistory = false,
                autoPlay = autoPlay
            )
        }
        AchievementManager.trackSkipped()
        AchievementManager.increment("skipper_100")
        AchievementManager.increment("skipper_1000")
    }

    private fun playTrackAtIndex(
        index: Int,
        addToHistory: Boolean = true,
        isCrossfade: Boolean = false,
        autoPlay: Boolean = true,
        startAtPositionMs: Long? = null,
    ) {
        if (index < 0 || index >= _queue.size) {
            MusicManager.cancelCrossfade()
            currentContext = null
            return
        }
        radioOwner.invalidate()
        playbackFailed = false
        val candidate = _queue[index]
        if (BlockManager.isBlocked(candidate)) {
            _queue.removeAt(index)
            _originalQueue.removeAll { it.id == candidate.id }
            updateQueueState()
            playTrackAtIndex(index, addToHistory, isCrossfade, autoPlay)
            return
        }
        if (startAtPositionMs != null) pendingSeekPosition = null
        currentQueueIndex = index
        val trackToPlay = _queue[index]
        playbackRecoveryBudget.reset()
        skippedFailuresInARow = 0
        playbackFailureJob?.cancel()
        playbackFailureJob = null

        playWhenReady = autoPlay
        progressJob?.cancel()
        playJob?.cancel()
        playJob = null
        trackInitJob?.cancel()
        trackInitJob = null
        queueChunkingJob?.cancel()
        queueChunkingJob = null
        preloadJob?.cancel()
        preloadJob = null
        isLoading = true
        duration = trackToPlay.actualDurationMs
        currentPosition = startAtPositionMs ?: 0L

        MusicManager.pendingSeekPositionMs = null
        MusicManager.playWhenReadyRequested = autoPlay
        MusicManager.currentTrack = trackToPlay
        currentTrack = trackToPlay
        currentStreamSource = trackToPlay.source
        MusicManager.isLoadingTrack = true

        if (!isCrossfade) {
            MusicManager.cancelCrossfade()
            cancelTrackTransition()
            try {
                MusicManager.player.pause()
                MusicManager.player.stop()
                val title = trackToPlay.title ?: getString(R.string.untitled_track)
                val artist = trackToPlay.displayArtist.ifBlank { getString(R.string.unknown_artist) }
                val albumTitle = trackToPlay.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                    ?: trackToPlay.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
                val tempMetadata = MediaMetadata.Builder()
                    .setTitle(title)
                    .setDisplayTitle(title)
                    .setArtist(artist)
                    .setSubtitle(artist)
                    .apply { if (albumTitle != null) setAlbumTitle(albumTitle) }
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setArtworkUri(trackToPlay.fullResArtwork.toUri())
                    .setDurationMs(trackToPlay.actualDurationMs)
                    .build()
                val placeholderItem = MediaItem.Builder()
                    .setMediaId(trackToPlay.id.toString())
                    .setUri("soundtune://track/${trackToPlay.id}".toUri())
                    .setMediaMetadata(tempMetadata)
                    .build()
                MusicManager.player.setMediaItem(placeholderItem)
            } catch (_: Exception) {}
        }
        beginListenSession(trackToPlay)
        loadTrimFor(trackToPlay.id)
        hasPushedRecentlyPlayed = false

        currentTrack = trackToPlay; MusicManager.currentTrack = trackToPlay
        currentStreamSource = trackToPlay.source
        cachePlayerArtwork(trackToPlay)
        djFlowController.onTrackChanged(trackToPlay)
        feedHapticBeatGrid(trackToPlay)
        djFlowController.onQueueUpdated(_queue.toList(), currentQueueIndex)
        val intent = Intent(context, PlaybackService::class.java).apply { action = PlaybackService.ACTION_FORCE_UPDATE }
        startServiceSafe(context, intent)

        trackInitJob = viewModelScope.launch {
            var finalTrack = trackToPlay

            val (isDownloaded, localArtworkUri) = withContext(Dispatchers.IO) {
                val saved = findLocalTrack(trackToPlay)
                (saved?.localAudioPath?.isNotEmpty() == true) to saved?.savedArtworkUri()
            }
            val isLocalOrDownloaded = finalTrack.source == "local" || isDownloaded

            val needsHydration = trackToPlay.user == null ||
                trackToPlay.user?.id == 0L ||
                trackToPlay.media == null ||
                trackToPlay.playbackCount == 0 ||
                trackToPlay.title.isNullOrBlank() ||
                ((trackToPlay.isGoPlus || trackToPlay.isSnipped) && trackToPlay.fullDuration == null) ||
                (trackToPlay.durationMs != null && trackToPlay.durationMs in 1..45000L && trackToPlay.fullDuration == null)

            if (!isLocalOrDownloaded && finalTrack.isSoundCloudCatalogTrack && trackToPlay.isSoundCloudCatalogTrack && needsHydration) {
                try {
                    val fetched = api.fetchTrackByIdMobile(trackToPlay.id, trackToPlay.secretToken)
                    if (fetched != null) {
                        finalTrack = fetched
                        if (_queue.getOrNull(index)?.playbackKey() == trackToPlay.playbackKey()) {
                            _queue[index] = finalTrack
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            } else if ((finalTrack.source == "spotify" || finalTrack.user?.urn?.startsWith("spotify") == true) && finalTrack.user != null) {
                val firstArtist = finalTrack.artists?.firstOrNull()
                if (firstArtist != null && firstArtist.id.isNotBlank()) {
                    val updatedUser = finalTrack.user!!.copy(
                        verified = firstArtist.verified || finalTrack.user!!.verified,
                        avatarUrl = firstArtist.avatarUrl ?: finalTrack.user!!.avatarUrl,
                        urn = "spotify:artist:${firstArtist.id}",
                        permalink = firstArtist.id
                    )
                    finalTrack = finalTrack.copy(user = updatedUser)
                    if (index in _queue.indices && _queue[index].id == trackToPlay.id) {
                        _queue[index] = finalTrack
                    }
                }
            }

            if (!isActive || currentQueueIndex != index ||
                currentTrack?.playbackKey() != trackToPlay.playbackKey()
            ) return@launch

            if (finalTrack.localArtworkUri != localArtworkUri) {
                finalTrack = finalTrack.copy(localArtworkUri = localArtworkUri)
                updateQueueArtwork(index, finalTrack)
            }
            currentTrack = finalTrack
            MusicManager.currentTrack = finalTrack
            if (finalTrack.actualDurationMs > 0L && (duration <= 45000L || duration != finalTrack.actualDurationMs)) {
                duration = finalTrack.actualDurationMs
            }
            withContext(Dispatchers.IO) {
                try {
                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao()
                    val existing = db.getTrack(finalTrack.id)
                    if (existing != null) {
                        com.alananasss.kittytune.data.DownloadManager.updateStubTrackIfNeeded(db, existing, finalTrack)
                    }
                } catch (_: Exception) {}
            }
            if (finalTrack.fullResArtwork != trackToPlay.fullResArtwork) {
                cachePlayerArtwork(finalTrack)
            }
            isLiked = LikeRepository.isTrackLiked(finalTrack.id)
            loadLyrics(finalTrack)
            AchievementManager.checkTrackNameSecret(finalTrack.title ?: "")
            saveStateAsync(saveQueue = false)

            val automixPlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
            val djState = djFlowController.flowState.value
            val startPos = if (isTrailerActive) {
                val total = finalTrack.actualDurationMs.takeIf { it > 0L } ?: finalTrack.durationMs ?: 0L
                if (total > 0L) ClipWindow.forTrailer(total, TRAILER_SNIPPET_MS, TRAILER_START).startMs else 0L
            } else if (isCrossfade) {
                if (djCustomStartPositionMs != null) {
                    val custom = djCustomStartPositionMs!!
                    djCustomStartPositionMs = null
                    custom
                } else if (djState.isActive && djState.incomingDropPointMs != null && djState.incomingDropPointMs > 0L) {
                    djState.incomingDropPointMs
                } else if (automixPlan != null) {
                    automixPlan.incomingStartMs
                } else 0L
            } else startAtPositionMs ?: 0L

            SoundCloudTelemetryTracker.onTrackStarted(
                track = finalTrack,
                context = currentContext,
                isManual = true,
                startPositionMs = startPos,
                positionInContext = if (shuffleEnabled) null else index,
                isPreview = isTrailerActive
            )

            playRobustly(index, autoPlay = autoPlay, startPosition = startPos, isCrossfade = isCrossfade, trackOverride = finalTrack)

            prefetchWaveformsForQueue(index)

            com.alananasss.kittytune.data.together.Together.onHostPlaybackChanged()

            if (addToHistory && currentContext?.navigationId?.startsWith("station:") != true && currentContext?.navigationId?.startsWith(
                    "yt_radio:"
                ) != true && !playerPrefs.getPauseListenHistory()
            ) {
                HistoryRepository.addToHistory(finalTrack)
            }
        }
    }

    private fun feedHapticBeatGrid(track: Track?) {
        val haptics = com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context)
        if (track == null) {
            haptics.clearTrackBeatGrid()
            return
        }
        haptics.clearTrackBeatGrid()
        haptics.onPositionDiscontinuity(0L)
        viewModelScope.launch(Dispatchers.IO) {
            val info = try {
                AppDatabase.getDatabase(context).beatInfoDao().getBeatInfo(track.id.toString())
            } catch (_: Exception) {
                null
            } ?: return@launch
            if (info.bpm <= 1f) return@launch

            val trust = info.gridTrust
            withContext(Dispatchers.Main) {
                haptics.onTrackBeatGrid(
                    bpm = info.bpm,
                    anchorMs = info.trustedAnchorMs,
                    beatsPerBar = if (trust == com.alananasss.kittytune.data.local.GridTrust.BEAT) 0 else 4,
                )
            }
        }
    }

    private val trackBpmCache = java.util.concurrent.ConcurrentHashMap<Long, Pair<Float, Long>>()

    private fun outgoingBpmFor(track: Track): Float {
        val now = System.currentTimeMillis()
        val hit = trackBpmCache[track.id]
        if (hit == null || now - hit.second > 60_000L) {
            viewModelScope.launch(Dispatchers.IO) {
                val bpm = runCatching {
                    AppDatabase.getDatabase(context).beatInfoDao().getBeatInfo(track.id.toString())?.bpm
                }.getOrNull()
                if (bpm != null && bpm > 1f) trackBpmCache[track.id] = bpm to System.currentTimeMillis()
            }
        }
        if (hit != null) return hit.first
        val livePlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
        if (livePlan != null && livePlan.currentId == track.id.toString()) {
            val planBpm = com.alananasss.kittytune.audio.automix.AutomixManager.automixDebugInfo.value?.outBpm
            if (planBpm != null && planBpm > 1f) return planBpm
        }
        return 0f
    }

    private fun pairTransitionOverrideMs(current: Track?, next: Track?): Long? {
        if (current == null || next == null || next.id == current.id) return null
        val navId = currentContext?.navigationId ?: return null
        if (runCatching {
                com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(context, navId)
            }.getOrNull() == false
        ) return null
        val plan = runCatching {
            com.alananasss.kittytune.audio.automix.TransitionStore.loadAny(context, navId, current.id, next.id)
        }.getOrNull() ?: return null
        if (plan.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE) return 0L
        if (plan.isAuto) return null
        val bpm = outgoingBpmFor(current)
        if (bpm <= 0f) return null
        return (plan.bars.beats * (60_000f / bpm)).toLong().coerceIn(2_000L, 30_000L)
    }

    private fun stagePairTransitionStyle(current: Track?, next: Track?) {
        if (current == null || next == null || next.id == current.id) return
        val navId = currentContext?.navigationId ?: return
        if (runCatching {
                com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(context, navId)
            }.getOrNull() == false
        ) return
        val plan = runCatching {
            com.alananasss.kittytune.audio.automix.TransitionStore.loadAny(context, navId, current.id, next.id)
        }.getOrNull() ?: return
        MusicManager.pendingTransitionDurationMs = null
        if (plan.isAuto) {
            MusicManager.pendingTransitionStyle = null
            MusicManager.pendingTransitionPair = current.id to next.id
            MusicManager.pendingPairPlan = plan
            val bpm = outgoingBpmFor(current)
            if (bpm > 0f) {
                MusicManager.pendingTransitionDurationMs =
                    (plan.bars.beats * (60_000f / bpm)).toLong().coerceIn(2_000L, 30_000L)
            }
            return
        }
        MusicManager.pendingTransitionStyle = plan.toEngineStyle()
        MusicManager.pendingTransitionPair = current.id to next.id
        MusicManager.pendingPairPlan = plan
        val bpm = outgoingBpmFor(current)
        if (bpm > 0f) {
            MusicManager.pendingTransitionDurationMs =
                (plan.bars.beats * (60_000f / bpm)).toLong().coerceIn(2_000L, 30_000L)
        }
        if (plan.preset == com.alananasss.kittytune.audio.automix.TransitionPreset.NONE) {
            MusicManager.pendingTransitionDurationMs = 0L
        }
    }

    fun handleCrossfadeWatchdogRecovery() {
        if (trackInitJob?.isActive == true || playJob?.isActive == true) {
            android.util.Log.d("PlayerViewModel", "Watchdog recovery deferred: next track is already loading")
            return
        }
        requestSkipNext()
    }

    fun requestSkipNext() {
        if (routeRemote("next")) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(context)
        val now = android.os.SystemClock.elapsedRealtime()
        val bitPerfectNow = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()
        val dj = djFlowController.flowState.value
        val mixPending = isMixPendingOrPlaying()
        val action = SkipDecision.decide(
            sinceLastPressMs = now - lastSkipRequestAt,
            djActive = dj.isActive && player.isPlaying && !bitPerfectNow,
            hasNextMatch = dj.nextTrackMatch != null,
            transitionRunning = mixPending,
        )
        if (action == SkipAction.IGNORE) return
        lastSkipRequestAt = now

        when (action) {
            SkipAction.BLEND -> {
                android.util.Log.d("PlayerViewModel", "Skip -> DJ blend")
                djFlowController.triggerTransition()
            }
            SkipAction.HARD_SKIP -> {
                android.util.Log.d("PlayerViewModel", "Skip -> hard cut")
                if (!mixPending && !bitPerfectNow) stagePairTransitionStyle(currentTrack, _queue.getOrNull(currentQueueIndex + 1))
                playNext(manual = true, isCrossfade = playerPrefs.getTransitionEnabled() && !mixPending && !bitPerfectNow)
            }
            SkipAction.IGNORE -> {}
        }
    }

    private fun isMixPendingOrPlaying() = MusicManager.isCrossfadingOut || mixBeatsLeft.value != null ||
        djFlowController.flowState.value.transitionPhase != TransitionPhase.IDLE

    private fun cancelTrackTransition() {
        djCustomStartPositionMs = null
        djCustomCrossfadeDurationMs = null
        djCustomTempoRatio = null
        djCustomPhaseOffsetMs = null
        djFlowController.cancelTransition(clearPlanning = true)
    }

    fun playNext(
        manual: Boolean = true,
        isCrossfade: Boolean = playerPrefs.getTransitionEnabled(),
        ignoreRepeatOne: Boolean = false
    ) {
        if (!manual && lyricsEditorHold) {
            MusicManager.player.pause()
            return
        }
        if (manual && routeRemote("next")) return
        if (radioOwner.busy) return
        if (manual) {
            SyncPlayback.claimLocal()
            sessionSuperseded = true
        }
        SoundCloudTelemetryTracker.setNextTrigger(manual)
        val interruptedMix = manual && isMixPendingOrPlaying()
        val blend = isCrossfade && !interruptedMix
        if (manual && !applyingTogether && com.alananasss.kittytune.data.together.Together.active.value != null) {
            com.alananasss.kittytune.data.together.Together.control(
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_NEXT, currentPosition
            )
        }

        if (manual && player.currentPosition > 2000) {
            incrementPlayCount()
        }
        if (manual) flushListenSession("SKIP_NEXT")

        if (!manual && !ignoreRepeatOne && repeatMode == RepeatMode.ONE) {
            AchievementManager.increment("obsessed_50")
            AchievementManager.increment("obsessed_200")
            flushListenSession("REPEAT_ONE_LOOP")
            playTrackAtIndex(
                currentQueueIndex,
                addToHistory = false,
                isCrossfade = isCrossfade,
                autoPlay = true
            )
            return
        }

        pendingSeekPosition = null

        val nextIndex = currentQueueIndex + 1

        if (!manual && nextIndex >= _queue.size - WAVE_LOW_WATER && currentContext?.navigationId == MY_WAVE_NAV_ID) {
            viewModelScope.launch { refillWaveIfLow() }
        }

        if (manual) {
            AchievementManager.trackSkipped()
            AchievementManager.increment("skipper_100")
            AchievementManager.increment("skipper_1000")
        }

        if (nextIndex < _queue.size) {
            playTrackAtIndex(nextIndex, addToHistory = false, isCrossfade = blend, autoPlay = true)
        } else {
            if (repeatMode == RepeatMode.ALL) {
                playTrackAtIndex(0, addToHistory = false, isCrossfade = blend, autoPlay = true)
            } else {
                if (interruptedMix) cancelTrackTransition()
                val radioKind = RadioEligibility.radioKind(currentTrack)
                if (RadioEligibility.mayAutoplay(playerPrefs.getAutoplayEnabled(), radioKind)) {
                    queueAutoplayRadio(radioKind) {
                        val newNextIndex = currentQueueIndex + 1
                        if (newNextIndex < _queue.size) {
                            playTrackAtIndex(
                                newNextIndex,
                                addToHistory = false,
                                isCrossfade = blend,
                                autoPlay = true
                            )
                        } else {
                            MusicManager.cancelCrossfade()
                            MusicManager.player.pause()
                            MusicManager.player.seekTo(0)
                            saveStateAsync()
                        }
                    }
                } else {
                    MusicManager.cancelCrossfade()
                    MusicManager.player.pause()
                    MusicManager.player.seekTo(0)
                }
            }
        }
    }

    private fun queueAutoplayRadio(kind: RadioEligibility.Kind, then: () -> Unit = {}) {
        val ticket = radioOwner.begin()
        val seedId = currentTrack?.id
        val stillCurrent = { radioOwner.owns(ticket) && currentTrack?.id == seedId }
        viewModelScope.launch {
            try {
                if (!stillCurrent()) return@launch
                when (kind) {
                    RadioEligibility.Kind.SPOTIFY -> fetchAndQueueSpotifyRadio(stillCurrent)
                    RadioEligibility.Kind.TIDAL -> fetchAndQueueTidalRadio(stillCurrent)
                    RadioEligibility.Kind.DEEZER -> fetchAndQueueDeezerRadio(stillCurrent)
                    RadioEligibility.Kind.QOBUZ -> fetchAndQueueQobuzRadio(stillCurrent)
                    RadioEligibility.Kind.YOUTUBE -> fetchAndPlayYoutubeRadio(stillCurrent)
                    RadioEligibility.Kind.SOUND_CLOUD -> {
                        if (currentTrack?.source == "soundcloud" && playerPrefs.getYouTubeFallbackEnabled()) {
                            fetchAndPlayYoutubeRadio(stillCurrent)
                        } else {
                            fetchAndQueueRadio(stillCurrent)
                        }
                    }
                    RadioEligibility.Kind.NONE -> Unit
                }
                if (stillCurrent()) then()
            } finally {
                radioOwner.finish(ticket)
            }
        }
    }

    private suspend fun fetchAndPlayYoutubeRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        try {
            val videoId = lastTrack.permalinkUrl?.substringAfter("v=")?.substringBefore("&") ?: return
            val radioUrl = "https://www.youtube.com/watch?v=$videoId&list=RD$videoId"

            withContext(Dispatchers.Main) {
                if (!stillCurrent()) return@withContext
                val ctx = PlaybackContext(
                    displayText = "YouTube Mix • ${lastTrack.title}",
                    navigationId = "yt_radio:${Uri.encode(lastTrack.permalinkUrl)}",
                    imageUrl = lastTrack.fullResArtwork,
                    artistName = lastTrack.displayArtist.ifBlank { lastTrack.user?.username.orEmpty() },
                    isVerified = false
                )
                currentContext = ctx
                MusicManager.updateContext(ctx)
                saveStateAsync(saveQueue = false)
            }

            val youtubeService = ServiceList.YouTube
            val extractor = youtubeService.getPlaylistExtractor(radioUrl)

            withContext(Dispatchers.IO) {
                extractor.fetchPage()
            }

            val streamItems = extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            val radioTracks = streamItems.map {
                Track(
                    id = abs(it.url.hashCode().toLong()),
                    title = it.name,
                    user = User(
                        id = it.uploaderUrl?.hashCode()?.toLong() ?: 0L,
                        username = it.uploaderName,
                        avatarUrl = it.uploaderAvatars.firstOrNull()?.url
                    ),
                    artworkUrl = it.thumbnails.firstOrNull()?.url,
                    durationMs = it.duration * 1000,
                    permalinkUrl = it.url,
                    source = if (lastTrack.source == "youtube_music") "youtube_music" else "youtube"
                )
            }

            if (!stillCurrent()) return
            if (radioTracks.isNotEmpty()) {
                val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
                val newTracks = radioTracks.filter { track -> track.id !in queuedIds && !BlockManager.isBlocked(track) }
                val existingSignatures = _queue.map { "${normalizeStationTitle(it.title)}|${it.displayArtist.lowercase().trim()}" }.toMutableSet()
                val dedupedTracks = newTracks.filter { track ->
                    val norm = normalizeStationTitle(track.title)
                    if (norm.isBlank()) true
                    else existingSignatures.add("$norm|${track.displayArtist.lowercase().trim()}")
                }

                _queue.addAll(dedupedTracks)
                _originalQueue.addAll(dedupedTracks)
                updateQueueState()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun fetchAndQueueRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        if (!RadioEligibility.canStartRadio(lastTrack)) return
        try {
            val station = com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                .fetchPlaylistResult(api, com.alananasss.kittytune.data.network.trackStationUrn(lastTrack.id))
                .playlist
            if (!stillCurrent()) return
            val partialTracks = station.tracks
            if (!partialTracks.isNullOrEmpty()) {
                val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
                val newTracks = partialTracks.filter { it.id !in queuedIds }
                if (newTracks.isNotEmpty()) {
                    val missingIds = newTracks.filter { it.title.isNullOrBlank() || it.user == null }.map { it.id }
                    val hydratedMap = com.alananasss.kittytune.data.fetchTrackBatches<Track>(
                        missingIds, { it.id }
                    ) { api.fetchTracksByIdStringMobile(it) }
                    if (!stillCurrent()) return
                    val currentIds = _queue.mapTo(hashSetOf()) { it.id }
                    val orderedFullTracks = newTracks.mapNotNull { hydratedMap[it.id] ?: it.takeIf { t -> !t.title.isNullOrBlank() } }
                        .filter { it.id !in currentIds && !BlockManager.isBlocked(it) }
                    val existingSignatures = _queue.map { "${normalizeStationTitle(it.title)}|${it.displayArtist.lowercase().trim()}" }.toMutableSet()
                    val dedupedTracks = orderedFullTracks.filter { track ->
                        val norm = normalizeStationTitle(track.title)
                        if (norm.isBlank()) true
                        else existingSignatures.add("$norm|${track.displayArtist.lowercase().trim()}")
                    }
                    _queue.addAll(dedupedTracks); _originalQueue.addAll(dedupedTracks); updateQueueState()
                }
                if (currentContext == null) {
                    val ctx = PlaybackContext(
                        getString(R.string.context_station, lastTrack.title ?: ""),
                        "station:${lastTrack.id}",
                        lastTrack.fullResArtwork
                    )
                    currentContext = ctx
                    MusicManager.updateContext(ctx)
                }
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun fetchAndQueueSpotifyRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        try {
            val rawId = lastTrack.permalink?.takeIf { it.isNotBlank() && !it.contains("/") }
                ?: lastTrack.permalinkUrl?.let { com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(it) }
                ?: lastTrack.user?.urn?.let { com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(it) }
                ?: return

            val spotifyId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(rawId)
            if (spotifyId.isBlank()) return

            val radioPlaylist =
                com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadio(spotifyId, isArtist = false)
            val rawTracks =
                radioPlaylist?.tracks ?: com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadioTracks(
                    spotifyId
                )

            if (!stillCurrent()) return
            val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
            val tracksToAdd =
                rawTracks.drop(1).map { it.toTrack() }.filter { track -> track.id !in queuedIds && !BlockManager.isBlocked(track) }

            if (tracksToAdd.isNotEmpty()) {
                val existingSignatures = _queue.map { "${normalizeStationTitle(it.title)}|${it.displayArtist.lowercase().trim()}" }.toMutableSet()
                val dedupedTracks = tracksToAdd.filter { track ->
                    val norm = normalizeStationTitle(track.title)
                    if (norm.isBlank()) true
                    else existingSignatures.add("$norm|${track.displayArtist.lowercase().trim()}")
                }
                _queue.addAll(dedupedTracks)
                _originalQueue.addAll(dedupedTracks)
                updateQueueState()
            }
            if (currentContext == null) {
                val ctx = PlaybackContext(
                    displayText = getString(R.string.context_station, lastTrack.title ?: ""),
                    navigationId = "spotify_radio:$spotifyId",
                    imageUrl = lastTrack.fullResArtwork,
                    artistName = lastTrack.displayArtist.ifBlank { lastTrack.user?.username.orEmpty() },
                    isVerified = lastTrack.user?.verified == true
                )
                currentContext = ctx
                MusicManager.updateContext(ctx)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun fetchAndQueueTidalRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        val tidalId = com.alananasss.kittytune.data.tidal.TidalSearchRepository.extractTrackId(lastTrack) ?: return
        try {
            val radioTracks = com.alananasss.kittytune.data.tidal.TidalSearchRepository
                .getRadio(getApplication(), tidalId)

            if (!stillCurrent()) return
            val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
            val tracksToAdd = radioTracks
                .filter { it.id != lastTrack.id }
                .distinctBy { it.id }
                .filter { track -> track.id !in queuedIds }
                .filter { !BlockManager.isBlocked(it) }

            if (tracksToAdd.isNotEmpty()) {
                val existingSignatures = _queue.map { "${normalizeStationTitle(it.title)}|${it.displayArtist.lowercase().trim()}" }.toMutableSet()
                val dedupedTracks = tracksToAdd.filter { track ->
                    val norm = normalizeStationTitle(track.title)
                    if (norm.isBlank()) true
                    else existingSignatures.add("$norm|${track.displayArtist.lowercase().trim()}")
                }
                _queue.addAll(dedupedTracks)
                _originalQueue.addAll(dedupedTracks)
                updateQueueState()
            }
            if (currentContext == null) {
                val ctx = PlaybackContext(
                    displayText = getString(R.string.context_station, lastTrack.title ?: ""),
                    navigationId = "tidal_radio:$tidalId",
                    imageUrl = lastTrack.fullResArtwork,
                    artistName = lastTrack.displayArtist.ifBlank { lastTrack.user?.username.orEmpty() },
                    isVerified = lastTrack.user?.verified == true
                )
                currentContext = ctx
                MusicManager.updateContext(ctx)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun fetchAndQueueDeezerRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        val artistId = deezerArtistId(lastTrack) ?: return
        try {
            val radioTracks = com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getRadio(artistId)

            if (!stillCurrent()) return
            val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
            val tracksToAdd = radioTracks
                .filter { it.id != lastTrack.id }
                .distinctBy { it.id }
                .filter { track -> track.id !in queuedIds }
                .filter { !BlockManager.isBlocked(it) }

            if (tracksToAdd.isNotEmpty()) {
                _queue.addAll(tracksToAdd)
                _originalQueue.addAll(tracksToAdd)
                updateQueueState()
            }
            if (currentContext == null) {
                val ctx = PlaybackContext(
                    displayText = getString(R.string.context_station, lastTrack.title ?: ""),
                    navigationId = "deezer_radio:$artistId",
                    imageUrl = lastTrack.fullResArtwork,
                    artistName = lastTrack.displayArtist.ifBlank { lastTrack.user?.username.orEmpty() },
                    isVerified = lastTrack.user?.verified == true
                )
                currentContext = ctx
                MusicManager.updateContext(ctx)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun fetchAndQueueQobuzRadio(stillCurrent: () -> Boolean) {
        val lastTrack = currentTrack ?: return
        val trackId = qobuzTrackId(lastTrack) ?: return
        try {
            val radioTracks = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getRadio(trackId)

            if (!stillCurrent()) return
            val queuedIds = _queue.mapTo(hashSetOf()) { it.id }
            val tracksToAdd = radioTracks
                .filter { it.id != lastTrack.id }
                .distinctBy { it.id }
                .filter { track -> track.id !in queuedIds }
                .filter { !BlockManager.isBlocked(it) }

            if (tracksToAdd.isNotEmpty()) {
                _queue.addAll(tracksToAdd)
                _originalQueue.addAll(tracksToAdd)
                updateQueueState()
            }
            if (currentContext == null) {
                val ctx = PlaybackContext(
                    displayText = getString(R.string.context_station, lastTrack.title ?: ""),
                    navigationId = "qobuz_radio:$trackId",
                    imageUrl = lastTrack.fullResArtwork,
                    artistName = lastTrack.displayArtist.ifBlank { lastTrack.user?.username.orEmpty() },
                    isVerified = lastTrack.user?.verified == true
                )
                currentContext = ctx
                MusicManager.updateContext(ctx)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun playPrevious(
        manual: Boolean = true,
        isCrossfade: Boolean = playerPrefs.getTransitionEnabled()
    ) {
        if (manual) {
            com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(context)
            flushListenSession("SKIP_PREVIOUS")
        }

        pendingSeekPosition = null
        val blend = isCrossfade && !(manual && isMixPendingOrPlaying())
        val prevIndex = currentQueueIndex - 1
        if (prevIndex >= 0) {
            playTrackAtIndex(prevIndex, addToHistory = false, isCrossfade = blend, autoPlay = true)
        } else {
            playTrackAtIndex(0, addToHistory = false, isCrossfade = blend, autoPlay = true)
        }
    }

    fun smartPrevious() {
        if (routeRemote("previous")) return
        SyncPlayback.claimLocal()
        sessionSuperseded = true
        if (!applyingTogether && com.alananasss.kittytune.data.together.Together.active.value != null) {
            com.alananasss.kittytune.data.together.Together.control(
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PREVIOUS, currentPosition
            )
        }
        val pos = maxOf(player.currentPosition, currentPosition)
        if (pos > 2000) {
            incrementPlayCount()
        }

        val prev = currentQueueIndex - 1
        if (prev < 0) {
            cancelTrackTransition()
            flushListenSession("MANUAL_REPLAY")
            beginListenSession(currentTrack)
            seekTo(0L)
            playWhenReady = true
            player.play()
        } else {
            val crossfadeEnabled = playerPrefs.getTransitionEnabled()
            playPrevious(manual = true, isCrossfade = crossfadeEnabled)
        }
    }

    fun onAutomixEnabledChanged(enabled: Boolean) {
        MusicManager.pendingTransitionStyle = null
        MusicManager.pendingTransitionDurationMs = null
        MusicManager.pendingTransitionPair = null
        MusicManager.pendingPairPlan = null
        if (enabled && shuffleEnabled) {
            shuffleEnabled = false
            revertShuffle()
            updateQueueState()
            refreshPreloadedNext()
            saveStateAsync(saveQueue = true)
        } else {
            refreshPreloadedNext()
        }
        com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
    }

    fun toggleShuffle() {
        if (routeRemote("shuffle", if (uiShuffleEnabled) 0 else 1)) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performMediumHaptic(context)
        shuffleEnabled =
            !shuffleEnabled; if (shuffleEnabled) applyShuffle() else revertShuffle(); updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
    }

    private fun applyShuffle(startIndex: Int = currentQueueIndex, sourceList: List<Track> = _queue.toList()) {
        if (sourceList.isEmpty() || startIndex !in sourceList.indices) return

        val played = sourceList.subList(0, startIndex + 1)
        val upcoming =
            if (startIndex + 1 < sourceList.size) sourceList.subList(startIndex + 1, sourceList.size) else emptyList()

        val shuffledUpcoming = upcoming.shuffled()

        _queue.clear()
        _queue.addAll(played)
        _queue.addAll(shuffledUpcoming)
    }

    private fun revertShuffle() {
        val originalIndex = matchingQueueIndex(_queue, currentQueueIndex, _originalQueue)
        _queue.clear()
        _queue.addAll(_originalQueue)
        currentQueueIndex = originalIndex
    }

    private fun applyRepeatMode() {
        val exoMode = when (repeatMode) {
            RepeatMode.NONE -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        MusicManager.setRepeatMode(exoMode)
        if (repeatMode == RepeatMode.ONE) {
            while (MusicManager.player.mediaItemCount > 1) {
                try {
                    MusicManager.player.removeMediaItem(1)
                } catch (_: Exception) {}
            }
        }
    }

    fun toggleRepeatMode() {
        if (routeRemote("repeat", when (uiRepeatMode) { RepeatMode.NONE -> 1; RepeatMode.ALL -> 2; RepeatMode.ONE -> 0 })) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performMediumHaptic(context)
        repeatMode = when (repeatMode) {
            RepeatMode.NONE -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.NONE
        }
        applyRepeatMode()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = false)
    }

    fun syncQueueFromPlayer() {
    }

    fun updateQueueState() {
        queueState = _queue.toList()
        djFlowController.onQueueUpdated(queueState, currentQueueIndex)
    }

    fun moveQueueItem(from: Int, to: Int) {
        if (routeRemote("move", from.toLong(), to.toLong())) return
        if (from == to || from !in _queue.indices || to !in _queue.indices) return

        if (from < queueState.size && to < queueState.size) {
            val mut = queueState.toMutableList()
            val item = mut.removeAt(from)
            mut.add(to, item)
            queueState = mut
        }

        if (from < _queue.size && to < _queue.size) {
            val item = _queue.removeAt(from)
            _queue.add(to, item)
            val playing = currentQueueIndex
            currentQueueIndex = when {
                from == playing -> to
                from < playing && to >= playing -> playing - 1
                from > playing && to <= playing -> playing + 1
                else -> playing
            }
        }

        if (!shuffleEnabled && from < _originalQueue.size && to < _originalQueue.size) {
            val originalItem = _originalQueue.removeAt(from)
            _originalQueue.add(to, originalItem)
        }

        refreshPreloadedNext()

        saveStateAsync(saveQueue = true)
    }


    fun updatePlayingQueueOrderIfMatching(matchingContextId: Long?, newOrderedTracks: List<Track>) {
        val currentNav = currentContext?.navigationId ?: return
        val isCurrentContext = when {
            matchingContextId != null &&
                (currentNav == matchingContextId.toString() ||
                    currentNav.substringAfterLast(':') == matchingContextId.toString()) -> true
            currentNav == "downloads" && matchingContextId == -2L -> true
            currentNav == "likes" && matchingContextId == -1L -> true
            else -> false
        }
        if (!isCurrentContext) return

        val playingId = currentTrack?.id
        _originalQueue.clear()
        _originalQueue.addAll(newOrderedTracks)
        if (!shuffleEnabled) {
            _queue.clear()
            _queue.addAll(newOrderedTracks)
            if (playingId != null) {
                val newIdx = _queue.indexOfFirst { it.id == playingId }
                if (newIdx != -1) currentQueueIndex = newIdx
            }
            updateQueueState()
            refreshPreloadedNext()
            saveStateAsync(saveQueue = true)
        }
    }

    fun removeTrackFromQueue(index: Int) {
        if (routeRemote("remove", index.toLong())) return
        if (index !in _queue.indices) return

        val originalIndex = matchingQueueIndex(_queue, index, _originalQueue)
        val wasCurrent = index == currentQueueIndex

        _queue.removeAt(index)

        if (index < queueState.size) {
            val mut = queueState.toMutableList()
            mut.removeAt(index)
            queueState = mut
        }

        if (originalIndex >= 0) _originalQueue.removeAt(originalIndex)

        if (index < currentQueueIndex) {
            currentQueueIndex--
        }
        currentQueueIndex = if (_queue.isEmpty()) -1 else currentQueueIndex.coerceIn(0, _queue.lastIndex)
        if (wasCurrent) {
            if (_queue.isEmpty()) {
                MusicManager.player.stop()
                resetPlaybackState()
            } else {
                playTrackAtIndex(currentQueueIndex, addToHistory = false, autoPlay = playWhenReady)
            }
        }
        refreshPreloadedNext()

        saveStateAsync(saveQueue = true)
    }

    fun playMenuTrackNext() {
        val track = trackForMenu ?: return
        val index = menuContextQueueIndex
        if (index == null) {
            insertNext(listOf(track))
        } else {
            val queue = uiQueueState
            val selected = if (queue.getOrNull(index) === track) index else queue.indexOfFirst { it === track }
            if (selected >= 0) playQueueItemNext(selected)
        }
        showMenuSheet = false
    }

    private fun playQueueItemNext(index: Int) {
        if (routeRemote("queue_next", index.toLong())) return
        when (val action = queueNextAction(_queue.size, currentQueueIndex, index)) {
            is QueueNextAction.Move -> moveQueueItem(action.from, action.to)
            is QueueNextAction.Replay -> insertNext(listOf(_queue[action.index]))
            QueueNextAction.None -> Unit
        }
    }

    fun insertNext(tracks: List<Track>) {
        val cleanTracks = BlockManager.filterBlocked(tracks)
        if (cleanTracks.isEmpty()) return
        val portable = cleanTracks
        if (routeRemote("insert_next", state = PlaybackSnapshot(
                SyncLog.deviceId, System.currentTimeMillis(), portable, 0, 0L, false, false, "NONE"
            ))) return
        insertNextLocally(cleanTracks)
    }

    private fun insertNextLocally(cleanTracks: List<Track>) {
        val insertIndex = (currentQueueIndex + 1).coerceIn(0, _queue.size)

        val uniqueTracks = cleanTracks.map { it.copy() }

        _queue.addAll(insertIndex, uniqueTracks)
        val playingInOriginal = matchingQueueIndex(_queue, currentQueueIndex, _originalQueue)
        val originalInsertIndex = if (playingInOriginal >= 0) playingInOriginal + 1 else _originalQueue.size
        _originalQueue.addAll(originalInsertIndex, uniqueTracks)
        updateQueueState()

        refreshPreloadedNext()

        saveStateAsync(saveQueue = true)
        emitUiEvent(getString(R.string.menu_play_next))
    }

    fun togglePlayPause() {
        if (routeRemote(if (uiIsPlaying) "pause" else "play")) return
        if (!applyingTogether && com.alananasss.kittytune.data.together.Together.active.value != null) {
            com.alananasss.kittytune.data.together.Together.control(
                if (player.isPlaying) com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PAUSE
                else com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PLAY,
                currentPosition
            )
        }
        SyncPlayback.claimLocal()
        sessionSuperseded = true
        ConnectManager.reconnectNow(probe = false)
        com.alananasss.kittytune.audio.haptics.PlayerHapticManager.triggerInteractionHaptic(
            context,
            com.alananasss.kittytune.data.local.PlayerPreferences.KEY_HAPTICS_PLAY_PAUSE
        )
        val shouldPause = PlayButtonRecovery.shouldPause(
            playerIsPlaying = player.isPlaying,
            playerPlayWhenReady = player.playWhenReady,
            playbackState = player.playbackState,
            isLoading = isLoading || MusicManager.isLoadingTrack,
            wantsToPlay = playWhenReady || MusicManager.playWhenReadyRequested,
        )
        if (shouldPause) {
            playWhenReady = false
            MusicManager.playWhenReadyRequested = false
            try {
                player.playWhenReady = false
                player.pause()
            } catch (_: Exception) {}
            saveStateAsync(savePositionOnly = true)
        } else {
            if (player.playerError != null && currentQueueIndex in _queue.indices) {
                playbackRecoveryBudget.reset()
                playWhenReady = true
                MusicManager.playWhenReadyRequested = true
                playRobustly(currentQueueIndex, autoPlay = true, startPosition = currentPosition)
                return
            }
            playWhenReady = true
            MusicManager.playWhenReadyRequested = true
            try {
                player.playWhenReady = true
            } catch (_: Exception) {}
            restoreDismissedPlayerStateIfNeeded()
            if (mustReloadCurrentTrackOnPlay()) {
                Log.i("PlayerViewModel", "Play pressed on a stalled player, reloading track ${currentTrack?.id}")
                playbackRecoveryBudget.reset()
                playRobustly(currentQueueIndex, autoPlay = true, startPosition = currentPosition)
                return
            }
            if (player.currentMediaItem == null && currentTrack != null) {
                pendingSeekPosition = currentPosition
                playPlaylist(
                    tracks = queueState.toList(),
                    startIndex = currentQueueIndex,
                    context = currentContext,
                    maintainPlayerState = true
                )
            } else {
                player.play()
            }
        }
    }

    private fun mustReloadCurrentTrackOnPlay(): Boolean {
        val track = currentTrack ?: return false
        if (_queue.getOrNull(currentQueueIndex)?.id != track.id) return false
        if (MusicManager.isLoadingTrack || playJob?.isActive == true || trackInitJob?.isActive == true) return false
        val item = player.currentMediaItem ?: return false
        return PlayButtonRecovery.mustReload(
            playbackState = player.playbackState,
            heldMediaId = item.mediaId,
            currentTrackId = track.id,
        )
    }

    fun pause() {
        if (routeRemote("pause")) return
        playWhenReady = false
        MusicManager.playWhenReadyRequested = false
        try {
            player.playWhenReady = false
            player.pause()
        } catch (_: Exception) {}
        saveStateAsync(savePositionOnly = true)
    }

    fun seekTo(position: Long) = seekTo(position, fromTogetherSync = false)

    private fun seekTo(position: Long, fromTogetherSync: Boolean) {
        if (routeRemote("seek", position)) { isScrubbing = false; return }
        if (!applyingTogether && com.alananasss.kittytune.data.together.Together.active.value != null) {
            com.alananasss.kittytune.data.together.Together.control(
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_SEEK, position
            )
        }
        SyncPlayback.claimLocal()
        sessionSuperseded = true
        if (MusicManager.isTransitionRunning() || MusicManager.isCrossfadingOut) {
            MusicManager.cancelCrossfade()
        } else {
            MusicManager.releasePrebuffered()
        }
        com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
        if (!fromTogetherSync) {
            com.alananasss.kittytune.audio.haptics.PlayerHapticManager.triggerInteractionHaptic(
                context,
                com.alananasss.kittytune.data.local.PlayerPreferences.KEY_HAPTICS_SEEK
            )
        }
        isScrubbing = false
        lastSeekTimestamp = System.currentTimeMillis()
        if (MusicManager.isLoadingTrack) {
            MusicManager.pendingSeekPositionMs = position
        } else {
            player.seekTo(position)
        }
        MusicManager.notifySeek(position)
        currentPosition = position
        com.alananasss.kittytune.audio.haptics.PlayerHapticManager.getInstance(context).onPositionDiscontinuity(position)
        SoundCloudTelemetryTracker.onTrackSeeked(position)
        saveStateAsync(saveQueue = false)
    }


    private var applyingTogether = false

    private var togetherFollowGeneration = 0

    private var togetherNextOffset = 0

    private fun togetherContext(): PlaybackContext {
        val code = com.alananasss.kittytune.data.together.Together.active.value.orEmpty()
        val name = com.alananasss.kittytune.data.together.Together.rooms.value[code]?.name.orEmpty()
        return PlaybackContext(
            displayText = name.ifBlank { getString(R.string.together_title) },
            navigationId = TOGETHER_NAV_PREFIX + code
        )
    }

    fun startLiveListenAlong(): String {
        val sessionName = getString(
            R.string.together_live_session_name,
            com.alananasss.kittytune.data.together.Together.myName
        )
        return com.alananasss.kittytune.data.together.Together.startLiveBroadcast(
            sessionName = sessionName,
            seedTracks = emptyList()
        )
    }

    override fun sharedCurrent() = currentTrack?.let { com.alananasss.kittytune.data.together.SharedTrack.of(it) }
    override fun sharedPositionMs() = currentPosition
    override fun sharedIsPlaying() = isPlaying
    override fun sharedPlaybackForSync(): TogetherSyncPlayback? {
        val track = currentTrack ?: return null
        val engine = player
        if (engine.playbackState != Player.STATE_READY || isLoading) return null
        val playingId = engine.currentMediaItem?.mediaId?.removePrefix("yt_")
        if (playingId != track.id.toString()) return null
        return TogetherSyncPlayback(track.id, track.source, engine.currentPosition, engine.isPlaying)
    }
    override fun sharedUpcoming() =
        _queue.drop(currentQueueIndex + 1).map { com.alananasss.kittytune.data.together.SharedTrack.of(it) }
    override fun sharedAutomix() = playerPrefs.getAutomixEnabled()

    override fun followHost(
        track: com.alananasss.kittytune.data.together.SharedTrack,
        positionMs: Long,
        isPlaying: Boolean,
        upcoming: List<com.alananasss.kittytune.data.together.SharedTrack>?,
        automix: Boolean,
    ) {
        applyingTogether = true
        try {
            val generation = ++togetherFollowGeneration
            if (track.isLocalOnly) {
                if (player.playWhenReady) pause()
                return
            }
            if (playerPrefs.getAutomixEnabled() != automix) playerPrefs.setAutomixEnabled(automix)
            if (currentTrack?.id != track.id || currentTrack?.source != track.source) {
                pendingSeekPosition = positionMs
                val tracks = listOf(track) + upcoming.orEmpty().filter { it.id != track.id }
                playPlaylist(
                    tracks.map { it.toTrack() }, 0, togetherContext(),
                    maintainPlayerState = true, autoPlay = true, respectShuffle = false
                )
                if (!isPlaying) {
                    viewModelScope.launch {
                        delay(600)
                        if (generation == togetherFollowGeneration) {
                            applyingTogether = true
                            try {
                                pause()
                            } finally {
                                applyingTogether = false
                            }
                        }
                    }
                }
                return
            }
            if (kotlin.math.abs(player.currentPosition - positionMs) > TOGETHER_SYNC_TOLERANCE_MS) {
                seekTo(positionMs, fromTogetherSync = true)
            }
            if (isPlaying != this.isPlaying) togglePlayPause()
            if (upcoming != null) {
                val mine = _queue.drop(currentQueueIndex + 1).map { it.id }
                if (mine != upcoming.map { it.id }) {
                    clearUpcoming()
                    appendToQueue(upcoming.map { it.toTrack() })
                }
            }
        } finally {
            applyingTogether = false
        }
    }

    override fun hostControl(action: String, positionMs: Long) {
        applyingTogether = true
        try {
            when (action) {
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PAUSE -> if (isPlaying) togglePlayPause()
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PLAY -> if (!isPlaying) togglePlayPause()
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_SEEK -> seekTo(positionMs)
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_NEXT -> playNext(manual = true)
                com.alananasss.kittytune.data.together.TogetherMessage.CONTROL_PREVIOUS -> smartPrevious()
            }
        } finally {
            applyingTogether = false
        }
        com.alananasss.kittytune.data.together.Together.onHostPlaybackChanged()
    }

    override fun hostPlayNext(track: com.alananasss.kittytune.data.together.SharedTrack) = hostPlayNext(listOf(track))

    override fun hostPlayNext(tracks: List<com.alananasss.kittytune.data.together.SharedTrack>) {
        if (tracks.isEmpty()) return
        val at = (currentQueueIndex + 1 + togetherNextOffset).coerceIn(0, _queue.size)
        val items = tracks.map { it.toTrack() }
        _queue.addAll(at, items)
        _originalQueue.addAll(items)
        togetherNextOffset += items.size
        updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
        com.alananasss.kittytune.data.together.Together.onHostPlaybackChanged()
    }

    override fun hostPlay(tracks: List<com.alananasss.kittytune.data.together.SharedTrack>, index: Int) {
        applyingTogether = true
        try {
            playPlaylist(
                tracks.map { it.toTrack() }, index, togetherContext(),
                maintainPlayerState = true, autoPlay = true, respectShuffle = false
            )
        } finally {
            applyingTogether = false
        }
    }

    val mayChangeAutomix: Boolean get() = com.alananasss.kittytune.data.together.Together.mayChangeAutomix()

    fun clearUpcoming() {
        val originalIndex = matchingQueueIndex(_queue, currentQueueIndex, _originalQueue)
        com.alananasss.kittytune.data.clearQueueTail(_queue, currentQueueIndex)
        if (originalIndex >= 0 && originalIndex + 1 < _originalQueue.size) {
            _originalQueue.subList(originalIndex + 1, _originalQueue.size).clear()
        }
        togetherNextOffset = 0
        updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
    }

    private fun appendToQueue(tracks: List<Track>) {
        val clean = com.alananasss.kittytune.data.BlockManager.filterBlocked(tracks)
        if (clean.isEmpty()) return
        _queue.addAll(clean)
        _originalQueue.addAll(clean)
        if (isMyWaveActive) waveQueuedIds += clean.map { it.id }
        updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
    }

    private val waveQueuedIds = HashSet<Long>()

    private fun waveEvent(track: Track, event: com.alananasss.kittytune.data.wave.WaveTaste.Event) {
        viewModelScope.launch {
            val bpm = runCatching {
                com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profilesFor(context, listOf(track))[track.id]?.bpm?.takeIf { it > 0 }
            }.getOrNull()
            com.alananasss.kittytune.data.wave.WaveTaste.record(track, bpm, event)
            reshapeWave()
        }
    }

    private suspend fun reshapeWave() {
        if (!isMyWaveActive || com.alananasss.kittytune.audio.automix.AutomixManager.isAutomixing.value) return
        val from = currentQueueIndex + 1
        val slots = (from until _queue.size).filter { _queue[it].id in waveQueuedIds }
        if (slots.isEmpty()) return
        val before = slots.map { _queue[it] }
        val profiles = runCatching { com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profilesFor(context, before) }.getOrDefault(emptyMap())
        val bpmOf: (Track) -> Int? = { profiles[it.id]?.bpm?.takeIf { b -> b > 0 } }
        before.take(3).filter { profiles[it.id] == null }.forEach {
            com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(it, com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.LOOKAHEAD)
        }
        val (ordered, dropped) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.alananasss.kittytune.data.wave.WaveTaste.reshape(before, bpmOf)
        }
        if (!isMyWaveActive || com.alananasss.kittytune.audio.automix.AutomixManager.isAutomixing.value || currentQueueIndex + 1 != from || slots.any { it !in _queue.indices } ||
            slots.map { _queue[it] }.zip(before).any { (a, b) -> a !== b }
        ) return
        if (ordered == before && dropped.isEmpty()) return
        com.alananasss.kittytune.data.replaceWaveSlots(_queue, slots, ordered)
        if (dropped.isNotEmpty()) {
            val gone = dropped.map { it.id }.toHashSet()
            _originalQueue.removeAll { it.id in gone }
            waveQueuedIds -= gone
        }
        updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
        if (_queue.size - currentQueueIndex - 1 < WAVE_LOW_WATER) refillWaveIfLow()
    }

    private var trailerJob: Job? = null

    fun playTrailer(tracks: List<Track>, context: PlaybackContext) {
        if (tracks.isEmpty()) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(this.context)
        val trailerContext = context.copy(navigationId = TRAILER_NAV_PREFIX + context.navigationId)
        val firstTrackTotal = tracks.first().actualDurationMs.takeIf { it > 0L } ?: tracks.first().durationMs?.takeIf { it > 0L }
        firstTrackTotal?.let { total ->
            pendingSeekPosition = ClipWindow.forTrailer(total, TRAILER_SNIPPET_MS, TRAILER_START).startMs
        }
        playPlaylist(tracks.take(TRAILER_SONGS), 0, trailerContext, maintainPlayerState = true, autoPlay = true, respectShuffle = false)
        trailerJob?.cancel()
        trailerJob = viewModelScope.launch {
            var settledAt = 0L
            while (isActive && isTrailerActive && currentContext?.navigationId == trailerContext.navigationId) {
                delay(TRAILER_TICK_MS)
                val window = clipWindow ?: continue
                if (isLoading || System.currentTimeMillis() < settledAt) continue
                val position = player.currentPosition
                when {
                    position < window.startMs - TRAILER_SLACK_MS -> {
                        settledAt = System.currentTimeMillis() + TRAILER_SETTLE_MS
                        player.seekTo(window.startMs)
                        currentPosition = window.startMs
                    }
                    position >= window.endMs -> {
                        settledAt = System.currentTimeMillis() + TRAILER_SETTLE_MS
                        if (currentQueueIndex >= _queue.lastIndex) {
                            player.seekTo(window.startMs)
                            currentPosition = window.startMs
                            pause()
                        } else {
                            playNext(manual = true, isCrossfade = false)
                        }
                    }
                }
            }
        }
    }

    val isTrailerActive: Boolean get() = currentContext?.navigationId?.startsWith(TRAILER_NAV_PREFIX) == true

    val clipWindow: ClipWindow?
        get() {
            if (!isTrailerActive || duration <= 0L) return null
            return ClipWindow.forTrailer(duration, TRAILER_SNIPPET_MS, TRAILER_START)
        }

    val uiClipWindow: ClipWindow? get() = if (isRemotePlayback) null else clipWindow

    fun clipLengthOf(track: Track): Long? {
        if (!isTrailerActive) return null
        val total = track.actualDurationMs.takeIf { it > 0L } ?: track.durationMs?.takeIf { it > 0L } ?: return null
        return ClipWindow.forTrailer(total, TRAILER_SNIPPET_MS, TRAILER_START).lengthMs
    }

    fun progressOf(songMs: Float): Float {
        val window = uiClipWindow
        if (window != null) return ((songMs - window.startMs) / window.lengthMs).coerceIn(0f, 1f)
        return if (uiDuration > 0L) (songMs / uiDuration).coerceIn(0f, 1f) else 0f
    }


    val isMyWaveActive: Boolean get() = currentContext?.navigationId == MY_WAVE_NAV_ID

    val waveMode: com.alananasss.kittytune.data.wave.MyWave.WaveMode
        get() = playerPrefs.getWaveMode()

    var isWaveLoading by mutableStateOf(false)
        private set

    private var waveJob: Job? = null

    fun startWaveFrom(seeds: List<com.alananasss.kittytune.domain.Track>, label: String) {
        if (seeds.isEmpty()) return
        waveJob?.cancel()
        com.alananasss.kittytune.data.wave.WaveTaste.startSession()
        com.alananasss.kittytune.data.wave.WaveTaste.noteQueued(seeds)
        waveQueuedIds.clear()
        waveJob = viewModelScope.launch {
            isWaveLoading = true
            try {
                val played = _queue.take(currentQueueIndex + 1).map { it.id }.toSet() + seeds.map { it.id }
                var batch = com.alananasss.kittytune.data.wave.MyWave.seededBatch(seeds, played)
                if (batch.isEmpty()) batch = com.alananasss.kittytune.data.wave.MyWave.quickBatch(playerPrefs.getWaveMode(), played)
                if (batch.isEmpty()) {
                    emitUiEvent(getString(R.string.wave_nothing_yet))
                    return@launch
                }
                waveQueuedIds += batch.map { it.id }
                playPlaylist(
                    tracks = batch,
                    startIndex = 0,
                    context = PlaybackContext(displayText = getString(R.string.wave_title) + " · " + label, navigationId = MY_WAVE_NAV_ID),
                    maintainPlayerState = isPlaying,
                    autoPlay = true,
                    respectShuffle = false,
                )
            } finally {
                isWaveLoading = false
            }
        }
    }

    fun startMyWave(mode: com.alananasss.kittytune.data.wave.MyWave.WaveMode = waveMode) {
        com.alananasss.kittytune.audio.haptics.HapticUtil.performUIHaptic(context)
        val previousMode = playerPrefs.getWaveMode()
        playerPrefs.setWaveMode(mode)
        waveJob?.cancel()
        if (isMyWaveActive && previousMode == mode) {
            togglePlayPause()
            return
        }
        com.alananasss.kittytune.data.wave.WaveTaste.startSession()
        waveQueuedIds.clear()
        waveJob = viewModelScope.launch {
            isWaveLoading = true
            try {
                run {
                    val played = _queue.take(currentQueueIndex + 1).map { it.id }.toSet()
                    var batch = com.alananasss.kittytune.data.wave.MyWave.quickBatch(mode, played)
                    if (batch.isEmpty()) batch = com.alananasss.kittytune.data.wave.MyWave.nextBatch(mode, played)
                    if (batch.isEmpty()) {
                        emitUiEvent(getString(R.string.wave_nothing_yet))
                        return@launch
                    }
                    waveQueuedIds += batch.map { it.id }
                    playPlaylist(
                        tracks = batch,
                        startIndex = 0,
                        context = PlaybackContext(displayText = getString(R.string.wave_title), navigationId = MY_WAVE_NAV_ID),
                        maintainPlayerState = isPlaying,
                        autoPlay = true,
                        respectShuffle = false,
                    )
                    val rest = com.alananasss.kittytune.data.wave.MyWave.nextBatch(mode, played + batch.map { it.id }.toSet())
                    if (rest.isNotEmpty()) appendToQueue(rest)
                }
            } finally {
                isWaveLoading = false
            }
        }
    }

    private suspend fun refillWaveIfLow() {
        val mode = playerPrefs.getWaveMode()
        val played = _queue.take(currentQueueIndex + 1).map { it.id }.toSet() +
            _queue.drop(currentQueueIndex + 1).map { it.id }.toSet()
        val batch = com.alananasss.kittytune.data.wave.MyWave.nextBatch(mode, played)
        if (batch.isNotEmpty()) appendToQueue(batch)
    }

    fun dislikeFeedTrack(track: com.alananasss.kittytune.domain.Track) {
        com.alananasss.kittytune.data.wave.WaveFeedback.onDisliked(track)
        com.alananasss.kittytune.data.wave.WaveFeedback.dislikeArtist(
            track.displayArtist.ifBlank { track.user?.username.orEmpty() }
        )
    }

    fun dislikeCurrentTrackInWave() {
        val track = currentTrack ?: return
        com.alananasss.kittytune.data.wave.WaveFeedback.onDisliked(track)
        waveEvent(track, com.alananasss.kittytune.data.wave.WaveTaste.Event.DISLIKED)
        playNext(manual = true)
    }

    suspend fun fetchWaveformUrl(trackId: Long): String? {
        return try {
            api.fetchTrackByIdMobile(trackId)?.waveformUrl
        } catch (e: Exception) {
            android.util.Log.w("WaveformPlayer", "fetchWaveformUrl failed for $trackId: ${e.message}")
            null
        }
    }


    fun toggleLike() {
        if (routeRemote("like", if (uiIsLiked) 0L else 1L)) {
            val t = uiCurrentTrack
            if (t != null) {
                remoteTrackLiked = !uiIsLiked
                if (!uiIsLiked) {
                    LikeRepository.addLike(t)
                    AchievementManager.increment("liker_50")
                    AchievementManager.increment("liker_1000")
                    AchievementManager.increment("liker_5000")
                } else {
                    LikeRepository.removeLike(t.id)
                }
            }
            com.alananasss.kittytune.audio.haptics.PlayerHapticManager.triggerInteractionHaptic(
                context,
                com.alananasss.kittytune.data.local.PlayerPreferences.KEY_HAPTICS_LIKE
            )
            return
        }
        val t = currentTrack ?: return
        isLiked = !isLiked
        com.alananasss.kittytune.audio.haptics.PlayerHapticManager.triggerInteractionHaptic(
            context,
            com.alananasss.kittytune.data.local.PlayerPreferences.KEY_HAPTICS_LIKE
        )

        if (isLiked) {
            LikeRepository.addLike(t)
            com.alananasss.kittytune.data.wave.WaveFeedback.onLiked(t)
            if (isMyWaveActive) waveEvent(t, com.alananasss.kittytune.data.wave.WaveTaste.Event.LIKED)
            AchievementManager.increment("liker_50")
            AchievementManager.increment("liker_1000")
            AchievementManager.increment("liker_5000")
        } else {
            LikeRepository.removeLike(t.id)
        }
        ConnectManager.publish(connectSnapshot())
    }

    val isYourMixActive: Boolean
        get() = if (remotePeer?.snapshot != null) remotePeer?.snapshot?.isYourMixActive == true else currentContext?.navigationId == "your_mix"

    fun dislikeCurrentTrackInMix() {
        if (routeRemote("dislike")) return
        val track = currentTrack ?: return
        playerPrefs.addMixDislikedTrack(track.id)
        if (isLiked) {
            isLiked = false
            LikeRepository.removeLike(track.id)
        }
        val currentIndex = currentQueueIndex
        if (_queue.size > 1 && currentIndex in _queue.indices) {
            playNext(manual = true)
            removeTrackFromQueue(currentIndex)
        } else {
            playNext(manual = true)
        }
    }

    fun toggleTrackLike(track: Track) {
        if (remotePeer?.snapshot != null && track.id == uiCurrentTrack?.id) {
            toggleLike()
            return
        }
        if (track.id == currentTrack?.id) {
            toggleLike()
        } else {
            val isCurrentlyLiked = LikeRepository.isTrackLiked(track.id)
            if (isCurrentlyLiked) {
                com.alananasss.kittytune.audio.haptics.HapticUtil.performRejectHaptic(context)
                LikeRepository.removeLike(track.id)
            } else {
                com.alananasss.kittytune.audio.haptics.HapticUtil.performConfirmHaptic(context)
                LikeRepository.addLike(track)
                AchievementManager.increment("liker_50")
                AchievementManager.increment("liker_1000")
                AchievementManager.increment("liker_5000")
            }
        }
    }

    fun togglePreciseSpeedEnabled(enabled: Boolean) {
        selectSpeedDivisions(if (enabled) 20 else 10)
    }

    fun selectSpeedDivisions(divisions: Int) {
        require(divisions in listOf(10, 20, 40))
        speedDivisions = divisions
        playerPrefs.setSpeedDivisions(divisions)
    }

    private fun routePitch(action: String, value: Long): Boolean {
        if (applyingConnectCommand || !isRemotePlayback) return false
        if (supportsPitchControl) routeRemote(action, value)
        return true
    }

    fun linkPitch(link: Boolean) {
        if (routePitch("pitch_link", if (link) 1L else 0L)) return
        effectsState = effectsState.withPitchLink(link)
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun changePitch(pitch: Float) {
        if (pitch !in 0.5f..2f) return
        if (routePitch("pitch", (pitch * 1000f).roundToInt().toLong())) return
        effectsState = effectsState.copy(isPitchEnabled = true, fixedPitch = pitch)
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun resetSpeedAndPitch() {
        if (routePitch("pitch_reset", 0L)) return
        effectsState = effectsState.copy(speed = 1f, isPitchEnabled = true, fixedPitch = null)
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun toggleRain() {
        val n = !effectsState.isRainEnabled; effectsState = effectsState.copy(isRainEnabled = n); applyEffectsAndSave()
    }

    fun setRainVolume(volume: Float) {
        effectsState = effectsState.copy(rainVolume = volume)
        applyEffectsAndSave()
    }

    fun setCustomSpeed(speed: Float) {
        setExactSpeed(if (isRemotePlayback) speed else snapMultiplier(speed, speedDivisions))
    }

    private fun routeSpeed(speed: Float) = routeRemote(
        "speed", (speed * 100f).roundToInt().toLong(), (speed * 1000f).roundToInt().toLong()
    )

    fun setExactSpeed(speed: Float) {
        if (speed !in 0.25f..3f) return
        if (routeSpeed(speed)) return
        if (effectsState.speed == speed) return
        effectsState = effectsState.copy(speed = speed)
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun resetAllEffects() {
        equalizerState = EqualizerState()
        MusicManager.applyEqualizer(equalizerState)
        effectsState = AudioEffectsState(
            speed = effectsState.speed,
            isPitchEnabled = effectsState.isPitchEnabled,
            fixedPitch = effectsState.fixedPitch,
            ambientType = effectsState.ambientType
        )
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun togglePitchEnabled(e: Boolean) {
        if (routePitch("pitch_enabled", if (e) 1L else 0L)) return
        effectsState = effectsState.copy(isPitchEnabled = e)
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
    }

    fun toggle8D() {
        effectsState = effectsState.copy(is8DEnabled = !effectsState.is8DEnabled); applyEffectsAndSave()
    }

    fun setEightDSpeed(v: Float) {
        effectsState = effectsState.copy(eightDSpeed = v); applyEffectsAndSave()
    }

    fun toggleMuffled() {
        val n = !effectsState.isMuffledEnabled; effectsState =
            effectsState.copy(isMuffledEnabled = n); applyEffectsAndSave()
    }

    fun setMuffledIntensity(v: Float) {
        effectsState = effectsState.copy(muffledIntensity = v); applyEffectsAndSave()
    }

    fun toggleBassBoost() {
        val n = !effectsState.isBassBoostEnabled; effectsState =
            effectsState.copy(isBassBoostEnabled = n); applyEffectsAndSave(); if (n) AchievementManager.increment(
            "bass_addict",
            1
        )
    }

    fun setBassBoostIntensity(v: Float) {
        effectsState = effectsState.copy(bassBoostIntensity = v); applyEffectsAndSave()
    }

    fun toggleReverb() {
        effectsState = effectsState.copy(isReverbEnabled = !effectsState.isReverbEnabled); applyEffectsAndSave()
    }

    fun setReverbIntensity(v: Float) {
        effectsState = effectsState.copy(reverbIntensity = v); applyEffectsAndSave()
    }

    fun toggleEarrape() {
        val n = !effectsState.isEarrapeEnabled; effectsState =
            effectsState.copy(isEarrapeEnabled = n); applyEffectsAndSave(); if (n) AchievementManager.increment(
            "bass_addict",
            1
        )
    }

    fun setEarrapeIntensity(v: Float) {
        effectsState = effectsState.copy(earrapeIntensity = v); applyEffectsAndSave()
    }

    fun toggleMono() {
        val n = !effectsState.isMonoEnabled; effectsState = effectsState.copy(isMonoEnabled = n); applyEffectsAndSave()
    }

    fun toggleNormalization() {
        val n = !effectsState.isNormalizationEnabled; effectsState =
            effectsState.copy(isNormalizationEnabled = n); applyEffectsAndSave()
    }

    fun setNormalizationLevel(level: com.alananasss.kittytune.ui.player.NormalizationLevel) {
        effectsState = effectsState.copy(normalizationLevel = level); applyEffectsAndSave()
    }

    fun toggleVintageMp3() {
        val n = !effectsState.isVintageMp3Enabled; effectsState =
            effectsState.copy(isVintageMp3Enabled = n); applyEffectsAndSave()
    }

    fun setVintageMp3Compression(v: Float) {
        effectsState = effectsState.copy(vintageMp3Compression = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleVocalRemover() {
        val n = !effectsState.isVocalRemoverEnabled; effectsState =
            effectsState.copy(isVocalRemoverEnabled = n); applyEffectsAndSave()
    }

    fun setVocalRemoverLevel(v: Float) {
        effectsState = effectsState.copy(vocalRemoverLevel = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleVocalBoost() {
        val n = !effectsState.isVocalBoostEnabled; effectsState =
            effectsState.copy(isVocalBoostEnabled = n); applyEffectsAndSave()
    }

    fun setVocalBoostIntensity(v: Float) {
        effectsState = effectsState.copy(vocalBoostIntensity = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleFlanger() {
        val n = !effectsState.isFlangerEnabled; effectsState =
            effectsState.copy(isFlangerEnabled = n); applyEffectsAndSave()
    }

    fun setFlangerIntensity(v: Float) {
        effectsState = effectsState.copy(flangerIntensity = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setFlangerSpeed(v: Float) {
        effectsState = effectsState.copy(flangerSpeed = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun togglePartyNextDoor() {
        val n = !effectsState.isPartyNextDoorEnabled; effectsState =
            effectsState.copy(isPartyNextDoorEnabled = n); applyEffectsAndSave()
    }

    fun setPartyNextDoorIsolation(v: Float) {
        effectsState = effectsState.copy(partyNextDoorIsolation = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setPartyNextDoorReverb(v: Float) {
        effectsState = effectsState.copy(partyNextDoorReverb = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setPartyNextDoorBassRumble(v: Float) {
        effectsState = effectsState.copy(partyNextDoorBassRumble = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleSuperWide() {
        val n = !effectsState.isSuperWideEnabled; effectsState =
            effectsState.copy(isSuperWideEnabled = n); applyEffectsAndSave()
    }

    fun setSuperWideWidth(v: Float) {
        effectsState = effectsState.copy(superWideWidth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setSuperWideDepth(v: Float) {
        effectsState = effectsState.copy(superWideDepth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleVinylLoFi() {
        val n = !effectsState.isVinylLoFiEnabled; effectsState =
            effectsState.copy(isVinylLoFiEnabled = n); applyEffectsAndSave()
    }

    fun setVinylCrackles(v: Float) {
        effectsState = effectsState.copy(vinylCrackles = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setVinylFlutter(v: Float) {
        effectsState = effectsState.copy(vinylFlutter = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun togglePhaser() {
        val n = !effectsState.isPhaserEnabled; effectsState =
            effectsState.copy(isPhaserEnabled = n); applyEffectsAndSave()
    }

    fun setPhaserSpeed(v: Float) {
        effectsState = effectsState.copy(phaserSpeed = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setPhaserFeedback(v: Float) {
        effectsState = effectsState.copy(phaserFeedback = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleMegaphone() {
        val n = !effectsState.isMegaphoneEnabled; effectsState =
            effectsState.copy(isMegaphoneEnabled = n); applyEffectsAndSave()
    }

    fun setMegaphoneTone(v: Float) {
        effectsState = effectsState.copy(megaphoneTone = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setMegaphoneDrive(v: Float) {
        effectsState = effectsState.copy(megaphoneDrive = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleRobotVocoder() {
        val n = !effectsState.isRobotVocoderEnabled; effectsState =
            effectsState.copy(isRobotVocoderEnabled = n); applyEffectsAndSave()
    }

    fun setRobotFrequency(v: Float) {
        effectsState = effectsState.copy(robotFrequency = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setRobotMix(v: Float) {
        effectsState = effectsState.copy(robotMix = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleChorus() {
        val n = !effectsState.isChorusEnabled; effectsState =
            effectsState.copy(isChorusEnabled = n); applyEffectsAndSave()
    }

    fun setChorusRate(v: Float) {
        effectsState = effectsState.copy(chorusRate = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setChorusDepth(v: Float) {
        effectsState = effectsState.copy(chorusDepth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleUnderwater() {
        val n = !effectsState.isUnderwaterEnabled; effectsState =
            effectsState.copy(isUnderwaterEnabled = n); applyEffectsAndSave()
    }

    fun setUnderwaterDepth(v: Float) {
        effectsState = effectsState.copy(underwaterDepth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setUnderwaterBubbles(v: Float) {
        effectsState = effectsState.copy(underwaterBubbles = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleTranceGate() {
        val n = !effectsState.isTranceGateEnabled; effectsState =
            effectsState.copy(isTranceGateEnabled = n); applyEffectsAndSave()
    }

    fun setTranceGateSpeed(v: Float) {
        effectsState = effectsState.copy(tranceGateSpeed = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setTranceGatePattern(v: Float) {
        effectsState = effectsState.copy(tranceGatePattern = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setTranceGateMix(v: Float) {
        effectsState = effectsState.copy(tranceGateMix = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun togglePingPongDelay() {
        val n = !effectsState.isPingPongDelayEnabled; effectsState =
            effectsState.copy(isPingPongDelayEnabled = n); applyEffectsAndSave()
    }

    fun setPingPongDelayTime(v: Float) {
        effectsState = effectsState.copy(pingPongDelayTime = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setPingPongFeedback(v: Float) {
        effectsState = effectsState.copy(pingPongFeedback = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleChiptune() {
        val n = !effectsState.isChiptuneEnabled; effectsState =
            effectsState.copy(isChiptuneEnabled = n); applyEffectsAndSave()
    }

    fun setChiptuneBits(v: Float) {
        effectsState = effectsState.copy(chiptuneBits = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setChiptuneSampleRate(v: Float) {
        effectsState = effectsState.copy(chiptuneSampleRate = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleShimmerReverb() {
        val n = !effectsState.isShimmerReverbEnabled; effectsState =
            effectsState.copy(isShimmerReverbEnabled = n); applyEffectsAndSave()
    }

    fun setShimmerSize(v: Float) {
        effectsState = effectsState.copy(shimmerSize = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setShimmerMix(v: Float) {
        effectsState = effectsState.copy(shimmerMix = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleRotarySpeaker() {
        val n = !effectsState.isRotarySpeakerEnabled; effectsState =
            effectsState.copy(isRotarySpeakerEnabled = n); applyEffectsAndSave()
    }

    fun setRotarySpeed(v: Float) {
        effectsState = effectsState.copy(rotarySpeed = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setRotaryDepth(v: Float) {
        effectsState = effectsState.copy(rotaryDepth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleTapeSaturation() {
        val n = !effectsState.isTapeSaturationEnabled; effectsState =
            effectsState.copy(isTapeSaturationEnabled = n); applyEffectsAndSave()
    }

    fun setTapeWarmth(v: Float) {
        effectsState = effectsState.copy(tapeWarmth = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setTapeExciter(v: Float) {
        effectsState = effectsState.copy(tapeExciter = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleSubOctaver() {
        val n = !effectsState.isSubOctaverEnabled; effectsState =
            effectsState.copy(isSubOctaverEnabled = n); applyEffectsAndSave()
    }

    fun setSubOctaverLevel(v: Float) {
        effectsState = effectsState.copy(subOctaverLevel = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setSubOctaverCutoff(v: Float) {
        effectsState = effectsState.copy(subOctaverCutoff = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleEmptyMall() {
        val n = !effectsState.isEmptyMallEnabled; effectsState =
            effectsState.copy(isEmptyMallEnabled = n); applyEffectsAndSave()
    }

    fun setEmptyMallDistance(v: Float) {
        effectsState = effectsState.copy(emptyMallDistance = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setEmptyMallReverb(v: Float) {
        effectsState = effectsState.copy(emptyMallReverb = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleGramophone() {
        val n = !effectsState.isGramophoneEnabled; effectsState =
            effectsState.copy(isGramophoneEnabled = n); applyEffectsAndSave()
    }

    fun setGramophoneAge(v: Float) {
        effectsState = effectsState.copy(gramophoneAge = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setGramophoneHorn(v: Float) {
        effectsState = effectsState.copy(gramophoneHorn = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleReverseEcho() {
        val n = !effectsState.isReverseEchoEnabled; effectsState =
            effectsState.copy(isReverseEchoEnabled = n); applyEffectsAndSave()
    }

    fun setReverseEchoTime(v: Float) {
        effectsState = effectsState.copy(reverseEchoTime = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setReverseEchoFeedback(v: Float) {
        effectsState = effectsState.copy(reverseEchoFeedback = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleStadium() {
        val n = !effectsState.isStadiumEnabled; effectsState =
            effectsState.copy(isStadiumEnabled = n); applyEffectsAndSave()
    }

    fun setStadiumSize(v: Float) {
        effectsState = effectsState.copy(stadiumSize = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setStadiumAtmosphere(v: Float) {
        effectsState = effectsState.copy(stadiumAtmosphere = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleWalkman() {
        val n = !effectsState.isWalkmanEnabled; effectsState =
            effectsState.copy(isWalkmanEnabled = n); applyEffectsAndSave()
    }

    fun setWalkmanDrive(v: Float) {
        effectsState = effectsState.copy(walkmanDrive = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setWalkmanHiss(v: Float) {
        effectsState = effectsState.copy(walkmanHiss = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleAsmrVocal() {
        val n = !effectsState.isAsmrVocalEnabled; effectsState =
            effectsState.copy(isAsmrVocalEnabled = n); applyEffectsAndSave()
    }

    fun setAsmrProximity(v: Float) {
        effectsState = effectsState.copy(asmrProximity = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setAsmrAir(v: Float) {
        effectsState = effectsState.copy(asmrAir = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun toggleNightDrive() {
        val n = !effectsState.isNightDriveEnabled; effectsState =
            effectsState.copy(isNightDriveEnabled = n); applyEffectsAndSave()
    }

    fun setNightDriveCabin(v: Float) {
        effectsState = effectsState.copy(nightDriveCabin = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setNightDriveRoad(v: Float) {
        effectsState = effectsState.copy(nightDriveRoad = v.coerceIn(0f, 1f)); applyEffectsAndSave()
    }

    fun setAmbientType(type: String) {
        effectsState = effectsState.copy(ambientType = type); applyEffectsAndSave()
    }

    fun hasSeenEarrapeWarning(): Boolean = playerPrefs.hasSeenEarrapeWarning()
    fun setHasSeenEarrapeWarning(seen: Boolean) {
        playerPrefs.setHasSeenEarrapeWarning(seen)
    }

    var pinnedAudioFx by mutableStateOf(playerPrefs.getPinnedAudioFx())
        private set

    fun audioFxPresetNameError(name: String, except: String? = null): AudioFxPresetNameError? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> AudioFxPresetNameError.EMPTY
            trimmed.length > AudioFxPreset.MAX_NAME_LENGTH -> AudioFxPresetNameError.TOO_LONG
            audioFxPresets.keys.any { it.equals(trimmed, ignoreCase = true) && !it.equals(except, ignoreCase = false) } ->
                AudioFxPresetNameError.TAKEN
            else -> null
        }
    }

    fun saveAudioFxPreset(name: String, preset: AudioFxPreset = currentAudioFxPreset): Boolean {
        val trimmedName = name.trim()
        if (audioFxPresetNameError(trimmedName) != null) return false
        storeAudioFxPresets(audioFxPresets + (trimmedName to preset.portable()))
        return true
    }

    fun renameAudioFxPreset(name: String, newName: String): Boolean {
        val trimmed = newName.trim()
        if (name !in audioFxPresets || audioFxPresetNameError(trimmed, except = name) != null) return false
        if (trimmed == name) return true
        storeAudioFxPresets(audioFxPresets.entries.associate { (key, value) -> (if (key == name) trimmed else key) to value })
        audioFxPresetActivation?.takeIf { it.name == name }?.let { updateAudioFxPresetActivation(it.copy(name = trimmed)) }
        return true
    }

    fun updateAudioFxPreset(name: String): Boolean {
        if (name !in audioFxPresets) return false
        val activation = audioFxPresetActivation
        storeAudioFxPresets(audioFxPresets + (name to currentAudioFxPreset.portable()))
        if (activation != null && activation.name != name) updateAudioFxPresetActivation(activation.copy(name = name))
        return true
    }

    fun deleteAudioFxPreset(name: String) {
        if (name !in audioFxPresets) return
        storeAudioFxPresets(audioFxPresets - name)
        clearModifiedAudioFxPreset()
    }

    private fun storeAudioFxPresets(presets: Map<String, AudioFxPreset>) {
        playerPrefs.saveAudioFxPresets(presets)
        audioFxPresets = presets
    }

    fun toggleAudioFxPreset(name: String): Boolean {
        val preset = audioFxPresets[name] ?: return true
        val current = currentAudioFxPreset
        val isOn = preset == current.portable()
        val activation = audioFxPresetActivation?.takeIf { audioFxPresets[it.name] == current.portable() }
        val target = if (isOn) activation?.previous ?: AudioFxPreset.neutral(current) else preset
        if (target.effects.isEarrapeEnabled && !hasSeenEarrapeWarning()) return false
        if (uiPlaybackSpeed != target.effects.speed) {
            routeSpeed(target.effects.speed)
        }

        effectsState = target.effects
        equalizerState = target.equalizer
        updateAudioFxPresetActivation(
            if (isOn) null else AudioFxPresetActivation(name, activation?.previous ?: current)
        )
        applyEqualizerAndSave()
        applyEffectsAndSave()
        ConnectManager.publish(connectSnapshot())
        return true
    }

    private fun clearModifiedAudioFxPreset() {
        val activation = audioFxPresetActivation ?: return
        if (audioFxPresets[activation.name] != currentAudioFxPreset.portable()) updateAudioFxPresetActivation(null)
    }

    private fun updateAudioFxPresetActivation(activation: AudioFxPresetActivation?) {
        audioFxPresetActivation = activation
        playerPrefs.saveAudioFxPresetActivation(activation)
    }

    fun disableEffects(fxIds: Collection<String>) {
        if (fxIds.isEmpty()) return
        var state = effectsState
        var changed = false
        if (fxIds.contains("equalizer") && equalizerState.isEnabled) {
            equalizerState = equalizerState.copy(isEnabled = false)
            applyEqualizerAndSave()
            ConnectManager.publish(connectSnapshot())
        }
        for (fxId in fxIds) {
            val updated = when (fxId) {
                "bass_boost" -> if (state.isBassBoostEnabled) state.copy(isBassBoostEnabled = false) else null
                "sub_octaver" -> if (state.isSubOctaverEnabled) state.copy(isSubOctaverEnabled = false) else null
                "tape_saturation" -> if (state.isTapeSaturationEnabled) state.copy(isTapeSaturationEnabled = false) else null
                "vocal_boost" -> if (state.isVocalBoostEnabled) state.copy(isVocalBoostEnabled = false) else null
                "vocal_remover" -> if (state.isVocalRemoverEnabled) state.copy(isVocalRemoverEnabled = false) else null
                "normalization" -> if (state.isNormalizationEnabled) state.copy(isNormalizationEnabled = false) else null
                "earrape" -> if (state.isEarrapeEnabled) state.copy(isEarrapeEnabled = false) else null
                "eight_d" -> if (state.is8DEnabled) state.copy(is8DEnabled = false) else null
                "super_wide" -> if (state.isSuperWideEnabled) state.copy(isSuperWideEnabled = false) else null
                "chorus" -> if (state.isChorusEnabled) state.copy(isChorusEnabled = false) else null
                "flanger" -> if (state.isFlangerEnabled) state.copy(isFlangerEnabled = false) else null
                "phaser" -> if (state.isPhaserEnabled) state.copy(isPhaserEnabled = false) else null
                "ping_pong" -> if (state.isPingPongDelayEnabled) state.copy(isPingPongDelayEnabled = false) else null
                "reverse_echo" -> if (state.isReverseEchoEnabled) state.copy(isReverseEchoEnabled = false) else null
                "reverb" -> if (state.isReverbEnabled) state.copy(isReverbEnabled = false) else null
                "shimmer_reverb" -> if (state.isShimmerReverbEnabled) state.copy(isShimmerReverbEnabled = false) else null
                "stadium" -> if (state.isStadiumEnabled) state.copy(isStadiumEnabled = false) else null
                "rotary_speaker" -> if (state.isRotarySpeakerEnabled) state.copy(isRotarySpeakerEnabled = false) else null
                "asmr_vocal" -> if (state.isAsmrVocalEnabled) state.copy(isAsmrVocalEnabled = false) else null
                "mono" -> if (state.isMonoEnabled) state.copy(isMonoEnabled = false) else null
                "rain" -> if (state.isRainEnabled) state.copy(isRainEnabled = false) else null
                "underwater" -> if (state.isUnderwaterEnabled) state.copy(isUnderwaterEnabled = false) else null
                "empty_mall" -> if (state.isEmptyMallEnabled) state.copy(isEmptyMallEnabled = false) else null
                "party_next_door" -> if (state.isPartyNextDoorEnabled) state.copy(isPartyNextDoorEnabled = false) else null
                "night_drive" -> if (state.isNightDriveEnabled) state.copy(isNightDriveEnabled = false) else null
                "muffled" -> if (state.isMuffledEnabled) state.copy(isMuffledEnabled = false) else null
                "cassette_walkman" -> if (state.isWalkmanEnabled) state.copy(isWalkmanEnabled = false) else null
                "vinyl_lofi" -> if (state.isVinylLoFiEnabled) state.copy(isVinylLoFiEnabled = false) else null
                "gramophone" -> if (state.isGramophoneEnabled) state.copy(isGramophoneEnabled = false) else null
                "vintage_mp3" -> if (state.isVintageMp3Enabled) state.copy(isVintageMp3Enabled = false) else null
                "chiptune" -> if (state.isChiptuneEnabled) state.copy(isChiptuneEnabled = false) else null
                "megaphone" -> if (state.isMegaphoneEnabled) state.copy(isMegaphoneEnabled = false) else null
                "robot_vocoder" -> if (state.isRobotVocoderEnabled) state.copy(isRobotVocoderEnabled = false) else null
                "trance_gate" -> if (state.isTranceGateEnabled) state.copy(isTranceGateEnabled = false) else null
                else -> null
            }
            if (updated != null) {
                state = updated
                changed = true
            }
        }
        if (changed) {
            effectsState = state
            applyEffectsAndSave()
            ConnectManager.publish(connectSnapshot())
        }
    }

    fun disableEffect(fxId: String) {
        disableEffects(listOf(fxId))
    }

    fun togglePinAudioFx(fxId: String): Boolean {
        val pinned = pinnedAudioFx
        updatePinnedAudioFx(if (fxId in pinned) pinned - fxId else pinned + fxId)
        return true
    }

    fun updatePinnedAudioFx(fxIds: List<String>) {
        storePinnedAudioFx(fxIds.filterNot(AudioFxPreset::isTileId).distinct())
    }

    private fun storePinnedAudioFx(fxIds: List<String>) {
        pinnedAudioFx = fxIds
        playerPrefs.setPinnedAudioFx(fxIds)
    }

    fun resetPinnedAudioFx() {
        updatePinnedAudioFx(PlayerPreferences.DEFAULT_PINNED_AUDIO_FX)
    }

    fun isAudioFxPinned(fxId: String): Boolean = pinnedAudioFx.contains(fxId)

    private fun applyEffectsAndSave() {
        clearModifiedAudioFxPreset()
        MusicManager.applyEffects(effectsState)
        pendingFxSaves.trySend(currentAudioFxPreset)
    }

    private fun applyEqualizerAndSave() {
        clearModifiedAudioFxPreset()
        effectsState = effectsState.copy(isEqualizerEnabled = equalizerState.isEnabled)
        MusicManager.applyEqualizer(equalizerState)
        pendingFxSaves.trySend(currentAudioFxPreset)
    }

    fun toggleEqualizer() {
        equalizerState = equalizerState.copy(isEnabled = !equalizerState.isEnabled)
        applyEqualizerAndSave()
    }

    fun setEqualizerBand(bandIndex: Int, gainDb: Float) {
        val currentGains = equalizerState.bandGainsDb.toMutableList()
        if (bandIndex in currentGains.indices) {
            currentGains[bandIndex] = gainDb.coerceIn(-12f, 12f)
            equalizerState = equalizerState.copy(
                isEnabled = true,
                bandGainsDb = currentGains,
                selectedPreset = "Custom",
                autoProfileId = null,
                autoProfileName = null,
                autoProfileSource = null,
                autoProfileDeviceKey = null,
                autoProfileDeviceName = null,
            )
            applyEqualizerAndSave()
        }
    }

    fun setEqualizerPreamp(preampDb: Float) {
        equalizerState = equalizerState.copy(
            isEnabled = true, preampDb = preampDb.coerceIn(-12f, 12f), selectedPreset = "Custom",
            autoProfileId = null, autoProfileName = null, autoProfileSource = null,
            autoProfileDeviceKey = null, autoProfileDeviceName = null,
        )
        applyEqualizerAndSave()
    }

    fun applyEqualizerPreset(preset: EqualizerPreset) {
        equalizerState = equalizerState.copy(
            bandGainsDb = preset.bandGainsDb,
            preampDb = preset.preampDb,
            selectedPreset = preset.name,
            autoProfileId = null,
            autoProfileName = null,
            autoProfileSource = null,
            autoProfileDeviceKey = null,
            autoProfileDeviceName = null,
        )
        applyEqualizerAndSave()
    }

    fun resetEqualizer() {
        applyEqualizerPreset(EqualizerPresets.Flat)
    }

    private var lastAutoEqDeviceKey: String? = null

    fun applyAutoEqProfile(
        data: com.alananasss.kittytune.data.audio.AutoEqProfileData,
        device: com.alananasss.kittytune.data.audio.ConnectedHeadphone?,
    ) {
        equalizerState = equalizerState.copy(
            isEnabled = true,
            bandGainsDb = data.gainsDb,
            preampDb = data.preampDb,
            selectedPreset = data.profile.name,
            autoProfileId = data.profile.id,
            autoProfileName = data.profile.name,
            autoProfileSource = data.profile.attribution,
            autoProfileDeviceKey = device?.key,
            autoProfileDeviceName = device?.name,
        )
        applyEqualizerAndSave()
        if (device != null) {
            playerPrefs.saveEqProfileForDevice(
                com.alananasss.kittytune.data.audio.SavedEqProfile(
                    profileId = data.profile.id,
                    profileName = data.profile.name,
                    source = data.profile.attribution,
                    deviceKey = device.key,
                    deviceName = device.name,
                    gainsDb = data.gainsDb,
                    preampDb = data.preampDb,
                )
            )
        }
    }

    fun removeAutoEqProfile(deviceKey: String? = null) {
        val key = deviceKey ?: equalizerState.autoProfileDeviceKey
        if (!key.isNullOrBlank()) playerPrefs.clearSavedEqProfileForDevice(key)
        applyEqualizerPreset(EqualizerPresets.Flat)
    }

    fun setAutoEqAutoApply(enabled: Boolean) {
        playerPrefs.setAutoEqAutoApply(enabled)
        if (enabled) {
            lastAutoEqDeviceKey = null
            maybeRestoreAutoEq(
                com.alananasss.kittytune.data.audio.HeadphoneDetector.device.value
            )
        }
    }

    private fun maybeRestoreAutoEq(device: com.alananasss.kittytune.data.audio.ConnectedHeadphone?) {
        if (device == null) {
            lastAutoEqDeviceKey = null
            return
        }
        if (device.key == lastAutoEqDeviceKey) return
        lastAutoEqDeviceKey = device.key
        if (!playerPrefs.getAutoEqAutoApply()) return
        val saved = playerPrefs.getSavedEqProfileForDevice(device.key) ?: return
        if (equalizerState.isEnabled &&
            equalizerState.autoProfileId == saved.profileId &&
            equalizerState.autoProfileDeviceKey == device.key
        ) return
        equalizerState = equalizerState.copy(
            isEnabled = true,
            bandGainsDb = saved.gainsDb,
            preampDb = saved.preampDb,
            selectedPreset = saved.profileName,
            autoProfileId = saved.profileId,
            autoProfileName = saved.profileName,
            autoProfileSource = saved.source,
            autoProfileDeviceKey = device.key,
            autoProfileDeviceName = device.name,
        )
        applyEqualizerAndSave()
        emitUiEvent(getString(R.string.equalizer_auto_restored, saved.profileName))
    }

    fun loadSocialProof(specificTrack: Track? = null) {
        val t = specificTrack ?: trackForMenu ?: selectedTrackForSheet ?: currentTrack ?: return
        val trackId = t.id
        if (trackId <= 0 || t.source == "youtube") {
            socialLikers = emptyList()
            return
        }
        val cached = com.alananasss.kittytune.data.SocialProofRepository.getLikersForTrack(trackId)
        if (cached != null) {
            socialProofTrackId = trackId
            socialLikers = cached
            isSocialLikersLoading = false
            return
        }
        if (socialProofTrackId == trackId && socialLikers.isNotEmpty()) return
        socialProofTrackId = trackId
        viewModelScope.launch(Dispatchers.IO) {
            try {
                isSocialLikersLoading = true
                val trackUrn = "soundcloud:tracks:$trackId"
                val query = """
                    query RelatedLikersForTracks(${'$'}input: AllTracksInput!) {
                        allTracks(allTracksInput: ${'$'}input) {
                           urn
                           relatedLikers {
                             users {
                               urn
                               permalink
                               username
                               avatarUrl
                               firstName
                               lastName
                               city
                               country
                               countryCode
                               tracksCount
                               playlistCount
                               followersCount
                               followingsCount
                               verified
                               isPro
                               description
                               userAvatarUrlTemplate
                               visualUrlTemplate
                               stationUrns
                               createdAt
                               badges
                             }
                           }
                        }
                    }
                """.trimIndent()
                val request = RelatedLikersRequest(
                    query = query,
                    variables = RelatedLikersVariables(
                        input = RelatedLikersInput(
                            trackKeys = listOf(RelatedLikersTrackKey(urn = trackUrn))
                        )
                    )
                )
                val response = api.getRelatedLikersGraphQL(request)
                val myId = try {
                    api.getMePreferMobile().id
                } catch (e: Exception) {
                    0L
                }
                val myUrn = if (myId > 0) "soundcloud:users:$myId" else ""
                val apiUsers = response.data?.allTracks
                    ?.flatMap { it.relatedLikers?.users.orEmpty() }
                    ?.filter { !it.urn.isNullOrEmpty() && it.urn != myUrn }
                    .orEmpty()

                val mapped = apiUsers.mapNotNull { u ->
                    val userId = u.urn?.substringAfterLast(':')?.toLongOrNull() ?: 0L
                    if (userId > 0 && !u.username.isNullOrEmpty()) {
                        User(
                            id = userId,
                            username = u.username,
                            avatarUrl = u.avatarUrl,
                            verified = u.verified ?: false,
                            urn = u.urn
                        )
                    } else null
                }
                com.alananasss.kittytune.data.SocialProofRepository.putLikersForTrack(trackId, mapped)
                withContext(Dispatchers.Main) {
                    socialLikers = mapped
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    socialLikers = emptyList()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isSocialLikersLoading = false
                }
            }
        }
    }

    fun showTrackOptions(track: Track, playlistContextId: Long? = null, fromPlayer: Boolean = false, queueIndex: Int? = null) {
        trackForMenu = track
        menuContextPlaylistId = playlistContextId
        menuContextQueueIndex = queueIndex
        isMenuContextFromPlayer = fromPlayer
        loadSocialProof(track)
        showMenuSheet = true
    }

    fun showPlaylistOptions(playlist: Playlist) {
        playlistForMenu = playlist
        showPlaylistOptionsSheet = true
    }

    fun dismissPlaylistOptions() {
        showPlaylistOptionsSheet = false
    }

    fun prepareBulkAdd(tracks: List<Track>) {
        tracksToAddInBulk = tracks
        trackForMenu = null
        targetPlaylistForBulkAdd = null
        showAddToPlaylistSheet = true
    }

    fun selectTargetPlaylistForBulk(playlist: LocalPlaylist) {
        targetPlaylistForBulkAdd = playlist
    }

    fun clearTargetPlaylistForBulk() {
        targetPlaylistForBulkAdd = null
    }

    fun createTargetPlaylistForBulk(name: String, onCreated: (LocalPlaylist) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = DownloadManager.createUserPlaylist(name)
            val newLocal = LocalPlaylist(
                id = id,
                title = name,
                artist = "",
                artworkUrl = "",
                trackCount = 0,
                isUserCreated = true
            )
            withContext(Dispatchers.Main) {
                userPlaylists.add(0, newLocal)
                targetPlaylistForBulkAdd = newLocal
                onCreated(newLocal)
            }
        }
    }

    private fun rememberLastUsedPlaylist(playlistId: Long, playlistTitle: String?) {
        val title = playlistTitle?.takeIf { it.isNotBlank() }
            ?: userPlaylists.firstOrNull { it.id == playlistId }?.title
        playerPrefs.setLastUsedPlaylist(playlistId, title)
        if (title != null) quickAddPlaylist.remember(playlistId, title, accountForQuickAdd)
    }

    private val accountForQuickAdd: Long
        get() = if (TokenManager(context).isGuestMode()) 0L else currentUserId

    fun startAddToPlaylist(track: Track) {
        showMenuSheet = false
        val target = quickAddPlaylist.current(accountForQuickAdd)
            ?.takeIf { it.id !in DownloadManager.deletedPlaylistIds.value }
        if (target != null) {
            val title = userPlaylists.firstOrNull { it.id == target.id }?.title ?: target.title
            addToPlaylist(target.id, track, title)
        } else {
            askPlaylistFor(track)
        }
    }

    private fun askPlaylistFor(track: Track) {
        tracksToAddInBulk = null
        targetPlaylistForBulkAdd = null
        trackForMenu = track
        showAddToPlaylistSheet = true
    }

    fun addToPlaylist(playlistId: Long, track: Track, playlistTitle: String) {
        val moved = noticeToMove?.takeIf { it.track.id == track.id }
        showAddToPlaylistSheet = false
        rememberLastUsedPlaylist(playlistId, playlistTitle)
        viewModelScope.launch {
            if (moved?.playlistId == playlistId) return@launch
            val alreadyThere = DownloadManager.isTrackInPlaylist(playlistId, track.id)
            val added = DownloadManager.addTrackToPlaylist(playlistId, track)
            val notice = PlaylistAddNotice(track, playlistId, playlistTitle, alreadyThere, ++playlistAddCount, added)
            trackRemovalNotice = null
            playlistAddNotice = notice
            launch {
                kotlinx.coroutines.delay(PLAYLIST_ADD_NOTICE_MS)
                hidePlaylistAddNotice(notice)
            }
            if (moved != null) launch { undoPlaylistAdd(moved) }
            if (track.id !in added.await() && playlistAddNotice == notice) {
                playlistAddNotice = notice.copy(alreadyThere = true)
            }
        }
    }

    private suspend fun undoPlaylistAdd(notice: PlaylistAddNotice) {
        if (notice.track.id in notice.added.await()) {
            DownloadManager.removeTrackFromPlaylist(notice.playlistId, notice.track.id)
        }
    }

    fun changePlaylistOfNotice() {
        val notice = playlistAddNotice ?: return
        playlistAddNotice = null
        askPlaylistFor(notice.track)
        noticeToMove = notice
    }

    fun hidePlaylistAddNotice(notice: PlaylistAddNotice) {
        if (playlistAddNotice?.number == notice.number) playlistAddNotice = null
    }

    private fun stopQuickAdding(playlistId: Long) {
        quickAddPlaylist.forget(playlistId)
        if (playlistAddNotice?.playlistId == playlistId) playlistAddNotice = null
    }

    fun removeFromPlaylist(playlistId: Long, track: Track, syncToCloud: Boolean = true) {
        playlistAddNotice = null
        val removal = DownloadManager.removeTrackFromPlaylist(playlistId, track.id, syncToCloud)
        val notice = com.alananasss.kittytune.data.TrackRemovalNotice(track, removal, ++trackRemovalCount)
        trackRemovalNotice = notice
        viewModelScope.launch {
            kotlinx.coroutines.delay(PLAYLIST_ADD_NOTICE_MS)
            hideTrackRemovalNotice(notice)
        }
    }

    fun undoTrackRemoval() {
        val notice = trackRemovalNotice ?: return
        trackRemovalNotice = null
        DownloadManager.undoTrackRemoval(notice.removal, notice.track)
    }

    fun hideTrackRemovalNotice(notice: com.alananasss.kittytune.data.TrackRemovalNotice) {
        if (trackRemovalNotice?.number == notice.number) trackRemovalNotice = null
    }

    fun addTracksToPlaylist(playlistId: Long, tracks: List<Track>, playlistTitle: String? = null) {
        rememberLastUsedPlaylist(playlistId, playlistTitle)
        DownloadManager.addTracksToPlaylistBulk(playlistId, tracks)
        viewModelScope.launch {
            showAddToPlaylistSheet = false
            targetPlaylistForBulkAdd = null
            tracksToAddInBulk = null
            val msg = if (!playlistTitle.isNullOrBlank()) {
                getQuantityString(R.plurals.tracks_added_to_playlist_success, tracks.size, tracks.size, playlistTitle)
            } else {
                getString(R.string.success_generic)
            }
            emitUiEvent(msg)
            AchievementManager.increment("playlist_creator")
            AchievementManager.increment("playlist_god")
        }
    }

    fun createAndAddToPlaylist(name: String, track: Track) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { DownloadManager.createUserPlaylist(name) }
            addToPlaylist(id, track, name)
            AchievementManager.increment("playlist_creator")
        }
    }

    fun createAndAddTracksToPlaylist(name: String, tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = DownloadManager.createUserPlaylist(name)
            DownloadManager.addTracksToPlaylistBulk(id, tracks)
            rememberLastUsedPlaylist(id, name)
            withContext(Dispatchers.Main) {
                showAddToPlaylistSheet = false
                targetPlaylistForBulkAdd = null
                tracksToAddInBulk = null
                emitUiEvent(getQuantityString(R.plurals.tracks_added_to_playlist_success, tracks.size, tracks.size, name))
                AchievementManager.increment("playlist_creator")
                AchievementManager.increment("playlist_god")
            }
        }
    }

    fun removeFromContextPlaylist(playlistId: Long, track: Track) {
        if (!PlayerPreferences(context).getTrackRemovalMethod().isRemovalAllowed) {
            showMenuSheet = false
            return
        }
        if (playlistId == -2L) {
            DownloadManager.deleteTrack(track.id)
        } else if (playlistId == -1L) {
            LikeRepository.removeLike(track.id)
        } else {
            val syncToCloud =
                playlistId > 0 && currentContext?.navigationId?.startsWith("downloaded_section:") != true && currentContext?.navigationId != "downloads"
            removeFromPlaylist(playlistId, track, syncToCloud)
            showMenuSheet = false
            return
        }
        showMenuSheet = false
        emitUiEvent(getString(R.string.success_generic))
    }

    fun addToQueue(tracks: List<Track>) {
        if (!applyingConnectCommand && ConnectManager.selectedDevice.value != null && tracks.isNotEmpty()) {
            ConnectManager.command(ConnectManager.selectedDevice.value!!, "append", state = PlaybackSnapshot(
                SyncLog.deviceId, System.currentTimeMillis(), tracks, 0, 0, false, false, "NONE"))
            return
        }

        val cleanTracks = BlockManager.filterBlocked(tracks)
        if (cleanTracks.isEmpty()) return

        val uniqueTracks = cleanTracks.map { it.copy() }

        _queue.addAll(uniqueTracks)
        _originalQueue.addAll(uniqueTracks)
        updateQueueState()
        refreshPreloadedNext()
        saveStateAsync(saveQueue = true)
        emitUiEvent(getString(R.string.menu_add_queue))
    }

    fun downloadTrack(track: Track) {
        if (DownloadManager.isTrackDownloading(track.id)) return
        com.alananasss.kittytune.audio.haptics.HapticUtil.performConfirmHaptic(context)
        DownloadManager.downloadTrack(track); AchievementManager.increment(
            "download_1000"
        )
    }

    internal fun emitUiEvent(msg: String) {
        viewModelScope.launch { _uiEvent.emit(msg) }
    }


    private fun connectVolume(): Float {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        return audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() /
            audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    private var connectQueueSource: List<*>? = null
    private var connectQueueSourceSize = -1
    private var connectQueueCopy: List<Track> = emptyList()
    private fun connectQueueCopy(): List<Track> {
        val raw = queueState as? List<*> ?: return emptyList()
        if (raw !== connectQueueSource || raw.size != connectQueueSourceSize) {
            connectQueueCopy = raw.filterIsInstance<Track>()
            connectQueueSource = raw
            connectQueueSourceSize = raw.size
        }
        return connectQueueCopy
    }

    private fun connectSnapshot(): PlaybackSnapshot? {
        val safeQueue = connectQueueCopy()
        if (safeQueue.isEmpty() || currentQueueIndex !in safeQueue.indices) return null
        val track = safeQueue[currentQueueIndex]
        return PlaybackSnapshot(
            SyncLog.deviceId, System.currentTimeMillis(), safeQueue,
            currentQueueIndex, currentPosition.coerceAtLeast(0L), isPlaying, shuffleEnabled, repeatMode.name,
            volume = connectVolume(), isLiked = isLiked, isYourMixActive = isYourMixActive,
            speed = effectsState.speed,
            pitchEnabled = effectsState.isPitchEnabled,
            fixedPitch = effectsState.fixedPitch,
            sleepTimerRemainingMs = sleepTimerRemainingMs.takeIf { isSleepTimerActive && !sleepTimerEndOfTrack },
            sleepTimerEndOfTrack = sleepTimerEndOfTrack.takeIf { isSleepTimerActive },
            durationMs = duration.takeIf { it > 0L && track.playbackKey() == currentTrack?.playbackKey() },
            aiVerdict = aiVerdictFor(track),
        )
    }

    private suspend fun handleConnectCommand(command: ConnectMessage) {
        require(SyncPlayback.enabled) { "Playback sync is disabled" }
        applyingConnectCommand = true
        ConnectManager.activateLocalRenderer()
        try {
        SyncPlayback.claimLocal()
        when (command.action) {
            "play" -> { if (!isPlaying) togglePlayPause() }
            "pause" -> pause()
            "next" -> playNext(manual = true)
            "previous" -> smartPrevious()
            "volume" -> {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,
                    (max * command.value.coerceIn(0, 1000) / 1000f).roundToInt(), 0)
            }
            "seek" -> seekTo(command.value.coerceAtLeast(0L))
            "shuffle" -> if (shuffleEnabled != (command.value == 1L)) toggleShuffle()
            "repeat" -> {
                val target = when (command.value) { 0L -> RepeatMode.NONE; 1L -> RepeatMode.ALL; 2L -> RepeatMode.ONE; else -> error("Invalid repeat mode") }
                repeatMode = target
                applyRepeatMode()
            }
            "like" -> {
                val shouldLike = command.value == 1L
                val t = currentTrack ?: uiCurrentTrack
                if (t != null && isLiked != shouldLike) {
                    isLiked = shouldLike
                    if (shouldLike) {
                        LikeRepository.addLike(t)
                        com.alananasss.kittytune.data.wave.WaveFeedback.onLiked(t)
                        if (isMyWaveActive) waveEvent(t, com.alananasss.kittytune.data.wave.WaveTaste.Event.LIKED)
                        AchievementManager.increment("liker_50")
                        AchievementManager.increment("liker_1000")
                        AchievementManager.increment("liker_5000")
                    } else {
                        LikeRepository.removeLike(t.id)
                    }
                    ConnectManager.publish(connectSnapshot())
                }
            }
            "dislike" -> {
                dislikeCurrentTrackInMix()
                ConnectManager.publish(connectSnapshot())
            }
            "pitch" -> {
                require(command.value in 500L..2000L)
                changePitch(command.value / 1000f)
            }
            "pitch_enabled" -> togglePitchEnabled(command.value == 1L)
            "pitch_link" -> linkPitch(command.value == 1L)
            "pitch_reset" -> resetSpeedAndPitch()
            "speed" -> {
                val exact = command.value2.takeIf { it in 250L..3000L && kotlin.math.abs(it / 10f - command.value) <= 0.51f }
                val speed = exact?.let { it / 1000f } ?: (command.value / 100f).coerceIn(0.25f, 3f)
                setExactSpeed(speed)
                ConnectManager.publish(connectSnapshot())
            }
            "sleep_timer" -> {
                when (command.value) {
                    0L -> cancelSleepTimer()
                    -1L -> startSleepTimerEndOfTrack()
                    else -> if (command.value > 0L) startSleepTimer(command.value)
                }
                ConnectManager.publish(connectSnapshot())
            }
            "queue", "remove", "queue_next" -> {
                val state = connectSnapshot() ?: error("Queue is empty")
                require(command.value in state.queue.indices.map { it.toLong() }) { "Invalid queue item" }
                val index = command.value.toInt()
                when (command.action) {
                    "queue" -> skipToQueueItem(index)
                    "queue_next" -> playQueueItemNext(index)
                    else -> {
                        require(index != currentQueueIndex) { "Cannot remove the playing track" }
                        removeTrackFromQueue(index)
                    }
                }
            }
            "move" -> {
                val state = connectSnapshot() ?: error("Queue is empty")
                require(command.value in 0L until state.queue.size.toLong() && command.value2 in 0L until state.queue.size.toLong())
                moveQueueItem(command.value.toInt(), command.value2.toInt())
            }
            "append", "insert_next" -> {
                val tracks = command.state?.queue ?: error("No tracks")
                require(tracks.size in 1..com.alananasss.kittytune.data.sync.ConnectQueueParts.MAX_TRACKS && tracks.none { it.source == "local" })
                if (command.action == "insert_next") {
                    val playable = BlockManager.filterBlocked(tracks)
                    require(playable.isNotEmpty()) { "No playable tracks" }
                    insertNextLocally(playable)
                } else {
                    addToQueue(tracks)
                }
            }
            "transfer" -> {
                ConnectManager.selectDevice(null)
                val remote = requireNotNull(command.state) { "No playback state" }
                require(remote.queue.size in 1..com.alananasss.kittytune.data.sync.ConnectQueueParts.MAX_TRACKS && remote.currentIndex in remote.queue.indices) { "Invalid queue" }
                require(remote.positionMs >= 0 && remote.repeatMode in listOf("NONE", "ALL", "ONE")) { "Invalid playback state" }
                val track = remote.queue[remote.currentIndex]
                require(track.source != "local") { "Local files are unavailable on another device" }
                require(!BlockManager.isBlocked(track)) { "Track is blocked" }
                rememberAiVerdict(track, remote.aiVerdict)
                val portable = remote.queue.filter { it.source != "local" }
                val index = filteredQueueIndex(remote.queue, remote.currentIndex) { it.source != "local" }
                require(index >= 0)
                shuffleEnabled = false
                pendingSeekPosition = remote.positionMs
                sessionSuperseded = true
                playPlaylist(portable, index, maintainPlayerState = true, autoPlay = remote.isPlaying)
                currentPosition = remote.positionMs
                shuffleEnabled = remote.shuffleEnabled
                repeatMode = RepeatMode.valueOf(remote.repeatMode)
                applyRepeatMode()
                kotlinx.coroutines.withTimeout(20_000) {
                    while (player.playbackState != Player.STATE_READY ||
                        player.currentMediaItem?.mediaId?.removePrefix("yt_") != track.id.toString()) {
                        player.playerError?.let { throw IllegalStateException("Unable to prepare this track", it) }
                        kotlinx.coroutines.delay(100)
                    }
                }
                player.seekTo(remote.positionMs)
                currentPosition = remote.positionMs
            }
            else -> error("Unknown player command")
        }
        saveStateAsync(saveQueue = true)
        } finally { applyingConnectCommand = false }
    }

    private fun saveStateAsync(saveQueue: Boolean = false, savePositionOnly: Boolean = false) {
        if (isRestoringSession) return
        try { ConnectManager.publish(connectSnapshot()) } catch (_: Throwable) {}
        if (syncPlaybackReady && SyncPlayback.enabled && ConnectManager.selectedDevice.value == null) {
            val q = connectQueueCopy()
            val currentId = currentTrack?.id
            val index = resolveQueueIndex(q, currentId, currentQueueIndex)
            if (index >= 0) {
                val position = currentPosition
                val playing = isPlaying
                val shuffle = shuffleEnabled
                val repeat = repeatMode.name
                val liked = isLiked
                val mix = isYourMixActive
                val spd = effectsState.speed
                val timerMs = sleepTimerRemainingMs.takeIf { isSleepTimerActive && !sleepTimerEndOfTrack }
                val timerEnd = sleepTimerEndOfTrack.takeIf { isSleepTimerActive }
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        if (ConnectManager.selectedDevice.value == null) {
                            SyncPlayback.publish(q, index, position, playing, shuffle, repeat, liked, mix, spd, timerMs, timerEnd)
                        }
                    } catch (_: Throwable) {}
                }
            }
        }
        val t = currentTrack
        val p = currentPosition
        val c = currentContext
        val s = shuffleEnabled
        val r = repeatMode
        if (savePositionOnly) {
            viewModelScope.launch(Dispatchers.IO) { try { playerPrefs.savePosition(p) } catch (_: Throwable) {} }
            return
        }
        saveQueueJob?.cancel()
        saveQueueJob = viewModelScope.launch(Dispatchers.Main) {
            delay(500.milliseconds)
            val freshT = currentTrack
            val freshP = currentPosition
            val freshC = currentContext
            val freshS = shuffleEnabled
            val freshR = repeatMode
            val freshIndex = currentQueueIndex
            val queueSnapshot = _queue.iterator()
            withContext(Dispatchers.IO) {
                try {
                    playerPrefs.savePlaybackState(freshT, freshP, queueSnapshot.asSequence().toList(), freshC, freshS, freshR, freshIndex)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun startProgressUpdate() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            val tokenManager = TokenManager(context)
            val isGuest = tokenManager.isGuestMode()
            var lastSaveTime = System.currentTimeMillis()
            var lastAutomixCheckTime = 0L
            var lastPlayTimeCreditAt = System.currentTimeMillis()
            var prefsReadAt = 0L
            var crossfadeEnabledCached = false
            var automixEnabledCached = false
            var crossfadeMsCached = 0L
            var gaplessCached = false
            var mixModeNavId: String? = null
            var playlistMixModeCached: Boolean? = null
            var endOfTrackStallTicks = 0
            while (isActive && isPlaying) {
                try {
                    if (!isScrubbing && !isLoading) {
                        currentPosition = MusicManager.player.currentPosition.coerceAtLeast(0L)
                        com.alananasss.kittytune.audio.haptics.PlayerHapticManager
                            .getInstance(context).onAudiblePosition(currentPosition)
                        ensureListenSession()
                        listenSession?.onPosition(currentPosition)
                        SoundCloudTelemetryTracker.onProgressUpdate(currentPosition)
                        notePlaybackHealthy(currentPosition)

                        val now = System.currentTimeMillis()
                        if (now - lastSaveTime > 5000L) {
                            lastSaveTime = now
                            saveStateAsync(savePositionOnly = true)
                        }

                        val navId = currentContext?.navigationId
                        if (now - prefsReadAt > 1000L || mixModeNavId != navId) {
                            prefsReadAt = now
                            crossfadeEnabledCached = playerPrefs.getCrossfadeEnabled()
                            automixEnabledCached = playerPrefs.getAutomixEnabled()
                            crossfadeMsCached = playerPrefs.getCrossfadeDuration() * 1000L
                            gaplessCached = playerPrefs.getCrossfadeGapless()
                            mixModeNavId = navId
                            playlistMixModeCached = navId?.let {
                                runCatching {
                                    com.alananasss.kittytune.audio.automix.TransitionStore
                                        .isMixModeEnabledAny(context, it)
                                }.getOrNull()
                            }
                        }
                        val bitPerfectNow = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()
                        val crossfadeEnabled = crossfadeEnabledCached && !bitPerfectNow && !lyricsEditorHold
                        val automixEnabled = (playlistMixModeCached ?: automixEnabledCached) && !bitPerfectNow && !lyricsEditorHold
                        val crossfadeMs = crossfadeMsCached
                        val exoDur = if (MusicManager.player.duration > 0) MusicManager.player.duration else 0L
                        val trackDur = currentTrack?.actualDurationMs ?: 0L
                        if (exoDur > 45_000L && trackDur <= 45_000L) {
                            healSnippetDurationIfNeeded(exoDur)
                        }
                        val dur = if (exoDur > 0L) exoDur else trackDur
                        val editorHoldsTheDecks = isTransitionEditorActive
                        if (!editorHoldsTheDecks && !bitPerfectNow) {
                            djFlowController.onPositionUpdated(currentPosition, dur)
                        }

                        val currTrack = currentTrack
                        val nextIdx = if (repeatMode == RepeatMode.ONE) currentQueueIndex else currentQueueIndex + 1
                        val nextTrack = if (nextIdx in _queue.indices) _queue[nextIdx] else if (repeatMode == RepeatMode.ALL && _queue.isNotEmpty()) _queue[0] else null

                        val isDjFlowActive = djFlowController.flowState.value.isActive && !bitPerfectNow
                        val suppressMixForMode = sleepTimerEndOfTrack || repeatMode == RepeatMode.ONE
                        val albumSequentialBypass = !automixEnabled && !isDjFlowActive
                        val isGaplessAlbum = albumSequentialBypass && gaplessCached && currTrack != null && nextTrack != null && run {
                            val currAlbum = currTrack.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                                ?: currTrack.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
                                ?: currTrack.publisherMetadata?.albumId?.takeIf { it.isNotBlank() }
                            val nextAlbum = nextTrack.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                                ?: nextTrack.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
                                ?: nextTrack.publisherMetadata?.albumId?.takeIf { it.isNotBlank() }
                            currAlbum != null && currAlbum == nextAlbum
                        }

                        if (!editorHoldsTheDecks && !suppressMixForMode && (automixEnabled || isDjFlowActive) && currTrack != null) {
                            if (now - lastAutomixCheckTime > 2000L && !MusicManager.isTransitionRunning() &&
                                !MusicManager.isCrossfadingOut
                            ) {
                                lastAutomixCheckTime = now
                                com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(currTrack, com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.IMMEDIATE)
                                if (nextTrack != null) {
                                    if (nextTrack.id != currTrack.id) {
                                        com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(nextTrack, com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.IMMEDIATE)
                                    }
                                    val remainingMs = if (dur > 0L) (dur - currentPosition).coerceAtLeast(0L) else 0L
                                    if (remainingMs < 150_000L) {
                                        val lookaheadTrack1 = _queue.getOrNull(currentQueueIndex + 2)
                                        if (lookaheadTrack1 != null) {
                                            com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(lookaheadTrack1, com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.LOOKAHEAD)
                                        }
                                        val lookaheadTrack2 = _queue.getOrNull(currentQueueIndex + 3)
                                        if (lookaheadTrack2 != null) {
                                            com.alananasss.kittytune.audio.automix.AutomixManager.maybeAnalyzeBeat(lookaheadTrack2, com.alananasss.kittytune.audio.automix.BeatAnalysisPriority.LOOKAHEAD)
                                        }
                                    }
                                    if (isGaplessAlbum) {
                                        com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                                    } else if (dur > 0L) {
                                        val configChanged = MusicManager.invalidatePrebufferIfConfigChanged()
                                        val activePlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                                        val planMatchesPair = activePlan != null &&
                                            activePlan.currentId == currTrack.id.toString() &&
                                            activePlan.nextId == nextTrack.id.toString()
                                        val planCommitted = !configChanged && planMatchesPair && (
                                            MusicManager.isPrebuffered(nextTrack) ||
                                                (activePlan!!.triggerTimeMs - currentPosition) in -500L..com.alananasss.kittytune.audio.automix.AutomixManager.PLAN_COMMIT_LOCK_MS
                                            )
                                        if (!planCommitted) {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                                com.alananasss.kittytune.audio.automix.AutomixManager.computeAutomixPlan(currTrack, nextTrack, currentPosition, dur, playerPrefs, currentContext?.navigationId)
                                            }
                                        }
                                    }
                                }
                            }

                            val plan = if (isGaplessAlbum) null else com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                            if (plan != null && dur > 0L) {
                                val triggerTime = if (plan.anchorIsHandPlaced ||
                                    com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isChorusDropModeEnabled()
                                ) {
                                    plan.triggerTimeMs
                                } else {
                                    holdMixForLyrics(plan, dur)
                                }
                                com.alananasss.kittytune.audio.automix.AutomixManager.setHeldTriggerTime(
                                    triggerTime.takeIf { it != plan.triggerTimeMs }
                                )
                                val remainingToTrigger = triggerTime - currentPosition
                                val outBpm = com.alananasss.kittytune.audio.automix.AutomixManager.automixDebugInfo.value?.outBpm ?: 0f
                                if (outBpm > 0f) {
                                    val periodMs = 60000f / outBpm
                                    val beatsLeft = kotlin.math.ceil(remainingToTrigger / periodMs).toInt()
                                    if (!MusicManager.isCrossfadingOut && beatsLeft in 1..16) {
                                        com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(beatsLeft)
                                    } else {
                                        com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
                                    }
                                }

                                if (nextTrack != null && remainingToTrigger in 1000L..19500L && !MusicManager.isCrossfadingOut && !MusicManager.isPrebuffered(nextTrack)) {
                                    triggerPrebuffer(nextTrack, plan)
                                }
                                if (nextTrack != null && remainingToTrigger in 1L..2_700L &&
                                    !MusicManager.isCrossfadingOut && MusicManager.isPrebuffered(nextTrack)
                                ) {
                                    MusicManager.beginSilentPreroll(nextTrack, plan, triggerTime)
                                } else if (remainingToTrigger > 3_000L) {
                                    MusicManager.cancelSilentPreroll()
                                }

                                val settledAfterSeek = System.currentTimeMillis() - lastSeekTimestamp > MIX_AFTER_SEEK_MS
                                if (currentPosition >= triggerTime && settledAfterSeek && !MusicManager.isCrossfadingOut) {
                                    MusicManager.beginCrossfadeRequest()
                                    com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
                                    com.alananasss.kittytune.audio.automix.AutomixManager.setHeldTriggerTime(null)
                                    playNext(manual = false, isCrossfade = true)
                                }
                            } else if (!isGaplessAlbum && (crossfadeEnabled || automixEnabled || isDjFlowActive) && dur > 0L) {
                                handleFallbackCrossfadeTick(
                                    currTrack = currTrack,
                                    nextTrack = nextTrack,
                                    dur = dur,
                                    crossfadeMs = crossfadeMs,
                                    automixOrDjActive = automixEnabled || isDjFlowActive,
                                )
                            } else {
                                com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
                            }
                        } else if (!suppressMixForMode && !isGaplessAlbum && (crossfadeEnabled || automixEnabled || isDjFlowActive) && dur > 0L) {
                            handleFallbackCrossfadeTick(
                                currTrack = currTrack,
                                nextTrack = nextTrack,
                                dur = dur,
                                crossfadeMs = crossfadeMs,
                                automixOrDjActive = automixEnabled || isDjFlowActive,
                            )
                        } else {
                            com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
                        }

                        if (dur > 2000L && currentPosition >= (dur - 100L)) {
                            if (!MusicManager.isTransitionRunning() && trackInitJob?.isActive != true && playJob?.isActive != true) {
                                endOfTrackStallTicks++
                                val threshold = if (djFlowController.flowState.value.isActive && (isDjBeatUiVisible || showDjDebugSheet)) 30 else 5
                                if (endOfTrackStallTicks >= threshold) {
                                    Log.w("PlayerViewModel", "Detected end-of-track EOS stall ($currentPosition / $dur ms). Forcing queue advance.")
                                    endOfTrackStallTicks = 0
                                    MusicManager.cancelCrossfade()
                                    playNext(manual = false, isCrossfade = false)
                                }
                            } else {
                                endOfTrackStallTicks = 0
                            }
                        } else {
                            endOfTrackStallTicks = 0
                        }
                    }
                    val sinceCredit = System.currentTimeMillis() - lastPlayTimeCreditAt
                    if (sinceCredit >= 1000L) {
                        val seconds = (sinceCredit / 1000L).toInt()
                        lastPlayTimeCreditAt += seconds * 1000L
                        AchievementManager.addPlayTime(seconds, isGuest, effectsState.speed)
                        if (effectsState.isBassBoostEnabled || effectsState.isEarrapeEnabled) {
                            AchievementManager.increment("bass_addict", seconds)
                        }
                    }

                } catch (_: Exception) {
                }
                val durForDelay = if (MusicManager.player.duration > 0) MusicManager.player.duration else duration
                val isDjActive = djFlowController.flowState.value.isActive
                val sleepTime = if (isDjActive && (isDjBeatUiVisible || showDjDebugSheet)) {
                    40L
                } else if (isDjActive) {
                    250L
                } else if (durForDelay > 0 && (durForDelay - currentPosition) < 25000L) {
                    200L
                } else {
                    val activePlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                    val planTrig = activePlan?.let { pl ->
                        if (pl.anchorIsHandPlaced || durForDelay <= 0L) pl.triggerTimeMs
                        else holdMixForLyrics(pl, durForDelay)
                    }
                    val toPlanTrigger = if (planTrig != null) planTrig - currentPosition else Long.MAX_VALUE
                    when {
                        toPlanTrigger in -500L..3_000L -> 20L
                        durForDelay > 0 && (durForDelay - currentPosition) < 25000L -> 200L
                        else -> 500L
                    }
                }
                delay(sleepTime)
            }
        }
    }

    private fun handleFallbackCrossfadeTick(
        currTrack: Track?,
        nextTrack: Track?,
        dur: Long,
        crossfadeMs: Long,
        automixOrDjActive: Boolean,
    ) {
        val pairMs = pairTransitionOverrideMs(currTrack, nextTrack)
        if (pairMs == null && currTrack != null && nextTrack != null &&
            com.alananasss.kittytune.audio.automix.AutomixManager.isPairRefused(
                currTrack.id.toString(),
                nextTrack.id.toString(),
            )
        ) {
            com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
            return
        }
        val safeFallbackMs = if (crossfadeMs > 0L) crossfadeMs
            else if (automixOrDjActive) 4_000L else 0L
        val triggerCrossfadeMs = pairMs ?: safeFallbackMs
        val remainingToCrossfade = (dur - triggerCrossfadeMs) - currentPosition
        if (nextTrack != null && remainingToCrossfade in 1000L..12000L &&
            !MusicManager.isCrossfadingOut && !MusicManager.isPrebuffered(nextTrack)
        ) {
            triggerPrebuffer(nextTrack, null)
        }
        if (currentPosition >= (dur - triggerCrossfadeMs) && !MusicManager.isCrossfadingOut) {
            stagePairTransitionStyle(currTrack, nextTrack)
            com.alananasss.kittytune.audio.automix.AutomixManager.setMixBeatsLeft(null)
            MusicManager.beginCrossfadeRequest()
            playNext(manual = false, isCrossfade = true)
        }
    }

    private fun holdMixForLyrics(
        plan: com.alananasss.kittytune.audio.automix.AutomixPlan,
        durationMs: Long,
    ): Long {
        val planTrigger = plan.triggerTimeMs
        if (lyricsLines.isEmpty() || lyricsMode != LyricsMode.SYNCED) return planTrigger
        val last = lyricsLines.lastOrNull { !it.isInstrumental && it.text.isNotBlank() } ?: return planTrigger
        val lastEnd = if (last.words.isNotEmpty()) last.words.maxOf { it.endTime }
        else last.startTime + minOf((last.endTime - last.startTime).coerceAtLeast(0L), 5_000L)
        val lastEndInAudio = lastEnd - lyricsOffsetAtLyricTime(lastEnd)
        val wanted = lastEndInAudio - LYRICS_MIX_LEAD_MS
        val latest = durationMs - plan.overlapMs.coerceAtLeast(3_000L)
        if (wanted <= planTrigger || latest <= planTrigger) return planTrigger
        val rawHeld = minOf(wanted, latest)
        val periodMs = plan.outPeriodMs
        if (periodMs <= 0.0) return rawHeld
        val barMs = periodMs * com.alananasss.kittytune.audio.automix.BeatAnalyzer.BEATS_PER_BAR
        val kCeil = kotlin.math.ceil((rawHeld - plan.outAnchorMs) / barMs).toLong()
        val snappedCeil = Math.round(plan.outAnchorMs + kCeil * barMs)
        if (snappedCeil in (planTrigger + 1L)..latest) return snappedCeil
        val kFloor = kotlin.math.floor((latest - plan.outAnchorMs) / barMs).toLong()
        val snappedFloor = Math.round(plan.outAnchorMs + kFloor * barMs)
        return if (snappedFloor in (planTrigger + 1L)..latest) snappedFloor else planTrigger
    }

    fun updateScrubPosition(position: Long) {
        isScrubbing = true
        lastSeekTimestamp = System.currentTimeMillis()
        currentPosition = position
    }

    fun startSleepTimer(durationMs: Long) {
        if (routeRemote("sleep_timer", durationMs)) {
            showSleepTimerDialog = false
            return
        }
        cancelSleepTimer()

        val isFadeEnabled = playerPrefs.getSleepTimerFadeEnabled()
        val fadeDurationSec = if (isFadeEnabled) playerPrefs.getSleepTimerFadeDuration() else 0
        val fadeDurationMs = fadeDurationSec * 1000L
        preFadeVolume = player.volume

        val startTime = System.currentTimeMillis()
        val endTime = startTime + durationMs
        sleepTimerEndOfTrack = false

        showSleepTimerDialog = false
        showSleepTimerIslandNotification(isStarted = true, durationText = formatRemaining(durationMs))
        emitUiEvent(getString(R.string.sleep_timer_started))
        ConnectManager.publish(connectSnapshot())

        sleepTimerJob = viewModelScope.launch(Dispatchers.Main) {
            while (isActive) {
                val now = System.currentTimeMillis()
                val remaining = endTime - now

                if (remaining <= 0) {
                    player.volume = 0f
                    player.pause()
                    player.volume = preFadeVolume
                    sleepTimerRemainingMs = 0L
                    showSleepTimerIslandNotification(isStarted = false)
                    break
                }
                if (fadeDurationMs > 0L && remaining <= fadeDurationMs) {
                    val fraction = (remaining.toFloat() / fadeDurationMs).coerceIn(0f, 1f)
                    val volumeFraction = fraction * fraction
                    player.volume = (preFadeVolume * volumeFraction).coerceIn(0f, 1f)
                }

                sleepTimerRemainingMs = remaining
                delay(PlayerPreferences.SLEEP_TIMER_FADE_UPDATE_INTERVAL_MS.milliseconds)
            }
        }
    }

    private fun formatRemaining(durationMs: Long): String {
        val totalSeconds = (durationMs + 999) / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return when {
            hours > 0 -> getString(R.string.sleep_timer_hours_minutes_format, hours.toInt(), minutes.toInt())
            minutes > 0 -> getString(R.string.sleep_timer_minutes_seconds_format, minutes.toInt(), seconds.toInt())
            else -> getString(R.string.sleep_timer_seconds_format, seconds.toInt())
        }
    }

    fun startSleepTimerEndOfTrack() {
        if (routeRemote("sleep_timer", -1L)) {
            showSleepTimerDialog = false
            return
        }
        cancelSleepTimer()
        sleepTimerRemainingMs = 0L
        sleepTimerEndOfTrack = true
        showSleepTimerDialog = false
        showSleepTimerIslandNotification(isStarted = true, durationText = getString(R.string.sleep_timer_end_of_track))
        emitUiEvent(getString(R.string.sleep_timer_started))
        ConnectManager.publish(connectSnapshot())
    }

    internal var playbackFailed = false
        private set

    private var alarmDrivesVolume = false

    internal fun beginAlarmPlayback() {
        cancelSleepTimer()
        preFadeVolume = player.volume
        alarmDrivesVolume = true
    }

    internal fun setAlarmLevel(level: Float) {
        if (alarmDrivesVolume) player.volume = level.coerceIn(0f, 1f)
    }

    internal fun endAlarmPlayback() {
        if (!alarmDrivesVolume) return
        alarmDrivesVolume = false
        player.volume = preFadeVolume
    }

    fun cancelSleepTimer() {
        if (routeRemote("sleep_timer", 0L)) {
            showSleepTimerDialog = false
            return
        }
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (player.volume != preFadeVolume) {
            player.volume = preFadeVolume
        }
        sleepTimerRemainingMs = 0L
        sleepTimerEndOfTrack = false
        ConnectManager.publish(connectSnapshot())
    }

    fun formatSleepTimerRemaining(): String {
        if (remotePeer?.snapshot != null) {
            if (remotePeer?.snapshot?.sleepTimerEndOfTrack == true) return getString(R.string.sleep_timer_end_of_track)
            val ms = remotePeer?.snapshot?.sleepTimerRemainingMs ?: 0L
            return formatRemaining(ms)
        }
        if (sleepTimerEndOfTrack) return getString(R.string.sleep_timer_end_of_track)
        return formatRemaining(sleepTimerRemainingMs)
    }

    private fun showSleepTimerIslandNotification(isStarted: Boolean, durationText: String? = null) {
        viewModelScope.launch {
            val title = getString(R.string.sleep_timer_island_title)
            val subtitle = if (isStarted) {
                getString(R.string.sleep_timer_island_started_subtitle, durationText ?: "")
            } else {
                getString(R.string.sleep_timer_island_finished_subtitle)
            }

            AchievementNotificationManager.showNotification(
                AchievementNotification(
                    title = title,
                    subtitle = subtitle,
                    iconEmoji = "🌙",
                    xpReward = null
                )
            )
        }
    }

    private suspend fun findLocalTrack(track: Track): LocalTrack? =
        try {
            AppDatabase.getDatabase(context).downloadDao().getTrack(track.id)?.takeIf { it.matchesPlayback(track) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private fun updateQueueArtwork(index: Int, track: Track) {
        val queued = _queue.getOrNull(index) ?: return
        if (queued.playbackKey() != track.playbackKey() || queued.localArtworkUri == track.localArtworkUri) return

        val originalIndex = matchingQueueIndex(_queue, index, _originalQueue)
        _queue[index] = queued.copy(localArtworkUri = track.localArtworkUri)
        if (originalIndex >= 0) {
            _originalQueue[originalIndex] = _originalQueue[originalIndex].copy(localArtworkUri = track.localArtworkUri)
        }
        updateQueueState()
    }

    private fun restoreSession() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val lastQueue = playerPrefs.getLastQueue()
                val cleanQueue = BlockManager.filterBlocked(lastQueue)
                val cleanTrack = playerPrefs.getLastTrack()?.takeUnless(BlockManager::isBlocked)?.let { lastTrack ->
                    val artwork = findLocalTrack(lastTrack)?.savedArtworkUri()
                    if (artwork == null) lastTrack else lastTrack.copy(localArtworkUri = artwork)
                }
                val lastPosition = playerPrefs.getLastPosition()
                val lastContext = playerPrefs.getLastContext()
                val lastShuffle = playerPrefs.getLastShuffleEnabled()
                val lastRepeat = playerPrefs.getLastRepeatMode()
                withContext(Dispatchers.Main) {
                    if (!sessionSuperseded) {
                        if (cleanQueue.isNotEmpty()) {
                            _queue.clear(); _queue.addAll(cleanQueue); _originalQueue.clear(); _originalQueue.addAll(
                                cleanQueue
                            ); updateQueueState()
                        }
                        if (cleanTrack != null) {
                            shuffleEnabled = lastShuffle; repeatMode = lastRepeat; currentContext = lastContext
                            MusicManager.updateContext(lastContext)

                            currentTrack = cleanTrack
                            MusicManager.currentTrack = cleanTrack; isLiked =
                                LikeRepository.isTrackLiked(cleanTrack.id); loadLyrics(cleanTrack)
                            currentQueueIndex = resolveQueueIndex(cleanQueue, cleanTrack.id,
                                filteredQueueIndex(lastQueue, playerPrefs.getLastQueueIndex()) { !BlockManager.isBlocked(it) })
                            if (currentQueueIndex == -1) {
                                _queue.add(0, cleanTrack); _originalQueue.add(
                                    0,
                                    cleanTrack
                                ); updateQueueState(); currentQueueIndex = 0
                            }
                            if (cleanTrack.localArtworkUri != null) updateQueueArtwork(currentQueueIndex, cleanTrack)
                            val currentPlayerMediaId = MusicManager.player.currentMediaItem?.mediaId
                            if (currentPlayerMediaId == cleanTrack.id.toString()) {
                                isPlaying = MusicManager.player.isPlaying; duration =
                                    MusicManager.player.duration.coerceAtLeast(
                                        cleanTrack.actualDurationMs
                                    ); currentPosition = MusicManager.player.currentPosition; MusicManager.applyEffects(
                                    effectsState
                                )
                            } else {
                                currentPosition = lastPosition
                                duration = cleanTrack.actualDurationMs
                                if (currentQueueIndex >= 0) {
                                    playRobustly(currentQueueIndex, autoPlay = false, startPosition = lastPosition)
                                    SoundCloudTelemetryTracker.onTrackRestored(cleanTrack, currentContext, lastPosition, currentQueueIndex)
                                }
                            }
                        }
                    }

                    delay(200.milliseconds)
                    val intent = Intent(context, PlaybackService::class.java).apply {
                        action = PlaybackService.ACTION_FORCE_UPDATE
                    }
                    startServiceSafe(context, intent)
                }
            } catch (_: Exception) {
            } finally {
                isRestoringSession = false
            }
            restoreSyncedPlayback()
        }
    }

    private suspend fun restoreSyncedPlayback() {
        try { SyncScheduler.syncAll("playback restore") } catch (_: Throwable) {}
        if (!isPlaying && !SyncPeers.isEmpty() && !ConnectManager.hasLivePeer()) {
            withTimeoutOrNull(4_000L) { ConnectManager.peers.first { states -> states.values.any { it.connected } } }
        }
        withContext(Dispatchers.Main) {
            val wasReady = syncPlaybackReady
            val skipInitialRemote = !wasReady && sessionSuperseded
            var appliedRemote = false
            val remote = SyncPlayback.current()?.takeIf {
                it.deviceId != SyncLog.deviceId && it.updatedAtMs > lastAppliedRemotePlaybackAtMs
            }
            if (!skipInitialRemote && !isPlaying && remote != null && ConnectManager.selectedDevice.value == null && !ConnectManager.hasLivePeer()) {
                val safeQueue = (remote.queue as? List<*>)?.filterIsInstance<Track>() ?: emptyList()
                val track = safeQueue.getOrNull(remote.currentIndex)
                if (track != null && track.source != "local" && !BlockManager.isBlocked(track)) {
                    val portable = safeQueue.filter { it.source != "local" && !BlockManager.isBlocked(it) }
                    val index = filteredQueueIndex(remote.queue, remote.currentIndex) { it.source != "local" && !BlockManager.isBlocked(it) }
                    if (index >= 0) {
                        val shouldPlay = false
                        val position = if (shouldPlay) remote.projectedPosition(System.currentTimeMillis())
                            else remote.positionMs
                        shuffleEnabled = false
                        pendingSeekPosition = position
                        SyncPlayback.adopt { playPlaylist(portable, index, autoPlay = shouldPlay) }
                        currentPosition = position
                        appliedRemote = true
                        lastAppliedRemotePlaybackAtMs = remote.updatedAtMs
                        shuffleEnabled = remote.shuffleEnabled
                        repeatMode = runCatching { RepeatMode.valueOf(remote.repeatMode) }
                            .getOrDefault(RepeatMode.NONE)
                        applyRepeatMode()
                    }
                }
            }
            syncPlaybackReady = true
            if (!appliedRemote && !wasReady) saveStateAsync(saveQueue = true)
        }
    }

    fun syncWithCurrentPlayback() {
        viewModelScope.launch(Dispatchers.Main) {
            if (MusicManager.currentTrack != null) {
                currentTrack = MusicManager.currentTrack
                isPlaying = try {
                    MusicManager.player.isPlaying
                } catch (_: Exception) {
                    false
                }
                duration = MusicManager.player.duration.coerceAtLeast(0L)
                currentPosition = MusicManager.player.currentPosition
            }

            withContext(Dispatchers.IO) {
                val savedQueue = playerPrefs.getLastQueue()
                val cleanQueue = BlockManager.filterBlocked(savedQueue)
                val savedContext = playerPrefs.getLastContext()

                withContext(Dispatchers.Main) {
                    if (_queue.isNotEmpty() || sessionSuperseded) return@withContext
                    if (cleanQueue.isNotEmpty()) {
                        _queue.clear()
                        _queue.addAll(cleanQueue)
                        _originalQueue.clear()
                        _originalQueue.addAll(cleanQueue)
                        updateQueueState()

                        if (currentTrack != null) {
                            if (BlockManager.isBlocked(currentTrack!!)) {
                                playNext(manual = false)
                            } else {
                                currentQueueIndex = resolveQueueIndex(cleanQueue, currentTrack!!.id,
                                    filteredQueueIndex(savedQueue, playerPrefs.getLastQueueIndex()) { !BlockManager.isBlocked(it) })
                            }
                        }
                    }
                    if (savedContext != null) {
                        currentContext = savedContext
                        MusicManager.updateContext(savedContext)
                    }
                }
            }
            if (syncPlaybackReady && SyncPlayback.enabled && ConnectManager.selectedDevice.value == null &&
                !ConnectManager.hasLivePeer()) restoreSyncedPlayback()
        }
    }

    private fun updateArtworkLater(item: MediaItem, url: String, prebuffer: Boolean = false) {
        val loader = if (prebuffer) prebufferArtworkLoader else currentArtworkLoader
        loader.load(viewModelScope, item, { loadBitmap(url)?.let { encodeArtwork(it) } }) { request, bytes ->
            MusicManager.updateArtwork(request, bytes)
        }
    }

    private fun encodeArtwork(bitmap: Bitmap): ByteArray {
        val scaledBitmap = if (bitmap.width > 720 || bitmap.height > 720) {
            val maxDim = maxOf(bitmap.width, bitmap.height)
            val targetW = (bitmap.width * 720) / maxDim
            val targetH = (bitmap.height * 720) / maxDim
            Bitmap.createScaledBitmap(bitmap, targetW.coerceAtLeast(1), targetH.coerceAtLeast(1), true)
        } else {
            bitmap
        }
        val stream = ByteArrayOutputStream()
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return stream.toByteArray()
    }

    private suspend fun loadBitmap(url: String, size: Int = 800): Bitmap? {
        return try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(size, size)
                .precision(Precision.INEXACT)
                .allowHardware(false)
                .build()
            (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
        } catch (_: Exception) {
            null
        }
    }

    private fun cachePlayerArtwork(track: Track) {
        val url = track.fullResArtwork
        if (url.isBlank() || url.contains("picsum.photos")) return
        viewModelScope.launch(Dispatchers.IO) {
            val cache = com.alananasss.kittytune.utils.PlayerArtworkCache
            if (cache.pathOrNull(context, track.id) != null) return@launch
            val bitmap = loadBitmap(url) ?: return@launch
            runCatching { cache.store(context, track.id, bitmap) }
                .onFailure { Log.w("PlayerViewModel", "Unable to cache artwork for the widget", it) }
        }
    }

    private fun startServiceSafe(context: Context, intent: Intent) {
        try {
            context.startService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private var prebufferJob: Job? = null

    @Volatile private var prebufferTargetKey: String? = null

    private fun triggerPrebuffer(nextTrack: Track, plan: com.alananasss.kittytune.audio.automix.AutomixPlan?) {
        if (MusicManager.isPrebuffered(nextTrack)) return
        val targetKey = nextTrack.id.toString()
        if (prebufferJob?.isActive == true && prebufferTargetKey == targetKey) return
        prebufferJob?.cancel()
        prebufferTargetKey = targetKey
        prebufferJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val localTrack = findLocalTrack(nextTrack)
                var hydratedNext = nextTrack
                val nextNeedsHydration = hydratedNext.user == null ||
                    hydratedNext.user?.id == 0L ||
                    hydratedNext.media == null ||
                    hydratedNext.playbackCount == 0 ||
                    hydratedNext.title.isNullOrBlank() ||
                    ((hydratedNext.isGoPlus || hydratedNext.isSnipped) && hydratedNext.fullDuration == null) ||
                    (hydratedNext.durationMs != null && hydratedNext.durationMs in 1..45000L && hydratedNext.fullDuration == null)

                if (localTrack?.localAudioPath.isNullOrEmpty() && hydratedNext.isSoundCloudCatalogTrack && nextNeedsHydration) {
                    try {
                        val fullTrackList = listOfNotNull(api.fetchTrackByIdMobile(hydratedNext.id, hydratedNext.secretToken))
                        if (fullTrackList.isNotEmpty()) {
                            hydratedNext = fullTrackList.firstOrNull { it.id == hydratedNext.id } ?: hydratedNext
                            val idx = _queue.indexOfFirst { it.playbackKey() == hydratedNext.playbackKey() }
                            if (idx != -1) {
                                withContext(Dispatchers.Main) {
                                    if (idx in _queue.indices && _queue[idx].id == hydratedNext.id) {
                                        _queue[idx] = hydratedNext
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                var resolvedUrl: String? = null
                var offlineKeySetId: ByteArray? = null

                val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao()
                if (localTrack != null) {
                    localTrack.savedArtworkUri()?.let { hydratedNext = hydratedNext.copy(localArtworkUri = it) }
                    try {
                        com.alananasss.kittytune.data.DownloadManager.updateStubTrackIfNeeded(db, localTrack, hydratedNext)
                    } catch (_: Exception) {}
                    val savedAudio = com.alananasss.kittytune.data.DownloadHealth.playablePath(context, localTrack)
                    if (savedAudio != null) {
                        if (savedAudio.startsWith("exo_cache://")) {
                            val download = com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, savedAudio)
                            resolvedUrl = download?.url
                            offlineKeySetId = download?.license?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
                        } else {
                            resolvedUrl = savedAudio
                        }
                    }
                }

                var resolvedMimeType: String? = null
                var soundCloudPreset: String? = null
                var isDrmStream = false
                if (resolvedUrl == null) {
                    val resolved = StreamResolver.resolveStreamWithDrm(context, hydratedNext)
                    resolvedUrl = resolved?.url
                    resolvedMimeType = resolved?.mimeType
                    soundCloudPreset = resolved?.soundCloudPreset
                    if (resolved?.isDrmProtected == true && resolved.licenseAuthToken != null) {
                        isDrmStream = true
                        MusicManager.putDrmToken(hydratedNext.id, resolved.licenseAuthToken, resolved.transcodingUrl)
                    } else {
                        MusicManager.clearDrmToken(hydratedNext.id)
                    }
                } else if (offlineKeySetId != null) {
                    isDrmStream = true
                }

                if (resolvedUrl != null) {
                    com.alananasss.kittytune.ui.theme.CoverSeed.prefetch(context, hydratedNext.fullResArtwork)
                    val mediaItem = buildMediaItem(
                        hydratedNext, null, resolvedUrl, offlineKeySetId, resolvedMimeType,
                        isDrmProtected = isDrmStream, soundCloudPreset = soundCloudPreset,
                    )
                    withContext(Dispatchers.Main) {
                        MusicManager.prebufferTransition(mediaItem, hydratedNext, plan)
                        updateArtworkLater(mediaItem, hydratedNext.fullResArtwork, prebuffer = true)
                    }
                }
            } catch (e: Exception) {
                Log.w("PlayerViewModel", "triggerPrebuffer failed for track ${nextTrack.id}: ${e.message}")
            } finally {
                if (prebufferTargetKey == targetKey) prebufferTargetKey = null
            }
        }
    }

    private fun playRobustly(
        index: Int,
        autoPlay: Boolean = true,
        startPosition: Long = 0L,
        isCrossfade: Boolean = false,
        trackOverride: Track? = null
    ) {
        val trackToPlay = trackOverride ?: _queue.getOrNull(index) ?: return
        val selectedKey = trackToPlay.playbackKey()
        MusicManager.isLoadingTrack = true
        isLoading = true
        currentStreamSource = trackToPlay.source

        if (isCrossfade && MusicManager.isPrebuffered(trackToPlay)) {
            val emptyItem = MediaItem.Builder().setMediaId(trackToPlay.id.toString()).build()
            playJob?.cancel()
            playJob = viewModelScope.launch(Dispatchers.Main) {
                if (currentQueueIndex != index || currentTrack?.playbackKey() != selectedKey) return@launch
                try {
                    val djState = djFlowController.flowState.value
                    val isDjFlowOn = djState.isActive
                    val crossfadeDurationMs = if (djCustomCrossfadeDurationMs != null) {
                        val d = djCustomCrossfadeDurationMs!!
                        djCustomCrossfadeDurationMs = null
                        d
                    } else if (isDjFlowOn && djState.plannedTransitionDurationMs > 0L) {
                        djState.plannedTransitionDurationMs
                    } else {
                        val rawMs = playerPrefs.getCrossfadeDuration() * 1000L
                        if (rawMs > 0L) {
                            rawMs
                        } else {
                            val navIdMix = currentContext?.navigationId
                            val mixActive = playerPrefs.getAutomixEnabled() || isDjFlowOn ||
                                (navIdMix != null && runCatching {
                                    com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(context, navIdMix)
                                }.getOrNull() == true)
                            if (mixActive) 4_000L else 0L
                        }
                    }
                    val tempoRatio = if (djCustomTempoRatio != null) {
                        val r = djCustomTempoRatio!!
                        djCustomTempoRatio = null
                        r
                    } else if (isDjFlowOn) {
                        djState.sync.tempoRatio
                    } else 1.0f

                    val phaseOffset = if (djCustomPhaseOffsetMs != null) {
                        val p = djCustomPhaseOffsetMs!!
                        djCustomPhaseOffsetMs = null
                        p
                    } else if (isDjFlowOn) {
                        djFlowController.livePhaseOffsetMs
                    } else 0L

                    val shouldPlay = autoPlay && MusicManager.playWhenReadyRequested && playWhenReady
                    if (shouldPlay) {
                        val automixPlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                        val isDjConstantEnergy = isDjFlowOn && djState.isConstantEnergyEnabled
                        MusicManager.crossfadeToMediaItem(
                            emptyItem,
                            startPosition,
                            crossfadeDurationMs,
                            automixPlan,
                            isDjConstantEnergy = isDjConstantEnergy,
                            djFlowActive = isDjFlowOn,
                            djTempoRatio = tempoRatio,
                            djPhaseOffsetMs = phaseOffset,
                            outgoingGrid = if (isDjFlowOn) djState.sync.outgoingGrid else null,
                            incomingGrid = if (isDjFlowOn) djState.sync.incomingGrid else null
                        )
                        startProgressUpdate()
                    } else {
                        MusicManager.cancelCrossfade()
                        val effectiveStart = MusicManager.pendingSeekPositionMs ?: startPosition
                        MusicManager.pendingSeekPositionMs = null
                        MusicManager.player.playWhenReady = false
                        MusicManager.player.setMediaItem(emptyItem, effectiveStart)
                        MusicManager.player.prepare()
                        MusicManager.player.pause()
                        progressJob?.cancel()
                    }
                    isLoading = false
                    isPlaying = shouldPlay
                    MusicManager.isLoadingTrack = false
                    currentPosition = startPosition
                    duration = if (MusicManager.player.duration > 0) MusicManager.player.duration else trackToPlay.actualDurationMs
                    MusicManager.applyEffects(effectsState)
                    preloadNextTrack()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.w("PlayerViewModel", "Could not prepare ${trackToPlay.id}", e)
                    reportPlaybackFailure(trackToPlay)
                }
            }
            return
        }

        if (!isCrossfade) {
            MusicManager.releasePrebuffered()
        }

        playJob?.cancel()
        playJob = viewModelScope.launch(Dispatchers.IO) {

            var resolvedUrl: String? = null
            var offlineKeySetId: ByteArray? = null

            try {
                val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao()
                val localTrack = db.getTrack(trackToPlay.id)?.takeIf { it.matchesPlayback(trackToPlay) }
                val savedAudio = localTrack?.let { com.alananasss.kittytune.data.DownloadHealth.playablePath(context, it) }
                if (savedAudio != null) {
                    if (savedAudio.startsWith("exo_cache://")) {
                        val download = com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, savedAudio)
                        offlineKeySetId = download?.license?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
                        resolvedUrl = download?.url
                    } else {
                        resolvedUrl = savedAudio
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            var resolvedMimeType: String? = null
            var resolvedStream: com.alananasss.kittytune.data.ResolvedStream? = null
            val isLocal = trackToPlay.source == "local" || (resolvedUrl != null && !resolvedUrl.startsWith("http"))

            if (resolvedUrl == null) {
                for (attempt in 0..2) {
                    if (attempt > 0) delay(1_200L * attempt)
                    resolvedStream = try {
                        StreamResolver.resolveStreamWithDrm(context, trackToPlay)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        Log.w("PlayerViewModel", "Stream resolution failed for ${trackToPlay.id}", e)
                        null
                    }
                    if (resolvedStream != null) break
                }
                resolvedUrl = resolvedStream?.url
                resolvedMimeType = resolvedStream?.mimeType
                val token = resolvedStream?.licenseAuthToken
                if (resolvedStream?.isDrmProtected == true && token != null) {
                    MusicManager.putDrmToken(trackToPlay.id, token, resolvedStream.transcodingUrl)
                } else {
                    MusicManager.clearDrmToken(trackToPlay.id)
                }
            }

            val finalStreamSource = if (isLocal) {
                "local"
            } else {
                resolvedStream?.source ?: trackToPlay.source ?: "soundcloud"
            }

            if (resolvedUrl == null) {
                val saved = findLocalTrack(trackToPlay)?.localAudioPath?.substringBefore(':')
                com.alananasss.kittytune.utils.AppLogManager.recordError(
                    "PlayerViewModel",
                    "Nothing to play for ${trackToPlay.id}: source=${trackToPlay.source}, policy=${trackToPlay.policy}, " +
                        "download=${saved?.ifEmpty { "none" } ?: "not found"}",
                )
                withContext(Dispatchers.Main) {
                    if (currentQueueIndex == index && currentTrack?.playbackKey() == selectedKey) {
                        val message = if (StreamResolver.isKnownRestricted(trackToPlay)) {
                            getString(R.string.restricted_playback_error)
                        } else {
                            getString(R.string.track_playback_unavailable)
                        }
                        reportPlaybackFailure(trackToPlay, message)
                    }
                }
                return@launch
            }

            val isDrm = (resolvedStream?.isDrmProtected == true) || (offlineKeySetId != null)
            val newMediaItem = buildMediaItem(
                trackToPlay, null, resolvedUrl, offlineKeySetId, resolvedMimeType,
                isDrmProtected = isDrm, soundCloudPreset = resolvedStream?.soundCloudPreset,
            )

            withContext(Dispatchers.Main) {
                if (currentQueueIndex != index || currentTrack?.playbackKey() != selectedKey) return@withContext
                currentStreamSource = finalStreamSource
                AiDetectionManager.onTrackChanged(trackToPlay.id, trackToPlay, context, resolvedUrl)
                try {
                    queueChunkingJob?.cancel()

                    if (isCrossfade) {
                        val crossfadeDurationMs = if (djCustomCrossfadeDurationMs != null) {
                            val d = djCustomCrossfadeDurationMs!!
                            djCustomCrossfadeDurationMs = null
                            d
                        } else if (djFlowController.flowState.value.let { it.isActive && it.plannedTransitionDurationMs > 0L }) {
                            djFlowController.flowState.value.plannedTransitionDurationMs
                        } else {
                            val rawMs = playerPrefs.getCrossfadeDuration() * 1000L
                            if (rawMs > 0L) {
                                rawMs
                            } else {
                                val navIdMix = currentContext?.navigationId
                                val mixActive = playerPrefs.getAutomixEnabled() || djFlowController.flowState.value.isActive ||
                                    (navIdMix != null && runCatching {
                                        com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(context, navIdMix)
                                    }.getOrNull() == true)
                                if (mixActive) 4_000L else 0L
                            }
                        }
                        val tempoRatio = if (djCustomTempoRatio != null) {
                            val r = djCustomTempoRatio!!
                            djCustomTempoRatio = null
                            r
                        } else if (djFlowController.flowState.value.isActive) {
                            djFlowController.flowState.value.sync.tempoRatio
                        } else 1.0f

                        val phaseOffset = if (djCustomPhaseOffsetMs != null) {
                            val p = djCustomPhaseOffsetMs!!
                            djCustomPhaseOffsetMs = null
                            p
                        } else if (djFlowController.flowState.value.isActive) {
                            djFlowController.livePhaseOffsetMs
                        } else 0L

                        val shouldPlay = autoPlay && MusicManager.playWhenReadyRequested && playWhenReady
                        if (shouldPlay) {
                            val automixPlan = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan
                            val djState = djFlowController.flowState.value
                            val isDjFlowOn = djState.isActive
                            MusicManager.crossfadeToMediaItem(
                                newMediaItem,
                                startPosition,
                                crossfadeDurationMs,
                                automixPlan,
                                isDjConstantEnergy = isDjFlowOn && djState.isConstantEnergyEnabled,
                                djFlowActive = isDjFlowOn,
                                djTempoRatio = tempoRatio,
                                djPhaseOffsetMs = phaseOffset,
                                outgoingGrid = if (isDjFlowOn) djState.sync.outgoingGrid else null,
                                incomingGrid = if (isDjFlowOn) djState.sync.incomingGrid else null
                            )
                            startProgressUpdate()
                        } else {
                            MusicManager.cancelCrossfade()
                            val effectiveStart = MusicManager.pendingSeekPositionMs ?: startPosition
                            MusicManager.pendingSeekPositionMs = null
                            MusicManager.player.playWhenReady = false
                            MusicManager.player.setMediaItem(newMediaItem, effectiveStart)
                            MusicManager.player.prepare()
                            MusicManager.player.pause()
                            progressJob?.cancel()
                        }
                        isLoading = false
                        isPlaying = shouldPlay
                        MusicManager.isLoadingTrack = false
                        currentPosition = startPosition
                        duration = if (MusicManager.player.duration > 0) MusicManager.player.duration else trackToPlay.actualDurationMs
                    } else {
                        val effectiveStart = MusicManager.pendingSeekPositionMs ?: startPosition
                        MusicManager.pendingSeekPositionMs = null
                        val shouldPlay = autoPlay && MusicManager.playWhenReadyRequested && playWhenReady
                        MusicManager.player.playWhenReady = shouldPlay
                        MusicManager.player.setMediaItem(newMediaItem, effectiveStart)
                        MusicManager.player.prepare()
                        val intent = Intent(context, PlaybackService::class.java)
                        startServiceSafe(context, intent)
                        if (shouldPlay) {
                            MusicManager.player.play()
                        } else {
                            MusicManager.player.pause()
                        }
                        isLoading = false
                        isPlaying = shouldPlay
                        MusicManager.isLoadingTrack = false
                    }

                    MusicManager.applyEffects(effectsState)
                    updateArtworkLater(newMediaItem, trackToPlay.fullResArtwork)
                    preloadNextTrack()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.w("PlayerViewModel", "Could not prepare ${trackToPlay.id}", e)
                    reportPlaybackFailure(trackToPlay)
                }
            }
        }
    }

    private suspend fun noteDownloadFailure(
        track: Track, playsFile: Boolean, isUnreadable: Boolean, isDrmError: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val local = findLocalTrack(track)
        val path = local?.localAudioPath.orEmpty()
        when {
            local?.isUserLocalMedia == true || track.source == "local" -> false
            path.startsWith("exo_cache://") -> {
                if ((isUnreadable || isDrmError) &&
                    com.alananasss.kittytune.data.OfflineDrmLicenses.onPlaybackError(context, track.id, isDrmError)
                ) DownloadManager.repairDownload(track)
                true
            }
            playsFile && path.isNotEmpty() -> {
                if (com.alananasss.kittytune.data.DownloadHealth.playablePath(context, local!!) != null) {
                    com.alananasss.kittytune.data.DownloadHealth.markBroken(track.id)
                    DownloadManager.repairDownload(track)
                }
                true
            }
            else -> true
        }
    }

    private fun recoverFromUpcomingItemError(isAuthError: Boolean, isDrmError: Boolean): Boolean {
        val player = player
        val upcoming = upcomingQueueIndex()?.let(_queue::getOrNull) ?: return false
        val remaining = player.duration - player.currentPosition
        if (!MusicManager.playWhenReadyRequested || player.duration <= 0 || remaining > UPCOMING_ERROR_WINDOW_MS) return false
        if (player.mediaItemCount <= player.currentMediaItemIndex + 1) return false
        val endedKey = currentTrack?.playbackKey()
        val endedIndex = currentQueueIndex
        Log.w("PlayerViewModel", "The next song ${upcoming.id} failed to load; starting it again")
        dropPreloadedNext()
        playbackFailureJob?.cancel()
        playbackFailureJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val local = findLocalTrack(upcoming)
                val path = local?.localAudioPath.orEmpty()
                if (path.startsWith("exo_cache://")) {
                    if (isAuthError || isDrmError) noteDownloadFailure(upcoming, playsFile = false, isAuthError, isDrmError)
                } else if (path.isNotEmpty() && !com.alananasss.kittytune.data.DownloadHealth.canPlay(context, path)) {
                    noteDownloadFailure(upcoming, playsFile = true, isUnreadable = true, isDrmError = false)
                }
            }
            if (currentQueueIndex != endedIndex || currentTrack?.playbackKey() != endedKey) return@launch
            playNext(manual = false, isCrossfade = false)
        }
        return true
    }

    private fun notePlaybackHealthy(positionMs: Long) {
        if (skippedFailuresInARow > 0 && positionMs >= PLAYBACK_HEALTHY_MS) skippedFailuresInARow = 0
        if (positionMs - playbackErrorPositionMs >= PLAYBACK_HEALTHY_MS) {
            currentTrack?.id?.let(com.alananasss.kittytune.data.ProtectedRenditions::onPlaying)
        }
        if (playbackErrorPositionMs > 0 && positionMs - playbackErrorPositionMs >= RETRIES_RESTORED_MS) {
            playbackErrorPositionMs = 0L
            playbackRecoveryBudget.reset()
        }
    }

    private fun reportPlaybackFailure(track: Track, message: String = getString(R.string.track_playback_unavailable)) {
        if (currentTrack?.playbackKey() != track.playbackKey()) return
        val index = currentQueueIndex
        val together = com.alananasss.kittytune.data.together.Together
        val followsAnother = together.active.value?.let { !together.isHostOf(it) } == true
        if (!playWhenReady || !MusicManager.playWhenReadyRequested || followsAnother || lyricsEditorHold) {
            stopOnPlaybackFailure(track, message)
            return
        }
        playbackFailureJob?.cancel()
        playbackFailureJob = viewModelScope.launch {
            val online = com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context)
            val queue = _queue.toList()
            val next = PlaybackFailureSkip.next(queue.size, index, repeatMode, skippedFailuresInARow) { candidate ->
                val song = queue[candidate]
                !BlockManager.isBlocked(song) && (online || canPlayOffline(song))
            }
            if (currentQueueIndex != index || currentTrack?.playbackKey() != track.playbackKey()) return@launch
            val target = next?.takeIf { _queue.getOrNull(it)?.playbackKey() == queue[it].playbackKey() }
            if (target == null || !playWhenReady || !MusicManager.playWhenReadyRequested) {
                stopOnPlaybackFailure(track, message)
                return@launch
            }
            val inARow = skippedFailuresInARow + 1
            val title = track.title?.takeIf { it.isNotBlank() } ?: getString(R.string.untitled_track)
            emitUiEvent(getString(R.string.track_playback_skipped, title))
            playTrackAtIndex(target, addToHistory = false)
            skippedFailuresInARow = inARow
        }
    }

    private suspend fun canPlayOffline(track: Track): Boolean = withContext(Dispatchers.IO) {
        val path = findLocalTrack(track)?.let { com.alananasss.kittytune.data.DownloadHealth.playablePath(context, it) }
        when {
            path == null -> com.alananasss.kittytune.data.OfflineBackup.stream(context, track) != null
            path.startsWith("exo_cache://") -> com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, path) != null
            else -> true
        }
    }

    private fun stopOnPlaybackFailure(track: Track, message: String) {
        playbackFailed = true
        skippedFailuresInARow = 0
        dropPreloadedNext()
        MusicManager.cancelCrossfade()
        MusicManager.releasePrebuffered()
        MusicManager.playWhenReadyRequested = false
        playWhenReady = false
        player.playWhenReady = false
        player.stop()
        MusicManager.isLoadingTrack = false
        isLoading = false
        isPlaying = false
        currentStreamSource = track.source
        emitUiEvent(message)
    }

    private var preloadJob: Job? = null

    private fun upcomingQueueIndex(): Int? {
        if (repeatMode == RepeatMode.ONE || _queue.isEmpty()) return null
        val next = currentQueueIndex + 1
        return when {
            next < _queue.size -> next
            repeatMode == RepeatMode.ALL -> 0
            else -> null
        }
    }

    private fun dropPreloadedNext() {
        preloadJob?.cancel()
        preloadJob = null
        if (!MusicManager.isCrossfadingOut && !MusicManager.isTransitionRunning()) {
            val upcomingTrack = upcomingQueueIndex()?.let { _queue.getOrNull(it) }
            val upcomingId = upcomingTrack?.id?.toString()
            val plannedNextId = com.alananasss.kittytune.audio.automix.AutomixManager.currentAutomixPlan?.nextId
            val prebufMismatch = upcomingTrack == null || !MusicManager.isPrebuffered(upcomingTrack)
            val planMismatch = upcomingId == null || (plannedNextId != null && plannedNextId != upcomingId)
            if (prebufMismatch && prebufferTargetKey != upcomingId) {
                prebufferJob?.cancel()
                prebufferJob = null
                prebufferTargetKey = null
                MusicManager.releasePrebuffered()
            }
            if (planMismatch) {
                com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
            }
        }
        val player = MusicManager.player
        try {
            while (player.mediaItemCount > player.currentMediaItemIndex + 1) {
                player.removeMediaItem(player.mediaItemCount - 1)
            }
        } catch (_: Exception) {
        }
    }

    private fun refreshPreloadedNext() {
        dropPreloadedNext()
        preloadNextTrack()
    }

    private fun preloadNextTrack() {
        if (lyricsEditorHold) return
        preloadJob?.cancel()
        preloadJob = null
        val needLoudnessForMix = playerPrefs.getAutomixEnabled() || playerPrefs.getCrossfadeEnabled()
        if (effectsState.isNormalizationEnabled || needLoudnessForMix) {
            val upcoming = upcomingQueueIndex()?.let { first ->
                (0 until 3).mapNotNull { offset ->
                    val index = first + offset
                    when {
                        index < _queue.size -> _queue[index]
                        repeatMode == RepeatMode.ALL && _queue.isNotEmpty() -> _queue[index % _queue.size]
                        else -> null
                    }
                }
            }.orEmpty()
            if (com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(
                    com.alananasss.kittytune.audio.AudioStage.NORMALIZER)
            ) {
                com.alananasss.kittytune.audio.normalization.LoudnessPreAnalyzer.prepare(
                    context, listOfNotNull(_queue.getOrNull(currentQueueIndex)) + upcoming,
                )
            }
        }
        if (playerPrefs.getCrossfadeEnabled()) return

        val targetIndex = upcomingQueueIndex() ?: return
        var nextTrack = _queue[targetIndex]
        if (BlockManager.isBlocked(nextTrack)) return
        val playingTrackId = currentTrack?.id ?: return

        preloadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val nextNeedsHydration = nextTrack.user == null ||
                    nextTrack.user?.id == 0L ||
                    nextTrack.media == null ||
                    nextTrack.playbackCount == 0 ||
                    nextTrack.title.isNullOrBlank() ||
                    ((nextTrack.isGoPlus || nextTrack.isSnipped) && nextTrack.fullDuration == null) ||
                    (nextTrack.durationMs != null && nextTrack.durationMs in 1..45000L && nextTrack.fullDuration == null)

                if (nextTrack.isSoundCloudCatalogTrack && nextNeedsHydration) {
                    try {
                        val fullTrackList = listOfNotNull(api.fetchTrackByIdMobile(nextTrack.id, nextTrack.secretToken))
                        if (fullTrackList.isNotEmpty()) {
                            nextTrack = fullTrackList.firstOrNull { it.id == nextTrack.id } ?: nextTrack
                            withContext(Dispatchers.Main) {
                                if (targetIndex in _queue.indices && _queue[targetIndex].id == nextTrack.id) {
                                    _queue[targetIndex] = nextTrack
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
                var resolvedUrl: String? = null
                var offlineKeySetId: ByteArray? = null

                val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao()
                val localTrack = db.getTrack(nextTrack.id)?.takeIf { it.matchesPlayback(nextTrack) }
                val savedAudio = localTrack?.let { com.alananasss.kittytune.data.DownloadHealth.playablePath(context, it) }
                if (savedAudio != null) {
                    if (savedAudio.startsWith("exo_cache://")) {
                        val download = com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, savedAudio)
                        resolvedUrl = download?.url
                        offlineKeySetId = download?.license?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
                    } else {
                        resolvedUrl = savedAudio
                    }
                }

                var resolvedMimeType: String? = null
                var soundCloudPreset: String? = null
                var isDrmStream = false
                if (resolvedUrl == null) {
                    val resolved = StreamResolver.resolveStreamWithDrm(context, nextTrack)
                    resolvedUrl = resolved?.url
                    resolvedMimeType = resolved?.mimeType
                    soundCloudPreset = resolved?.soundCloudPreset
                    if (resolved?.isDrmProtected == true && resolved.licenseAuthToken != null) {
                        isDrmStream = true
                        MusicManager.putDrmToken(nextTrack.id, resolved.licenseAuthToken, resolved.transcodingUrl)
                    } else {
                        MusicManager.clearDrmToken(nextTrack.id)
                    }
                } else if (offlineKeySetId != null) {
                    isDrmStream = true
                }

                if (resolvedUrl != null) {
                    com.alananasss.kittytune.ui.theme.CoverSeed.prefetch(context, nextTrack.fullResArtwork)
                    val nextMediaItem = buildMediaItem(
                        nextTrack, null, resolvedUrl, offlineKeySetId, resolvedMimeType,
                        isDrmProtected = isDrmStream, soundCloudPreset = soundCloudPreset,
                    )
                    withContext(Dispatchers.Main) {
                        if (!isActive || MusicManager.isLoadingTrack) return@withContext
                        val stillNext = upcomingQueueIndex()?.let { _queue.getOrNull(it)?.id } == nextTrack.id
                        val player = MusicManager.player
                        val playerTrackId = player.currentMediaItem?.mediaId?.let { parseIdFromMediaId(it) }
                        if (!stillNext || currentTrack?.id != playingTrackId || playerTrackId != playingTrackId) {
                            return@withContext
                        }
                        if (player.mediaItemCount == player.currentMediaItemIndex + 1) {
                            player.addMediaItem(nextMediaItem)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun isColorDark(color: Int): Boolean {
        val darkness =
            1 - (0.299 * android.graphics.Color.red(color) + 0.587 * android.graphics.Color.green(color) + 0.114 * android.graphics.Color.blue(
                color
            )) / 255; return darkness >= 0.5
    }

    private fun buildMediaItem(
        track: Track,
        bitmap: Bitmap?,
        urlOverride: String? = null,
        offlineKeySetId: ByteArray? = null,
        mimeTypeOverride: String? = null,
        isDrmProtected: Boolean = false,
        soundCloudPreset: String? = null,
    ): MediaItem {
        val uri = when {
            urlOverride == null -> "soundtune://track/${track.id}".toUri()
            urlOverride.contains("://") -> urlOverride.toUri()
            else -> Uri.fromFile(File(urlOverride))
        }

        val title = track.title ?: getString(R.string.untitled_track)
        val artist = track.displayArtist.ifBlank { getString(R.string.unknown_artist) }
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setSubtitle(artist)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setArtworkUri(track.fullResArtwork.toUri())
            .setDurationMs(track.actualDurationMs)

        (track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
            ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() })?.let { albumTitle ->
            metadataBuilder.setAlbumTitle(albumTitle)
        }

        if (bitmap != null) {
            metadataBuilder.setArtworkData(encodeArtwork(bitmap), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        val builder = MediaItem.Builder()
            .setTag(SoundCloudAudioRendition.fromPreset(soundCloudPreset) ?: PlaybackSetup.Prepared.takeIf { urlOverride != null })
            .setUri(uri)
            .setMediaId(track.id.toString())
            .setMediaMetadata(metadataBuilder.build())

        val resolvedMimeType = when {
            mimeTypeOverride != null -> mimeTypeOverride
            urlOverride != null && (urlOverride.contains(".m3u8") || urlOverride.contains("m3u8")) -> androidx.media3.common.MimeTypes.APPLICATION_M3U8
            urlOverride != null && (urlOverride.contains(".mpd") || urlOverride.contains("mpd") || com.alananasss.kittytune.audio.providers.tidal.TidalAudioProvider.isLiveManifestUri(urlOverride)) -> androidx.media3.common.MimeTypes.APPLICATION_MPD
            else -> null
        }

        if (resolvedMimeType != null) {
            builder.setMimeType(resolvedMimeType)
        }

        val drmToken = if (isDrmProtected) MusicManager.getDrmToken(track.id) else null
        if (offlineKeySetId != null || drmToken != null) {
            builder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)

            val drmBuilder = MediaItem.DrmConfiguration.Builder(androidx.media3.common.C.WIDEVINE_UUID)
            if (offlineKeySetId != null) {
                drmBuilder.setKeySetId(offlineKeySetId)
            }

            builder.setDrmConfiguration(drmBuilder.build())
        }

        return builder.build()
    }

    fun setAutomixStressOrderMode(mode: com.alananasss.kittytune.audio.automix.AutomixStressRunner.OrderMode) {
        com.alananasss.kittytune.audio.automix.AutomixStressRunner.setOrderMode(mode)
    }

    fun startAutomixLiveStressTest() {
        val order = com.alananasss.kittytune.audio.automix.AutomixStressRunner.orderMode.value
        val snapshot = _queue.toList()
        val curIdx = currentQueueIndex
        if (order != com.alananasss.kittytune.audio.automix.AutomixStressRunner.OrderMode.QUEUE &&
            curIdx in snapshot.indices && curIdx + 2 < snapshot.size
        ) {
            val played = snapshot.subList(0, curIdx)
            val tail = snapshot.subList(curIdx, snapshot.size)
            val curId = snapshot[curIdx].id
            viewModelScope.launch(Dispatchers.IO) {
                val orderedTail = com.alananasss.kittytune.audio.automix.AutomixStressRunner.orderTracksForStress(
                    context = this@PlayerViewModel.context,
                    tracks = tail,
                    mode = order,
                    lockFirst = true,
                )
                withContext(Dispatchers.Main) {
                    if (currentQueueIndex == curIdx && _queue.getOrNull(curIdx)?.id == curId) {
                        shuffleEnabled = false
                        _queue.clear()
                        _queue.addAll(played)
                        _queue.addAll(orderedTail)
                        com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                        updateQueueState()
                        refreshPreloadedNext()
                    }
                    launchLiveStressRunner()
                }
            }
        } else {
            launchLiveStressRunner()
        }
    }

    private fun launchLiveStressRunner() {
        com.alananasss.kittytune.audio.automix.AutomixStressRunner.startLiveJump(
            context = context,
            getCurrentTrack = { currentTrack },
            getNextTrack = {
                val idx = upcomingQueueIndex()
                if (idx != null) _queue.getOrNull(idx) else null
            },
            getQueueStats = { currentQueueIndex to _queue.size },
            advanceTrackOnStall = { playNext(manual = false, isCrossfade = false) },
        )
    }

    fun startAutomixBatchStressTest() {
        val order = com.alananasss.kittytune.audio.automix.AutomixStressRunner.orderMode.value
        val snapshot = if (order == com.alananasss.kittytune.audio.automix.AutomixStressRunner.OrderMode.QUEUE &&
            currentQueueIndex in _queue.indices
        ) {
            _queue.subList(currentQueueIndex, _queue.size).toList()
        } else {
            _queue.toList()
        }
        com.alananasss.kittytune.audio.automix.AutomixStressRunner.startBatchDryRun(
            context = context,
            tracksSnapshot = snapshot,
            order = order,
        )
    }

    fun stopAutomixStressTest() {
        com.alananasss.kittytune.audio.automix.AutomixStressRunner.stop()
    }

    init {
        followLyricsForTranslation()
    }
}

private fun incrementPlayCount() {
    val achievements = listOf(
        "plays_1", "plays_100", "plays_1000", "plays_5000",
        "plays_10000", "plays_20000", "plays_50000", "plays_100000"
    )
    achievements.forEach { AchievementManager.increment(it) }

}
