@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.navigation.Screen
import com.alananasss.kittytune.ui.upload.EditedTrack
import com.alananasss.kittytune.ui.upload.UploadField
import com.alananasss.kittytune.ui.upload.UploadLinks
import com.alananasss.kittytune.ui.upload.UploadPanel
import com.alananasss.kittytune.ui.upload.UploadScreen
import com.alananasss.kittytune.ui.upload.UploadViewModel
import com.alananasss.kittytune.KittyTuneApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.studio.StudioTrack
import com.alananasss.kittytune.data.upload.UploadRepository
import com.alananasss.kittytune.ui.profile.ProfileViewModel
import kotlinx.coroutines.withContext
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.data.network.fetchTracksByIdsMobile
import com.alananasss.kittytune.ui.player.PlayerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

/** The Studio's state outlives its pages, so going to a track and back finds the list where it was. */
private object Studio {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var held: Pair<Long, ArtistStudio>? = null

    fun of(userId: Long): ArtistStudio = held?.takeIf { it.first == userId }?.second
        ?: ArtistStudio(scope, RetrofitClient.create(KittyTuneApp.instance), userId, ::applyChange, ::toldChange) { Toaster.show(str("studio_action_failed")) }.also { held = userId to it }
}

private suspend fun applyChange(track: StudioTrack, change: TrackChange): Boolean = when (change) {
    TrackChange.Delete -> UploadRepository().deleteTrack(track.id.toString()).isSuccess.also { if (it) MusicManager.notifyTrackDeleted(track.id) }
    is TrackChange.Access -> UploadRepository().changeAccess(track.id, change.access.name).isSuccess
    is TrackChange.Details -> UploadRepository().changeDetails(track.id, change.edit::inputFor, withContext(Dispatchers.Default) { change.edit.artworkJpeg }).isSuccess
}

private fun toldChange(change: TrackChange, done: Int, refused: Int) {
    if (done > 0) ProfileViewModel.triggerRefresh()
    Toaster.show(
        when {
            refused > 0 -> str("studio_change_refused", refused)
            change != TrackChange.Delete -> str("studio_tracks_changed", done)
            done == 1 -> str("edit_track_deleted_success")
            else -> str("studio_tracks_deleted", done)
        },
    )
}

// A path segment cannot be empty, so every title carries a mark in front.
internal fun encodeTitle(title: String): String = URLEncoder.encode("-$title", "UTF-8").replace("+", "%20")

internal fun decodeTitle(segment: String): String = runCatching { URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment).removePrefix("-")

private fun playTrack(playerViewModel: PlayerViewModel, id: Long) {
    Studio.scope.launch {
        try {
            playerViewModel.playPlaylist(listOf(RetrofitClient.create(KittyTuneApp.instance).fetchTrackByIdMobile(id) ?: error("no track")))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toaster.show(str("studio_action_failed"))
        }
    }
}

private fun playTracks(playerViewModel: PlayerViewModel, ids: List<Long>, shuffled: Boolean) {
    Studio.scope.launch {
        try {
            // SoundCloud answers in its own order.
            val found = RetrofitClient.create(KittyTuneApp.instance).fetchTracksByIdsMobile(ids).associateBy { it.id }
            val tracks = ids.mapNotNull(found::get).ifEmpty { error("no track") }
            if (shuffled) playerViewModel.playPlaylistShuffled(tracks) else playerViewModel.playPlaylist(tracks, respectShuffle = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toaster.show(str("studio_action_failed"))
        }
    }
}

/** Whether there is an upload to show on the home; asks SoundCloud again each time the home opens. */
@Composable
internal fun hasLatestUpload(playerViewModel: PlayerViewModel): Boolean {
    val userId = playerViewModel.currentUserId
    if (userId <= 0L) return false
    val studio = remember(userId) { Studio.of(userId) }
    LaunchedEffect(studio) { studio.loadHome() }
    return !studio.home?.tracks.isNullOrEmpty()
}

/** Where the Studio and the upload page send a link. */
private fun openUrl(url: String) {
    try {
        KittyTuneApp.instance.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toaster.show(str("error_generic"))
    }
}

private fun shareTrack(playerViewModel: PlayerViewModel, id: Long) {
    Studio.scope.launch {
        try {
            playerViewModel.shareTrack(RetrofitClient.create(KittyTuneApp.instance).fetchTrackByIdMobile(id) ?: error("no track"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toaster.show(str("studio_action_failed"))
        }
    }
}

/** The upload page, or the same page for the track [trackId]. */
@Composable
fun UploadRoute(playerViewModel: PlayerViewModel, navigate: (String) -> Unit, back: () -> Unit, trackId: String? = null) {
    val form = if (trackId == null) UploadViewModel.current() else viewModel<EditedTrack>().form
    UploadScreen(
        form, trackId,
        UploadLinks(
            back = back,
            studio = { navigate("studio") },
            track = { playerViewModel.navigateToTrackDetails(it) },
            share = { shareTrack(playerViewModel, it) },
            login = { navigate(Screen.Login.route) },
            web = ::openUrl,
        ),
        showBack = true,
    )
}

/** Gives a Studio page its state and its ways out. */
@Composable
fun StudioRoute(playerViewModel: PlayerViewModel, navigate: (String) -> Unit, back: () -> Unit, page: @Composable (ArtistStudio, StudioLinks) -> Unit) {
    val userId = playerViewModel.currentUserId
    val studio = remember(userId) { Studio.of(userId) }
    var newPlaylist by remember { mutableStateOf(false) }
    val links = remember(userId) {
        StudioLinks(
            back = back,
            tracks = { navigate("studio_tracks/${it?.name ?: "all"}") },
            insights = { metric, window, trackId, title -> navigate("studio_insights/${metric.name}/${window.name}/$trackId/${encodeTitle(title)}") },
            track = { playerViewModel.navigateToTrackDetails(it) },
            edit = { navigate("edit_track/$it") },
            share = { shareTrack(playerViewModel, it) },
            user = { navigate("profile/$it") },
            message = { navigate("chat/$it") },
            messages = { navigate("conversations") },
            upload = { navigate(Screen.Upload.route) },
            newPlaylist = { newPlaylist = true },
            web = ::openUrl,
            play = { playTrack(playerViewModel, it) },
            playAll = { ids, shuffled -> playTracks(playerViewModel, ids, shuffled) },
        )
    }
    page(studio, links)
    if (newPlaylist) NewPlaylist({ navigate("playlist_detail/$it") }) { newPlaylist = false }
}

@Composable
private fun NewPlaylist(open: (String) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    UploadPanel(str("lib_create_playlist_title"), { if (!creating) onClose() }) {
        UploadField(RoundedCornerShape(24.dp), name, { name = it }, str("lib_create_playlist_hint"))
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = hapticAction(HapticKind.CONFIRM) {
                creating = true
                scope.launch {
                    val id = DownloadManager.createUserPlaylist(name.trim())
                    onClose()
                    open(if (id < 0) "local_playlist:$id" else id.toString())
                }
            },
            enabled = name.isNotBlank() && !creating, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End),
        ) { if (creating) LoadingIndicator(Modifier.size(24.dp)) else Text(str("studio_create"), fontWeight = FontWeight.Bold) }
    }
}
