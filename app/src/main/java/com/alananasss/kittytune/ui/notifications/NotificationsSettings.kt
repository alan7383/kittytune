@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.notifications

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Recommend
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.notifications.ActivityFilter
import com.alananasss.kittytune.data.notifications.NotificationPreference
import com.alananasss.kittytune.data.notifications.NotificationsRepository
import com.alananasss.kittytune.data.notifications.ReleaseCheckJob
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import kotlinx.coroutines.launch

private fun prefIcon(key: String): ImageVector = when (key) {
    "likes" -> Icons.Rounded.Favorite
    "reposts" -> Icons.Rounded.Repeat
    "follows" -> Icons.Rounded.PersonAdd
    "comments" -> Icons.AutoMirrored.Rounded.Comment
    "messages" -> Icons.Rounded.Forum
    "newContent" -> Icons.Rounded.NewReleases
    "recommendations" -> Icons.Rounded.Recommend
    "productUpdates" -> Icons.Rounded.Update
    "surveys" -> Icons.Rounded.Poll
    "tips" -> Icons.Rounded.Lightbulb
    else -> Icons.Rounded.Campaign
}

@StringRes
private fun prefLabelRes(key: String): Int = when (key) {
    "likes" -> R.string.notifications_pref_likes
    "reposts" -> R.string.notifications_pref_reposts
    "follows" -> R.string.notifications_pref_follows
    "comments" -> R.string.notifications_pref_comments
    "messages" -> R.string.notifications_pref_messages
    "newContent" -> R.string.notifications_pref_newContent
    "recommendations" -> R.string.notifications_pref_recommendations
    "productUpdates" -> R.string.notifications_pref_productUpdates
    "surveys" -> R.string.notifications_pref_surveys
    "tips" -> R.string.notifications_pref_tips
    else -> R.string.notifications_pref_newsletters
}

@Composable
internal fun NotificationsSettings(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val scope = rememberCoroutineScope()
    val notify by prefs.activityNotificationsFlow().collectAsState(initial = prefs.getActivityNotificationsEnabled())
    var releases by remember { mutableStateOf(prefs.getReleaseNotificationsEnabled()) }
    val kinds by prefs.activityNotificationKindsFlow().collectAsState(initial = prefs.getActivityNotificationKinds())
    var remote by remember { mutableStateOf<List<NotificationPreference>?>(null) }
    LaunchedEffect(Unit) { remote = NotificationsRepository.preferences() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            prefs.setActivityNotificationsEnabled(true)
            ReleaseCheckJob.arrange(context)
        }
    }

    fun setRemote(key: String, mail: Boolean? = null, mobile: Boolean? = null) {
        val before = remote ?: return
        val after = before.map { if (it.key == key) it.copy(mail = mail ?: it.mail, mobile = mobile ?: it.mobile) else it }
        remote = after
        scope.launch { if (!NotificationsRepository.savePreferences(after)) remote = before }
    }

    val kindRows = listOf(
        Triple(ActivityFilter.LIKE, Icons.Rounded.Favorite, R.string.notifications_filter_likes),
        Triple(ActivityFilter.REPOST, Icons.Rounded.Repeat, R.string.notifications_filter_reposts),
        Triple(ActivityFilter.FOLLOW, Icons.Rounded.PersonAdd, R.string.notifications_filter_follows),
        Triple(ActivityFilter.COMMENT, Icons.AutoMirrored.Rounded.Comment, R.string.notifications_filter_comments),
        Triple(ActivityFilter.REACTION, Icons.Rounded.EmojiEmotions, R.string.notifications_filter_reactions),
    )

    Column(modifier.fillMaxWidth()) {
        SettingsGroup(
            title = stringResource(R.string.notifications_settings_computer),
            items = buildList<@Composable (Shape) -> Unit> {
                add { shape ->
                    SettingsItem(
                        shape = shape,
                        title = stringResource(R.string.notifications_setting_system),
                        subtitle = stringResource(R.string.notifications_setting_system_sub),
                        icon = Icons.Rounded.Notifications,
                        hasSwitch = true,
                        switchState = notify,
                        onSwitchChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                prefs.setActivityNotificationsEnabled(enabled)
                                ReleaseCheckJob.arrange(context)
                            }
                        },
                    )
                }
                add { shape ->
                    SettingsItem(
                        shape = shape,
                        title = stringResource(R.string.notifications_filter_releases),
                        subtitle = stringResource(R.string.notifications_filter_releases_sub),
                        icon = Icons.Rounded.NewReleases,
                        hasSwitch = true,
                        enabled = notify,
                        switchState = releases,
                        onSwitchChange = { on ->
                            releases = on
                            prefs.setReleaseNotificationsEnabled(on)
                            ReleaseCheckJob.arrange(context)
                        },
                    )
                }
                kindRows.forEach { (f, icon, labelRes) ->
                    add { shape ->
                        SettingsItem(
                            shape = shape,
                            title = stringResource(labelRes),
                            icon = icon,
                            hasSwitch = true,
                            enabled = notify,
                            switchState = f.name in kinds,
                            onSwitchChange = { on ->
                                prefs.setActivityNotificationKinds(if (on) kinds + f.name else kinds - f.name)
                            },
                        )
                    }
                }
            },
        )
        val loaded = remote
        if (loaded != null) {
            val mail = loaded.filter { it.mail != null }
            if (mail.isNotEmpty()) {
                SettingsGroup(
                    title = stringResource(R.string.notifications_settings_mail),
                    items = mail.map { p ->
                        { shape: Shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(prefLabelRes(p.key)),
                                icon = prefIcon(p.key),
                                hasSwitch = true,
                                switchState = p.mail == true,
                                onSwitchChange = { setRemote(p.key, mail = it) },
                            )
                        }
                    },
                )
            }
            val mobile = loaded.filter { it.mobile != null }
            if (mobile.isNotEmpty()) {
                SettingsGroup(
                    title = stringResource(R.string.notifications_settings_phone),
                    items = mobile.map { p ->
                        { shape: Shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(prefLabelRes(p.key)),
                                icon = prefIcon(p.key),
                                hasSwitch = true,
                                switchState = p.mobile == true,
                                onSwitchChange = { setRemote(p.key, mobile = it) },
                            )
                        }
                    },
                )
            }
        }
    }
}
