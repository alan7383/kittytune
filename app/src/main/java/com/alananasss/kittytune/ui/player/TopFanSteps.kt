package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.followed
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.domain.AvatarUpdateRequest
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** What SoundCloud asks of a listener before it lists them among an artist's top fans, done from here. */
class TopFanSteps(
    private val scope: CoroutineScope,
    private val api: SoundCloudApi,
    private val onMe: (User) -> Unit,
    private val onFailed: () -> Unit,
) {
    var following by mutableStateOf(false)
        private set
    var sendingPicture by mutableStateOf(false)
        private set

    fun follow(artist: User) {
        if (following || artist.id <= 0L) return
        following = true
        attempt(onEnd = { following = false }) {
            check(api.followUser(artist.id).followed(artist.username))
            // Said at once: SoundCloud's own list can take a moment to have it.
            DownloadManager.saveArtist(artist)
        }
    }

    fun setPicture(picture: Bitmap) {
        if (sendingPicture) return
        sendingPicture = true
        attempt(onEnd = { sendingPicture = false }) {
            val data = withContext(Dispatchers.Default) {
                val jpeg = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP)
            }
            check(api.updateAvatar(AvatarUpdateRequest(imageData = data)).isSuccessful)
            onMe(api.getMePreferMobile())
        }
    }

    private fun attempt(onEnd: () -> Unit, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onFailed()
            } finally {
                onEnd()
            }
        }
    }
}
