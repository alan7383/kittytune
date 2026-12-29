package com.alananasss.kittytune.ui.player

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.PlaylistAddNotice
import com.alananasss.kittytune.data.TrackRemovalNotice
import com.alananasss.kittytune.ui.player.pixel.DismissUndoBar

/** How long the notice stays; the view model keeps the time, so it ends even where no bar is on screen. */
const val PLAYLIST_ADD_NOTICE_MS = 6_000L

/**
 * Says which playlist a track went to, and offers another one; or that it was taken out of one, and offers to undo it.
 *
 * In a window of its own: a track is often added from a sheet that stays open, such as the queue, and anything drawn
 * in the app's window would be under it. That window only takes the touches on the bar, and never the focus.
 *
 * @param bottomBarsHeight what it has to stay above, in pixels from the bottom of the screen.
 */
@Composable
fun PlaylistAddBar(viewModel: PlayerViewModel, bottomBarsHeight: Int) {
    val notice: Any? = viewModel.trackRemovalNotice ?: viewModel.playlistAddNotice
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = notice != null
    // Keeps its text while it slides out.
    var last by remember { mutableStateOf(notice) }
    if (notice != null) last = notice
    if (!transition.currentState && !transition.targetState) return

    val density = LocalDensity.current
    val systemBar = WindowInsets.navigationBars.getBottom(density)
    val bottom = with(density) { (bottomBarsHeight - systemBar).coerceAtLeast(0).toDp() }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                addFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                )
                setGravity(Gravity.BOTTOM)
                setWindowAnimations(0)
                attributes = attributes.apply { y = with(density) { bottom.roundToPx() } }
            }
        }
        AnimatedVisibility(
            visibleState = transition,
            // Room for the bar's shadow, which the window would cut.
            modifier = Modifier.widthIn(max = 560.dp).padding(vertical = 12.dp),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            (last as? TrackRemovalNotice)?.let { shown ->
                key(shown.number) {
                    DismissUndoBar(
                        text = stringResource(
                            R.string.playlist_remove_done,
                            PlaylistAddNotice.shorten(shown.track.title ?: stringResource(R.string.untitled_track), 32),
                        ),
                        onUndo = { viewModel.undoTrackRemoval() },
                        onClose = { viewModel.hideTrackRemovalNotice(shown) },
                        durationMillis = PLAYLIST_ADD_NOTICE_MS,
                        maxLines = 2,
                    )
                }
            }
            (last as? PlaylistAddNotice)?.let { shown ->
                // A new add restarts the countdown, even for the same track.
                key(shown.number) {
                    DismissUndoBar(
                        text = stringResource(
                            if (shown.alreadyThere) R.string.playlist_add_already_there else R.string.playlist_add_done,
                            PlaylistAddNotice.shorten(shown.track.title ?: stringResource(R.string.untitled_track), 24),
                            PlaylistAddNotice.shorten(shown.playlistTitle, 20),
                        ),
                        undoLabel = stringResource(R.string.playlist_add_change),
                        onUndo = { viewModel.changePlaylistOfNotice() },
                        onClose = { viewModel.hidePlaylistAddNotice(shown) },
                        durationMillis = PLAYLIST_ADD_NOTICE_MS,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}
