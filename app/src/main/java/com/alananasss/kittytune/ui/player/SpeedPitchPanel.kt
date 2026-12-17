package com.alananasss.kittytune.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.SettingsSwitch
import com.alananasss.kittytune.ui.common.hapticAction

@Composable
internal fun MultiplierValue(
    label: String,
    value: Float,
    editable: Boolean = true,
    onValue: (Float) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf<String?>(null) }
    Text(
        if (editable) multiplierText(value) else "${value}x",
        modifier = Modifier.clickable(enabled = editable) { input = multiplierText(value).removeSuffix("×") }.padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
    val draft = input ?: return
    if (!editable) return
    val parsed = parseMultiplier(draft)
    AlertDialog(
        onDismissRequest = { input = null },
        title = { Text(label) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { input = it },
                singleLine = true,
                isError = parsed == null,
                supportingText = { Text(stringResource(R.string.multiplier_range_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = {
                parsed?.let(onValue)
                input = null
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { input = null }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun MultiplierControl(label: String, value: Float, divisions: Int, change: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        MultiplierValue(label, value, onValue = change)
    }
    SpeedControlSlider(value, divisions, change)
}

@Composable
internal fun SpeedControlSlider(value: Float, divisions: Int, change: (Float) -> Unit) {
    // Preserve the slider state for the duration of a drag starting off-grid.
    var dragSteps by remember(divisions) { mutableStateOf<Int?>(null) }
    val steps = dragSteps ?: multiplierSteps(value, divisions)
    com.alananasss.kittytune.ui.common.Slider(
        value = value.coerceIn(0.5f, 2f),
        onValueChange = {
            dragSteps = steps
            val snapped = snapMultiplier(it, divisions)
            if (snapped != value) change(snapped)
        },
        onValueChangeFinished = { dragSteps = null },
        valueRange = 0.5f..2f,
        steps = steps,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SpeedPitchPanel(model: PlayerViewModel, dismiss: () -> Unit) {
    val state = model.playbackControls
    val linked = state.isPitchEnabled && state.fixedPitch == null
    KittyModalBottomSheet(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.speed_pitch_controls), Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                IconButton(
                    onClick = hapticAction(HapticKind.UI) { model.resetSpeedAndPitch() },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.RestartAlt, stringResource(R.string.reset_speed_pitch))
                }
            }
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    MultiplierControl(stringResource(R.string.fx_export_speed), state.speed,
                        model.speedDivisions, model::setExactSpeed)
                    MultiplierControl(stringResource(R.string.player_pitch), state.playbackPitch,
                        model.speedDivisions, model::changePitch)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.speed_pitch_link), Modifier.weight(1f))
                        SettingsSwitch(checked = linked, onCheckedChange = model::linkPitch)
                    }
                    Text(stringResource(R.string.speed_pitch_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(stringResource(R.string.speed_pitch_step), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in listOf(10, 20, 40)) {
                    FilterChip(
                        selected = model.speedDivisions == n,
                        onClick = { model.selectSpeedDivisions(n) },
                        label = { Text(multiplierText(1f / n)) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
