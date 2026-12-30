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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

private enum class AutomixPhase { OFF, WAITING, ANALYSING, READY, MIXING }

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AutomixChip(viewModel: PlayerViewModel, contentColor: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val enabled = rememberAutomixEnabled(prefs)
    val isAutomixing by AutomixManager.isAutomixing.collectAsState()
    val beatsLeft by AutomixManager.mixBeatsLeft.collectAsState()
    val liveBadge by AutomixManager.liveMixBadge.collectAsState()
    var open by remember { mutableStateOf(false) }
    if (open) AutomixSheet(viewModel, onDismiss = { open = false })
    if (!enabled) return
    val mixing = isAutomixing
    val spin by animatePlayingAngle(mixing)
    val chipText = when {
        mixing && !liveBadge.isNullOrBlank() -> liveBadge!!
        mixing -> stringResource(R.string.automix_state_mixing)
        beatsLeft != null && beatsLeft!! in 1..16 -> "${stringResource(R.string.automix)} · $beatsLeft"
        else -> stringResource(R.string.automix)
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(contentColor.copy(alpha = if (mixing) 0.20f else 0.12f))
            .clickable { open = true }
            .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(16.dp).graphicsLayer { rotationZ = spin }.clip(MaterialShapes.Cookie6Sided.toShape()).background(contentColor),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            chipText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomixSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        AutomixWindowContent(viewModel)
    }
}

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
    val liveBadge by AutomixManager.liveMixBadge.collectAsState()
    val deckCamelots by AutomixManager.deckCamelotCodes.collectAsState()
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
    val mixing = isAutomixing
    val phase = when {
        !enabled -> AutomixPhase.OFF
        mixing -> AutomixPhase.MIXING
        trigger != null -> AutomixPhase.READY
        info?.status?.startsWith("Analyzing", ignoreCase = true) == true ||
            info?.status?.contains("analysis pending", ignoreCase = true) == true -> AutomixPhase.ANALYSING
        else -> AutomixPhase.WAITING
    }
    val remainingS = trigger?.let { ((it - positionMs) / 1000).coerceAtLeast(0).toInt() }
    val statusText = when (phase) {
        AutomixPhase.OFF -> stringResource(R.string.automix_state_off)
        AutomixPhase.MIXING -> liveBadge ?: stringResource(R.string.automix_state_mixing)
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
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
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
                    val count = when (phase) {
                        AutomixPhase.READY -> (beatsLeft ?: 0).takeIf { it > 0 }?.toString() ?: "${remainingS ?: 0}"
                        AutomixPhase.MIXING -> null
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
                com.alananasss.kittytune.ui.common.SettingsSwitch(
                    checked = enabled,
                    onCheckedChange = { if (com.alananasss.kittytune.data.together.Together.mayChangeAutomix()) prefs.setAutomixEnabled(it) },
                )
            }

            AnimatedVisibility(visible = enabled, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    Box(contentAlignment = Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AutomixDeck(
                                label = stringResource(R.string.automix_deck_now),
                                title = viewModel.uiCurrentTrack?.title,
                                bpm = info?.outBpm,
                                camelot = deckCamelots.first,
                                lit = phase != AutomixPhase.MIXING,
                                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                modifier = Modifier.weight(1f),
                            )
                            AutomixDeck(
                                label = stringResource(R.string.automix_deck_next),
                                title = viewModel.queue.getOrNull(viewModel.currentQueueIndex + 1)?.title,
                                bpm = info?.inBpm,
                                camelot = deckCamelots.second,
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
                com.alananasss.kittytune.ui.common.SettingsSwitch(checked = mixMode, onCheckedChange = { MixModePref.set(it) })
            }

            if (com.alananasss.kittytune.audio.automix.AutomixNative.available) {
                Spacer(Modifier.height(10.dp))
                var prerenderOn by remember {
                    mutableStateOf(com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isSeamPrerenderEnabled())
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Пререндер стыка (C++)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Студийная оффлайн-растяжка и доводка битов без рывков",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    com.alananasss.kittytune.ui.common.SettingsSwitch(
                        checked = prerenderOn,
                        onCheckedChange = { next ->
                            prerenderOn = next
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setSeamPrerenderEnabled(next)
                            com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                var stemMixOn by remember {
                    mutableStateOf(com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isStemMixEnabled())
                }
                val stemsModelState by com.alananasss.kittytune.audio.automix.AutomixModels
                    .stateOf(com.alananasss.kittytune.audio.automix.AutomixModels.STEMS)
                    .collectAsState()
                val stemsReady = stemsModelState is com.alananasss.kittytune.audio.automix.AutomixModels.State.Ready ||
                    com.alananasss.kittytune.audio.automix.AutomixModels.isStemsReady
                val stemSubtitle = when {
                    stemsReady -> "Акапелла или мелодия поверх бита + ритмичное эхо (для близких BPM)"
                    stemsModelState is com.alananasss.kittytune.audio.automix.AutomixModels.State.Downloading -> {
                        val pct = ((stemsModelState as com.alananasss.kittytune.audio.automix.AutomixModels.State.Downloading).progress * 100f).toInt()
                        "Загрузка модели SCNet ($pct%)…"
                    }
                    else -> "Нажмите для загрузки модели SCNet (~12 МБ)"
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Стем-сведение (SCNet)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stemSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    com.alananasss.kittytune.ui.common.SettingsSwitch(
                        checked = stemMixOn,
                        onCheckedChange = { next ->
                            stemMixOn = next
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setStemMixEnabled(next)
                            com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                            if (next && !com.alananasss.kittytune.audio.automix.AutomixModels.isStemsReady) {
                                com.alananasss.kittytune.audio.automix.AutomixModels.download(
                                    com.alananasss.kittytune.audio.automix.AutomixModels.STEMS,
                                )
                            }
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                var harmonicPitchOn by remember {
                    mutableStateOf(com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isHarmonicPitchShiftEnabled())
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Гармонический питч-шифт (±1 пт)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Подтягивает тональность входящего трека при конфликте ключей Camelot",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    com.alananasss.kittytune.ui.common.SettingsSwitch(
                        checked = harmonicPitchOn,
                        onCheckedChange = { next ->
                            harmonicPitchOn = next
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setHarmonicPitchShiftEnabled(next)
                            com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                var chorusDropOn by remember {
                    mutableStateOf(com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isChorusDropModeEnabled())
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "С припева в дроп (DJ-мэшап)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Выход с конца припева в дроп или карман вокала следующего трека",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    com.alananasss.kittytune.ui.common.SettingsSwitch(
                        checked = chorusDropOn,
                        onCheckedChange = { next ->
                            chorusDropOn = next
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setChorusDropModeEnabled(next)
                            com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                var tempoRampOn by remember {
                    mutableStateOf(com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isTempoRampEnabled())
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Адаптивный Tempo Ramp",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Плавный разгон и возврат темпа в пределах лимита BPM (до ±12%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    com.alananasss.kittytune.ui.common.SettingsSwitch(
                        checked = tempoRampOn,
                        onCheckedChange = { next ->
                            tempoRampOn = next
                            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setTempoRampEnabled(next)
                            com.alananasss.kittytune.audio.automix.AutomixManager.clearPlan()
                        },
                    )
                }
            }

            val upcomingCount = (viewModel.queue.size - viewModel.currentQueueIndex - 1).coerceAtLeast(0)
            if (upcomingCount >= 2) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.primaryContainer)
                        .clickable { viewModel.reorderUpcomingAsDjSet() }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Выстроить DJ-сет (BPM + Camelot)",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onPrimaryContainer,
                        )
                        Text(
                            "Пересобрать $upcomingCount треков в очереди по темпу, тональности и энергии",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            val stressState by com.alananasss.kittytune.audio.automix.AutomixStressRunner.status.collectAsState()
            val stressOrder by com.alananasss.kittytune.audio.automix.AutomixStressRunner.orderMode.collectAsState()
            var stressLogKb by remember(stressState.processed, stressState.isRunning) {
                mutableLongStateOf(com.alananasss.kittytune.utils.AppLogManager.stressLogSizeBytes(context) / 1024L)
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Стресс-тест очереди (в фоне)",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (stressState.lastLine.isNotBlank()) stressState.lastLine
                    else "Прогон стыков без лимита лога (файл: ${stressLogKb} КБ)",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.alananasss.kittytune.audio.automix.AutomixStressRunner.OrderMode.entries.forEach { mode ->
                        val selected = stressOrder == mode
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) scheme.primary else scheme.surfaceContainerHighest)
                                .clickable(enabled = !stressState.isRunning) {
                                    viewModel.setAutomixStressOrderMode(mode)
                                }
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val liveActive = stressState.mode == com.alananasss.kittytune.audio.automix.AutomixStressRunner.Mode.LIVE_JUMP
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (liveActive) scheme.errorContainer else scheme.secondaryContainer)
                            .clickable {
                                if (liveActive) viewModel.stopAutomixStressTest()
                                else viewModel.startAutomixLiveStressTest()
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (liveActive) "Стоп (живой)" else "Живой (~120/ч)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (liveActive) scheme.onErrorContainer else scheme.onSecondaryContainer,
                            maxLines = 1,
                        )
                    }
                    val batchActive = stressState.mode == com.alananasss.kittytune.audio.automix.AutomixStressRunner.Mode.BATCH_PLANS
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (batchActive) scheme.errorContainer else scheme.secondaryContainer)
                            .clickable {
                                if (batchActive) viewModel.stopAutomixStressTest()
                                else viewModel.startAutomixBatchStressTest()
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (batchActive) "Стоп (планы)" else "Быстрый (1к/ч)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (batchActive) scheme.onErrorContainer else scheme.onSecondaryContainer,
                            maxLines = 1,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.primaryContainer)
                            .clickable {
                                com.alananasss.kittytune.utils.AppLogManager.shareStressLog(context)
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Скинуть полный лог (${stressLogKb} КБ)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceContainerHighest)
                            .clickable {
                                com.alananasss.kittytune.utils.AppLogManager.clearStressLog(context)
                                stressLogKb = 0L
                            }
                            .padding(vertical = 10.dp, horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Очистить",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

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

private fun camelotColor(code: String): Color {
    val hour = code.dropLast(1).toIntOrNull() ?: return Color(0xFF9E9E9E)
    return Color.hsv(((hour - 1) * 30f + 150f) % 360f, 0.45f, 0.95f)
}

