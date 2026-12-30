package com.alananasss.kittytune.ui.player.mix

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.alananasss.kittytune.audio.automix.BeatLock
import com.alananasss.kittytune.audio.automix.BeatLockSync
import com.alananasss.kittytune.audio.automix.EffectTransitionMode
import com.alananasss.kittytune.audio.automix.LoopTransitionMode
import com.alananasss.kittytune.audio.automix.MixDspBridge
import com.alananasss.kittytune.audio.automix.MixDspProcessor
import com.alananasss.kittytune.audio.automix.MixPreset
import com.alananasss.kittytune.audio.automix.MixTimingAudioSink
import com.alananasss.kittytune.audio.automix.AutomixEngineConfig
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.audio.automix.MixTransitionPresets
import com.alananasss.kittytune.audio.automix.PrerenderedSeamAudioProcessor
import com.alananasss.kittytune.audio.automix.SeamPrerenderer
import com.alananasss.kittytune.audio.automix.SignalsmithStretchProcessor
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.BeatInfoEntity
import com.alananasss.kittytune.audio.automix.TempoMatchMode
import com.alananasss.kittytune.audio.automix.TransitionConfig
import com.alananasss.kittytune.audio.automix.bassLevelAt
import com.alananasss.kittytune.audio.automix.curveLevelAt
import com.alananasss.kittytune.audio.automix.engineStyleForMixPreset
import com.alananasss.kittytune.audio.automix.volumeInAt
import com.alananasss.kittytune.audio.automix.volumeOutAt
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.ResolvedStream
import com.alananasss.kittytune.data.SoundCloudDrmCallback
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.utils.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class TransitionPreviewPlayer(
    private val context: Context,
    private val trackA: Track,
    private val trackB: Track,
) {

    private class Deck(
        val player: ExoPlayer,
        val mixDsp: MixDspProcessor,
        val seamProcessor: PrerenderedSeamAudioProcessor,
        val signalsmith: SignalsmithStretchProcessor,
        val stereoNormalizer: com.alananasss.kittytune.audio.automix.StereoNormalizerAudioProcessor,
        val safetyLimiter: com.alananasss.kittytune.audio.normalization.SafetyLimiterProcessor,
    ) {
        var failed = false
    }

    private class PreviewAudioProcessorChain(
        userProcessors: Array<androidx.media3.common.audio.AudioProcessor>,
        private val signalsmith: SignalsmithStretchProcessor,
    ) : DefaultAudioSink.DefaultAudioProcessorChain(*userProcessors) {

        private fun signalsmithActive(): Boolean =
            SignalsmithStretchProcessor.available && AutomixEngineConfig.useSignalsmithStretch()

        override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
            if (signalsmithActive()) {
                signalsmith.applyPlaybackParameters(playbackParameters.speed, playbackParameters.pitch)
                super.applyPlaybackParameters(PlaybackParameters.DEFAULT)
                return playbackParameters
            }
            signalsmith.setSpeed(1f)
            signalsmith.setPitch(1f)
            return super.applyPlaybackParameters(playbackParameters)
        }

        override fun getMediaDuration(playoutDuration: Long): Long {
            if (signalsmith.isStretching()) {
                return signalsmith.getMediaDuration(playoutDuration)
            }
            return super.getMediaDuration(playoutDuration)
        }
    }

    enum class PrepareState { RESOLVING, READY, NO_AUDIO }

    private val _prepareState = kotlinx.coroutines.flow.MutableStateFlow(PrepareState.RESOLVING)
    val prepareState: kotlinx.coroutines.flow.StateFlow<PrepareState> = _prepareState

    private var deckA: Deck? = null
    private var deckB: Deck? = null
    private var prepared = false
    @Volatile private var released = false

    @Volatile
    private var beatLockRatio: Float = 1f

    @Volatile
    private var harmonicPitchRatio: Float = 1f

    private var lastTempoMode: TempoMatchMode = TempoMatchMode.AUTO
    private var lastTempoMatched: Boolean = false
    private var beatInfoA: BeatInfoEntity? = null
    private var beatInfoB: BeatInfoEntity? = null
    private var resolvedStreamA: ResolvedStream? = null

    private val previewScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var previewStemJob: Job? = null
    private var previewStemKey: String? = null
    @Volatile private var preparedOutStem: SeamPrerenderer.PreparedOutgoingStem? = null
    @Volatile private var preparedOutStemKey: String? = null
    private var previewStemActiveForRun = false

    @Volatile
    private var startRequested = false

    private var audioRunning = false

    private var awaitingSeekReady = false

    private var previewBeatLock: BeatLock? = null
    private var prerollStartedForRun = false
    private var beatLockSettledForRun = false

    val isAudioRunning: Boolean
        get() = audioRunning

    private var lastTailWet = 0f
    private var lastTailDelayMs = 95f
    private var lastTailFeedback = 0.30f
    private var tailOwnsOutDeck = false

    private var config = TransitionConfig()
    private var overlapMs = 0L

    private var defaultIncomingMs = 0L

    private var armedLeadInMs = 0L

    private var zoneEntered = false
    private var incomingReleased = false
    private var loopArmedForRun = false

    private var zoneOpenedAtMs = 0L

    private var beatMs = 500f

    private var mainPlaybackPaused = false

    suspend fun prepare() {
        if (prepared || released) return
        _prepareState.value = PrepareState.RESOLVING
        suspend fun resolveWithLocalFallback(track: Track): ResolvedStream? {
            val direct = runCatching { StreamResolver.resolveStreamWithDrm(context, track) }.getOrNull()
            if (direct != null && direct.url.isNotBlank()) return direct
            val local = runCatching { com.alananasss.kittytune.data.DownloadManager.getLocalTrack(track.id) }.getOrNull()
            val lp = local?.localAudioPath.orEmpty()
            if (lp.isEmpty()) return null
            return if (lp.startsWith("exo_cache://")) {
                com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, lp)?.let { dl ->
                    ResolvedStream(dl.url, licenseAuthToken = dl.license, source = "local")
                }
            } else if (lp.startsWith("content://") || java.io.File(lp).exists()) {
                ResolvedStream(lp, source = "local")
            } else null
        }

        val (resolved, beatPair) = coroutineScope {
            val a = async(Dispatchers.IO) { resolveWithLocalFallback(trackA) }
            val b = async(Dispatchers.IO) { resolveWithLocalFallback(trackB) }
            val bi = async(Dispatchers.IO) {
                runCatching {
                    val dao = AppDatabase.getDatabase(context).beatInfoDao()
                    dao.getBeatInfo(trackA.id.toString()) to dao.getBeatInfo(trackB.id.toString())
                }.getOrDefault(null to null)
            }
            (a.await() to b.await()) to bi.await()
        }
        if (prepared || released) return
        beatInfoA = beatPair.first
        beatInfoB = beatPair.second
        resolvedStreamA = resolved.first
        recomputeHarmonicPitch()
        withContext(Dispatchers.Main) {
            if (prepared || released) return@withContext
            deckA = resolved.first?.let { buildDeck(it) }
            deckB = resolved.second?.let { buildDeck(it) }
            prepared = true
            schedulePreviewStemIfEligible()
            _prepareState.value = when {
                deckA != null && deckB != null -> PrepareState.READY
                deckA != null || deckB != null -> PrepareState.READY
                else -> PrepareState.NO_AUDIO
            }
            Log.d(
                TAG,
                "Preview decks ready (A=${deckA != null}, B=${deckB != null}); " +
                    "startRequested=$startRequested",
            )
            trySyncStart()
        }
    }

    fun arm(newConfig: TransitionConfig, overlapDurationMs: Long, realBpm: Float = 0f) {
        config = newConfig
        overlapMs = overlapDurationMs.coerceAtLeast(1L)
        beatMs = when {
            realBpm > 0f -> 60_000f / realBpm.coerceIn(60f, 200f)
            config.duration.beats > 0 -> overlapMs.toFloat() / config.duration.beats
            else -> 500f
        }
        if (prepared && !released) {
            schedulePreviewStemIfEligible()
        }
    }

    fun currentZoneProgress(): Float? {
        if (!audioRunning || overlapMs <= 0L) return null
        val a = deckA?.takeIf { !it.failed }
        val b = deckB?.takeIf { !it.failed }
        if (a != null && a.player.playbackState != Player.STATE_ENDED &&
            (!zoneEntered || a.player.isPlaying)
        ) {
            val zStart = zoneStartMs(a.player.duration, trackA)
            val posA = a.player.currentPosition
            return ((posA - zStart).toDouble() / overlapMs.toDouble()).toFloat()
        }
        if (incomingReleased && b != null && b.player.isPlaying) {
            val entryB = incomingEntryMs(b.player.duration)
            val ratio = if (beatLockRatio > 0f) beatLockRatio.toDouble() else 1.0
            val elapsedZoneMs = incomingDelayMs().toDouble() + (b.player.currentPosition - entryB).toDouble() / ratio
            return (elapsedZoneMs / overlapMs.toDouble()).toFloat()
        }
        if (zoneEntered && zoneOpenedAtMs > 0L) {
            val elapsed = (android.os.SystemClock.elapsedRealtime() - zoneOpenedAtMs).coerceAtLeast(0L)
            return (elapsed.toDouble() / overlapMs.toDouble()).toFloat()
        }
        return null
    }

    fun updateCurves(newConfig: TransitionConfig) {
        config = newConfig
        if (audioRunning || prepared) {
            schedulePreviewStemIfEligible()
            armMixDspAutomations()
        }
    }

    fun updateOutgoingAnchor(zoneStartMsValue: Long) {
        config = config.copy(zoneStartMs = zoneStartMsValue)
        schedulePreviewStemIfEligible()
        if (!audioRunning) {
            deckA?.takeIf { !it.failed }?.let { deck ->
                runCatching { deck.player.seekTo(previewStartMs(deck.player.duration)) }
            }
            return
        }
        armMixDspAutomations()
        deckA?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                val zStart = zoneStartMs(deck.player.duration, trackA)
                if (zoneEntered) {
                    val elapsedMs = (android.os.SystemClock.elapsedRealtime() - zoneOpenedAtMs)
                        .coerceAtLeast(0L)
                    deck.player.seekTo((zStart + elapsedMs).coerceAtLeast(0L))
                } else {
                    deck.player.seekTo((zStart - armedLeadInMs).coerceAtLeast(0L))
                }
            }
        }
    }

    private fun recomputeHarmonicPitch() {
        val wantPitch = lastTempoMode != TempoMatchMode.ORIGINAL &&
            lastTempoMatched &&
            AutomixEngineConfig.useSignalsmithStretch() &&
            AutomixEngineConfig.isHarmonicPitchShiftEnabled()
        if (!wantPitch) {
            harmonicPitchRatio = 1f
            return
        }
        val a = beatInfoA
        val b = beatInfoB
        val shift = AutomixManager.computeHarmonicPitchShift(
            outKeyClass = a?.keyPitchClass,
            outIsMinor = a?.keyIsMinor,
            inKeyClass = b?.keyPitchClass,
            inIsMinor = b?.keyIsMinor,
        )
        harmonicPitchRatio = shift?.pitchRatio ?: 1f
    }

    fun setTempoPair(outBpm: Float, inBpm: Float, mode: TempoMatchMode = TempoMatchMode.AUTO) {
        lastTempoMode = mode
        val (canMatch, ratio) = calculateSpotifyBpmMatch(outBpm, inBpm)
        beatLockRatio = when (mode) {
            TempoMatchMode.ORIGINAL -> {
                lastTempoMatched = false
                1f
            }
            TempoMatchMode.MATCH -> {
                val (forcedOk, forcedRatio) = calculateForcedBpmMatch(outBpm, inBpm)
                lastTempoMatched = forcedOk
                if (forcedOk) forcedRatio else 1f
            }
            TempoMatchMode.AUTO -> {
                lastTempoMatched = canMatch
                if (canMatch) ratio else 1f
            }
        }
        recomputeHarmonicPitch()
        deckB?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                deck.player.playbackParameters = PlaybackParameters(beatLockRatio, harmonicPitchRatio)
            }
        }
        if (audioRunning || prepared) {
            schedulePreviewStemIfEligible()
            armMixDspAutomations()
        }
    }

    fun updateIncomingOffset(incomingStartMs: Long) {
        config = config.copy(userNudgeOffsetMs = incomingStartMs)
        schedulePreviewStemIfEligible()
        armMixDspAutomations()
        if (!audioRunning) return
        deckB?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                val entry = incomingEntryMs(deck.player.duration)
                val delayB = incomingDelayMs()
                if (zoneEntered) {
                    val elapsedMs = (android.os.SystemClock.elapsedRealtime() - zoneOpenedAtMs)
                        .coerceAtLeast(0L)
                    if (elapsedMs < delayB) {
                        incomingReleased = false
                        deck.player.pause()
                        deck.player.volume = 0f
                        deck.player.seekTo(0L)
                    } else {
                        val bElapsed = elapsedMs - delayB
                        val scaled = (bElapsed * (if (beatLockRatio > 0f) beatLockRatio else 1f)).toLong()
                        deck.player.seekTo((entry + scaled).coerceAtLeast(0L))
                        if (!incomingReleased) {
                            incomingReleased = true
                            deck.player.playbackParameters = PlaybackParameters(beatLockRatio, harmonicPitchRatio)
                            deck.player.play()
                        }
                    }
                } else {
                    val parkMs = computePreviewBeatLockSync()?.prerollStartMs ?: entry
                    deck.player.seekTo(parkMs)
                }
            }
        }
    }

    fun setIncomingDefaultEntryMs(ms: Long) {
        defaultIncomingMs = ms.coerceAtLeast(0L)
        if (!audioRunning) {
            deckB?.takeIf { !it.failed }?.let { deck ->
                runCatching { deck.player.seekTo(incomingEntryMs(deck.player.duration)) }
            }
        }
    }

    fun start() {
        armedLeadInMs = computeArmedLeadInMs()
        if (!prepared) {
            startRequested = true
            return
        }
        startRequested = true
        audioRunning = false
        awaitingSeekReady = true
        seekPreviewStart()
        updateFrame(-1f)
        trySyncStart()
    }

    fun effectiveLeadInMs(): Long = armedLeadInMs.coerceIn(0L, PREVIEW_LEAD_IN_MS)

    fun pauseAndReset() {
        startRequested = false
        audioRunning = false
        awaitingSeekReady = false
        zoneEntered = false
        incomingReleased = false
        prerollStartedForRun = false
        beatLockSettledForRun = false
        previewBeatLock = null
        loopArmedForRun = false
        zoneOpenedAtMs = 0L
        resetTailState()
        clearFrameProcessors()
        val sync = computePreviewBeatLockSync()
        deckA?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                deck.player.pause()
                if (deck.player.playbackParameters.speed != 1f) {
                    deck.player.playbackParameters = PlaybackParameters(1f, 1f)
                }
                deck.player.seekTo(previewStartMs(deck.player.duration))
            }
        }
        deckB?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                deck.player.pause()
                deck.player.volume = 0f
                deck.player.seekTo(sync?.prerollStartMs ?: incomingEntryMs(deck.player.duration))
            }
        }
    }

    fun updateFrame(progress: Float) {
        if (progress < 0f) {
            deckA?.takeIf { !it.failed }?.player?.volume = 1f
            deckB?.takeIf { !it.failed }?.player?.volume = 0f
            val relMs = (progress * overlapMs).toLong()
            val lock = previewBeatLock
            val earlyPrerollLead = BeatLock.startupLeadMs() + 240L
            if (audioRunning && lock != null && relMs >= -(lock.sync.prerollMs + earlyPrerollLead)) {
                if (!prerollStartedForRun) {
                    val b = deckB?.takeIf { !it.failed }
                    val bReady = b != null && (b.player.playbackState == Player.STATE_READY || relMs >= -650L)
                    if (b != null && bReady) {
                        prerollStartedForRun = true
                        runCatching {
                            b.seamProcessor.preparePrerollRing()
                            b.player.volume = 0f
                            b.player.playbackParameters = PlaybackParameters(lock.matchedSpeed, harmonicPitchRatio)
                            lock.markPlayIssued()
                            b.player.play()
                        }
                    }
                }
                if (prerollStartedForRun) {
                    lock.step()
                }
            }
            return
        }

        if (!zoneEntered) {
            zoneEntered = true
            zoneOpenedAtMs = android.os.SystemClock.elapsedRealtime()
            armMixDspAutomations()
        }
        val delayBMs = incomingDelayMs()
        val zoneElapsedMs = (progress.coerceAtLeast(0f) * overlapMs).toLong()
        if (!incomingReleased && (progress > 1f || zoneElapsedMs >= delayBMs)) {
            incomingReleased = true
            if (prerollStartedForRun && previewBeatLock != null) {
                if (!beatLockSettledForRun) {
                    beatLockSettledForRun = true
                    val lock = previewBeatLock
                    lock?.settle()
                    if (lock != null && kotlin.math.abs(lock.effectiveErrorMs) > 120.0) {
                        deckB?.takeIf { !it.failed }?.let { b ->
                            runCatching {
                                val targetMs = incomingEntryMs(b.player.duration.coerceAtLeast(0L))
                                b.seamProcessor.clearSeam()
                                b.player.seekTo(targetMs)
                                armMixDspAutomations(0L)
                            }
                        }
                    }
                }
            } else {
                releaseIncomingDeck()
            }
        }

        if (progress > 1f) {
            val incomingAlive = deckB?.let { !it.failed } == true
            val ringMs = ((lastTailDelayMs + 150f) * 3f).coerceIn(400f, 1_400f)
            val phase = if (overlapMs > 0L) {
                (((progress - 1f) * overlapMs) / ringMs).coerceIn(0f, 1f)
            } else 1f
            val tailRings = incomingAlive && tailOwnsOutDeck && lastTailWet > 0.05f && phase < 1f
            deckA?.takeIf { !it.failed }?.let { deck ->
                runCatching {
                    if (tailRings) {
                        deck.player.volume = lastTailWet * 0.85f * (1f - phase * 0.7f)
                    } else {
                        if (incomingAlive) deck.player.pause()
                        deck.player.volume = if (incomingAlive) 0f else 1f
                    }
                }
            }
            deckB?.takeIf { !it.failed }?.player?.volume = 1f
            clearFrameProcessors(keepOutTail = tailRings)
            return
        }

        val t = progress.coerceIn(0f, 1f)

        if (config.preset == MixPreset.NO_TRANSITION) {
            deckA?.takeIf { !it.failed }?.let { deck ->
                runCatching {
                    deck.player.pause()
                    deck.player.volume = 0f
                }
            }
            deckB?.takeIf { !it.failed }?.player?.volume = 1f
            clearFrameProcessors()
            return
        }

        val previewEngineStyle = if (!config.hasAnyCustomCurves && config.preset != MixPreset.CUSTOM) {
            engineStyleForMixPreset(config.preset)
        } else null
        val previewEngineFrame = previewEngineStyle?.let { style ->
            val previewBpm = if (beatMs > 0f) 60_000f / beatMs else 120f
            val previewBeats = if (beatMs > 0f && overlapMs > 0L) {
                (overlapMs / beatMs).toInt().coerceAtLeast(1)
            } else style.defaultPhraseBeats
            MixTransitionPresets.frame(style, t, previewBeats, previewBpm)
        }

        val targetSpeedA = previewEngineFrame?.speedOut?.coerceIn(MixTransitionPresets.MIN_MELT_SPEED, 1f) ?: 1f
        deckA?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                if (kotlin.math.abs(deck.player.playbackParameters.speed - targetSpeedA) > 0.005f) {
                    deck.player.playbackParameters = PlaybackParameters(targetSpeedA, targetSpeedA)
                }
            }
        }

        val gainA = previewEngineFrame?.fadeOut
            ?: curveLevelAt(config.customVolumeOut, t)
            ?: volumeOutAt(config.volumeCurve, t)
        val gainB = previewEngineFrame?.fadeIn
            ?: curveLevelAt(config.customVolumeIn, t)
            ?: volumeInAt(config.volumeCurve, t)

        val wetLevel = previewEngineFrame?.effectWet
            ?: curveLevelAt(config.customEffect, t)
            ?: previewEffectWetAt(config.effectMode, t)
        val effectActive = previewEngineFrame?.let { it.effectWet > 0.001f }
            ?: (config.customEffect.isNotEmpty() || config.effectMode != EffectTransitionMode.NONE)
        val delayBeats = previewEffectDelayBeats(config.effectMode)
        val handTailWithoutMode =
            config.customEffect.isNotEmpty() && config.effectMode == EffectTransitionMode.NONE
        val delayMs = previewEngineFrame?.effectDelayMs ?: when {
            delayBeats > 0f -> delayBeats * beatMs
            handTailWithoutMode -> 0.5f * beatMs
            else -> 95f
        }
        val carrierA = if (effectActive) {
            if (wetLevel > 0.2f && wetLevel > gainA + 0.05f) tailOwnsOutDeck = true
            lastTailWet = wetLevel
            lastTailDelayMs = delayMs
            lastTailFeedback = previewEngineFrame?.effectFeedback
                ?: if (handTailWithoutMode) 0.45f else previewEffectFeedback(config.effectMode)
            if (tailOwnsOutDeck && wetLevel > 0.001f) maxOf(gainA, wetLevel * 0.85f) else gainA
        } else {
            lastTailWet = 0f
            tailOwnsOutDeck = false
            gainA
        }
        if (previewStemActiveForRun && deckA?.seamProcessor?.isOutgoingStemActive() == true) {
            val u = ((t - 0.02f) / 0.30f).coerceIn(0f, 1f)
            val stemIn = kotlin.math.sin(u * (kotlin.math.PI * 0.5)).toFloat()
            deckA?.takeIf { !it.failed }?.player?.volume = 1f
            deckB?.takeIf { !it.failed }?.player?.volume = if (incomingReleased) stemIn else 0f
        } else {
            val effectiveGainB = if (incomingReleased) gainB else 0f
            val mixDspArmed = deckA?.mixDsp?.automation != null || deckB?.mixDsp?.automation != null
            val sumEnergy = carrierA * carrierA + effectiveGainB * effectiveGainB
            val overlapHeadroom = if (!mixDspArmed && sumEnergy > 1.05f) {
                (1f / kotlin.math.sqrt(sumEnergy)).coerceIn(0.72f, 1f)
            } else 1f
            deckA?.takeIf { !it.failed }?.player?.volume = carrierA * overlapHeadroom
            deckB?.takeIf { !it.failed }?.player?.volume = effectiveGainB * overlapHeadroom
        }
    }


    private fun computePreviewLoopSpanMs(): Long {
        val beats = previewLoopBeats(config.loopMode)
        if (beats <= 0 || beatMs <= 0f) return 0L
        val maxBeats = kotlin.math.floor((overlapMs / 2f) / beatMs).toInt()
        val effectiveBeats = beats.coerceAtMost(maxBeats.coerceAtLeast(0))
        if (effectiveBeats < 1) return 0L
        val spanMs = (effectiveBeats * beatMs).toLong()
        return if (spanMs >= 250L) spanMs else 0L
    }

    private fun computePreviewBeatLockSync(): BeatLockSync? {
        val a = deckA?.takeIf { !it.failed } ?: return null
        val b = deckB?.takeIf { !it.failed } ?: return null
        if (config.preset == MixPreset.NO_TRANSITION) return null
        val zStart = zoneStartMs(a.player.duration, trackA)
        val entryB = incomingEntryMs(b.player.duration)
        val ratio = if (beatLockRatio > 0f) beatLockRatio.toDouble() else 1.0
        return BeatLock.syncFor(
            outPointMs = zStart,
            inStartMs = entryB,
            speed = ratio,
            incomingDelayMs = incomingDelayMs(),
            maxLeadInMs = armedLeadInMs,
        )
    }

    private fun createPreviewBeatLock(sync: BeatLockSync?, a: Deck?, b: Deck?): BeatLock? {
        if (sync == null || a == null || b == null) return null
        return BeatLock(
            sync = sync,
            outgoing = a.player,
            incoming = b.player,
            baseSpeed = 1f,
            basePitch = harmonicPitchRatio,
            logTag = TAG,
            onLockDelayMs = { delayMs ->
                b.seamProcessor.setPrerollDelayMs(delayMs)
                armMixDspAutomations(inDelayMs = Math.round(delayMs))
            },
        )
    }

    private fun currentPreviewStemKey(): String? {
        if (!AutomixEngineConfig.isStemMixReady()) return null
        if (config.hasAnyCustomCurves || config.preset == MixPreset.NO_TRANSITION || config.preset == MixPreset.CUSTOM) return null
        val style = engineStyleForMixPreset(config.preset)
        if (style != null && !SeamPrerenderer.isStemEligibleStyle(style)) return null
        if (overlapMs !in 5_600L..12_500L) return null
        if (!lastTempoMatched && kotlin.math.abs(harmonicPitchRatio - 1f) < 0.001f) return null
        if (kotlin.math.abs(beatLockRatio - 1f) > 0.100f) return null
        val aDur = deckA?.player?.duration ?: C.TIME_UNSET
        val bDur = deckB?.player?.duration ?: C.TIME_UNSET
        val zStart = zoneStartMs(aDur, trackA)
        val entryB = incomingEntryMs(bDur)
        return "$zStart:$entryB:$overlapMs:${config.preset}:${"%.3f".format(beatLockRatio)}"
    }

    private fun schedulePreviewStemIfEligible() {
        if (released || !prepared) return
        val key = currentPreviewStemKey()
        val streamA = resolvedStreamA
        if (key == null || streamA == null || streamA.url.isBlank()) {
            previewStemJob?.cancel()
            previewStemJob = null
            previewStemKey = null
            if (previewStemActiveForRun && !zoneEntered) {
                previewStemActiveForRun = false
                deckA?.seamProcessor?.clearOutgoingStem()
            }
            return
        }
        if (key == preparedOutStemKey && preparedOutStem != null) return
        if (key == previewStemKey && previewStemJob?.isActive == true) return
        previewStemJob?.cancel()
        previewStemKey = key
        val aDur = deckA?.player?.duration ?: C.TIME_UNSET
        val bDur = deckB?.player?.duration ?: C.TIME_UNSET
        val zStart = zoneStartMs(aDur, trackA)
        val entryB = incomingEntryMs(bDur)
        val ovMs = overlapMs
        val ratio = if (beatLockRatio > 0f) beatLockRatio.toDouble() else 1.0
        val outPeriodMs = beatMs.toDouble().coerceIn(250.0, 1_500.0)
        val pairLabel = "${trackA.id}->${trackB.id}"
        previewStemJob = previewScope.launch {
            delay(380L)
            if (!isActive || released || previewStemKey != key) return@launch
            val stem = SeamPrerenderer.prepareOutgoingStemForPreview(
                context = context,
                pairLabel = pairLabel,
                outUrl = streamA.url,
                outDrmToken = streamA.licenseAuthToken,
                nextTrackId = trackB.id.toString(),
                triggerTimeMs = zStart,
                incomingStartMs = entryB,
                overlapMs = ovMs,
                ratio = ratio,
                outPeriodMs = outPeriodMs,
                shouldCancel = { !isActive || released || previewStemKey != key },
            )
            if (!isActive || released || previewStemKey != key) return@launch
            withContext(Dispatchers.Main) {
                if (released || previewStemKey != key) return@withContext
                preparedOutStem = stem
                preparedOutStemKey = if (stem != null) key else null
                if (stem != null && !zoneEntered) {
                    deckA?.takeIf { !it.failed }?.seamProcessor?.armOutgoingStem(stem)
                    previewStemActiveForRun = true
                    armMixDspAutomations()
                }
            }
        }
    }

    private fun armOutgoingStemIfReady(forFlush: Boolean) {
        val key = currentPreviewStemKey()
        val stem = preparedOutStem
        val a = deckA?.takeIf { !it.failed }
        if (key != null && stem != null && key == preparedOutStemKey && a != null) {
            if (forFlush) a.seamProcessor.armOutgoingStemForNextFlush(stem)
            else a.seamProcessor.armOutgoingStem(stem)
            previewStemActiveForRun = true
        } else {
            previewStemActiveForRun = false
            a?.seamProcessor?.clearOutgoingStem()
        }
    }

    private fun armMixDspAutomations(inDelayMs: Long = Math.round(previewBeatLock?.lockedDelayMs ?: 0.0)) {
        val a = deckA?.takeIf { !it.failed }
        val b = deckB?.takeIf { !it.failed }
        val bpm = if (beatMs > 0f) 60_000f / beatMs else 120f
        val loopSpan = computePreviewLoopSpanMs()
        val stemArmed = previewStemActiveForRun && a?.seamProcessor?.isOutgoingStemActive() == true
        if (a != null) {
            if (stemArmed) {
                a.mixDsp.automation = null
            } else {
                val zStart = zoneStartMs(a.player.duration, trackA)
                a.mixDsp.automation = MixDspBridge.buildAutomation(
                    config = config,
                    outgoing = true,
                    windowStartMs = zStart,
                    windowDurationMs = overlapMs,
                    bpm = bpm,
                    loopSpanMs = loopSpan,
                )
            }
        }
        if (b != null) {
            val entryB = incomingEntryMs(b.player.duration) + inDelayMs.coerceAtLeast(0L)
            val ratio = if (beatLockRatio > 0f) beatLockRatio.toDouble() else 1.0
            b.mixDsp.automation = if (stemArmed) {
                MixDspBridge.buildStemIncomingAutomation(
                    windowStartMs = entryB,
                    windowDurationMs = overlapMs,
                    incomingSpeed = ratio,
                )
            } else {
                MixDspBridge.buildAutomation(
                    config = config,
                    outgoing = false,
                    windowStartMs = entryB,
                    windowDurationMs = overlapMs,
                    bpm = bpm,
                    incomingSpeed = ratio,
                )
            }
        }
    }

    fun restartRun() {
        zoneEntered = false
        incomingReleased = false
        prerollStartedForRun = false
        beatLockSettledForRun = false
        loopArmedForRun = false
        zoneOpenedAtMs = 0L
        resetTailState()
        val sync = computePreviewBeatLockSync()
        deckB?.seamProcessor?.clearSeam()
        armOutgoingStemIfReady(forFlush = true)
        previewBeatLock = createPreviewBeatLock(sync, deckA, deckB)
        armMixDspAutomations(0L)
        deckA?.takeIf { !it.failed }?.let {
            runCatching {
                it.player.seekTo(previewStartMs(it.player.duration))
                if (it.player.playbackParameters.speed != 1f) {
                    it.player.playbackParameters = PlaybackParameters(1f, 1f)
                }
                if (startRequested) it.player.play()
            }
        }
        deckB?.takeIf { !it.failed }?.let {
            runCatching {
                it.player.pause()
                it.player.volume = 0f
                it.player.playbackParameters = PlaybackParameters(beatLockRatio, harmonicPitchRatio)
                it.player.seekTo(sync?.prerollStartMs ?: incomingEntryMs(it.player.duration))
            }
        }
    }

    private fun seekPreviewStart() {
        zoneEntered = false
        incomingReleased = false
        prerollStartedForRun = false
        beatLockSettledForRun = false
        zoneOpenedAtMs = 0L
        resetTailState()
        val sync = computePreviewBeatLockSync()
        deckB?.seamProcessor?.clearSeam()
        armOutgoingStemIfReady(forFlush = true)
        previewBeatLock = createPreviewBeatLock(sync, deckA, deckB)
        armMixDspAutomations(0L)
        deckA?.takeIf { !it.failed }?.let {
            runCatching {
                if (it.player.playbackParameters.speed != 1f) {
                    it.player.playbackParameters = PlaybackParameters(1f, 1f)
                }
                it.player.seekTo(previewStartMs(it.player.duration))
            }
        }
        deckB?.takeIf { !it.failed }?.let {
            runCatching {
                it.player.pause()
                it.player.volume = 0f
                it.player.seekTo(sync?.prerollStartMs ?: incomingEntryMs(it.player.duration))
            }
        }
    }

    private fun resetTailState() {
        lastTailWet = 0f
        lastTailDelayMs = 95f
        lastTailFeedback = 0.30f
        tailOwnsOutDeck = false
    }

    fun release() {
        released = true
        previewStemJob?.cancel()
        previewStemJob = null
        previewScope.cancel()
        preparedOutStem = null
        preparedOutStemKey = null
        previewStemActiveForRun = false
        startRequested = false
        audioRunning = false
        zoneEntered = false
        prepared = false
        _prepareState.value = PrepareState.NO_AUDIO
        previewBeatLock = null
        listOfNotNull(deckA, deckB).forEach { deck ->
            runCatching {
                deck.seamProcessor.clearSeam()
                deck.signalsmith.clearReleaseOverride()
                deck.mixDsp.automation = null
                deck.player.playbackParameters = PlaybackParameters(1f)
                deck.player.stop()
                deck.player.clearMediaItems()
                deck.player.release()
            }.onFailure { Log.w(TAG, "Preview deck release failed", it) }
        }
        deckA = null
        deckB = null
    }


    private fun trySyncStart() {
        if (!startRequested || audioRunning) return
        val decks = listOfNotNull(deckA, deckB).filter { !it.failed }
        if (decks.isEmpty()) return
        if (decks.any { it.player.playbackState != Player.STATE_READY }) return
        armedLeadInMs = computeArmedLeadInMs()
        val aDeck = deckA?.takeIf { !it.failed }
        val bDeck = deckB?.takeIf { !it.failed }
        val sync = computePreviewBeatLockSync()
        val targetA = aDeck?.let { previewStartMs(it.player.duration) } ?: 0L
        val targetB = bDeck?.let { sync?.prerollStartMs ?: incomingEntryMs(it.player.duration) } ?: 0L
        val aParked = aDeck == null || kotlin.math.abs(aDeck.player.currentPosition - targetA) <= 60L
        val bParked = bDeck == null || kotlin.math.abs(bDeck.player.currentPosition - targetB) <= 60L
        if (!awaitingSeekReady && (!aParked || !bParked)) {
            awaitingSeekReady = true
            seekPreviewStart()
            return
        }
        awaitingSeekReady = false
        if (!mainPlaybackPaused) {
            runCatching {
                if (MusicManager.player.isPlaying) MusicManager.player.pause()
            }
            mainPlaybackPaused = true
        }
        bDeck?.seamProcessor?.clearSeam()
        armOutgoingStemIfReady(forFlush = false)
        previewBeatLock = createPreviewBeatLock(sync, aDeck, bDeck)
        prerollStartedForRun = false
        beatLockSettledForRun = false
        armMixDspAutomations(0L)
        decks.forEach { deck -> runCatching {
            if (deck === deckB) {
                deck.player.pause()
                deck.player.volume = 0f
                deck.player.playbackParameters = PlaybackParameters(beatLockRatio, harmonicPitchRatio)
            } else {
                deck.player.play()
            }
        } }
        audioRunning = true
    }

    private fun computeArmedLeadInMs(): Long {
        val deck = deckA?.takeIf { !it.failed }
        val duration = deck?.player?.duration
            ?.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: trackA.actualDurationMs.takeIf { it > 0L }
            ?: return PREVIEW_LEAD_IN_MS
        val zoneStart = zoneStartMs(duration, trackA)
        return if (zoneStart <= 0L) 0L else PREVIEW_LEAD_IN_MS.coerceAtMost(zoneStart)
    }

    private fun previewStartMs(deckDurationMs: Long): Long =
        (zoneStartMs(deckDurationMs, trackA) - armedLeadInMs).coerceAtLeast(0L)

    private fun zoneStartMs(deckDurationMs: Long, outgoing: Track): Long {
        val duration = deckDurationMs
            .takeIf { it != C.TIME_UNSET && it > 0L }
            ?: outgoing.actualDurationMs.takeIf { it > 0L }
            ?: return 0L
        config.zoneStartMs.takeIf { it >= 0L }?.let { anchor ->
            val maxStart = (duration - 1_500L).coerceAtLeast(0L)
            return anchor.coerceIn(0L, maxStart)
        }
        return (duration - overlapMs).coerceIn(0L, (duration - 1).coerceAtLeast(0L))
    }

    private fun incomingDelayMs(): Long {
        val raw = config.userNudgeOffsetMs
        return if (raw <= -2L) (-raw).coerceAtMost((overlapMs - 500L).coerceAtLeast(0L)) else 0L
    }

    private fun incomingEntryMs(deckDurationMs: Long): Long {
        val raw = config.userNudgeOffsetMs
        if (raw <= -2L) return 0L
        val base = if (raw >= 0L) raw else defaultIncomingMs
        if (base <= 0L) return 0L
        val duration = deckDurationMs.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: return base
        return base.coerceAtMost((duration - 1_500L).coerceAtLeast(0L))
    }

    private fun releaseIncomingDeck() {
        if (zoneOpenedAtMs == 0L) {
            zoneOpenedAtMs = android.os.SystemClock.elapsedRealtime()
        }
        deckB?.takeIf { !it.failed }?.let { deck ->
            runCatching {
                val entry = incomingEntryMs(deck.player.duration)
                deck.player.playbackParameters = PlaybackParameters(beatLockRatio, harmonicPitchRatio)
                if (kotlin.math.abs(deck.player.currentPosition - entry) > 40L) {
                    deck.player.seekTo(entry)
                }
                deck.player.play()
            }
        }
    }

    private fun clearFrameProcessors(keepOutTail: Boolean = false) {
        if (!keepOutTail) deckA?.mixDsp?.automation = null
        deckB?.mixDsp?.automation = null
    }

    private fun buildDeck(stream: ResolvedStream): Deck {
        val seamProcessor = PrerenderedSeamAudioProcessor()
        val mixDsp = MixDspProcessor()
        val signalsmith = SignalsmithStretchProcessor()
        val stereoNormalizer = com.alananasss.kittytune.audio.automix.StereoNormalizerAudioProcessor()
        val safetyLimiter = com.alananasss.kittytune.audio.normalization.SafetyLimiterProcessor().apply {
            setEnabled(true)
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Config.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        val defaultDataSource = DefaultDataSource.Factory(context, httpFactory)
        val deezerAware = com.alananasss.kittytune.audio.providers.deezer.DeezerAudioAwareDataSourceFactory(defaultDataSource)
        val cacheFactory = ExoCacheManager.getAnalysisCacheFactory(context, deezerAware)

        val token = stream.licenseAuthToken
        var offlineKeySetId: ByteArray? = null
        if (!token.isNullOrEmpty() && !token.contains(".") && token.length < 120) {
            offlineKeySetId = runCatching {
                android.util.Base64.decode(token, android.util.Base64.NO_WRAP)
            }.getOrNull()
        }
        val drmProvider = DrmSessionManagerProvider {
            if (!token.isNullOrEmpty()) {
                val offline = offlineKeySetId
                if (offline != null && offline.isNotEmpty()) {
                    DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .build(LocalMediaDrmCallback(ByteArray(0)))
                        .apply { setMode(DefaultDrmSessionManager.MODE_PLAYBACK, offline) }
                } else {
                    DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(true)
                        .build(SoundCloudDrmCallback(token))
                }
            } else {
                DrmSessionManager.DRM_UNSUPPORTED
            }
        }

        val normalizedUri = if (stream.url.startsWith("/")) {
            android.net.Uri.fromFile(java.io.File(stream.url)).toString()
        } else stream.url
        val mediaItem = MediaItem.Builder().setUri(normalizedUri).apply {
            val isHls = stream.url.contains(".m3u8")
            if (isHls) setMimeType(MimeTypes.APPLICATION_M3U8)
            if (!token.isNullOrEmpty()) {
                setMimeType(MimeTypes.APPLICATION_M3U8)
                setDrmConfiguration(MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).build())
            }
        }.build()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val baseSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessorChain(
                        PreviewAudioProcessorChain(
                            userProcessors = arrayOf(stereoNormalizer, seamProcessor, mixDsp, signalsmith, safetyLimiter),
                            signalsmith = signalsmith,
                        )
                    )
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioTrackBufferSizeProvider(
                        androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                            .setMinPcmBufferDurationUs(400_000)
                            .setMaxPcmBufferDurationUs(800_000)
                            .build()
                    )
                    .build()
                return MixTimingAudioSink(baseSink, mixDsp, seamProcessor)
            }
        }

        val player = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(cacheFactory)
                    .setDrmSessionManagerProvider(drmProvider),
            )
            .setRenderersFactory(renderersFactory)
            .build()
            .apply {
                setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) trySyncStart()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Log.w(TAG, "Preview deck error, dropping it from the preview: ${error.message}")
                        markFailed(this@apply)
                        trySyncStart()
                    }
                })
                setMediaItem(mediaItem)
                prepare()
            }

        return Deck(player, mixDsp, seamProcessor, signalsmith, stereoNormalizer, safetyLimiter)
    }

    private fun markFailed(player: ExoPlayer) {
        listOfNotNull(deckA, deckB).firstOrNull { it.player === player }?.let { deck ->
            deck.failed = true
            runCatching { deck.player.pause() }
        }
    }

    companion object {
        private const val TAG = "TransitionPreview"

        const val PREVIEW_LEAD_IN_MS = 3_000L

        const val PREVIEW_TAIL_OUT_MS = 3_000L


        const val MAX_TEMPO_STRETCH = 0.08f
        const val MAX_TEMPO_RAMP_STRETCH = 0.175f

        fun calculateSpotifyBpmMatch(outBpm: Float, inBpm: Float): Pair<Boolean, Float> {
            if (outBpm <= 0f || inBpm <= 0f) return false to 1f
            val maxStretch = AutomixEngineConfig.effectiveMaxTempoStretch()
            val candidates = if (AutomixEngineConfig.isOctaveBpmMatchAllowed()) {
                listOf(inBpm, inBpm * 2f, inBpm * 0.5f)
            } else {
                listOf(inBpm)
            }
            val bestCandidate = candidates.minByOrNull { kotlin.math.abs(outBpm - it) } ?: inBpm
            val maxDiff = kotlin.math.max(
                AutomixEngineConfig.effectiveMaxBpmDiff(),
                kotlin.math.max(outBpm, bestCandidate) * maxStretch * 1.01f,
            )
            val diff = kotlin.math.abs(outBpm - bestCandidate)
            if (diff <= maxDiff) {
                val ratio = outBpm / bestCandidate
                if (ratio in (1f - maxStretch)..(1f + maxStretch)) {
                    return true to ratio
                }
            }
            return false to 1f
        }

        fun calculateForcedBpmMatch(outBpm: Float, inBpm: Float): Pair<Boolean, Float> {
            if (outBpm <= 0f || inBpm <= 0f) return false to 1f
            val candidates = if (AutomixEngineConfig.isOctaveBpmMatchAllowed()) {
                listOf(inBpm, inBpm * 2f, inBpm * 0.5f)
            } else {
                listOf(inBpm)
            }
            val folded = candidates.minByOrNull { kotlin.math.abs(outBpm - it) } ?: inBpm
            if (folded <= 0f) return false to 1f
            val maxStretch = AutomixEngineConfig.effectiveMaxTempoStretch()
            val ratio = (outBpm / folded).coerceIn(1f - maxStretch, 1f + maxStretch)
            return true to ratio
        }
    }
}


private fun previewEffectWetAt(mode: EffectTransitionMode, x: Float): Float {
    val p = x.coerceIn(0f, 1f)
    return when (mode) {
        EffectTransitionMode.REVERB_OUT_CENTER ->
            MixTransitionPresets.smoothstep(0.05f, 0.35f, p)
        EffectTransitionMode.REVERB_CUT_END ->
            MixTransitionPresets.smoothstep(0.10f, 0.55f, p) *
                (1f - MixTransitionPresets.smoothstep(0.85f, 0.95f, p))
        EffectTransitionMode.REVERB_OUT_END ->
            MixTransitionPresets.smoothstep(0.35f, 0.90f, p)
        EffectTransitionMode.DELAY_HALF_CUT_END,
        EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END ->
            MixTransitionPresets.smoothstep(0.15f, 0.50f, p) *
                (1f - MixTransitionPresets.smoothstep(0.80f, 0.92f, p))
        EffectTransitionMode.ECHO_HALF_CUT_END ->
            MixTransitionPresets.smoothstep(0.10f, 0.45f, p) *
                (1f - MixTransitionPresets.smoothstep(0.75f, 0.90f, p))
        EffectTransitionMode.ECHO_HALF_OUT_END ->
            MixTransitionPresets.smoothstep(0.30f, 0.95f, p)
        EffectTransitionMode.NONE -> 0f
    }
}

private fun previewEffectDelayBeats(mode: EffectTransitionMode): Float = when (mode) {
    EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END -> 0.75f
    EffectTransitionMode.DELAY_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_OUT_END -> 0.5f
    else -> 0f
}

private fun previewEffectFeedback(mode: EffectTransitionMode): Float = when (mode) {
    EffectTransitionMode.REVERB_OUT_CENTER,
    EffectTransitionMode.REVERB_CUT_END,
    EffectTransitionMode.REVERB_OUT_END -> 0.30f
    EffectTransitionMode.DELAY_HALF_CUT_END,
    EffectTransitionMode.DELAY_THREE_QUARTER_CUT_END -> 0.38f
    EffectTransitionMode.ECHO_HALF_CUT_END,
    EffectTransitionMode.ECHO_HALF_OUT_END -> 0.55f
    EffectTransitionMode.NONE -> 0f
}

private fun previewLoopBeats(mode: LoopTransitionMode): Int = when (mode) {
    LoopTransitionMode.NONE -> 0
    LoopTransitionMode.BEAT_1 -> 1
    LoopTransitionMode.BEAT_2 -> 2
    LoopTransitionMode.BEAT_4 -> 4
    LoopTransitionMode.BEAT_8 -> 8
    LoopTransitionMode.BEAT_16 -> 16
}
