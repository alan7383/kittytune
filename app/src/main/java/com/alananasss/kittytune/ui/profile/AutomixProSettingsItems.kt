package com.alananasss.kittytune.ui.profile

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.automix.AutomixEngineConfig
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.audio.automix.AutomixModels
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.hapticAction
import kotlin.math.roundToInt

@Composable
private fun AutomixRadioPickerDialog(
    title: String,
    options: List<Triple<Int, String, String>>,
    selectedValue: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var tempSelected by remember(selectedValue) { mutableStateOf(selectedValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (value, optionTitle, optionDesc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { tempSelected = value }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = tempSelected == value,
                            onClick = { tempSelected = value }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = optionTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (optionDesc.isNotBlank()) {
                                Text(
                                    text = optionDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = hapticAction(HapticKind.UI) {
                onConfirm(tempSelected)
                onDismiss()
            }) {
                Text(stringResource(R.string.btn_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = hapticAction(HapticKind.UI) { onDismiss() }) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

@Composable
fun AutomixProSettingsItems(automixEngineMode: Int) {
    val context = LocalContext.current
    remember(context) {
        AutomixEngineConfig.init(context)
        true
    }

    var autopilot by remember { mutableStateOf(AutomixEngineConfig.isAutopilotEnabled()) }
    var stretcherEngine by remember { mutableStateOf(AutomixEngineConfig.getStoredStretcherEngine()) }
    var beatModel by remember { mutableStateOf(AutomixEngineConfig.getBeatModel()) }
    val finalState by AutomixModels.stateOf(AutomixModels.BEAT).collectAsState()
    val smallState by AutomixModels.beatSmallState.collectAsState()
    var aiPlanner by remember { mutableStateOf(AutomixEngineConfig.isAiPlannerEnabled()) }
    var aiKey by remember { mutableStateOf(AutomixEngineConfig.isAiKeyEnabled()) }
    var aiVibe by remember { mutableStateOf(AutomixEngineConfig.isAiVibeEnabled()) }
    var aiStems by remember { mutableStateOf(AutomixEngineConfig.isAiStemsEnabled()) }
    var aiBatterySaver by remember { mutableStateOf(AutomixEngineConfig.isAiBatterySaverEnabled()) }
    var mixCharacter by remember { mutableStateOf(AutomixEngineConfig.getStoredMixCharacter()) }
    var creativeFx by remember { mutableStateOf(AutomixEngineConfig.isStoredCreativeFxEnabled()) }
    var vocalGuard by remember { mutableStateOf(AutomixEngineConfig.getStoredVocalGuardLevel()) }
    var tempoLimit by remember { mutableStateOf(AutomixEngineConfig.getStoredTempoLimitPercent()) }
    var dropEntry by remember { mutableStateOf(AutomixEngineConfig.isStoredDropEntryEnabled()) }
    var vibeWeight by remember { mutableStateOf(AutomixEngineConfig.getStoredVibeWeightPercent()) }
    var overlapBias by remember { mutableStateOf(AutomixEngineConfig.getStoredOverlapBias()) }
    var octaveBpm by remember { mutableStateOf(AutomixEngineConfig.isStoredOctaveBpmMatchAllowed()) }

    var showMixCharacterDialog by remember { mutableStateOf(false) }
    var showVocalGuardDialog by remember { mutableStateOf(false) }
    var showOverlapBiasDialog by remember { mutableStateOf(false) }
    var showTempoLimitDialog by remember { mutableStateOf(false) }
    var showVibeWeightDialog by remember { mutableStateOf(false) }
    var showStretcherDialog by remember { mutableStateOf(false) }
    var showBeatModelDialog by remember { mutableStateOf(false) }

    if (showMixCharacterDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_mix_character_title),
            options = listOf(
                Triple(
                    AutomixEngineConfig.CHARACTER_SMOOTH,
                    stringResource(R.string.automix_mix_character_smooth_title),
                    stringResource(R.string.automix_mix_character_smooth_desc),
                ),
                Triple(
                    AutomixEngineConfig.CHARACTER_BALANCED,
                    stringResource(R.string.automix_mix_character_balanced_title),
                    stringResource(R.string.automix_mix_character_balanced_desc),
                ),
                Triple(
                    AutomixEngineConfig.CHARACTER_CLUB_DJ,
                    stringResource(R.string.automix_mix_character_club_title),
                    stringResource(R.string.automix_mix_character_club_desc),
                ),
            ),
            selectedValue = mixCharacter,
            onConfirm = {
                mixCharacter = it
                AutomixEngineConfig.setMixCharacter(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showMixCharacterDialog = false }
        )
    }

    if (showVocalGuardDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_vocal_guard_title),
            options = listOf(
                Triple(
                    AutomixEngineConfig.VOCAL_GUARD_RELAXED,
                    stringResource(R.string.automix_vocal_guard_relaxed_title),
                    stringResource(R.string.automix_vocal_guard_relaxed_desc),
                ),
                Triple(
                    AutomixEngineConfig.VOCAL_GUARD_STANDARD,
                    stringResource(R.string.automix_vocal_guard_standard_title),
                    stringResource(R.string.automix_vocal_guard_standard_desc),
                ),
                Triple(
                    AutomixEngineConfig.VOCAL_GUARD_STRICT,
                    stringResource(R.string.automix_vocal_guard_strict_title),
                    stringResource(R.string.automix_vocal_guard_strict_desc),
                ),
            ),
            selectedValue = vocalGuard,
            onConfirm = {
                vocalGuard = it
                AutomixEngineConfig.setVocalGuardLevel(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showVocalGuardDialog = false }
        )
    }

    if (showOverlapBiasDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_overlap_bias_title),
            options = listOf(
                Triple(
                    AutomixEngineConfig.OVERLAP_BIAS_SHORTER,
                    stringResource(R.string.automix_overlap_bias_shorter_title),
                    stringResource(R.string.automix_overlap_bias_shorter_desc),
                ),
                Triple(
                    AutomixEngineConfig.OVERLAP_BIAS_AUTO,
                    stringResource(R.string.automix_overlap_bias_auto_title),
                    stringResource(R.string.automix_overlap_bias_auto_desc),
                ),
                Triple(
                    AutomixEngineConfig.OVERLAP_BIAS_LONGER,
                    stringResource(R.string.automix_overlap_bias_longer_title),
                    stringResource(R.string.automix_overlap_bias_longer_desc),
                ),
            ),
            selectedValue = overlapBias,
            onConfirm = {
                overlapBias = it
                AutomixEngineConfig.setOverlapBias(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showOverlapBiasDialog = false }
        )
    }

    if (showTempoLimitDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_tempo_limit_title),
            options = listOf(
                Triple(0, stringResource(R.string.automix_tempo_limit_auto_title), stringResource(R.string.automix_tempo_limit_auto)),
                Triple(4, stringResource(R.string.automix_tempo_limit_fmt, 4), stringResource(R.string.automix_tempo_limit_4_desc)),
                Triple(6, stringResource(R.string.automix_tempo_limit_fmt, 6), stringResource(R.string.automix_tempo_limit_6_desc)),
                Triple(8, stringResource(R.string.automix_tempo_limit_fmt, 8), stringResource(R.string.automix_tempo_limit_8_desc)),
                Triple(12, stringResource(R.string.automix_tempo_limit_fmt, 12), stringResource(R.string.automix_tempo_limit_12_desc)),
                Triple(16, stringResource(R.string.automix_tempo_limit_fmt, 16), stringResource(R.string.automix_tempo_limit_16_desc)),
            ),
            selectedValue = tempoLimit,
            onConfirm = {
                tempoLimit = it
                AutomixEngineConfig.setTempoLimitPercent(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showTempoLimitDialog = false }
        )
    }

    if (showVibeWeightDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_vibe_weight_title),
            options = listOf(
                Triple(0, "0%", stringResource(R.string.automix_vibe_weight_0_desc)),
                Triple(25, "25%", stringResource(R.string.automix_vibe_weight_25_desc)),
                Triple(50, "50%", stringResource(R.string.automix_vibe_weight_50_desc)),
                Triple(75, "75%", stringResource(R.string.automix_vibe_weight_75_desc)),
                Triple(100, "100%", stringResource(R.string.automix_vibe_weight_100_desc)),
            ),
            selectedValue = vibeWeight,
            onConfirm = {
                vibeWeight = it
                AutomixEngineConfig.setVibeWeightPercent(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showVibeWeightDialog = false }
        )
    }

    if (showBeatModelDialog) {
        val finalAvailable = finalState is AutomixModels.State.Ready || AutomixModels.isModelPresent(AutomixModels.BEAT)
        val smallAvailable = smallState is AutomixModels.State.Ready || AutomixModels.isBeatSmallBundled
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_beat_model_title),
            options = listOf(
                Triple(
                    AutomixEngineConfig.BEAT_MODEL_FINAL,
                    stringResource(R.string.automix_beat_model_fp32_title),
                    if (finalAvailable) {
                        stringResource(R.string.automix_beat_model_fp32_desc)
                    } else {
                        stringResource(R.string.automix_beat_model_fp32_download_desc)
                    },
                ),
                Triple(
                    AutomixEngineConfig.BEAT_MODEL_SMALL,
                    stringResource(R.string.automix_beat_model_int8_title),
                    if (smallAvailable) {
                        stringResource(R.string.automix_beat_model_int8_ready_desc)
                    } else {
                        stringResource(R.string.automix_beat_model_int8_download_desc)
                    },
                ),
            ),
            selectedValue = beatModel,
            onConfirm = { chosen ->
                beatModel = chosen
                AutomixEngineConfig.setBeatModel(chosen)
                if (chosen == AutomixEngineConfig.BEAT_MODEL_SMALL && !AutomixModels.isBeatSmallReady) {
                    AutomixModels.download(AutomixModels.BEAT_SMALL)
                    Toast.makeText(
                        context,
                        context.getString(R.string.automix_beat_model_int8_download_toast),
                        Toast.LENGTH_LONG
                    ).show()
                } else if (chosen == AutomixEngineConfig.BEAT_MODEL_FINAL && !AutomixModels.isModelPresent(AutomixModels.BEAT)) {
                    AutomixModels.download(AutomixModels.BEAT)
                    Toast.makeText(
                        context,
                        context.getString(R.string.automix_beat_model_fp32_download_toast),
                        Toast.LENGTH_LONG
                    ).show()
                }
                AutomixManager.clearPlan()
            },
            onDismiss = { showBeatModelDialog = false }
        )
    }

    if (showStretcherDialog) {
        AutomixRadioPickerDialog(
            title = stringResource(R.string.automix_stretcher_title),
            options = listOf(
                Triple(
                    AutomixEngineConfig.STRETCHER_SONIC,
                    stringResource(R.string.automix_stretcher_sonic_title),
                    stringResource(R.string.automix_stretcher_sonic_desc),
                ),
                Triple(
                    AutomixEngineConfig.STRETCHER_SIGNALSMITH,
                    stringResource(R.string.automix_stretcher_signalsmith_title),
                    stringResource(R.string.automix_stretcher_signalsmith_desc),
                ),
            ),
            selectedValue = stretcherEngine,
            onConfirm = {
                stretcherEngine = it
                AutomixEngineConfig.setStretcherEngine(it)
                AutomixManager.clearPlan()
            },
            onDismiss = { showStretcherDialog = false }
        )
    }

    SettingsItem(
        shape = RoundedCornerShape(4.dp),
        title = stringResource(R.string.automix_ai_autopilot_title),
        subtitle = if (autopilot) {
            stringResource(R.string.automix_ai_autopilot_on_desc)
        } else {
            stringResource(R.string.automix_ai_autopilot_off_desc)
        },
        hasSwitch = true,
        switchState = autopilot,
        onSwitchChange = {
            autopilot = it
            AutomixEngineConfig.setAutopilotEnabled(it)
            AutomixManager.clearPlan()
        }
    )

    AnimatedVisibility(
        visible = !autopilot,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SettingsItem(
                shape = RoundedCornerShape(4.dp),
                title = stringResource(R.string.automix_ai_planner_title),
                subtitle = stringResource(R.string.automix_ai_planner_desc),
                hasSwitch = true,
                switchState = aiPlanner,
                onSwitchChange = {
                    aiPlanner = it
                    AutomixEngineConfig.setAiPlannerEnabled(it)
                    AutomixManager.clearPlan()
                }
            )
            if (aiPlanner) {
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_mix_character_title),
                    subtitle = when (mixCharacter) {
                        AutomixEngineConfig.CHARACTER_SMOOTH -> stringResource(R.string.automix_mix_character_smooth_title)
                        AutomixEngineConfig.CHARACTER_CLUB_DJ -> stringResource(R.string.automix_mix_character_club_title)
                        else -> stringResource(R.string.automix_mix_character_balanced_title)
                    },
                    onClick = hapticAction(HapticKind.UI) { showMixCharacterDialog = true }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_creative_fx_title),
                    subtitle = stringResource(R.string.automix_creative_fx_desc),
                    hasSwitch = true,
                    switchState = creativeFx,
                    onSwitchChange = {
                        creativeFx = it
                        AutomixEngineConfig.setCreativeFxEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_vocal_guard_title),
                    subtitle = when (vocalGuard) {
                        AutomixEngineConfig.VOCAL_GUARD_RELAXED -> stringResource(R.string.automix_vocal_guard_relaxed_title)
                        AutomixEngineConfig.VOCAL_GUARD_STRICT -> stringResource(R.string.automix_vocal_guard_strict_title)
                        else -> stringResource(R.string.automix_vocal_guard_standard_title)
                    },
                    onClick = hapticAction(HapticKind.UI) { showVocalGuardDialog = true }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_overlap_bias_title),
                    subtitle = when (overlapBias) {
                        AutomixEngineConfig.OVERLAP_BIAS_SHORTER -> stringResource(R.string.automix_overlap_bias_shorter_title)
                        AutomixEngineConfig.OVERLAP_BIAS_LONGER -> stringResource(R.string.automix_overlap_bias_longer_title)
                        else -> stringResource(R.string.automix_overlap_bias_auto_title)
                    },
                    onClick = hapticAction(HapticKind.UI) { showOverlapBiasDialog = true }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_drop_entry_title),
                    subtitle = stringResource(R.string.automix_drop_entry_desc),
                    hasSwitch = true,
                    switchState = dropEntry,
                    onSwitchChange = {
                        dropEntry = it
                        AutomixEngineConfig.setDropEntryEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
            }

            SettingsItem(
                shape = RoundedCornerShape(4.dp),
                title = stringResource(R.string.automix_tempo_limit_title),
                subtitle = if (tempoLimit <= 0) {
                    stringResource(R.string.automix_tempo_limit_auto)
                } else {
                    stringResource(R.string.automix_tempo_limit_fmt, tempoLimit)
                },
                onClick = hapticAction(HapticKind.UI) { showTempoLimitDialog = true }
            )
            SettingsItem(
                shape = RoundedCornerShape(4.dp),
                title = stringResource(R.string.automix_octave_bpm_title),
                subtitle = stringResource(R.string.automix_octave_bpm_desc),
                hasSwitch = true,
                switchState = octaveBpm,
                onSwitchChange = {
                    octaveBpm = it
                    AutomixEngineConfig.setOctaveBpmMatchAllowed(it)
                    AutomixManager.clearPlan()
                }
            )

            if (automixEngineMode == PlayerPreferences.AUTOMIX_ENGINE_AI_ONNX) {
                val beatModelSubtitle = if (beatModel == AutomixEngineConfig.BEAT_MODEL_SMALL) {
                    when (smallState) {
                        is AutomixModels.State.Ready ->
                            stringResource(R.string.automix_beat_model_int8_title)
                        is AutomixModels.State.Downloading ->
                            stringResource(R.string.automix_beat_model_int8_staging)
                        else ->
                            if (AutomixModels.isBeatSmallReady) {
                                stringResource(R.string.automix_beat_model_int8_title)
                            } else {
                                stringResource(R.string.automix_beat_model_int8_missing)
                            }
                    }
                } else {
                    when (finalState) {
                        is AutomixModels.State.Ready ->
                            stringResource(R.string.automix_beat_model_fp32_title)
                        is AutomixModels.State.Downloading ->
                            stringResource(R.string.automix_beat_model_fp32_staging)
                        else ->
                            if (AutomixModels.isModelPresent(AutomixModels.BEAT)) {
                                stringResource(R.string.automix_beat_model_fp32_title)
                            } else {
                                stringResource(R.string.automix_beat_model_fp32_missing)
                            }
                    }
                }
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_beat_model_title),
                    subtitle = beatModelSubtitle,
                    onClick = hapticAction(HapticKind.UI) { showBeatModelDialog = true }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_stretcher_title),
                    subtitle = if (stretcherEngine == AutomixEngineConfig.STRETCHER_SIGNALSMITH) {
                        stringResource(R.string.automix_stretcher_signalsmith_title)
                    } else {
                        stringResource(R.string.automix_stretcher_sonic_title)
                    },
                    onClick = hapticAction(HapticKind.UI) { showStretcherDialog = true }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_ai_key_title),
                    subtitle = stringResource(R.string.automix_ai_key_desc),
                    hasSwitch = true,
                    switchState = aiKey,
                    onSwitchChange = {
                        aiKey = it
                        AutomixEngineConfig.setAiKeyEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_ai_vibe_title),
                    subtitle = stringResource(R.string.automix_ai_vibe_desc),
                    hasSwitch = true,
                    switchState = aiVibe,
                    onSwitchChange = {
                        aiVibe = it
                        AutomixEngineConfig.setAiVibeEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
                if (aiVibe) {
                    SettingsItem(
                        shape = RoundedCornerShape(4.dp),
                        title = stringResource(R.string.automix_vibe_weight_title),
                        subtitle = stringResource(R.string.automix_vibe_weight_fmt, vibeWeight),
                        onClick = hapticAction(HapticKind.UI) { showVibeWeightDialog = true }
                    )
                }
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_ai_stems_title),
                    subtitle = stringResource(R.string.automix_ai_stems_desc),
                    hasSwitch = true,
                    switchState = aiStems,
                    onSwitchChange = {
                        aiStems = it
                        AutomixEngineConfig.setAiStemsEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
                SettingsItem(
                    shape = RoundedCornerShape(4.dp),
                    title = stringResource(R.string.automix_ai_battery_saver_title),
                    subtitle = stringResource(R.string.automix_ai_battery_saver_desc),
                    hasSwitch = true,
                    switchState = aiBatterySaver,
                    onSwitchChange = {
                        aiBatterySaver = it
                        AutomixEngineConfig.setAiBatterySaverEnabled(it)
                        AutomixManager.clearPlan()
                    }
                )
            }

            SettingsItem(
                shape = RoundedCornerShape(4.dp),
                title = stringResource(R.string.automix_clear_cache_title),
                subtitle = stringResource(R.string.automix_clear_cache_desc),
                onClick = hapticAction(HapticKind.UI) {
                    AutomixManager.clearAllAnalysisCache()
                    Toast.makeText(
                        context,
                        context.getString(R.string.automix_clear_cache_done),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }
}

@Composable
fun AutomixModelsManagerDialog(onDismiss: () -> Unit) {
    var pendingDelete by remember { mutableStateOf<AutomixModels.ModelSpec?>(null) }

    pendingDelete?.let { model ->
        val sizeText = stringResource(R.string.automix_ai_mb_fmt, model.bytes / 1048576.0)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.automix_ai_model_delete_title, model.label)) },
            text = { Text(stringResource(R.string.automix_ai_model_delete_body, model.label, sizeText)) },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    AutomixModels.delete(model)
                    pendingDelete = null
                }) {
                    Text(stringResource(R.string.automix_ai_model_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { pendingDelete = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    val collectedStates = AutomixModels.CATALOG.map { spec ->
        spec to AutomixModels.stateOf(spec).collectAsState().value
    }
    val readyCount = collectedStates.count { (_, st) -> st is AutomixModels.State.Ready }
    val usedBytes = collectedStates
        .filter { (_, st) -> st is AutomixModels.State.Ready }
        .sumOf { (spec, _) -> spec.bytes }
    val anyDownloading = collectedStates.any { (_, st) -> st is AutomixModels.State.Downloading }
    val allReady = readyCount == AutomixModels.CATALOG.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.automix_ai_models_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                for ((spec, state) in collectedStates) {
                    val subtitle = when (state) {
                        is AutomixModels.State.Ready -> stringResource(R.string.automix_ai_model_ready)
                        is AutomixModels.State.Downloading ->
                            stringResource(
                                R.string.automix_ai_model_downloading,
                                (state.progress * 100f).roundToInt()
                            )
                        is AutomixModels.State.Failed -> stringResource(R.string.automix_ai_model_failed)
                        else -> stringResource(R.string.automix_ai_model_missing)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                onClick = hapticAction(HapticKind.UI) {
                                    when (state) {
                                        is AutomixModels.State.Ready -> pendingDelete = spec
                                        is AutomixModels.State.Downloading -> AutomixModels.cancelDownload(spec)
                                        else -> AutomixModels.download(spec)
                                    }
                                }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = spec.label + " · " +
                                    stringResource(R.string.automix_ai_mb_fmt, spec.bytes / 1048576.0),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.automix_ai_models_summary,
                        readyCount,
                        AutomixModels.CATALOG.size,
                        stringResource(R.string.automix_ai_mb_fmt, usedBytes / 1048576.0),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !allReady && !anyDownloading,
                onClick = hapticAction(HapticKind.UI) { AutomixModels.download() }
            ) {
                Text(stringResource(R.string.automix_ai_models_download_all))
            }
        },
        dismissButton = {
            TextButton(onClick = hapticAction(HapticKind.UI) { onDismiss() }) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}
