package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The blurred stack of sleeves at the moment [seconds] tells. Android keeps the blur in a layer of the GPU; iOS has its own version. */
@Composable
internal fun FluidPicture(
    current: Bitmap?,
    previous: Bitmap?,
    seconds: () -> Float,
    fade: () -> Float,
    appear: () -> Float,
    seed: Int,
    extraBlur: Boolean,
) {
    val agslRenderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { AgslFluidRenderer() }.getOrNull()
        } else {
            null
        }
    }
    var cachedSigma by remember { mutableFloatStateOf(0f) }
    var cachedEffect by remember { mutableStateOf<androidx.compose.ui.graphics.RenderEffect?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .drawnSmaller(BLURRED_BACKGROUND_DOWNSCALE)
            .graphicsLayer {
                alpha = appear()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val shrink = BLURRED_BACKGROUND_DOWNSCALE
                    val sigma = fluidBlurSigma(size.width * shrink, size.height * shrink, extraBlur) / shrink
                    if (sigma != cachedSigma || cachedEffect == null) {
                        cachedSigma = sigma
                        cachedEffect = RenderEffect
                            .createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    }
                    renderEffect = cachedEffect
                }
            }
            .then(
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Modifier.blur(if (extraBlur) 180.dp else 120.dp)
                } else {
                    Modifier
                }
            )
            .drawBehind {
                val cur = current ?: return@drawBehind
                val prv = previous ?: cur
                // Everything below is worked out in screen pixels; only the layer it lands in is small.
                val shrink = BLURRED_BACKGROUND_DOWNSCALE.toFloat()
                val width = size.width * shrink
                val height = size.height * shrink

                scale(1f / shrink, pivot = Offset.Zero) {
                    if (agslRenderer != null) {
                        drawIntoCanvas { canvas ->
                            agslRenderer.render(
                                canvas = canvas.nativeCanvas,
                                width = width,
                                height = height,
                                seconds = seconds(),
                                seed = seed,
                                current = cur,
                                previous = prv,
                                fade = fade(),
                                extraBlur = extraBlur,
                            )
                        }
                    } else {
                        // Fallback rendering for API < 33 without RuntimeShader
                        val copies = fluidCopies(width, height, seconds(), seed)
                        val curImg = cur.asImageBitmap()
                        for (copy in copies) {
                            rotate(
                                degrees = Math.toDegrees(copy.angle.toDouble()).toFloat(),
                                pivot = Offset(copy.centreX, copy.centreY)
                            ) {
                                drawImage(
                                    image = curImg,
                                    dstOffset = IntOffset(
                                        (copy.centreX - copy.side / 2f).toInt(),
                                        (copy.centreY - copy.side / 2f).toInt()
                                    ),
                                    dstSize = IntSize(copy.side.toInt(), copy.side.toInt())
                                )
                            }
                        }
                    }
                }
            }
    )
}
