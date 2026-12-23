package com.alananasss.kittytune.wear.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LevelIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Stepper
import androidx.wear.compose.material3.StepperDefaults
import androidx.wear.compose.material3.StepperLevelIndicator
import androidx.wear.compose.material3.Text
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.presentation.theme.WearBackground
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer
import com.alananasss.kittytune.wear.presentation.volume.rotaryVolumeControl

/** Full-screen volume for watches without a crown, and for fingers in a hurry: the crown works here too. */
@Composable
fun VolumeScreen(volume: Float, onVolumeChange: (Float) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val steps = (1f / VolumeSanitizer.DEFAULT_STEP).toInt() - 1
    // No clock here: the + button needs its place.
    ScreenScaffold(timeText = {}) { Box(Modifier.fillMaxSize().background(WearBackground).rotaryVolumeControl(volume, onVolumeChange)) {
        Stepper(
            value = volume,
            onValueChange = {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onVolumeChange(it)
            },
            steps = steps,
            valueRange = 0f..1f,
            decreaseIcon = {
                Icon(Icons.Rounded.Remove, stringResource(R.string.action_volume_down), Modifier.size(StepperDefaults.IconSize))
            },
            increaseIcon = {
                Icon(Icons.Rounded.Add, stringResource(R.string.action_volume_up), Modifier.size(StepperDefaults.IconSize))
            },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${VolumeSanitizer.toPercentage(volume)}%",
                    color = colors.primary, style = MaterialTheme.typography.numeralSmall, fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.volume_title),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        StepperLevelIndicator(
            value = { volume }, valueRange = 0f..1f, modifier = Modifier.align(Alignment.CenterStart),
            colors = LevelIndicatorDefaults.colors(indicatorColor = colors.primary, trackColor = colors.surfaceContainerHigh),
        )
    } }
}
