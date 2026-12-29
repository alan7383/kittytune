package com.alananasss.kittytune.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.account.AccountSwitch
import com.alananasss.kittytune.ui.common.BlockedAccountsDialog
import com.alananasss.kittytune.ui.common.blockedAccountsTitle
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem

private class SwitchRow(val switch: AccountSwitch, val title: Int, val subtitle: Int, val icon: ImageVector)

private val visibility = listOf(
    SwitchRow(AccountSwitch.FAN, R.string.scacc_fan, R.string.scacc_fan_sub, Icons.Rounded.EmojiEvents),
    SwitchRow(AccountSwitch.ARTIST_FANS, R.string.scacc_artist_fans, R.string.scacc_artist_fans_sub, Icons.Rounded.Groups),
    SwitchRow(AccountSwitch.ACTIVITIES, R.string.scacc_activities, R.string.scacc_activities_sub, Icons.Rounded.Favorite),
)
private val contact = listOf(
    SwitchRow(AccountSwitch.MESSAGES, R.string.messages_setting_anyone, R.string.messages_setting_anyone_sub, Icons.Rounded.Lock),
)

/** Everything SoundCloud's own app lets change about the account: who sees what, and who can write. */
@Composable
internal fun AccountPrivacyGroups(settings: AccountSettingsState, onOpenProfile: (Long) -> Unit, onOpenNotifications: () -> Unit) {
    var showBlocked by remember { mutableStateOf(false) }
    if (showBlocked) BlockedAccountsDialog(onOpenProfile) { showBlocked = false }
    fun rows(of: List<SwitchRow>): List<@Composable (Shape) -> Unit> = of.map { row -> { shape -> AccountSwitchItem(shape, row, settings) } }

    if (settings.incomplete) SettingsGroup(items = listOf { shape ->
        SettingsItem(shape = shape, title = stringResource(R.string.scacc_load_failed), subtitle = stringResource(R.string.scacc_load_failed_sub), icon = Icons.Rounded.CloudOff, onClick = settings::load)
    })
    SettingsGroup(title = stringResource(R.string.scacc_group_visibility), items = rows(visibility))
    SettingsGroup(title = stringResource(R.string.scacc_group_contact), items = rows(contact) + listOf<@Composable (Shape) -> Unit>(
        { shape ->
            SettingsItem(
                shape = shape,
                title = blockedAccountsTitle(),
                subtitle = stringResource(R.string.blocked_accounts_sub),
                icon = Icons.Rounded.Block,
                onClick = { showBlocked = true },
            )
        },
        { shape ->
            SettingsItem(shape = shape, title = stringResource(R.string.notifications_title), subtitle = stringResource(R.string.scacc_notifications_sub), icon = Icons.Rounded.Notifications, onClick = onOpenNotifications)
        },
    ))
}

/** Who can write, alone, for the messages page. */
@Composable
internal fun MessagesFromAnyoneItem(shape: Shape, settings: AccountSettingsState) = AccountSwitchItem(shape, contact.first(), settings)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountSwitchItem(shape: Shape, row: SwitchRow, settings: AccountSettingsState) {
    val value = settings.values[row.switch]
    SettingsItem(
        shape = shape,
        title = stringResource(row.title),
        subtitle = stringResource(row.subtitle),
        icon = row.icon,
        // Until it is known, a switch would show a guess and then jump.
        hasSwitch = value != null || !settings.loading,
        switchState = value == true,
        enabled = value != null || settings.loading,
        trailingContent = if (value == null && settings.loading) ({
            Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
        }) else null,
        onSwitchChange = { settings.set(row.switch, it) },
    )
}

/** Deleting the account cannot be undone, so the name has to be typed: no stray click gets there. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DeleteAccountDialog(username: String, deleting: Boolean, onDelete: () -> Unit, onClose: () -> Unit, subscribed: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!deleting) onClose() },
        modifier = Modifier.widthIn(max = 400.dp),
        icon = {
            Box(Modifier.size(72.dp).background(colors.errorContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = colors.onErrorContainer, modifier = Modifier.size(32.dp))
            }
        },
        title = { Text(stringResource(R.string.scacc_delete_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.scacc_delete_msg), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.scacc_delete_here), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (subscribed) Text(stringResource(R.string.scacc_delete_subscribed), style = MaterialTheme.typography.bodyMedium, color = colors.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    enabled = !deleting,
                    singleLine = true,
                    label = { Text(stringResource(R.string.scacc_delete_type, username)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onDelete,
                    enabled = !deleting && username.isNotBlank() && typed.trim() == username.trim(),
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { if (deleting) LoadingIndicator(Modifier.size(24.dp)) else Text(stringResource(R.string.scacc_delete_action), style = MaterialTheme.typography.titleMedium) }
                FilledTonalButton(onClick = onClose, enabled = !deleting, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.titleMedium)
                }
            }
        },
        shape = RoundedCornerShape(32.dp),
        containerColor = colors.surfaceContainerHigh,
    )
}
