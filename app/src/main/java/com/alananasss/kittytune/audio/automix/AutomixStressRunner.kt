package com.alananasss.kittytune.audio.automix

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.utils.AppLogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AutomixStressRunner {

    enum class Mode { IDLE, LIVE_JUMP, BATCH_PLANS }

    enum class OrderMode(val label: String, val logTag: String) {
        QUEUE("Очередь", "queue"),
        SHUFFLE("Случайно", "shuffle"),
        DJ_SET("DJ-сет", "dj_set"),
        MIXED("Микс", "mixed"),
    }

    data class Status(
        val mode: Mode = Mode.IDLE,
        val orderMode: OrderMode = OrderMode.MIXED,
        val processed: Int = 0,
        val total: Int = 0,
        val beatmatched: Int = 0,
        val simpleXfade: Int = 0,
        val failed: Int = 0,
        val lastLine: String = "",
    ) {
        val isRunning: Boolean get() = mode != Mode.IDLE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _orderMode = MutableStateFlow(OrderMode.MIXED)
    val orderMode: StateFlow<OrderMode> = _orderMode.asStateFlow()
    private val _status = MutableStateFlow(Status(orderMode = OrderMode.MIXED))
    val status: StateFlow<Status> = _status.asStateFlow()

    fun setOrderMode(mode: OrderMode) {
        _orderMode.value = mode
        _status.value = _status.value.copy(orderMode = mode)
    }

    suspend fun orderTracksForStress(
        context: Context,
        tracks: List<Track>,
        mode: OrderMode,
        lockFirst: Boolean = false,
    ): List<Track> {
        if (tracks.size <= 2 || mode == OrderMode.QUEUE) return tracks
        val head = if (lockFirst) listOf(tracks.first()) else emptyList()
        val pool = if (lockFirst) tracks.drop(1) else tracks
        return when (mode) {
            OrderMode.QUEUE -> tracks
            OrderMode.SHUFFLE -> head + pool.shuffled()
            OrderMode.DJ_SET -> buildDjSetOrder(context, tracks, lockFirst)
            OrderMode.MIXED -> {
                val dj = buildDjSetOrder(context, tracks, lockFirst)
                val base = if (lockFirst) dj.drop(1) else dj
                val result = ArrayList<Track>(tracks.size)
                if (lockFirst) result.add(tracks.first())
                val remaining = ArrayList(base)
                var djTurn = true
                while (remaining.isNotEmpty()) {
                    if (djTurn) {
                        val take = minOf(6, remaining.size)
                        repeat(take) { result.add(remaining.removeAt(0)) }
                    } else {
                        val take = minOf(4, remaining.size)
                        repeat(take) {
                            val idx = kotlin.random.Random.nextInt(remaining.size)
                            result.add(remaining.removeAt(idx))
                        }
                    }
                    djTurn = !djTurn
                }
                result
            }
        }
    }

    private suspend fun buildDjSetOrder(
        context: Context,
        tracks: List<Track>,
        lockFirst: Boolean,
    ): List<Track> = withContext(Dispatchers.IO) {
        val dao = AppDatabase.getDatabase(context).beatInfoDao()
        val meta = tracks.map { t ->
            val idStr = t.id.toString()
            val info = runCatching { dao.getBeatInfo(idStr) }.getOrNull()
            HarmonicSetOptimizer.TrackMeta(
                id = idStr,
                bpm = info?.bpm?.takeIf { it > 1f },
                keyPitchClass = info?.keyPitchClass,
                keyIsMinor = info?.keyIsMinor,
                energy = info?.energy,
                styleEmbedding = AutomixManager.cachedStyleEmbeddingOrNull(idStr),
            )
        }
        val analyzedCount = meta.count { it.bpm != null }
        if (analyzedCount < 2) {
            return@withContext if (lockFirst) listOf(tracks.first()) + tracks.drop(1).shuffled() else tracks.shuffled()
        }
        val optimized = HarmonicSetOptimizer.optimize(
            tracks = tracks,
            meta = meta,
            lockFirst = lockFirst,
            allowHarmonicPitchShift = AutomixEngineConfig.isHarmonicPitchShiftEnabled(),
            allowTempoRamp = AutomixEngineConfig.isTempoRampEnabled(),
        )
        optimized.tracks
    }

    @Volatile private var activeJob: Job? = null
    @Volatile private var wakeLock: PowerManager.WakeLock? = null

    fun stop() {
        val prev = _status.value
        activeJob?.cancel()
        activeJob = null
        releaseWakeLock()
        if (prev.isRunning) {
            val msg = "STRESS_STOP mode=${prev.mode} done=${prev.processed}/${prev.total} " +
                "beatmatch=${prev.beatmatched} simple=${prev.simpleXfade} fail=${prev.failed}"
            Log.i("AutomixDiag", msg)
            AppLogManager.recordAutomixDiag('I', msg)
            _status.value = prev.copy(mode = Mode.IDLE, lastLine = "Остановлено (${prev.processed}/${prev.total})")
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock(context: Context) {
        releaseWakeLock()
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KittyTune:AutomixStress")
            wl?.setReferenceCounted(false)
            wl?.acquire(10L * 60L * 60L * 1000L)
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val wl = wakeLock
            wakeLock = null
            if (wl?.isHeld == true) wl.release()
        }
    }

    fun startLiveJump(
        context: Context,
        getCurrentTrack: () -> Track?,
        getNextTrack: () -> Track?,
        getQueueStats: () -> Pair<Int, Int>,
        advanceTrackOnStall: () -> Unit,
    ) {
        stop()
        val app = context.applicationContext
        acquireWakeLock(app)
        val (_, initialTotal) = getQueueStats()
        _status.value = Status(
            mode = Mode.LIVE_JUMP,
            processed = 0,
            total = initialTotal,
            lastLine = "Запуск живого авто-прогона…",
        )
        AppLogManager.recordAutomixDiag('I', "STRESS_START mode=LIVE_JUMP queueSize=$initialTotal")

        activeJob = scope.launch {
            var jumpedTrackId: Long? = null
            var trackSeenAtMs = SystemClock.elapsedRealtime()
            var lastTrackId: Long? = null
            var wasMixing = false
            var lastProgressPosMs = -1L
            var lastMovedAtMs = SystemClock.elapsedRealtime()
            var done = 0
            var beatmatched = 0
            var simple = 0
            var stalls = 0

            try {
                while (isActive) {
                    val (curIdx, qSize) = withContext(Dispatchers.Main) { getQueueStats() }
                    val curr = withContext(Dispatchers.Main) { getCurrentTrack() }
                    val next = withContext(Dispatchers.Main) { getNextTrack() }
                    if (curr == null || next == null) {
                        val finishMsg = "STRESS_DONE mode=LIVE_JUMP done=$done/$qSize beatmatch=$beatmatched simple=$simple stalls=$stalls"
                        AppLogManager.recordAutomixDiag('I', finishMsg)
                        _status.value = Status(
                            mode = Mode.IDLE,
                            processed = done,
                            total = qSize,
                            beatmatched = beatmatched,
                            simpleXfade = simple,
                            failed = stalls,
                            lastLine = "Готово: $done переходов (бит:$beatmatched, прост:$simple, сбои:$stalls)",
                        )
                        break
                    }

                    val now = SystemClock.elapsedRealtime()
                    if (curr.id != lastTrackId) {
                        if (lastTrackId != null) done++
                        lastTrackId = curr.id
                        jumpedTrackId = null
                        trackSeenAtMs = now
                        lastProgressPosMs = -1L
                        lastMovedAtMs = now
                    }

                    val isMixing = MusicManager.isCrossfadingOut || MusicManager.isTransitionRunning()
                    if (wasMixing && !isMixing) {
                        trackSeenAtMs = now
                        lastMovedAtMs = now
                    }
                    wasMixing = isMixing
                    val (posMs, durMs, pState, isPlayingNow) = withContext(Dispatchers.Main) {
                        val p = MusicManager.player
                        val pos = runCatching { p.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
                        val dur = runCatching { p.duration.takeIf { it > 0L } ?: curr.actualDurationMs }.getOrDefault(curr.actualDurationMs)
                        val st = runCatching { p.playbackState }.getOrDefault(Player.STATE_IDLE)
                        val pl = runCatching { p.isPlaying }.getOrDefault(false)
                        Quad(pos, dur, st, pl)
                    }

                    if (posMs != lastProgressPosMs && isPlayingNow) {
                        lastProgressPosMs = posMs
                        lastMovedAtMs = now
                    }

                    if (!isMixing && (now - lastMovedAtMs) > 22_000L && pState != Player.STATE_READY) {
                        stalls++
                        val sMsg = "STRESS_STALL_SKIP idx=$curIdx id=${curr.id} title=${curr.title} state=$pState pos=${posMs}ms"
                        Log.w("AutomixDiag", sMsg)
                        AppLogManager.recordAutomixDiag('W', sMsg)
                        lastMovedAtMs = now
                        withContext(Dispatchers.Main) { advanceTrackOnStall() }
                        delay(1_500L)
                        continue
                    }

                    val plan = AutomixManager.currentAutomixPlan
                    val planReady = plan != null &&
                        plan.currentId == curr.id.toString() &&
                        plan.nextId == next.id.toString()

                    val settledOnTrack = (now - trackSeenAtMs) >= 3_200L
                    if (!isMixing && settledOnTrack && jumpedTrackId != curr.id && isPlayingNow && durMs > 28_000L) {
                        if (planReady && plan != null) {
                            val targetPos = (plan.triggerTimeMs - 21_500L).coerceAtLeast(0L)
                            if (posMs + 2_500L < targetPos) {
                                withContext(Dispatchers.Main) {
                                    MusicManager.seekActiveForStressTest(targetPos)
                                }
                            }
                            jumpedTrackId = curr.id
                            if (plan.tempoSyncEnabled) beatmatched++ else simple++
                            val jMsg = "STRESS_JUMP idx=${curIdx + 1}/$qSize ${curr.id}->${next.id} style=${plan.transitionStyle} " +
                                "ratio=${"%.4f".format(plan.tempoRatio)} seekTo=${targetPos}ms trig=${plan.triggerTimeMs}ms"
                            AppLogManager.recordAutomixDiag('I', jMsg)
                        } else if ((now - trackSeenAtMs) >= 12_000L) {
                            val targetPos = (durMs - 14_000L).coerceAtLeast(0L)
                            if (posMs + 2_500L < targetPos) {
                                withContext(Dispatchers.Main) {
                                    MusicManager.seekActiveForStressTest(targetPos)
                                }
                            }
                            jumpedTrackId = curr.id
                            simple++
                            AppLogManager.recordAutomixDiag(
                                'I',
                                "STRESS_JUMP_NOPLAN idx=${curIdx + 1}/$qSize ${curr.id}->${next.id} seekTo=${targetPos}ms",
                            )
                        }
                    }

                    _status.value = Status(
                        mode = Mode.LIVE_JUMP,
                        processed = done,
                        total = qSize,
                        beatmatched = beatmatched,
                        simpleXfade = simple,
                        failed = stalls,
                        lastLine = "Трек ${curIdx + 1}/$qSize · ${curr.title?.take(22) ?: "?"} · ${if (isMixing) "СВЕДЕНИЕ" else if (planReady) "план ОК" else "анализ…"}",
                    )
                    delay(600L)
                }
            } finally {
                releaseWakeLock()
            }
        }
    }

    fun startBatchDryRun(
        context: Context,
        tracksSnapshot: List<Track>,
        order: OrderMode = _orderMode.value,
    ) {
        stop()
        if (tracksSnapshot.size < 2) {
            _status.value = Status(mode = Mode.IDLE, orderMode = order, lastLine = "В очереди меньше 2 треков")
            return
        }
        val app = context.applicationContext
        val prefs = PlayerPreferences(app)
        acquireWakeLock(app)
        val totalPairs = tracksSnapshot.size - 1
        _status.value = Status(
            mode = Mode.BATCH_PLANS,
            orderMode = order,
            processed = 0,
            total = totalPairs,
            lastLine = "Подготовка (${order.label}) · $totalPairs пар…",
        )

        activeJob = scope.launch(Dispatchers.IO) {
            val orderedTracks = orderTracksForStress(app, tracksSnapshot, order, lockFirst = false)
            AppLogManager.recordAutomixDiag(
                'I',
                "STRESS_BATCH_START tracks=${orderedTracks.size} pairs=$totalPairs order=${order.logTag} " +
                    "chorusDrop=${AutomixEngineConfig.isChorusDropModeEnabled()} autopilot=${AutomixEngineConfig.isAutopilotEnabled()}",
            )
            val styleCounts = LinkedHashMap<String, Int>()
            var beatmatched = 0
            var simple = 0
            var failed = 0
            var refused = 0
            var keyClashes = 0
            var pitchShifted = 0
            var highClashCount = 0
            val tStart = SystemClock.elapsedRealtime()

            try {
                AutomixManager.cancelLookaheadAnalysis()
                val firstOk = AutomixManager.analyzeTrackForStress(orderedTracks[0])
                if (!firstOk) failed++

                for (i in 0 until totalPairs) {
                    if (!isActive) break
                    val a = orderedTracks[i]
                    val b = orderedTracks[i + 1]

                    _status.value = Status(
                        mode = Mode.BATCH_PLANS,
                        processed = i,
                        total = totalPairs,
                        beatmatched = beatmatched,
                        simpleXfade = simple,
                        failed = failed,
                        lastLine = "Анализ ${i + 1}/$totalPairs · ${b.title?.take(22) ?: b.id}",
                    )

                    val bOk = AutomixManager.analyzeTrackForStress(b)
                    if (!bOk) {
                        failed++
                        AppLogManager.recordAutomixDiag(
                            'W',
                            "BATCH_PAIR idx=${i + 1}/$totalPairs ${a.id}->${b.id} status=ANALYZE_FAIL title=${b.title}",
                        )
                        continue
                    }

                    val aDur = a.actualDurationMs.takeIf { it > 10_000L } ?: 180_000L
                    val res = AutomixManager.computeAutomixPlanDryRun(a, b, aDur, prefs)
                    val plan = res.plan
                    if (plan == null) {
                        refused++
                        AppLogManager.recordAutomixDiag(
                            'I',
                            "BATCH_PAIR idx=${i + 1}/$totalPairs ${a.id}->${b.id} status=REFUSED_OR_NULL",
                        )
                    } else {
                        val sName = plan.transitionStyle.name
                        styleCounts[sName] = (styleCounts[sName] ?: 0) + 1
                        if (plan.tempoSyncEnabled) beatmatched++ else simple++
                        if (plan.keyClash) keyClashes++
                        if (kotlin.math.abs(plan.pitchRatio - 1f) >= 0.001f) pitchShifted++
                        val ai = plan.aiReason.orEmpty()
                        if (ai.contains("clash ") && !ai.contains("clash 0,0b") && !ai.contains("clash 0.0b")) {
                            highClashCount++
                        }
                        AppLogManager.recordAutomixDiag(
                            'I',
                            "BATCH_PAIR idx=${i + 1}/$totalPairs ${a.id}->${b.id} style=$sName sync=${plan.tempoSyncEnabled} " +
                                "ratio=${"%.4f".format(plan.tempoRatio)} pitch=${"%.4f".format(plan.pitchRatio)} " +
                                "keyClash=${plan.keyClash} trig=${plan.triggerTimeMs}ms/${aDur}ms inStart=${plan.incomingStartMs}ms " +
                                "overlap=${plan.overlapMs}ms ai=${ai.take(220)}",
                        )
                    }

                    _status.value = Status(
                        mode = Mode.BATCH_PLANS,
                        processed = i + 1,
                        total = totalPairs,
                        beatmatched = beatmatched,
                        simpleXfade = simple,
                        failed = failed,
                        lastLine = "Готово ${i + 1}/$totalPairs · бит:$beatmatched прост:$simple отказ:$refused сбой:$failed",
                    )
                }

                val elapsedSec = (SystemClock.elapsedRealtime() - tStart) / 1000L
                val stylesStr = styleCounts.entries.sortedByDescending { it.value }
                    .joinToString(", ") { "${it.key}=${it.value}" }
                val summary = "STRESS_BATCH_DONE sec=$elapsedSec pairs=$totalPairs beatmatch=$beatmatched " +
                    "simple=$simple refused=$refused analyzeFail=$failed keyClash=$keyClashes " +
                    "pitchShift=$pitchShifted vocalClash=$highClashCount styles=[$stylesStr]"
                Log.i("AutomixDiag", summary)
                AppLogManager.recordAutomixDiag('I', summary)
                _status.value = Status(
                    mode = Mode.IDLE,
                    processed = totalPairs,
                    total = totalPairs,
                    beatmatched = beatmatched,
                    simpleXfade = simple,
                    failed = failed,
                    lastLine = "Завершено за ${elapsedSec}с · бит:$beatmatched прост:$simple сбой:$failed",
                )
            } finally {
                releaseWakeLock()
            }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
