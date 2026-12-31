package com.alananasss.kittytune.ui.profile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.Slider

/** The app's font and its icon. */
@Composable
fun AppearanceSettingsScreen(
    onNavigateToAppIconSettings: () -> Unit,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var customFontEnabled by remember { mutableStateOf(prefs.getCustomFontEnabled()) }
    var pixelTheme by remember { mutableStateOf(prefs.getPixelTheme()) }
    var appIcon by remember { mutableStateOf(prefs.getAppIconId()) }
    var showFontConfigDialog by remember { mutableStateOf(false) }

    if (showFontConfigDialog) {
        var wght by remember { mutableFloatStateOf(prefs.getFontWght().toFloat()) }
        var wdth by remember { mutableFloatStateOf(prefs.getFontWdth()) }
        var slnt by remember { mutableFloatStateOf(prefs.getFontSlnt()) }
        var rond by remember { mutableFloatStateOf(prefs.getFontRond()) }
        var grad by remember { mutableFloatStateOf(prefs.getFontGrad()) }
        var opsz by remember { mutableFloatStateOf(prefs.getFontOpsz()) }

        fun applyPreset(pWght: Float, pWdth: Float, pSlnt: Float, pRond: Float, pGrad: Float, pOpsz: Float) {
            wght = pWght; prefs.setFontWght(pWght.toInt())
            wdth = pWdth; prefs.setFontWdth(pWdth)
            slnt = pSlnt; prefs.setFontSlnt(pSlnt)
            rond = pRond; prefs.setFontRond(pRond)
            grad = pGrad; prefs.setFontGrad(pGrad)
            opsz = pOpsz; prefs.setFontOpsz(pOpsz)
        }

        AlertDialog(
            onDismissRequest = { showFontConfigDialog = false },
            title = { Text(stringResource(R.string.dialog_font_settings_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(400f, 100f, 0f, 0f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_default)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(600f, 100f, 0f, 100f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_rounded)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(250f, 105f, 0f, 0f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_elegant)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(900f, 110f, 0f, 50f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_chunky)) }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_weight, wght.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = wght,
                            onValueChange = { wght = it; prefs.setFontWght(it.toInt()) },
                            valueRange = 100f..1000f,
                            steps = 18
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_width, wdth.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = wdth,
                            onValueChange = { wdth = it; prefs.setFontWdth(it) },
                            valueRange = 25f..151f
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_slant, slnt.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = slnt,
                            onValueChange = { slnt = it; prefs.setFontSlnt(it) },
                            valueRange = -10f..0f
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_roundness, rond.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = rond,
                            onValueChange = { rond = it; prefs.setFontRond(it) },
                            valueRange = 0f..100f
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { showFontConfigDialog = false }) {
                    Text(stringResource(R.string.btn_close))
                }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { applyPreset(400f, 100f, 0f, 0f, 0f, 14f) }) {
                    Text(stringResource(R.string.btn_reset))
                }
            }
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_font_custom" to 0,
            "pref_font_variations" to 0,
            "pref_pixel_theme" to 0,
            "pref_app_icon" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_display),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 180.dp)
        ) {
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_page_display),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_font_custom_title),
                                subtitle = stringResource(R.string.pref_font_custom_subtitle),
                                icon = Icons.Rounded.TextFields,
                                hasSwitch = true,
                                switchState = customFontEnabled,
                                onSwitchChange = {
                                    customFontEnabled = it
                                    prefs.setCustomFontEnabled(it)
                                },
                                highlightKey = "pref_font_custom"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_font_variations_title),
                                subtitle = stringResource(R.string.pref_font_variations_subtitle),
                                icon = Icons.Rounded.Tune,
                                onClick = hapticAction(HapticKind.UI) { showFontConfigDialog = true },
                                highlightKey = "pref_font_variations"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_pixel_theme_title),
                                subtitle = stringResource(R.string.pref_pixel_theme_sub),
                                icon = Icons.Rounded.GridOn,
                                hasSwitch = true,
                                switchState = pixelTheme,
                                onSwitchChange = { pixelTheme = it; prefs.setPixelTheme(it) },
                                highlightKey = "pref_pixel_theme"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_app_icon_title),
                                subtitle = stringResource(R.string.pref_app_icon_subtitle),
                                trailingText = getAppIconDisplayName(context, appIcon),
                                icon = Icons.Rounded.Apps,
                                onClick = onNavigateToAppIconSettings,
                                highlightKey = "pref_app_icon"
                            )
                        }
                    }
                )
            }
        }
    }
}

fun restartApp(context: Context) {
    com.alananasss.kittytune.utils.LocaleUtils.applyAppLanguage(context)
    com.alananasss.kittytune.ui.common.LauncherShortcuts.publish(context)
    com.alananasss.kittytune.data.network.RetrofitClient.resetClient()
    val activity = context.findActivity()
    if (activity != null) {
        val intent = Intent(activity, activity.javaClass)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(intent)
        activity.finish()
    } else {
        val packageManager = context.packageManager
        val intent = packageManager.getLaunchIntentForPackage(context.packageName)
        val componentName = intent?.component
        val mainIntent = Intent.makeRestartActivityTask(componentName)
        context.startActivity(mainIntent)
        Runtime.getRuntime().exit(0)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
