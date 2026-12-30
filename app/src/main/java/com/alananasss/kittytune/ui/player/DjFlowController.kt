package com.alananasss.kittytune.ui.player

import android.content.Context
import android.util.Log
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.audio.automix.BeatAnalysisPriority
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.BeatInfoEntity
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.gridTrust
import com.alananasss.kittytune.data.local.trustedAnchorMs
import com.alananasss.kittytune.data.local.trustedAnchorNear
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class DjFlowController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: PlayerPreferences? = null,
    var onSeekTo: ((Long) -> Unit)? = null,
    var onExecuteTransition: ((toTrack: Track?, crossfadeDurationMs: Long) -> Unit)? = null,
    var onRequestAutonomousTransition: ((
        targetTrack: Track,
        startPositionMs: Long,
        crossfadeDurationMs: Long,
        tempoRatio: Float,
        phaseOffsetMs: Long
    ) -> Unit)? = null,
    var onRequestPromoteTrack: ((fromIndex: Int, toIndex: Int) -> Unit)? = null,
    var onRequestPrebuffer: ((targetTrack: Track, startPositionMs: Long) -> Unit)? = null,
    var onRequestAppendToQueue: ((List<Track>) -> Unit)? = null,
    var onRequestPlayTracks: ((List<Track>) -> Unit)? = null
) {
    companion object {
        private const val TAG = "DjFlowController"
        const val MAX_CANDIDATES_LOOKAHEAD = 15
        private const val REPLENISH_CHECK_INTERVAL_MS = 3_000L
    }

    private val _flowState = MutableStateFlow(DjFlowState())
    val flowState: StateFlow<DjFlowState> = _flowState.asStateFlow()

    private val _beatTick = MutableStateFlow(DjBeatTick())
    val beatTick: StateFlow<DjBeatTick> = _beatTick.asStateFlow()

    @Volatile
    var livePhaseOffsetMs: Long = 0L
        private set

    private val beatCache = ConcurrentHashMap<String, BeatInfoEntity>()
    private var evaluationJob: Job? = null
    private var transitionJob: Job? = null
    private var infiniteFetchJob: Job? = null

    @Volatile private var currentTrack: Track? = null
    private var trackInfoJob: Job? = null
    @Volatile private var trackInfoGeneration: Long = 0L
    @Volatile private var currentQueue: List<Track> = emptyList()
    @Volatile private var currentQueueIndex: Int = -1

    @Volatile private var currentPositionMs: Long = 0L
    @Volatile private var currentDurationMs: Long = 0L
    @Volatile private var hasTriggeredForCurrentTrack: Boolean = false
    @Volatile private var hasPrebufferedForCurrentTrack: Boolean = false

    @Volatile private var isTriggerArmed: Boolean = false

    @Volatile private var lastReplenishCheckAt: Long = 0L

    init {
        prefs?.let { p ->
            val isActive = p.getDjFlowEnabled()
            val energyMode = EnergyMode.fromString(p.getDjFlowEnergyMode())
            val isAutonomous = p.getDjFlowAutonomousEnabled()
            val isConstantEnergy = p.getDjFlowConstantEnergy()
            val isAutoReorder = p.getDjFlowAutoReorder()
            val isLoopExt = p.getDjFlowLoopExtension()
            val loopBeats = p.getDjFlowLoopBeats()
            val isInfiniteStream = p.getDjFlowInfiniteStream()
            val category = p.getDjFlowCategory()
            val isAutoStemCut = p.getDjFlowAutoStemCut()

            _flowState.update {
                it.copy(
                    isActive = isActive,
                    energyMode = energyMode,
                    isAutonomousEnabled = isAutonomous,
                    isConstantEnergyEnabled = isConstantEnergy,
                    isAutoReorderEnabled = isAutoReorder,
                    isLoopExtensionEnabled = isLoopExt,
                    loopBeats = loopBeats,
                    isInfiniteStreamEnabled = isInfiniteStream,
                    selectedCategory = category,
                    isAutoStemDropCutEnabled = isAutoStemCut
                )
            }
        }

        scope.launch {
            AutomixManager.onBeatAnalysisCompleted.collect { songId: String ->
                val trackSnapshot = currentTrack
                val queueSnapshot = currentQueue
                val indexSnapshot = currentQueueIndex
                val isCurrent = trackSnapshot?.id?.toString() == songId
                val isInCandidates = queueSnapshot.drop(kotlin.math.max(0, indexSnapshot + 1)).take(MAX_CANDIDATES_LOOKAHEAD).any { it.id.toString() == songId }
                if (isCurrent || isInCandidates) {
                    beatCache.remove(songId)
                    if (isCurrent && trackSnapshot != null) {
                        val updatedInfo = getOrFetchBeatInfo(trackSnapshot)
                        if (updatedInfo != null && updatedInfo.bpm > 0f) {
                            val bpm = updatedInfo.bpm
                            val key = if (updatedInfo.keyPitchClass != null && updatedInfo.keyIsMinor != null) {
                                CamelotKey.fromPitchClass(updatedInfo.keyPitchClass, updatedInfo.keyIsMinor)
                            } else null
                            withContext(Dispatchers.Main) {
                                _flowState.update {
                                    it.copy(
                                        currentBpm = bpm,
                                        currentKey = key
                                    )
                                }
                            }
                        }
                    }
                    evaluateQueueAsync()
                }
            }
        }
    }

    fun enableDjMode(enabled: Boolean) {
        _flowState.update { it.copy(isActive = enabled) }
        prefs?.setDjFlowEnabled(enabled)
        if (enabled) {
            currentTrack?.let { curr ->
                if (!com.alananasss.kittytune.data.MusicManager.isTransitionRunning()) {
                    AutomixManager.maybeAnalyzeBeat(curr, BeatAnalysisPriority.IMMEDIATE)
                }
            }
            evaluateQueueAsync()
        } else {
            clearPhraseLoop()
            clearDjPlanning()
        }
    }

    fun toggleDjMode() {
        enableDjMode(!_flowState.value.isActive)
    }

    fun setAutonomousEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isAutonomousEnabled = enabled) }
        prefs?.setDjFlowAutonomousEnabled(enabled)
    }

    fun setConstantEnergyEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isConstantEnergyEnabled = enabled) }
        prefs?.setDjFlowConstantEnergy(enabled)
    }

    fun setAutoReorderEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isAutoReorderEnabled = enabled) }
        prefs?.setDjFlowAutoReorder(enabled)
    }

    fun setEnergyMode(mode: EnergyMode) {
        _flowState.update { it.copy(energyMode = mode) }
        prefs?.setDjFlowEnergyMode(mode.name)
        evaluateQueueAsync()
    }

    fun setLoopExtensionEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isLoopExtensionEnabled = enabled) }
        prefs?.setDjFlowLoopExtension(enabled)
    }

    fun setLoopBeats(beats: Int) {
        val clamped = beats.coerceIn(2, 32)
        _flowState.update { it.copy(loopBeats = clamped) }
        prefs?.setDjFlowLoopBeats(clamped)
        if (_flowState.value.isLoopActive) {
            activatePhraseLoopAt(currentPositionMs)
        }
    }

    fun toggleCurrentPhraseLoop() {
        if (_flowState.value.isLoopActive) {
            clearPhraseLoop()
        } else {
            activatePhraseLoopAt(currentPositionMs)
        }
    }

    fun activatePhraseLoopAt(positionMs: Long) {
        val bpm = if (_flowState.value.currentBpm > 0f) _flowState.value.currentBpm else 120f
        val beatMs = (60_000f / bpm).toDouble()
        val phraseLengthMs = (beatMs * _flowState.value.loopBeats).toLong().coerceAtLeast(1000L)

        val loopStart = ((positionMs / phraseLengthMs) * phraseLengthMs).coerceAtLeast(0L)
        val loopEnd = (loopStart + phraseLengthMs).coerceAtMost(if (currentDurationMs > 0) currentDurationMs else Long.MAX_VALUE)

        _flowState.update {
            it.copy(
                isLoopActive = true,
                loopRangeMs = Pair(loopStart, loopEnd)
            )
        }
    }

    fun clearPhraseLoop() {
        _flowState.update {
            it.copy(
                isLoopActive = false,
                loopRangeMs = null
            )
        }
    }


    fun setStemLevels(vocal: Float, drum: Float, bass: Float) {
        _flowState.update {
            it.copy(
                vocalStemLevel = vocal,
                drumStemLevel = drum,
                bassStemLevel = bass
            )
        }
        com.alananasss.kittytune.data.MusicManager.setGlobalStemLevels(vocal, drum, bass)
    }

    fun setVocalStem(level: Float) {
        setStemLevels(level, _flowState.value.drumStemLevel, _flowState.value.bassStemLevel)
    }

    fun setDrumStem(level: Float) {
        setStemLevels(_flowState.value.vocalStemLevel, level, _flowState.value.bassStemLevel)
    }

    fun setBassStem(level: Float) {
        setStemLevels(_flowState.value.vocalStemLevel, _flowState.value.drumStemLevel, level)
    }

    fun resetStems() {
        setStemLevels(1.0f, 1.0f, 1.0f)
    }

    fun setAutoStemDropCutEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isAutoStemDropCutEnabled = enabled) }
        prefs?.setDjFlowAutoStemCut(enabled)
    }


    fun setInfiniteStreamEnabled(enabled: Boolean) {
        _flowState.update { it.copy(isInfiniteStreamEnabled = enabled) }
        prefs?.setDjFlowInfiniteStream(enabled)
        if (enabled) {
            checkInfiniteReplenishment()
        }
    }

    fun setSelectedCategory(category: String) {
        _flowState.update { it.copy(selectedCategory = category) }
        prefs?.setDjFlowCategory(category)
    }

    fun searchAndPopulateCategory(query: String, startFreshIfIdle: Boolean = true) {
        infiniteFetchJob?.cancel()
        val cat = query.trim().ifEmpty { "Meine Likes" }
        _flowState.update {
            it.copy(
                selectedCategory = cat,
                isFetchingInfiniteCandidates = true
            )
        }
        prefs?.setDjFlowCategory(cat)

        infiniteFetchJob = scope.launch(Dispatchers.IO) {
            try {
                val candidateTracks = mutableListOf<Track>()
                val isLikes = cat.contains("Likes", ignoreCase = true) || cat.equals("Meine Likes", ignoreCase = true)

                if (isLikes) {
                    val likes = com.alananasss.kittytune.data.LikeRepository.likedTracks.value
                    candidateTracks.addAll(likes)
                } else {
                    val cleanTag = cat.replace(Regex("[^\\p{L}\\p{Nd}\\s]"), "").trim().ifEmpty { cat.trim() }
                    val api = com.alananasss.kittytune.data.network.RetrofitClient.create(context)
                    val resp = api.searchTracks(query = cleanTag, limit = 50)
                    val valid = resp.collection.filter {
                        val dur = it.durationMs ?: it.fullDuration ?: 0L
                        dur > 40_000L && it.media?.transcodings?.isNotEmpty() == true
                    }
                    candidateTracks.addAll(valid)
                }

                val existingIds = currentQueue.map { it.id }.toSet()
                val freshCandidates = candidateTracks.filter { !existingIds.contains(it.id) }
                val pool = if (freshCandidates.isNotEmpty()) freshCandidates else candidateTracks.shuffled()

                if (pool.isNotEmpty()) {
                    val currBpm = _flowState.value.currentBpm
                    val currKey = _flowState.value.currentKey

                    val scored = pool.map { track ->
                        val info = getOrFetchBeatInfo(track)
                        val candBpm = info?.bpm ?: 0f
                        val candKey = if (info?.keyPitchClass != null && info.keyIsMinor != null) {
                            CamelotKey.fromPitchClass(info.keyPitchClass, info.keyIsMinor)
                        } else null

                        HarmonicMixer.scoreCandidate(
                            currentBpm = currBpm,
                            currentKey = currKey,
                            candidateTrack = track,
                            candidateBpm = candBpm,
                            candidateKey = candKey,
                            mode = _flowState.value.energyMode,
                            mixInPointMs = info?.mixInPointMs,
                            mixOutPointMs = info?.mixOutPointMs
                        )
                    }.sortedByDescending { it.score }

                    val tracksToAdd = scored.take(15).map { it.track }
                    if (tracksToAdd.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            if (currentTrack == null && startFreshIfIdle) {
                                onRequestPlayTracks?.invoke(tracksToAdd)
                            } else {
                                onRequestAppendToQueue?.invoke(tracksToAdd)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch songs for category '$cat': ${e.message}", e)
            } finally {
                withContext(Dispatchers.Main) {
                    _flowState.update { it.copy(isFetchingInfiniteCandidates = false) }
                    evaluateQueueAsync()
                }
            }
        }
    }

    private fun checkInfiniteReplenishment() {
        val state = _flowState.value
        if (!state.isActive || !state.isInfiniteStreamEnabled || state.isFetchingInfiniteCandidates) return
        val unplayedCount = currentQueue.size - (currentQueueIndex + 1)
        if (unplayedCount < 5) {
            searchAndPopulateCategory(state.selectedCategory, startFreshIfIdle = false)
        }
    }

    fun onTrackChanged(track: Track?) {
        currentTrack = track
        hasTriggeredForCurrentTrack = false
        hasPrebufferedForCurrentTrack = false
        isTriggerArmed = false

        if (track == null) {
            _flowState.update {
                it.copy(
                    currentBpm = 0f,
                    currentKey = null,
                    transitionPhase = TransitionPhase.IDLE,
                    transitionProgress = 0f,
                    plannedTriggerTimeMs = null,
                    incomingDropPointMs = null,
                    beatsUntilTransition = null
                )
            }
            return
        }

        trackInfoJob?.cancel()
        val generation = ++trackInfoGeneration
        trackInfoJob = scope.launch(Dispatchers.IO) {
            val info = getOrFetchBeatInfo(track)
            if ((info == null || info.bpm <= 0f) && !com.alananasss.kittytune.data.MusicManager.isTransitionRunning()) {
                AutomixManager.maybeAnalyzeBeat(track, BeatAnalysisPriority.IMMEDIATE)
            }
            val bpm = info?.bpm ?: AutomixManager.automixDebugInfo.value?.outBpm ?: 0f
            val key = if (info?.keyPitchClass != null && info.keyIsMinor != null) {
                CamelotKey.fromPitchClass(info.keyPitchClass, info.keyIsMinor)
            } else null

            withContext(Dispatchers.Main) {
                if (generation != trackInfoGeneration || currentTrack?.id != track.id) return@withContext
                _flowState.update {
                    it.copy(
                        currentBpm = bpm,
                        currentKey = key,
                        transitionPhase = TransitionPhase.IDLE,
                        transitionProgress = 0f
                    )
                }
                evaluateQueueAsync()
            }
        }
    }

    fun onQueueUpdated(queue: List<Track>, currentIndex: Int) {
        currentQueue = queue
        currentQueueIndex = currentIndex
        if (!_flowState.value.isActive) {
            clearDjPlanning()
            return
        }
        evaluateQueueAsync()
    }

    private fun clearDjPlanning() {
        evaluationJob?.cancel()
        _flowState.update {
            it.copy(
                nextTrackMatch = null,
                suggestedMatches = emptyList(),
                plannedTriggerTimeMs = null,
                incomingDropPointMs = null,
                plannedTransitionDurationMs = 0L,
                transitionPhase = TransitionPhase.IDLE,
                transitionProgress = 0f,
                sync = it.sync.copy(
                    tempoRatio = 1.0f,
                    phaseOffsetMs = 0L,
                    outgoingGrid = null,
                    incomingGrid = null
                )
            )
        }
    }

    fun onPositionUpdated(positionMs: Long, durationMs: Long) {
        currentPositionMs = positionMs
        currentDurationMs = durationMs

        val state = _flowState.value

        if (state.isLoopActive && state.loopRangeMs != null) {
            val (startMs, endMs) = state.loopRangeMs
            if (positionMs >= endMs - 60L) {
                onSeekTo?.invoke(startMs)
            }
        }

        var barNumber = 1
        var beatInBar = 1
        var beatInPhrase = 1
        var barInPhrase = 1
        var isDownbeat = false
        var beatProgress = 0f
        var phaseOffsetMs = 0L

        val normBpm = HarmonicMixer.normalizeBpm(state.currentBpm)
        if (normBpm > 0f) {
            val periodMs = 60_000.0 / normBpm
            val currInfo = currentTrack?.let { beatCache[it.id.toString()] }
            val phraseAnchor = currInfo?.trustedAnchorNear(positionMs, durationMs) ?: 0L
            val elapsedSinceAnchor = positionMs - phraseAnchor
            val exactBeats = elapsedSinceAnchor / periodMs
            val totalBeats = kotlin.math.floor(exactBeats).toLong()

            beatInBar = Math.floorMod(totalBeats, 4L).toInt() + 1
            barNumber = Math.floorDiv(totalBeats, 4L).toInt() + 1
            beatInPhrase = Math.floorMod(totalBeats, 16L).toInt() + 1
            barInPhrase = Math.floorMod(Math.floorDiv(totalBeats, 4L), 4L).toInt() + 1
            isDownbeat = (beatInBar == 1)
            beatProgress = (exactBeats - totalBeats).toFloat().coerceIn(0f, 1f)
            phaseOffsetMs = ((exactBeats - totalBeats) * periodMs).toLong().coerceIn(0L, periodMs.toLong())
        }

        val triggerTime = state.plannedTriggerTimeMs
        var beatsLeft: Int? = null
        var barsLeft: Int? = null
        var timeUntilMs: Long? = null

        if (triggerTime != null && triggerTime > 0L && normBpm > 0f) {
            val remainingMs = triggerTime - positionMs
            timeUntilMs = if (remainingMs > 0) remainingMs else 0L
            val periodMs = 60_000.0 / normBpm
            beatsLeft = if (remainingMs > 0) kotlin.math.ceil(remainingMs / periodMs).toInt() else 0
            barsLeft = if (beatsLeft > 0) (beatsLeft + 3) / 4 else 0

            if (AutomixManager.currentAutomixPlan == null) {
                if (state.isActive && beatsLeft in 1..64) {
                    AutomixManager.setMixBeatsLeft(beatsLeft)
                } else if (beatsLeft == 0) {
                    AutomixManager.setMixBeatsLeft(null)
                }
            }

            if (positionMs < triggerTime) isTriggerArmed = true

            val bitPerfectActive = com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()
            if (state.isActive && state.isAutonomousEnabled && !bitPerfectActive) {
                val topMatch = state.nextTrackMatch
                if (topMatch != null && !hasTriggeredForCurrentTrack && isTriggerArmed) {
                    if (remainingMs in 1000L..8500L && !hasPrebufferedForCurrentTrack) {
                        hasPrebufferedForCurrentTrack = true
                        val incomingDrop = state.incomingDropPointMs ?: topMatch.mixInPointMs ?: 0L
                        onRequestPrebuffer?.invoke(topMatch.track, incomingDrop)
                        Log.d(TAG, "Autonomous DJ: Prebuffering top match ${topMatch.track.title} at ${incomingDrop}ms")
                    }

                    val crossfadeInFlight = com.alananasss.kittytune.data.MusicManager.isCrossfadingOut
                    if (positionMs >= triggerTime &&
                        state.transitionPhase == TransitionPhase.IDLE &&
                        !crossfadeInFlight
                    ) {
                        hasTriggeredForCurrentTrack = true
                        isTriggerArmed = false
                        Log.d(TAG, "Autonomous DJ: Auto-triggering transition to ${topMatch.track.title}")

                        if (state.isAutoReorderEnabled) {
                            val targetIndex = currentQueue.indexOfFirst { it.id == topMatch.track.id }
                            val nextSlot = currentQueueIndex + 1
                            if (targetIndex > nextSlot && targetIndex in currentQueue.indices) {
                                onRequestPromoteTrack?.invoke(targetIndex, nextSlot)
                            }
                        }

                        val incomingStart = state.incomingDropPointMs ?: topMatch.mixInPointMs ?: 0L
                        val transitionDuration = state.plannedTransitionDurationMs
                        val tempoRatio = state.sync.tempoRatio

                        if (state.isAutoStemDropCutEnabled) {
                            com.alananasss.kittytune.data.MusicManager.triggerStemDropCut()
                        }

                        if (onRequestAutonomousTransition != null) {
                            _flowState.update {
                                it.copy(transitionPhase = TransitionPhase.CROSSFADING, transitionProgress = 0f)
                            }
                            trackAutonomousTransition(transitionDuration)
                            onRequestAutonomousTransition?.invoke(
                                topMatch.track,
                                incomingStart,
                                transitionDuration,
                                tempoRatio,
                                phaseOffsetMs
                            )
                        } else {
                            triggerTransition(topMatch.track, transitionDuration)
                        }
                    }
                }
            }
        }

        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastReplenishCheckAt > REPLENISH_CHECK_INTERVAL_MS) {
            lastReplenishCheckAt = nowMs
            checkInfiniteReplenishment()
        }

        _beatTick.value = DjBeatTick(beatProgress = beatProgress, timeUntilTransitionMs = timeUntilMs)
        livePhaseOffsetMs = phaseOffsetMs
        _flowState.update {
            it.copy(
                currentBar = barNumber,
                beatInBar = beatInBar,
                beatInPhrase = beatInPhrase,
                barInPhrase = barInPhrase,
                isDownbeat = isDownbeat,
                beatsUntilTransition = beatsLeft,
                barsUntilTransition = barsLeft,
                transitionStyle = state.nextTrackMatch?.transitionStyle ?: TransitionStyle.HARMONIC_CLUB_BLEND
            )
        }
    }

    fun triggerTransition(targetTrack: Track? = null, crossfadeDurationMs: Long = 4000L) {
        transitionJob?.cancel()
        val chosenTarget = targetTrack ?: _flowState.value.nextTrackMatch?.track
            ?: currentQueue.getOrNull(currentQueueIndex + 1)

        val state = _flowState.value
        if (state.isLoopExtensionEnabled && currentDurationMs > 0 && currentPositionMs + crossfadeDurationMs >= currentDurationMs) {
            activatePhraseLoopAt(currentPositionMs)
        }

        if (state.isAutoStemDropCutEnabled) {
            com.alananasss.kittytune.data.MusicManager.triggerStemDropCut()
        }

        _flowState.update { it.copy(transitionPhase = TransitionPhase.PREPARING, transitionProgress = 0f) }

        Log.d(TAG, "Transition requested (manual/skip) -> ${chosenTarget?.title}")
        onExecuteTransition?.invoke(chosenTarget, crossfadeDurationMs)

        transitionJob = scope.launch {
            _flowState.update { it.copy(transitionPhase = TransitionPhase.CROSSFADING) }
            val safeDurationMs = crossfadeDurationMs.coerceAtLeast(1L)
            val startTime = System.currentTimeMillis()
            val totalSteps = 40
            val stepDelay = (safeDurationMs / totalSteps).coerceAtLeast(16L)

            while (isActive) {
                val elapsed = System.currentTimeMillis() - startTime
                val progress = (elapsed.toFloat() / safeDurationMs).coerceIn(0f, 1f)
                _flowState.update { it.copy(transitionProgress = progress) }

                if (progress >= 1f) break
                delay(stepDelay)
            }

            clearPhraseLoop()
            if (_flowState.value.isAutoStemDropCutEnabled) {
                com.alananasss.kittytune.data.MusicManager.setGlobalStemLevels(
                    _flowState.value.vocalStemLevel,
                    _flowState.value.drumStemLevel,
                    _flowState.value.bassStemLevel
                )
            }
            _flowState.update {
                it.copy(
                    transitionPhase = TransitionPhase.IDLE,
                    transitionProgress = 0f
                )
            }
        }
    }

    private fun trackAutonomousTransition(durationMs: Long) {
        transitionJob?.cancel()
        transitionJob = scope.launch {
            val startedAt = System.currentTimeMillis()
            while (isActive) {
                val elapsed = System.currentTimeMillis() - startedAt
                val progress = (elapsed.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                _flowState.update { it.copy(transitionProgress = progress) }
                if (progress >= 1f) break
                delay(80)
            }
            clearPhraseLoop()
            if (_flowState.value.isAutoStemDropCutEnabled) {
                com.alananasss.kittytune.data.MusicManager.setGlobalStemLevels(
                    _flowState.value.vocalStemLevel,
                    _flowState.value.drumStemLevel,
                    _flowState.value.bassStemLevel,
                )
            }
            _flowState.update {
                it.copy(transitionPhase = TransitionPhase.IDLE, transitionProgress = 0f)
            }
        }
    }

    fun cancelTransition(clearPlanning: Boolean = false) {
        transitionJob?.cancel()
        com.alananasss.kittytune.data.MusicManager.cancelCrossfade()
        clearPhraseLoop()
        if (clearPlanning) {
            clearDjPlanning()
            return
        }
        _flowState.update {
            it.copy(
                transitionPhase = TransitionPhase.IDLE,
                transitionProgress = 0f
            )
        }
    }

    fun evaluateQueueAsync() {
        evaluationJob?.cancel()
        evaluationJob = scope.launch(Dispatchers.IO) {
            val curr = currentTrack ?: return@launch
            val queue = currentQueue
            val currIdx = currentQueueIndex

            if (queue.isEmpty() || currIdx !in queue.indices) return@launch

            val currInfo = getOrFetchBeatInfo(curr)
            val currBpm = currInfo?.bpm ?: _flowState.value.currentBpm
            val currKey = if (currInfo?.keyPitchClass != null && currInfo.keyIsMinor != null) {
                CamelotKey.fromPitchClass(currInfo.keyPitchClass, currInfo.keyIsMinor)
            } else _flowState.value.currentKey

            val candidates = queue.subList(minOf(currIdx + 1, queue.size), queue.size)
                .take(MAX_CANDIDATES_LOOKAHEAD)

            val uncachedIds = candidates.map { it.id.toString() }.filter { !beatCache.containsKey(it) }
            if (uncachedIds.isNotEmpty()) {
                try {
                    val db = AppDatabase.getDatabase(context)
                    val batchResults = db.beatInfoDao().getBeatInfoForSongs(uncachedIds)
                    batchResults.forEach { entity ->
                        beatCache[entity.songId] = entity
                    }
                } catch (_: Exception) {}
            }

            var analyzedCount = 0

            val evaluatedCandidates = candidates.map { track ->
                val info = getOrFetchBeatInfo(track)
                if (info != null && info.bpm > 0f) {
                    analyzedCount++
                } else if (!com.alananasss.kittytune.data.MusicManager.isTransitionRunning()) {
                    AutomixManager.maybeAnalyzeBeat(track, BeatAnalysisPriority.LOOKAHEAD)
                }

                val candBpm = info?.bpm ?: 0f
                val candKey = if (info?.keyPitchClass != null && info.keyIsMinor != null) {
                    CamelotKey.fromPitchClass(info.keyPitchClass, info.keyIsMinor)
                } else null

                HarmonicMixer.scoreCandidate(
                    currentBpm = currBpm,
                    currentKey = currKey,
                    candidateTrack = track,
                    candidateBpm = candBpm,
                    candidateKey = candKey,
                    mode = _flowState.value.energyMode,
                    mixInPointMs = info?.mixInPointMs?.takeIf { it > 0L },
                    mixOutPointMs = info?.mixOutPointMs?.takeIf { it > 0L }
                )
            }.sortedByDescending { it.score }

            val nextInQueueId = candidates.firstOrNull()?.id
            val topMatch = if (_flowState.value.isAutoReorderEnabled) {
                evaluatedCandidates.firstOrNull()
            } else {
                evaluatedCandidates.firstOrNull { it.track.id == nextInQueueId } ?: evaluatedCandidates.firstOrNull()
            }

            val dur = if (currentDurationMs > 0) currentDurationMs else (curr.durationMs ?: curr.fullDuration ?: 0L)
            var plannedTrigger: Long? = null
            var incomingDrop: Long? = null
            var plannedDuration: Long = 8000L
            var plannedTempoRatio: Float = 1.0f
            var outgoingGrid: com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid? = null
            var incomingGrid: com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid? = null

            val gridCurrBpm = if (currBpm > 0f) currBpm else HarmonicMixer.normalizeBpm(currBpm)
            if (gridCurrBpm > 0f && dur > 10_000L) {
                val periodMs = 60_000.0 / gridCurrBpm
                val stylePhraseBeats = topMatch?.transitionStyle?.defaultPhraseBeats ?: 16
                val outTrust = currInfo?.gridTrust ?: com.alananasss.kittytune.data.local.GridTrust.PHRASE
                val phraseBeats = outTrust.quantizeBeats
                val phraseMs = periodMs * phraseBeats
                val transitionDuration = (periodMs * stylePhraseBeats).toLong().coerceIn(4_000L, 20_000L)
                plannedDuration = transitionDuration

                val rawMixOut = currInfo?.mixOutPointMs?.takeIf { it > 0L } ?: (dur - 16_000L)
                val outAnchor = currInfo?.trustedAnchorNear(rawMixOut, dur) ?: 0L

                val phraseCount = kotlin.math.floor((rawMixOut - outAnchor) / phraseMs).toLong()
                val mixOutPhraseEndMs = (outAnchor + phraseCount * phraseMs).toLong().coerceAtLeast(transitionDuration + 2_000L)

                val latestLegalTrigger = (dur - transitionDuration - 500L).coerceAtLeast(2000L)
                var triggerTime = mixOutPhraseEndMs - transitionDuration
                if (triggerTime > latestLegalTrigger) {
                    val barMs = periodMs * 4.0
                    val kMax = kotlin.math.floor((latestLegalTrigger - outAnchor) / barMs).toLong()
                    val snappedMax = (outAnchor + kMax * barMs).toLong()
                    triggerTime = if (snappedMax >= 2000L) snappedMax else latestLegalTrigger
                }
                plannedTrigger = triggerTime.coerceIn(2000L, latestLegalTrigger)

                val targetInfo = topMatch?.let { getOrFetchBeatInfo(it.track) }
                if (targetInfo != null && targetInfo.bpm > 0f) {
                    val allowOctave = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isOctaveBpmMatchAllowed()
                    val bestInBpm = if (allowOctave) {
                        listOf(targetInfo.bpm, targetInfo.bpm * 2f, targetInfo.bpm * 0.5f)
                            .minByOrNull { kotlin.math.abs(gridCurrBpm - it) } ?: targetInfo.bpm
                    } else {
                        targetInfo.bpm
                    }
                    if (bestInBpm > 0f) {
                        val rawRatio = gridCurrBpm / bestInBpm
                        val maxStretch = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.effectiveMaxTempoStretch()
                        val sonicTinyShift = !com.alananasss.kittytune.audio.automix.AutomixEngineConfig.useSignalsmithStretch() &&
                            kotlin.math.abs(rawRatio - 1f) < 0.04f
                        plannedTempoRatio = if (!sonicTinyShift && rawRatio in (1f - maxStretch)..(1f + maxStretch)) rawRatio else 1.0f
                    }
                    val inPeriodMs = 60_000.0 / targetInfo.bpm
                    val inPhraseMs = inPeriodMs * targetInfo.gridTrust.quantizeBeats
                    val inAnchor = targetInfo.trustedAnchorMs
                    val rawMixIn = targetInfo.mixInPointMs?.takeIf { it > 0L } ?: inAnchor
                    val inK = kotlin.math.max(0L, kotlin.math.ceil((rawMixIn - inAnchor) / inPhraseMs).toLong())
                    val phraseDropMs = (inAnchor + inK * inPhraseMs).toLong().coerceAtLeast(0L)

                    val backoffMs = (stylePhraseBeats * inPeriodMs).toLong()
                    val startPointMs = if (phraseDropMs >= backoffMs) {
                        phraseDropMs - backoffMs
                    } else {
                        inAnchor
                    }
                    incomingDrop = startPointMs.coerceAtLeast(0L)
                    incomingGrid = com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid.of(
                        anchorMs = inAnchor,
                        bpm = targetInfo.bpm,
                    )
                }
                outgoingGrid = com.alananasss.kittytune.audio.automix.BeatPhaseLock.Grid.of(
                    anchorMs = outAnchor,
                    bpm = gridCurrBpm,
                )
            }

            withContext(Dispatchers.Main) {
                _flowState.update {
                    it.copy(
                        currentBpm = currBpm,
                        currentKey = currKey,
                        targetBpm = topMatch?.bpm ?: currBpm,
                        targetKey = topMatch?.key ?: currKey,
                        suggestedMatches = evaluatedCandidates,
                        suggestedNextTracks = evaluatedCandidates.map { m -> m.track },
                        nextTrackMatch = topMatch,
                        transitionStyle = topMatch?.transitionStyle ?: TransitionStyle.HARMONIC_CLUB_BLEND,
                        analyzedCandidateCount = analyzedCount,
                        totalCandidateCount = candidates.size,
                        plannedTriggerTimeMs = plannedTrigger,
                        incomingDropPointMs = incomingDrop,
                        plannedTransitionDurationMs = plannedDuration,
                        sync = it.sync.copy(
                            tempoRatio = plannedTempoRatio,
                            outgoingGrid = outgoingGrid,
                            incomingGrid = incomingGrid,
                        )
                    )
                }
            }
        }
    }

    private suspend fun getOrFetchBeatInfo(track: Track): BeatInfoEntity? {
        val songId = track.id.toString()
        beatCache[songId]?.let { return it }

        return try {
            val db = AppDatabase.getDatabase(context)
            val entity = db.beatInfoDao().getBeatInfo(songId)
            if (entity != null) {
                beatCache[songId] = entity
            }
            entity
        } catch (_: Exception) {
            null
        }
    }
}
