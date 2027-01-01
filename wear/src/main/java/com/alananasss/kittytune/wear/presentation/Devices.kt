package com.alananasss.kittytune.wear.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.common.TargetDeviceInfo

/** The watch and the phone always report themselves in English; only a computer has a name of its own. */
@Composable
internal fun TargetDeviceInfo.label(): String = when {
    isPhone -> stringResource(R.string.target_phone)
    isWatch -> stringResource(R.string.target_watch)
    else -> name.ifBlank { stringResource(R.string.target_desktop) }
}

internal val TargetDeviceInfo.icon: ImageVector
    get() = when {
        isPhone -> Icons.Rounded.Smartphone
        isWatch -> Icons.Rounded.Watch
        else -> Icons.Rounded.Computer
    }

/** Which device plays: the title, then one choice per device. */
internal fun TransformingLazyColumnScope.devices(
    uiState: WearPlaybackUiState, spec: TransformationSpec, onSelect: (TargetDeviceInfo) -> Unit,
) {
    item {
        ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
            Text(stringResource(R.string.options_device))
        }
    }
    items(uiState.availableTargets, key = { it.id }) { target ->
        RadioButton(
            selected = target.id == uiState.selectedTarget.id,
            onSelect = { onSelect(target) },
            enabled = target.isConnected,
            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
            transformation = SurfaceTransformation(spec),
            icon = { Icon(target.icon, contentDescription = null) },
            secondaryLabel = {
                Text(
                    stringResource(
                        when {
                            target.isWatch -> R.string.target_watch_hint
                            target.isConnected -> R.string.target_picker_connected
                            else -> R.string.target_picker_offline
                        }
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            },
            label = { Text(target.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/** The same choice on its own, from a playlist. */
@Composable
internal fun DevicesScreen(uiState: WearPlaybackUiState, onSelect: (TargetDeviceInfo) -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) { devices(uiState, spec, onSelect) }
    }
}
