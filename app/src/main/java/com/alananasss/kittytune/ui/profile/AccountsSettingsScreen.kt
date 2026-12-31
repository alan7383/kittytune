package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.providers.AudioProviderOrderItem
import com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality
import com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold

@Composable
fun AccountsSettingsScreen(
    currentUser: User?,
    onBackClick: () -> Unit,
    onNavigateToSoundCloud: () -> Unit,
    onNavigateToVk: () -> Unit,
    onNavigateToDiscord: () -> Unit,
    onNavigateToProviderOrder: () -> Unit,
    onNavigateToQobuz: () -> Unit,
    onNavigateToTidal: () -> Unit,
    onNavigateToDeezer: () -> Unit,
    onNavigateToYoutubeMusic: () -> Unit
) {
    val context = LocalContext.current
    val tokenManager = remember { TokenManager(context) }
    val vkTokenManager = remember { com.alananasss.kittytune.data.vk.VkTokenManager(context) }
    val prefs = remember { PlayerPreferences(context) }

    val isGuest = tokenManager.isGuestMode()
    val isScLoggedIn = !isGuest && tokenManager.hasAccessToken()
    val isDiscordLoggedIn = !prefs.getDiscordToken().isNullOrEmpty()
    val isVkLoggedIn = vkTokenManager.isLoggedIn()

    val scSubtitle = if (isScLoggedIn) {
        val name = currentUser?.username
        if (!name.isNullOrBlank()) {
            stringResource(R.string.pref_account_soundcloud_subtitle_connected, name)
        } else {
            stringResource(R.string.account_connected_status)
        }
    } else {
        stringResource(R.string.pref_account_soundcloud_subtitle_guest)
    }

    val vkSubtitle = if (isVkLoggedIn) {
        val name = vkTokenManager.getUser()?.fullName
        if (!name.isNullOrBlank()) {
            stringResource(R.string.pref_account_vk_subtitle_connected, name)
        } else {
            stringResource(R.string.account_connected_status)
        }
    } else {
        stringResource(R.string.pref_account_vk_subtitle_guest)
    }

    val order = prefs.getAudioProviderOrder()
    val disabledProviders = prefs.getDisabledAudioProviders()
    val disabledSuffix = stringResource(R.string.provider_disabled_suffix)
    val orderSummary = order.joinToString(", ") { item ->
        val name = when (item) {
            AudioProviderOrderItem.QOBUZ -> "Qobuz"
            AudioProviderOrderItem.TIDAL -> "TIDAL"
            AudioProviderOrderItem.DEEZER -> "Deezer"
            AudioProviderOrderItem.YOUTUBE_MUSIC -> "YouTube Music"
            AudioProviderOrderItem.SOUNDCLOUD -> "SoundCloud"
        }
        if (item in disabledProviders) "$name $disabledSuffix" else name
    }

    val qobuzQuality = prefs.getQobuzQuality()
    val qobuzSubtitle = when (qobuzQuality) {
        27 -> stringResource(R.string.qobuz_quality_hires_192)
        7 -> stringResource(R.string.qobuz_quality_hires_96)
        6 -> stringResource(R.string.qobuz_quality_cd)
        else -> stringResource(R.string.qobuz_quality_mp3_320)
    }

    val tidalQuality = prefs.getTidalAudioQuality()
    val tidalSubtitle = when (tidalQuality) {
        TidalAudioQuality.AAC_320 -> stringResource(R.string.tidal_quality_aac_320)
        TidalAudioQuality.FLAC -> stringResource(R.string.tidal_quality_flac)
        TidalAudioQuality.HI_RES_LOSSLESS -> stringResource(R.string.tidal_quality_hires)
    }

    val deezerQuality = prefs.getDeezerAudioQuality()
    val deezerSubtitle = when (deezerQuality) {
        DeezerAudioQuality.FLAC_24 -> stringResource(R.string.deezer_quality_flac_hires)
        DeezerAudioQuality.FLAC -> stringResource(R.string.deezer_quality_flac)
        DeezerAudioQuality.MP3_320 -> stringResource(R.string.deezer_quality_mp3_320)
        DeezerAudioQuality.MP3_128 -> stringResource(R.string.deezer_quality_mp3_128)
    }

    var youtubeFallback by remember { mutableStateOf(prefs.getYouTubeFallbackEnabled()) }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_account_soundcloud" to 0,
            "pref_account_vk" to 0,
            "pref_discord" to 0,
            "pref_provider_order" to 1,
            "pref_qobuz" to 1,
            "pref_tidal" to 1,
            "pref_deezer" to 1,
            "pref_youtube_fallback" to 1
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.accounts_screen_title),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 180.dp)
        ) {
            item {
                SettingsGroup(
                    title = stringResource(R.string.accounts_connected_section),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_account_soundcloud_title),
                                subtitle = scSubtitle,
                                iconRes = R.drawable.ic_soundcloud,
                                onClick = onNavigateToSoundCloud,
                                highlightKey = "pref_account_soundcloud"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_account_vk_title),
                                subtitle = vkSubtitle,
                                iconRes = R.drawable.ic_vk,
                                onClick = onNavigateToVk,
                                highlightKey = "pref_account_vk"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.ytm_title),
                                subtitle = if (com.alananasss.kittytune.data.ytmusic.YtmSession.isLoggedIn(context)) {
                                    val ytmName = com.alananasss.kittytune.data.ytmusic.YtmSession.accountName(context)
                                    if (!ytmName.isNullOrBlank()) stringResource(R.string.ytm_subtitle_connected, ytmName)
                                    else stringResource(R.string.account_connected_status)
                                } else {
                                    stringResource(R.string.ytm_subtitle_guest)
                                },
                                iconRes = R.drawable.ic_logo_youtube_music,
                                onClick = onNavigateToYoutubeMusic
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_discord_title),
                                subtitle = if (isDiscordLoggedIn) {
                                    val discordUsername = prefs.getDiscordUsername()
                                    if (!discordUsername.isNullOrEmpty()) {
                                        stringResource(R.string.discord_connected_as, discordUsername)
                                    } else {
                                        stringResource(R.string.discord_connected)
                                    }
                                } else {
                                    stringResource(R.string.discord_not_connected)
                                },
                                iconRes = R.drawable.ic_discord,
                                onClick = onNavigateToDiscord,
                                highlightKey = "pref_discord"
                            )
                        }
                    )
                )
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                SettingsGroup(
                    title = stringResource(R.string.audio_providers_title),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.provider_order),
                                subtitle = orderSummary,
                                icon = Icons.Rounded.SwapVert,
                                onClick = onNavigateToProviderOrder,
                                highlightKey = "pref_provider_order"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.qobuz_integration),
                                subtitle = qobuzSubtitle,
                                iconRes = R.drawable.ic_logo_qobuz,
                                onClick = onNavigateToQobuz,
                                highlightKey = "pref_qobuz"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.tidal_integration),
                                subtitle = tidalSubtitle,
                                iconRes = R.drawable.ic_logo_tidal,
                                onClick = onNavigateToTidal,
                                highlightKey = "pref_tidal"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.deezer_integration),
                                subtitle = deezerSubtitle,
                                iconRes = R.drawable.ic_logo_deezer,
                                onClick = onNavigateToDeezer,
                                highlightKey = "pref_deezer"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_youtube_fallback),
                                subtitle = stringResource(R.string.pref_youtube_fallback_sub),
                                icon = Icons.Rounded.SwapHoriz,
                                hasSwitch = true,
                                switchState = youtubeFallback,
                                onSwitchChange = { youtubeFallback = it; prefs.setYouTubeFallbackEnabled(it) },
                                highlightKey = "pref_youtube_fallback"
                            )
                        }
                    )
                )
            }
        }
    }
}
