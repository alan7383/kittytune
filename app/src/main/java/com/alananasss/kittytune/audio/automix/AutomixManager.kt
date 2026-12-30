package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.net.Uri
import android.util.Log
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.BeatInfoEntity
import com.alananasss.kittytune.data.local.downbeatAnchorMs
import com.alananasss.kittytune.data.local.downbeatAnchorNear
import com.alananasss.kittytune.data.local.gridTrust
import com.alananasss.kittytune.data.local.trustedAnchorMs
import com.alananasss.kittytune.data.local.trustedAnchorNear
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow

object AutomixManager {

    private const val TAG = "AutomixManager"

    private const val SHORT_BLEND_MS = 6_000L

    private const val SMOOTH_FADE_FALLBACK_MS = 4_500L

    private const val BIG_ENERGY_GAP = 0.35f

    private const val HAND_ANCHOR_LATE_FIRE_MS = 5_000L

    private const val MAX_BELIEVABLE_OUTRO_MS = 60_000L

    const val PLAN_COMMIT_LOCK_MS = 18_000L

    fun camelotCode(pitchClass: Int?, isMinor: Boolean?): String? {
        if (pitchClass == null || isMinor == null) return null
        val idx = (pitchClass % 12 + 12) % 12
        val majorCamelot = arrayOf("8B", "3B", "10B", "5B", "12B", "7B", "2B", "9B", "4B", "11B", "6B", "1B")
        val minorCamelot = arrayOf("5A", "12A", "7A", "2A", "9A", "4A", "11A", "6A", "1A", "8A", "3A", "10A")
        return if (isMinor) minorCamelot.getOrNull(idx) else majorCamelot.getOrNull(idx)
    }

    internal data class HarmonicPitchShift(
        val semitones: Int,
        val pitchRatio: Float,
        val resultingFit: KeyHarmony.Fit,
        val fromCode: String,
        val toCode: String,
    )

    internal fun calculateForcedBpmMatch(outBpm: Float, inBpm: Float): Pair<Boolean, Float> {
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

    internal fun computeHarmonicPitchShift(
        outKeyClass: Int?,
        outIsMinor: Boolean?,
        inKeyClass: Int?,
        inIsMinor: Boolean?,
    ): HarmonicPitchShift? {
        if (outKeyClass == null || outIsMinor == null || inKeyClass == null || inIsMinor == null) return null
        val outCode = camelotCode(outKeyClass, outIsMinor) ?: return null
        val inCode = camelotCode(inKeyClass, inIsMinor) ?: return null
        if (KeyHarmony.between(outCode, inCode) != KeyHarmony.Fit.CLASH) return null

        var bestRank = 0
        var bestShift = 0
        var bestFit = KeyHarmony.Fit.CLASH
        var bestCode = inCode
        for (shift in intArrayOf(1, -1)) {
            val shiftedPc = ((inKeyClass + shift) % 12 + 12) % 12
            val shiftedCode = camelotCode(shiftedPc, inIsMinor) ?: continue
            val fit = KeyHarmony.between(outCode, shiftedCode)
            val rank = when (fit) {
                KeyHarmony.Fit.SAME -> 2
                KeyHarmony.Fit.NEIGHBOUR -> 1
                else -> 0
            }
            if (rank > bestRank) {
                bestRank = rank
                bestShift = shift
                bestFit = fit
                bestCode = shiftedCode
            }
        }
        if (bestRank > 0) {
            return HarmonicPitchShift(
                semitones = bestShift,
                pitchRatio = 2.0.pow(bestShift / 12.0).toFloat(),
                resultingFit = bestFit,
                fromCode = inCode,
                toCode = bestCode,
            )
        }
        return null
    }

    private data class BeatAnalysisHandle(val priority: BeatAnalysisPriority, val job: Job)
    private val beatAnalysisJobs = ConcurrentHashMap<String, BeatAnalysisHandle>()
    private val immediateAnalysisMutex = Mutex()
    private val lookaheadAnalysisMutex = Mutex()
    private val failedSongIds = object : java.util.LinkedHashMap<String, Long>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Long>?): Boolean {
            val evict = size > 128
            if (evict && eldest != null) {
                failedAttemptCounts.remove(eldest.key)
            }
            return evict
        }
    }
    private val failedAttemptCounts = HashMap<String, Int>(64)
    private val onnxAttemptedIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val analyzedSongIds = java.util.Collections.synchronizedSet(HashSet<String>())

    private val vocalCurves = object : java.util.LinkedHashMap<String, List<VocalActivityAnalyzer.VocalSegment>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<VocalActivityAnalyzer.VocalSegment>>?): Boolean = size > 1500
    }
    private val kickProfiles = object : java.util.LinkedHashMap<String, KickLockAnalyzer.KickProfile>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, KickLockAnalyzer.KickProfile>?): Boolean = size > 1500
    }
    private val bassCurves = object : java.util.LinkedHashMap<String, List<BassSwapAnalyzer.BassSegment>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<BassSwapAnalyzer.BassSegment>>?): Boolean = size > 1500
    }
    private val chromaCurves = object : java.util.LinkedHashMap<String, List<BassSwapAnalyzer.ChromaSegment>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<BassSwapAnalyzer.ChromaSegment>>?): Boolean = size > 1500
    }
    private val silenceCurves = object : java.util.LinkedHashMap<String, List<LongRange>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<LongRange>>?): Boolean = size > 1500
    }
    private val energyCurves = object : java.util.LinkedHashMap<String, List<BeatAnalyzer.EnergySegment>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<BeatAnalyzer.EnergySegment>>?): Boolean = size > 1500
    }
    private val styleEmbeddings = object : java.util.LinkedHashMap<String, FloatArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, FloatArray>?): Boolean = size > 1500
    }
    private val sectionMaps = object : java.util.LinkedHashMap<String, List<OnnxSectionTracker.Section>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<OnnxSectionTracker.Section>>?): Boolean = size > 1500
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val analysisDispatcher = Executors.newFixedThreadPool(2) { runnable ->
        Thread({
            runCatching {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            }
            runnable.run()
        }, "automix-analysis").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    @Volatile
    private var appContext: Context? = null
    private val planStateLock = Any()

    private val _automixDebugInfo = MutableStateFlow<AutomixDebugInfo?>(null)
    val automixDebugInfo = _automixDebugInfo.asStateFlow()

    private val _isAutomixing = MutableStateFlow(false)
    val isAutomixing = _isAutomixing.asStateFlow()

    private val _mixBeatsLeft = MutableStateFlow<Int?>(null)
    val mixBeatsLeft = _mixBeatsLeft.asStateFlow()

    private val _heldTriggerTimeMs = MutableStateFlow<Long?>(null)
    val heldTriggerTimeMs = _heldTriggerTimeMs.asStateFlow()

    fun setHeldTriggerTime(ms: Long?) {
        _heldTriggerTimeMs.value = ms
    }

    private val _liveMixBadge = MutableStateFlow<String?>(null)
    val liveMixBadge = _liveMixBadge.asStateFlow()

    fun setLiveMixBadge(badge: String?) {
        _liveMixBadge.value = badge
    }

    private val _deckCamelotCodes = MutableStateFlow<Pair<String?, String?>>(null to null)
    val deckCamelotCodes = _deckCamelotCodes.asStateFlow()

    private val _mixProgress = MutableStateFlow(0f)
    val mixProgress = _mixProgress.asStateFlow()

    private val _currentTransitionStyle =
        MutableStateFlow(MixTransitionPresets.DEFAULT_STYLE)
    val currentTransitionStyle = _currentTransitionStyle.asStateFlow()

    @Volatile
    var transitionStyleOverride: MixTransitionPresets.MixTransitionStyle? = null

    @JvmName("applyTransitionStyleOverride")
    fun setTransitionStyleOverride(style: MixTransitionPresets.MixTransitionStyle?) {
        if (transitionStyleOverride != style) {
            transitionStyleOverride = style
            clearPlan()
        }
        _currentTransitionStyle.value = style ?: MixTransitionPresets.MixTransitionStyle.AUTO
    }

    private val _onBeatAnalysisCompleted = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val onBeatAnalysisCompleted = _onBeatAnalysisCompleted.asSharedFlow()

    fun notifyBeatInfoUpdated(songId: String) {
        clearAnalysisFailed(songId)
        clearPlan()
        _onBeatAnalysisCompleted.tryEmit(songId)
    }

    fun reanalyzeBeat(track: Track) {
        val context = appContext ?: return
        val songId = track.id.toString()
        analyzedSongIds.remove(songId)
        onnxAttemptedIds.remove(songId)
        clearAnalysisFailed(songId)
        synchronized(vocalCurves) { vocalCurves.remove(songId) }
        synchronized(kickProfiles) { kickProfiles.remove(songId) }
        synchronized(bassCurves) { bassCurves.remove(songId) }
        synchronized(chromaCurves) { chromaCurves.remove(songId) }
        synchronized(silenceCurves) { silenceCurves.remove(songId) }
        synchronized(energyCurves) { energyCurves.remove(songId) }
        synchronized(styleEmbeddings) { styleEmbeddings.remove(songId) }
        synchronized(sectionMaps) { sectionMaps.remove(songId) }
        SectionEvidenceStore.remove(songId)
        synchronized(beatAnalysisJobs) {
            beatAnalysisJobs.remove(songId)?.job?.cancel()
        }
        clearPlan()
        scope.launch {
            runCatching { AppDatabase.getDatabase(context).beatInfoDao().deleteBeatInfo(songId) }
            _onBeatAnalysisCompleted.tryEmit(songId)
            maybeAnalyzeBeat(track, BeatAnalysisPriority.IMMEDIATE)
        }
    }

    fun clearAllAnalysisCache() {
        val context = appContext ?: return
        cancelAllBeatAnalyses()
        synchronized(failedSongIds) { failedSongIds.clear(); failedAttemptCounts.clear() }
        onnxAttemptedIds.clear()
        analyzedSongIds.clear()
        synchronized(vocalCurves) { vocalCurves.clear() }
        synchronized(kickProfiles) { kickProfiles.clear() }
        synchronized(bassCurves) { bassCurves.clear() }
        synchronized(chromaCurves) { chromaCurves.clear() }
        synchronized(silenceCurves) { silenceCurves.clear() }
        synchronized(energyCurves) { energyCurves.clear() }
        synchronized(styleEmbeddings) { styleEmbeddings.clear() }
        synchronized(sectionMaps) { sectionMaps.clear() }
        SectionEvidenceStore.clear()
        clearPlan()
        scope.launch {
            runCatching {
                AppDatabase.getDatabase(context).openHelper.writableDatabase.execSQL("DELETE FROM beat_info")
            }.onFailure {
                runCatching { AppDatabase.getDatabase(context).beatInfoDao().clearFailedBeatInfo() }
            }
        }
    }

    data class AutomixNotice(
        val reason: Reason,
        val detail: String,
        val trackId: Long?,
    ) {
        enum class Reason {
            LOW_CONFIDENCE,
            TRIGGER_OUT_OF_RANGE,
            HAND_ANCHOR_ABANDONED,
            ANALYSIS_PENDING,
            PAIR_REFUSED,
        }
    }

    private val _automixNotices = MutableSharedFlow<AutomixNotice>(
        extraBufferCapacity = 8,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val automixNotices = _automixNotices.asSharedFlow()

    private val noticeLastEmittedAt = ConcurrentHashMap<String, Long>()

    private fun notifyPlanFallback(reason: AutomixNotice.Reason, detail: String, currentTrackId: Long?) {
        val now = android.os.SystemClock.elapsedRealtime()
        val key = "${reason.name}_${currentTrackId ?: 0L}"
        val last = noticeLastEmittedAt[key] ?: 0L
        if (now - last < 30_000L) return
        if (noticeLastEmittedAt.size > 64) {
            noticeLastEmittedAt.entries.removeIf { now - it.value > 120_000L }
        }
        noticeLastEmittedAt[key] = now
        _automixNotices.tryEmit(AutomixNotice(reason = reason, detail = detail, trackId = currentTrackId))
        Log.i(TAG, "Automix plan fallback ($reason): $detail")
    }

    private class CachedPlanState(val plan: AutomixPlan, val fingerprint: Int)

    @Volatile
    private var cachedPlanState: CachedPlanState? = null

    private val planEpoch = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var refusedPairKey: String? = null

    fun isPairRefused(currentId: String, nextId: String): Boolean =
        refusedPairKey == "$currentId->$nextId"
    private val recentAutoStyles = ArrayDeque<Pair<String, MixTransitionPresets.MixTransitionStyle>>(4)

    private fun recentAutoStylesFor(pairKey: String): List<MixTransitionPresets.MixTransitionStyle> =
        synchronized(recentAutoStyles) {
            recentAutoStyles.filter { it.first != pairKey }.map { it.second }
        }

    private fun recordAutoStyle(pairKey: String, style: MixTransitionPresets.MixTransitionStyle) {
        synchronized(recentAutoStyles) {
            if (recentAutoStyles.lastOrNull()?.first == pairKey) {
                recentAutoStyles.removeLast()
            }
            recentAutoStyles.addLast(pairKey to style)
            while (recentAutoStyles.size > 3) recentAutoStyles.removeFirst()
        }
    }

    val currentAutomixPlan: AutomixPlan?
        get() = cachedPlanState?.plan

    fun init(context: Context) {
        appContext = context.applicationContext
        AutomixEngineConfig.init(context)
        AutomixModels.install(context)
        SectionEvidenceStore.init(context)
        synchronized(failedSongIds) { failedSongIds.clear(); failedAttemptCounts.clear() }
        scope.launch {
            try {
                val db = AppDatabase.getDatabase(context)
                db.beatInfoDao().clearFailedBeatInfo()
                db.openHelper.writableDatabase.execSQL(
                    "DELETE FROM beat_info WHERE analysisVersion < ${BeatInfoEntity.CURRENT_ANALYSIS_VERSION}"
                )
            } catch (_: Exception) {}
        }
    }

    fun setIsAutomixing(active: Boolean) {
        _isAutomixing.value = active
    }

    fun setMixBeatsLeft(beats: Int?) {
        _mixBeatsLeft.value = beats
    }

    fun setMixProgress(progress: Float) {
        _mixProgress.value = progress.coerceIn(0f, 1f)
    }

    fun onAiModelsReady() {
        synchronized(failedSongIds) { failedSongIds.clear(); failedAttemptCounts.clear() }
        onnxAttemptedIds.clear()
        analyzedSongIds.clear()
        clearPlan()
    }

    fun onBeatModelChanged() {
        onnxAttemptedIds.clear()
        analyzedSongIds.clear()
        synchronized(failedSongIds) { failedSongIds.clear(); failedAttemptCounts.clear() }
        clearPlan()
    }

    fun clearPlan() {
        synchronized(planStateLock) {
            planEpoch.incrementAndGet()
            cachedPlanState = null
            refusedPairKey = null
        }
        _mixBeatsLeft.value = null
        _heldTriggerTimeMs.value = null
        _mixProgress.value = 0f
        if (!_isAutomixing.value) {
            _automixDebugInfo.value = null
            _liveMixBadge.value = null
            _deckCamelotCodes.value = null to null
        }
    }

    fun cancelAllBeatAnalyses() {
        val cancelled = synchronized(beatAnalysisJobs) {
            beatAnalysisJobs.values.map { it.job }.also { beatAnalysisJobs.clear() }
        }
        cancelled.forEach { it.cancel() }
    }

    fun cancelImmediateBeatAnalyses(keepSongId: String) {
        val cancelled = synchronized(beatAnalysisJobs) {
            val stale = beatAnalysisJobs.filter { (id, handle) ->
                handle.priority == BeatAnalysisPriority.IMMEDIATE && id != keepSongId
            }
            stale.keys.forEach(beatAnalysisJobs::remove)
            stale.values.map { it.job }
        }
        cancelled.forEach { it.cancel() }
    }

    fun maybeAnalyzeBeat(track: Track, priority: BeatAnalysisPriority = BeatAnalysisPriority.IMMEDIATE) {
        val context = appContext ?: return
        val songId = track.id.toString()
        if (hasFailedAnalysis(songId)) return
        val wantOnnxUpgrade = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady && songId !in onnxAttemptedIds
        if (songId in analyzedSongIds && !wantOnnxUpgrade) return

        synchronized(beatAnalysisJobs) {
            if (beatAnalysisJobs[songId]?.job?.isActive == true) return
            val job = scope.launch(analysisDispatcher, start = CoroutineStart.LAZY) {
                val mutex = when (priority) {
                    BeatAnalysisPriority.IMMEDIATE -> immediateAnalysisMutex
                    BeatAnalysisPriority.LOOKAHEAD -> lookaheadAnalysisMutex
                }
                try {
                    if (priority == BeatAnalysisPriority.LOOKAHEAD) {
                        var waited = false
                        while (com.alananasss.kittytune.data.MusicManager.isCrossfadingOut || _isAutomixing.value) {
                            waited = true
                            kotlinx.coroutines.delay(400L)
                        }
                        if (waited) kotlinx.coroutines.delay(1_200L)
                    }
                    mutex.withLock {
                        if (priority == BeatAnalysisPriority.LOOKAHEAD) {
                            var waited = false
                            while (com.alananasss.kittytune.data.MusicManager.isCrossfadingOut || _isAutomixing.value) {
                                waited = true
                                kotlinx.coroutines.delay(400L)
                            }
                            if (waited) kotlinx.coroutines.delay(1_200L)
                        }
                        runBeatAnalysis(context, track, priority)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Beat analysis failed for $songId (${t.javaClass.simpleName}): ${t.message}")
                    val diagMsg = "ANALYZE_FAIL id=$songId title=${track.title} err=${t.javaClass.simpleName}:${t.message}"
                    Log.w("AutomixDiag", diagMsg)
                    com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', diagMsg)
                    markAnalysisFailed(songId)
                }
            }
            beatAnalysisJobs[songId] = BeatAnalysisHandle(priority, job)
            job.invokeOnCompletion {
                synchronized(beatAnalysisJobs) {
                    if (beatAnalysisJobs[songId]?.job === job) beatAnalysisJobs.remove(songId)
                }
            }
            job.start()
        }
    }

    private suspend fun runBeatAnalysis(context: Context, track: Track, priority: BeatAnalysisPriority) {
        val songId = track.id.toString()
        val db = AppDatabase.getDatabase(context)
        val existing = db.beatInfoDao().getBeatInfo(songId)
        val wantOnnxUpgrade = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady && songId !in onnxAttemptedIds
        val evidenceSatisfied = if (wantOnnxUpgrade) existing?.hasOnnxEvidence == true else true
        if (existing != null && existing.bpm > 0f && existing.isCurrentAnalysis && evidenceSatisfied) {
            clearAnalysisFailed(songId)
            analyzedSongIds.add(songId)
            if (existing.hasOnnxEvidence) onnxAttemptedIds.add(songId)
            if (existing.hasCurrentEvidence) warmEvidenceCaches(songId, existing)
            val currentDbg = _automixDebugInfo.value
            val isCurrent = com.alananasss.kittytune.data.MusicManager.currentTrack?.id == track.id
            if (isCurrent && (currentDbg == null || currentDbg.outBpm == null)) {
                _automixDebugInfo.value = (currentDbg ?: AutomixDebugInfo("standby")).copy(
                    outBpm = existing.bpm,
                    outConfidence = existing.confidence,
                    outMixOutMs = existing.mixOutPointMs,
                )
            }
            return
        }

        if (priority == BeatAnalysisPriority.IMMEDIATE) {
            cancelLookaheadAnalysis()
        }

        Log.d(TAG, "Beat analysis starting for $songId - ${track.title} ($priority)")
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val timeoutMs = 45_000L
        val currentJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        fun timedOutOrCancelled(): Boolean =
            currentJob?.isActive == false ||
                android.os.SystemClock.elapsedRealtime() - startedAt > timeoutMs

        var result: BeatAnalyzer.Result? = null
        var dataComplete = false

        var localPath: String? = null
        try {
            val localTrack = db.downloadDao().getTrack(track.id)
            if (localTrack != null && localTrack.localAudioPath.isNotBlank()) {
                localPath = localTrack.localAudioPath
            }
        } catch (_: Exception) {}

        val trackDurationMs = track.actualDurationMs
        if (localPath != null) {
            if (localPath.startsWith("exo_cache://")) {
                val download = com.alananasss.kittytune.data.OfflineDrmLicenses.resolve(context, localPath)
                val cachedStreamUrl = download?.url
                val token = download?.license
                if (!cachedStreamUrl.isNullOrEmpty()) {
                    Log.d(TAG, "Analyzing downloaded ExoCache stream for $songId (hasToken=${!token.isNullOrEmpty()})")
                    val fetched = BeatAnalyzer.analyzeDrmStream(
                        context = context,
                        streamUrl = cachedStreamUrl,
                        licenseAuthToken = token,
                        totalDurationMs = trackDurationMs,
                        shouldCancel = ::timedOutOrCancelled
                    )
                    result = fetched?.result
                    dataComplete = fetched?.complete ?: false
                }
            } else {
                val isContentUri = localPath.startsWith("content://")
                val fileExists = if (isContentUri) true else File(localPath).exists()
                if (fileExists) {
                    result = if (isContentUri) {
                        BeatAnalyzer.analyzeUri(context, Uri.parse(localPath), shouldCancel = ::timedOutOrCancelled)
                    } else {
                        BeatAnalyzer.analyzeFile(localPath, shouldCancel = ::timedOutOrCancelled)
                    }
                    if (result == null && !timedOutOrCancelled()) {
                        Log.d(TAG, "Direct local decode failed for $songId; retrying via ExoBeatDecoder")
                        val exoUri = if (isContentUri) localPath else Uri.fromFile(File(localPath)).toString()
                        val fetched = BeatAnalyzer.analyzeDrmStream(
                            context = context,
                            streamUrl = exoUri,
                            licenseAuthToken = null,
                            totalDurationMs = trackDurationMs,
                            shouldCancel = ::timedOutOrCancelled,
                        )
                        result = fetched?.result
                    }
                    dataComplete = true
                }
            }
        }

        val isLocalOnly = track.source == "local" || track.id < 0L || localPath != null
        if (result == null && !isLocalOnly && !timedOutOrCancelled()) {
            var stream: com.alananasss.kittytune.data.ResolvedStream? = null
            try {
                stream = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                    StreamResolver.resolveStreamForBeatAnalysis(context, track)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed resolving stream for analysis of $songId: ${e.message}")
            }

            if (stream != null) {
                Log.d(TAG, "Analyzing stream for $songId: ${stream.url} (drm=${stream.isDrmProtected})")
                val isHttpUrl = stream.url.startsWith("http://", ignoreCase = true) ||
                    stream.url.startsWith("https://", ignoreCase = true)
                val fetched = if (stream.isDrmProtected || !isHttpUrl || stream.url.contains(".m3u8") || stream.url.contains("cenc")) {
                    BeatAnalyzer.analyzeDrmStream(
                        context = context,
                        streamUrl = stream.url,
                        licenseAuthToken = stream.licenseAuthToken,
                        totalDurationMs = trackDurationMs,
                        shouldCancel = ::timedOutOrCancelled
                    )
                } else {
                    val tempDir = File(context.cacheDir, "automix_beat_tmp").apply { mkdirs() }
                    BeatAnalyzer.analyzeStream(
                        url = stream.url,
                        tempDir = tempDir,
                        context = context,
                        licenseAuthToken = stream.licenseAuthToken,
                        totalDurationMs = trackDurationMs,
                        shouldCancel = ::timedOutOrCancelled
                    )
                }
                result = fetched?.result
                dataComplete = fetched?.complete ?: false
            } else {
                Log.d(TAG, "No stream available for $songId (transient/unresolved), using short backoff")
                val analysisElapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt
                val (attempt, cooldownMs) = markAnalysisFailedBackoff(songId = songId, terminal = false)
                val diagMsg = "ANALYZE_FAIL id=$songId title=${track.title} ms=$analysisElapsedMs reason=no_stream attempt=$attempt cooldownMin=${cooldownMs / 60_000L}"
                Log.w("AutomixDiag", diagMsg)
                com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', diagMsg)
                return
            }
        }

        Log.d(
            TAG,
            "Beat analysis done for $songId: " +
                (result?.let { "bpm=%.1f conf=%.2f mixIn=%s mixOut=%s key=%d isMinor=%s".format(it.bpm, it.confidence, it.mixInPointMs, it.mixOutPointMs, it.keyPitchClass, it.keyIsMinor) }
                    ?: "failed (complete=$dataComplete)")
        )

        if (currentJob?.isActive == false) return
        val analysisElapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt
        if (result == null && timedOutOrCancelled()) {
            val (attempt, cooldownMs) = markAnalysisFailedBackoff(songId = songId, terminal = false)
            val diagMsg = "ANALYZE_FAIL id=$songId title=${track.title} ms=$analysisElapsedMs reason=timeout attempt=$attempt cooldownMin=${cooldownMs / 60_000L}"
            Log.w("AutomixDiag", diagMsg)
            com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', diagMsg)
            return
        }

        if (result == null || result.bpm <= 0f || result.confidence < 0.15f || (!dataComplete && result.confidence < 0.45f)) {
            val lowConfTerminal = result != null && result.confidence < 0.15f && analysisElapsedMs >= 15_000L
            val (attempt, cooldownMs) = markAnalysisFailedBackoff(
                songId = songId,
                terminal = dataComplete || lowConfTerminal,
            )
            val diagMsg = "ANALYZE_FAIL id=$songId title=${track.title} ms=$analysisElapsedMs bpm=${result?.bpm ?: 0f} conf=${result?.confidence ?: 0f} complete=$dataComplete attempt=$attempt cooldownMin=${cooldownMs / 60_000L}"
            Log.w("AutomixDiag", diagMsg)
            com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('W', diagMsg)
            return
        }

        clearAnalysisFailed(songId)

        if (AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady) {
            onnxAttemptedIds.add(songId)
        }
        val disambiguatedBpm = BeatAnalyzer.disambiguateOctaveWithTitle(result.bpm, track.title)
        val folded = BeatAnalyzer.rescaleResultForOctaveFold(result, disambiguatedBpm)
        cacheAnalysisEvidence(songId, folded)
        if (folded.measuredLufs != null && folded.measuredPeakDb != null) {
            com.alananasss.kittytune.audio.normalization.LoudnessStore.put(
                songId,
                com.alananasss.kittytune.audio.normalization.LoudnessStore.Entry(
                    lufs = folded.measuredLufs,
                    peakDb = folded.measuredPeakDb,
                    seconds = folded.measuredLoudnessSec,
                    source = com.alananasss.kittytune.audio.normalization.LoudnessStore.Source.ESTIMATE,
                ),
            )
        }
        val entity = BeatInfoEntity(
            songId = songId,
            bpm = folded.bpm,
            firstBeatOffsetMs = folded.firstBeatOffsetMs,
            confidence = folded.confidence,
            mixInPointMs = folded.mixInPointMs ?: -1L,
            mixOutPointMs = folded.mixOutPointMs ?: -1L,
            keyPitchClass = folded.keyPitchClass,
            keyIsMinor = folded.keyIsMinor,
            downbeatOffsetMs = folded.downbeatOffsetMs,
            phraseOffsetMs = folded.phraseOffsetMs,
            downbeatConfidence = folded.downbeatConfidence,
            phraseConfidence = folded.phraseConfidence,
            energy = folded.energy,
            analysisVersion = BeatInfoEntity.CURRENT_ANALYSIS_VERSION,
            tailFirstBeatOffsetMs = folded.tailFirstBeatOffsetMs,
            tailDownbeatOffsetMs = folded.tailDownbeatOffsetMs,
            tailPhraseOffsetMs = folded.tailPhraseOffsetMs,
            vocalCurve = EvidenceCodec.encodeCurve(folded.vocalSegments.map { it.startMs to it.values }),
            bassCurve = EvidenceCodec.encodeCurve(folded.bassSegments.map { it.startMs to it.values }),
            chromaProfile = EvidenceCodec.encodeChroma(folded.chromaSegments),
            kickProfile = folded.kickProfile?.let { EvidenceCodec.encodeKick(it) },
            evidenceVersion = if (folded.usedOnnx) BeatInfoEntity.ONNX_EVIDENCE_VERSION else BeatInfoEntity.CURRENT_EVIDENCE_VERSION,
        )

        val okMsg = "ANALYZE_OK id=$songId title=${track.title} ms=$analysisElapsedMs bpm=${"%.1f".format(disambiguatedBpm)} conf=${"%.2f".format(result.confidence)} onnx=${result.usedOnnx} key=${camelotCode(result.keyPitchClass, result.keyIsMinor) ?: "-"} mixIn=${result.mixInPointMs} mixOut=${result.mixOutPointMs}"
        Log.i("AutomixDiag", okMsg)
        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', okMsg)
        withContext(Dispatchers.IO) {
            db.beatInfoDao().upsert(entity)
            analyzedSongIds.add(songId)
            _onBeatAnalysisCompleted.tryEmit(songId)
        }

        val currentDbg = _automixDebugInfo.value
        val isCurrent = com.alananasss.kittytune.data.MusicManager.currentTrack?.id == track.id
        if (isCurrent && (currentDbg == null || currentDbg.outBpm == null)) {
            _automixDebugInfo.value = (currentDbg ?: AutomixDebugInfo("standby")).copy(
                outBpm = folded.bpm,
                outConfidence = folded.confidence,
                outMixOutMs = folded.mixOutPointMs,
            )
        }
    }

    private fun warmEvidenceCaches(songId: String, row: BeatInfoEntity) {
        synchronized(vocalCurves) {
            if (vocalCurves[songId] == null) vocalCurves[songId] = EvidenceCodec.decodeVocalCurve(row.vocalCurve)
        }
        synchronized(bassCurves) {
            if (bassCurves[songId] == null) bassCurves[songId] = EvidenceCodec.decodeBassCurve(row.bassCurve)
        }
        synchronized(chromaCurves) {
            if (chromaCurves[songId] == null) chromaCurves[songId] = EvidenceCodec.decodeChroma(row.chromaProfile)
        }
        synchronized(kickProfiles) {
            if (kickProfiles[songId] == null) {
                EvidenceCodec.decodeKick(row.kickProfile)?.let { kickProfiles[songId] = it }
            }
        }
        SectionEvidenceStore.get(songId)?.let { sidecar ->
            synchronized(sectionMaps) {
                if (sectionMaps[songId].isNullOrEmpty() && sidecar.sections.isNotEmpty()) {
                    sectionMaps[songId] = sidecar.sections
                }
            }
            synchronized(energyCurves) {
                if (energyCurves[songId].isNullOrEmpty() && sidecar.energy.isNotEmpty()) {
                    energyCurves[songId] = sidecar.energy
                }
            }
            synchronized(silenceCurves) {
                if (silenceCurves[songId].isNullOrEmpty() && sidecar.silence.isNotEmpty()) {
                    silenceCurves[songId] = sidecar.silence
                }
            }
        }
    }

    fun cancelLookaheadAnalysis() {
        val toCancel = synchronized(beatAnalysisJobs) {
            val lookaheads = beatAnalysisJobs.entries.filter { it.value.priority == BeatAnalysisPriority.LOOKAHEAD }
            lookaheads.forEach { beatAnalysisJobs.remove(it.key) }
            lookaheads.map { it.value.job }
        }
        toCancel.forEach { it.cancel() }
    }

    private fun markAnalysisFailed(songId: String, cooldownMs: Long = 180_000L) {
        markAnalysisFailedBackoff(songId, terminal = cooldownMs >= 1_800_000L)
    }

    private fun markAnalysisFailedBackoff(songId: String, terminal: Boolean): Pair<Int, Long> {
        return synchronized(failedSongIds) {
            val attempts = (failedAttemptCounts[songId] ?: 0) + 1
            failedAttemptCounts[songId] = attempts
            val cooldownMs = when {
                terminal || attempts >= 3 -> 21_600_000L
                attempts == 1 -> 180_000L
                else -> 900_000L
            }
            failedSongIds[songId] = android.os.SystemClock.elapsedRealtime() + cooldownMs
            attempts to cooldownMs
        }
    }

    private fun clearAnalysisFailed(songId: String) {
        synchronized(failedSongIds) {
            failedSongIds.remove(songId)
            failedAttemptCounts.remove(songId)
        }
    }

    private fun cacheAnalysisEvidence(songId: String, result: BeatAnalyzer.Result) {
        synchronized(vocalCurves) { vocalCurves[songId] = result.vocalSegments }
        synchronized(kickProfiles) {
            if (result.kickProfile != null) kickProfiles[songId] = result.kickProfile
            else kickProfiles.remove(songId)
        }
        synchronized(bassCurves) { bassCurves[songId] = result.bassSegments }
        synchronized(chromaCurves) { chromaCurves[songId] = result.chromaSegments }
        synchronized(silenceCurves) { silenceCurves[songId] = result.silenceSpans }
        synchronized(energyCurves) { energyCurves[songId] = result.energySegments }
        synchronized(styleEmbeddings) {
            if (result.styleEmbedding != null) styleEmbeddings[songId] = result.styleEmbedding
            else styleEmbeddings.remove(songId)
        }
        synchronized(sectionMaps) { sectionMaps[songId] = result.sections }
        SectionEvidenceStore.put(
            songId = songId,
            sections = result.sections,
            energy = result.energySegments,
            silence = result.silenceSpans,
        )
    }

    private fun hasFailedAnalysis(songId: String): Boolean =
        synchronized(failedSongIds) {
            val until = failedSongIds[songId] ?: return false
            if (android.os.SystemClock.elapsedRealtime() >= until) {
                failedSongIds.remove(songId)
                false
            } else {
                true
            }
        }

    fun vocalSegmentsFor(songId: String): List<VocalActivityAnalyzer.VocalSegment> =
        cachedVocalSegments(songId)


    private fun cachedVocalSegments(songId: String): List<VocalActivityAnalyzer.VocalSegment> =
        synchronized(vocalCurves) { vocalCurves[songId] } ?: emptyList()

    private fun cachedChromaSegments(songId: String): List<BassSwapAnalyzer.ChromaSegment> =
        synchronized(chromaCurves) { chromaCurves[songId] } ?: emptyList()

    private fun cachedBassSegments(songId: String): List<BassSwapAnalyzer.BassSegment> =
        synchronized(bassCurves) { bassCurves[songId] } ?: emptyList()

    private fun cachedSilenceSpans(songId: String): List<LongRange> =
        synchronized(silenceCurves) { silenceCurves[songId] } ?: emptyList()

    private fun cachedEnergySegments(songId: String): List<BeatAnalyzer.EnergySegment> =
        synchronized(energyCurves) { energyCurves[songId] } ?: emptyList()

    private fun cachedSections(songId: String): List<OnnxSectionTracker.Section> =
        synchronized(sectionMaps) { sectionMaps[songId] }
            ?: SectionEvidenceStore.get(songId)?.sections?.also { secs ->
                synchronized(sectionMaps) { sectionMaps[songId] = secs }
            }
            ?: emptyList()

    private fun cachedStyleEmbedding(songId: String): FloatArray? =
        synchronized(styleEmbeddings) { styleEmbeddings[songId] }

    internal fun cachedStyleEmbeddingOrNull(songId: String): FloatArray? = cachedStyleEmbedding(songId)

    private fun cachedKickProfile(songId: String): KickLockAnalyzer.KickProfile? =
        synchronized(kickProfiles) { kickProfiles[songId] }

    fun chooseBassSwapAtMs(
        outSongId: String,
        inSongId: String,
        fadeStartMs: Long,
        fadeMs: Long,
        outGrid: BeatPhaseLock.Grid?,
        inStartMs: Long,
        inRatio: Float,
    ): Long? {
        val outBass = synchronized(bassCurves) { bassCurves[outSongId] } ?: return null
        val inBass = synchronized(bassCurves) { bassCurves[inSongId] } ?: return null
        return BassSwapAnalyzer.chooseSwapAtMs(
            fadeStartMs = fadeStartMs,
            fadeMs = fadeMs,
            outGrid = outGrid,
            outBass = outBass,
            inBass = inBass,
            inStartMs = inStartMs,
            inRatio = inRatio,
        )
    }

    private fun isOnnxNotAttempted(songId: String): Boolean =
        songId !in onnxAttemptedIds

    internal suspend fun analyzeTrackForStress(track: Track): Boolean {
        val context = appContext ?: return false
        val songId = track.id.toString()
        if (hasFailedAnalysis(songId)) return false
        val db = AppDatabase.getDatabase(context)
        val existing = withContext(Dispatchers.IO) { db.beatInfoDao().getBeatInfo(songId) }
        val wantOnnxUpgrade = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady && songId !in onnxAttemptedIds
        val evidenceSatisfied = if (wantOnnxUpgrade) existing?.hasOnnxEvidence == true else true
        if (existing != null && existing.bpm > 0f && existing.isCurrentAnalysis && evidenceSatisfied) {
            if (existing.hasCurrentEvidence) warmEvidenceCaches(songId, existing)
            return true
        }
        return runCatching {
            withContext(analysisDispatcher) {
                lookaheadAnalysisMutex.withLock {
                    runBeatAnalysis(context, track, BeatAnalysisPriority.LOOKAHEAD)
                }
            }
            val after = withContext(Dispatchers.IO) { db.beatInfoDao().getBeatInfo(songId) }
            after != null && after.bpm > 0f
        }.getOrDefault(false)
    }

    internal suspend fun computeAutomixPlanDryRun(
        currentTrack: Track,
        nextTrack: Track,
        trackDuration: Long,
        prefs: PlayerPreferences,
    ): AutomixPlanResult {
        val context = appContext ?: return AutomixPlanResult(null, false)
        val currentId = currentTrack.id.toString()
        val nextId = nextTrack.id.toString()
        if (currentId == nextId) return AutomixPlanResult(null, true)
        val db = AppDatabase.getDatabase(context)
        val (loadedOutBeat, loadedInBeat) = withContext(Dispatchers.IO) {
            db.beatInfoDao().getBeatInfo(currentId) to db.beatInfoDao().getBeatInfo(nextId)
        }
        if (loadedOutBeat == null || loadedInBeat == null) return AutomixPlanResult(null, false)
        return computeAutomixPlanSync(
            context = context,
            startEpoch = planEpoch.get(),
            currentTrack = currentTrack,
            nextTrack = nextTrack,
            currentId = currentId,
            nextId = nextId,
            currentPosition = 0L,
            trackDuration = trackDuration.coerceAtLeast(10_000L),
            prefs = prefs,
            playlistKey = null,
            loadedOutBeat = loadedOutBeat,
            loadedInBeat = loadedInBeat,
            dryRun = true,
        )
    }

    suspend fun computeAutomixPlan(
        currentTrack: Track,
        nextTrack: Track,
        currentPosition: Long,
        trackDuration: Long,
        prefs: PlayerPreferences,
        playlistKey: String? = null,
    ): AutomixPlanResult {
        val context = appContext ?: return AutomixPlanResult(null, false)
        val startEpoch = planEpoch.get()
        if (com.alananasss.kittytune.audio.AudioRoutingMatrix.isBitPerfectActive()) {
            clearPlan()
            _automixDebugInfo.value = AutomixDebugInfo(status = "bit-perfect: automix off")
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }
        val currentId = currentTrack.id.toString()
        val nextId = nextTrack.id.toString()
        if (currentId == nextId) {
            clearPlan()
            _automixDebugInfo.value = AutomixDebugInfo(status = "repeat one: native loop")
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }

        val db = AppDatabase.getDatabase(context)
        val (loadedOutBeat, loadedInBeat) = withContext(Dispatchers.IO) {
            db.beatInfoDao().getBeatInfo(currentId) to db.beatInfoDao().getBeatInfo(nextId)
        }
        return computeAutomixPlanSync(
            context = context,
            startEpoch = startEpoch,
            currentTrack = currentTrack,
            nextTrack = nextTrack,
            currentId = currentId,
            nextId = nextId,
            currentPosition = currentPosition,
            trackDuration = trackDuration,
            prefs = prefs,
            playlistKey = playlistKey,
            loadedOutBeat = loadedOutBeat,
            loadedInBeat = loadedInBeat,
        )
    }

    private fun computeAutomixPlanSync(
        context: Context,
        startEpoch: Long,
        currentTrack: Track,
        nextTrack: Track,
        currentId: String,
        nextId: String,
        currentPosition: Long,
        trackDuration: Long,
        prefs: PlayerPreferences,
        playlistKey: String?,
        loadedOutBeat: BeatInfoEntity?,
        loadedInBeat: BeatInfoEntity?,
        dryRun: Boolean = false,
    ): AutomixPlanResult {
        var outBeat = loadedOutBeat
        var inBeat = loadedInBeat

        val wantOnnx = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady
        val outNotAttempted = isOnnxNotAttempted(currentId)
        val inNotAttempted = isOnnxNotAttempted(nextId)
        val outNeedsAnalysis = outBeat == null || !outBeat.isCurrentAnalysis ||
            (wantOnnx && !outBeat.hasOnnxEvidence && outNotAttempted)
        val inNeedsAnalysis = inBeat == null || !inBeat.isCurrentAnalysis ||
            (wantOnnx && !inBeat.hasOnnxEvidence && inNotAttempted)
        if (!dryRun) {
            if (outNeedsAnalysis) maybeAnalyzeBeat(currentTrack, BeatAnalysisPriority.IMMEDIATE)
            if (inNeedsAnalysis && nextId != currentId) maybeAnalyzeBeat(nextTrack, BeatAnalysisPriority.IMMEDIATE)
        }

        val liveAiStatus = if (AutomixEngineConfig.getMode() == AutomixEngineConfig.MODE_AI_ONNX) {
            "beat:${OnnxBeatTracker.lastDiagnostic} · voc:${OnnxVocalTracker.lastDiagnostic}"
        } else null

        var partialDebug = AutomixDebugInfo(
            status = "",
            outBpm = outBeat?.bpm,
            outConfidence = outBeat?.confidence,
            outMixOutMs = outBeat?.mixOutPointMs,
            inBpm = inBeat?.bpm,
            inConfidence = inBeat?.confidence,
            inMixInMs = inBeat?.mixInPointMs,
            engineTag = AutomixEngineConfig.modeTag(
                usedOnnx = outBeat?.hasOnnxEvidence == true && inBeat?.hasOnnxEvidence == true,
            ),
            aiStatus = liveAiStatus,
        )

        val mixModeOn = runCatching {
            TransitionStore.isMixModeEnabledAny(context, playlistKey)
        }.getOrNull()
        if (playlistKey != null && mixModeOn == false) {
            clearPlan()
            _automixDebugInfo.value = partialDebug.copy(status = "mix mode off")
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }
        val savedPairPlan = if (playlistKey != null) {
            runCatching { TransitionStore.loadAny(context, playlistKey, currentTrack.id, nextTrack.id) }.getOrNull()
        } else null

        val isOutFailed = hasFailedAnalysis(currentId) || (outBeat != null && outBeat.bpm <= 0f)
        val isInFailed = hasFailedAnalysis(nextId) || (inBeat != null && inBeat.bpm <= 0f)

        if (isOutFailed || isInFailed) {
            if (dryRun) return AutomixPlanResult(plan = null, pairAnalyzed = true)
            if (savedPairPlan?.preset == TransitionPreset.NONE) {
                clearPlan()
                _automixDebugInfo.value = partialDebug.copy(status = "hard cut (saved NONE)")
                return AutomixPlanResult(plan = null, pairAnalyzed = true)
            }
            val fadePlan = buildSmoothFadeFallbackPlan(
                currentId = currentId,
                nextId = nextId,
                currentPosition = currentPosition,
                trackDuration = trackDuration,
                partialDebug = partialDebug,
                statusTag = "beatless/unsupported",
                reason = "v6.4.5 smooth fade fallback (beatless or unsupported stream)",
                expectedEpoch = startEpoch,
            )
            if (fadePlan != null) {
                return AutomixPlanResult(plan = fadePlan, pairAnalyzed = true)
            }
            clearPlan()
            _automixDebugInfo.value = partialDebug.copy(status = "fallback: stream unsupported")
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }

        if (outBeat == null || inBeat == null) {
            if (dryRun) return AutomixPlanResult(plan = null, pairAnalyzed = false)
            clearPlan()
            val pendingStatus = "fallback: analysis pending (" +
                (if (outBeat == null) "current" else "") +
                (if (outBeat == null && inBeat == null) "+" else "") +
                (if (inBeat == null) "next" else "") + ")"
            _automixDebugInfo.value = partialDebug.copy(status = pendingStatus)
            notifyPlanFallback(AutomixNotice.Reason.ANALYSIS_PENDING, pendingStatus, currentTrack.id)
            return AutomixPlanResult(plan = null, pairAnalyzed = false)
        }

        var bpmOctaveOverridden = false
        if (savedPairPlan != null && savedPairPlan.outBpmOverride in 40f..240f) {
            val ratio = savedPairPlan.outBpmOverride / outBeat.bpm
            if (ratio in 0.495f..0.505f || ratio in 0.995f..1.005f || ratio in 1.995f..2.005f) {
                if (ratio !in 0.995f..1.005f) bpmOctaveOverridden = true
                outBeat = outBeat.copy(bpm = savedPairPlan.outBpmOverride, confidence = maxOf(outBeat.confidence, 0.95f))
            }
        }
        if (savedPairPlan != null && savedPairPlan.inBpmOverride in 40f..240f) {
            val ratio = savedPairPlan.inBpmOverride / inBeat.bpm
            if (ratio in 0.495f..0.505f || ratio in 0.995f..1.005f || ratio in 1.995f..2.005f) {
                if (ratio !in 0.995f..1.005f) bpmOctaveOverridden = true
                inBeat = inBeat.copy(bpm = savedPairPlan.inBpmOverride, confidence = maxOf(inBeat.confidence, 0.95f))
            }
        }
        partialDebug = partialDebug.copy(
            outBpm = outBeat.bpm,
            outConfidence = outBeat.confidence,
            inBpm = inBeat.bpm,
            inConfidence = inBeat.confidence,
        )

        val minRhythmConfidence = minOf(outBeat.confidence, inBeat.confidence)
        if (minRhythmConfidence < TransitionGates.MIN_DJ_CROSSFADE_CONFIDENCE || outBeat.bpm <= 0f || inBeat.bpm <= 0f) {
            if (dryRun) return AutomixPlanResult(plan = null, pairAnalyzed = true)
            if (outNeedsAnalysis || inNeedsAnalysis) {
                clearPlan()
                val upgradingStatus = "re-analyzing rhythm…"
                _automixDebugInfo.value = partialDebug.copy(status = upgradingStatus)
                return AutomixPlanResult(plan = null, pairAnalyzed = false)
            }
            if (savedPairPlan?.preset == TransitionPreset.NONE) {
                clearPlan()
                _automixDebugInfo.value = partialDebug.copy(status = "hard cut (saved NONE)")
                return AutomixPlanResult(plan = null, pairAnalyzed = true)
            }
            val fadePlan = buildSmoothFadeFallbackPlan(
                currentId = currentId,
                nextId = nextId,
                currentPosition = currentPosition,
                trackDuration = trackDuration,
                partialDebug = partialDebug,
                statusTag = "low conf %.2f".format(minRhythmConfidence),
                reason = "v6.4.5 smooth fade (confidence %.2f < %.2f)".format(
                    minRhythmConfidence,
                    TransitionGates.MIN_DJ_CROSSFADE_CONFIDENCE,
                ),
                expectedEpoch = startEpoch,
            )
            if (fadePlan != null) {
                return AutomixPlanResult(plan = fadePlan, pairAnalyzed = true)
            }
            clearPlan()
            _automixDebugInfo.value = partialDebug.copy(status = "fallback: low confidence")
            notifyPlanFallback(
                AutomixNotice.Reason.LOW_CONFIDENCE,
                "beat analysis confidence out/bpm=${outBeat.confidence}/${outBeat.bpm}, in=${inBeat.confidence}/${inBeat.bpm}",
                currentTrack.id,
            )
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }

        if (outBeat.hasCurrentEvidence) warmEvidenceCaches(currentId, outBeat)
        if (inBeat.hasCurrentEvidence) warmEvidenceCaches(nextId, inBeat)

        val periodMs = (60_000f / outBeat.bpm).toDouble()

        val planFingerprint = java.util.Objects.hash(
            currentId,
            nextId,
            playlistKey,
            trackDuration,
            outBeat.bpm,
            outBeat.mixOutPointMs,
            outBeat.keyPitchClass,
            outBeat.keyIsMinor,
            outBeat.energy,
            outBeat.analysisVersion,
            outBeat.evidenceVersion,
            inBeat.bpm,
            inBeat.mixInPointMs,
            inBeat.keyPitchClass,
            inBeat.keyIsMinor,
            inBeat.energy,
            inBeat.analysisVersion,
            inBeat.evidenceVersion,
            savedPairPlan,
            transitionStyleOverride,
            runCatching { prefs.getMixTransitionStyle() }.getOrNull(),
            runCatching { prefs.getMixTransitionBeats() }.getOrDefault(0),
            prefs.getAutomixOverlapMode(),
            prefs.getAutomixOverlapCustomSec(),
            prefs.getAutomixStartOffsetMode(),
            prefs.getAutomixStartOffsetCustomSec(),
            prefs.getAutomixTempoMatchEnabled(),
            prefs.getAutomixHarmonicMixEnabled(),
            prefs.getAutomixDynamicMixPointsEnabled(),
            AutomixEngineConfig.fingerprint(),
        )
        val existingState = if (dryRun) null else cachedPlanState
        val existingPlan = existingState?.plan
        if (existingPlan != null &&
            existingPlan.currentId == currentId &&
            existingPlan.nextId == nextId &&
            currentPosition <= existingPlan.triggerTimeMs + 500L
        ) {
            val remainingToExisting = existingPlan.triggerTimeMs - currentPosition
            val insideCommitWindow = remainingToExisting <= PLAN_COMMIT_LOCK_MS
            val unchangedInputs = existingState.fingerprint == planFingerprint
            if (unchangedInputs || insideCommitWindow) {
                return AutomixPlanResult(plan = existingPlan, pairAnalyzed = true)
            }
        }

        val pairOverrideActive = savedPairPlan != null && !savedPairPlan.isAuto
        val pairOwnsLength = savedPairPlan != null

        val overlapMode = prefs.getAutomixOverlapMode()
        val baseOverlapMs = when (overlapMode) {
            PlayerPreferences.AUTOMIX_OVERLAP_2BARS -> (8 * periodMs).toLong().coerceIn(4_000L, 10_000L)
            PlayerPreferences.AUTOMIX_OVERLAP_4BARS -> (16 * periodMs).toLong().coerceIn(6_000L, 16_000L)
            PlayerPreferences.AUTOMIX_OVERLAP_8BARS -> (32 * periodMs).toLong().coerceIn(10_000L, 20_000L)
            PlayerPreferences.AUTOMIX_OVERLAP_CUSTOM -> prefs.getAutomixOverlapCustomSec() * 1000L
            else -> (16 * periodMs).toLong().coerceIn(6_000L, 16_000L)
        }
        var overlapMs = if (overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_CUSTOM) {
            baseOverlapMs.coerceIn(1_000L, 30_000L)
        } else {
            baseOverlapMs.coerceIn(4_000L, 20_000L)
        }
        val mixBeats = runCatching { prefs.getMixTransitionBeats() }.getOrDefault(0)
        val isHardCutPlan = savedPairPlan?.preset == TransitionPreset.NONE
        if (pairOwnsLength) {
            overlapMs = if (isHardCutPlan) {
                0L
            } else {
                (savedPairPlan!!.bars.beats * periodMs).toLong().coerceIn(2_000L, 30_000L)
            }
        } else if (mixBeats in intArrayOf(4, 8, 16, 32, 64)) {
            overlapMs = (mixBeats * periodMs).toLong().coerceIn(2_000L, 30_000L)
        }
        val userPinnedLength = mixBeats in intArrayOf(4, 8, 16, 32, 64) || overlapMode != 0

        val keyFit = if (prefs.getAutomixHarmonicMixEnabled()) {
            KeyHarmony.between(camelotCode(outBeat.keyPitchClass, outBeat.keyIsMinor), camelotCode(inBeat.keyPitchClass, inBeat.keyIsMinor))
        } else KeyHarmony.Fit.UNKNOWN

        val outVocalCached = cachedVocalSegments(currentId)
        val inVocalCached = cachedVocalSegments(nextId)
        val outBassCached = cachedBassSegments(currentId)
        val inBassCached = cachedBassSegments(nextId)
        val outEnergyCached = cachedEnergySegments(currentId)
        val inEnergyCached = cachedEnergySegments(nextId)
        val outSilenceCached = cachedSilenceSpans(currentId)
        val inSilenceCached = cachedSilenceSpans(nextId)
        val pairStyleSimilarity = if (AutomixEngineConfig.useOnnxVibe()) {
            OnnxStyleTracker.cosineSimilarity(
                cachedStyleEmbedding(currentId),
                cachedStyleEmbedding(nextId),
            )
        } else null
        val outLyricsCached = LyricsVocalBridge.spansForTrack(currentTrack.id)
        val inLyricsCached = LyricsVocalBridge.spansForTrack(nextTrack.id)

        val autopilotProfile = if (AutomixEngineConfig.isAutopilotEnabled()) {
            AdaptiveAutopilotPolicy.selectPairProfile(
                outBpm = outBeat.bpm,
                inBpm = inBeat.bpm,
                outEnergy = outBeat.energy,
                inEnergy = inBeat.energy,
                outVocalMean = AdaptiveAutopilotPolicy.meanVocalActivity(outVocalCached),
                inVocalMean = AdaptiveAutopilotPolicy.meanVocalActivity(inVocalCached),
                styleSimilarity = pairStyleSimilarity,
                useSignalsmith = AutomixEngineConfig.useSignalsmithStretch(),
            )
        } else null

        var tempoRatio = 1f
        var tempoStretchViable = false
        val rhythmTrustedForStretch = minRhythmConfidence >= TransitionGates.MIN_BEATMATCH_CONFIDENCE
        val tempoMatchWanted = when (savedPairPlan?.tempoMatch) {
            TempoMatchMode.MATCH -> true
            TempoMatchMode.ORIGINAL -> false
            else -> prefs.getAutomixTempoMatchEnabled() && rhythmTrustedForStretch
        }
        if (tempoMatchWanted) {
            val (canMatch, ratio) = if (savedPairPlan?.tempoMatch == TempoMatchMode.MATCH) {
                calculateForcedBpmMatch(outBeat.bpm, inBeat.bpm)
            } else {
                val maxStretch = autopilotProfile?.maxTempoStretch ?: AutomixEngineConfig.effectiveMaxTempoStretch()
                val baseMaxDiff = autopilotProfile?.maxBpmDiff ?: AutomixEngineConfig.effectiveMaxBpmDiff()
                val candidates = if (AutomixEngineConfig.isOctaveBpmMatchAllowed()) {
                    listOf(inBeat.bpm, inBeat.bpm * 2f, inBeat.bpm * 0.5f)
                } else {
                    listOf(inBeat.bpm)
                }
                val best = candidates.minByOrNull { abs(outBeat.bpm - it) } ?: inBeat.bpm
                val r = outBeat.bpm / best.coerceAtLeast(1f)
                val maxBpmDiff = max(baseMaxDiff, max(outBeat.bpm, best) * maxStretch * 1.01f)
                if (abs(outBeat.bpm - best) <= maxBpmDiff && r in (1f - maxStretch)..(1f + maxStretch)) {
                    true to r
                } else {
                    false to 1f
                }
            }
            tempoStretchViable = canMatch
            val sonicTinyShift = !AutomixEngineConfig.useSignalsmithStretch() &&
                savedPairPlan?.tempoMatch != TempoMatchMode.MATCH &&
                abs(ratio - 1f) < 0.04f
            tempoRatio = if (canMatch && !sonicTinyShift) ratio else 1f
        }

        val vibeAllowsPitchShift = pairStyleSimilarity == null || pairStyleSimilarity >= 0.48f
        var harmonicShift: HarmonicPitchShift? = if (
            savedPairPlan?.tempoMatch != TempoMatchMode.ORIGINAL &&
            !isHardCutPlan &&
            AutomixEngineConfig.useSignalsmithStretch() &&
            AutomixEngineConfig.isHarmonicPitchShiftEnabled() &&
            prefs.getAutomixHarmonicMixEnabled() &&
            tempoStretchViable &&
            vibeAllowsPitchShift &&
            keyFit == KeyHarmony.Fit.CLASH
        ) {
            computeHarmonicPitchShift(
                outKeyClass = outBeat.keyPitchClass,
                outIsMinor = outBeat.keyIsMinor,
                inKeyClass = inBeat.keyPitchClass,
                inIsMinor = inBeat.keyIsMinor,
            )
        } else null
        var pitchRatio = harmonicShift?.pitchRatio ?: 1f
        var effectiveKeyFit = harmonicShift?.resultingFit ?: keyFit

        val prefStyleResolved = runCatching { prefs.getMixTransitionStyle() }.getOrNull()
            ?.let { name ->
                runCatching { MixTransitionPresets.MixTransitionStyle.valueOf(name) }.getOrNull()
            }
            ?: MixTransitionPresets.MixTransitionStyle.AUTO
        val userPinnedStyle = transitionStyleOverride
            ?: prefStyleResolved.takeIf { it != MixTransitionPresets.MixTransitionStyle.AUTO }

        val chorusDropMode = AutomixEngineConfig.isChorusDropModeEnabled()
        val maxOutroSpanMs = if (chorusDropMode) 95_000L else MAX_BELIEVABLE_OUTRO_MS
        val preInPeriodMs = if (inBeat.bpm > 0f) (60_000f / inBeat.bpm).toDouble() else 0.0
        val preStartOffsetMode = prefs.getAutomixStartOffsetMode()
        val chorusOverridesAutoEntry = chorusDropMode &&
            preStartOffsetMode != PlayerPreferences.AUTOMIX_START_OFFSET_CUSTOM
        val nextFirstVocalMs = LyricsIntroGuard.firstVocalTimestampFromSpans(inLyricsCached)
        val inGuardPhraseBeats = when (inBeat.gridTrust) {
            com.alananasss.kittytune.data.local.GridTrust.PHRASE -> 8
            com.alananasss.kittytune.data.local.GridTrust.BAR -> 4
            com.alananasss.kittytune.data.local.GridTrust.BEAT -> 2
        }
        val preBaseInStartMs = when {
            preStartOffsetMode == PlayerPreferences.AUTOMIX_START_OFFSET_CUSTOM ->
                (prefs.getAutomixStartOffsetCustomSec() * 1000L).coerceAtLeast(0L)
            preStartOffsetMode == PlayerPreferences.AUTOMIX_START_OFFSET_BEGINNING && !chorusDropMode -> 0L
            chorusDropMode -> inBeat.mixInPointMs?.takeIf { it > 0L } ?: inBeat.trustedAnchorMs
            else -> LyricsIntroGuard.resolveSafeIntroStartMs(
                rawMixInMs = if (prefs.getAutomixDynamicMixPointsEnabled()) inBeat.mixInPointMs?.takeIf { it > 0L } else null,
                anchorMs = inBeat.trustedAnchorMs,
                periodMs = preInPeriodMs,
                phraseBeats = inGuardPhraseBeats,
                firstVocalMs = nextFirstVocalMs,
            )
        }
        val preMixOutHint = if (prefs.getAutomixDynamicMixPointsEnabled() || chorusDropMode) {
            outBeat.mixOutPointMs?.takeIf { it > 0L && it >= trackDuration - maxOutroSpanMs }
        } else null
        val preTailAnchorMs = outBeat.downbeatAnchorNear((trackDuration - overlapMs).coerceAtLeast(0L), trackDuration)
        val preHeadAnchorMs = inBeat.downbeatAnchorMs

        var aiPlan: AiTransitionPlanner.AiPlan? = null
        var resolvedAiPlanForLog: String? = null
        if (AutomixEngineConfig.useAiPlanner() && (savedPairPlan == null || savedPairPlan.isAuto) && userPinnedStyle == null && !pairOverrideActive && !isHardCutPlan) {
            aiPlan = runCatching {
                AiTransitionPlanner.plan(
                    AiTransitionPlanner.Input(
                        outBpm = outBeat.bpm,
                        inBpm = inBeat.bpm,
                        keyFit = effectiveKeyFit.takeIf { it != KeyHarmony.Fit.UNKNOWN },
                        outEnergy = outBeat.energy,
                        inEnergy = inBeat.energy,
                        outPeriodMs = periodMs,
                        inPeriodMs = preInPeriodMs,
                        tempoRatio = tempoRatio,
                        tempoStretchViable = (!tempoMatchWanted || tempoStretchViable) &&
                            minOf(outBeat.confidence, inBeat.confidence) >= TransitionGates.MIN_BEATMATCH_CONFIDENCE,
                        outTailAnchorMs = preTailAnchorMs,
                        inHeadAnchorMs = preHeadAnchorMs,
                        earliestLegalTriggerMs = currentPosition + 1_000L,
                        baseMixOutMs = preMixOutHint,
                        baseOverlapMs = overlapMs,
                        baseIncomingStartMs = preBaseInStartMs,
                        allowAutoEntry = preStartOffsetMode == PlayerPreferences.AUTOMIX_START_OFFSET_AUTO || chorusOverridesAutoEntry,
                        nextDurationMs = nextTrack.durationMs ?: 0L,
                        naturalEndMs = trackDuration,
                        outVocalSegments = outVocalCached,
                        inVocalSegments = inVocalCached,
                        outLyricsSpans = outLyricsCached,
                        inLyricsSpans = inLyricsCached,
                        outEnergySegments = outEnergyCached,
                        inEnergySegments = inEnergyCached,
                        outBassSegments = outBassCached,
                        inBassSegments = inBassCached,
                        inSilenceSpans = inSilenceCached,
                        outSilenceSpans = outSilenceCached,
                        outSections = cachedSections(currentId),
                        inSections = cachedSections(nextId),
                        styleSimilarity = pairStyleSimilarity,
                        mixCharacter = autopilotProfile?.mixCharacter ?: AutomixEngineConfig.getMixCharacter(),
                        allowCreativeFx = autopilotProfile?.allowCreativeFx ?: AutomixEngineConfig.isCreativeFxEnabled(),
                        vocalGuardLevel = autopilotProfile?.vocalGuardLevel ?: AutomixEngineConfig.getVocalGuardLevel(),
                        allowDropEntry = if (chorusDropMode) true else (autopilotProfile?.allowDropEntry ?: AutomixEngineConfig.isDropEntryEnabled()),
                        vibeWeight = AutomixEngineConfig.getVibeWeightPercent() / 100f,
                        overlapBias = autopilotProfile?.overlapBias ?: AutomixEngineConfig.getOverlapBias(),
                        maxTempoDelta = autopilotProfile?.maxTempoStretch ?: AutomixEngineConfig.effectiveMaxTempoStretch(),
                        recentStyles = recentAutoStylesFor("$currentId->$nextId"),
                        chorusDropMode = chorusDropMode,
                    )
                )
            }.getOrNull()
            if (aiPlan != null) {
                resolvedAiPlanForLog = if (autopilotProfile != null) {
                    "${autopilotProfile.tag} · ${aiPlan.reason}"
                } else {
                    aiPlan.reason
                }
            }
        }
        var resolvedStyle = savedPairPlan?.toEngineStyle() ?: (userPinnedStyle ?: (aiPlan?.style ?: MixTransitionPresets.autoSelect(
            outBpm = outBeat.bpm,
            inBpm = inBeat.bpm,
            keyFit = effectiveKeyFit.takeIf { it != KeyHarmony.Fit.UNKNOWN },
            energyGap = if (outBeat.energy != null && inBeat.energy != null) {
                abs(outBeat.energy - inBeat.energy)
            } else null,
        )))
        fun isShortFxStyle(style: MixTransitionPresets.MixTransitionStyle): Boolean = when (style) {
            MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
            MixTransitionPresets.MixTransitionStyle.DUB_THROW,
            MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF,
            MixTransitionPresets.MixTransitionStyle.SLAM,
            MixTransitionPresets.MixTransitionStyle.LOOP,
            MixTransitionPresets.MixTransitionStyle.TAPE_STOP -> true
            else -> false
        }
        if (aiPlan != null && !pairOwnsLength && !userPinnedLength) {
            val minAiOverlap = if (isShortFxStyle(resolvedStyle)) 2_400L else 4_000L
            overlapMs = aiPlan.overlapMs.coerceIn(minAiOverlap, 20_000L)
        }
        if (tempoMatchWanted && !tempoStretchViable && userPinnedStyle == null && !pairOverrideActive) {
            resolvedStyle = when (resolvedStyle) {
                MixTransitionPresets.MixTransitionStyle.BLEND ->
                    if (inBeat.bpm >= outBeat.bpm) MixTransitionPresets.MixTransitionStyle.RISE
                    else MixTransitionPresets.MixTransitionStyle.DISSOLVE
                MixTransitionPresets.MixTransitionStyle.FADE ->
                    if (aiPlan != null) resolvedStyle
                    else if (inBeat.bpm >= outBeat.bpm) MixTransitionPresets.MixTransitionStyle.RISE
                    else MixTransitionPresets.MixTransitionStyle.DISSOLVE
                else -> resolvedStyle
            }
        }
        if (!dryRun) _currentTransitionStyle.value = resolvedStyle

        var tempoSyncEnabled = tempoMatchWanted && tempoRatio != 1f

        if (overlapMode == 0 && !pairOwnsLength && aiPlan == null) {
            val effectiveFit = effectiveKeyFit
            val energyGap = if (outBeat.energy != null && inBeat.energy != null) {
                abs(outBeat.energy - inBeat.energy)
            } else 0f
            overlapMs = when (effectiveFit) {
                KeyHarmony.Fit.SAME, KeyHarmony.Fit.NEIGHBOUR -> (overlapMs * 1.2f).toLong()
                KeyHarmony.Fit.DIAGONAL, KeyHarmony.Fit.LIFT ->
                    (overlapMs * 1.1f).toLong()
                KeyHarmony.Fit.CLASH -> minOf(overlapMs, SHORT_BLEND_MS)
                else -> overlapMs
            }
            if (energyGap > BIG_ENERGY_GAP) overlapMs = (overlapMs * 0.7f).toLong()
            overlapMs = overlapMs.coerceIn(4_000L, 20_000L)
        }

        val latestTrigger = trackDuration - overlapMs
        val mixOut = if (prefs.getAutomixDynamicMixPointsEnabled() || chorusDropMode) {
            outBeat.mixOutPointMs?.takeIf { it > 0 && it >= trackDuration - maxOutroSpanMs }
        } else null
        val effectiveTrigger = mixOut?.coerceAtMost(latestTrigger) ?: latestTrigger

        val phraseMs = periodMs * when (outBeat.gridTrust) {
            com.alananasss.kittytune.data.local.GridTrust.PHRASE -> 16.0
            com.alananasss.kittytune.data.local.GridTrust.BAR -> 4.0
            com.alananasss.kittytune.data.local.GridTrust.BEAT -> 2.0
        }
        val barMs = periodMs * BeatAnalyzer.BEATS_PER_BAR
        val outAnchorMs = outBeat.trustedAnchorNear(effectiveTrigger, trackDuration)
        val earliestLegal = currentPosition + 1000L
        val canUseAiTrigger = aiPlan != null &&
            aiPlan.triggerTimeMs in earliestLegal..(trackDuration - 1_500L) &&
            ((!userPinnedLength && !pairOwnsLength) || (trackDuration - aiPlan.triggerTimeMs) >= overlapMs)
        var triggerTime = if (canUseAiTrigger) {
            aiPlan!!.triggerTimeMs
        } else if (earliestLegal <= latestTrigger) {
            snapTriggerToGrid(
                targetMs = effectiveTrigger,
                minMs = earliestLegal,
                maxMs = latestTrigger,
                outAnchorMs = outAnchorMs,
                phraseMs = phraseMs,
                barMs = barMs,
                periodMs = periodMs,
                preferNearest = mixOut != null,
            )
        } else {
            val lateMax = (trackDuration - 3_500L).coerceAtLeast(earliestLegal)
            snapTriggerToGrid(
                targetMs = earliestLegal,
                minMs = earliestLegal,
                maxMs = lateMax,
                outAnchorMs = outAnchorMs,
                phraseMs = phraseMs,
                barMs = barMs,
                periodMs = periodMs,
                preferNearest = false,
            )
        }

        val pairZoneStartMs = savedPairPlan?.zoneStartMs?.takeIf { it >= 0L }
        var anchorIsHandPlaced = false
        if (pairZoneStartMs != null) {
            val zone = pairZoneStartMs
            val earliest = currentPosition + 1000L
            val hardEndMargin = if (isHardCutPlan) 500L else 1_700L
            val hardEnd = (trackDuration - hardEndMargin).coerceAtLeast(0L)
            when {
                zone >= earliest && zone <= hardEnd -> {
                    triggerTime = zone
                    anchorIsHandPlaced = true
                }
                zone < earliest && earliest <= hardEnd &&
                    (earliest - zone) <= HAND_ANCHOR_LATE_FIRE_MS -> {
                    triggerTime = earliest
                    anchorIsHandPlaced = true
                }
                else -> {
                    if (zone > hardEnd || earliest > hardEnd) {
                        notifyPlanFallback(
                            AutomixNotice.Reason.HAND_ANCHOR_ABANDONED,
                            "hand-placed anchor at ${zone}ms sits too close to track end (${trackDuration}ms) - keeping the computed trigger",
                            currentTrack.id,
                        )
                    }
                }
            }
        }

        val roomMs = trackDuration - 500 - triggerTime
        var effectiveOverlapMs = if (anchorIsHandPlaced && pairOwnsLength) {
            overlapMs
        } else {
            overlapMs.coerceAtMost(roomMs)
        }
        val minOverlapMs = when {
            isHardCutPlan -> 0L
            pairOwnsLength -> 1_200L
            mixBeats in intArrayOf(4, 8, 16, 32, 64) -> 1_200L
            anchorIsHandPlaced -> 1_200L
            isShortFxStyle(resolvedStyle) -> 2_200L
            else -> 3_000L
        }
        val availableMs = if (anchorIsHandPlaced && pairOwnsLength) roomMs else effectiveOverlapMs
        if (!isHardCutPlan && availableMs < minOverlapMs) {
            if (dryRun) return AutomixPlanResult(plan = null, pairAnalyzed = true)
            _automixDebugInfo.value = partialDebug.copy(status = "fallback: trigger out of range")
            notifyPlanFallback(
                AutomixNotice.Reason.TRIGGER_OUT_OF_RANGE,
                "remaining ${roomMs}ms cannot hold a ${effectiveOverlapMs}ms blend",
                currentTrack.id,
            )
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }

        val inPeriodMs = (60_000f / inBeat.bpm).toDouble()
        val inAnchorMs = inBeat.trustedAnchorMs
        val startOffsetMode = prefs.getAutomixStartOffsetMode()
        val incomingStart: Long = when (startOffsetMode) {
            PlayerPreferences.AUTOMIX_START_OFFSET_BEGINNING -> 0L
            PlayerPreferences.AUTOMIX_START_OFFSET_CUSTOM -> {
                val customSec = prefs.getAutomixStartOffsetCustomSec()
                val targetMs = customSec * 1000L
                if (targetMs <= 0L) {
                    0L
                } else if (inBeat.bpm > 0f) {
                    val inBarMs = inPeriodMs * 4
                    val inBars = kotlin.math.round((targetMs - inAnchorMs) / inBarMs).toLong().coerceAtLeast(0)
                    (inAnchorMs + inBars * inBarMs).toLong().coerceAtLeast(0L)
                } else {
                    targetMs
                }
            }
            else -> {
                val rawStart = if (prefs.getAutomixDynamicMixPointsEnabled()) {
                    inBeat.mixInPointMs?.takeIf { it > 0 }
                } else null
                LyricsIntroGuard.resolveSafeIntroStartMs(
                    rawMixInMs = rawStart,
                    anchorMs = inAnchorMs,
                    periodMs = inPeriodMs,
                    phraseBeats = inGuardPhraseBeats,
                    firstVocalMs = nextFirstVocalMs,
                )
            }
        }
        val rawPairOffsetMs = savedPairPlan?.offsetMs?.takeIf { it != -1L }
        val incomingDelayMs = if (rawPairOffsetMs != null && rawPairOffsetMs <= -2L) {
            (-rawPairOffsetMs).coerceAtMost((effectiveOverlapMs - 1_000L).coerceAtLeast(0L))
        } else 0L
        val pairOffsetMs = rawPairOffsetMs?.coerceAtLeast(0L)
        val offsetAdjustedStart = pairOffsetMs ?: incomingStart
        val nextDuration = nextTrack.durationMs?.takeIf { it > 2_000L }
        var effectiveIncomingStart = if (nextDuration != null) {
            offsetAdjustedStart.coerceIn(0L, (nextDuration - 1_500L).coerceAtLeast(0L))
        } else {
            offsetAdjustedStart.coerceAtLeast(0L)
        }

        var aiEntryApplied = false
        if (aiPlan != null && rawPairOffsetMs == null &&
            (startOffsetMode == PlayerPreferences.AUTOMIX_START_OFFSET_AUTO || chorusOverridesAutoEntry)
        ) {
            val aiEntry = aiPlan.incomingStartMs
            effectiveIncomingStart = if (nextDuration != null) {
                aiEntry.coerceIn(0L, (nextDuration - 1_500L).coerceAtLeast(0L))
            } else {
                aiEntry.coerceAtLeast(0L)
            }
            aiEntryApplied = true
        }

        val gatesHandPlaced = anchorIsHandPlaced || rawPairOffsetMs != null
        val preRelocIncomingStart = effectiveIncomingStart

        fun relocateIncomingForVocals(baseStartMs: Long, overlapSpanMs: Long, inRatio: Float): Long {
            if (gatesHandPlaced || pairOverrideActive || aiEntryApplied ||
                startOffsetMode != PlayerPreferences.AUTOMIX_START_OFFSET_AUTO ||
                overlapSpanMs <= 2_000L
            ) return baseStartMs
            val relocOutVocal = cachedVocalSegments(currentId)
            val relocInVocal = cachedVocalSegments(nextId)
            val relocOutLyrics = LyricsVocalBridge.spansForTrack(currentTrack.id)
            val relocInLyrics = LyricsVocalBridge.spansForTrack(nextTrack.id)
            if ((relocOutVocal.isEmpty() && relocOutLyrics.isEmpty()) ||
                (relocInVocal.isEmpty() && relocInLyrics.isEmpty())
            ) return baseStartMs
            val outSingsAt: (Long) -> Boolean = { msWall ->
                val spectral = relocOutVocal.isNotEmpty() &&
                    (VocalActivityAnalyzer.valueAt(relocOutVocal, msWall.toDouble()) ?: 0f) > 0.62f
                spectral || relocOutLyrics.any { msWall >= it.first && msWall <= it.last }
            }
            val inSingsAt: (Long) -> Boolean = { mediaMs ->
                val spectral = relocInVocal.isNotEmpty() &&
                    (VocalActivityAnalyzer.valueAt(relocInVocal, mediaMs.toDouble()) ?: 0f) > 0.5f
                spectral || relocInLyrics.any { mediaMs >= it.first && mediaMs <= it.last }
            }
            val halfMs = overlapSpanMs / 2
            val outSingsThrough = run {
                var measured = 0
                var active = 0
                var t = 0L
                while (t < halfMs) {
                    measured++
                    if (outSingsAt(triggerTime + t)) active++
                    t += 250L
                }
                measured > 0 && active.toFloat() / measured > 0.35f
            }
            if (!outSingsThrough) return baseStartMs
            val inBarMs = (inPeriodMs * 4).coerceAtLeast(500.0)
            val lastLegal = ((nextDuration ?: Long.MAX_VALUE) - 1_500L).coerceAtLeast(0L)
            val inSilenceSpans = cachedSilenceSpans(nextId)
            var k = 0
            while (k < 8) {
                val cand = baseStartMs + kotlin.math.round(k * inBarMs).toLong()
                if (cand > lastLegal) break
                if (inSilenceSpans.any { s -> cand >= s.first && cand <= s.last }) {
                    k++
                    continue
                }
                var measured = 0
                var active = 0
                var t = 0L
                while (t < overlapSpanMs) {
                    val mediaMs = cand + (t.toDouble() * inRatio).toLong()
                    measured++
                    if (inSingsAt(mediaMs)) active++
                    t += 250L
                }
                if (measured == 0 || active.toFloat() / measured < 0.30f) {
                    return cand
                }
                k++
            }
            return baseStartMs
        }

        effectiveIncomingStart = relocateIncomingForVocals(preRelocIncomingStart, effectiveOverlapMs, tempoRatio)
        val phaseErrorSec = TransitionGates.phaseEvidence(
            outAnchorMs = outBeat.downbeatAnchorNear(triggerTime, trackDuration),
            outBarMs = periodMs * 4.0,
            outTrust = outBeat.gridTrust,
            pointOutMs = triggerTime,
            inAnchorMs = inBeat.downbeatAnchorMs,
            inBarMs = inPeriodMs * 4.0,
            inTrust = inBeat.gridTrust,
            pointInMs = effectiveIncomingStart,
        )?.takeIf { !gatesHandPlaced }

        val outVocalSegments = cachedVocalSegments(currentId)
        val inVocalSegments = cachedVocalSegments(nextId)
        val rawVocalEvidence = if (outVocalSegments.isNotEmpty() || inVocalSegments.isNotEmpty()) {
            VocalActivityAnalyzer.evidenceFor(
                outSegments = outVocalSegments,
                inSegments = inVocalSegments,
                outStartMs = triggerTime,
                inStartMs = effectiveIncomingStart,
                overlapMs = effectiveOverlapMs,
                inTempoRatio = tempoRatio,
                targetBpm = outBeat.bpm,
                outTrackEndMs = trackDuration,
            )
        } else null
        val vocalEvidence = LyricsVocalBridge.mergeWithEvidence(
            outTrackId = currentTrack.id,
            inTrackId = nextTrack.id,
            outStartMs = triggerTime,
            inStartMs = effectiveIncomingStart,
            overlapMs = effectiveOverlapMs,
            inTempoRatio = tempoRatio,
            targetBpm = outBeat.bpm,
            outTrackEndMs = trackDuration,
            base = rawVocalEvidence,
        )

        val outChromaSegments = cachedChromaSegments(currentId)
        val inChromaSegments = cachedChromaSegments(nextId)
        val outChromaCtx = (triggerTime - BassSwapAnalyzer.KEY_CONTEXT_SECONDS * 1000L)..(triggerTime + effectiveOverlapMs)
        val inChromaCtx = effectiveIncomingStart..(effectiveIncomingStart + BassSwapAnalyzer.KEY_CONTEXT_SECONDS * 1000L)
        var localHarmony = if (outChromaSegments.isNotEmpty() && inChromaSegments.isNotEmpty()) {
            val shiftSemitones = harmonicShift?.semitones ?: 0
            val shifted = BassSwapAnalyzer.overlapHarmony(
                outChroma = outChromaSegments,
                inChroma = inChromaSegments,
                outContext = outChromaCtx,
                inContext = inChromaCtx,
                inPitchShiftSemitones = shiftSemitones,
            )
            if (shiftSemitones != 0 && shifted?.severeClash == true) {
                val raw = BassSwapAnalyzer.overlapHarmony(
                    outChroma = outChromaSegments,
                    inChroma = inChromaSegments,
                    outContext = outChromaCtx,
                    inContext = inChromaCtx,
                    inPitchShiftSemitones = 0,
                )
                if (raw?.severeClash != true) {
                    harmonicShift = null
                    pitchRatio = 1f
                    effectiveKeyFit = keyFit
                    if (userPinnedStyle == null && !pairOverrideActive && !gatesHandPlaced &&
                        resolvedStyle == MixTransitionPresets.MixTransitionStyle.BLEND &&
                        effectiveKeyFit == KeyHarmony.Fit.CLASH
                    ) {
                        resolvedStyle = MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP
                    }
                    raw
                } else shifted
            } else shifted
        } else null

        val effectiveVocalGuard = autopilotProfile?.vocalGuardLevel ?: AutomixEngineConfig.getVocalGuardLevel()
        val gateInput = PairGateInput(
            outBpm = outBeat.bpm,
            inBpm = inBeat.bpm,
            outConfidence = outBeat.confidence,
            inConfidence = inBeat.confidence,
            beatmatchAttempted = tempoMatchWanted,
            beatmatchViable = tempoStretchViable,
            keyFit = effectiveKeyFit,
            keysTrusted = outBeat.keyPitchClass != null && inBeat.keyPitchClass != null,
            pitchCorrected = pitchRatio != 1f,
            outGridTrust = outBeat.gridTrust,
            inGridTrust = inBeat.gridTrust,
            outDownbeatConfidence = outBeat.downbeatConfidence,
            inDownbeatConfidence = inBeat.downbeatConfidence,
            outEnergy = outBeat.energy,
            inEnergy = inBeat.energy,
            beatIntervalSec = kotlin.math.min(periodMs, inPeriodMs) / 1000.0,
            phaseErrorSec = phaseErrorSec,
            vocal = vocalEvidence,
            localHarmony = localHarmony,
            vocalGuardLevel = effectiveVocalGuard,
        )
        val verdict = TransitionGates.evaluate(gateInput)
        val gatesLine = verdict.gates.joinToString(", ") {
            "${it.code.name.lowercase().replace('_', '-')}:${it.severity.name.lowercase()}"
        }
        val refusal = TransitionExplain.refusalFor(verdict)
        if (refusal != null && !gatesHandPlaced && !pairOverrideActive) {
            if (dryRun) return AutomixPlanResult(plan = null, pairAnalyzed = true)
            val strictVocalRefusal = verdict.gates.any { it.code == GateCode.VOICE_OVER_VOICE } &&
                effectiveVocalGuard == AutomixEngineConfig.VOCAL_GUARD_STRICT
            if (!strictVocalRefusal && !isHardCutPlan) {
                val fadePlan = buildSmoothFadeFallbackPlan(
                    currentId = currentId,
                    nextId = nextId,
                    currentPosition = currentPosition,
                    trackDuration = trackDuration,
                    partialDebug = partialDebug.copy(
                        gates = gatesLine.takeIf { verdict.gates.isNotEmpty() },
                    ),
                    statusTag = "fade (${refusal.code})",
                    reason = "v6.4.5 smooth fade fallback (${refusal.code})",
                    expectedEpoch = startEpoch,
                )
                if (fadePlan != null) {
                    return AutomixPlanResult(plan = fadePlan, pairAnalyzed = true)
                }
            }
            clearPlan()
            refusedPairKey = "$currentId->$nextId"
            _automixDebugInfo.value = partialDebug.copy(
                status = "plays out (${refusal.code})",
                refusalCode = refusal.code,
                refusalDetail = refusal.detail,
                gates = gatesLine.takeIf { verdict.gates.isNotEmpty() },
                transitionClass = verdict.transitionClass.name.lowercase(),
            )
            notifyPlanFallback(AutomixNotice.Reason.PAIR_REFUSED, refusal.detail, currentTrack.id)
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }

        var autoLoopBeats = 0
        val outBassSegments = cachedBassSegments(currentId)
        val inBassSegments = cachedBassSegments(nextId)
        if (userPinnedStyle == null && !pairOverrideActive && !gatesHandPlaced && !isHardCutPlan) {
            val needsFilter = verdict.gates.any { it.code == GateCode.NEEDS_FILTER }
            val styleAllowsMuffleUpgrade = resolvedStyle == MixTransitionPresets.MixTransitionStyle.BLEND ||
                resolvedStyle == MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP ||
                resolvedStyle == MixTransitionPresets.MixTransitionStyle.WAVE ||
                resolvedStyle == MixTransitionPresets.MixTransitionStyle.FADE
            val harmoniousCleanAiBlend = aiPlan != null &&
                resolvedStyle == MixTransitionPresets.MixTransitionStyle.BLEND &&
                effectiveKeyFit != KeyHarmony.Fit.CLASH &&
                aiPlan.clashBeats < 1.0f
            if (styleAllowsMuffleUpgrade && !harmoniousCleanAiBlend && MixTechniques.muffleFits(
                    needsFilterFired = needsFilter,
                    tempoSynced = tempoSyncEnabled,
                    outBass = outBassSegments,
                    inBass = inBassSegments,
                    outVocal = outVocalSegments,
                    inVocal = inVocalSegments,
                    triggerTimeMs = triggerTime,
                    overlapMs = effectiveOverlapMs,
                    inStartMs = effectiveIncomingStart,
                    bpm = outBeat.bpm,
                )
            ) {
                resolvedStyle = MixTransitionPresets.MixTransitionStyle.MUFFLE
            } else if (verdict.transitionClass <= TransitionClass.SIMPLE_XFADE && !tempoSyncEnabled &&
                outBassSegments.isNotEmpty() && inBassSegments.isNotEmpty()
            ) {
                val bridge = MixTechniques.bridgeOverlapMs(
                    outBass = outBassSegments,
                    inBass = inBassSegments,
                    outEndMs = (trackDuration - 500L).coerceAtLeast(4_000L),
                    inStartMs = effectiveIncomingStart,
                    bpm = outBeat.bpm,
                    outVocal = outVocalSegments,
                    inVocal = inVocalSegments,
                )
                if (bridge != null) {
                    resolvedStyle = MixTransitionPresets.MixTransitionStyle.BRIDGE
                    val safeEndMs = (trackDuration - 500L).coerceAtLeast(currentPosition + 2_000L)
                    effectiveOverlapMs = bridge.durationMs.coerceAtMost((safeEndMs - currentPosition - 1_000L).coerceAtLeast(2_000L))
                    triggerTime = (safeEndMs - effectiveOverlapMs).coerceAtLeast(currentPosition + 1_000L)
                    val skippedIn = (effectiveIncomingStart + bridge.skipMs).coerceAtMost(14_000L)
                    effectiveIncomingStart = if (nextDuration != null) {
                        skippedIn.coerceIn(0L, (nextDuration - 1_500L).coerceAtLeast(0L))
                    } else {
                        skippedIn.coerceAtLeast(0L)
                    }
                }
            }
            val shortOrVocalOutro = tempoSyncEnabled &&
                resolvedStyle != MixTransitionPresets.MixTransitionStyle.BRIDGE &&
                resolvedStyle != MixTransitionPresets.MixTransitionStyle.SLAM &&
                resolvedStyle != MixTransitionPresets.MixTransitionStyle.TAPE_STOP &&
                ((trackDuration - triggerTime) < (periodMs * 8.0).toLong() || vocalEvidence?.outgoingSingsOut == true)
            val outgoingLoop = MixTechniques.findOutgoingLoop(
                bass = outBassSegments,
                vocal = outVocalSegments,
                bpm = outBeat.bpm,
                downbeatAnchorMs = outBeat.downbeatAnchorNear(trackDuration - 20_000L, trackDuration),
                trackEndMs = trackDuration,
            ) ?: if (shortOrVocalOutro) {
                MixTechniques.findShortOutroLoop(
                    bass = outBassSegments,
                    vocal = outVocalSegments,
                    bpm = outBeat.bpm,
                    downbeatAnchorMs = outBeat.downbeatAnchorNear(trackDuration - 20_000L, trackDuration),
                    earliestStartMs = currentPosition + 2_000L,
                    trackEndMs = trackDuration,
                )
            } else null
            if (outgoingLoop != null) {
                autoLoopBeats = outgoingLoop.beats
                if (aiPlan == null &&
                    resolvedStyle != MixTransitionPresets.MixTransitionStyle.BRIDGE &&
                    outgoingLoop.startMs in (currentPosition + 2_000L)..(trackDuration - 4_000L)
                ) {
                    val shiftedOverlap = effectiveOverlapMs.coerceAtMost(
                        (trackDuration - 500L - outgoingLoop.startMs).coerceAtLeast(2_000L),
                    )
                    val shiftedRawVoc = if (outVocalSegments.isNotEmpty() || inVocalSegments.isNotEmpty()) {
                        VocalActivityAnalyzer.evidenceFor(
                            outSegments = outVocalSegments,
                            inSegments = inVocalSegments,
                            outStartMs = outgoingLoop.startMs,
                            inStartMs = effectiveIncomingStart,
                            overlapMs = shiftedOverlap,
                            inTempoRatio = tempoRatio,
                            targetBpm = outBeat.bpm,
                            outTrackEndMs = trackDuration,
                        )
                    } else null
                    val shiftedVoc = LyricsVocalBridge.mergeWithEvidence(
                        outTrackId = currentTrack.id,
                        inTrackId = nextTrack.id,
                        outStartMs = outgoingLoop.startMs,
                        inStartMs = effectiveIncomingStart,
                        overlapMs = shiftedOverlap,
                        inTempoRatio = tempoRatio,
                        targetBpm = outBeat.bpm,
                        outTrackEndMs = trackDuration,
                        base = shiftedRawVoc,
                    )
                    val shiftedDualVocal = shiftedVoc != null &&
                        minOf(shiftedVoc.outgoing ?: 0f, shiftedVoc.incoming ?: 0f) >= TransitionGates.VOICE_OVER_VOICE_VETO_MIN &&
                        (shiftedVoc.longestRunBeats ?: 0) >= TransitionGates.VOCAL_SUSTAINED_BEATS
                    if (!shiftedDualVocal) {
                        triggerTime = outgoingLoop.startMs
                        effectiveOverlapMs = shiftedOverlap
                    }
                }
            }
        }

        val isAutoDecision = userPinnedStyle == null && !pairOverrideActive && !gatesHandPlaced
        val isTempoRampBridge = AutomixEngineConfig.isTempoRampEnabled() &&
            AutomixEngineConfig.useSignalsmithStretch() &&
            tempoStretchViable &&
            abs(tempoRatio - 1f) >= 0.055f &&
            outBeat.confidence >= 0.70f && inBeat.confidence >= 0.70f &&
            !verdict.gates.any { it.code == GateCode.VOICE_OVER_VOICE }
        var tempoResetOnDemotion = false
        if (verdict.transitionClass <= TransitionClass.SIMPLE_XFADE) {
            val beatmatchVetoed = verdict.gates.any { g ->
                g.severity == GateSeverity.VETO && (
                    g.code == GateCode.TEMPO_DISTANCE ||
                    g.code == GateCode.BEAT_CONFIDENCE ||
                    g.code == GateCode.PHASE_ERROR ||
                    g.code == GateCode.HARMONIC_CLASH
                )
            }
            val keepTightBeatmatch = !beatmatchVetoed &&
                tempoStretchViable &&
                outBeat.confidence >= TransitionGates.MIN_BEATMATCH_CONFIDENCE &&
                inBeat.confidence >= TransitionGates.MIN_BEATMATCH_CONFIDENCE
            if (isAutoDecision &&
                savedPairPlan?.tempoMatch != TempoMatchMode.MATCH &&
                resolvedStyle != MixTransitionPresets.MixTransitionStyle.MUFFLE &&
                !isTempoRampBridge &&
                !keepTightBeatmatch
            ) {
                if (tempoRatio != 1f) tempoResetOnDemotion = true
                tempoRatio = 1f
                tempoSyncEnabled = false
                pitchRatio = 1f
                harmonicShift = null
                effectiveKeyFit = keyFit
            }
            if (isAutoDecision) {
                val relSpeedup = if (outBeat.bpm > 0f) (inBeat.bpm - outBeat.bpm) / outBeat.bpm else 0f
                resolvedStyle = if (!tempoSyncEnabled) {
                    when (resolvedStyle) {
                        MixTransitionPresets.MixTransitionStyle.BLEND,
                        MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
                        MixTransitionPresets.MixTransitionStyle.WAVE -> when {
                            relSpeedup <= -0.10f -> MixTransitionPresets.MixTransitionStyle.DISSOLVE
                            else -> MixTransitionPresets.MixTransitionStyle.ECHO_OUT
                        }
                        MixTransitionPresets.MixTransitionStyle.FADE ->
                            if (aiPlan != null) resolvedStyle
                            else if (relSpeedup >= 0.08f && (trackDuration - triggerTime) >= 5_500L)
                                MixTransitionPresets.MixTransitionStyle.RISE
                            else MixTransitionPresets.MixTransitionStyle.DISSOLVE
                        else -> resolvedStyle
                    }
                } else {
                    when (resolvedStyle) {
                        MixTransitionPresets.MixTransitionStyle.BLEND -> when {
                            relSpeedup >= 0.08f && (trackDuration - triggerTime) >= 5_500L ->
                                MixTransitionPresets.MixTransitionStyle.RISE
                            relSpeedup >= -0.06f -> MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP
                            else -> MixTransitionPresets.MixTransitionStyle.DISSOLVE
                        }
                        MixTransitionPresets.MixTransitionStyle.FADE ->
                            if (aiPlan != null) resolvedStyle
                            else if (relSpeedup >= 0.08f && (trackDuration - triggerTime) >= 5_500L)
                                MixTransitionPresets.MixTransitionStyle.RISE
                            else MixTransitionPresets.MixTransitionStyle.DISSOLVE
                        else -> resolvedStyle
                    }
                }
            }
            if (isAutoDecision && !pairOwnsLength && !userPinnedLength && !isHardCutPlan &&
                resolvedStyle != MixTransitionPresets.MixTransitionStyle.BRIDGE
            ) {
                val capMs = when {
                    !tempoSyncEnabled && resolvedStyle == MixTransitionPresets.MixTransitionStyle.ECHO_OUT -> 4_200L
                    !tempoSyncEnabled -> 3_600L
                    else -> SHORT_BLEND_MS
                }
                val prevOverlapMs = effectiveOverlapMs
                effectiveOverlapMs = minOf(effectiveOverlapMs, capMs)
                if (effectiveOverlapMs < prevOverlapMs && !tempoSyncEnabled && !chorusDropMode) {
                    val maxTailGapMs = (effectiveOverlapMs + 8_500L).coerceAtMost(13_000L)
                    val minLateTrigger = (trackDuration - maxTailGapMs).coerceAtLeast(currentPosition + 1_000L)
                    if (triggerTime < minLateTrigger) {
                        val barMs = periodMs * 4.0
                        val outAnchor = outBeat.downbeatAnchorNear(minLateTrigger, trackDuration)
                        val k = kotlin.math.ceil((minLateTrigger - outAnchor) / barMs).toLong()
                        val snapped = (outAnchor + k * barMs).toLong()
                        val maxSafeTrigger = (trackDuration - effectiveOverlapMs - 500L).coerceAtLeast(currentPosition + 1_000L)
                        triggerTime = snapped.coerceIn(minLateTrigger.coerceAtMost(maxSafeTrigger), maxSafeTrigger)
                    }
                }
            }
            if (tempoResetOnDemotion) {
                effectiveIncomingStart = relocateIncomingForVocals(preRelocIncomingStart, effectiveOverlapMs, 1f)
            }
        } else if (verdict.transitionClass == TransitionClass.CONSERVATIVE_BEATMATCH &&
            isAutoDecision && !pairOwnsLength && !userPinnedLength && !isHardCutPlan
        ) {
            val preserveForStems = (AutomixEngineConfig.isStemMixReady() || chorusDropMode) &&
                (vocalEvidence?.longestRunBeats ?: 0) <= 2 &&
                effectiveOverlapMs in 6_000L..12_000L
            if (!preserveForStems) {
                effectiveOverlapMs = max(minOverlapMs, (effectiveOverlapMs * 0.8f).toLong())
            }
        }
        if (!dryRun) _currentTransitionStyle.value = resolvedStyle

        var kickPhaseTargetMs = 0f
        val outKickProfile = cachedKickProfile(currentId)
        val inKickProfile = cachedKickProfile(nextId)
        if (tempoSyncEnabled && !gatesHandPlaced && !pairOverrideActive && !isHardCutPlan &&
            !bpmOctaveOverridden && outKickProfile != null && inKickProfile != null
        ) {
            val shiftSourceMs = KickLockAnalyzer.lockShiftSourceMs(
                outgoing = outKickProfile,
                incoming = inKickProfile,
                beatWallMs = periodMs,
                inRatio = tempoRatio.toDouble(),
            )
            if (shiftSourceMs != null) {
                val shifted = effectiveIncomingStart + Math.round(shiftSourceMs)
                effectiveIncomingStart = if (nextDuration != null) {
                    shifted.coerceIn(0L, (nextDuration - 1_500L).coerceAtLeast(0L))
                } else {
                    shifted.coerceAtLeast(0L)
                }
                kickPhaseTargetMs = -(shiftSourceMs / tempoRatio).toFloat()
            }
        }
        val kickLockWallMs = (-kickPhaseTargetMs).takeIf { kickPhaseTargetMs != 0f }

        val measuredBassSwapFraction = if (!gatesHandPlaced && !pairOverrideActive && !isHardCutPlan &&
            outBassSegments.isNotEmpty() && inBassSegments.isNotEmpty() &&
            resolvedStyle != MixTransitionPresets.MixTransitionStyle.BRIDGE
        ) {
            val outGridForSwap = BeatPhaseLock.Grid.of(outBeat.trustedAnchorNear(triggerTime, trackDuration), outBeat.bpm)
            BassSwapAnalyzer.chooseSwapFraction(
                fadeStartMs = triggerTime,
                fadeMs = effectiveOverlapMs,
                outGrid = outGridForSwap,
                outBass = outBassSegments,
                inBass = inBassSegments,
                inStartMs = effectiveIncomingStart,
                inRatio = tempoRatio,
            )
        } else null

        if (isAutoDecision &&
            resolvedStyle == MixTransitionPresets.MixTransitionStyle.RISE &&
            trackDuration > 0L && (trackDuration - triggerTime) < 5_500L
        ) {
            resolvedStyle = when {
                !tempoSyncEnabled -> if (inBeat.bpm < outBeat.bpm) {
                    MixTransitionPresets.MixTransitionStyle.DISSOLVE
                } else {
                    MixTransitionPresets.MixTransitionStyle.ECHO_OUT
                }
                effectiveKeyFit == KeyHarmony.Fit.SAME || effectiveKeyFit == KeyHarmony.Fit.NEIGHBOUR ->
                    MixTransitionPresets.MixTransitionStyle.BLEND
                else -> MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP
            }
            if (!dryRun) _currentTransitionStyle.value = resolvedStyle
        }
        if (isAutoDecision && !isHardCutPlan) {
            recordAutoStyle("$currentId->$nextId", resolvedStyle)
        }

        val resolvedUiPreset = resolvedStyle.toTransitionPreset()
        val baseAutoCurves = (savedPairPlan ?: TransitionPlan()).withPresetSelected(resolvedUiPreset)
        val synthesizedCurves = if (savedPairPlan == null || savedPairPlan.isAuto) {
            if (!isHardCutPlan && AutomixEngineConfig.useAiPlanner() && AiCurveSynthesizer.supports(resolvedStyle)) {
                runCatching {
                    AiCurveSynthesizer.synthesize(
                        AiCurveSynthesizer.Input(
                            basePlan = baseAutoCurves,
                            style = resolvedStyle,
                            triggerTimeMs = triggerTime,
                            incomingStartMs = effectiveIncomingStart,
                            overlapMs = effectiveOverlapMs,
                            tempoRatio = tempoRatio,
                            beatsTotal = when {
                                savedPairPlan != null -> savedPairPlan.bars.beats
                                mixBeats in intArrayOf(4, 8, 16, 32, 64) -> mixBeats
                                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_2BARS -> 8
                                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_4BARS -> 16
                                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_8BARS -> 32
                                else -> aiPlan?.lengthBeats ?: 16
                            },
                            outBpm = outBeat.bpm,
                            outVocalSegments = outVocalSegments,
                            inVocalSegments = inVocalSegments,
                            outLyricsSpans = outLyricsCached,
                            inLyricsSpans = inLyricsCached,
                            outBassSegments = outBassSegments,
                            inBassSegments = inBassSegments,
                            outEnergySegments = outEnergyCached,
                            inEnergySegments = inEnergyCached,
                            measuredBassSwapFraction = measuredBassSwapFraction,
                            keyFit = effectiveKeyFit.takeIf { it != KeyHarmony.Fit.UNKNOWN },
                            styleSimilarity = pairStyleSimilarity,
                            vocalThreshold = if (AutomixEngineConfig.useOnnxModels()) 0.50f
                            else VocalActivityAnalyzer.ACTIVE_THRESHOLD,
                        )
                    )
                }.onFailure { t ->
                    Log.w(TAG, "AiCurveSynthesizer failed: ${t.javaClass.simpleName}: ${t.message}")
                }.getOrNull()
            } else null
        } else null
        if (synthesizedCurves != null) {
            resolvedAiPlanForLog = listOfNotNull(
                resolvedAiPlanForLog,
                "curves: ${synthesizedCurves.summary}",
            ).joinToString(" | ")
        }

        val pairExactCurves = when {
            savedPairPlan != null && !savedPairPlan.isAuto -> savedPairPlan
            synthesizedCurves != null -> synthesizedCurves.plan
            else -> baseAutoCurves
        }

        if (!isHardCutPlan && !anchorIsHandPlaced && trackDuration > 4_000L) {
            val safeEndMs = trackDuration - 500L
            if (triggerTime + effectiveOverlapMs > safeEndMs) {
                val pulledTrigger = (safeEndMs - effectiveOverlapMs).coerceAtLeast(currentPosition + 1_000L)
                triggerTime = pulledTrigger
                effectiveOverlapMs = (safeEndMs - triggerTime).coerceAtLeast(1_500L)
            }
        }

        val plan = AutomixPlan(
            currentId = currentId,
            nextId = nextId,
            triggerTimeMs = triggerTime,
            incomingStartMs = effectiveIncomingStart,
            tempoRatio = tempoRatio,
            pitchRatio = pitchRatio,
            overlapMs = effectiveOverlapMs,
            transitionStyle = resolvedStyle,
            tempoSyncEnabled = tempoSyncEnabled,
            exactCurves = pairExactCurves,
            loopBeats = savedPairPlan?.loop?.beats?.takeIf { it > 0 }
                ?: if (resolvedStyle == MixTransitionPresets.MixTransitionStyle.LOOP) {
                    if (outBeat.bpm >= 135f) 2 else 1
                } else autoLoopBeats,
            totalBeats = when {
                savedPairPlan != null -> savedPairPlan.bars.beats
                mixBeats in intArrayOf(4, 8, 16, 32, 64) -> mixBeats
                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_2BARS -> 8
                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_4BARS -> 16
                overlapMode == PlayerPreferences.AUTOMIX_OVERLAP_8BARS -> 32
                else -> aiPlan?.lengthBeats ?: 0
            },
            anchorIsHandPlaced = anchorIsHandPlaced,
            incomingStartIsHandPlaced = rawPairOffsetMs != null,
            isHardCut = isHardCutPlan,
            incomingDelayMs = incomingDelayMs,
            kickPhaseTargetMs = kickPhaseTargetMs,
            bassSwapFraction = measuredBassSwapFraction,
            outAnchorMs = outAnchorMs,
            outPeriodMs = periodMs,
            outBpm = outBeat.bpm.takeIf { it in 40f..240f },
            aiReason = resolvedAiPlanForLog ?: aiPlan?.reason,
            vocalYield = aiPlan?.vocalYield ?: 1f,
            keyClash = effectiveKeyFit == KeyHarmony.Fit.CLASH,
        )

        if (dryRun) {
            return AutomixPlanResult(plan = plan, pairAnalyzed = true)
        }
        val published = synchronized(planStateLock) {
            if (planEpoch.get() != startEpoch) {
                false
            } else {
                refusedPairKey = null
                cachedPlanState = CachedPlanState(plan = plan, fingerprint = planFingerprint)
                true
            }
        }
        if (!published) {
            return AutomixPlanResult(plan = null, pairAnalyzed = true)
        }
        val pitchTag = harmonicShift?.let { hs ->
            val sign = if (hs.semitones > 0) "+" else ""
            " pitch=${"%.4f".format(plan.pitchRatio)}(${sign}${hs.semitones}st:${hs.fromCode}->${hs.toCode})"
        } ?: if (abs(plan.pitchRatio - 1f) >= 0.001f) {
            " pitch=${"%.4f".format(plan.pitchRatio)}"
        } else ""
        val rampTag = if (isTempoRampBridge) " tempoRamp=true" else ""
        val planMsg = "PLAN pair=${currentId}->${nextId} style=${plan.transitionStyle} class=${verdict.transitionClass} " +
            "outBpm=${"%.1f".format(outBeat.bpm)}(c=${"%.2f".format(outBeat.confidence)}) " +
            "inBpm=${"%.1f".format(inBeat.bpm)}(c=${"%.2f".format(inBeat.confidence)}) " +
            "ratio=${"%.4f".format(plan.tempoRatio)}$pitchTag$rampTag trig=${plan.triggerTimeMs}ms inStart=${plan.incomingStartMs}ms " +
            "overlap=${plan.overlapMs}ms exactCurves=${plan.exactCurves != null} " +
            "engine=${AutomixEngineConfig.modeTag(usedOnnx = outBeat.hasOnnxEvidence && inBeat.hasOnnxEvidence)} " +
            "stretcher=${if (AutomixEngineConfig.useSignalsmithStretch()) "Signalsmith" else "Sonic"} " +
            "ai=${resolvedAiPlanForLog ?: "-"}"
        Log.i("AutomixDiag", planMsg)
        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', planMsg)
        _deckCamelotCodes.value = camelotCode(outBeat.keyPitchClass, outBeat.keyIsMinor) to
            camelotCode(inBeat.keyPitchClass, inBeat.keyIsMinor)
        _automixDebugInfo.value = partialDebug.copy(
            status = "plan ready (${resolvedStyle.name.lowercase()})",
            triggerTimeMs = plan.triggerTimeMs,
            incomingStartMs = plan.incomingStartMs,
            tempoRatio = plan.tempoRatio,
            pitchRatio = plan.pitchRatio,
            overlapMs = plan.overlapMs,
            gates = gatesLine.takeIf { verdict.gates.isNotEmpty() },
            transitionClass = verdict.transitionClass.name.lowercase(),
            kickLockMs = kickLockWallMs,
            bassSwapPct = measuredBassSwapFraction?.let { (it * 100f).toInt() },
            engineTag = AutomixEngineConfig.modeTag(usedOnnx = outBeat.hasOnnxEvidence && inBeat.hasOnnxEvidence),
            aiStatus = resolvedAiPlanForLog,
        )

        return AutomixPlanResult(plan = plan, pairAnalyzed = true)
    }

    private fun buildSmoothFadeFallbackPlan(
        currentId: String,
        nextId: String,
        currentPosition: Long,
        trackDuration: Long,
        partialDebug: AutomixDebugInfo,
        statusTag: String,
        reason: String,
        expectedEpoch: Long = planEpoch.get(),
    ): AutomixPlan? {
        if (trackDuration < 4_000L) return null
        if (planEpoch.get() != expectedEpoch) return null
        val fadeFingerprint = java.util.Objects.hash("v645_smooth_fade", currentId, nextId, trackDuration, statusTag)
        val existingState = cachedPlanState
        val existingPlan = existingState?.plan
        if (existingPlan != null &&
            existingPlan.currentId == currentId &&
            existingPlan.nextId == nextId &&
            existingState.fingerprint == fadeFingerprint &&
            currentPosition <= existingPlan.triggerTimeMs + 500L
        ) {
            return existingPlan
        }
        val effOverlap = SMOOTH_FADE_FALLBACK_MS.coerceAtMost((trackDuration / 3L).coerceAtLeast(2_000L))
        val latestTrigger = (trackDuration - 1_500L).coerceAtLeast(0L)
        val rawTrigger = (trackDuration - effOverlap).coerceAtLeast(0L)
        val triggerTime = if (currentPosition >= rawTrigger) {
            (currentPosition + 500L).coerceAtMost(latestTrigger)
        } else {
            rawTrigger.coerceAtMost(latestTrigger)
        }
        val plan = AutomixPlan(
            currentId = currentId,
            nextId = nextId,
            triggerTimeMs = triggerTime,
            incomingStartMs = 0L,
            tempoRatio = 1f,
            pitchRatio = 1f,
            overlapMs = effOverlap,
            transitionStyle = MixTransitionPresets.MixTransitionStyle.FADE,
            tempoSyncEnabled = false,
            exactCurves = null,
            loopBeats = 0,
            totalBeats = 0,
            anchorIsHandPlaced = false,
            incomingStartIsHandPlaced = false,
            isHardCut = false,
            incomingDelayMs = 0L,
            kickPhaseTargetMs = 0f,
            bassSwapFraction = null,
            outAnchorMs = 0L,
            outPeriodMs = 0.0,
            aiReason = reason,
            vocalYield = 1f,
        )
        val published = synchronized(planStateLock) {
            if (planEpoch.get() != expectedEpoch) {
                false
            } else {
                refusedPairKey = null
                cachedPlanState = CachedPlanState(plan = plan, fingerprint = fadeFingerprint)
                true
            }
        }
        if (!published) return null
        _currentTransitionStyle.value = MixTransitionPresets.MixTransitionStyle.FADE
        _automixDebugInfo.value = partialDebug.copy(
            status = "smooth fade ($statusTag)",
            triggerTimeMs = plan.triggerTimeMs,
            incomingStartMs = 0L,
            tempoRatio = 1f,
            pitchRatio = 1f,
            overlapMs = plan.overlapMs,
            transitionClass = TransitionClass.SIMPLE_XFADE.name.lowercase(),
            aiStatus = reason,
        )
        return plan
    }

    internal fun snapTriggerToGrid(
        targetMs: Long,
        minMs: Long,
        maxMs: Long,
        outAnchorMs: Long,
        phraseMs: Double,
        barMs: Double,
        periodMs: Double,
        preferNearest: Boolean,
    ): Long {
        if (maxMs < minMs) return maxMs
        val steps = doubleArrayOf(phraseMs, barMs, periodMs)
        for (step in steps) {
            if (step <= 0.0) continue
            if (preferNearest) {
                val kNear = Math.round((targetMs - outAnchorMs) / step)
                val candNear = Math.round(outAnchorMs + kNear * step)
                if (candNear in minMs..maxMs) return candNear
            }
            val clampedTarget = targetMs.coerceIn(minMs, maxMs)
            val kFloor = kotlin.math.floor((clampedTarget - outAnchorMs) / step).toLong()
            val candFloor = Math.round(outAnchorMs + kFloor * step)
            if (candFloor in minMs..maxMs) return candFloor

            val kCeil = kotlin.math.ceil((minMs - outAnchorMs) / step).toLong()
            val candCeil = Math.round(outAnchorMs + kCeil * step)
            if (candCeil in minMs..maxMs) return candCeil

            val kMax = kotlin.math.floor((maxMs - outAnchorMs) / step).toLong()
            val candMax = Math.round(outAnchorMs + kMax * step)
            if (candMax in minMs..maxMs) return candMax
        }
        return maxMs
    }
}
