package com.alananasss.kittytune.ui.player.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import com.alananasss.kittytune.data.YoutubeAudioResolver
import com.alananasss.kittytune.data.network.ProxyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.cover.Bars
import com.alananasss.kittytune.data.cover.BlackBars
import com.alananasss.kittytune.data.cover.Correction
import com.alananasss.kittytune.data.cover.correctionFor
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos

// Constant scale margin of the "flat" gyroscope cover (no-overlay mode): +2% - the middle
// of the configured 1–3% range. Keeps the edges covered at any tilt; visually imperceptible.
private const val FLAT_GYRO_COVER_ZOOM = 1.02f

@Composable
fun AnimatedArtwork(
    artworkUrl: String?,
    animatedCoverUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    enableGyroscope: Boolean? = null,
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    val prefGyroEnabled by prefs.getGyroscopeCoversFlow().collectAsState(initial = prefs.getGyroscopeCoversEnabled())
    val gyroscopeActive = enableGyroscope ?: prefGyroEnabled
    // "No overlay" mode: the layered shadowbox is replaced by ONE clean artwork at its
    // natural size that tilts with the gyroscope. Toggled from Settings -> Covers ->
    // "Cover without overlay" (shown under the 3D gyroscope switch) - the cover itself
    // stays clean, with no control buttons on top of the artwork.
    val flatCover by prefs.getGyroscopeFlatCoverFlow().collectAsState(initial = prefs.getGyroscopeFlatCover())
    val tilt by rememberGyroscopeTilt(enabled = gyroscopeActive)
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        // Underneath the image rather than as its error state, so it also covers the gap while the
        // cover loads. A local file with no embedded art, a cover-less Spotify track, or a failed
        // load used to leave a bare grey square here.
        ArtworkPlaceholder(Modifier.fillMaxSize())

        if (gyroscopeActive && !flatCover) {
            // Full layered 3D shadowbox: blurred backdrop, midground, cast shadow,
            // popping foreground subject and the specular glint.
            GyroscopeLayeredCoverContent(
                artworkUrl = artworkUrl,
                tilt = tilt,
                contentScale = contentScale,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize()
            )
        } else if (gyroscopeActive && flatCover) {
            // "No overlay": one clean artwork that tilts with the gyroscope like a physical card.
            // On top of the rotation compensation keep a CONSTANT +2% margin (the configured
            // 1–3% range): empty corners never peek out at the edges at any tilt, and the
            // extra zoom is visually indistinguishable.
            val flatShiftPx = with(density) { 6.dp.toPx() }
            Crossfade(
                targetState = artworkUrl?.takeIf { it.isNotBlank() },
                animationSpec = tween(450),
                label = "flatArtworkCrossfade",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Reads of [tilt] stay INSIDE the lambda: the sensor updates
                        // ~60 times per second, and a deferred layer read invalidates
                        // only this layer instead of recomposing the whole artwork.
                        val rotX = -tilt.tiltY * 9f
                        val rotY = tilt.tiltX * 9f
                        rotationX = rotX
                        rotationY = rotY
                        cameraDistance = 22f * density.density
                        translationX = tilt.tiltX * flatShiftPx
                        translationY = tilt.tiltY * flatShiftPx
                        // +2% on top of the 1/cos edge compensation.
                        scaleX = FLAT_GYRO_COVER_ZOOM / cos(rotY * 0.017453292f)
                        scaleY = FLAT_GYRO_COVER_ZOOM / cos(rotX * 0.017453292f)
                    }
            ) { url ->
                if (url != null) {
                    AsyncImage(
                        model = url,
                        contentDescription = contentDescription,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            // Base static artwork cross-faded cleanly on track changes / automix switches.
            Crossfade(
                targetState = artworkUrl?.takeIf { it.isNotBlank() },
                animationSpec = tween(450),
                label = "artworkCrossfade",
                modifier = Modifier.fillMaxSize(),
            ) { url ->
                if (url != null) {
                    AsyncImage(
                        model = url,
                        contentDescription = contentDescription,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Animated cover video overlay
        if (!animatedCoverUrl.isNullOrBlank()) {
            val videoShiftPx = with(density) { 10.dp.toPx() }
            CanvasVideo(
                canvasUrl = animatedCoverUrl,
                isPlaying = isPlaying,
                modifier = Modifier
                    .fillMaxSize()
                    .let { mod ->
                        if (gyroscopeActive) {
                            mod.graphicsLayer {
                                if (flatCover) {
                                    // The animated canvas rides the SAME clean card tilt as the
                                    // static artwork (rotation + 1/cos edge compensation + the same
                                    // +2% margin), so video and image move as one body.
                                    val rotXDeg = -tilt.tiltY * 9f
                                    val rotYDeg = tilt.tiltX * 9f
                                    rotationX = rotXDeg
                                    rotationY = rotYDeg
                                    cameraDistance = 22f * density.density
                                    translationX = tilt.tiltX * videoShiftPx
                                    translationY = tilt.tiltY * videoShiftPx
                                    scaleX = FLAT_GYRO_COVER_ZOOM / cos(rotYDeg * 0.017453292f)
                                    scaleY = FLAT_GYRO_COVER_ZOOM / cos(rotXDeg * 0.017453292f)
                                } else {
                                    scaleX = 1.06f
                                    scaleY = 1.06f
                                    translationX = tilt.tiltX * videoShiftPx
                                    translationY = tilt.tiltY * videoShiftPx
                                }
                            }
                        } else {
                            mod
                        }
                    }
            )
        }

    }
}

/** The song a video keeps to: where it is, and how fast it plays. */
internal class FollowedSong(val positionMs: () -> Long, val speed: () -> Float)

@Composable
internal fun CanvasVideo(
    canvasUrl: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    clipStartMs: Long = 0,
    clipEndMs: Long? = null,
    useYouTubeHeaders: Boolean = false,
    dataSourceFactory: DataSource.Factory? = null,
    follow: FollowedSong? = null,
    trimBars: Boolean = false,
    onFirstFrame: (() -> Unit)? = null,
    onError: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val shouldPlay by rememberUpdatedState(isPlaying)
    val handleError by rememberUpdatedState(onError)
    val handleFirstFrame by rememberUpdatedState(onFirstFrame)
    var isVideoReady by remember(canvasUrl, clipStartMs, clipEndMs) { mutableStateOf(false) }

    val player = remember(canvasUrl, clipStartMs, clipEndMs, useYouTubeHeaders, dataSourceFactory, follow) {
        val isAppleStream = canvasUrl.contains("apple.com") || canvasUrl.contains("itunes.apple.com")
        val httpDataSourceFactory = if (useYouTubeHeaders) {
            OkHttpDataSource.Factory(ProxyManager.getOkHttpClient())
                .setDefaultRequestProperties(YoutubeAudioResolver.requestHeaders(canvasUrl))
        } else {
            DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(8000)
                .apply {
                    if (isAppleStream) {
                        setDefaultRequestProperties(
                            mapOf(
                                "Origin" to "https://music.apple.com",
                                "Referer" to "https://music.apple.com/",
                                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
                            )
                        )
                    }
                }
        }

        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(dataSourceFactory ?: DefaultDataSource.Factory(context, httpDataSourceFactory))

        val mediaItem = MediaItem.Builder()
            .setUri(canvasUrl)
            .apply {
                if (clipEndMs != null) {
                    setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clipStartMs)
                            .setEndPositionMs(clipEndMs)
                            .build()
                    )
                }
                if (canvasUrl.contains(".m3u8")) {
                    setMimeType(MimeTypes.APPLICATION_M3U8)
                }
            }
            .build()

        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    // This player renders a full-screen background that is blurred by 40dp on
                    // top of being a decorative layer: maximum-bitrate decoding was burning GPU
                    // and memory for detail nobody can see while the main audio player runs.
                    // Capping at 720p keeps the visual result identical under that blur.
                    .setMaxVideoSize(1280, 720)
                    .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            )
        }

        ExoPlayer.Builder(context, videoRenderers(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, false)
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                repeatMode = if (follow == null) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = 0f
                playWhenReady = isPlaying
                if (follow != null) setMediaItem(mediaItem, follow.positionMs()) else setMediaItem(mediaItem)
                prepare()
            }
    }

    LaunchedEffect(player, isPlaying) {
        if (isPlaying) {
            player.play()
        } else {
            player.pause()
        }
    }

    if (follow != null) LaunchedEffect(player, follow) { keepWithSong(player, follow) }

    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (shouldPlay) player.play()
                Lifecycle.Event.ON_PAUSE -> player.pause()
                else -> Unit
            }
        }
        val playerListener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                isVideoReady = true
                handleFirstFrame?.invoke()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && player.videoSize.width > 0) {
                    isVideoReady = true
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isVideoReady = false
                handleError?.invoke()
                android.util.Log.w("AnimatedArtwork", "Unable to play animated artwork (code ${error.errorCode})")
            }
        }
        player.addListener(playerListener)
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            player.removeListener(playerListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    // Black bars that are part of the video are cut off once found, with a short zoom.
    var view by remember(player) { mutableStateOf<TextureView?>(null) }
    var bars by remember(player) { mutableStateOf(Bars.None) }
    val sides by animateFloatAsState(bars.sides, tween(BARS_ZOOM_MS), label = "side_bars")
    val ends by animateFloatAsState(bars.ends, tween(BARS_ZOOM_MS), label = "end_bars")
    if (trimBars) {
        LaunchedEffect(player, view, isPlaying) {
            val shown = view
            if (shown != null && isPlaying) findBars(player, shown) { bars = it }
        }
        LaunchedEffect(view) {
            snapshotFlow { Bars(sides, ends) }.collect { (view?.tag as? VideoFit)?.trim(it) }
        }
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (isVideoReady) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "canvas_video_alpha"
    )

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    player.setVideoTextureView(this)
                    val listener = object : Player.Listener, View.OnLayoutChangeListener, VideoFit {
                        private var videoWidth = 0
                        private var videoHeight = 0
                        private var trimmed = Bars.None

                        override fun trim(bars: Bars) {
                            trimmed = bars
                            applyMatrix()
                        }

                        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                            videoWidth = videoSize.width
                            videoHeight = videoSize.height
                            applyMatrix()
                        }

                        override fun onLayoutChange(
                            v: View, l: Int, t: Int, r: Int, b: Int,
                            ol: Int, ot: Int, or: Int, ob: Int
                        ) {
                            applyMatrix()
                        }

                        private fun applyMatrix() {
                            if (videoWidth <= 0 || videoHeight <= 0) return
                            val viewWidth = width.toFloat()
                            val viewHeight = height.toFloat()
                            if (viewWidth <= 0 || viewHeight <= 0) return

                            // The part of the video between its bars covers the view.
                            val scale = maxOf(
                                viewWidth / (videoWidth * (1 - 2 * trimmed.sides)),
                                viewHeight / (videoHeight * (1 - 2 * trimmed.ends)),
                            )
                            val scaleX = videoWidth * scale / viewWidth
                            val scaleY = videoHeight * scale / viewHeight

                            val matrix = Matrix()
                            matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
                            setTransform(matrix)
                        }
                    }
                    addOnLayoutChangeListener(listener)
                    player.addListener(listener)
                    tag = listener
                }
            },
            update = { textureView ->
                player.setVideoTextureView(textureView)
                view = textureView
            },
            onRelease = { textureView ->
                player.clearVideoTextureView(textureView)
                val listener = textureView.tag as? Player.Listener
                if (listener != null) {
                    player.removeListener(listener)
                }
                if (listener is View.OnLayoutChangeListener) {
                    textureView.removeOnLayoutChangeListener(listener)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(videoAlpha)
        )
    }
}

/** A video view whose picture can be enlarged until its black bars are outside of it. */
private interface VideoFit {
    fun trim(bars: Bars)
}

/** Looks at the pictures [view] shows every now and then until cancelled, and reports the black bars in them. */
private suspend fun findBars(player: Player, view: TextureView, onBars: (Bars) -> Unit) {
    val finder = BlackBars()
    var picture: Bitmap? = null
    try {
        while (true) {
            delay(BARS_LOOK_MS)
            val size = player.videoSize
            if (!view.isAvailable || size.width <= 0 || size.height <= 0) continue
            val height = BARS_LOOK_SIZE * size.height / size.width
            if (height < 1) continue
            val target = picture?.takeIf { it.height == height }
                ?: Bitmap.createBitmap(BARS_LOOK_SIZE, height, Bitmap.Config.ARGB_8888).also { picture?.recycle(); picture = it }
            view.getBitmap(target)
            onBars(finder.look(target.width, target.height) { x, y ->
                val pixel = target.getPixel(x, y)
                maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)
            })
        }
    } finally {
        picture?.recycle()
    }
}

private const val BARS_ZOOM_MS = 600
private const val BARS_LOOK_SIZE = 320
private const val BARS_LOOK_MS = 400L

/** Holds [player] on the song until cancelled: by its speed for a small drift, by a seek for a large one. */
private suspend fun keepWithSong(player: Player, song: FollowedSong) {
    var seekedAt = 0L
    var lastTarget = song.positionMs()
    while (true) {
        delay(FOLLOW_CHECK_MS)
        val target = song.positionMs()
        val jumped = abs(target - lastTarget) > FOLLOW_JUMP_MS
        lastTarget = target
        // A song that outlasts its video keeps the last picture.
        val length = player.duration
        if (length != C.TIME_UNSET && target >= length) continue
        val now = SystemClock.elapsedRealtime()
        val ready = player.playbackState == Player.STATE_READY
        when (val correction = correctionFor(player.currentPosition - target, song.speed())) {
            // Seeking again while the last one still loads would never let it finish.
            Correction.Seek -> if (jumped || now - seekedAt > FOLLOW_SEEK_SETTLE_MS) {
                player.seekTo(target)
                seekedAt = now
            }
            is Correction.Speed -> if (ready && player.playbackParameters.speed != correction.value) {
                player.setPlaybackSpeed(correction.value)
            }
        }
    }
}

private const val FOLLOW_CHECK_MS = 200L
private const val FOLLOW_JUMP_MS = 1_500L
private const val FOLLOW_SEEK_SETTLE_MS = 4_000L

/** A themed note on the container colour, shown while the cover loads and when there is none. */
@Composable
internal fun ArtworkPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = minOf(maxWidth, maxHeight) * 0.4f
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(side)
            )
        }
    }
}
