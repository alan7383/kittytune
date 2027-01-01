package com.alananasss.kittytune.wear.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.alananasss.kittytune.wear.KittyTuneWearApp
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.library.LibraryViewModel
import com.alananasss.kittytune.wear.library.PlaylistViewModel
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneSeed
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneWearTheme
import com.alananasss.kittytune.wear.presentation.theme.rememberCoverArt

private const val PLAYER = "player"
private const val LIBRARY = "library"
private const val PLAYLIST = "playlist"

/** The player, the library one step behind it, and a playlist one step further. A swipe comes back. */
@Composable
fun KittyTuneWearNavigation(playback: PlaybackViewModel) {
    val state by playback.uiState.collectAsState()
    val cover = rememberCoverArt(state.artworkUrl)
    val navigation = rememberSwipeDismissableNavController()
    val repository = KittyTuneWearApp.of(LocalContext.current).library
    KittyTuneWearTheme(seed = cover?.seed ?: KittyTuneSeed) {
        AppScaffold {
            SwipeDismissableNavHost(navigation, startDestination = PLAYER) {
                composable(PLAYER) {
                    PlaybackScreen(playback, cover = cover?.image, onOpenLibrary = { navigation.navigate(LIBRARY) })
                }
                composable(LIBRARY) {
                    val library: LibraryViewModel = viewModel(factory = viewModelFactory { initializer { LibraryViewModel(repository) } })
                    val shown by library.uiState.collectAsState()
                    LibraryScreen(shown, onOpen = { navigation.navigate("$PLAYLIST/${it.id}") }, onRetry = library::refresh)
                }
                composable("$PLAYLIST/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val id = requireNotNull(entry.arguments).getLong("id")
                    val songs: PlaylistViewModel = viewModel(factory = viewModelFactory {
                        initializer { PlaylistViewModel(repository.playlist(id) ?: WearPlaylist(id), repository) }
                    })
                    val shown by songs.uiState.collectAsState()
                    val art = rememberCoverArt(shown.playlist.artworkUrl)
                    // The page takes its colours from its own cover, as on the phone.
                    KittyTuneWearTheme(seed = art?.seed ?: cover?.seed ?: KittyTuneSeed) {
                        PlaylistScreen(
                            shown, state,
                            onPlay = { index, track, shuffle ->
                                playback.onPlayPlaylist(id, index, track, shuffle)
                                navigation.popBackStack(PLAYER, inclusive = false)
                            },
                            onSelectTarget = playback::onSelectTarget,
                            onLoadMore = songs::loadMore,
                        )
                    }
                }
            }
        }
    }
}
