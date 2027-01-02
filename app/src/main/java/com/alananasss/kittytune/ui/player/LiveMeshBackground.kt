package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.ui.common.rememberSlowCycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.remember

// The "Live Mesh" background (mini style): three overlapping, saturated, heavily blurred copies
// of the artwork rotating at different speeds and directions, scaled past the viewport so no
// edge ever shows. Ported in spirit from the reference mini-style LIVE_MESH implementation.
//
// @param thumbnailUrl low-res artwork works best here (128 px): everything is blurred anyway
//   and the small request loads long before the full player is interactive.
@Composable
fun LiveMeshBackground(
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
    contentScrim: Boolean = true,
) {
    val context = LocalContext.current

    val anchorTurn by rememberSlowCycle(80_000)
    val fastTurn by rememberSlowCycle(40_000)
    val slowTurn by rememberSlowCycle(60_000)

    Box(modifier = modifier.fillMaxSize()) {
        if (thumbnailUrl != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.7f
                        scaleY = 1.7f
                    }
                    .drawnSmaller(BLURRED_BACKGROUND_DOWNSCALE)
            ) {
                val saturationMatrix = remember {
                    ColorMatrix().apply { setToSaturation(1.8f) }
                }
                val colorFilter = remember(saturationMatrix) { ColorFilter.colorMatrix(saturationMatrix) }
                val model = remember(thumbnailUrl) {
                    ImageRequest.Builder(context)
                        .data(thumbnailUrl)
                        .size(128, 128)
                        .build()
                }

                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(100.dp / BLURRED_BACKGROUND_DOWNSCALE)
                        .graphicsLayer { rotationZ = -360f * anchorTurn }
                )
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    alignment = Alignment.TopStart,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(120.dp / BLURRED_BACKGROUND_DOWNSCALE)
                        .graphicsLayer {
                            rotationZ = 360f * fastTurn
                            alpha = 0.6f
                        }
                )
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    alignment = Alignment.BottomEnd,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(120.dp / BLURRED_BACKGROUND_DOWNSCALE)
                        .graphicsLayer {
                            rotationZ = 360f * slowTurn
                            alpha = 0.5f
                        }
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.2f)))
            }
        }
        if (contentScrim) {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f))
                    )
                )
            )
        }
    }
}
