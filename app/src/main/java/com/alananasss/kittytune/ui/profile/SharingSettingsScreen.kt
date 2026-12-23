package com.alananasss.kittytune.ui.profile

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.TouchApp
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
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.share.ShareLink

/**
 * Settings › Sharing › Share links: how Share builds a SoundCloud link (the choices the official app
 * makes on every share, here left to the user), and opening soundcloud.com links in KittyTune.
 */
@Composable
fun SharingSettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    var shorten by remember { mutableStateOf(ShareLink.shorten(app)) }
    var attachName by remember { mutableStateOf(ShareLink.attachName(app)) }
    var withText by remember { mutableStateOf(ShareLink.withText(app)) }
    var askEachTime by remember { mutableStateOf(ShareLink.askEachTime(app)) }
    val signedIn = remember { !TokenManager(app).isGuestMode() }
    val username = remember { PlayerPreferences(app).getCachedUsername() }
    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "share_link_shorten" to 0,
            "share_link_attach_name" to 0,
            "share_link_with_text" to 0,
            "share_link_ask" to 0,
            "pref_open_soundcloud_links" to 1,
        ),
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_sharing_links),
        subtitle = stringResource(R.string.settings_sharing_links_sub),
        onBackClick = onBackClick,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(top = innerPadding.calculateTopPadding())
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 180.dp, top = 16.dp),
        ) {
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_sharing_links),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.share_link_shorten),
                                subtitle = stringResource(R.string.share_link_shorten_desc),
                                icon = Icons.Rounded.Link,
                                hasSwitch = true,
                                switchState = shorten,
                                onSwitchChange = { shorten = it; ShareLink.setShorten(app, it) },
                                highlightKey = "share_link_shorten",
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.share_link_attach_name),
                                subtitle = if (signedIn) {
                                    stringResource(R.string.share_link_attach_name_desc, username ?: stringResource(R.string.me_artist))
                                } else {
                                    stringResource(R.string.share_link_attach_name_guest)
                                },
                                icon = Icons.Rounded.Badge,
                                hasSwitch = true,
                                switchState = attachName && signedIn,
                                onSwitchChange = { attachName = it; ShareLink.setAttachName(app, it) },
                                enabled = signedIn,
                                highlightKey = "share_link_attach_name",
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.share_link_with_text),
                                subtitle = stringResource(R.string.share_link_with_text_desc),
                                icon = Icons.AutoMirrored.Rounded.Notes,
                                hasSwitch = true,
                                switchState = withText,
                                onSwitchChange = { withText = it; ShareLink.setWithText(app, it) },
                                highlightKey = "share_link_with_text",
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.share_link_ask),
                                subtitle = stringResource(R.string.share_link_ask_desc),
                                icon = Icons.Rounded.TouchApp,
                                hasSwitch = true,
                                switchState = askEachTime,
                                onSwitchChange = { askEachTime = it; ShareLink.setAskEachTime(app, it) },
                                highlightKey = "share_link_ask",
                            )
                        },
                    ),
                )
            }
            item {
                SettingsGroup(
                    title = stringResource(R.string.pref_open_soundcloud_links),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_open_soundcloud_links),
                                subtitle = stringResource(R.string.pref_open_soundcloud_links_sub),
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                onClick = hapticAction(HapticKind.UI) {
                                    // A third-party app cannot verify soundcloud.com, so Android 12+ asks the
                                    // user to allow the links in the app's "Open by default" page.
                                    val action = if (Build.VERSION.SDK_INT >= 31) {
                                        Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
                                    } else {
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                                    }
                                    val intent = Intent(action, Uri.parse("package:${context.packageName}"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(intent) }
                                },
                                highlightKey = "pref_open_soundcloud_links",
                            )
                        },
                    ),
                )
            }
        }
    }
}
