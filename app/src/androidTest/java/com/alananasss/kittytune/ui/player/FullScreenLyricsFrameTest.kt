package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import com.alananasss.kittytune.ui.player.lyrics.accompanist.KaraokeLyricsView
import com.alananasss.kittytune.ui.player.lyrics.buildSyncedLyrics
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * Frame cost of the full-screen lyrics, on whatever screen the device has: run it on a tablet.
 *
 * Prints one `LyricsFrames` line per scenario to logcat, so two builds can be compared. The numbers depend on
 * the device, so the test itself only checks that frames were drawn.
 */
@RunWith(AndroidJUnit4::class)
class FullScreenLyricsFrameTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun everythingWordTimed() = measure("all-word", background = true, lyrics = true, wordTimed = true, blur = true)
    @Test fun everythingLineSweep() = measure("all-sweep", background = true, lyrics = true, wordTimed = false, blur = true)
    @Test fun backgroundOnly() = measure("background", background = true, lyrics = false)
    @Test fun liveMeshOnly() = measure("live-mesh", background = false, lyrics = false, liveMesh = true)
    @Test fun lyricsBlurred() = measure("lyrics-blur", background = false, lyrics = true, wordTimed = true, blur = true)
    @Test fun lyricsSharp() = measure("lyrics-sharp", background = false, lyrics = true, wordTimed = true, blur = false)

    private fun measure(
        name: String,
        background: Boolean,
        lyrics: Boolean,
        wordTimed: Boolean = true,
        blur: Boolean = true,
        liveMesh: Boolean = false,
    ) {
        val cover = cover()
        val song = buildSyncedLyrics(song(wordTimed), isWordSynced = wordTimed)
        val totals = Collections.synchronizedList(mutableListOf<Long>())
        val gpu = Collections.synchronizedList(mutableListOf<Long>())
        val ui = Collections.synchronizedList(mutableListOf<Long>())
        val thread = HandlerThread("frames").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            totals += m.getMetric(FrameMetrics.TOTAL_DURATION)
            gpu += m.getMetric(FrameMetrics.GPU_DURATION)
            ui += m.getMetric(FrameMetrics.ANIMATION_DURATION) + m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                m.getMetric(FrameMetrics.DRAW_DURATION)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // onActivity waits for an idle main thread, which a running animation never gives: use it once only.
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            activity.runOnUiThread {
                activity.setContent {
                    MaterialTheme {
                        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.TopCenter) {
                            if (background) {
                                FluidArtworkBackground(
                                    artworkUrl = cover.toURI().toString(),
                                    modifier = Modifier.fillMaxSize(),
                                    extraBlur = true,
                                    animate = true,
                                ) {}
                            }
                            if (liveMesh) LiveMeshBackground(cover.toURI().toString(), Modifier.fillMaxSize())
                            if (lyrics) {
                                val position = remember { mutableIntStateOf(START_MS) }
                                LaunchedEffect(Unit) {
                                    val start = withFrameNanos { it }
                                    while (true) withFrameNanos {
                                        position.intValue = START_MS + ((it - start) / 1_000_000L).toInt()
                                    }
                                }
                                Box(Modifier.width(870.dp).fillMaxHeight()) {
                                    KaraokeLyricsView(
                                        listState = rememberLazyListState(),
                                        lyrics = song,
                                        currentPosition = { position.intValue },
                                        onLineClicked = {},
                                        onLinePressed = {},
                                        normalLineTextStyle = MaterialTheme.typography.headlineMedium.copy(
                                            fontSize = 34.sp, fontWeight = FontWeight.Bold,
                                        ),
                                        blendMode = BlendMode.SrcOver,
                                        useBlurEffect = blur,
                                        offset = 200.dp,
                                        lineSweepEnabled = !wordTimed,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SystemClock.sleep(SETTLE_MS)
            activity.runOnUiThread { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
            SystemClock.sleep(MEASURE_MS)
            activity.runOnUiThread { activity.window.removeOnFrameMetricsAvailableListener(listener) }
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { shot ->
                File(context.getExternalFilesDir(null), "lyrics-$name.png").outputStream()
                    .use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            activity.runOnUiThread { activity.setContent {} }
        }
        thread.quitSafely()
        Log.i(
            "LyricsFrames",
            "$name frames=${totals.size} fps=${totals.size * 1000 / MEASURE_MS} total=${spread(totals)} " +
                "gpu=${spread(gpu)} ui=${spread(ui)}",
        )
        assertTrue("no frame drawn for $name", totals.isNotEmpty())
    }

    private fun spread(nanos: List<Long>): String {
        val sorted = nanos.toList().sorted()
        if (sorted.isEmpty()) return "-"
        fun at(q: Double) = "%.1f".format(java.util.Locale.ROOT, sorted[((sorted.size - 1) * q).toInt()] / 1e6)
        return "p50:${at(0.5)}/p90:${at(0.9)}/p99:${at(0.99)}ms"
    }

    private fun song(wordTimed: Boolean): List<LyricLine> = List(60) { line ->
        val start = 1_000L + line * LINE_MS
        val words = "Every single light above the city keeps on calling me back home tonight".split(" ")
            .drop(line % 4)
        val each = LINE_MS / words.size
        LyricLine(
            text = words.joinToString(" "),
            startTime = start,
            endTime = start + LINE_MS,
            words = if (!wordTimed) emptyList() else words.mapIndexed { i, word ->
                LyricWord(if (i == words.lastIndex) word else "$word ", start + i * each, start + (i + 1) * each)
            },
            durationMs = LINE_MS,
        )
    }

    private fun cover(): File = File(context.cacheDir, "lyrics-frame-cover.png").also { file ->
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawPaint(Paint().apply {
            shader = LinearGradient(
                0f, 0f, 512f, 512f,
                intArrayOf(AndroidColor.RED, AndroidColor.YELLOW, AndroidColor.BLUE, AndroidColor.MAGENTA),
                null, Shader.TileMode.CLAMP,
            )
        })
        canvas.drawCircle(150f, 180f, 110f, Paint().apply { color = AndroidColor.CYAN })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val START_MS = 20_000
        const val LINE_MS = 1_500L
        const val SETTLE_MS = 4_000L
        const val MEASURE_MS = 8_000L
    }
}
