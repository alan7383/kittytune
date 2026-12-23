package com.alananasss.kittytune.wear.presentation.theme

import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.scheme.DynamicScheme

/** Watch screens are OLED: black pixels are off, and the round edge disappears. */
val WearBackground = Color(0xFF000000)

/** The phone app's own seed, used until a cover gives its colour. */
val KittyTuneSeed = Color(0xFF1565C0)

/** The Material 3 Expressive palette of [seed], with the tones the 2025 spec gives to watches. */
fun wearColorScheme(seed: Color): ColorScheme {
    val scheme = dynamicColorScheme(
        seedColor = seed,
        isDark = true,
        isAmoled = true,
        style = PaletteStyle.TonalSpot,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        platform = DynamicScheme.Platform.WATCH,
    )
    return ColorScheme(
        primary = scheme.primary,
        primaryDim = scheme.primaryFixedDim,
        primaryContainer = scheme.primaryContainer,
        onPrimary = scheme.onPrimary,
        onPrimaryContainer = scheme.onPrimaryContainer,
        secondary = scheme.secondary,
        secondaryDim = scheme.secondaryFixedDim,
        secondaryContainer = scheme.secondaryContainer,
        onSecondary = scheme.onSecondary,
        onSecondaryContainer = scheme.onSecondaryContainer,
        tertiary = scheme.tertiary,
        tertiaryDim = scheme.tertiaryFixedDim,
        tertiaryContainer = scheme.tertiaryContainer,
        onTertiary = scheme.onTertiary,
        onTertiaryContainer = scheme.onTertiaryContainer,
        surfaceContainerLow = scheme.surfaceContainerLow,
        surfaceContainer = scheme.surfaceContainer,
        surfaceContainerHigh = scheme.surfaceContainerHigh,
        onSurface = scheme.onSurface,
        onSurfaceVariant = scheme.onSurfaceVariant,
        outline = scheme.outline,
        outlineVariant = scheme.outlineVariant,
        background = WearBackground,
        onBackground = scheme.onSurface,
        error = scheme.error,
        errorContainer = scheme.errorContainer,
        onError = scheme.onError,
        onErrorContainer = scheme.onErrorContainer,
    )
}
