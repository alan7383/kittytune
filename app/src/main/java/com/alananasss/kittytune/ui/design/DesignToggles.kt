package com.alananasss.kittytune.ui.design

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.state.ToggleableState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Filter
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Redo
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Scan
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Undo
import androidx.compose.material3.Checkbox as M3Checkbox
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.RadioButton as M3RadioButton
import androidx.compose.material3.TriStateCheckbox as M3TriStateCheckbox

// --- Checkbox & radio ------------------------------------------------------------------------

@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors = CheckboxDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    if (miuixEnabled(MiuixComponent.CHECKBOXES)) {
        MiuixMaterialCheckbox(ToggleableState(checked), onCheckedChange?.let { { it(!checked) } }, modifier, enabled)
        return
    }
    M3Checkbox(checked, onCheckedChange, modifier, enabled, colors, interactionSource)
}

@Composable
fun TriStateCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors = CheckboxDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    if (miuixEnabled(MiuixComponent.CHECKBOXES)) {
        MiuixMaterialCheckbox(state, onClick, modifier, enabled)
        return
    }
    M3TriStateCheckbox(state, onClick, modifier, enabled, colors, interactionSource)
}

@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: RadioButtonColors = RadioButtonDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    if (miuixEnabled(MiuixComponent.CHECKBOXES)) {
        MiuixMaterialRadio(selected, onClick, modifier, enabled)
        return
    }
    M3RadioButton(selected, onClick, modifier, enabled, colors, interactionSource)
}

// --- Icons -----------------------------------------------------------------------------------

/**
 * Material icon → MIUIX icon, by the icon's base name ("Rounded.Close" and "Filled.Close" are both
 * "Close").
 *
 * Only line marks are mapped. Material draws objects (home, heart, play, person) as solid shapes and
 * MIUIX as thin outlines; having a counterpart for half of them put both styles side by side in the
 * same bar. `ExpandMore` is left out too: in MIUIX it means "enlarge", not "open below".
 */
private val MiuixIconMap: Map<String, () -> ImageVector> = mapOf(
    "Search" to { MiuixIcons.Search },
    "Add" to { MiuixIcons.Add },
    "Close" to { MiuixIcons.Close },
    "Clear" to { MiuixIcons.Close },
    "MoreVert" to { MiuixIcons.More },
    "MoreHoriz" to { MiuixIcons.More },
    "ArrowBack" to { MiuixIcons.Back },
    "ArrowBackIos" to { MiuixIcons.ChevronBackward },
    "ArrowBackIosNew" to { MiuixIcons.ChevronBackward },
    "ArrowForwardIos" to { MiuixIcons.ChevronForward },
    "ChevronRight" to { MiuixIcons.ChevronForward },
    "ChevronLeft" to { MiuixIcons.ChevronBackward },
    "Sort" to { MiuixIcons.Sort },
    "FilterList" to { MiuixIcons.Filter },
    "Refresh" to { MiuixIcons.Refresh },
    "Check" to { MiuixIcons.Ok },
    "Done" to { MiuixIcons.Ok },
    "Undo" to { MiuixIcons.Undo },
    "Redo" to { MiuixIcons.Redo },
    "ContentCopy" to { MiuixIcons.Copy },
    "SelectAll" to { MiuixIcons.SelectAll },
    "QrCodeScanner" to { MiuixIcons.Scan },
)

private val iconCache = HashMap<String, ImageVector?>()

private fun miuixIconFor(vector: ImageVector): ImageVector? {
    val base = vector.name.substringAfterLast('.')
    return iconCache.getOrPut(vector.name) { MiuixIconMap[base]?.invoke() }
}

@Composable
fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val settings = LocalMiuixSettings.current
    val vector = if (settings.enabled && settings.miuixIcons) miuixIconFor(imageVector) ?: imageVector else imageVector
    M3Icon(vector, contentDescription, modifier, tint)
}

@Composable
fun Icon(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = M3Icon(bitmap, contentDescription, modifier, tint)

@Composable
fun Icon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = M3Icon(painter, contentDescription, modifier, tint)

/** The MIUIX counterpart of [vector] when MIUIX icons are on, else [vector] itself. */
@Composable
fun miuixIconOrSelf(vector: ImageVector): ImageVector {
    val settings = LocalMiuixSettings.current
    return if (settings.enabled && settings.miuixIcons) miuixIconFor(vector) ?: vector else vector
}
