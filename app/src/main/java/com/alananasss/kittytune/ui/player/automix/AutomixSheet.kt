package com.alananasss.kittytune.ui.player.automix

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.mix.MixModePref
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.player.PlayerViewModel
import kotlinx.coroutines.delay

/** What Automix is doing, read from the manager. */
private enum class AutomixPhase { OFF, WAITING, ANALYSING, READY, MIXING }

/** Whether Automix is on, kept up to date with the setting. */
@Composable
private fun rememberAutomixEnabled(prefs: PlayerPreferences): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(prefs.getAutomixEnabled()) }
    DisposableEffect(context) {
        val sp = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PlayerPreferences.KEY_AUTOMIX_ENABLED) on = prefs.getAutomixEnabled()
        }
        sp.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return on
}

/**
 * Automix on the player (desktop tester's list, 75). It replaces the developer HUD that sat over the player: a small
 * pill, there while Automix is on, that says what it is doing and opens [AutomixSheet].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AutomixChip(viewModel: PlayerViewModel, contentColor: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val enabled = rememberAutomixEnabled(prefs)
    val isAutomixing by AutomixManager.isAutomixing.collectAsState()
    val beatsLeft by AutomixManager.mixBeatsLeft.collectAsState()
    var open by remember { mutableStateOf(false) }
    if (open) AutomixSheet(viewModel, onDismiss = { open = false })
    if (!enabled) return
    val mixing = isAutomixing || (beatsLeft ?: 0) > 0
    val spin by animatePlayingAngle(mixing)
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(contentColor.copy(alpha = 0.12f))
            .clickable { open = true }
            .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(16.dp).graphicsLayer { rotationZ = spin }.clip(MaterialShapes.Cookie6Sided.toShape()).background(contentColor),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (mixing) stringResource(R.string.automix_state_mixing) else stringResource(R.string.automix),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}

/** The Automix sheet: what it is doing, the two decks, the countdown, the transition style, Mix mode. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomixSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        AutomixWindowContent(viewModel)
    }
}

/** A quarter turn every two seconds while [running], easing to a stop where it is. */
@Composable
private fun animatePlayingAngle(running: Boolean): androidx.compose.runtime.State<Float> {
    val angle = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(running) {
        if (running) {
            while (true) angle.animateTo(angle.value + 90f, tween(2000, easing = androidx.compose.animation.core.LinearEasing))
        } else {
            angle.animateTo(((angle.value / 60f).toInt() + 1) * 60f, spring(dampingRatio = 0.6f, stiffness = 120f))
        }
    }
    return angle.asState()
}

/**
 * The Automix window: a large expressive shape that says what Automix is doing, the two decks, the countdown, the
 * transition style, and Mix mode on your own playlists.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutomixWindowContent(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val enabled = rememberAutomixEnabled(prefs)
    val showDetails = remember(enabled) { prefs.getAutomixDebugOverlayEnabled() }
    val dbg by AutomixManager.automixDebugInfo.collectAsState()
    val isAutomixing by AutomixManager.isAutomixing.collectAsState()
    val beatsLeft by AutomixManager.mixBeatsLeft.collectAsState()
    val mixMode by MixModePref.enabled.collectAsState()
    val scheme = MaterialTheme.colorScheme

    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(enabled, dbg?.triggerTimeMs) {
        while (enabled && dbg?.triggerTimeMs != null) {
            positionMs = viewModel.uiCurrentPosition
            delay(250)
        }
    }
    val info = dbg
    val trigger = info?.triggerTimeMs
    val mixing = isAutomixing || (beatsLeft ?: 0) > 0
    val phase = when {
        !enabled -> AutomixPhase.OFF
        mixing -> AutomixPhase.MIXING
        trigger != null -> AutomixPhase.READY
        info?.status?.startsWith("Analyzing", ignoreCase = true) == true -> AutomixPhase.ANALYSING
        else -> AutomixPhase.WAITING
    }
    val remainingS = trigger?.let { ((it - positionMs) / 1000).coerceAtLeast(0).toInt() }
    val statusText = when (phase) {
        AutomixPhase.OFF -> stringResource(R.string.automix_state_off)
        AutomixPhase.MIXING -> stringResource(R.string.automix_state_mixing)
        AutomixPhase.READY -> stringResource(R.string.automix_state_ready, remainingS ?: 0)
        AutomixPhase.ANALYSING -> stringResource(R.string.automix_state_analyzing)
        AutomixPhase.WAITING -> stringResource(R.string.automix_state_waiting)
    }
    val heroColor by animateColorAsState(
        when (phase) {
            AutomixPhase.OFF -> scheme.surfaceContainerHighest
            AutomixPhase.MIXING -> scheme.tertiaryContainer
            AutomixPhase.READY -> scheme.primaryContainer
            else -> scheme.secondaryContainer
        },
        label = "automixHero",
    )
    val heroContent by animateColorAsState(
        when (phase) {
            AutomixPhase.OFF -> scheme.onSurfaceVariant
            AutomixPhase.MIXING -> scheme.onTertiaryContainer
            AutomixPhase.READY -> scheme.onPrimaryContainer
            else -> scheme.onSecondaryContainer
        },
        label = "automixHeroContent",
    )
    val spin by animatePlayingAngle(phase == AutomixPhase.MIXING || phase == AutomixPhase.ANALYSING)

    run {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            // The hero: a big shape that changes with the phase, the title, the switch.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    val shape = when (phase) {
                        AutomixPhase.OFF -> MaterialShapes.Circle
                        AutomixPhase.WAITING -> MaterialShapes.Cookie9Sided
                        AutomixPhase.ANALYSING -> MaterialShapes.SoftBurst
                        AutomixPhase.READY -> MaterialShapes.Sunny
                        AutomixPhase.MIXING -> MaterialShapes.Cookie12Sided
                    }
                    Box(
                        Modifier
                            .size(64.dp)
                            .graphicsLayer { rotationZ = spin }
                            .clip(shape.toShape())
                            .background(heroColor),
                    )
                    // The seconds left before the transition, the beats left during it, the mark otherwise.
                    val count = when (phase) {
                        AutomixPhase.READY -> "${remainingS ?: 0}"
                        AutomixPhase.MIXING -> (beatsLeft ?: 0).takeIf { it > 0 }?.toString()
                        else -> null
                    }
                    if (count != null) {
                        Text(count, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = heroContent)
                    } else {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = heroContent, modifier = Modifier.size(28.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.automix), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(statusText, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { if (com.alananasss.kittytune.data.together.Together.mayChangeAutomix()) prefs.setAutomixEnabled(it) },
                    thumbContent = if (enabled) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }

            AnimatedVisibility(visible = enabled, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    // The two decks, joined like a connected button group, the arrow on the seam.
                    Box(contentAlignment = Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AutomixDeck(
                                label = stringResource(R.string.automix_deck_now),
                                title = viewModel.uiCurrentTrack?.title,
                                bpm = info?.outBpm,
                                camelot = null,
                                lit = phase != AutomixPhase.MIXING,
                                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                modifier = Modifier.weight(1f),
                            )
                            AutomixDeck(
                                label = stringResource(R.string.automix_deck_next),
                                title = viewModel.queue.getOrNull(viewModel.currentQueueIndex + 1)?.title,
                                bpm = info?.inBpm,
                                camelot = null,
                                lit = phase == AutomixPhase.MIXING,
                                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                                modifier = Modifier.weight(1f),
                                alignEnd = true,
                            )
                        }
                        Box(
                            Modifier.size(32.dp).clip(MaterialShapes.Cookie4Sided.toShape()).background(scheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
                        }
                    }

                    if (phase == AutomixPhase.READY || phase == AutomixPhase.MIXING) {
                        Spacer(Modifier.height(16.dp))
                        val progress by animateFloatAsState(
                            if (phase == AutomixPhase.MIXING) 1f else 1f - ((remainingS ?: 30).coerceAtMost(30) / 30f),
                            label = "automixCountdown",
                        )
                        if (phase == AutomixPhase.MIXING) {
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().height(10.dp), color = scheme.tertiary)
                        } else {
                            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(10.dp), color = scheme.primary)
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.automix_style), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    var override by remember { mutableStateOf(AutomixManager.transitionStyleOverride) }
                    val selected = override ?: MixTransitionStyle.AUTO
                    val pick: (MixTransitionStyle) -> Unit = { style ->
                        val next = style.takeUnless { it == MixTransitionStyle.AUTO }
                        AutomixManager.setTransitionStyleOverride(next)
                        override = next
                    }
                    MixTransitionStyle.entries.chunked(4).forEach { row ->
                        ExpressiveConnectedButtonGroup(
                            options = row,
                            selectedOption = selected.takeIf { it in row },
                            onOptionSelected = pick,
                            fillMaxWidth = true,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            uncheckedContainerColor = scheme.surfaceContainerHighest,
                            labelProvider = { Text(it.title, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) },
                        )
                    }

                    if (showDetails && info != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            listOfNotNull(
                                info.status.takeIf { it.isNotBlank() },
                                info.outConfidence?.let { "out %.0f%%".format(it * 100f) },
                                info.inConfidence?.let { "in %.0f%%".format(it * 100f) },
                                info.overlapMs?.let { "overlap %.1fs".format(it / 1000f) },
                                info.tempoRatio?.takeIf { it != 1f }?.let { "tempo ×%.3f".format(it) },
                                info.pitchRatio?.takeIf { it != 1f }?.let { "pitch ×%.3f".format(it) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            // Mix mode on your own playlists, on a tonal row of its own.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mix_mode_setting), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.mix_mode_setting_desc), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = mixMode, onCheckedChange = { MixModePref.set(it) })
            }
        }
    }
}

/** One side of the transition: what it is, its tempo and its Camelot key in the wheel's colour. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutomixDeck(
    label: String,
    title: String?,
    bpm: Float?,
    camelot: String?,
    lit: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (lit) scheme.secondaryContainer else scheme.surfaceContainerHighest, label = "deck")
    val content by animateColorAsState(if (lit) scheme.onSecondaryContainer else scheme.onSurface, label = "deckContent")
    Column(
        modifier
            .clip(shape)
            .background(container)
            .padding(start = if (alignEnd) 26.dp else 16.dp, end = if (alignEnd) 16.dp else 26.dp, top = 14.dp, bottom = 14.dp),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = content.copy(alpha = 0.7f))
        Spacer(Modifier.height(2.dp))
        Text(title ?: "—", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(bpm?.let { "%.0f".format(it) } ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = content)
            Text(" BPM", style = MaterialTheme.typography.labelMedium, color = content.copy(alpha = 0.7f))
            if (camelot != null) {
                Spacer(Modifier.width(8.dp))
                val wheel = camelotColor(camelot)
                Box(
                    Modifier.clip(MaterialShapes.Pill.toShape()).background(wheel).padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(camelot, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, color = Color.Black.copy(alpha = 0.8f))
                }
            }
        }
    }
}

/** The Camelot wheel's colours: one hue per hour, 1 to 12. */
private fun camelotColor(code: String): Color {
    val hour = code.dropLast(1).toIntOrNull() ?: return Color(0xFF9E9E9E)
    return Color.hsv(((hour - 1) * 30f + 150f) % 360f, 0.45f, 0.95f)
}

