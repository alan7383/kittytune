package com.alananasss.kittytune.ui.messages

import androidx.compose.material.icons.rounded.Block
import com.alananasss.kittytune.ui.common.BlockedAccountsDialog
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.account.AccountSwitch
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.ui.account.AccountSettingsState
import com.alananasss.kittytune.ui.account.MessagesFromAnyoneItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem

@Composable
internal fun MessagesSettingsCard(onOpenProfile: (Long) -> Unit, modifier: Modifier = Modifier) {
    var showBlocked by remember { mutableStateOf(false) }
    if (showBlocked) BlockedAccountsDialog(onOpenProfile) { showBlocked = false }
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val scope = rememberCoroutineScope()
    val account = remember {
        AccountSettingsState(
            scope,
            read = { MessagesRepository.allowsMessagesFromAnyone()?.let { mapOf(AccountSwitch.MESSAGES to it) }.orEmpty() },
            write = { _, on -> on.takeIf { MessagesRepository.setAllowsMessagesFromAnyone(on) } },
            refused = { com.alananasss.kittytune.core.Toaster.show(com.alananasss.kittytune.core.str("scacc_save_failed")) },
        ).also { it.open(prefs.getCachedUserId()) }
    }
    val notify by prefs.messageNotificationsFlow().collectAsState(initial = prefs.getMessageNotificationsEnabled())
    val preview by prefs.messageNotificationPreviewFlow().collectAsState(initial = prefs.getMessageNotificationPreview())
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) prefs.setMessageNotificationsEnabled(true)
    }

    Column(modifier.fillMaxWidth()) {
        SettingsGroup(
            items = listOf(
                { shape -> MessagesFromAnyoneItem(shape, account) },
                { shape ->
                    SettingsItem(
                        shape = shape,
                        title = com.alananasss.kittytune.ui.common.blockedAccountsTitle(),
                        subtitle = stringResource(R.string.blocked_accounts_sub),
                        icon = Icons.Rounded.Block,
                        onClick = { showBlocked = true },
                    )
                },
                { shape ->
                    SettingsItem(
                        shape = shape,
                        title = stringResource(R.string.messages_setting_notify),
                        subtitle = stringResource(R.string.messages_setting_notify_sub),
                        icon = Icons.Rounded.Notifications,
                        hasSwitch = true,
                        switchState = notify,
                        onSwitchChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                prefs.setMessageNotificationsEnabled(enabled)
                            }
                        },
                    )
                },
                { shape ->
                    SettingsItem(
                        shape = shape,
                        title = stringResource(R.string.messages_setting_preview),
                        subtitle = stringResource(R.string.messages_setting_preview_sub),
                        icon = Icons.Rounded.Visibility,
                        hasSwitch = true,
                        switchState = preview,
                        enabled = notify,
                        onSwitchChange = { prefs.setMessageNotificationPreview(it) },
                    )
                },
            ),
        )
    }
}
