package com.alananasss.kittytune.wear.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alananasss.kittytune.wear.KittyTuneWearApp
import com.alananasss.kittytune.wear.data.PhoneWearableController
import com.alananasss.kittytune.wear.data.RoutingPlaybackController
import com.alananasss.kittytune.wear.data.TargetMemory
import com.alananasss.kittytune.wear.playback.WatchPlaybackController
import kotlinx.coroutines.launch

/**
 * Entry Activity for the KittyTune Wear OS companion app.
 * Configured as a standalone launcher activity.
 *
 * Hosts [KittyTuneWearNavigation]: the player, the library and its playlists.
 */
class MainActivity : ComponentActivity() {

    private lateinit var controller: PhoneWearableController
    private lateinit var watch: WatchPlaybackController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = PhoneWearableController(applicationContext, lifecycleScope)
        val app = KittyTuneWearApp.of(this)
        watch = WatchPlaybackController(applicationContext, app.phone)
        val memory = object : TargetMemory {
            private val prefs = getSharedPreferences("target", MODE_PRIVATE)
            override var isWatch: Boolean
                get() = prefs.getBoolean("watch", false)
                set(value) = prefs.edit { putBoolean("watch", value) }
        }
        // The phone also speaks for the computers it drives.
        val routing = RoutingPlaybackController(controller, controller, lifecycleScope, watch, app.phone::queue, memory)
        val viewModelFactory = PlaybackViewModel.provideFactory(routing)
        if (memory.isWatch) lifecycleScope.launch { watch.requestSync() }

        setContent {
            val playbackViewModel: PlaybackViewModel = viewModel(factory = viewModelFactory)
            KittyTuneWearNavigation(playbackViewModel)
        }
    }

    override fun onStart() {
        super.onStart()
        controller.setForeground(true)
    }

    override fun onStop() {
        controller.setForeground(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // The Data Layer only pushes on change, so ask for a fresh frame whenever the screen comes
        // back: after a phone call, after ambient, or after the phone edited the queue on its own.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleScope.launch { controller.requestSync() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controller.cleanup()
        watch.release()
    }
}
