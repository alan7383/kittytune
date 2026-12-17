package com.alananasss.kittytune.ui.player

import java.util.Locale
import kotlin.math.roundToInt

internal fun snapMultiplier(value: Float, divisions: Int) =
    (value * divisions).roundToInt().toFloat() / divisions

// A manually entered value can lie between slider ticks.
internal fun multiplierSteps(value: Float, divisions: Int) =
    if (snapMultiplier(value, divisions) == value) divisions * 3 / 2 - 1 else 0

private val multiplierPattern = Regex("[0-9]?(?:[.,][0-9]{1,3})?")

internal fun parseMultiplier(input: String): Float? = input.trim()
    .takeIf(multiplierPattern::matches)?.replace(',', '.')?.toFloatOrNull()?.takeIf { it in 0.5f..2f }

internal fun multiplierText(value: Float): String =
    String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.') + "×"
