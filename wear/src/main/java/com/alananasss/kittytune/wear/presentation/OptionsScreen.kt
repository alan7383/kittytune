package com.alananasss.kittytune.wear.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer

/** Everything that is not needed at every glance: scrubbing, volume, shuffle, repeat, and which device plays. */
@Composable
fun OptionsScreen(
    uiState: WearPlaybackUiState, actions: PlaybackActions, onOpenSeek: () -> Unit = {}, onOpenVolume: () -> Unit = {},
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.options_title))
                }
            }
            if (uiState.hasTrack && uiState.durationMs > 0L) item {
                Button(
                    onClick = onOpenSeek,
                    enabled = uiState.isConnected,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(Icons.Rounded.Timelapse, contentDescription = null) },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                R.string.status_position,
                                formatDuration(uiState.currentPositionMs(rememberNow(uiState)) / 1000),
                                formatDuration(uiState.durationMs / 1000),
                            )
                        )
                    },
                    label = { Text(stringResource(R.string.seek_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Button(
                    onClick = onOpenVolume,
                    enabled = uiState.isConnected,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(volumeIcon(uiState.volume), contentDescription = null) },
                    secondaryLabel = { Text("${VolumeSanitizer.toPercentage(uiState.volume)}%") },
                    label = { Text(stringResource(R.string.volume_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                SwitchButton(
                    checked = uiState.shuffleEnabled,
                    onCheckedChange = { actions.onToggleShuffle() },
                    enabled = uiState.isConnected,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Shuffle, contentDescription = null) },
                    label = { Text(stringResource(R.string.options_shuffle), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                val repeats = uiState.repeatMode != WearConstants.REPEAT_MODE_NONE
                Button(
                    onClick = actions.onCycleRepeat,
                    enabled = uiState.isConnected,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = if (repeats) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                    icon = {
                        val one = uiState.repeatMode == WearConstants.REPEAT_MODE_ONE
                        Icon(if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, contentDescription = null)
                    },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                when (uiState.repeatMode) {
                                    WearConstants.REPEAT_MODE_ALL -> R.string.repeat_all
                                    WearConstants.REPEAT_MODE_ONE -> R.string.repeat_one
                                    else -> R.string.repeat_off
                                }
                            )
                        )
                    },
                    label = { Text(stringResource(R.string.options_repeat), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            devices(uiState, spec, actions.onSelectTarget)
        }
    }
}
