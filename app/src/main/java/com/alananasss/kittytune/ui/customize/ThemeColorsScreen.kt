package com.alananasss.kittytune.ui.customize

import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.hapticAction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ColorSlot
import com.alananasss.kittytune.data.theme.KittyTheme
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.data.theme.ThemePalette
import com.alananasss.kittytune.data.theme.ThemePalettes
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.settingHighlight
import com.alananasss.kittytune.ui.theme.MaterialKolorColorSpecOptions
import com.alananasss.kittytune.ui.theme.ThemeState
import com.alananasss.kittytune.ui.theme.normalizedMaterialKolorColorSpecName
import com.alananasss.kittytune.ui.theme.parseMaterialKolorPaletteStyle
import com.alananasss.kittytune.ui.theme.previewScheme
import com.materialkolor.PaletteStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val FEW_PALETTES = 12

/** Android gives its own colours since version 12. */
private val hasSystemColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The three modes plus AMOLED, which is Dark with true black. */
private enum class Brightness(val mode: AppThemeMode, @StringRes val labelRes: Int, val icon: ImageVector) {
    SYSTEM(AppThemeMode.SYSTEM, R.string.theme_system, Icons.Rounded.BrightnessAuto),
    LIGHT(AppThemeMode.LIGHT, R.string.theme_light, Icons.Rounded.LightMode),
    DARK(AppThemeMode.DARK, R.string.theme_dark, Icons.Rounded.DarkMode),
    AMOLED(AppThemeMode.DARK, R.string.theme_amoled, Icons.Rounded.Contrast),
}

/** What decides the app's colours. Exactly one at a time, so that nothing silently overrides anything else. */
private enum class ColorSource(@StringRes val labelRes: Int, @StringRes val subtitleRes: Int, val icon: ImageVector) {
    OWN(R.string.theme_source_own, R.string.theme_source_own_sub, Icons.Rounded.Colorize),
    COVER(R.string.theme_source_cover, R.string.theme_source_cover_sub, Icons.Rounded.Album),
    SYSTEM(R.string.theme_source_system, R.string.theme_source_system_sub, Icons.Rounded.Wallpaper),
    PALETTE(R.string.theme_source_palette, R.string.theme_source_palette_sub, Icons.Rounded.Style),
}

/** Starting colours by name, for whoever does not want to pick one. */
internal val seedPresets = listOf(
    R.string.theme_preset_ocean to 0xFF1565C0.toInt(),
    R.string.color_seed_electric_blue to 0xFF2962FF.toInt(),
    R.string.color_seed_cyan to 0xFF00ACC1.toInt(),
    R.string.theme_preset_mint to 0xFF00A884.toInt(),
    R.string.theme_preset_forest to 0xFF2E7D32.toInt(),
    R.string.color_seed_gold to 0xFFFFB300.toInt(),
    R.string.color_seed_kitty_orange to 0xFFFF7A1A.toInt(),
    R.string.theme_preset_sunset to 0xFFE64A19.toInt(),
    R.string.theme_preset_rose to 0xFFD81B60.toInt(),
    R.string.color_seed_plum to 0xFF8E24AA.toInt(),
    R.string.theme_preset_lavender to 0xFF7E57C2.toInt(),
    R.string.color_seed_slate to 0xFF455A64.toInt(),
)

/** What to go back to after looking at another source, for as long as the app runs. */
private object Remembered {
    var own: KittyTheme? = null
    var palette: String? = null
}

/** Everything about the app's colours, on one page. The app itself is the preview: it changes as you go. */
@Composable
fun ThemeColorsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { PlayerPreferences(context) }
    val theme by currentTheme()
    val flags by remember { ThemeStore.changes(context).map { prefs.getTrackDynamicTheme() to prefs.getDynamicTheme() }.distinctUntilChanged() }
        .collectAsState(initial = remember { prefs.getTrackDynamicTheme() to prefs.getDynamicTheme() })
    val systemDark = isSystemInDarkTheme()
    val isDark = theme.mode == AppThemeMode.DARK || (theme.mode == AppThemeMode.SYSTEM && systemDark)
    val source = when {
        flags.first -> ColorSource.COVER
        flags.second && hasSystemColors -> ColorSource.SYSTEM
        theme.palette != null -> ColorSource.PALETTE
        else -> ColorSource.OWN
    }
    ForgetPreviews(theme)

    fun applyPalette(palette: ThemePalette) {
        Remembered.palette = palette.id
        prefs.setThemePalette(palette.id, palette.seed().toArgb())
        // A palette with both sides follows the mode in use; the others bring their own.
        if (!palette.has(isDark)) prefs.setThemeMode(if (isDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
    }

    fun switchTo(target: ColorSource) {
        if (target == source) return
        if (source == ColorSource.OWN) Remembered.own = theme
        when (target) {
            // The rest is left as it is: that is what shows while nothing plays.
            ColorSource.COVER -> prefs.setTrackDynamicTheme(true)
            ColorSource.SYSTEM -> prefs.useSystemColors()
            else -> {
                prefs.setTrackDynamicTheme(false)
                prefs.setDynamicTheme(false)
                if (target == ColorSource.PALETTE) {
                    applyPalette(ThemePalettes.byId(Remembered.palette ?: theme.palette) ?: ThemePalettes.all.first())
                } else {
                    val own = Remembered.own ?: theme
                    prefs.setKeyColor(own.seed)
                    prefs.setColorStyle(own.style)
                    prefs.setThemeColors(isDark = true, ThemeColors.encode(own.darkSlots))
                    prefs.setThemeColors(isDark = false, ThemeColors.encode(own.lightSlots))
                }
            }
        }
    }

    CustomizeScaffold(stringResource(R.string.settings_page_themes), onBackClick) {
        SettingsCard(stringResource(R.string.theme_mode_title), highlightKey = "theme_mode_title") {
            Choices(
                options = Brightness.entries,
                selected = Brightness.entries.first { it.mode == theme.mode && (it.mode != AppThemeMode.DARK || (it == Brightness.AMOLED) == theme.pureBlack) },
                icon = { it.icon }, labelRes = { it.labelRes },
            ) {
                prefs.setThemeMode(it.mode)
                prefs.setPureBlack(it == Brightness.AMOLED)
            }
        }

        SettingsCard(stringResource(R.string.theme_source_title), highlightKey = "theme_source_title") {
            Choices(
                options = ColorSource.entries.filter { it != ColorSource.SYSTEM || hasSystemColors }, selected = source,
                icon = { it.icon }, labelRes = { it.labelRes }, onSelect = ::switchTo,
            )
            Muted(stringResource(source.subtitleRes))
            when (source) {
                ColorSource.OWN -> SeedPicker(prefs, theme.seed)
                ColorSource.PALETTE -> Palettes(theme.palette, isDark, ::applyPalette)
                else -> Unit
            }
        }

        // The system builds its own colours and a palette is already complete: the style only shapes the other two.
        if (source == ColorSource.OWN || source == ColorSource.COVER) {
            StyleCard(prefs, theme, (if (source == ColorSource.COVER) ThemeState.coverSeedColor else null) ?: theme.seed, isDark)
        }

        // Under the cover's colours these would not show.
        if (source != ColorSource.COVER) SlotsCard(prefs, theme, isDark)
    }
}

/** A colour being dragged is dropped once the settings have caught up with it, or when the page closes. */
@Composable
private fun ForgetPreviews(theme: KittyTheme) {
    fun forget() {
        ThemeState.previewKeyColor = null
        ThemeState.previewSlots = null
    }
    LaunchedEffect(theme) { forget() }
    DisposableEffect(Unit) { onDispose { forget() } }
}

/** The common frame of these pages: a settings page that scrolls as one. */
@Composable
internal fun CustomizeScaffold(title: String, onBackClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SettingsScaffold(title = title, onBackClick = onBackClick) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState())) {
            content()
            // Room for the mini player and the bar floating over the page.
            Spacer(Modifier.height(180.dp))
        }
    }
}

/** A titled block that looks like the settings groups of every other page. */
@Composable
internal fun SettingsCard(title: String, highlightKey: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SettingsGroupTitle(title)
        Surface(modifier = Modifier.settingHighlight(highlightKey, RoundedCornerShape(24.dp)), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(14.dp), content = content)
        }
    }
}

/** One choice among a few, across the whole width: the icon over the word, since four words do not fit beside theirs. */
@Composable
private fun <T> Choices(options: List<T>, selected: T, icon: (T) -> ImageVector, labelRes: (T) -> Int, onSelect: (T) -> Unit) {
    ExpressiveConnectedButtonGroup(
        options = options, selectedOption = selected, onOptionSelected = onSelect,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
        labelProvider = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon(it), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(labelRes(it)), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium,
                    autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelMedium.fontSize, 0.5.sp),
                )
            }
        },
    )
}

@Composable
private fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

// ---------------------------------------------------------------- the starting colour

@Composable
private fun SeedPicker(prefs: PlayerPreferences, seed: Int) {
    val s = MaterialTheme.colorScheme
    val isPreset = seedPresets.any { it.second == seed }
    var picking by remember { mutableStateOf(!isPreset) }
    var restarts by remember { mutableIntStateOf(0) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        seedPresets.forEach { (nameRes, color) ->
            Swatch(Color(color), stringResource(nameRes), seed == color) {
                prefs.setKeyColor(color)
                restarts++
            }
        }
        Swatch(
            if (isPreset) s.surfaceContainerHighest else Color(seed), stringResource(R.string.theme_pick_color), !isPreset, Icons.Rounded.Palette,
        ) { picking = !picking }
    }
    AnimatedVisibility(picking) {
        key(restarts) {
            ColorEditor(
                initial = Color(seed),
                onDraft = { ThemeState.previewKeyColor = it.toArgb() },
                onDone = { prefs.setKeyColor(it.toArgb()) },
            )
        }
    }
}

@Composable
private fun Swatch(color: Color, name: String, isSelected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val s = MaterialTheme.colorScheme
    val mark = ThemeColors.readable(color, listOf(color))
    Box(
        Modifier.size(42.dp).border(3.dp, if (isSelected) s.primary else Color.Transparent, CircleShape)
            .padding(if (isSelected) 6.dp else 0.dp).clip(CircleShape).background(color)
            .clickable(onClick = hapticAction(HapticKind.UI, onClick)).semantics { selected = isSelected; contentDescription = name },
        Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = mark)
        else if (isSelected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = mark)
    }
}

// ---------------------------------------------------------------- the Material 3 style

private val styleNotes = mapOf(
    PaletteStyle.TonalSpot to R.string.theme_style_tonalspot,
    PaletteStyle.Neutral to R.string.theme_style_neutral,
    PaletteStyle.Vibrant to R.string.theme_style_vibrant,
    PaletteStyle.Expressive to R.string.theme_style_expressive,
    PaletteStyle.Rainbow to R.string.theme_style_rainbow,
    PaletteStyle.FruitSalad to R.string.theme_style_fruitsalad,
    PaletteStyle.Monochrome to R.string.theme_style_monochrome,
    PaletteStyle.Fidelity to R.string.theme_style_fidelity,
    PaletteStyle.Content to R.string.theme_style_content,
)

@Composable
private fun StyleCard(prefs: PlayerPreferences, theme: KittyTheme, seed: Int, isDark: Boolean) {
    SettingsCard(stringResource(R.string.theme_style_title), highlightKey = "theme_style_title") {
        Muted(stringResource(R.string.theme_style_sub))
        val current = parseMaterialKolorPaletteStyle(theme.style)
        // Each style painted with what it really makes of the current colour. Nine whole schemes are worked out for
        // that, so off the UI thread: the whole app is taking on the new colours at that very moment.
        val tiles by produceState(emptyMap<PaletteStyle, TileColors>(), seed, isDark, theme.pureBlack, theme.spec) {
            value = withContext(Dispatchers.Default) {
                PaletteStyle.entries.associateWith { previewScheme(isDark, theme.pureBlack, seed, it.name, null, emptyMap(), theme.spec).tile() }
            }
        }
        val waiting = MaterialTheme.colorScheme.tile()
        AdaptiveGrid(PaletteStyle.entries, minWidth = 150.dp, spacing = 8.dp, maxColumns = 4) { style ->
            ThemeTile(
                name = style.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "),
                description = stringResource(styleNotes.getValue(style)),
                colors = tiles[style] ?: waiting,
                shapes = styleShapes.getValue(style),
                isSelected = style == current,
                height = 190.dp,
            ) { prefs.setColorStyle(style.name) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_spec_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.theme_spec_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ExpressiveConnectedButtonGroup(
                options = MaterialKolorColorSpecOptions,
                selectedOption = normalizedMaterialKolorColorSpecName(theme.spec),
                onOptionSelected = prefs::setColorSpec,
                fillMaxWidth = false,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                labelProvider = { Text(it.removePrefix("SPEC_")) },
            )
        }
    }
}

private fun ColorScheme.tile() = TileColors(secondaryContainer, ThemeColors.readable(onSurface, listOf(secondaryContainer)), primary, onPrimary, tertiary, primaryContainer)

// ---------------------------------------------------------------- ready-made palettes

@Composable
private fun Palettes(current: String?, isDark: Boolean, onApply: (ThemePalette) -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    val shown = remember(showAll, current) {
        val all = ThemePalettes.all
        if (showAll) all else all.take(FEW_PALETTES) + all.drop(FEW_PALETTES).filter { it.id == current }
    }
    AdaptiveGrid(shown, minWidth = 150.dp, spacing = 8.dp, maxColumns = 4) { palette ->
        val side = if (palette.has(isDark)) isDark else !isDark
        ThemeTile(
            name = palette.name,
            description = null,
            colors = remember(palette, side) {
                val ground = palette.color("surface_container", side)
                TileColors(
                    ground, ThemeColors.readable(palette.color("on_surface", side), listOf(ground)),
                    palette.color("primary", side), palette.color("on_primary", side), palette.color("tertiary", side), palette.color("secondary", side),
                )
            },
            // Always the same one for a given palette, whatever is shown around it.
            shapes = paletteShapes[ThemePalettes.all.indexOf(palette) % paletteShapes.size],
            isSelected = palette.id == current,
            height = 132.dp,
        ) { onApply(palette) }
    }
    PillButton(
        if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
        if (showAll) stringResource(R.string.theme_palettes_less) else stringResource(R.string.theme_palettes_all, ThemePalettes.all.size),
        colors = tonalButton(),
    ) { showAll = !showAll }
}

// ---------------------------------------------------------------- one colour at a time

/** Not the desktop window's backdrop, which hardly shows on a phone: a theme keeps it, but there is nothing to see. */
private val shownSlots = ColorSlot.entries - ColorSlot.BACKGROUND

@Composable
private fun SlotsCard(prefs: PlayerPreferences, theme: KittyTheme, isDark: Boolean) {
    val slots = theme.slots(isDark)
    var editing by remember { mutableStateOf<ColorSlot?>(null) }
    var restarts by remember { mutableIntStateOf(0) }
    val scheme = MaterialTheme.colorScheme
    fun store(change: Map<ColorSlot, Color>) = prefs.setThemeColors(isDark, ThemeColors.encode(change))

    SettingsCard(stringResource(R.string.theme_slots_title), highlightKey = "theme_slots_title") {
        Muted(stringResource(R.string.theme_slots_sub))
        AdaptiveGrid(shownSlots, minWidth = 72.dp, spacing = 4.dp, maxColumns = 8) {
            ColorBlob(it.of(scheme), stringResource(it.labelRes), it == editing, it in slots) { editing = if (editing == it) null else it }
        }
        editing?.let { slot ->
            key(slot, theme.palette, theme.seed, theme.style, theme.mode, restarts) {
                ColorEditor(
                    initial = slot.of(scheme),
                    onDraft = { ThemeState.previewSlots = slots + (slot to it) },
                    onDone = { store(slots + (slot to it)) },
                    onReset = if (slot in slots) ({ restarts++; store(slots - slot) }) else null,
                )
            }
        }
        if (slots.isNotEmpty()) {
            PillButton(Icons.Rounded.RestartAlt, stringResource(R.string.theme_slots_reset), colors = tonalButton()) { restarts++; store(emptyMap()) }
        }
    }
}

/** Hex and three sliders. [onDraft] follows the finger, [onDone] is the choice itself. */
@Composable
private fun ColorEditor(
    initial: Color,
    onDraft: (Color) -> Unit,
    onDone: (Color) -> Unit,
    onReset: (() -> Unit)? = null,
) {
    val start = remember { initial.toArgb().toHsv() }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var brightness by remember { mutableFloatStateOf(start[2]) }
    var hex by remember { mutableStateOf(ThemeColors.hex(initial)) }
    fun at(h: Float = hue, s: Float = saturation, b: Float = brightness) = Color(hsvToSeedArgb(h, s, b))
    fun show(color: Color) {
        val hsv = color.toArgb().toHsv()
        hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]
    }
    // The app eases into new colours: until the editor is used, it follows this one to where it ends up.
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(initial) { if (!touched) { show(initial); hex = ThemeColors.hex(initial) } }
    fun moved() { touched = true; hex = ThemeColors.hex(at()); onDraft(at()) }

    val s = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(at()))
            TextField(
                value = hex,
                onValueChange = { typed ->
                    touched = true
                    hex = typed.trim().take(7)
                    // Six digits, so that a half-typed colour is not taken for a short one.
                    if (hex.removePrefix("#").length == 6) ThemeColors.parseHex(hex)?.let { show(it); onDraft(it); onDone(it) }
                },
                isError = ThemeColors.parseHex(hex) == null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = s.surfaceContainerHighest, unfocusedContainerColor = s.surfaceContainerHighest, errorContainerColor = s.surfaceContainerHighest,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
                ),
                textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.weight(1f),
            )
            if (onReset != null) {
                FilledTonalIconButton(hapticAction(HapticKind.UI, onReset), modifier = Modifier.size(52.dp), shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.RestartAlt, stringResource(R.string.btn_reset))
                }
            }
        }
        GradientSlider(stringResource(R.string.color_hue_label), hue, 0f..360f, (0..12).map { at(h = it * 30f, s = 0.75f, b = 0.95f) }, { hue = it; moved() }) { onDone(at()) }
        GradientSlider(stringResource(R.string.color_saturation_label), saturation, 0f..1f, listOf(at(s = 0f), at(s = 1f)), { saturation = it; moved() }) { onDone(at()) }
        GradientSlider(stringResource(R.string.color_brightness_label), brightness, 0f..1f, listOf(Color.Black, at(b = 1f)), { brightness = it; moved() }) { onDone(at()) }
    }
}

private fun Int.toHsv(): FloatArray = FloatArray(3).also { AndroidColor.colorToHSV(this, it) }

private fun hsvToSeedArgb(hue: Float, saturation: Float, value: Float): Int =
    AndroidColor.HSVToColor(floatArrayOf(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))
