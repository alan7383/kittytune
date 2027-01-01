package com.alananasss.kittytune.ui.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.Slider
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.profile.ExpressiveVinylSleevePreview
import com.alananasss.kittytune.ui.theme.GoogleSansRounded
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

data class CustomSpeedButton(val label: String, val value: Float)

/**
 * Configuration activity for the Full Player widget (`MusicWidget`), supporting both Android's
 * launcher configure flow (`EXTRA_APPWIDGET_ID`) and direct customization from Settings -> Widgets.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        }

        val initialDefaults = MusicWidget.loadDefaults(this)

        setContent {
            SoundTuneTheme {
                WidgetConfigScreen(
                    initialDefaults = initialDefaults,
                    onBackClick = { finish() },
                    onConfirm = { enabledEffects, customSpeeds ->
                        saveConfigAndFinish(appWidgetId, enabledEffects, customSpeeds)
                    },
                )
            }
        }
    }

    private fun saveConfigAndFinish(
        appWidgetId: Int,
        enabledEffects: Set<String>,
        customSpeeds: List<CustomSpeedButton>,
    ) {
        val context = this
        val speedString = customSpeeds.joinToString("|") { "${it.label}:${it.value}" }
        val defaults = MusicWidget.MusicWidgetDefaults(
            showBass = enabledEffects.contains("BASS"),
            show8D = enabledEffects.contains("8D"),
            showMuffled = enabledEffects.contains("MUFFLED"),
            showReverb = enabledEffects.contains("REVERB"),
            showPitch = enabledEffects.contains("PITCH"),
            customSpeedsRaw = speedString,
        )
        MusicWidget.saveDefaults(context, defaults)

        lifecycleScope.launch {
            val manager = GlanceAppWidgetManager(context)
            val targetIds: List<GlanceId> = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                listOfNotNull(runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull())
            } else {
                manager.getGlanceIds(MusicWidget::class.java)
            }

            val widget = MusicWidget()
            for (glanceId in targetIds) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    MusicWidget.applyDefaultsToPrefs(prefs, defaults)
                }
                widget.update(context, glanceId)
            }
            MusicWidget.invalidateEffectsCache()
            MusicWidget.update(context)

            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
            }
            finish()
        }
    }
}

private data class FxToggleSpec(
    val key: String,
    val labelRes: Int,
    val shortChipLabel: String?,
    val icon: ImageVector,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun WidgetConfigScreen(
    initialDefaults: MusicWidget.MusicWidgetDefaults = MusicWidget.MusicWidgetDefaults(),
    onBackClick: () -> Unit = {},
    onConfirm: (Set<String>, List<CustomSpeedButton>) -> Unit,
) {
    val context = LocalContext.current
    val enabledEffects = remember {
        mutableStateListOf<String>().apply {
            if (initialDefaults.showBass) add("BASS")
            if (initialDefaults.show8D) add("8D")
            if (initialDefaults.showMuffled) add("MUFFLED")
            if (initialDefaults.showReverb) add("REVERB")
            if (initialDefaults.showPitch) add("PITCH")
        }
    }
    val customSpeeds = remember {
        mutableStateListOf<CustomSpeedButton>().apply {
            MusicWidget.parseSpeedOptions(initialDefaults.customSpeedsRaw).forEach {
                add(CustomSpeedButton(it.label, it.value))
            }
        }
    }
    var showAddSpeedDialog by remember { mutableStateOf(false) }
    val currentTrack by MusicManager.currentTrackFlow.collectAsState()

    val fxSpecs = remember(context) {
        listOf(
            FxToggleSpec("BASS", R.string.effect_bass_boost, context.getString(R.string.effect_bass_boost).take(4), Icons.Rounded.GraphicEq),
            FxToggleSpec("8D", R.string.effect_8d, "8D", Icons.Rounded.SurroundSound),
            FxToggleSpec("MUFFLED", R.string.effect_muffled, context.getString(R.string.effect_muffled).take(4), Icons.Rounded.Headphones),
            FxToggleSpec("REVERB", R.string.effect_reverb, "Verb", Icons.Rounded.AutoAwesome),
            FxToggleSpec("PITCH", R.string.player_pitch, "Pitch", Icons.Rounded.Tune),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsScaffold(
            title = stringResource(R.string.widget_player_desc),
            subtitle = stringResource(R.string.widget_config_subtitle),
            onBackClick = onBackClick,
        ) { padding ->
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "live_preview") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        LivePlayerConfigPreview(
                            track = currentTrack,
                            enabledEffects = enabledEffects,
                            fxSpecs = fxSpecs,
                            customSpeeds = customSpeeds,
                        )
                    }
                }

                item(key = "fx_group") {
                    SettingsGroup(
                        title = stringResource(R.string.player_special_effects),
                        items = fxSpecs.map { spec ->
                            { shape ->
                                val isChecked = enabledEffects.contains(spec.key)
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(spec.labelRes),
                                    icon = spec.icon,
                                    iconShape = MaterialShapes.Cookie9Sided.toShape(),
                                    iconContainerColor = if (isChecked) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    iconTint = if (isChecked) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    hasSwitch = true,
                                    switchState = isChecked,
                                    onSwitchChange = { checked ->
                                        if (checked) {
                                            if (!enabledEffects.contains(spec.key)) enabledEffects.add(spec.key)
                                        } else {
                                            enabledEffects.remove(spec.key)
                                        }
                                    },
                                )
                            }
                        },
                    )
                }

                item(key = "speed_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.player_speed),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = GoogleSansRounded,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        Button(
                            onClick = hapticAction(HapticKind.UI) { showAddSpeedDialog = true },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_create))
                        }
                    }
                }

                if (customSpeeds.isEmpty()) {
                    item(key = "speed_empty") {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(22.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.no_results),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(customSpeeds) { index, speedItem ->
                        Surface(
                            shape = getSettingsShape(customSpeeds.size, index),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(MaterialShapes.SoftBurst.toShape())
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column {
                                        Text(
                                            text = speedItem.label,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Text(
                                            text = "${speedItem.value}x",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = hapticAction(HapticKind.UI) { customSpeeds.removeAt(index) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.btn_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = hapticAction(HapticKind.UI) { onConfirm(enabledEffects.toSet(), customSpeeds) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 28.dp),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.btn_confirm), fontWeight = FontWeight.Bold)
        }
    }

    if (showAddSpeedDialog) {
        AddSpeedDialog(
            onDismiss = { showAddSpeedDialog = false },
            onAdd = { label, value ->
                customSpeeds.add(CustomSpeedButton(label, value))
                showAddSpeedDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun LivePlayerConfigPreview(
    track: Track?,
    enabledEffects: List<String>,
    fxSpecs: List<FxToggleSpec>,
    customSpeeds: List<CustomSpeedButton>,
) {
    val scheme = MaterialTheme.colorScheme
    var isPreviewPlaying by remember { mutableStateOf(true) }
    val playCorner by animateDpAsState(if (isPreviewPlaying) 14.dp else 22.dp, label = "playCorner")
    val trackTitle = track?.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_track)
    val trackArtist = track?.displayArtist?.ifBlank { track.user?.username ?: "" }?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_artist)

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(26.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveVinylSleevePreview(
                        artworkUrl = track?.artworkUrl,
                        title = trackTitle,
                        labelColor = scheme.primary,
                    )

                    Spacer(Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = trackTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = GoogleSansRounded,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = trackArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(MaterialShapes.Cookie9Sided.toShape())
                                    .background(scheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = scheme.onPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_kittytune_logo_tight),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(width = 20.dp, height = 14.dp),
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.SkipPrevious, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Surface(
                                    onClick = { isPreviewPlaying = !isPreviewPlaying },
                                    shape = RoundedCornerShape(playCorner),
                                    color = if (isPreviewPlaying) scheme.primary else scheme.primaryContainer,
                                    modifier = Modifier.size(width = 48.dp, height = 38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isPreviewPlaying) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = if (isPreviewPlaying) scheme.onPrimary else scheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.SkipNext, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        val activeLabels = buildList {
                            fxSpecs.filter { enabledEffects.contains(it.key) }.forEach { spec ->
                                spec.shortChipLabel?.let { add(it to false) }
                            }
                            customSpeeds.take(3).forEach { add(it.label to true) }
                        }
                        if (activeLabels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                activeLabels.take(5).forEach { (label, isSpeed) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSpeed) scheme.tertiaryContainer else scheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (isSpeed) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddSpeedDialog(onDismiss: () -> Unit, onAdd: (String, Float) -> Unit) {
    var label by remember { mutableStateOf("") }
    var speedValue by remember { mutableFloatStateOf(1.2f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_speed),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = GoogleSansRounded,
                    fontWeight = FontWeight.Bold,
                ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.dialog_speed_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.dialog_speed_value_title), style = MaterialTheme.typography.labelLarge)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", speedValue),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Slider(
                    value = speedValue,
                    onValueChange = { speedValue = it },
                    valueRange = 0.5f..2.0f,
                    steps = 29,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("0.5x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    Text("2.0x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = hapticAction(HapticKind.UI) {
                    if (label.isNotBlank()) {
                        val roundedValue = (speedValue * 20).roundToInt() / 20f
                        onAdd(label.trim(), roundedValue)
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.btn_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        },
    )
}
