package com.alananasss.kittytune.wear.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.AppScaffold
import com.alananasss.kittytune.wear.data.PhoneWearableController
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneSeed
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneWearTheme
import com.alananasss.kittytune.wear.presentation.theme.rememberCoverArt
import kotlinx.coroutines.launch

/**
 * Entry Activity for the KittyTune Wear OS companion app.
 * Configured as a standalone launcher activity.
 *
 * Hosts the Wear Material 3 [AppScaffold] containing [PlaybackScreen].
 */
class MainActivity : ComponentActivity() {

    private lateinit var controller: PhoneWearableController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = PhoneWearableController(applicationContext, lifecycleScope)
        val viewModelFactory = PlaybackViewModel.provideFactory(controller)

        setContent {
            val playbackViewModel: PlaybackViewModel = viewModel(factory = viewModelFactory)
            val state by playbackViewModel.uiState.collectAsState()
            val cover = rememberCoverArt(state.artworkUrl)
            KittyTuneWearTheme(seed = cover?.seed ?: KittyTuneSeed) {
                AppScaffold {
                    PlaybackScreen(viewModel = playbackViewModel, cover = cover?.image)
                }
            }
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
    }
}
