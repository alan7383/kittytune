package coil.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale

/** Coil 2's call, answered by Coil 3, the version that runs on iOS. */
@Composable
fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = error,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
) {
    // A drawable of the app, or the address the models give to a track without a cover.
    val drawable = model as? Int ?: com.alananasss.kittytune.R.drawable.missing_artwork.takeIf { (model as? String)?.startsWith("https://picsum.photos") == true }
    if (drawable != null) return androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(drawable), contentDescription, modifier, alignment, contentScale, alpha, colorFilter)
    coil3.compose.AsyncImage(
        model = (model as? java.io.File)?.path ?: (model as? android.net.Uri)?.toString() ?: model, contentDescription = contentDescription, modifier = modifier, placeholder = placeholder,
        error = error, fallback = fallback, alignment = alignment, contentScale = contentScale, alpha = alpha, colorFilter = colorFilter,
    )
}
