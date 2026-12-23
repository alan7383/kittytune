package com.alananasss.kittytune.ui.player.lyrics.accompanist

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import kotlin.math.PI
import kotlin.math.cos

private val layerPaint = Paint()

data class KaraokeBreathingDotsDefaults(
    val number: Int = 3,
    val size: Dp = 16.dp,
    val margin: Dp = 12.dp,
    val enterDurationMs: Int = 3000,
    val preExitStillDuration: Int = 200,
    val preExitDipAndRiseDuration: Int = 3000,
    val exitDurationMs: Int = 200,
    val breathingDotsColor: Color = Color.White
)

@Composable
fun KaraokeBreathingDots(
    alignment: KaraokeAlignment,
    startTimeMs: Int,
    endTimeMs: Int,
    currentTimeProvider: () -> Int,
    modifier: Modifier = Modifier,
    defaults: KaraokeBreathingDotsDefaults = KaraokeBreathingDotsDefaults(),
) {
    val density = LocalDensity.current

    val sizePx = remember(density, defaults.size) { with(density) { defaults.size.toPx() } }
    val marginPx = remember(density, defaults.margin) { with(density) { defaults.margin.toPx() } }
    val totalWidthPx = sizePx * defaults.number + marginPx * (defaults.number - 1)

    // The same life as the note and the circle: in shortly after the line, an even fill, out a second before the next one.
    val envelope = remember(startTimeMs, endTimeMs) {
        com.alananasss.kittytune.ui.player.lyrics.GapEnvelope(startTimeMs.toLong(), endTimeMs.toLong())
    }

    Box(modifier) {
        Canvas(
            Modifier
                .align(
                    when (alignment) {
                        KaraokeAlignment.Start -> Alignment.TopStart
                        KaraokeAlignment.End -> Alignment.TopEnd
                        KaraokeAlignment.Unspecified -> Alignment.TopCenter
                    }
                )
                .padding(vertical = 8.dp, horizontal = 16.dp)
                .size(
                    width = defaults.size * defaults.number + defaults.margin * (defaults.number - 1),
                    height = defaults.size
                )
        ) {
            if (totalWidthPx <= 0f) return@Canvas

            val now = currentTimeProvider().toLong()
            val alpha = envelope.alpha(now)
            if (alpha <= 0f) return@Canvas
            val fill = envelope.fill(now)
            val breath = 1f - 0.06f * (0.5f - 0.5f * cos((now - startTimeMs) / 3000f * 2f * PI.toFloat()))
            val scale = envelope.scale(now) * breath

            drawIntoCanvas { canvas ->
                canvas.saveLayer(Rect(Offset.Zero, Size(totalWidthPx, sizePx)), layerPaint)

                withTransform({
                    this.scale(scale = scale, pivot = Offset(totalWidthPx / 2f, sizePx / 2f))
                }) {
                    repeat(defaults.number) { index ->
                        val dotFill = (fill * defaults.number - index).coerceIn(0f, 1f)
                        val dotAlpha = 0.35f + 0.65f * dotFill

                        drawCircle(
                            color = defaults.breathingDotsColor.copy(alpha = defaults.breathingDotsColor.alpha * dotAlpha * alpha),
                            radius = sizePx / 2,
                            center = Offset(sizePx / 2 + (sizePx + marginPx) * index, sizePx / 2)
                        )
                    }
                }

                canvas.restore()
            }
        }
    }
}
