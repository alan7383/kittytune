package com.alananasss.kittytune.utils

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.content.FileProvider
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.media3.common.Player
import com.alananasss.kittytune.BuildConfig
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.providers.AudioProviderOrderItem
import com.alananasss.kittytune.data.DataSaver
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogManager {

    private const val CRASH_FILE_NAME = "last_crash.log"
    private const val MAX_LOGCAT_LINES = 6000
    private const val MAX_RECORDED_ERRORS = 50
    private const val STRESS_LOG_FILE_NAME = "automix_stress_log.txt"
    private const val MAX_STRESS_LOG_BYTES = 10L * 1024L * 1024L
    private const val MAX_AUTOMIX_DIAG_ENTRIES = 2500
    private var isInitialized = false

    private val recordedErrors = ArrayDeque<String>()

    private val NOISY_LINE = Regex(
        "^\\S+ \\S+ (?:[VDI]/(?:CCodec|MediaCodec|PipelineWatcher|ReflectedParamUpdater|AidlBufferPool|SkJpegCodec|HWUI|" +
            "MIUIInput|VRI\\[|AudioTrackImpl|xlog_client)|[VDIW]/RenderInspector)"
    )
    @Volatile private var appContext: Context? = null
    private val automixDiagBuffer = ArrayDeque<String>(MAX_AUTOMIX_DIAG_ENTRIES)
    private val automixDiagLock = Any()
    private val stressFileLock = Any()

    private val NOISY_LOGCAT_MARKERS = arrayOf(
        "HwForceDarkManager",
        "HiTouch_PressGestureDetector",
        "FullScreenUtils",
        "WearableStatePublisher",
        "BufferPoolAccessor2.0",
        "HwViewRootImpl",
    )

    fun recordAutomixDiag(level: Char, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$ts $level/AutomixDiag: ${sanitizeLogLine(message)}"
        synchronized(automixDiagLock) {
            if (automixDiagBuffer.size >= MAX_AUTOMIX_DIAG_ENTRIES) {
                automixDiagBuffer.removeFirst()
            }
            automixDiagBuffer.addLast(line)
        }
        appendStressLogLine(line)
    }

    fun appendStressLogLine(line: String) {
        val ctx = appContext ?: return
        synchronized(stressFileLock) {
            runCatching {
                val file = File(ctx.filesDir, STRESS_LOG_FILE_NAME)
                if (file.exists() && file.length() > MAX_STRESS_LOG_BYTES) {
                    val prev = File(ctx.filesDir, "${STRESS_LOG_FILE_NAME}.prev")
                    if (prev.exists()) prev.delete()
                    file.renameTo(prev)
                }
                file.appendText("$line\n", Charsets.UTF_8)
            }
        }
    }

    fun stressLogFile(context: Context): File = File(context.applicationContext.filesDir, STRESS_LOG_FILE_NAME)

    fun stressLogSizeBytes(context: Context): Long = runCatching {
        val f = stressLogFile(context)
        if (f.exists()) f.length() else 0L
    }.getOrDefault(0L)

    fun clearStressLog(context: Context) {
        synchronized(stressFileLock) {
            runCatching {
                stressLogFile(context).delete()
                File(context.applicationContext.filesDir, "${STRESS_LOG_FILE_NAME}.prev").delete()
            }
        }
        synchronized(automixDiagLock) {
            automixDiagBuffer.clear()
        }
    }

    fun shareStressLog(context: Context) {
        try {
            val src = stressLogFile(context)
            val logsDir = File(context.cacheDir, "logs").apply { mkdirs() }
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(logsDir, "automix_stress_$ts.txt")
            if (src.exists() && src.length() > 0L) {
                synchronized(stressFileLock) {
                    src.copyTo(outFile, overwrite = true)
                }
            } else {
                val lines = getAutomixDiagLines()
                outFile.writeText(
                    if (lines.isEmpty()) "No automix events recorded yet.\n"
                    else lines.joinToString("\n") + "\n",
                    Charsets.UTF_8,
                )
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "KittyTune Automix Stress Log")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("KittyTune Automix Stress Log", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Поделиться полным логом Автомикса").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        } catch (e: Throwable) {
            android.util.Log.e("AppLogManager", "Failed to share stress log", e)
        }
    }

    fun getAutomixDiagLines(): List<String> = synchronized(automixDiagLock) {
        automixDiagBuffer.toList()
    }

    private val SENSITIVE_PATTERNS = listOf(
        Regex("(?i)(authorization\\s*:\\s*bearer\\s+)[a-zA-Z0-9_.-]+"),
        Regex("(?i)(client_secret=)[a-zA-Z0-9_.-]+"),
        Regex("(?i)(oauth_token=)[a-zA-Z0-9_.-]+"),
        Regex("(?i)(cookie\\s*:\\s*)[^\\r\\n]+"),
        Regex("(?i)(token=)[a-zA-Z0-9_.-]+"),
        Regex("(?i)(password=)[^&\\s\\r\\n]+"),
        Regex("(?i)(\"[a-z_]*(?:token|secret|password)\"\\s*:\\s*\")(?:[^\"\\\\]|\\\\.)+")
    )

    fun init(context: Context) {
        appContext = context.applicationContext
        if (isInitialized) return
        isInitialized = true

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (thread.name == "FinalizerDaemon") {
                val msg = throwable.message.orEmpty()
                val isReceiverNotRegistered = msg.contains("Receiver not registered") ||
                        throwable.stackTrace.any { it.className.contains("ai.onnxruntime") }
                if (isReceiverNotRegistered) {
                    android.util.Log.w("AppLogManager", "Ignored FinalizerDaemon exception from onnxruntime: $msg")
                    return@setDefaultUncaughtExceptionHandler
                }
            }
            try {
                saveCrash(context, thread, throwable)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun saveCrash(context: Context, thread: Thread, throwable: Throwable) {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        val stringWriter = StringWriter()
        val printWriter = PrintWriter(stringWriter)
        throwable.printStackTrace(printWriter)
        val stackTrace = stringWriter.toString()

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val diagnostics = runCatching { getDiagnosticsSummary(context) }.getOrDefault("")

        val content = buildString {
            appendLine("=== UNCAUGHT EXCEPTION CRASH REPORT ===")
            appendLine("Timestamp: $timestamp")
            @Suppress("DEPRECATION")
            appendLine("Thread: ${thread.name} (id: ${thread.id})")
            appendLine("Exception: ${throwable::class.java.name}")
            appendLine("Message: ${throwable.message ?: "None"}")
            appendLine()
            appendLine("----------------- STACKTRACE -----------------")
            appendLine(stackTrace)
            appendLine("---------------- SYSTEM STATE ----------------")
            appendLine(diagnostics)
            appendLine("==============================================")
        }
        file.writeText(content)
    }

    fun getLastCrash(context: Context): String? {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        return if (file.exists()) {
            runCatching { file.readText() }.getOrNull()
        } else null
    }

    fun clearLastCrash(context: Context) {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        if (file.exists()) {
            file.delete()
        }
    }

    fun getDiagnosticsMap(context: Context): Map<String, List<Pair<String, String>>> {
        val prefs = PlayerPreferences(context)
        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager?.getMemoryInfo(memInfo)

        val runtime = Runtime.getRuntime()
        val maxHeap = runtime.maxMemory()
        val totalHeap = runtime.totalMemory()
        val freeHeap = runtime.freeMemory()
        val usedHeap = totalHeap - freeHeap

        val version = AppUtils.getAppVersion(context)
        val versionCode = try {
            context.packageManager.getPackageInfo(context.packageName, 0).let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
            }
        } catch (e: Exception) { -1L }

        val currentTrack = MusicManager.currentTrack
        var isPlaying = false
        var playbackState = "UNKNOWN"
        var currentPosition = 0L

        fun readPlayerState() {
            try {
                isPlaying = MusicManager.player.isPlaying
                playbackState = when (MusicManager.player.playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN"
                }
                currentPosition = MusicManager.player.currentPosition
            } catch (_: Throwable) {}
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            readPlayerState()
        } else {
            val latch = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                try {
                    readPlayerState()
                } finally {
                    latch.countDown()
                }
            }
            try {
                latch.await(300, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {}
        }

        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = connectivityManager?.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val netType = when {
            caps == null -> "None / Disconnected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }

        val cacheSizeBytes = runCatching {
            context.cacheDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
        }.getOrDefault(0L)

        return mapOf(
            context.getString(R.string.logs_sec_device) to listOf(
                "Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "Device / Brand" to "${Build.DEVICE} / ${Build.BRAND}",
                "Product / Hardware" to "${Build.PRODUCT} / ${Build.HARDWARE}",
                "Android OS" to "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                "Security Patch" to (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "N/A"),
                "Display / Build ID" to Build.DISPLAY,
                "Supported ABIs" to Build.SUPPORTED_ABIS.joinToString(", ")
            ),
            context.getString(R.string.logs_sec_app) to listOf(
                "Version" to "$version ($versionCode)",
                "Package" to context.packageName,
                "Build Type" to "${BuildConfig.BUILD_TYPE} (Debug: ${BuildConfig.DEBUG})",
                "Language" to "${prefs.getAppLanguage()} (System: ${LocaleUtils.getLocale(context)})",
                "Theme Mode" to "${prefs.getThemeMode()} (Dynamic: ${prefs.getDynamicTheme()}, PureBlack: ${prefs.getPureBlack()})"
            ),
            context.getString(R.string.logs_sec_memory) to listOf(
                "Total RAM" to formatBytes(memInfo.totalMem),
                "Available RAM" to formatBytes(memInfo.availMem),
                "Low Memory Alert" to if (memInfo.lowMemory) "YES (Warning)" else "Normal",
                "JVM Heap Used" to "${formatBytes(usedHeap)} / ${formatBytes(totalHeap)} (Max: ${formatBytes(maxHeap)})",
                "Internal Cache" to formatBytes(cacheSizeBytes),
                "Downloaded Tracks" to "${DownloadManager.downloadedIds.value.size}"
            ),
            context.getString(R.string.logs_sec_playback) to listOf(
                "Player State" to "$playbackState (Playing: $isPlaying)",
                "Current Track" to (currentTrack?.let { "${it.title} - ${it.displayArtist} [id: ${it.id}]" } ?: "None"),
                "Track Duration / Pos" to (currentTrack?.let { "${it.durationMs}ms / ${currentPosition}ms" } ?: "N/A"),
                "Crossfade" to if (prefs.getCrossfadeEnabled()) "Enabled (${prefs.getCrossfadeDuration()}s)" else "Disabled"
            ),
            context.getString(R.string.logs_sec_network) to listOf(
                "Connection Type" to netType,
                "Proxy Enabled" to "${prefs.getProxyEnabled()} (${prefs.getProxyHost()}:${prefs.getProxyPort()})",
                "Audio Providers" to buildString {
                    append(prefs.getAudioProviderOrder().joinToString(", ") { it.name })
                    val disabled = prefs.getDisabledAudioProviders()
                    if (disabled.isNotEmpty()) append(" | Disabled: ${disabled.joinToString(", ") { it.name }}")
                    if (prefs.getDisableProvidersOnMetered()) append(" | Data saver on mobile: ON")
                    if (prefs.getDataSaverEnabled()) {
                        append(" | Data saver: ")
                        append(if (DataSaver.isActive(context)) "ACTIVE" else "paused (Wi-Fi)")
                    }
                    append(" | Stream quality: ${prefs.getAudioQuality()}")
                },
                "Tidal Quality" to prefs.getTidalAudioQuality().name,
                "Deezer Quality" to prefs.getDeezerAudioQuality().name
            )
        )
    }

    fun getDiagnosticsSummary(context: Context): String {
        val map = getDiagnosticsMap(context)
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        return buildString {
            appendLine("=== KITTYTUNE DIAGNOSTICS & SYSTEM REPORT ===")
            appendLine("Generated At: $timestamp")
            appendLine()
            for ((section, items) in map) {
                appendLine("[$section]")
                for ((key, value) in items) {
                    appendLine("  $key: $value")
                }
                appendLine()
            }
            appendLine("=============================================")
        }
    }

    fun recordError(tag: String, message: String, error: Throwable? = null) {
        android.util.Log.e(tag, message, error)
        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val entry = "$time E/$tag: $message" + error?.let { "\n" + it.stackTraceToString().trimEnd() }.orEmpty()
        synchronized(recordedErrors) {
            if (recordedErrors.size >= MAX_RECORDED_ERRORS) recordedErrors.removeFirst()
            recordedErrors.addLast(entry)
        }
    }

    internal fun recordedErrorLines(): List<String> {
        val entries = synchronized(recordedErrors) { recordedErrors.toList() }
        if (entries.isEmpty()) return emptyList()
        return listOf("=== RECORDED ERRORS (${entries.size}) ===") +
            entries.flatMap { it.lines() }.map(::sanitizeLogLine) + "=== LOGCAT ==="
    }

    internal fun isNoise(line: String): Boolean = NOISY_LINE.containsMatchIn(line)

    suspend fun getLogcatLines(maxLines: Int = MAX_LOGCAT_LINES): List<String> = withContext(Dispatchers.IO) {
        val pid = Process.myPid()
        val lines = mutableListOf<String>()

        fun isNoisyLine(line: String): Boolean {
            if (isNoise(line)) return true
            for (marker in NOISY_LOGCAT_MARKERS) {
                if (line.contains(marker)) return true
            }
            return false
        }

        fun readProcess(process: java.lang.Process) {
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            var line = reader.readLine()
            while (line != null) {
                if (!isNoisyLine(line)) {
                    lines.add(sanitizeLogLine(line))
                }
                line = reader.readLine()
            }
            reader.close()
            process.destroy()
        }

        try {
            val p1 = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=$pid"))
            readProcess(p1)
        } catch (_: Exception) {}

        if (lines.isEmpty()) {
            try {
                val p2 = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time"))
                val pidString = "($pid)"
                val pidColon = "$pid:"
                val reader = BufferedReader(InputStreamReader(p2.inputStream))
                var line = reader.readLine()
                while (line != null) {
                    val isOurs = line.contains(pidString) || line.contains(pidColon) || line.contains("KittyTune") || line.contains("ExoPlayer")
                    if (isOurs && !isNoisyLine(line)) {
                        lines.add(sanitizeLogLine(line))
                    }
                    line = reader.readLine()
                }
                reader.close()
                p2.destroy()
            } catch (e: Exception) {
                return@withContext listOf("Error reading logcat: ${e.message}")
            }
        }

        recordedErrorLines() + if (lines.isEmpty()) {
            listOf("No logcat entries available for process PID $pid.")
        } else if (lines.size > maxLines) {
            lines.takeLast(maxLines)
        } else {
            lines
        }
    }

    suspend fun getLogcat(maxLines: Int = MAX_LOGCAT_LINES): String {
        return getLogcatLines(maxLines).joinToString("\n")
    }

    suspend fun getFullReport(context: Context): String = withContext(Dispatchers.IO) {
        val diagnostics = getDiagnosticsSummary(context)
        val crash = getLastCrash(context)
        val automixDiag = getAutomixDiagLines()
        val logcat = getLogcat()

        buildString {
            append(diagnostics)
            appendLine()
            if (automixDiag.isNotEmpty()) {
                appendLine("=== AUTOMIX DIAGNOSTICS (${automixDiag.size} events) ===")
                for (entry in automixDiag) appendLine(entry)
                appendLine("=============================================")
                appendLine()
            }
            if (!crash.isNullOrBlank()) {
                appendLine("=== LAST RECORDED CRASH ===")
                appendLine(crash)
                appendLine("============================")
                appendLine()
            }
            appendLine("=== RECENT PROCESS LOGCAT ===")
            appendLine(logcat)
            appendLine("=== END OF LOG REPORT ===")
        }
    }

    fun sanitizeLogLine(line: String): String {
        var sanitized = line
        for (pattern in SENSITIVE_PATTERNS) {
            sanitized = pattern.replace(sanitized) { matchResult ->
                val prefix = matchResult.groupValues.getOrNull(1) ?: ""
                "$prefix[REDACTED]"
            }
        }
        return sanitized
    }

    fun copyToClipboard(context: Context, text: String, label: String = "KittyTune Logs"): Boolean {
        return try {
            val maxClipboardChars = 150_000
            val safeText = if (text.length > maxClipboardChars) {
                text.take(maxClipboardChars) + "\n\n... [TRUNCATED: Log exceeded clipboard limit (${text.length} chars). Please save to a file instead.] ..."
            } else {
                text
            }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText(label, safeText)
            clipboard.setPrimaryClip(clip)
            true
        } catch (t: Throwable) {
            android.util.Log.e("AppLogManager", "Failed to copy to clipboard", t)
            false
        }
    }

    fun saveToUri(context: Context, uri: Uri, content: String): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(content)
                    writer.flush()
                }
            }
            true
        } catch (t: Throwable) {
            android.util.Log.e("AppLogManager", "Failed to save logs to URI: $uri", t)
            false
        }
    }

    fun shareLogs(
        context: Context,
        text: String,
        title: String = "KittyTune Logs",
        filename: String = "kittytune_logs.txt"
    ) {
        try {
            val logsDir = File(context.cacheDir, "logs").apply { mkdirs() }
            val file = File(logsDir, filename)
            file.writeText(text, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                file
            )

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooserIntent = Intent.createChooser(sendIntent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooserIntent)
        } catch (e: Throwable) {
            android.util.Log.e("AppLogManager", "Failed to share logs via FileProvider", e)
            if (text.length < 50_000) {
                shareText(context, text, title)
            }
        }
    }

    fun shareText(context: Context, text: String, title: String = "KittyTune Logs") {
        if (text.length > 50_000) {
            shareLogs(context, text, title)
            return
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val chooserIntent = Intent.createChooser(sendIntent, title).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(chooserIntent)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
        val value = bytes / Math.pow(1024.0, digitGroups.toDouble())
        return String.format(Locale.US, "%.1f %s", value, units[digitGroups])
    }
}
