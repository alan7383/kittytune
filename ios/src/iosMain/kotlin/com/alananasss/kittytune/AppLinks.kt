package com.alananasss.kittytune

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.musicimport.MusicApiAuth
import com.alananasss.kittytune.data.musicimport.MusicImportCoordinator
import com.alananasss.kittytune.data.sharing.ShareLinks
import com.alananasss.kittytune.data.together.TogetherLinks
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL

/** The addresses and files iOS opens KittyTune with, sorted as MainActivity does on Android. */
object AppLinks {
    internal val search = MutableStateFlow<String?>(null)
    internal val together = MutableStateFlow<String?>(null)
    /** Asked by tools/ios/use.sh, to measure the player with nobody reading the screen. */
    internal val player = MutableStateFlow(false)

    fun open(url: NSURL) {
        if (url.fileURL) return play(url)
        val link = url.absoluteString ?: return
        val data = Uri.parse(link)
        TogetherLinks.extractCodeFromUri(data)?.let { together.value = it; return }
        if (data.scheme == "soundcloud" && data.host == "musicapi" && data.path?.startsWith("/auth") == true) {
            data.getQueryParameter("data64")?.let { MusicApiAuth.fromData64(it) }?.let { MusicImportCoordinator.deliverAuth(it) }
            return
        }
        // The end of SoundCloud's payment pages: supporting an artist, buying a track.
        if (data.scheme == "soundcloud" && data.host == "creator-commerce") { KittyTuneApp.instance.playerViewModel.artistSupport.onReturn(link); return }
        if (data.scheme == "soundcloud" && data.host == "paid-download") { KittyTuneApp.instance.playerViewModel.trackSupport.onReturn(link); return }
        data.getQueryParameter("code")?.let { com.alananasss.kittytune.data.AuthFlowManager.setAuthCode(it); return }
        ShareLinks.appUriToUrn(link)?.let { search.value = it; return }
        if (data.host?.lowercase() in ShareLinks.APP_HOSTS) search.value = link
    }

    /** The file belongs to another app, which may take it back: a copy is played. */
    private fun play(url: NSURL) {
        val name = url.lastPathComponent ?: return
        val copy = File(File(KittyTuneApp.instance.cacheDir, "opened").apply { mkdirs() }, name)
        val granted = url.startAccessingSecurityScopedResource()
        copy.delete()
        @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
        val copied = NSFileManager.defaultManager.copyItemAtURL(url, NSURL.fileURLWithPath(copy.path), null)
        if (granted) url.stopAccessingSecurityScopedResource()
        if (!copied) return
        MusicManager.player.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(copy)).setMediaMetadata(MediaMetadata.Builder().setTitle(name.substringBeforeLast('.')).build()).build())
        MusicManager.player.prepare()
        MusicManager.player.play()
    }
}
