package com.alananasss.kittytune

import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.UIKit.UIViewController

/** The whole app, as the one view controller the Swift side shows. */
fun kittyTuneViewController(): UIViewController = ComposeUIViewController(configure = { KittyTuneApp.instance.start(); openForTesting() }) { AndroidEnvironment { KittyTuneRoot() } }

/** Development builds, and any in a simulator, open the address given as `-open ADDRESS`, as if another app had, and say what plays; the former write their memory out too. See tools/ios/use.sh and measure.sh. */
@OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlin.native.runtime.NativeRuntimeApi::class)
private fun openForTesting() {
    val development = Platform.isDebugBinary
    if (!development && platform.posix.getenv("SIMULATOR_UDID") == null) return
    CoroutineScope(Dispatchers.Main).launch {
        while (true) {
            delay(if (development) 1_000 else 10_000)
            if (development) kotlin.native.runtime.GC.lastGCInfo?.let { gc ->
                val pause = (gc.firstPauseEndTimeNs - gc.firstPauseRequestTimeNs) + ((gc.secondPauseEndTimeNs ?: 0) - (gc.secondPauseRequestTimeNs ?: 0))
                android.util.Log.d("Memory", "collection ${gc.epoch}: paused ${pause / 1_000_000} ms, kept ${gc.memoryUsageAfter.values.sumOf { it.totalObjectsSizeBytes } / 1_048_576} MB")
            }
            java.io.File("${platform.Foundation.NSHomeDirectory()}/tmp/open-player").let { if (it.exists()) { it.delete(); AppLinks.player.value = true } }
            val ask = java.io.File("${platform.Foundation.NSHomeDirectory()}/tmp/dump-please")
            if (development && ask.exists()) {
                ask.delete()
                val to = platform.posix.open("${platform.Foundation.NSHomeDirectory()}/tmp/memory.dump", platform.posix.O_WRONLY or platform.posix.O_CREAT or platform.posix.O_TRUNC, 420)
                @OptIn(kotlin.native.runtime.NativeRuntimeApi::class)
                android.util.Log.d("Memory", "dumped: ${kotlin.native.runtime.Debugging.dumpMemory(to.toLong())}")
                platform.posix.close(to)
            }
            val player = com.alananasss.kittytune.data.MusicManager.player
            if (player.isPlaying) android.util.Log.d("Playback", "plays ${player.currentPosition} of ${player.duration} ms: ${player.currentMediaItem?.mediaMetadata?.title}")
        }
    }
    val address = platform.Foundation.NSUserDefaults.standardUserDefaults.stringForKey("open") ?: return
    platform.darwin.dispatch_after(platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, 8_000_000_000), platform.darwin.dispatch_get_main_queue()) {
        platform.Foundation.NSURL.URLWithString(address)?.let(AppLinks::open)
    }
}

/** What Android gives every screen: the window's size and a place for toasts. */
@Composable
private fun AndroidEnvironment(content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val configuration = with(density) {
        Configuration(window.width.toDp().value.toInt(), window.height.toDp().value.toInt(), density.fontScale)
    }
    CompositionLocalProvider(LocalConfiguration provides configuration) {
        Box(Modifier.fillMaxSize()) {
            content()
            ToastHost(Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun ToastHost(modifier: Modifier) {
    var toast by remember { mutableStateOf<Toast?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Toast.messages.collect { toast = it; visible = true } }
    LaunchedEffect(toast, visible) {
        if (!visible) return@LaunchedEffect
        delay(if (toast?.duration == Toast.LENGTH_LONG) 3_500 else 2_000)
        visible = false
    }
    AnimatedVisibility(visible, modifier.navigationBarsPadding().padding(24.dp), fadeIn(), fadeOut()) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.inverseSurface) {
            Text(toast?.text.orEmpty(), Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}
