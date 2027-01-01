@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmCenter
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.getSettingsShape

/** What stands between an alarm and somebody waking up. */
private data class AlarmObstacles(val exact: Boolean, val notifications: Boolean, val fullScreen: Boolean, val quiet: Boolean, val silenced: Boolean) {
    val none get() = !exact && !notifications && !fullScreen && !quiet && !silenced

    companion object {
        fun of(context: Context): AlarmObstacles {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            return AlarmObstacles(
                exact = !AlarmCenter.canRingOnTime(context),
                notifications = !NotificationManagerCompat.from(context).areNotificationsEnabled(),
                fullScreen = Build.VERSION.SDK_INT >= 34 && !notifications.canUseFullScreenIntent(),
                quiet = audio.getStreamVolume(AudioManager.STREAM_ALARM) * 5 < audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                silenced = silencesAlarms(notifications),
            )
        }

        /** "Do not disturb" lets alarms through, except in total silence or when the user took them off its list. */
        private fun silencesAlarms(manager: NotificationManager): Boolean = when (manager.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_NONE -> true
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> Build.VERSION.SDK_INT >= 30 && runCatching {
                manager.consolidatedNotificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
            }.getOrDefault(false)
            else -> false
        }
    }
}

/** The alarms page of the phone. */
@Composable
internal fun AndroidAlarmsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val alarms by AlarmCenter.alarms.collectAsState()
    val snooze by AlarmCenter.snooze.collectAsState()
    val draftSource by AlarmCenter.draftSource.collectAsState()
    val now = rememberMinute()
    var editing by remember { mutableStateOf<MusicAlarm?>(null) }
    var obstacles by remember { mutableStateOf(AlarmObstacles.of(context)) }
    // They are lifted in the system settings: look again on the way back.
    LifecycleResumeEffect(Unit) {
        obstacles = AlarmObstacles.of(context)
        onPauseOrDispose { }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        obstacles = AlarmObstacles.of(context)
        // Refused for good, the system no longer asks: only its settings can change it.
        if (!granted) context.open(Settings.ACTION_APP_NOTIFICATION_SETTINGS) { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
    }

    LaunchedEffect(draftSource) {
        draftSource?.let {
            editing = newAlarm(it)
            AlarmCenter.draftSource.value = null
        }
    }
    val undo = rememberAlarmUndo(AlarmCenter::delete, AlarmCenter::restore)
    val create = { editing = newAlarm(null) }
    val duplicate = { alarm: MusicAlarm -> AlarmCenter.save(alarm.copy(id = System.currentTimeMillis())) }
    val actions = AlarmActions(
        onCreate = create,
        onEdit = { editing = it },
        onToggle = { alarm, on -> AlarmCenter.setEnabled(alarm.id, on) },
        onDuplicate = duplicate,
        onDelete = undo::delete,
        onCancelSnooze = AlarmCenter::cancelSnooze,
    )

    Box(Modifier.fillMaxSize()) {
        SettingsScaffold(str("alarms_title"), onBackClick, subtitle = nextAlarmText(alarms, snooze, now)) { padding ->
            AlarmGrid(
                alarms, snooze, now, actions,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 140.dp),
                warnings = if (alarms.isEmpty() || obstacles.none) null else {
                    {
                        Obstacles(
                            obstacles,
                            onExact = { if (Build.VERSION.SDK_INT >= 31) context.open(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) { data = Uri.parse("package:${context.packageName}") } },
                            onNotifications = {
                                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    context.open(Settings.ACTION_APP_NOTIFICATION_SETTINGS) { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
                                }
                            },
                            onFullScreen = { if (Build.VERSION.SDK_INT >= 34) context.open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) { data = Uri.parse("package:${context.packageName}") } },
                            onVolume = { context.open(Settings.ACTION_SOUND_SETTINGS) {} },
                            onSilenced = { context.open("android.settings.ZEN_MODE_SETTINGS") {} },
                        )
                    }
                },
                notices = { AlarmOptions() },
            )
        }
        SnackbarHost(undo.host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (alarms.isEmpty()) 16.dp else 104.dp))
        if (alarms.isNotEmpty()) {
            MediumExtendedFloatingActionButton(
                text = { Text(str("alarm_new")) },
                // The button does not read its text out.
                icon = { Icon(Icons.Rounded.Add, str("alarm_new")) },
                onClick = create,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            )
        }
    }
    editing?.let { alarm ->
        AlarmSheet(onDismiss = { editing = null }) {
            AlarmEditor(
                alarm = alarm,
                isNew = alarms.none { it.id == alarm.id },
                onSave = { saved, skipUntil ->
                    AlarmCenter.save(saved, skipUntil)
                    editing = null
                    if (Build.VERSION.SDK_INT >= 33 && obstacles.notifications &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                onDismiss = { editing = null },
                onDuplicate = { duplicate(alarm); editing = null },
                onDelete = { undo.delete(alarm); editing = null },
            )
        }
    }
}

/** What goes for every alarm. */
@Composable
private fun AlarmOptions() {
    var announces by remember { mutableStateOf(AlarmCenter.announces) }
    var keys by remember { mutableStateOf(AlarmCenter.volumeKeys) }
    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(2.dp)) {
        SettingsItem(
            shape = getSettingsShape(2, 0), title = str("alarm_upcoming_setting"), subtitle = str("alarm_upcoming_setting_text"), icon = Icons.Rounded.NotificationsActive,
            hasSwitch = true, switchState = announces, onSwitchChange = { announces = it; AlarmCenter.announces = it },
        )
        ChoiceRow(
            getSettingsShape(2, 1), str("alarm_volume_keys"), AlarmCenter.VolumeKeys.entries.map { it.ordinal }, keys.ordinal,
            { index -> str(KEY_LABELS.getValue(AlarmCenter.VolumeKeys.entries[index])) },
        ) { index -> keys = AlarmCenter.VolumeKeys.entries[index]; AlarmCenter.volumeKeys = keys }
    }
}

private val KEY_LABELS = mapOf(
    AlarmCenter.VolumeKeys.VOLUME to "alarm_volume",
    AlarmCenter.VolumeKeys.SNOOZE to "alarm_snooze",
    AlarmCenter.VolumeKeys.STOP to "alarm_stop",
    AlarmCenter.VolumeKeys.NOTHING to "alarm_keys_nothing",
)

@SuppressLint("QueryPermissionsNeeded")
private fun Context.open(action: String, extras: Intent.() -> Unit) {
    runCatching { startActivity(Intent(action).apply(extras)) }
        .onFailure { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
}

@Composable
private fun Obstacles(obstacles: AlarmObstacles, onExact: () -> Unit, onNotifications: () -> Unit, onFullScreen: () -> Unit, onVolume: () -> Unit, onSilenced: () -> Unit) {
    val fix: @Composable (() -> Unit) -> Unit = { action ->
        Button(
            action, shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
        ) { Text(str("alarm_fix")) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (obstacles.exact) AlarmNotice(Icons.Rounded.AlarmOff, str("alarm_perm_exact_title"), str("alarm_perm_exact_text"), warning = true) { fix(onExact) }
        if (obstacles.notifications) AlarmNotice(Icons.Rounded.NotificationsOff, str("alarm_perm_notif_title"), str("alarm_perm_notif_text"), warning = true) { fix(onNotifications) }
        if (obstacles.fullScreen) AlarmNotice(Icons.Rounded.Fullscreen, str("alarm_perm_screen_title"), str("alarm_perm_screen_text"), warning = true) { fix(onFullScreen) }
        if (obstacles.silenced) AlarmNotice(Icons.Rounded.DoNotDisturbOn, str("alarm_dnd_title"), str("alarm_dnd_text"), warning = true) { fix(onSilenced) }
        if (obstacles.quiet) AlarmNotice(Icons.Rounded.VolumeDown, str("alarm_volume_low_title"), str("alarm_volume_low_text"), warning = true) { fix(onVolume) }
    }
}
