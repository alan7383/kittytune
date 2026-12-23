package com.alananasss.kittytune.ui.profile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.alananasss.kittytune.ui.player.slider.PlayerSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.alananasss.kittytune.ui.player.cover.videoRenderers
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.compose.runtime.mutableIntStateOf
import com.alananasss.kittytune.data.network.ProxyManager
import com.alananasss.kittytune.data.YoutubeAudioResolver
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.artist.ArtistClips
import com.alananasss.kittytune.data.artist.Clip
import com.alananasss.kittytune.data.together.Together
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * An artist's music videos, watched right here in a dialog styled after KittyTuneDesktop:
 * tap one to watch, pausing the background music, with easy dismiss, fullscreen, and video controls.
 */
@Composable
fun ArtistClipsSection(
    artistName: String,
    playerViewModel: PlayerViewModel,
    owner: com.alananasss.kittytune.domain.User? = null,
    profileViewModel: ProfileViewModel? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    val found by produceState(initialValue = emptyList<Clip>(), artistName) {
        value = ArtistClips.clipsFor(artistName)
    }
    // The videos are found by name. On the page of a SoundCloud account that may only share its name with the
    // artist (not verified, and no streaming profile confirmed by its songs, see ArtistReach.profileFor), only
    // videos of its own songs are kept.
    val ownTitles = remember(profileViewModel?.popularTracks?.size, profileViewModel?.allTracks?.size, owner?.id) {
        profileViewModel?.ownTrackTitles.orEmpty()
    }
    val trusted = owner == null || profileViewModel == null || profileViewModel.isSpotifyProfile || owner.verified
    val confirmed = owner != null && !trusted &&
        com.alananasss.kittytune.ui.common.rememberArtistProfileFor(owner, ownTitles, trusted = false) != null
    val open = trusted || confirmed
    val clips = remember(found, ownTitles, open) { if (open) found else ArtistClips.ofOwnSongs(found, ownTitles) }
    LaunchedEffect(clips) {
        if (clips.isNotEmpty()) ArtistClips.prefetchShelf(clips)
    }
    if (clips.isEmpty()) return
    var watching by remember { mutableStateOf<Clip?>(null) }

    Column(Modifier.fillMaxWidth()) {
        ClipsSectionHeader(title = stringResource(R.string.artist_clips_title), onSeeAll = onSeeAll.takeIf { open })
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(clips, key = { it.url }) { clip ->
                ClipCard(clip, onClick = hapticAction(HapticKind.UI) { watching = clip })
            }
        }
    }

    watching?.let { clip ->
        ClipPlayerDialog(clip = clip, playerViewModel = playerViewModel, onDismiss = { watching = null })
    }
}

/**
 * Clips on the home page: the videos of the artists the listener plays most (round 3 of the tester's list, 24). The
 * artists come from the liked songs, the most liked first, and each one's clips are looked up once and kept.
 */
@Composable
fun HomeClipsShelf(
    playerViewModel: PlayerViewModel,
    clips: List<Clip> = ArtistClips.homeClips.collectAsState().value,
    onSeeAll: (() -> Unit)? = null,
) {
    val orderedClips = remember(clips) { ArtistClips.orderHomeClipsByDate(clips) }
    var watching by remember { mutableStateOf<Clip?>(null) }
    LaunchedEffect(orderedClips) {
        if (orderedClips.isNotEmpty()) ArtistClips.prefetchShelf(orderedClips)
    }
    if (orderedClips.isEmpty()) return

    Column(Modifier.fillMaxWidth()) {
        ClipsSectionHeader(title = stringResource(R.string.home_clips_title), onSeeAll = onSeeAll)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(orderedClips, key = { it.url }) { clip ->
                ClipCard(clip, onClick = hapticAction(HapticKind.UI) { watching = clip })
            }
        }
    }

    watching?.let { clip ->
        ClipPlayerDialog(clip = clip, playerViewModel = playerViewModel, onDismiss = { watching = null })
    }
}

@Composable
private fun ClipsSectionHeader(title: String, onSeeAll: (() -> Unit)?) {
    com.alananasss.kittytune.ui.home.ShelfHeader(
        title = title,
        subtitle = null,
        icon = androidx.compose.material.icons.Icons.Rounded.SlowMotionVideo,
        accent = com.alananasss.kittytune.ui.home.shelfAccent(1),
        onSeeAll = onSeeAll,
    )
}

/**
 * Full grid of clips (opened by tapping the "Clips" heading on an artist's page or the home screen),
 * with sort pills to switch between newest, popular, oldest, and title.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AllClipsScreen(
    title: String,
    clips: List<Clip>,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    isLoading: Boolean = false,
    initialSort: ArtistOrder.ClipSort = ArtistOrder.ClipSort.NEWEST,
) {
    var sort by rememberSaveable { mutableStateOf(initialSort) }
    val ordered = remember(clips, sort) { ArtistOrder.sortClips(sort, clips) }
    var watching by remember { mutableStateOf<Clip?>(null) }
    LaunchedEffect(ordered) {
        if (ordered.isNotEmpty()) ArtistClips.prefetchShelf(ordered)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (isLoading && ordered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 160.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "sort") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(ArtistOrder.ClipSort.entries) { option ->
                            val selected = option == sort
                            if (selected) {
                                Button(
                                    onClick = hapticAction(HapticKind.UI) { sort = option },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp),
                                ) {
                                    Text(
                                        stringResource(option.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = hapticAction(HapticKind.UI) { sort = option },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp),
                                ) {
                                    Text(
                                        stringResource(option.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                items(ordered, key = { it.url }) { clip ->
                    ClipCard(
                        clip = clip,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = hapticAction(HapticKind.UI) { watching = clip },
                    )
                }
                if (isLoading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "loading_more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        }
                    }
                }
            }
        }
    }

    watching?.let { clip ->
        ClipPlayerDialog(clip = clip, playerViewModel = playerViewModel, onDismiss = { watching = null })
    }
}

@Composable
private fun ClipCard(
    clip: Clip,
    modifier: Modifier = Modifier.width(CLIP_CARD_WIDTH),
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .pressScale(interaction)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick
                )
        ) {
            AsyncImage(
                model = clip.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .size(48.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                formatClock(clip.durationSec * 1000),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            clip.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (clip.viewCount > 0) {
            Text(
                stringResource(R.string.artist_clip_views, formatCompactNumber(clip.viewCount)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * A clip playing in a dedicated dialog matching KittyTuneDesktop:
 * music pauses during playback and resumes cleanly upon dismiss; title, uploader and close button
 * in the header; fullscreen toggle; audio scrubber and volume toggle.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClipPlayerDialog(clip: Clip, playerViewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val prefs = remember(context) { PlayerPreferences(context) }
    var quality by remember { mutableIntStateOf(prefs.getClipMaxHeight()) }
    var showQuality by remember { mutableStateOf(false) }
    var streams by remember(clip) { mutableStateOf(emptyList<ArtistClips.ClipStream>()) }
    var attempt by remember(clip) { mutableIntStateOf(0) }
    var reload by remember(clip) { mutableIntStateOf(0) }
    var resumePosition by remember(clip) { mutableLongStateOf(0L) }
    var resumePlaying by remember(clip) { mutableStateOf(true) }
    val choices = remember(streams, quality) { ArtistClips.playbackOrder(streams, quality) }
    val stream = choices.getOrNull(attempt)
    val choiceCount by rememberUpdatedState(choices.size)
    var failed by remember(clip) { mutableStateOf(false) }
    var isFullscreen by remember(clip) { mutableStateOf(false) }
    var isPaused by remember(clip) { mutableStateOf(false) }
    var hasEnded by remember(clip) { mutableStateOf(false) }
    var muted by remember(clip) { mutableStateOf(false) }
    var positionMs by remember(clip) { mutableLongStateOf(0L) }
    var durationMs by remember(clip) { mutableLongStateOf(0L) }
    var videoAspectRatio by remember(clip) { mutableFloatStateOf(16f / 9f) }

    LaunchedEffect(clip, reload) {
        streams = ArtistClips.streams(clip, fresh = reload > 0)
        failed = ArtistClips.playbackOrder(streams, quality).isEmpty()
    }

    // Pause current music and stop together listening while watching a clip; resume when leaving
    var wasPlaying by remember(clip) { mutableStateOf(false) }
    DisposableEffect(clip) {
        wasPlaying = playerViewModel.isPlaying
        Together.stopListening()
        playerViewModel.pause()
        onDispose {
            if (wasPlaying && !playerViewModel.isPlaying) playerViewModel.togglePlayPause()
        }
    }

    // Configure ExoPlayer with OkHttpDataSource (supports HTTP/2 and modern TLS) and proper YouTube client headers to prevent HTTP 403
    val dataSourceFactory = remember(context) {
        val okHttpClient = ProxyManager.getOkHttpClient().newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val builder = req.newBuilder()
                YoutubeAudioResolver.requestHeaders(url).forEach { (name, value) -> builder.header(name, value) }
                chain.proceed(builder.build())
            }
            .build()
        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
        DefaultDataSource.Factory(context, httpDataSourceFactory)
    }
    val player = remember(clip, dataSourceFactory) {
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context, videoRenderers(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 250, 1_000)
                    .build()
            )
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val pixelRatio = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f
                    videoAspectRatio = (videoSize.width.toFloat() * pixelRatio) / videoSize.height.toFloat()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPaused = !isPlaying && player.playbackState == Player.STATE_READY
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                    if (player.videoSize.width > 0 && player.videoSize.height > 0) {
                        val vs = player.videoSize
                        val pixelRatio = if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1f
                        videoAspectRatio = (vs.width.toFloat() * pixelRatio) / vs.height.toFloat()
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    hasEnded = true
                    isPaused = true
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                resumePosition = player.currentPosition.coerceAtLeast(0L)
                resumePlaying = player.playWhenReady
                if (attempt + 1 < choiceCount) {
                    attempt++
                } else {
                    failed = true
                }
            }
        }
        player.addListener(listener)
        if (player.videoSize.width > 0 && player.videoSize.height > 0) {
            val vs = player.videoSize
            val pixelRatio = if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1f
            videoAspectRatio = (vs.width.toFloat() * pixelRatio) / vs.height.toFloat()
        }
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(stream, attempt, quality) {
        val selected = stream ?: return@LaunchedEffect
        failed = false
        val factory = ProgressiveMediaSource.Factory(dataSourceFactory)
        val video = factory.createMediaSource(MediaItem.fromUri(selected.videoUrl))
        val media = selected.audioUrl?.let { url ->
            MergingMediaSource(true, true, video, factory.createMediaSource(MediaItem.fromUri(url)))
        } ?: video
        player.setMediaSource(media, resumePosition)
        player.playWhenReady = resumePlaying && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
        player.prepare()
    }

    LaunchedEffect(lifecycle) {
        if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED) && player.playWhenReady) {
            player.pause()
        }
    }

    // Progress updates
    LaunchedEffect(player, isPaused) {
        while (true) {
            if (!isPaused) positionMs = player.currentPosition.coerceAtLeast(0L)
            delay(250)
        }
    }

    BackHandler(enabled = true) {
        if (isFullscreen) isFullscreen = false else onDismiss()
    }

    Dialog(
        onDismissRequest = {
            if (isFullscreen) isFullscreen = false else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = !isFullscreen,
        )
    ) {
        val view = LocalView.current

        SideEffect {
            val dialogWindow = findDialogWindow(view)
            if (dialogWindow != null) {
                if (isFullscreen) {
                    dialogWindow.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    dialogWindow.setDimAmount(0f)
                } else {
                    dialogWindow.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    dialogWindow.setDimAmount(0.6f)
                }
            }
        }

        DisposableEffect(isFullscreen, view) {
            val dialogWindow = findDialogWindow(view)
            if (isFullscreen) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                dialogWindow?.let { win ->
                    WindowCompat.setDecorFitsSystemWindows(win, false)
                    val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
                activity?.window?.let { actWin ->
                    val insetsController = WindowCompat.getInsetsController(actWin, actWin.decorView)
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
            } else {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                dialogWindow?.let { win ->
                    val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
                activity?.window?.let { actWin ->
                    val insetsController = WindowCompat.getInsetsController(actWin, actWin.decorView)
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            onDispose {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity?.window?.let { actWin ->
                    val insetsController = WindowCompat.getInsetsController(actWin, actWin.decorView)
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        Surface(
            shape = if (isFullscreen) RectangleShape else RoundedCornerShape(28.dp),
            color = if (isFullscreen) Color.Black else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 640.dp)
                    .padding(12.dp)
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFullscreen) Modifier.fillMaxHeight() else Modifier)
                    .padding(if (isFullscreen) 0.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 12.dp)
            ) {
                if (!isFullscreen) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = clip.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (clip.uploader.isNotBlank()) {
                                Text(
                                    text = clip.uploader,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box {
                            TextButton(onClick = { showQuality = true }) {
                                Text(stringResource(R.string.artist_clip_resolution, quality))
                            }
                            DropdownMenu(expanded = showQuality, onDismissRequest = { showQuality = false }) {
                                listOf(360, 720, 1080, 1440, 2160).forEach { height ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.artist_clip_resolution, height)) },
                                        onClick = {
                                            showQuality = false
                                            if (quality != height) {
                                                resumePosition = player.currentPosition.coerceAtLeast(0L)
                                                resumePlaying = player.playWhenReady || failed
                                                player.stop()
                                                quality = height
                                                prefs.setClipMaxHeight(height)
                                                attempt = 0
                                                failed = streams.isNotEmpty() &&
                                                    ArtistClips.playbackOrder(streams, height).isEmpty()
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            shapes = IconButtonDefaults.shapes()
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.btn_close)
                            )
                        }
                    }
                }

                Box(
                    modifier = (if (isFullscreen) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)))
                        .background(Color.Black)
                        .pointerInput(clip, isFullscreen, failed) {
                            detectTapGestures(
                                onDoubleTap = { isFullscreen = !isFullscreen },
                                onTap = {
                                    if (!failed) {
                                        if (hasEnded) {
                                            player.seekTo(0)
                                            player.play()
                                            hasEnded = false
                                        } else if (player.isPlaying) {
                                            player.pause()
                                        } else {
                                            player.play()
                                        }
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Preserves the natural video aspect ratio without stretching to screen width
                    Box(
                        modifier = Modifier.aspectRatio(videoAspectRatio),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    player.setVideoTextureView(this)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (stream == null && !failed) {
                            AsyncImage(
                                model = clip.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    if (failed) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.artist_clip_failed),
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            FilledTonalButton(
                                onClick = hapticAction(HapticKind.UI) {
                                    failed = false
                                    streams = emptyList()
                                    resumePlaying = true
                                    attempt = 0
                                    reload++
                                },
                                shapes = ButtonDefaults.shapes()
                            ) {
                                Text(stringResource(R.string.btn_retry))
                            }
                        }
                    }

                    if (isFullscreen) {
                        IconButton(
                            onClick = hapticAction(HapticKind.UI) { isFullscreen = false },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .safeDrawingPadding()
                                .padding(16.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.btn_close)
                            )
                        }
                    }
                }

                Box(
                    modifier = if (isFullscreen) {
                        Modifier
                            .fillMaxWidth()
                            .safeDrawingPadding()
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                ) {
                    ClipControls(
                        isPaused = isPaused,
                        hasEnded = hasEnded,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        muted = muted,
                        isFullscreen = isFullscreen,
                        isLoading = stream == null && !failed,
                        onTogglePause = {
                            if (hasEnded) {
                                player.seekTo(0)
                                player.play()
                                hasEnded = false
                            } else if (player.isPlaying) {
                                player.pause()
                            } else {
                                player.play()
                            }
                        },
                        onSeek = { targetMs ->
                            player.seekTo(targetMs)
                            positionMs = targetMs
                        },
                        onToggleMute = {
                            muted = !muted
                            player.volume = if (muted) 0f else 1f
                        },
                        onToggleFullscreen = {
                            isFullscreen = !isFullscreen
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClipControls(
    isPaused: Boolean,
    hasEnded: Boolean,
    positionMs: Long,
    durationMs: Long,
    muted: Boolean,
    isFullscreen: Boolean,
    isLoading: Boolean,
    onTogglePause: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val duration = durationMs.coerceAtLeast(1L)
    var draggedPosition by remember { mutableStateOf<Float?>(null) }
    val context = LocalContext.current
    val sliderStyle = remember(context) { PlayerPreferences(context).getPlayerSliderStyle() }
    val isClipPlaying = !isPaused && !hasEnded && !isLoading

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        FilledIconButton(
            onClick = onTogglePause,
            enabled = !isLoading,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = when {
                    hasEnded -> Icons.Rounded.Replay
                    isPaused -> Icons.Rounded.PlayArrow
                    else -> Icons.Rounded.Pause
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = formatClock(draggedPosition?.let { (it * duration).toLong() } ?: positionMs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = if (isFullscreen) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
        )
        PlayerSlider(
            value = draggedPosition ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { draggedPosition = it },
            onValueChangeFinished = {
                draggedPosition?.let { onSeek((it * duration).toLong()) }
                draggedPosition = null
            },
            sliderStyle = sliderStyle,
            isPlaying = isClipPlaying,
            enabled = durationMs > 0,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = formatClock(durationMs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = if (isFullscreen) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
        )
        IconButton(
            onClick = onToggleMute,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = if (isFullscreen) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        IconButton(
            onClick = onToggleFullscreen,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = null,
                tint = if (isFullscreen) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun findDialogWindow(view: View): Window? {
    var parent: ViewParent? = view.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) {
            return parent.window
        }
        parent = parent.parent
    }
    return (view.parent as? DialogWindowProvider)?.window
}

private val CLIP_CARD_WIDTH = 260.dp

private fun formatClock(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val minutes = (totalSec / 60) % 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}

private fun formatCompactNumber(count: Long): String {
    return when {
        count >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        else -> String.format(Locale.getDefault(), "%,d", count)
    }
}
