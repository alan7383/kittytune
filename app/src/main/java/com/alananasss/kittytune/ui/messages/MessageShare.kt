package com.alananasss.kittytune.ui.messages

import androidx.compose.runtime.mutableStateOf

import com.alananasss.kittytune.data.sharing.ShareLinks

data class ShareInMessage(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val link: String,
    val roundArtwork: Boolean = false,
    val shareable: ShareLinks.Shareable? = null,
)

/**
 * Shared overlay trigger for "Send in a message": opened from Track options, Playlist options,
 * Artist Share, Artist Overflow Menu, etc., and rendered above MainScreen.
 */
object MessageShare {
    val pending = mutableStateOf<ShareInMessage?>(null)

    fun open(item: ShareInMessage) {
        pending.value = item
    }

    /** Closes [item] only: another one may have been opened while it was being sent. */
    fun dismiss(item: ShareInMessage) {
        if (pending.value === item) pending.value = null
    }
}
