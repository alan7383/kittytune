package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.alananasss.kittytune.data.zapret.ZapretManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object AutomixModels {

    private const val TAG = "AutomixModels"

    private const val HF_BASE = "https://huggingface.co/sneoww98/KittyTune-AutoMix/resolve/main/"

    data class ModelSpec(
        val fileName: String,
        val bytes: Long,
        val sha256: String,
        val label: String,
    ) {
        val url: String get() = HF_BASE + fileName
    }

    val BEAT = ModelSpec(
        fileName = "beat_this_final0.onnx",
        bytes = 83_106_082L,
        sha256 = "72981de84ee18c8034b526e192a8d5da1f17ea566c27f578c7774777a7b5a0be",
        label = "Beat This! Final",
    )

    val BEAT_SMALL = ModelSpec(
        fileName = "beat_this_small0.onnx",
        bytes = 10_499_024L,
        sha256 = "a23f37cd9db3a65f4be0e91c2d5dc6886cd4ba9ef2ec70158d0223e3710006db",
        label = "Beat This! Small",
    )

    val VOCALS = ModelSpec(
        fileName = "voxtcn_int8.onnx",
        bytes = 2_696_531L,
        sha256 = "4f276dc7f91e0677853ec7eb6f12e4072fa5b6258995c24ca53ca1e6749744cd",
        label = "VoxTCN",
    )

    val KEY = ModelSpec(
        fileName = "keysh-162k.onnx",
        bytes = 665_948L,
        sha256 = "b3dc1a9780f796c15bedac4318c1a455cc82967d4b981f0535b70e88d151debb",
        label = "Keysh",
    )

    val STYLE = ModelSpec(
        fileName = "discogs-effnet-bsdynamic-1.onnx",
        bytes = 18_027_718L,
        sha256 = "a280825b334797cf677939db8cd5762c0392aedd0ca6415dbc1cd083f045e43c",
        label = "EffNet",
    )

    val STEMS = ModelSpec(
        fileName = "scnet.int8.onnx",
        bytes = 12_900_277L,
        sha256 = "98228931494151762a1c4ab1ec7899a894b1f81fd4a509921a9d2f9bacc50845",
        label = "SCNet",
    )

    val SECTIONS = ModelSpec(
        fileName = "linkseg_7c.onnx",
        bytes = 1_574_039L,
        sha256 = "c1dac2e094d260678d0097b85da6f5189abfe87af4b9c6f7adebaf99f4896125",
        label = "LinkSeg",
    )

    private val ALL = listOf(BEAT, VOCALS, KEY, STYLE, STEMS, SECTIONS)

    val CATALOG = ALL + BEAT_SMALL

    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _beatSmallState = MutableStateFlow<State>(State.Missing)
    val beatSmallState: StateFlow<State> = _beatSmallState.asStateFlow()

    private val _selfTestStatus = MutableStateFlow<String?>(null)
    val selfTestStatus: StateFlow<String?> = _selfTestStatus.asStateFlow()

    private val modelStates = LinkedHashMap<String, MutableStateFlow<State>>().apply {
        for (model in CATALOG) put(model.fileName, MutableStateFlow(State.Missing))
    }

    private val modelMutexes = LinkedHashMap<String, Mutex>().apply {
        for (model in CATALOG) put(model.fileName, Mutex())
    }

    private val modelGenerations = LinkedHashMap<String, Long>().apply {
        for (model in CATALOG) put(model.fileName, 0L)
    }

    private val activeCalls = ConcurrentHashMap<String, Call>()

    fun stateOf(model: ModelSpec): StateFlow<State> = modelStates.getValue(model.fileName).asStateFlow()

    val isReady: Boolean get() = isBeatReady && isVocalsReady
    val isBeatReady: Boolean get() = isPresent(BEAT) || isBeatSmallReady
    val isBeatSmallReady: Boolean get() = isPresent(BEAT_SMALL)
    val isVocalsReady: Boolean get() = isPresent(VOCALS)
    val isKeyReady: Boolean get() = isPresent(KEY)
    val isStyleReady: Boolean get() = isPresent(STYLE)
    val isStemsReady: Boolean get() = isPresent(STEMS)
    val isSectionsReady: Boolean get() = isPresent(SECTIONS)

    @Volatile private var beatSmallAssetPresent: Boolean = false
    val isBeatSmallBundled: Boolean get() = beatSmallAssetPresent || isBeatSmallReady

    fun activeBeatModel(): ModelSpec {
        val preferSmall = AutomixEngineConfig.getBeatModel() == AutomixEngineConfig.BEAT_MODEL_SMALL ||
            OnnxBeatTracker.isFinal0Demoted()
        val smallUsable = isBeatSmallReady && !OnnxBeatTracker.isModelBroken(BEAT_SMALL.fileName)
        val finalUsable = isPresent(BEAT) && !OnnxBeatTracker.isModelBroken(BEAT.fileName)
        return when {
            preferSmall && smallUsable -> BEAT_SMALL
            finalUsable && !OnnxBeatTracker.isFinal0Demoted() -> BEAT
            smallUsable -> BEAT_SMALL
            finalUsable -> BEAT
            else -> if (preferSmall && isBeatSmallReady) BEAT_SMALL else BEAT
        }
    }

    @Volatile var lastError: String? = null
        private set

    internal val onnxLock = Any()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val stageIoLock = Any()
    @Volatile private var appContext: Context? = null
    @Volatile private var filesDir: File? = null
    private val downloadJobs = LinkedHashMap<String, Job>()
    private var bulkJob: Job? = null
    private var stageJob: Job? = null
    private var selfTestJob: Job? = null

    private val httpClient by lazy {
        ZapretManager.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun install(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            appContext = app
            if (filesDir == null) {
                filesDir = app.filesDir
            }
            beatSmallAssetPresent = hasBundledAsset(app, BEAT_SMALL.fileName)
            for (legacy in listOf(
                "beat_this_final2_int8.onnx",
                "beattcn_fp32.onnx",
                "beattcn_int8.onnx",
                "skey.onnx",
            )) {
                runCatching {
                    File(app.filesDir, legacy).takeIf { it.exists() }?.delete()
                    File(app.filesDir, "$legacy.part").takeIf { it.exists() }?.delete()
                    File(app.filesDir, "$legacy.tmp").takeIf { it.exists() }?.delete()
                    File(app.filesDir, "$legacy.sha256").takeIf { it.exists() }?.delete()
                }
            }
            for (model in CATALOG) {
                verifyCachedFileLocked(model)
                modelStates.getValue(model.fileName).value = if (isPresent(model)) State.Ready else State.Missing
            }
            _beatSmallState.value = if (isPresent(BEAT_SMALL)) State.Ready else State.Missing
            refreshAggregateStateLocked()
        }
        if (hasAnyBundledAsset(app) && !CATALOG.all(::isPresent)) {
            stageBundledModelsAsync(app)
        }
    }

    fun isModelPresent(model: ModelSpec): Boolean = isPresent(model)

    fun path(model: ModelSpec): String {
        val file = fileFor(model) ?: throw FileNotFoundException("AutomixModels.install not called")
        if (isPresent(model)) return file.absolutePath
        appContext?.let { ctx ->
            synchronized(stageIoLock) {
                if (hasBundledAsset(ctx, model.fileName)) {
                    stageSingleModel(ctx, model)
                    if (isPresent(model)) {
                        synchronized(lock) {
                            modelStates.getValue(model.fileName).value = State.Ready
                            if (model == BEAT_SMALL) _beatSmallState.value = State.Ready
                            refreshAggregateStateLocked()
                        }
                    }
                }
            }
        }
        if (isPresent(model)) return file.absolutePath
        throw FileNotFoundException("${model.fileName} not downloaded yet")
    }

    fun download() {
        val ctx = appContext ?: return
        if (hasAnyBundledAsset(ctx)) {
            stageBundledModelsAsync(ctx)
        }
        synchronized(lock) {
            if (bulkJob?.isActive == true) return
            bulkJob = scope.launch {
                for (model in CATALOG) {
                    if (!isActive) break
                    if (isPresent(model)) continue
                    startDownload(model).join()
                }
                refreshAggregateState()
            }
        }
    }

    fun download(model: ModelSpec) {
        if (appContext == null) return
        if (model !in CATALOG) return
        startDownload(model)
    }

    fun cancelDownload(model: ModelSpec) {
        if (model !in CATALOG) return
        val callToCancel: Call?
        synchronized(lock) {
            bumpGenerationLocked(model)
            downloadJobs.remove(model.fileName)?.cancel()
            callToCancel = activeCalls.remove(model.fileName)
            fileFor(model)?.let { file ->
                File(file.parentFile, "${model.fileName}.part").delete()
            }
            val nextState = if (isPresent(model)) State.Ready else State.Missing
            modelStates.getValue(model.fileName).value = nextState
            if (model == BEAT_SMALL) _beatSmallState.value = nextState
            refreshAggregateStateLocked()
        }
        callToCancel?.cancel()
    }

    fun delete(model: ModelSpec): Boolean {
        if (model !in CATALOG) return false
        val callToCancel: Call?
        val proceed: Boolean
        synchronized(lock) {
            proceed = stageJob?.isActive != true
            if (proceed) {
                bumpGenerationLocked(model)
                downloadJobs.remove(model.fileName)?.cancel()
                callToCancel = activeCalls.remove(model.fileName)
                val file = fileFor(model)
                if (file != null) {
                    file.delete()
                    File(file.parentFile, "${model.fileName}.tmp").delete()
                    File(file.parentFile, "${model.fileName}.part").delete()
                    File(file.parentFile, "${model.fileName}.sha256").delete()
                }
                modelStates.getValue(model.fileName).value = State.Missing
                if (model == BEAT_SMALL) {
                    _beatSmallState.value = State.Missing
                }
                refreshAggregateStateLocked()
            } else {
                callToCancel = null
            }
        }
        callToCancel?.cancel()
        if (!proceed) return false
        releaseTracker(model)
        AutomixManager.clearPlan()
        Log.i(TAG, "Automix model ${model.fileName} deleted")
        return true
    }

    fun delete(): Boolean {
        val callsToCancel = ArrayList<Call>()
        val released = ArrayList<ModelSpec>(CATALOG.size)
        synchronized(lock) {
            if (stageJob?.isActive == true) return false
            bulkJob?.cancel()
            bulkJob = null
            for (model in CATALOG) {
                bumpGenerationLocked(model)
                downloadJobs.remove(model.fileName)?.cancel()
                activeCalls.remove(model.fileName)?.let { callsToCancel.add(it) }
                released.add(model)
                fileFor(model)?.let { file ->
                    file.delete()
                    File(file.parentFile, "${model.fileName}.tmp").delete()
                    File(file.parentFile, "${model.fileName}.part").delete()
                    File(file.parentFile, "${model.fileName}.sha256").delete()
                }
                modelStates.getValue(model.fileName).value = State.Missing
            }
            lastError = null
            _selfTestStatus.value = null
            _beatSmallState.value = State.Missing
            _state.value = State.Missing
        }
        for (call in callsToCancel) {
            call.cancel()
        }
        for (model in released) {
            releaseTracker(model)
        }
        AutomixManager.clearPlan()
        Log.i(TAG, "Automix downloaded weights cleared")
        return true
    }

    private fun currentGeneration(model: ModelSpec): Long = synchronized(lock) {
        modelGenerations.getValue(model.fileName)
    }

    private fun bumpGenerationLocked(model: ModelSpec): Long {
        val next = modelGenerations.getValue(model.fileName) + 1L
        modelGenerations[model.fileName] = next
        return next
    }

    private fun startDownload(model: ModelSpec): Job {
        synchronized(lock) {
            downloadJobs[model.fileName]?.let { existing ->
                if (existing.isActive) return existing
            }
            val gen = bumpGenerationLocked(model)
            val flow = modelStates.getValue(model.fileName)
            val mutex = modelMutexes.getValue(model.fileName)
            val job = scope.launch {
                if (isPresent(model)) {
                    synchronized(lock) {
                        if (modelGenerations.getValue(model.fileName) != gen) return@launch
                        flow.value = State.Ready
                        if (model == BEAT_SMALL) _beatSmallState.value = State.Ready
                        refreshAggregateStateLocked()
                    }
                    return@launch
                }
                synchronized(lock) {
                    if (modelGenerations.getValue(model.fileName) != gen) return@launch
                    flow.value = State.Downloading(0f)
                    if (model == BEAT_SMALL) _beatSmallState.value = State.Downloading(0f)
                    refreshAggregateStateLocked()
                }
                val ok = runCatching {
                    mutex.withLock {
                        downloadSingleModel(model, gen)
                    }
                }.onFailure { t ->
                    if (t is CancellationException) throw t
                    if (currentGeneration(model) == gen) {
                        lastError = "${t.javaClass.simpleName}: ${t.message}"
                        Log.w(TAG, "Downloading ${model.fileName} failed: $lastError")
                    }
                }.getOrDefault(false)

                val stillValid = synchronized(lock) {
                    if (modelGenerations.getValue(model.fileName) != gen) {
                        false
                    } else {
                        val finalState = when {
                            ok -> State.Ready
                            !coroutineContext.isActive -> if (isPresent(model)) State.Ready else State.Missing
                            else -> State.Failed
                        }
                        flow.value = finalState
                        if (model == BEAT_SMALL) {
                            _beatSmallState.value = finalState
                        }
                        refreshAggregateStateLocked()
                        true
                    }
                }
                if (stillValid && ok) {
                    releaseTracker(model)
                    if (isReady) {
                        lastError = null
                        AutomixManager.onAiModelsReady()
                    } else if (model == BEAT || model == BEAT_SMALL || model == VOCALS) {
                        AutomixManager.onAiModelsReady()
                    } else {
                        AutomixManager.clearPlan()
                    }
                }
            }
            downloadJobs[model.fileName] = job
            return job
        }
    }

    private suspend fun downloadSingleModel(model: ModelSpec, gen: Long): Boolean {
        val dir = filesDir ?: return false
        val target = File(dir, model.fileName)
        if (isPresent(model)) return true
        val part = File(dir, "${model.fileName}.part")
        part.delete()
        val flow = modelStates.getValue(model.fileName)
        val request = Request.Builder().url(model.url).build()
        val call = httpClient.newCall(request)
        activeCalls[model.fileName] = call
        var promoted = false
        try {
            if (!coroutineContext.isActive || currentGeneration(model) != gen) {
                throw CancellationException("Download of ${model.fileName} cancelled")
            }
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw RuntimeException("HTTP ${response.code} fetching ${model.fileName}")
                }
                val body = response.body
                    ?: throw RuntimeException("Empty response body for ${model.fileName}")
                val total = body.contentLength().takeIf { it > 0L } ?: model.bytes
                val sha = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                var lastReported = 0L
                FileOutputStream(part).use { output ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (!coroutineContext.isActive || currentGeneration(model) != gen) {
                                throw CancellationException("Download of ${model.fileName} cancelled")
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            sha.update(buf, 0, n)
                            copied += n
                            if (copied - lastReported >= 256 * 1024L) {
                                lastReported = copied
                                val frac = (copied.toDouble() / total.toDouble())
                                    .toFloat()
                                    .coerceIn(0f, 0.99f)
                                synchronized(lock) {
                                    if (modelGenerations.getValue(model.fileName) == gen) {
                                        flow.value = State.Downloading(frac)
                                        if (model == BEAT_SMALL) _beatSmallState.value = State.Downloading(frac)
                                        refreshAggregateStateLocked()
                                    }
                                }
                            }
                        }
                    }
                    output.flush()
                }
                val actualSha = digestHex(sha)
                val hashOk = model.sha256.isBlank() || actualSha.equals(model.sha256, ignoreCase = true)
                if (copied == model.bytes && hashOk) {
                    synchronized(lock) {
                        if (!coroutineContext.isActive || modelGenerations.getValue(model.fileName) != gen) {
                            throw CancellationException("Download of ${model.fileName} invalidated")
                        }
                        if (target.exists()) target.delete()
                        if (!part.renameTo(target)) {
                            throw RuntimeException("Could not move ${model.fileName} into place")
                        }
                        writeShaMarker(model, actualSha)
                        promoted = true
                        if (model == BEAT || model == BEAT_SMALL) {
                            OnnxBeatTracker.resetModelFailure(model.fileName)
                        }
                        flow.value = State.Downloading(1f)
                        if (model == BEAT_SMALL) _beatSmallState.value = State.Downloading(1f)
                        refreshAggregateStateLocked()
                    }
                    return true
                } else {
                    Log.w(TAG, "Model ${model.fileName} failed SHA-256/size check (len=$copied, sha=$actualSha)")
                    return false
                }
            }
        } finally {
            activeCalls.remove(model.fileName, call)
            if (!promoted) {
                part.delete()
            }
        }
    }

    private fun refreshAggregateState() {
        synchronized(lock) {
            refreshAggregateStateLocked()
        }
    }

    private fun refreshAggregateStateLocked() {
        val activeProgress = CATALOG.mapNotNull { model ->
            (modelStates.getValue(model.fileName).value as? State.Downloading)?.progress
        }
        if (activeProgress.isNotEmpty()) {
            val avg = activeProgress.average().toFloat()
            _state.value = State.Downloading(avg.coerceIn(0f, 0.99f))
            return
        }
        if (isReady) {
            _state.value = State.Ready
            return
        }
        val hasFailure = CATALOG.any { modelStates.getValue(it.fileName).value == State.Failed }
        _state.value = if (hasFailure) State.Failed else State.Missing
    }

    fun runSelfTest() {
        if (selfTestJob?.isActive == true) return
        selfTestJob = scope.launch {
            _selfTestStatus.value = "Testing C++ & ONNX…"
            val sb = StringBuilder()
            fun totalMemMb(): Double {
                val rt = Runtime.getRuntime()
                val jvm = (rt.totalMemory() - rt.freeMemory()).toDouble()
                val nativeHeap = Debug.getNativeHeapAllocatedSize().toDouble()
                return (jvm + nativeHeap) / (1024.0 * 1024.0)
            }
            val activeBeat = activeBeatModel()
            val beatTag = if (activeBeat == BEAT_SMALL) "small0" else "final0"
            sb.append("native=").append(if (AutomixNative.available) "OK" else "FAIL")
            sb.append(" · beat=").append(if (isPresent(activeBeat)) "OK($beatTag)" else "MISS")
            sb.append(" voc=").append(if (isPresent(VOCALS)) "OK" else "MISS")
            sb.append(" key=").append(if (isPresent(KEY)) "OK" else "MISS")
            sb.append(" style=").append(if (isPresent(STYLE)) "OK" else "MISS")
            sb.append(" stems=").append(if (isPresent(STEMS)) "OK" else "MISS")
            sb.append(" sec=").append(if (isPresent(SECTIONS)) "OK" else "MISS")
            if (!isPresent(activeBeat)) {
                _selfTestStatus.value = sb.toString()
                return@launch
            }
            val sr = 44100
            val pcm = FloatArray(sr * 8)
            val beatSec = 60.0 / 128.0
            for (i in pcm.indices) {
                val t = i.toDouble() / sr
                val ph = t % beatSec
                val beatIdx = (t / beatSec).toInt()
                val accent = if (beatIdx % 4 == 0) 1.0 else 0.65
                val kick = accent * exp(-ph * 28.0) * sin(2.0 * PI * (55.0 + 90.0 * exp(-ph * 40.0)) * ph)
                val chord = 0.14 * sin(2.0 * PI * 110.0 * t) +
                    0.10 * sin(2.0 * PI * 164.81 * t) +
                    0.12 * sin(2.0 * PI * 220.0 * t) +
                    0.10 * sin(2.0 * PI * 261.63 * t) +
                    0.10 * sin(2.0 * PI * 329.63 * t) +
                    0.08 * sin(2.0 * PI * 440.0 * t)
                pcm[i] = (kick * 0.60 + chord).toFloat()
            }
            val m0 = totalMemMb()
            val t0 = SystemClock.elapsedRealtime()
            val grid = OnnxBeatTracker.analyzeWindow(pcm, sr, 0L)
            val beatMs = SystemClock.elapsedRealtime() - t0
            val beatMem = (totalMemMb() - m0).coerceAtLeast(0.0)
            val actualBeatTag = if (activeBeatModel() == BEAT_SMALL) "small0" else "final0"
            sb.append("\nBeat [$actualBeatTag]: ")
            if (grid != null) {
                sb.append("OK ${beatMs}ms (+${"%.1f".format(beatMem)}MB · ${"%.1f".format(grid.bpm)} bpm, conf ${"%.2f".format(grid.confidence)})")
            } else {
                sb.append("FAIL (${OnnxBeatTracker.lastDiagnostic})")
            }
            if (isPresent(VOCALS)) {
                val m1 = totalMemMb()
                val t1 = SystemClock.elapsedRealtime()
                val voc = OnnxVocalTracker.analyzeWindow(pcm, sr, 0L, alignToEnd = false)
                val vocMs = SystemClock.elapsedRealtime() - t1
                val vocMem = (totalMemMb() - m1).coerceAtLeast(0.0)
                sb.append("\nVocal: ")
                if (voc != null) {
                    sb.append("OK ${vocMs}ms (+${"%.1f".format(vocMem)}MB · ${voc.values.size} pts)")
                } else {
                    sb.append("FAIL (${OnnxVocalTracker.lastDiagnostic})")
                }
            }
            if (isPresent(KEY)) {
                val m2 = totalMemMb()
                val t2 = SystemClock.elapsedRealtime()
                val key = OnnxKeyTracker.estimateKey(pcm, sr)
                val keyMs = SystemClock.elapsedRealtime() - t2
                val keyMem = (totalMemMb() - m2).coerceAtLeast(0.0)
                sb.append("\nKeysh: ")
                if (key != null) {
                    val label = AutomixManager.camelotCode(key.first, key.second) ?: "${key.first}"
                    sb.append("OK ${keyMs}ms (+${"%.1f".format(keyMem)}MB · $label)")
                } else {
                    sb.append("UNPITCHED (${OnnxKeyTracker.lastDiagnostic})")
                }
            }
            if (isPresent(STYLE)) {
                val m3 = totalMemMb()
                val t3 = SystemClock.elapsedRealtime()
                val emb = OnnxStyleTracker.extractEmbedding(pcm, sr)
                val styleMs = SystemClock.elapsedRealtime() - t3
                val styleMem = (totalMemMb() - m3).coerceAtLeast(0.0)
                sb.append("\nStyle: ")
                if (emb != null) {
                    sb.append("OK ${styleMs}ms (+${"%.1f".format(styleMem)}MB · ${emb.size}d)")
                } else {
                    sb.append("FAIL (${OnnxStyleTracker.lastDiagnostic})")
                }
            }
            if (isPresent(STEMS)) {
                val m4 = totalMemMb()
                val t4 = SystemClock.elapsedRealtime()
                val env = OnnxStemSeparator.extractTransitionEnvelopes(pcm, sr, 0L, alignToEnd = false)
                val stemMs = SystemClock.elapsedRealtime() - t4
                val stemMem = (totalMemMb() - m4).coerceAtLeast(0.0)
                sb.append("\nStems: ")
                if (env != null) {
                    sb.append("OK ${stemMs}ms (+${"%.1f".format(stemMem)}MB · 4-stem)")
                } else {
                    sb.append("FAIL (${OnnxStemSeparator.lastDiagnostic})")
                }
            }
            if (isPresent(SECTIONS)) {
                val m5 = totalMemMb()
                val t5 = SystemClock.elapsedRealtime()
                val secs = OnnxSectionTracker.analyzeWindows(
                    windows = listOf(OnnxSectionTracker.AudioWindow(pcm, sr, 0L)),
                    firstBeatOffsetMs = 0L,
                    periodMs = beatSec * 1000.0,
                    totalDurationMs = 8_000L,
                )
                val secMs = SystemClock.elapsedRealtime() - t5
                val secMem = (totalMemMb() - m5).coerceAtLeast(0.0)
                sb.append("\nSections: ")
                if (secs.isNotEmpty()) {
                    sb.append("OK ${secMs}ms (+${"%.1f".format(secMem)}MB · ${secs.size} sec)")
                } else {
                    sb.append("FAIL (${OnnxSectionTracker.lastDiagnostic})")
                }
            }
            _selfTestStatus.value = sb.toString()
        }
    }

    private fun hasAnyBundledAsset(app: Context): Boolean = runCatching {
        val names = app.assets.list("automix").orEmpty()
        CATALOG.any { it.fileName in names }
    }.getOrDefault(false)

    private fun hasBundledAsset(app: Context, fileName: String): Boolean =
        runCatching {
            app.assets.list("automix")?.contains(fileName) == true
        }.getOrDefault(false)

    private fun fileFor(model: ModelSpec): File? = filesDir?.let { File(it, model.fileName) }

    private fun shaMarkerFor(model: ModelSpec): File? = filesDir?.let { File(it, "${model.fileName}.sha256") }

    private fun hasValidShaMarker(model: ModelSpec): Boolean {
        if (model.sha256.isBlank()) return true
        val marker = shaMarkerFor(model) ?: return false
        if (!marker.exists()) return false
        val stored = runCatching { marker.readText().trim() }.getOrNull() ?: return false
        return stored.equals(model.sha256, ignoreCase = true)
    }

    private fun writeShaMarker(model: ModelSpec, shaHex: String) {
        runCatching { shaMarkerFor(model)?.writeText(shaHex.lowercase()) }
    }

    private fun computeFileSha256(file: File): String? = runCatching {
        val sha = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                sha.update(buf, 0, n)
            }
        }
        digestHex(sha)
    }.getOrNull()

    private fun verifyCachedFileLocked(model: ModelSpec) {
        val f = fileFor(model) ?: return
        if (!f.exists()) {
            shaMarkerFor(model)?.delete()
            return
        }
        if (f.length() != model.bytes) {
            Log.i(TAG, "Purging stale ${model.fileName} (size ${f.length()} != ${model.bytes})")
            f.delete()
            shaMarkerFor(model)?.delete()
            return
        }
        if (model.sha256.isBlank() || hasValidShaMarker(model)) return
        val actual = computeFileSha256(f)
        if (actual != null && actual.equals(model.sha256, ignoreCase = true)) {
            writeShaMarker(model, actual)
        } else {
            Log.i(TAG, "Purging outdated ${model.fileName} (sha256 mismatch: $actual)")
            f.delete()
            shaMarkerFor(model)?.delete()
        }
    }

    private fun isPresent(model: ModelSpec): Boolean {
        val f = fileFor(model) ?: return false
        if (!f.exists() || f.length() != model.bytes) return false
        return hasValidShaMarker(model)
    }

    private fun releaseTracker(model: ModelSpec) {
        when (model) {
            BEAT, BEAT_SMALL -> OnnxBeatTracker.release()
            VOCALS -> OnnxVocalTracker.release()
            KEY -> OnnxKeyTracker.release()
            STYLE -> OnnxStyleTracker.release()
            STEMS -> OnnxStemSeparator.release()
            SECTIONS -> OnnxSectionTracker.release()
        }
    }

    private fun digestHex(digest: MessageDigest): String =
        digest.digest().joinToString("") { "%02x".format(it) }

    private fun stageBundledModelsAsync(app: Context) {
        synchronized(lock) {
            if (stageJob?.isActive == true) return
            stageJob = scope.launch {
                val toStage = CATALOG.filter { hasBundledAsset(app, it.fileName) && !isPresent(it) }
                if (toStage.isEmpty()) return@launch
                val staged = ArrayList<ModelSpec>(toStage.size)
                val ready = runCatching {
                    synchronized(stageIoLock) {
                        for (model in toStage) {
                            val flow = modelStates.getValue(model.fileName)
                            flow.value = State.Downloading(0.5f)
                            stageSingleModel(app, model)
                            if (isPresent(model)) {
                                flow.value = State.Downloading(1f)
                                staged.add(model)
                            }
                        }
                    }
                    for (model in staged) {
                        releaseTracker(model)
                    }
                    isReady
                }.onFailure { t ->
                    lastError = "${t.javaClass.simpleName}: ${t.message}"
                    Log.w(TAG, "Staging bundled Automix models failed: $lastError")
                }.getOrDefault(false)
                synchronized(lock) {
                    for (model in CATALOG) {
                        modelStates.getValue(model.fileName).value =
                            if (isPresent(model)) State.Ready else State.Missing
                    }
                    _beatSmallState.value = if (isPresent(BEAT_SMALL)) State.Ready else State.Missing
                    refreshAggregateStateLocked()
                }
                if (ready) {
                    lastError = null
                    AutomixManager.onAiModelsReady()
                }
            }
        }
    }

    private fun stageSingleModel(
        app: Context,
        model: ModelSpec,
    ) {
        val dir = filesDir ?: return
        val target = File(dir, model.fileName)
        if (isPresent(model)) return
        val tmp = File(dir, "${model.fileName}.tmp")
        var promoted = false
        try {
            app.assets.open("automix/${model.fileName}").use { input ->
                val buf = ByteArray(64 * 1024)
                val sha = MessageDigest.getInstance("SHA-256")
                tmp.outputStream().use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        sha.update(buf, 0, n)
                    }
                }
                val actualSha = digestHex(sha)
                val hashOk = model.sha256.isBlank() || actualSha.equals(model.sha256, ignoreCase = true)
                if (tmp.length() == model.bytes && hashOk) {
                    if (target.exists()) target.delete()
                    promoted = tmp.renameTo(target)
                    if (promoted) {
                        writeShaMarker(model, actualSha)
                        if (model == BEAT || model == BEAT_SMALL) {
                            OnnxBeatTracker.resetModelFailure(model.fileName)
                        }
                    }
                } else {
                    Log.w(TAG, "Model ${model.fileName} failed SHA-256/size check (len=${tmp.length()}, sha=$actualSha)")
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Staging ${model.fileName} failed: ${t.message}")
        } finally {
            if (!promoted) tmp.delete()
        }
    }
}
