@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable

@Composable
fun ProfileMenuSheet(
    user: User?,
    isGuest: Boolean,
    onDismiss: () -> Unit,
    onViewProfile: () -> Unit,
    onAchievementsClick: () -> Unit,
    onListeningStatsClick: () -> Unit,
    onAlarmsClick: () -> Unit,
    onKittyPetClick: () -> Unit = {},
    onYearlyPlaybackClick: () -> Unit = {},
    onMessagesClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onLogoutClick: () -> Unit
) {
    val unreadMessages by com.alananasss.kittytune.data.messages.MessagesRepository.unreadCount.collectAsState()
    val unreadNotifs by com.alananasss.kittytune.data.notifications.NotificationsRepository.unreadCount.collectAsState()
    val avatarShape = MaterialShapes.Cookie12Sided.toShape()

    val menuItems = buildList<@Composable (Shape) -> Unit> {
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.profile_menu_achievements),
                icon = Icons.Rounded.EmojiEvents,
                compact = true,
                onClick = { onDismiss(); onAchievementsClick() }
            )
        }
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.profile_menu_listening_stats),
                icon = Icons.Rounded.BarChart,
                compact = true,
                onClick = { onDismiss(); onListeningStatsClick() }
            )
        }
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.alarms_title),
                icon = Icons.Rounded.Alarm,
                compact = true,
                onClick = { onDismiss(); onAlarmsClick() }
            )
        }
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.pet_settings_title),
                icon = Icons.Rounded.Pets,
                compact = true,
                onClick = { onDismiss(); onKittyPetClick() }
            )
        }
        if (!isGuest) {
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = stringResource(R.string.messages_title),
                    icon = Icons.Rounded.Forum,
                    compact = true,
                    trailingContent = if (unreadMessages > 0) {
                        {
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text(if (unreadMessages > 99) "99+" else unreadMessages.toString())
                            }
                        }
                    } else null,
                    onClick = { onDismiss(); onMessagesClick() }
                )
            }
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = stringResource(R.string.profile_menu_notifications),
                    icon = Icons.Rounded.Notifications,
                    compact = true,
                    trailingContent = if (unreadNotifs > 0) {
                        {
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text(if (unreadNotifs > 99) "99+" else unreadNotifs.toString())
                            }
                        }
                    } else null,
                    onClick = { onDismiss(); onNotificationsClick() }
                )
            }
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = stringResource(R.string.yearly_playback_menu_title),
                    icon = Icons.Rounded.Celebration,
                    compact = true,
                    onClick = { onDismiss(); onYearlyPlaybackClick() }
                )
            }
        }
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.profile_menu_settings),
                icon = Icons.Rounded.Settings,
                compact = true,
                onClick = { onDismiss(); onSettingsClick() }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(14.dp))

        // Profile card — tapping opens the profile; logout / login action stays inside
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .then(
                    if (!isGuest) Modifier.hapticClickable { onDismiss(); onViewProfile() }
                    else Modifier
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (user?.avatarUrl != null && !isGuest) {
                    ArtistAvatar(
                        avatarUrl = user.avatarUrl,
                        modifier = Modifier.size(46.dp).clip(avatarShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(avatarShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isGuest) "G" else user?.username?.take(1)?.uppercase() ?: "U",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isGuest) stringResource(R.string.guest_user) else user?.username ?: stringResource(R.string.unknown_user),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isGuest) stringResource(R.string.profile_menu_guest_desc) else "${user?.followersCount ?: 0} ${stringResource(R.string.profile_followers)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!isGuest) {
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onLogoutClick() },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(R.string.profile_menu_logout),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onLogoutClick() }
                    ) {
                        Text(stringResource(R.string.profile_menu_login))
                    }
                }
            }
        }

        SettingsGroup(items = menuItems)
    }
}
