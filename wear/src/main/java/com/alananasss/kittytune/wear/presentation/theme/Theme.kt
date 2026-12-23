package com.alananasss.kittytune.wear.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme

/** Material 3 Expressive in the colours of [seed], the one the playing cover gives. */
@Composable
fun KittyTuneWearTheme(
    seed: Color = KittyTuneSeed,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = remember(seed) { wearColorScheme(seed) },
        typography = KittyTuneWearTypography,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
