@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.profile.AvatarCropDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Following the artist, liking the track, having a picture: what it takes to be listed, each one click away. */
@Composable
internal fun TopFanStepsRow(vm: PlayerViewModel, track: Track) {
    val artist = track.user?.id?.takeIf { it > 0L } ?: return
    val me = vm.currentUser
    // An artist is not a fan of their own.
    if (artist == vm.currentUserId) return
    val steps = vm.topFanSteps
    // From the followed artists the app keeps in step with SoundCloud. Asking about one of them is refused after a few
    // times, which looked like not following them. Null until it is read.
    LaunchedEffect(artist) { DownloadManager.refreshFollowings() }
    val follows by remember(artist) { DownloadManager.isArtistSavedFlow(artist).map { it != null } }.collectAsState(initial = null as Boolean?)
    val likes by LikeRepository.likedTrackIds.collectAsState()
    val liked = track.id in likes
    val scope = rememberCoroutineScope()
    var toCrop by remember { mutableStateOf<Bitmap?>(null) }
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            toCrop = withContext(Dispatchers.IO) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 2048).coerceAtLeast(1))
                    } else context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
                }.getOrNull()
            }
            if (toCrop == null) Toast.makeText(context, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }
    TopFanStepButtons(
        follows = follows,
        following = steps.following,
        liked = liked,
        // Nothing to say about the picture until the account is known.
        hasPicture = me == null || !me.avatarUrl.isDefaultAvatar(),
        sendingPicture = steps.sendingPicture,
        onFollow = { track.user?.let(steps::follow) },
        onLike = { vm.toggleTrackLike(track) },
        onPicture = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
    toCrop?.let { picture ->
        AvatarCropDialog(
            bitmap = picture,
            username = me?.username.orEmpty(),
            onDismiss = { toCrop = null },
            onSave = { toCrop = null; steps.setPicture(it) },
        )
    }
}

@Composable
internal fun TopFanStepButtons(
    follows: Boolean?,
    following: Boolean,
    liked: Boolean,
    hasPicture: Boolean,
    sendingPicture: Boolean,
    onFollow: () -> Unit,
    onLike: () -> Unit,
    onPicture: () -> Unit,
) {
    val ready = follows == true && liked && hasPicture
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(if (ready) R.string.top_fans_ready else R.string.top_fans_rule),
            style = MaterialTheme.typography.labelLarge,
            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (!ready) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Step(stringResource(R.string.top_fans_step_follow), Icons.Rounded.PersonAdd, done = follows == true, busy = follows == null || following, onFollow)
            Step(stringResource(R.string.top_fans_step_like), Icons.Rounded.Favorite, done = liked, busy = false, onLike)
            Step(stringResource(R.string.top_fans_step_picture), Icons.Rounded.AddAPhoto, done = hasPicture, busy = sendingPicture, onPicture)
        }
    }
}

@Composable
private fun RowScope.Step(label: String, icon: ImageVector, done: Boolean, busy: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = hapticAction(HapticKind.UI, onClick),
        enabled = !done && !busy,
        shapes = ButtonDefaults.shapes(shape = MaterialTheme.shapes.largeIncreased, pressedShape = MaterialTheme.shapes.small),
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = if (done) scheme.secondaryContainer else scheme.surfaceContainerHighest,
            disabledContentColor = if (done) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 84.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (busy) LoadingIndicator(Modifier.size(24.dp), color = scheme.onSurfaceVariant)
                else Icon(if (done) Icons.Rounded.Check else icon, contentDescription = null)
            }
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
