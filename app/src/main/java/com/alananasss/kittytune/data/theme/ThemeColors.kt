package com.alananasss.kittytune.data.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.alananasss.kittytune.R

/** The colours a user can set one by one. Everything else in the scheme is derived from these. */
enum class ColorSlot(val key: String, @StringRes val labelRes: Int) {
    ACCENT("accent", R.string.theme_slot_accent),
    SECONDARY("secondary", R.string.theme_slot_secondary),
    TERTIARY("tertiary", R.string.theme_slot_tertiary),
    BACKGROUND("background", R.string.theme_slot_background),
    PANEL("panel", R.string.theme_slot_background),
    CARD("card", R.string.theme_slot_card),
    TEXT("text", R.string.theme_slot_text),
    TEXT_MUTED("text_muted", R.string.theme_slot_text_muted);

    /** The colour this slot has in [scheme], for the editor to start from. */
    fun of(scheme: ColorScheme): Color = when (this) {
        ACCENT -> scheme.primary
        SECONDARY -> scheme.secondary
        TERTIARY -> scheme.tertiary
        BACKGROUND -> scheme.surfaceContainerLowest
        PANEL -> scheme.surfaceContainerLow
        CARD -> scheme.surfaceContainer
        TEXT -> scheme.onSurface
        TEXT_MUTED -> scheme.onSurfaceVariant
    }

    companion object {
        fun byKey(key: String): ColorSlot? = entries.firstOrNull { it.key == key }
    }
}

typealias SlotColors = Map<ColorSlot, Color>

object ThemeColors {
    fun hex(color: Color): String = "#%06X".format(color.toArgb() and 0xFFFFFF)

    /** `#rrggbb` only: theme files come from other people, so nothing looser is accepted. */
    fun parseHex(text: String?): Color? {
        val digits = text?.trim()?.removePrefix("#") ?: return null
        if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
        return Color(0xFF000000 or digits.toLong(16))
    }

    fun encode(slots: SlotColors): String = slots.entries.joinToString(";") { "${it.key.key}=${hex(it.value)}" }

    fun decode(text: String?): SlotColors = text.orEmpty().split(';').mapNotNull { pair ->
        val slot = ColorSlot.byKey(pair.substringBefore('=')) ?: return@mapNotNull null
        parseHex(pair.substringAfter('=', ""))?.let { slot to it }
    }.toMap()

    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /**
     * [text], moved towards white or black just as far as it takes to be read on every one of [grounds].
     * Returned untouched when it already is.
     */
    fun readable(text: Color, grounds: List<Color>, minimum: Float = 4.5f): Color {
        fun worst(c: Color) = grounds.minOf { contrast(c, it) }
        if (worst(text) >= minimum) return text
        val target = if (worst(Color.White) >= worst(Color.Black)) Color.White else Color.Black
        for (step in 1..20) {
            val candidate = lerp(text, target, step / 20f)
            if (worst(candidate) >= minimum) return candidate
        }
        return target
    }
}

/** This scheme with the user's own colours laid over it, and the text adjusted wherever they made it hard to read. */
fun ColorScheme.withSlots(slots: SlotColors): ColorScheme {
    if (slots.isEmpty()) return this
    var s = this
    slots[ColorSlot.BACKGROUND]?.let { s = s.copy(surfaceContainerLowest = it, surfaceDim = it) }
    slots[ColorSlot.PANEL]?.let { s = s.copy(surfaceContainerLow = it, background = it, surface = it) }
    val text = slots[ColorSlot.TEXT] ?: s.onSurface
    slots[ColorSlot.CARD]?.let {
        s = s.copy(
            surfaceContainer = it,
            surfaceContainerHigh = lerp(it, text, 0.05f),
            surfaceContainerHighest = lerp(it, text, 0.10f),
            surfaceVariant = lerp(it, text, 0.10f),
            surfaceBright = lerp(it, text, 0.14f),
        )
    }

    fun container(color: Color) = lerp(color, s.surfaceContainer, 0.62f)
    fun on(ground: Color) = ThemeColors.readable(lerp(ground, if (ground.luminance() > 0.35f) Color.Black else Color.White, 0.85f), listOf(ground))
    slots[ColorSlot.ACCENT]?.let {
        val box = container(it)
        s = s.copy(primary = it, onPrimary = on(it), primaryContainer = box, onPrimaryContainer = on(box), surfaceTint = it)
    }
    slots[ColorSlot.SECONDARY]?.let {
        val box = container(it)
        s = s.copy(secondary = it, onSecondary = on(it), secondaryContainer = box, onSecondaryContainer = on(box))
    }
    slots[ColorSlot.TERTIARY]?.let {
        val box = container(it)
        s = s.copy(tertiary = it, onTertiary = on(it), tertiaryContainer = box, onTertiaryContainer = on(box))
    }

    val muted = slots[ColorSlot.TEXT_MUTED]
        ?: if (ColorSlot.TEXT in slots) lerp(text, s.surfaceContainer, 0.25f) else s.onSurfaceVariant
    return s.copy(onSurface = text, onBackground = text, onSurfaceVariant = muted).madeReadable()
}

/** Text and icon colours nudged until they stand out from the surfaces they are drawn on. */
fun ColorScheme.madeReadable(): ColorScheme {
    val grounds = listOf(surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
    return copy(
        onSurface = ThemeColors.readable(onSurface, grounds),
        onBackground = ThemeColors.readable(onBackground, grounds),
        onSurfaceVariant = ThemeColors.readable(onSurfaceVariant, grounds, minimum = 3.5f),
        onPrimary = ThemeColors.readable(onPrimary, listOf(primary)),
        onPrimaryContainer = ThemeColors.readable(onPrimaryContainer, listOf(primaryContainer)),
        onSecondary = ThemeColors.readable(onSecondary, listOf(secondary)),
        onSecondaryContainer = ThemeColors.readable(onSecondaryContainer, listOf(secondaryContainer)),
        onTertiary = ThemeColors.readable(onTertiary, listOf(tertiary)),
        onTertiaryContainer = ThemeColors.readable(onTertiaryContainer, listOf(tertiaryContainer)),
    )
}
