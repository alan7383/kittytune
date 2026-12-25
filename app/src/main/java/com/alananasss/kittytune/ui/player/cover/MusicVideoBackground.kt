package com.alananasss.kittytune.ui.player.cover

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.data.DataSaver
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.cover.MusicVideo
import com.alananasss.kittytune.data.cover.MusicVideoFinder
import com.alananasss.kittytune.data.cover.PieceStore
import com.alananasss.kittytune.data.cover.PiecewiseDataSource
import com.alananasss.kittytune.data.cover.SongClock
import com.alananasss.kittytune.data.cover.excerptOf
import com.alananasss.kittytune.data.cover.followsSong
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.playbackKey
import com.alananasss.kittytune.ui.player.PlayerViewModel

/** The music video behind the player: nothing until a picture of the playing song's video is on screen. */
@Stable
internal class MusicVideoState {
    var video by mutableStateOf<MusicVideo?>(null)
    var isShowing by mutableStateOf(false)
    var blurred by mutableStateOf(false)

    /** Links run out; a video that stops playing is looked up once more before it is given up. */
    var attempt by mutableStateOf(0)
}

/**
 * Looks up the playing song's music video. [covered] is for a player with something drawn over all of it, such as the
 * lyrics screen: a video nobody sees is neither downloaded nor decoded.
 */
@Composable
internal fun rememberMusicVideo(viewModel: PlayerViewModel, covered: Boolean = false): MusicVideoState {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val enabled by remember(prefs) { prefs.getMusicVideoBackgroundFlow() }
        .collectAsState(initial = prefs.getMusicVideoBackgroundEnabled())
    val blurred by remember(prefs) { prefs.getMusicVideoBlurFlow() }
        .collectAsState(initial = prefs.getMusicVideoBlurEnabled())
    val track = viewModel.uiCurrentTrack
    val key = track?.playbackKey()
    val state = remember { MusicVideoState() }

    LaunchedEffect(key) { state.attempt = 0 }
    LaunchedEffect(key, enabled, blurred, covered, state.attempt) {
        state.video = null
        state.isShowing = false
        state.blurred = blurred
        if (track == null || !enabled || covered || state.attempt > 1 || DataSaver.isActive(context)) return@LaunchedEffect
        // A phone that cannot blur gets the sharp picture's scrim, so the small stream would only look bad.
        val maxHeight = if (blurred && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BLURRED_HEIGHT else SHARP_HEIGHT
        state.video = MusicVideoFinder.find(track, maxHeight, fresh = state.attempt > 0)
    }
    return state
}

/**
 * Draws the video over whatever background is under it, with a [scrim] the player's text stays readable on. It follows
 * the song when it is the song's own cut; otherwise it could only drift away from it, so an excerpt loops.
 */
@Composable
internal fun MusicVideoBackground(state: MusicVideoState, viewModel: PlayerViewModel, scrim: Color = Color.Black) {
    val video = state.video ?: return
    val alpha by animateFloatAsState(if (state.isShowing) 1f else 0f, tween(500), label = "musicVideo")
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        key(video) {
            val store = remember { PieceStore.of(video.url) }
            DisposableEffect(store) { onDispose { store.cancel() } }
            val clock = remember { SongClock() }
            val follows = followsSong(video.lengthMs, viewModel.uiDuration)
            val excerpt = excerptOf(video.lengthMs)
            CanvasVideo(
                canvasUrl = video.url,
                isPlaying = viewModel.uiIsPlaying,
                modifier = Modifier.fillMaxSize().then(if (state.blurred) Modifier.blur(40.dp) else Modifier),
                clipStartMs = if (follows) 0L else excerpt.first,
                clipEndMs = if (follows) null else excerpt.last,
                dataSourceFactory = remember(store) { PiecewiseDataSource.Factory(store) },
                follow = if (!follows) null else remember(viewModel, clock) {
                    FollowedSong(
                        positionMs = {
                            clock.position(
                                reportedMs = viewModel.uiCurrentPosition,
                                playing = viewModel.uiIsPlaying,
                                speed = viewModel.uiPlaybackSpeed,
                                free = !viewModel.isRemotePlayback && MusicManager.isTransitionRunning(),
                            )
                        },
                        speed = { viewModel.uiPlaybackSpeed },
                    )
                },
                trimBars = true,
                onFirstFrame = { state.isShowing = true },
                onError = { state.attempt++ },
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to scrim.copy(alpha = 0.50f),
                    0.35f to scrim.copy(alpha = 0.42f),
                    1f to scrim.copy(alpha = 0.72f),
                )
            )
        )
    }
}

private const val SHARP_HEIGHT = 720
private const val BLURRED_HEIGHT = 360
