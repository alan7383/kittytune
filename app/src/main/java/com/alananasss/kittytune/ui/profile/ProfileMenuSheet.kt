    package com.alananasss.kittytune.ui.profile

    import androidx.compose.foundation.background
    import androidx.compose.foundation.clickable
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.rememberScrollState
    import androidx.compose.foundation.verticalScroll
    import androidx.compose.foundation.shape.CircleShape
    import androidx.compose.foundation.shape.RoundedCornerShape
    import androidx.compose.material.icons.Icons
    import androidx.compose.material.icons.automirrored.rounded.Logout
    import androidx.compose.material.icons.rounded.Celebration
    import androidx.compose.material.icons.rounded.BarChart
    import androidx.compose.material.icons.rounded.EmojiEvents
    import androidx.compose.material.icons.rounded.Pets
    import androidx.compose.material.icons.rounded.Settings
    import androidx.compose.material3.*
    import androidx.compose.runtime.Composable
    import androidx.compose.ui.Alignment
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.draw.clip
    import androidx.compose.ui.graphics.vector.ImageVector
    import androidx.compose.ui.res.stringResource
    import androidx.compose.ui.text.font.FontWeight
    import androidx.compose.ui.text.style.TextOverflow
    import androidx.compose.ui.unit.dp
    import com.alananasss.kittytune.R
    import com.alananasss.kittytune.ui.common.HapticKind
    import com.alananasss.kittytune.ui.common.hapticAction
    import com.alananasss.kittytune.ui.common.hapticClickable
    import com.alananasss.kittytune.domain.User

    @Composable
    fun ProfileMenuSheet(
        user: User?,
        isGuest: Boolean,
        onDismiss: () -> Unit,
        onViewProfile: () -> Unit,
        onAchievementsClick: () -> Unit,
        onListeningStatsClick: () -> Unit,
        onKittyPetClick: () -> Unit = {},
        onYearlyPlaybackClick: () -> Unit = {},
        onSettingsClick: () -> Unit,
        onLogoutClick: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(stringResource(id = R.string.app_name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(Modifier.height(16.dp))

            // Profile card — tapping avatar or name opens the profile, logout button lives inside
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!isGuest) Modifier.hapticClickable { onDismiss(); onViewProfile() }
                        else Modifier
                    )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (user?.avatarUrl != null && !isGuest) {
                            ArtistAvatar(
                                avatarUrl = user.avatarUrl,
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isGuest) "G" else user?.username?.take(1)?.uppercase() ?: "U",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Spacer(Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isGuest) stringResource(R.string.guest_user) else user?.username ?: stringResource(R.string.unknown_user),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isGuest) stringResource(R.string.profile_menu_guest_desc) else "${user?.followersCount ?: 0} ${stringResource(R.string.profile_followers)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Logout button lives here — adaptive red that fits the current theme
                        if (!isGuest) {
                            IconButton(onClick = hapticAction(HapticKind.UI) { onDismiss(); onLogoutClick() }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = stringResource(R.string.profile_menu_logout),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        } else {
                            // Guest: show login button instead
                            TextButton(onClick = hapticAction(HapticKind.UI) { onDismiss(); onLogoutClick() }) {
                                Text(stringResource(R.string.profile_menu_login))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    MenuRowItem(
                        icon = Icons.Rounded.EmojiEvents,
                        label = stringResource(R.string.profile_menu_achievements),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onAchievementsClick() }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.surface, thickness = 1.dp)

                    MenuRowItem(
                        icon = Icons.Rounded.BarChart,
                        label = stringResource(R.string.profile_menu_listening_stats),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onListeningStatsClick() }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.surface, thickness = 1.dp)

                    MenuRowItem(
                        icon = Icons.Rounded.Pets,
                        label = stringResource(R.string.pet_settings_title),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onKittyPetClick() }
                    )

                    if (!isGuest) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surface, thickness = 1.dp)

                        MenuRowItem(
                            icon = Icons.Rounded.Celebration,
                            label = stringResource(R.string.yearly_playback_menu_title),
                            onClick = hapticAction(HapticKind.UI) { onDismiss(); onYearlyPlaybackClick() }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.surface, thickness = 1.dp)

                    MenuRowItem(
                        icon = Icons.Rounded.Settings,
                        label = stringResource(R.string.profile_menu_settings),
                        onClick = hapticAction(HapticKind.UI) { onDismiss(); onSettingsClick() }
                    )
                }
            }
        }
    }

    @Composable
    fun MenuRowItem(
        icon: ImageVector,
        label: String,
        onClick: () -> Unit,
        isNew: Boolean = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hapticClickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.Medium
            )
            if (isNew) {
                Badge(containerColor = MaterialTheme.colorScheme.primary) { Text(stringResource(R.string.profile_menu_badge_new)) }
            }
        }
    }
