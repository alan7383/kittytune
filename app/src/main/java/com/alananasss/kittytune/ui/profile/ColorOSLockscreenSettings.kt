package com.alananasss.kittytune.ui.profile

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.coloros.ColorOSIntegration
import com.alananasss.kittytune.data.coloros.ColorOSLyricsContract
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem

private const val BRIDGE_PAGE = "https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge"

/**
 * What KittyTune gives the ColorOS lock screen. The caller shows it only on a device that has one.
 *
 * Motion artwork is asked for by the Bridge and by nothing else, so its switch comes with it.
 */
@Composable
internal fun ColorOSLockscreenSettings() {
    val context = LocalContext.current
    val settings by remember { ColorOSIntegration.settings(context) }.collectAsState()
    val bridgeInstalled = remember { ColorOSLyricsContract.isBridgeInstalled(context) }

    val items = buildList<@Composable (Shape) -> Unit> {
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(R.string.coloros_lockscreen_lyrics),
                subtitle = stringResource(R.string.coloros_lockscreen_lyrics_desc),
                hasSwitch = true,
                switchState = settings.lockscreenLyrics,
                onSwitchChange = { on -> ColorOSIntegration.update(context) { it.copy(lockscreenLyrics = on) } },
                highlightKey = "pref_coloros_lyrics",
            )
        }
        if (bridgeInstalled) {
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = stringResource(R.string.coloros_motion_artwork),
                    subtitle = stringResource(R.string.coloros_motion_artwork_desc),
                    hasSwitch = true,
                    switchState = settings.motionArtwork,
                    onSwitchChange = { on -> ColorOSIntegration.update(context) { it.copy(motionArtwork = on) } },
                )
            }
        }
        add { shape ->
            SettingsItem(
                shape = shape,
                title = stringResource(
                    if (bridgeInstalled) R.string.coloros_bridge_installed else R.string.coloros_bridge_missing
                ),
                subtitle = stringResource(
                    if (bridgeInstalled) R.string.coloros_bridge_installed_desc else R.string.coloros_bridge_missing_desc
                ),
                onClick = {
                    val open = if (bridgeInstalled) {
                        context.packageManager.getLaunchIntentForPackage(ColorOSLyricsContract.BRIDGE_PACKAGE)
                    } else {
                        null
                    }
                    // The Bridge lets its launcher icon be hidden: its page is the fallback.
                    runCatching { context.startActivity(open ?: Intent(Intent.ACTION_VIEW, BRIDGE_PAGE.toUri())) }
                },
            )
        }
    }
    SettingsGroup(title = stringResource(R.string.coloros_section), items = items)
}
