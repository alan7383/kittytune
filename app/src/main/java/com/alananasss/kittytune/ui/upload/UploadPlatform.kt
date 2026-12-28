@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.alananasss.kittytune.ui.upload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/*
 * What the upload page needs from the phone: choosing files, reading them, playing the preview, and sheets.
 * The rest of the page is the same as on a computer.
 */

/** What the mini player and the navigation bar cover at the end of a page. */
internal val PAGE_BOTTOM = 180.dp

internal typealias Picture = Bitmap

/** Large enough for SoundCloud's covers, small enough for a phone's memory. */
private const val MAX_PICTURE = 2048

internal fun decodePicture(file: File): Picture? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            // Software, for a hardware bitmap can be neither cropped nor compressed.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > MAX_PICTURE) decoder.setTargetSize((info.size.width.toLong() * MAX_PICTURE / side).toInt().coerceAtLeast(1), (info.size.height.toLong() * MAX_PICTURE / side).toInt().coerceAtLeast(1))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        BitmapFactory.decodeFile(file.path, sampled(bounds))
    }
}.getOrNull()

private fun sampled(bounds: BitmapFactory.Options) = BitmapFactory.Options().apply {
    inSampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > MAX_PICTURE) inSampleSize *= 2
}

private fun decodePicture(bytes: ByteArray): Picture? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sampled(bounds))
}.getOrNull()

internal fun Picture.toJpegBase64(): String {
    // JPEG has no transparency: what shows through is black, as in the preview.
    val flat = if (!hasAlpha()) this else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { target ->
        android.graphics.Canvas(target).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(this@toJpegBase64, 0f, 0f, null) }
    }
    val out = ByteArrayOutputStream()
    flat.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

@Composable
internal fun PictureImage(picture: Picture, modifier: Modifier = Modifier) {
    val bitmap = remember(picture) { picture.asImageBitmap() }
    Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

/** What a music file says of itself. */
internal data class AudioTags(
    val seconds: Int, val title: String?, val artist: String?, val album: String?, val genre: String?,
    val year: String?, val composer: String?, val isrc: String?, val artwork: Picture?,
)

internal fun readAudioTags(file: File): AudioTags? {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(file.path)
        fun tag(key: Int) = reader.extractMetadata(key)?.trim()?.takeIf { it.isNotBlank() }
        AudioTags(
            seconds = ((tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000).toInt(),
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE), artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM), genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE),
            year = tag(MediaMetadataRetriever.METADATA_KEY_YEAR), composer = tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
            isrc = null, // Android does not read it.
            artwork = reader.embeddedPicture?.let(::decodePicture),
        )
    } catch (_: Exception) {
        null
    } finally {
        runCatching { reader.release() }
    }
}

/** A copy the upload can read for as long as it takes: what the picker lends may be taken back. It keeps the file's name. */
private suspend fun copyOf(uri: Uri): File? = withContext(Dispatchers.IO) {
    val app = KittyTuneApp.instance
    val root = File(app.cacheDir, "uploads")
    // Copies of earlier uploads; one from today may still be on its way.
    root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3_600_000L }?.forEach { it.deleteRecursively() }
    val folder = File(root, java.util.UUID.randomUUID().toString())
    try {
        val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        folder.mkdirs()
        File(folder, name?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "file").also { copy ->
            app.contentResolver.openInputStream(uri)!!.use { from -> copy.outputStream().use { from.copyTo(it) } }
        }
    } catch (e: CancellationException) {
        folder.deleteRecursively()
        throw e
    } catch (_: Exception) {
        folder.deleteRecursively()
        null
    }
}

internal class UploadPickers(val audio: () -> Unit, val artwork: () -> Unit, val storefront: () -> Unit)

@Composable
internal fun rememberUploadPickers(viewModel: UploadViewModel): UploadPickers {
    val scope = rememberCoroutineScope()
    fun take(uri: Uri?, chosen: (File) -> Unit) {
        if (uri != null) scope.launch { copyOf(uri)?.let(chosen) ?: Toaster.show(str("error_generic")) }
    }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { take(it, viewModel::onFileSelected) }
    val artwork = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(it, viewModel::onArtworkSelected) }
    val storefront = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(it, viewModel::onStorefrontImageSelected) }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    return UploadPickers({ audio.launch("audio/*") }, { artwork.launch(image) }, { storefront.launch(image) })
}

/** Files are dropped on computers only. */
internal fun Modifier.dropsUploads(@Suppress("UNUSED_PARAMETER") viewModel: UploadViewModel, @Suppress("UNUSED_PARAMETER") onOver: (Boolean) -> Unit): Modifier = this

/** Plays the part of the track listeners will hear first. */
internal class SnippetPlayer(private val scope: CoroutineScope, private val viewModel: UploadViewModel) {
    private val player = ExoPlayer.Builder(KittyTuneApp.instance).build()
    private var job: Job? = null
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) isLoading = false
            }

            override fun onPlayerError(error: PlaybackException) {
                stop()
                Toaster.show(str("upload_error_audio_stream_load"))
            }
        })
    }

    fun toggle() = if (isPlaying || isLoading) stop() else play()

    fun stop() {
        job?.cancel()
        job = null
        player.stop()
        isPlaying = false
        isLoading = false
    }

    private fun play() {
        isLoading = true
        job = scope.launch {
            try {
                val source = viewModel.selectedFile?.let(Uri::fromFile) ?: StreamResolver.resolveSoundCloudDirect(
                    KittyTuneApp.instance,
                    Track(id = viewModel.editingTrackId ?: 0L, title = viewModel.title, artworkUrl = null, durationMs = viewModel.trackDurationSeconds * 1000L, user = null),
                )?.url?.let(Uri::parse)
                if (source == null) {
                    isLoading = false
                    Toaster.show(str("upload_error_audio_stream_load"))
                    return@launch
                }
                player.setMediaItem(MediaItem.fromUri(source), viewModel.snippetStartSeconds * 1000L)
                player.prepare()
                player.play()
                // Counted on what is heard, not on the time it took to load.
                while (player.currentPosition < viewModel.snippetEndSeconds * 1000L && player.playbackState != Player.STATE_ENDED) delay(100)
                player.stop()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            isLoading = false
            isPlaying = false
        }
    }

    fun release() {
        stop()
        player.release()
    }
}

@Composable
internal fun rememberSnippetPlayer(viewModel: UploadViewModel): SnippetPlayer {
    val scope = rememberCoroutineScope()
    val player = remember(viewModel) { SnippetPlayer(scope, viewModel) }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

/** A scrolling page, which leaves room at its end for the player and the navigation bar over it. */
@Composable
internal fun UploadPage(
    modifier: Modifier = Modifier, state: ScrollState = rememberScrollState(), padding: PaddingValues = PaddingValues(),
    vertical: Arrangement.Vertical = Arrangement.Top, horizontal: Alignment.Horizontal = Alignment.Start, content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.verticalScroll(state).padding(padding).padding(bottom = PAGE_BOTTOM), vertical, horizontal, content)
}

/** What opens over the page: a sheet on a phone, a dialog on a computer. */
@Composable
internal fun UploadPanel(title: String, onClose: () -> Unit, @Suppress("UNUSED_PARAMETER") width: Dp = 520.dp, content: @Composable ColumnScope.() -> Unit) {
    KittyModalBottomSheet(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (title.isNotBlank()) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

/** Called when an upload starts: from then on it no longer needs the app to be on screen. */
internal fun keepUploading(@Suppress("UNUSED_PARAMETER") viewModel: UploadViewModel) = UploadService.start(KittyTuneApp.instance)

/** Keeps an edited track's form when the phone turns. */
internal class EditedTrack : androidx.lifecycle.ViewModel() {
    val form = UploadViewModel()
}
