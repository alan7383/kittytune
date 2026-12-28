package com.alananasss.kittytune.ui.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.home.ChartRepository
import com.alananasss.kittytune.ui.player.ConfirmCommentAction
import com.alananasss.kittytune.ui.player.missingMusicUrl

/** Says what SoundCloud's form is for before opening it: the menu's few words cannot. */
@Composable
internal fun MissingMusicDialog(artistId: Long, artistName: String?, onClose: () -> Unit) {
    val links = LocalUriHandler.current
    val context = LocalContext.current
    ConfirmCommentAction(
        icon = Icons.Rounded.LibraryMusic,
        title = stringResource(R.string.missing_music_title),
        text = stringResource(R.string.missing_music_msg, artistName.orEmpty()),
        action = stringResource(R.string.missing_music_action),
        onConfirm = { runCatching { links.openUri(missingMusicUrl(artistId, artistName, ChartRepository.DeviceRegion.code(context))) } },
        onClose = onClose,
        danger = false,
    )
}
