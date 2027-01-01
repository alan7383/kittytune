package com.alananasss.kittytune.wear.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.touchTargetAwareSize
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.presentation.components.CookieShape
import com.alananasss.kittytune.wear.presentation.components.ScrubRing
import com.alananasss.kittytune.wear.presentation.volume.rotaryDetents

/** Where things sit on the scrubbing screen, as shares of its width measured from the centre. */
object SeekScreenDefaults {
    const val JUMP_MS = 10_000L
    const val TITLE_Y = -0.255f
    const val TITLE_WIDTH = 0.46f
    const val TIME_Y = -0.055f
    const val JUMP_X = 0.24f
    const val JUMP_Y = 0.125f
    const val JUMP_SIZE = 0.185f
    const val PLAY_Y = 0.375f
    const val PLAY_SIZE = 0.215f
}

/** One step of the crown: about a hundred of them cross any song, be it a jingle or a two-hour mix. */
internal fun crownStepMs(durationMs: Long): Long = (durationMs / 90).coerceIn(2_000L, 30_000L)

/** The song as a dial: a finger turns it, the crown clicks through it, and two buttons go back or on a little. */
@Composable
fun SeekScreen(uiState: WearPlaybackUiState, actions: PlaybackActions, cover: ImageBitmap? = null) {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val now = rememberNow(uiState)
    val position = uiState.currentPositionMs(now)
    val canSeek = uiState.isConnected && uiState.durationMs > 0L
    var scrubbing by remember { mutableStateOf(false) }


    // No clock here: the dial takes the whole edge.
    ScreenScaffold(timeText = {}) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).rotaryDetents { steps ->
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                if (canSeek) actions.onSeekBy(steps * crownStepMs(uiState.durationMs))
            },
            contentAlignment = Alignment.Center,
        ) {
            CoverBackdrop(cover)
            val spoken = stringResource(
                R.string.status_position, formatDuration(position / 1000), formatDuration(uiState.durationMs / 1000)
            )
            ScrubRing(
                progress = { uiState.progressFraction(now) },
                onScrub = { fraction ->
                    val target = (fraction * uiState.durationMs).toLong()
                    if (target / 5_000 != position / 5_000) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    actions.onSeek(target)
                },
                onScrubbing = { scrubbing = it },
                enabled = canSeek,
                modifier = Modifier.fillMaxSize().semantics {
                    contentDescription = spoken
                    progressBarRangeInfo = ProgressBarRangeInfo(uiState.progressFraction(now), 0f..1f)
                    setProgress { actions.onSeek((it * uiState.durationMs).toLong()); true }
                },
            )
            WithRoomForText {
                val error = uiState.error
                Text(
                    if (error != null) stringResource(error.message())
                    else uiState.title.ifBlank { stringResource(R.string.track_unknown_title) },
                    Modifier
                        .offset(y = screen * SeekScreenDefaults.TITLE_Y)
                        .width(screen * SeekScreenDefaults.TITLE_WIDTH)
                        .fadingSides()
                        .basicMarquee(iterations = 3),
                    color = if (error != null) colors.error else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                // The time grows under the finger, as the thumb covers part of the dial.
                val scale by animateFloatAsState(
                    if (scrubbing) 1.14f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "time"
                )
                Column(
                    Modifier.offset(y = screen * SeekScreenDefaults.TIME_Y)
                        .graphicsLayer { scaleX = scale; scaleY = scale },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val long = uiState.durationMs >= 3_600_000L
                    Text(
                        formatDuration(position / 1000),
                        color = if (scrubbing) colors.tertiary else colors.primary,
                        style = MaterialTheme.typography.numeralMedium.copy(
                            fontSize = if (long) 27.sp else 36.sp, lineHeight = if (long) 30.sp else 38.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(
                        formatDuration(uiState.durationMs / 1000),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
            for (forward in listOf(false, true)) {
                val size = screen * SeekScreenDefaults.JUMP_SIZE
                FilledTonalIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        actions.onSeekBy(if (forward) SeekScreenDefaults.JUMP_MS else -SeekScreenDefaults.JUMP_MS)
                    },
                    enabled = canSeek,
                    shapes = IconButtonDefaults.animatedShapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer
                    ),
                    modifier = Modifier.offset(
                        screen * if (forward) SeekScreenDefaults.JUMP_X else -SeekScreenDefaults.JUMP_X,
                        screen * SeekScreenDefaults.JUMP_Y,
                    ).touchTargetAwareSize(size),
                ) {
                    Icon(
                        if (forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                        stringResource(if (forward) R.string.action_forward_10 else R.string.action_back_10),
                        Modifier.size(size * 0.56f),
                    )
                }
            }
            val playSize = screen * SeekScreenDefaults.PLAY_SIZE
            val indent by animateFloatAsState(
                if (uiState.isPlaying) 0.08f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "cookie"
            )
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    actions.onPlayPause()
                },
                shapes = IconButtonDefaults.shapes(CookieShape(indent.coerceAtLeast(0f))),
                modifier = Modifier.offset(y = screen * SeekScreenDefaults.PLAY_Y).touchTargetAwareSize(playSize),
            ) {
                Icon(
                    if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (uiState.isPlaying) R.string.action_pause else R.string.action_play),
                    Modifier.size(playSize * 0.52f),
                )
            }
        }
    }
}
