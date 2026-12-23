package androidx.compose.ui.res

import android.content.Strings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.alananasss.kittytune.drawableResourceNames
import java.io.File
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.decodeToImageVector
import platform.Foundation.NSBundle

@Composable
fun stringResource(id: Int): String = Strings.text(id)

@Composable
fun stringResource(id: Int, vararg formatArgs: Any): String = Strings.text(id).format(*formatArgs)

@Composable
fun pluralStringResource(id: Int, count: Int): String = Strings.plural(id, count)

@Composable
fun pluralStringResource(id: Int, count: Int, vararg formatArgs: Any): String = Strings.plural(id, count).format(*formatArgs)

private val vectors = HashMap<Int, ImageVector>()

/** Android's drawables, copied into the bundle: vectors as their own XML, the rest as pictures. */
internal fun drawableFile(id: Int): File = drawableResourceNames[id - Strings.DRAWABLES].let { File("${NSBundle.mainBundle.resourcePath}/drawable/$it") }

@Composable
fun painterResource(id: Int): Painter {
    if (drawableFile(id).extension == "xml") return rememberVectorPainter(ImageVector.vectorResource(id))
    return remember(id) { BitmapPainter(drawableFile(id).readBytes().decodeToImageBitmap()) }
}

@Composable
fun ImageVector.Companion.vectorResource(id: Int): ImageVector {
    val density = LocalDensity.current
    return remember(id) { vector(id, density) }
}

internal fun vector(id: Int, density: Density = Density(1f)) = vectors.getOrPut(id) { drawableFile(id).readBytes().decodeToImageVector(density) }
