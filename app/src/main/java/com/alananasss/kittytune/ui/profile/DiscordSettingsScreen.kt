package com.alananasss.kittytune.ui.profile

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.data.PlaybackService
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import com.alananasss.kittytune.data.discord.DiscordRemoteAuthManager
import com.alananasss.kittytune.data.local.DiscordStatusDisplay
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.my.kizzy.rpc.KizzyRPC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.alananasss.kittytune.ui.design.Button
import com.alananasss.kittytune.ui.design.TextButton
import com.alananasss.kittytune.ui.design.AlertDialog
import com.alananasss.kittytune.ui.design.OutlinedTextField
import com.alananasss.kittytune.ui.design.RadioButton
import com.alananasss.kittytune.ui.design.Icon

@Composable
fun DiscordSettingsScreen(
    onBackClick: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    val scope = rememberCoroutineScope()

    var token by remember { mutableStateOf(prefs.getDiscordToken()) }
    var username by remember { mutableStateOf(prefs.getDiscordUsername()) }
    var isEnabled by remember { mutableStateOf(prefs.getDiscordRpcEnabled()) }
    var statusDisplay by remember { mutableStateOf(prefs.getDiscordStatusDisplay()) }
    var anonymousMode by remember { mutableStateOf(prefs.getDiscordPresenceOption(DiscordPresenceOption.ANONYMOUS)) }
    var listenAlongEnabled by remember { mutableStateOf(prefs.getDiscordListenAlongEnabled()) }
    var autoLiveEnabled by remember { mutableStateOf(prefs.getDiscordAutoLiveEnabled()) }
    val isLoggedIn = !token.isNullOrEmpty()
    val listState = rememberLazyListState()
    if (isLoggedIn && isEnabled) {
        AutoScrollToHighlightedItem(
            listState,
            remember {
                DiscordPresenceOption.entries.associate {
                    it.preferenceKey to if (it == DiscordPresenceOption.ANONYMOUS) 0 else 1
                } + ("pref_discord_status_display" to 0)
            },
        )
    }

    var showStatusDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf(token ?: "") }
    var tokenLoading by remember { mutableStateOf(false) }
    var tokenError by remember { mutableStateOf<String?>(null) }

    // Try to resolve username / avatar in background if token exists but username or avatar is missing
    LaunchedEffect(token) {
        if (!token.isNullOrEmpty() && (username.isNullOrEmpty() || prefs.getDiscordAvatarUrl() == null)) {
            val me = DiscordRemoteAuthManager.fetchDiscordMe(token!!)
            if (me != null) {
                if (!me.username.isNullOrEmpty()) {
                    prefs.setDiscordUsername(me.username)
                    username = me.username
                }
                if (!me.avatarUrl.isNullOrBlank()) {
                    prefs.setDiscordAvatarUrl(me.avatarUrl)
                    com.alananasss.kittytune.data.together.Together.discordAvatarUrl = me.avatarUrl
                }
            } else if (username.isNullOrEmpty()) {
                val res = withContext(Dispatchers.IO) { KizzyRPC.getUserInfo(token!!) }
                if (res.isSuccess) {
                    val info = res.getOrNull()
                    val uname = info?.name?.ifBlank { null } ?: info?.username
                    if (!uname.isNullOrEmpty()) {
                        prefs.setDiscordUsername(uname)
                        username = uname
                    }
                }
            }
        }
    }

    if (showTokenDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!tokenLoading) showTokenDialog = false
            },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.discord_manual_token_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.discord_manual_token_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = {
                            tokenInput = it
                            tokenError = null
                        },
                        placeholder = { Text(stringResource(R.string.discord_manual_token_placeholder)) },
                        singleLine = true,
                        isError = tokenError != null,
                        supportingText = tokenError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = hapticAction(HapticKind.UI) {
                        val clean = tokenInput.trim().replace("\"", "")
                        if (clean.isBlank()) {
                            tokenError = context.getString(R.string.discord_manual_token_invalid)
                            return@hapticAction
                        }
                        tokenLoading = true
                        scope.launch {
                            val me = DiscordRemoteAuthManager.fetchDiscordMe(clean)
                            val userInfoResult = if (me == null) {
                                withContext(Dispatchers.IO) {
                                    KizzyRPC.getUserInfo(clean)
                                }
                            } else null
                            tokenLoading = false
                            if (me != null || userInfoResult?.isSuccess == true) {
                                val info = userInfoResult?.getOrNull()
                                val uname = me?.username ?: info?.name?.ifBlank { null } ?: info?.username
                                prefs.setDiscordToken(clean)
                                uname?.let { prefs.setDiscordUsername(it) }
                                prefs.setDiscordAvatarUrl(me?.avatarUrl)
                                com.alananasss.kittytune.data.together.Together.discordAvatarUrl = me?.avatarUrl
                                prefs.setDiscordRpcEnabled(true)
                                token = clean
                                username = uname
                                isEnabled = true
                                context.startService(Intent(context, PlaybackService::class.java).apply {
                                    action = PlaybackService.ACTION_FORCE_UPDATE
                                })
                                showTokenDialog = false
                                Toast.makeText(context, context.getString(R.string.discord_login_success), Toast.LENGTH_SHORT).show()
                            } else {
                                tokenError = context.getString(R.string.discord_manual_token_invalid)
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    enabled = !tokenLoading && tokenInput.isNotBlank()
                ) {
                    if (tokenLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(stringResource(R.string.btn_save))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = hapticAction(HapticKind.UI) { showTokenDialog = false },
                    shapes = ButtonDefaults.shapes(),
                    enabled = !tokenLoading
                ) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showStatusDialog) {
        AlertDialog(
            onDismissRequest = { showStatusDialog = false },
            title = { Text(stringResource(R.string.pref_discord_status_display)) },
            text = {
                Column {
                    StatusDisplayRadioButton(stringResource(R.string.discord_status_activity), DiscordStatusDisplay.ACTIVITY, statusDisplay) {
                        statusDisplay = it; prefs.setDiscordStatusDisplay(it); showStatusDialog = false
                        context.startService(Intent(context, PlaybackService::class.java).apply { action = PlaybackService.ACTION_FORCE_UPDATE })
                    }
                    StatusDisplayRadioButton(stringResource(R.string.discord_status_soundcloud), DiscordStatusDisplay.SOUNDCLOUD, statusDisplay) {
                        statusDisplay = it; prefs.setDiscordStatusDisplay(it); showStatusDialog = false
                        context.startService(Intent(context, PlaybackService::class.java).apply { action = PlaybackService.ACTION_FORCE_UPDATE })
                    }
                    StatusDisplayRadioButton(stringResource(R.string.discord_status_artist), DiscordStatusDisplay.ARTIST, statusDisplay) {
                        statusDisplay = it; prefs.setDiscordStatusDisplay(it); showStatusDialog = false
                        context.startService(Intent(context, PlaybackService::class.java).apply { action = PlaybackService.ACTION_FORCE_UPDATE })
                    }
                    StatusDisplayRadioButton(stringResource(R.string.discord_status_song), DiscordStatusDisplay.SONG, statusDisplay) {
                        statusDisplay = it; prefs.setDiscordStatusDisplay(it); showStatusDialog = false
                        context.startService(Intent(context, PlaybackService::class.java).apply { action = PlaybackService.ACTION_FORCE_UPDATE })
                    }
                }
            },
            confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI) { showStatusDialog = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.btn_cancel)) } }
        )
    }

    SettingsScaffold(
        title = stringResource(R.string.discord_rpc_title),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 180.dp),
        ) {
            item {
                val connectionSubtitle = if (isLoggedIn) {
                    if (!username.isNullOrEmpty()) {
                        stringResource(R.string.discord_connected_as, username!!)
                    } else {
                        stringResource(R.string.discord_token_present)
                    }
                } else {
                    stringResource(R.string.discord_connect_desc)
                }

                SettingsGroup(
                    title = stringResource(R.string.discord_status_header),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = if (isLoggedIn) stringResource(R.string.discord_connected) else stringResource(R.string.discord_not_connected),
                                subtitle = connectionSubtitle,
                                onClick = hapticAction(HapticKind.UI) { if (!isLoggedIn) onNavigateToLogin() }
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.discord_manual_token_title),
                                subtitle = if (isLoggedIn) stringResource(R.string.discord_token_present) else stringResource(R.string.discord_manual_token_desc),
                                onClick = hapticAction(HapticKind.UI) {
                                    tokenInput = token ?: ""
                                    tokenError = null
                                    showTokenDialog = true
                                }
                            )
                        },
                        { shape ->
                            if (isLoggedIn) {
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.discord_logout),
                                    onClick = hapticAction(HapticKind.UI) {
                                        prefs.setDiscordToken(null)
                                        prefs.setDiscordUsername(null)
                                        prefs.setDiscordAvatarUrl(null)
                                        com.alananasss.kittytune.data.together.Together.discordAvatarUrl = null
                                        token = null
                                        username = null
                                        context.startService(Intent(context, PlaybackService::class.java).apply {
                                            action = PlaybackService.ACTION_FORCE_UPDATE
                                        })
                                    }
                                )
                            }
                        }
                    )
                )

                if (isLoggedIn) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        SettingsGroupTitle(stringResource(R.string.discord_options_header))

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val animatedBottomRadius by animateDpAsState(
                                targetValue = if (isEnabled) 4.dp else 24.dp,
                                animationSpec = tween(400),
                                label = "DiscordRpcCornerAnimation"
                            )

                            SettingsItem(
                                shape = RoundedCornerShape(
                                    topStart = 24.dp,
                                    topEnd = 24.dp,
                                    bottomStart = animatedBottomRadius,
                                    bottomEnd = animatedBottomRadius
                                ),
                                title = stringResource(R.string.discord_enable_rpc),
                                subtitle = stringResource(R.string.discord_enable_rpc_desc),
                                hasSwitch = true,
                                switchState = isEnabled,
                                onSwitchChange = {
                                    isEnabled = it
                                    prefs.setDiscordRpcEnabled(it)
                                    context.startService(Intent(context, PlaybackService::class.java).apply {
                                        action = PlaybackService.ACTION_FORCE_UPDATE
                                    })
                                }
                            )

                            AnimatedVisibility(
                                visible = isEnabled,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val subGroupSize = when {
                                        anonymousMode -> 1
                                        listenAlongEnabled -> 6
                                        else -> 4
                                    }
                                    SettingsItem(
                                        shape = getSettingsShape(subGroupSize + 1, 1),
                                        title = stringResource(R.string.discord_presence_anonymous),
                                        subtitle = stringResource(R.string.discord_presence_anonymous_desc),
                                        hasSwitch = true,
                                        switchState = anonymousMode,
                                        highlightKey = DiscordPresenceOption.ANONYMOUS.preferenceKey,
                                        onSwitchChange = {
                                            anonymousMode = it
                                            prefs.setDiscordPresenceOption(DiscordPresenceOption.ANONYMOUS, it)
                                            context.startService(Intent(context, PlaybackService::class.java).apply {
                                                action = PlaybackService.ACTION_FORCE_UPDATE
                                            })
                                        }
                                    )
                                    if (!anonymousMode) {
                                        SettingsItem(
                                            shape = getSettingsShape(subGroupSize + 1, 2),
                                            title = stringResource(R.string.pref_discord_status_display),
                                            subtitle = when (statusDisplay) {
                                                DiscordStatusDisplay.ACTIVITY -> stringResource(R.string.discord_status_activity)
                                                DiscordStatusDisplay.SOUNDCLOUD -> stringResource(R.string.discord_status_soundcloud)
                                                DiscordStatusDisplay.ARTIST -> stringResource(R.string.discord_status_artist)
                                                DiscordStatusDisplay.SONG -> stringResource(R.string.discord_status_song)
                                            },
                                            highlightKey = "pref_discord_status_display",
                                            onClick = hapticAction(HapticKind.UI) { showStatusDialog = true }
                                        )
                                        SettingsItem(
                                            shape = getSettingsShape(subGroupSize + 1, 3),
                                            title = stringResource(R.string.discord_listen_along_title),
                                            subtitle = stringResource(R.string.discord_listen_along_desc),
                                            icon = Icons.Rounded.Headphones,
                                            hasSwitch = true,
                                            switchState = listenAlongEnabled,
                                            onSwitchChange = {
                                                listenAlongEnabled = it
                                                prefs.setDiscordListenAlongEnabled(it)
                                                context.startService(Intent(context, PlaybackService::class.java).apply {
                                                    action = PlaybackService.ACTION_FORCE_UPDATE
                                                })
                                            }
                                        )
                                        SettingsItem(
                                            shape = getSettingsShape(subGroupSize + 1, 4),
                                            title = stringResource(R.string.discord_auto_live_title),
                                            subtitle = stringResource(R.string.discord_auto_live_desc),
                                            icon = Icons.Rounded.Podcasts,
                                            hasSwitch = true,
                                            switchState = autoLiveEnabled,
                                            onSwitchChange = {
                                                autoLiveEnabled = it
                                                prefs.setDiscordAutoLiveEnabled(it)
                                                if (it) {
                                                    listenAlongEnabled = true
                                                    prefs.setDiscordListenAlongEnabled(true)
                                                }
                                                context.startService(Intent(context, PlaybackService::class.java).apply {
                                                    action = PlaybackService.ACTION_FORCE_UPDATE
                                                })
                                            }
                                        )
                                        if (listenAlongEnabled) {
                                            val liveCode = com.alananasss.kittytune.data.together.Together.active.collectAsState().value
                                                ?: com.alananasss.kittytune.data.together.Together.personalLiveCode
                                            SettingsItem(
                                                shape = getSettingsShape(subGroupSize + 1, 5),
                                                title = stringResource(R.string.together_share_link),
                                                subtitle = com.alananasss.kittytune.data.together.TogetherLinks.inviteUrl(liveCode),
                                                icon = Icons.Rounded.Share,
                                                onClick = hapticAction(HapticKind.UI) {
                                                    com.alananasss.kittytune.data.together.TogetherLinks.shareInviteLink(context, liveCode)
                                                }
                                            )
                                            SettingsItem(
                                                shape = getSettingsShape(subGroupSize + 1, 6),
                                                title = stringResource(R.string.together_reset_link),
                                                subtitle = stringResource(
                                                    R.string.together_code,
                                                    com.alananasss.kittytune.data.together.TogetherWire.displayCode(liveCode)
                                                ),
                                                icon = Icons.Rounded.Refresh,
                                                onClick = hapticAction(HapticKind.UI) {
                                                    val fresh = com.alananasss.kittytune.data.together.Together.regeneratePersonalLiveCode()
                                                    com.alananasss.kittytune.data.together.TogetherLinks.copyInviteLink(context, fresh)
                                                    context.startService(Intent(context, PlaybackService::class.java).apply {
                                                        action = PlaybackService.ACTION_FORCE_UPDATE
                                                    })
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (isLoggedIn && isEnabled) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        SettingsGroupTitle(stringResource(R.string.discord_presence_section))
                        DiscordPresenceOptions(prefs, anonymousMode)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscordPresenceOptions(prefs: PlayerPreferences, anonymousMode: Boolean = false) {
    val allOptions = remember {
        DiscordPresenceOption.entries.filter { it != DiscordPresenceOption.ANONYMOUS }
    }
    val values = remember(prefs) {
        mutableStateMapOf<DiscordPresenceOption, Boolean>().apply {
            allOptions.forEach { put(it, prefs.getDiscordPresenceOption(it)) }
        }
    }
    val options = remember(anonymousMode) {
        if (!anonymousMode) allOptions else allOptions.filter {
            it == DiscordPresenceOption.TRACK ||
                it == DiscordPresenceOption.BROWSING ||
                it == DiscordPresenceOption.HIDE_PAUSED ||
                it == DiscordPresenceOption.TIMESTAMPS
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            SettingsItem(
                shape = getSettingsShape(options.size, index),
                title = stringResource(option.title),
                subtitle = stringResource(option.description),
                hasSwitch = true,
                switchState = values.getValue(option),
                onSwitchChange = {
                    values[option] = it
                    prefs.setDiscordPresenceOption(option, it)
                },
                highlightKey = option.preferenceKey,
            )
        }
    }
}

@Composable
fun StatusDisplayRadioButton(text: String, mode: DiscordStatusDisplay, selected: DiscordStatusDisplay, onSelect: (DiscordStatusDisplay) -> Unit) {
    Row(Modifier.fillMaxWidth().hapticClickable { onSelect(mode) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = (mode == selected), onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}
