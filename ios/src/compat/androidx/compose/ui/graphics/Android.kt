package androidx.compose.ui.graphics

import android.graphics.Bitmap

fun Bitmap.asImageBitmap(): ImageBitmap = skia.asComposeImageBitmap()
fun ImageBitmap.asAndroidBitmap(): Bitmap = Bitmap(asSkiaBitmap())
fun android.graphics.RenderEffect.asComposeRenderEffect(): RenderEffect = skia.asComposeRenderEffect()
fun android.graphics.Path.asComposePath(): Path = skia.asComposePath()
/** The source copy reads this where Android says nativeCanvas, a name Compose keeps for Skia's own here. */
val Canvas.androidCanvas: android.graphics.Canvas get() = android.graphics.Canvas(nativeCanvas)
fun ShaderBrush(shader: android.graphics.Shader): ShaderBrush = ShaderBrush(shader.skia.asComposeShader())
