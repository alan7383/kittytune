package com.alananasss.kittytune.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.delay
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.intellij.lang.annotations.Language
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Apple Music's fullscreen background, ported from the official implementation in KittyTune Desktop.
 *
 * Several copies of the album art are stacked at different sizes, each one turning, the small ones
 * sliding along circular tracks, and the whole pile is twisted and then blurred.
 */
@Language("AGSL")
internal val FLUID_AGSL = """
    uniform shader curArt;
    uniform shader prevArt;
    uniform float2 curArtSize;
    uniform float2 prevArtSize;
    uniform float fade;

    // Per copy, largest first: side length in px and how far it has turned.
    uniform float4 sides;
    uniform float4 angles;
    uniform float2 centre0;
    uniform float2 centre1;
    uniform float2 centre2;
    uniform float2 centre3;

    uniform float2 twistA;
    uniform float2 twistB;
    uniform float twistRadius;
    uniform float twistAngle;

    uniform float saturation;
    uniform float brightness;
    uniform float contrast;

    float2 twist(float2 coord, float2 offset, float radius, float angle) {
        float2 d = coord - offset;
        float dist = length(d);
        if (dist < radius) {
            float ratio = (radius - dist) / radius;
            float a = ratio * ratio * angle;
            float s = sin(a);
            float c = cos(a);
            d = float2(d.x * c - d.y * s, d.x * s + d.y * c);
        }
        return d + offset;
    }

    float2 localOf(float2 p, float2 centre, float angle, float side) {
        float2 d = p - centre;
        float c = cos(-angle);
        float s = sin(-angle);
        return float2(d.x * c - d.y * s, d.x * s + d.y * c) / side + 0.5;
    }

    bool covers(float2 uv) {
        return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
    }

    half4 main(float2 fragCoord) {
        float2 p = twist(fragCoord, twistA, twistRadius, twistAngle);
        p = twist(p, twistB, twistRadius, -twistAngle);

        float2 uv = clamp(localOf(p, centre0, angles.x, sides.x), 0.0, 1.0);
        float2 u1 = localOf(p, centre1, angles.y, sides.y);
        float2 u2 = localOf(p, centre2, angles.z, sides.z);
        float2 u3 = localOf(p, centre3, angles.w, sides.w);
        if (covers(u1)) uv = u1;
        if (covers(u2)) uv = u2;
        if (covers(u3)) uv = u3;

        float3 cur = float3(curArt.eval(uv * curArtSize).rgb);
        float3 prv = float3(prevArt.eval(uv * prevArtSize).rgb);
        float3 c = mix(prv, cur, fade);

        float mid = (c.r + c.g + c.b) / 3.0;
        c = float3(mid) + (c - float3(mid)) * saturation;
        c *= brightness;
        c = c * (1.0 + contrast) - float3(0.5 * contrast);
        return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
    }
""".trimIndent()

/** One copy of the sleeve in the stack: where its centre is, how wide its square is, how far it has turned. */
internal data class FluidCopy(
    val centreX: Float,
    val centreY: Float,
    val side: Float,
    val angle: Float,
)

/**
 * The four copies at [seconds], on a canvas of [width] x [height] px, laid out largest first.
 */
internal fun fluidCopies(width: Float, height: Float, seconds: Float, seed: Int): List<FluidCopy> {
    val longest = maxOf(width, height)
    val t = seconds * FLOW_SPEED
    val cx = width / 2f
    val cy = height / 2f
    val orbit = { rate: Float, radius: Float, phase: Float ->
        val a = rate * t + phase
        cx + width * radius * cos(a) to cy + width * radius * sin(a)
    }
    val (x3, y3) = orbit(ORBIT_RATE_MID, ORBIT_RADIUS_MID, startPhase(seed, 4))
    val (x4, y4) = orbit(ORBIT_RATE_SMALL, ORBIT_RADIUS_SMALL, startPhase(seed, 5))
    return listOf(
        FluidCopy(cx, cy, longest * SQRT_2, startPhase(seed, 0) + ROTATION[0] * t),
        FluidCopy(width / 2.5f, height / 2.5f, longest * 0.8f, startPhase(seed, 1) + ROTATION[1] * t),
        FluidCopy(x3, y3, longest * 0.5f, startPhase(seed, 2) + ROTATION[2] * t),
        FluidCopy(x4, y4, longest * 0.25f, startPhase(seed, 3) + ROTATION[3] * t),
    )
}

private fun startPhase(seed: Int, index: Int): Float =
    (((seed ushr (index * 5)) and 0x1F) / 32f) * TWO_PI

private const val TWO_PI = 6.2831855f
private val SQRT_2 = sqrt(2f)

private val ROTATION = floatArrayOf(0.06f, -0.12f, 0.06f, -0.08f)

private const val ORBIT_RADIUS_MID = 0.25f
private const val ORBIT_RADIUS_SMALL = 0.10f
private const val ORBIT_RATE_MID = 0.045f
private const val ORBIT_RATE_SMALL = 0.09f
private const val FLOW_SPEED = 2.5f

private const val SATURATION = 1.9f
private const val BRIGHTNESS = 0.52f
private const val CONTRAST = 0.3f

private const val TWIST_ANGLE = 1.6f
private const val TWIST_REACH = 1.0f

private const val BLUR_FRACTION = 0.18f
private const val BLUR_SIGMA_MIN = 80f
private const val BLUR_SIGMA_MAX = 360f

private const val TEXTURE_PX = 256
private const val TEXTURE_CACHE = 3
private const val CROSSFADE_MS = 1400
private const val APPEAR_MS = 800
private const val FRAME_SECONDS = 1f / 30f
private const val FRAME_TICK_MS = 33L

private val textureCache = LinkedHashMap<String, Bitmap>()

private suspend fun loadTexture(context: Context, url: String): Bitmap? = withContext(Dispatchers.IO) {
    synchronized(textureCache) {
        textureCache.remove(url)?.also { textureCache[url] = it }
    }?.let { return@withContext it }

    val request = ImageRequest.Builder(context)
        .data(url)
        .size(TEXTURE_PX)
        .allowHardware(false)
        .build()
    // The app's shared loader: a private one per texture came with its own executors and caches.
    val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
    val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null

    synchronized(textureCache) {
        textureCache[url] = bitmap
        while (textureCache.size > TEXTURE_CACHE) {
            textureCache.remove(textureCache.keys.first())
        }
    }
    bitmap
}

internal fun fluidBlurSigma(width: Float, height: Float, extraBlur: Boolean = false): Float =
    (minOf(width, height) * (if (extraBlur) 0.28f else BLUR_FRACTION)).coerceIn(
        if (extraBlur) 160f else BLUR_SIGMA_MIN,
        if (extraBlur) 500f else BLUR_SIGMA_MAX
    )

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslFluidRenderer {
    private val shader = RuntimeShader(FLUID_AGSL)
    private val paint = Paint()

    // A shader wraps a bitmap in native code; minting two per frame at 30 fps was pure churn.
    // Keyed by bitmap identity: the same two textures serve the whole crossfade.
    private val shaderCache = LinkedHashMap<Bitmap, BitmapShader>()

    private fun shaderFor(bitmap: Bitmap): BitmapShader = synchronized(shaderCache) {
        shaderCache.remove(bitmap)?.let { shaderCache[bitmap] = it; return it }
        val created = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shaderCache[bitmap] = created
        while (shaderCache.size > 4) shaderCache.remove(shaderCache.keys.first())
        created
    }

    fun render(
        canvas: android.graphics.Canvas,
        width: Float,
        height: Float,
        seconds: Float,
        seed: Int,
        current: Bitmap,
        previous: Bitmap,
        fade: Float,
        extraBlur: Boolean = false,
    ) {
        val copies = fluidCopies(width, height, seconds, seed)
        val curShader = shaderFor(current)
        val prevShader = shaderFor(previous)
        shader.setInputShader("curArt", curShader)
        shader.setInputShader("prevArt", prevShader)
        shader.setFloatUniform("curArtSize", current.width.toFloat(), current.height.toFloat())
        shader.setFloatUniform("prevArtSize", previous.width.toFloat(), previous.height.toFloat())
        shader.setFloatUniform("fade", fade)
        shader.setFloatUniform("sides", copies[0].side, copies[1].side, copies[2].side, copies[3].side)
        shader.setFloatUniform("angles", copies[0].angle, copies[1].angle, copies[2].angle, copies[3].angle)
        shader.setFloatUniform("centre0", copies[0].centreX, copies[0].centreY)
        shader.setFloatUniform("centre1", copies[1].centreX, copies[1].centreY)
        shader.setFloatUniform("centre2", copies[2].centreX, copies[2].centreY)
        shader.setFloatUniform("centre3", copies[3].centreX, copies[3].centreY)
        shader.setFloatUniform("twistA", width * 0.25f, height)
        shader.setFloatUniform("twistB", width * 0.75f, 0f)
        shader.setFloatUniform("twistRadius", (maxOf(width, height) + minOf(width, height)) / 2f * TWIST_REACH)
        shader.setFloatUniform("twistAngle", TWIST_ANGLE)
        shader.setFloatUniform("saturation", SATURATION)
        shader.setFloatUniform("brightness", if (extraBlur) 0.42f else BRIGHTNESS)
        shader.setFloatUniform("contrast", CONTRAST)
        paint.shader = shader
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

/**
 * The Apple Music background: four copies of [artworkUrl], turning, twisted and blurred.
 *
 * [motionSuppressed] freezes the slow drift — for when something opaque covers this background
 * (the night screen): the layers underneath used to keep rendering at full tilt all night for
 * nobody. Freezing is invisible by construction, and resuming is seamless because the clock's
 * jump is capped.
 */
@Composable
fun FluidArtworkBackground(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    extraBlur: Boolean = false,
    motionSuppressed: Boolean = false,
    /** When false (playback paused) the fluid animation freezes instead of redrawing at 30fps. */
    animate: Boolean? = null,
    fallback: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf<Bitmap?>(null) }
    var previous by remember { mutableStateOf<Bitmap?>(null) }
    val crossfade = remember { Animatable(1f) }
    val appear = remember { Animatable(0f) }
    val seed = remember { Random.nextInt() }

    val agslRenderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { AgslFluidRenderer() }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(artworkUrl) {
        val url = artworkUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val bitmap = loadTexture(context, url) ?: return@LaunchedEffect
        val showing = current
        current = bitmap
        if (showing != null && showing !== bitmap) {
            previous = showing
            crossfade.snapTo(0f)
            try {
                crossfade.animateTo(1f, tween(CROSSFADE_MS))
            } finally {
                previous = null
            }
        }
    }

    LaunchedEffect(current != null) {
        if (current != null) appear.animateTo(1f, tween(APPEAR_MS))
    }

    var seconds by remember { mutableFloatStateOf(0f) }
    // Defaults to animating when no explicit signal is given, so existing call sites keep
    // their behavior. When a call site passes the playback state, the shader loop stops
    // ticking while paused or when motion is suppressed: the AGSL render + full-screen blur
    // behind it used to keep the GPU busy at 30fps on a screen where nothing else moves.
    //
    // Pausing glides it to a halt in about a second, and play brings it back up the same way, rather than
    // freezing it on the spot (see PlaybackMotion). The night screen still freezes it outright: nobody sees it.
    val playing = animate ?: true
    val canAnimate = !motionSuppressed && current != null
    val motion = remember { PlaybackMotion(playing) }
    LaunchedEffect(canAnimate, playing) {
        if (!canAnimate) return@LaunchedEffect
        if (!playing && motion.stopped) return@LaunchedEffect
        var last = System.nanoTime()
        var pending = 0f
        while (playing || !motion.stopped) {
            // Paced by `delay` rather than by awaiting the next frame: awaiting a frame is itself a
            // request for one, so the loop used to keep the display refreshing at full rate for the
            // whole time this background was on screen. `delay` wakes on a timer and asks for
            // nothing, and the published value is throttled to FRAME_SECONDS either way.
            delay(FRAME_TICK_MS)
            val now = System.nanoTime()
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
            pending += dt * motion.step(dt, playing)
            last = now
            if (pending >= FRAME_SECONDS) {
                seconds += pending
                pending = 0f
            }
        }
    }

    Box(modifier) {
        if (appear.value < 1f || current == null) {
            fallback()
        }

        if (current != null) {
            var cachedSigma by remember { mutableFloatStateOf(0f) }
            var cachedEffect by remember { mutableStateOf<androidx.compose.ui.graphics.RenderEffect?>(null) }

            Box(
                Modifier
                    .fillMaxSize()
                    .drawnSmaller(BLURRED_BACKGROUND_DOWNSCALE)
                    .graphicsLayer {
                        alpha = appear.value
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
                                        seconds = seconds,
                                        seed = seed,
                                        current = cur,
                                        previous = prv,
                                        fade = crossfade.value,
                                        extraBlur = extraBlur,
                                    )
                                }
                            } else {
                                // Fallback rendering for API < 33 without RuntimeShader
                                val copies = fluidCopies(width, height, seconds, seed)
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
    }
}

/**
 * How fast a playback-bound background runs, from 0 (still) to 1 (full speed), easing towards whether the music
 * plays: about a second to settle on pause, the same to get going again, never a jump.
 */
internal class PlaybackMotion(playing: Boolean) {
    var rate: Float = if (playing) 1f else 0f
        private set

    /** True once the rate has come to rest at zero: the caller can stop ticking until play resumes. */
    val stopped: Boolean get() = rate == 0f

    /** Advances the rate by [dtSeconds] towards [playing] and returns it. */
    fun step(dtSeconds: Float, playing: Boolean): Float {
        rate = playbackMotionRate(rate, dtSeconds, playing)
        return rate
    }
}

/** Time constant of [PlaybackMotion]: three of these (about a second) bring the rate within 5% of its target. */
internal const val PLAYBACK_MOTION_TAU_S = 0.35f

/** Pure step of [PlaybackMotion]. Snaps to the target once within 0.1%. */
internal fun playbackMotionRate(rate: Float, dtSeconds: Float, playing: Boolean): Float {
    val target = if (playing) 1f else 0f
    val next = rate + (target - rate) * (1f - kotlin.math.exp(-dtSeconds.coerceAtLeast(0f) / PLAYBACK_MOTION_TAU_S))
    return if (kotlin.math.abs(next - target) < 0.001f) target else next
}
