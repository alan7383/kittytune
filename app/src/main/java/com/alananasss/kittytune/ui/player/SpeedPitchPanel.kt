@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.Slider
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.hapticAction

@Composable
internal fun MultiplierValue(
    label: String,
    value: Float,
    editable: Boolean = true,
    onValue: (Float) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Text(
        if (editable) multiplierText(value) else "${value}x",
        modifier = Modifier
            .clickable(enabled = editable) { editing = true }
            .padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
    if (editing && editable) {
        RatioInputDialog(
            label = label,
            isPitch = false,
            initialValue = value,
            onDismiss = { editing = false },
            onValue = {
                onValue(it)
                editing = false
            },
        )
    }
}

@Composable
private fun RatioInputDialog(
    label: String,
    isPitch: Boolean,
    initialValue: Float,
    onDismiss: () -> Unit,
    onValue: (Float) -> Unit,
) {
    var draft by rememberSaveable(label, initialValue) {
        mutableStateOf(multiplierText(initialValue).removeSuffix("×"))
    }
    val parsed = parseMultiplier(draft)
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = scheme.surfaceContainer,
        icon = {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPitch) Icons.Rounded.MusicNote else Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
        },
        title = { Text(label, fontWeight = FontWeight.ExtraBold) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                isError = parsed == null,
                shape = RoundedCornerShape(16.dp),
                supportingText = { Text(stringResource(R.string.multiplier_range_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                shapes = ButtonDefaults.shapes(),
                onClick = hapticAction(HapticKind.CONFIRM) { parsed?.let(onValue) },
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = hapticAction(HapticKind.UI) { onDismiss() },
            ) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
internal fun SpeedPitchPanel(model: PlayerViewModel, dismiss: () -> Unit) {
    val state = model.playbackControls
    val linked = state.isPitchEnabled && state.fixedPitch == null
    val scheme = MaterialTheme.colorScheme
    val speedLabel = stringResource(R.string.fx_export_speed)
    val pitchLabel = stringResource(R.string.player_pitch)
    var editingLabel by rememberSaveable { mutableStateOf<String?>(null) }

    val rotation = remember { Animatable(0f) }
    LaunchedEffect(state.speed, state.playbackPitch, state.isPitchEnabled) {
        rotation.animateTo(rotation.value + 30f, spring(dampingRatio = 0.55f, stiffness = 180f))
    }

    KittyModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = scheme.surfaceContainer,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Hero card matching AudioFxExportSheet.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(32.dp))
                        .background(scheme.primaryContainer)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .graphicsLayer { rotationZ = rotation.value }
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(scheme.onPrimaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = scheme.primaryContainer,
                                modifier = Modifier
                                    .size(30.dp)
                                    .graphicsLayer { rotationZ = -rotation.value },
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.speed_pitch_controls),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = scheme.onPrimaryContainer,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    onClick = hapticAction(HapticKind.UI) { editingLabel = speedLabel },
                                    shape = CircleShape,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.12f),
                                    contentColor = scheme.onPrimaryContainer,
                                ) {
                                    Text(
                                        "$speedLabel · ${multiplierText(state.speed)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                                Surface(
                                    onClick = hapticAction(HapticKind.UI) { editingLabel = pitchLabel },
                                    shape = CircleShape,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.12f),
                                    contentColor = scheme.onPrimaryContainer,
                                ) {
                                    Text(
                                        "$pitchLabel · ${multiplierText(state.playbackPitch)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Speed, pitch, and link grouped like Settings rows.
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SpeedPitchSliderRow(
                        shape = getSettingsShape(3, 0),
                        icon = Icons.Rounded.Speed,
                        label = speedLabel,
                        value = state.speed,
                        divisions = model.speedDivisions,
                        onEdit = { editingLabel = speedLabel },
                        onValueChange = model::setExactSpeed,
                    )
                    SpeedPitchSliderRow(
                        shape = getSettingsShape(3, 1),
                        icon = Icons.Rounded.MusicNote,
                        label = pitchLabel,
                        value = state.playbackPitch,
                        divisions = model.speedDivisions,
                        onEdit = { editingLabel = pitchLabel },
                        onValueChange = model::changePitch,
                    )
                    SettingsItem(
                        shape = getSettingsShape(3, 2),
                        title = stringResource(R.string.speed_pitch_link),
                        subtitle = stringResource(R.string.speed_pitch_hint),
                        icon = if (linked) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                        hasSwitch = true,
                        switchState = linked,
                        onSwitchChange = model::linkPitch,
                    )
                }

                // Slider step as a connected Expressive button group.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.speed_pitch_step),
                        modifier = Modifier.padding(start = 16.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.primary,
                    )
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ExpressiveConnectedButtonGroup(
                            options = listOf(10, 20, 40),
                            selectedOption = model.speedDivisions,
                            onOptionSelected = model::selectSpeedDivisions,
                            fillMaxWidth = true,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            checkedContainerColor = scheme.primary,
                            uncheckedContainerColor = scheme.surfaceBright,
                            checkedContentColor = scheme.onPrimary,
                            uncheckedContentColor = scheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            iconProvider = { n ->
                                if (model.speedDivisions == n) {
                                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                                }
                            },
                            labelProvider = { n ->
                                Text(
                                    multiplierText(1f / n),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            val leading = ButtonGroupDefaults.connectedLeadingButtonShapes()
            val trailing = ButtonGroupDefaults.connectedTrailingButtonShapes()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                FilledTonalButton(
                    onClick = hapticAction(HapticKind.UI) { model.resetSpeedAndPitch() },
                    shapes = ButtonShapes(leading.shape, leading.pressedShape),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.reset_speed_pitch), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.btn_reset), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
                Button(
                    onClick = hapticAction(HapticKind.UI) { dismiss() },
                    shapes = ButtonShapes(trailing.shape, trailing.pressedShape),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(60.dp),
                ) {
                    Text(stringResource(R.string.btn_close), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
        }
    }

    editingLabel?.let { label ->
        val isPitch = label == pitchLabel
        val initial = if (isPitch) state.playbackPitch else state.speed
        RatioInputDialog(
            label = label,
            isPitch = isPitch,
            initialValue = initial,
            onDismiss = { editingLabel = null },
            onValue = {
                if (isPitch) model.changePitch(it) else model.setExactSpeed(it)
                editingLabel = null
            },
        )
    }
}

@Composable
private fun SpeedPitchSliderRow(
    shape: Shape,
    icon: ImageVector,
    label: String,
    value: Float,
    divisions: Int,
    onEdit: () -> Unit,
    onValueChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(modifier = Modifier.size(42.dp), shape = CircleShape, color = scheme.secondaryContainer) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = scheme.onSecondaryContainer)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Surface(
                    onClick = hapticAction(HapticKind.UI) { onEdit() },
                    shape = CircleShape,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(multiplierText(value), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SpeedControlSlider(value, divisions, onValueChange)
        }
    }
}

@Composable
internal fun SpeedControlSlider(value: Float, divisions: Int, change: (Float) -> Unit) {
    // Preserve the slider state for the duration of a drag starting off-grid.
    var dragSteps by remember(divisions) { mutableStateOf<Int?>(null) }
    val steps = dragSteps ?: multiplierSteps(value, divisions)
    Slider(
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
