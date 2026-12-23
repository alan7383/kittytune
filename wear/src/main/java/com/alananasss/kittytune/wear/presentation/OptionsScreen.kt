package com.alananasss.kittytune.wear.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.WearConstants

/** Everything that is not needed at every glance: shuffle, repeat, and which device plays. */
@Composable
fun OptionsScreen(uiState: WearPlaybackUiState, actions: PlaybackActions) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.options_title))
                }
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
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.options_device))
                }
            }
            items(uiState.availableTargets, key = { it.id }) { target ->
                RadioButton(
                    selected = target.id == uiState.selectedTarget.id,
                    onSelect = { actions.onSelectTarget(target) },
                    enabled = target.isConnected,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = {
                        Icon(if (target.isPhone) Icons.Rounded.Smartphone else Icons.Rounded.Computer, contentDescription = null)
                    },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                if (target.isConnected) R.string.target_picker_connected else R.string.target_picker_offline
                            )
                        )
                    },
                    label = { Text(target.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

/** The phone always reports itself as "Phone"; only a computer has a name of its own. */
@Composable
private fun TargetDeviceInfo.label(): String = when {
    isPhone -> stringResource(R.string.target_phone)
    else -> name.ifBlank { stringResource(R.string.target_desktop) }
}
