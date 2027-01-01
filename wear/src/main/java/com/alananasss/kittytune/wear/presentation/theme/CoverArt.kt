package com.alananasss.kittytune.wear.presentation.theme

import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import com.alananasss.kittytune.wear.common.WearConstants
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cover of the playing song and the colour the interface takes from it. */
@Immutable
data class CoverArt(val image: ImageBitmap, val seed: Color?)

/** Big enough for any watch face, small enough for its memory. */
private const val COVER_PX = 454

/** Loads [url]; the previous cover stays up until the new one is ready, so a skip never flashes black. */
@Composable
fun rememberCoverArt(url: String?): CoverArt? {
    val context = LocalContext.current.applicationContext
    val shown = remember { mutableStateOf<CoverArt?>(null) }
    val cover by produceState(shown.value, url) {
        // A cover kept as a file on the phone has an address of its own; any other path means nothing here.
        val readable = url != null && (url.startsWith("http") || url.startsWith("${WearConstants.ARTWORK_SCHEME}://"))
        value = if (readable && "picsum.photos" !in url) {
            val request = ImageRequest.Builder(context).data(url).size(COVER_PX).allowHardware(false).build()
            val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
            bitmap?.let { CoverArt(it.asImageBitmap(), withContext(Dispatchers.Default) { seedOf(it) }) }
        } else {
            null
        }
        shown.value = value
    }
    return cover
}

/** Vibrant first, as on the phone: the dominant colour of a dark sleeve is a grey nobody would name. */
private fun seedOf(bitmap: android.graphics.Bitmap): Color? {
    val palette = Palette.from(bitmap).clearFilters().generate()
    val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.darkVibrantSwatch
        ?: palette.mutedSwatch ?: palette.dominantSwatch
    return swatch?.let { Color(it.rgb) }
}
