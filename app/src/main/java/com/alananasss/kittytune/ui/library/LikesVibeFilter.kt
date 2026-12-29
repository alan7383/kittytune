package com.alananasss.kittytune.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlife
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.Vibe
import com.alananasss.kittytune.domain.vibeKey
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction

/** A vibe with how many of the songs on the page are of it. [accent] spreads the theme's colours over the vibes. */
internal data class VibeChoice(val vibe: Vibe, val count: Int, val accent: Int = 0)

/** Only the vibes with something to show: a song unliked or hidden since is not counted. */
internal fun vibeChoices(vibes: List<Vibe>, likes: List<Track>): List<VibeChoice> {
    if (vibes.isEmpty()) return emptyList()
    val ids = likes.mapTo(HashSet()) { it.id }
    return vibes.map { vibe -> VibeChoice(vibe, vibe.trackIds.count { it in ids }) }.filter { it.count > 0 }
        .mapIndexed { index, choice -> choice.copy(accent = index) }
}

/** What each vibe is drawn with. The names SoundCloud may add later keep the name it gives them. */
private val LOOKS: Map<String, ImageVector> = mapOf(
    "electronic" to Icons.Rounded.GraphicEq, "hiphop" to Icons.Rounded.Mic, "pop" to Icons.Rounded.AutoAwesome,
    "rnb" to Icons.Rounded.Piano, "rock" to Icons.Rounded.Bolt, "chill" to Icons.Rounded.AcUnit,
    "dancy" to Icons.Rounded.Nightlife, "euphoric" to Icons.Rounded.Celebration, "happy" to Icons.Rounded.SentimentVerySatisfied,
    "majestic" to Icons.Rounded.Diamond, "frantic" to Icons.Rounded.Bolt, "restless" to Icons.Rounded.Air,
    "seductive" to Icons.Rounded.Favorite, "rage" to Icons.Rounded.Whatshot, "bold" to Icons.Rounded.FitnessCenter,
    "confident" to Icons.Rounded.Star,
)

internal fun vibeName(vibe: Vibe): String {
    val key = vibeKey(vibe.id)
    return if (key in LOOKS) str("vibe_$key") else vibe.displayName
}

private fun iconOf(vibe: Vibe): ImageVector = LOOKS[vibeKey(vibe.id)] ?: Icons.Rounded.MusicNote

/** A vibe's place among the theme's accents: [strong] once chosen, [soft] until then. */
private class VibeTone(val strong: Color, val onStrong: Color, val soft: Color, val onSoft: Color)

@Composable
private fun toneOf(accent: Int): VibeTone = with(MaterialTheme.colorScheme) {
    when (accent % 3) {
        0 -> VibeTone(primary, onPrimary, primaryContainer, onPrimaryContainer)
        1 -> VibeTone(tertiary, onTertiary, tertiaryContainer, onTertiaryContainer)
        // Its container is nearly the colour of the page on dark themes.
        else -> VibeTone(secondary, onSecondary, secondary, onSecondary)
    }
}

/** Opens [LikesVibePanel]. Wears the vibe in force, so that a filtered list never looks like the whole one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LikesVibeButton(open: Boolean, selected: VibeChoice?, onToggle: () -> Unit, modifier: Modifier = Modifier, size: Dp = 40.dp, iconSize: Dp = 20.dp) {
    val tone = selected?.let { toneOf(it.accent) }
    val container by animateColorAsState(tone?.strong ?: if (open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
    val content by animateColorAsState(tone?.onStrong ?: if (open) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
    val label = str("likes_vibes_show")
    val press = hapticAction(HapticKind.UI, onToggle)
    FilledTonalIconToggleButton(
        checked = open,
        onCheckedChange = { press() },
        shapes = IconButtonDefaults.toggleableShapes(),
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = container, contentColor = content, checkedContainerColor = container, checkedContentColor = content,
        ),
        modifier = modifier.size(size),
    ) {
        Icon(selected?.let { iconOf(it.vibe) } ?: Icons.Rounded.Interests, contentDescription = label, modifier = Modifier.size(iconSize))
    }
}

/** The vibes to choose from while [open]; closed, only the one in force, to take it off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LikesVibePanel(open: Boolean, choices: List<VibeChoice>, selectedId: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val selected = choices.firstOrNull { it.vibe.id == selectedId }
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(vertical = 16.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(str("likes_vibes_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(str("likes_vibes_sub"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        AnimatedVisibility(selected != null, enter = fadeIn(), exit = fadeOut()) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { onSelect(null) }, shapes = ButtonDefaults.shapes()) { Text(str("likes_vibes_all")) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= WIDE) {
                            FlowRow(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) { choices.forEach { VibeTile(it, it.vibe.id == selectedId, onSelect) } }
                        } else {
                            // Two rows that slide together: on a phone, all of them at once would push the songs off the screen.
                            Column(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (line in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    choices.filterIndexed { index, _ -> index % 2 == line }.forEach { VibeTile(it, it.vibe.id == selectedId, onSelect) }
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(!open && selected != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            // Remembered so that it can still be drawn on its way out.
            val shown = remember { arrayOfNulls<VibeChoice>(1) }
            if (selected != null) shown[0] = selected
            Box(Modifier.padding(vertical = 8.dp)) { shown[0]?.let { VibeTile(it, true, onSelect, removable = true) } }
        }
    }
}

@Composable
private fun VibeTile(choice: VibeChoice, selected: Boolean, onSelect: (String?) -> Unit, removable: Boolean = false) = FilterTile(
    vibeName(choice.vibe), iconOf(choice.vibe), choice.count, selected, choice.accent,
    onClick = { onSelect(if (selected) null else choice.vibe.id) },
    removeLabel = if (removable) str("likes_vibes_all") else null,
)

/** One choice of a filter: its icon on a cookie that turns once chosen, its name, and how many it leaves. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FilterTile(
    label: String,
    icon: ImageVector,
    count: Int,
    selected: Boolean,
    accent: Int,
    onClick: () -> Unit,
    /** Says that pressing it takes the filter off, and shows a cross. */
    removeLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val tone = toneOf(accent)
    val container by animateColorAsState(if (selected) tone.strong else scheme.surfaceContainerHighest)
    val content by animateColorAsState(if (selected) tone.onStrong else scheme.onSurface)
    val corner by animateDpAsState(if (selected) 16.dp else 26.dp, motion.fastSpatialSpec())
    val turn by animateFloatAsState(if (selected) 40f else 0f, motion.slowSpatialSpec())
    Surface(
        selected = selected,
        onClick = hapticAction(HapticKind.UI, onClick),
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = content,
    ) {
        Row(Modifier.height(52.dp).padding(start = 8.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp).rotate(turn).clip(MaterialShapes.Cookie9Sided.toShape()).background(if (selected) tone.onStrong else tone.soft))
                Icon(icon, contentDescription = null, tint = if (selected) tone.strong else tone.onSoft, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            Text("$count", style = MaterialTheme.typography.labelMedium, color = content.copy(alpha = 0.72f))
            if (removeLabel != null) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Close, contentDescription = removeLabel, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private val WIDE = 600.dp
