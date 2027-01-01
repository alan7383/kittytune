package com.alananasss.kittytune.wear.presentation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MobileOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.touchTargetAwareSize
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.presentation.components.CookieShape
import com.alananasss.kittytune.wear.presentation.components.PlaybackControls
import com.alananasss.kittytune.wear.presentation.components.WavyProgressRing
import com.alananasss.kittytune.wear.presentation.theme.WearBackground
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer
import com.alananasss.kittytune.wear.presentation.volume.rotaryVolumeControl
import kotlinx.coroutines.delay

/** How long a transient error stays on screen before it clears itself. */
private const val ERROR_DISPLAY_MS = 3_500L

/** How long the volume takes the place of the title after a turn of the crown. */
private const val VOLUME_DISPLAY_MS = 1_500L

private const val COVER_FADE_MS = 450

private val INFO_TOUCH_HEIGHT = 48.dp

/** What the user can do from the watch, in one place so that the screens stay stateless. */
class PlaybackActions(
    val onPlayPause: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onVolumeChange: (Float) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    /** From wherever the song is by then: turns of the crown come faster than the screen redraws. */
    val onSeekBy: (Long) -> Unit = {},
    val onOpenLibrary: () -> Unit = {},
    val onToggleLike: () -> Unit = {},
    val onToggleShuffle: () -> Unit = {},
    val onCycleRepeat: () -> Unit = {},
    val onShowOptions: (Boolean) -> Unit = {},
    val onSelectTarget: (TargetDeviceInfo) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/**
 * Where things sit on the round face, as shares of its width measured from the centre. The two outer actions sit
 * higher than the middle one, following the curve of the glass.
 */
object PlaybackScreenDefaults {
    const val SIDE_ACTION_X = 0.25f
    const val SIDE_ACTION_Y = 0.266f
    const val MIDDLE_ACTION_Y = 0.345f
    const val ACTION_SIZE = 0.175f
    const val TITLE_WIDTH = 0.60f
    const val ARTIST_WIDTH = 0.70f

    /** The title block sits between the time and the controls. */
    const val INFO_TOP = 0.125f
    const val INFO_BOTTOM = 0.322f

    /** The largest text size the title block has room for; bigger settings still apply in the lists. */
    const val MAX_FONT_SCALE = 1.12f
}

@Composable
fun PlaybackScreen(
    viewModel: PlaybackViewModel, modifier: Modifier = Modifier, cover: ImageBitmap? = null, onOpenLibrary: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val currentOnOpenLibrary by rememberUpdatedState(onOpenLibrary)
    val actions = remember(viewModel) {
        PlaybackActions(
            onPlayPause = viewModel::onPlayPause,
            onNext = viewModel::onNext,
            onPrevious = viewModel::onPrevious,
            onVolumeChange = viewModel::onSetVolume,
            onSeek = viewModel::onSeek,
            onSeekBy = viewModel::onSeekBy,
            onOpenLibrary = { currentOnOpenLibrary() },
            onToggleLike = viewModel::onToggleLike,
            onToggleShuffle = viewModel::onToggleShuffle,
            onCycleRepeat = viewModel::onCycleRepeat,
            onShowOptions = viewModel::onShowTargetPicker,
            onSelectTarget = viewModel::onSelectTarget,
            onDismissError = viewModel::onDismissError,
            onRetry = viewModel::onSyncRequest,
        )
    }
    PlaybackScreen(uiState, actions, modifier, cover)
}

@Composable
fun PlaybackScreen(
    uiState: WearPlaybackUiState,
    actions: PlaybackActions,
    modifier: Modifier = Modifier,
    cover: ImageBitmap? = null,
) {
    var volumeOpen by rememberSaveable { mutableStateOf(false) }
    var seekOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.error) {
        // Missing headphones are not a passing error: it goes away when they are there.
        if (uiState.error != null && uiState.error != PlaybackError.NO_HEADPHONES) {
            delay(ERROR_DISPLAY_MS)
            actions.onDismissError()
        }
    }

    ScreenScaffold(modifier = modifier, timeText = { TimeText(backgroundColor = Color.Transparent) }) {
        if (uiState.hasTrack) {
            NowPlaying(uiState, actions, cover, onOpenSeek = { seekOpen = true })
        } else {
            NothingPlaying(uiState, actions)
        }
    }
    Dialog(visible = uiState.isTargetPickerVisible, onDismissRequest = { actions.onShowOptions(false) }) {
        OptionsScreen(
            uiState, actions,
            onOpenSeek = { seekOpen = true },
            onOpenVolume = { volumeOpen = true },
        )
    }
    // After the options, which they open over.
    Dialog(visible = seekOpen, onDismissRequest = { seekOpen = false }) {
        SeekScreen(uiState, actions, cover)
    }
    Dialog(visible = volumeOpen, onDismissRequest = { volumeOpen = false }) {
        VolumeScreen(uiState.volume, actions.onVolumeChange)
    }
}

@Composable
private fun NowPlaying(
    uiState: WearPlaybackUiState,
    actions: PlaybackActions,
    cover: ImageBitmap?,
    onOpenSeek: () -> Unit,
) {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val colors = MaterialTheme.colorScheme
    val showsVolume = showsVolume(uiState.volumeRevision)
    val now = rememberNow(uiState)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WearBackground)
            .rotaryVolumeControl(uiState.volume, actions.onVolumeChange),
        contentAlignment = Alignment.Center,
    ) {
        CoverBackdrop(cover)

        val ringValue by animateFloatAsState(
            if (showsVolume) uiState.volume else uiState.progressFraction(now),
            if (showsVolume) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
            label = "ring",
        )
        val position = stringResource(
            R.string.status_position,
            formatDuration(uiState.currentPositionMs(now) / 1000), formatDuration(uiState.durationMs / 1000),
        )
        WavyProgressRing(
            progress = { ringValue },
            wavy = uiState.isPlaying && !showsVolume,
            color = if (showsVolume) colors.tertiary else colors.primary,
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = position
                progressBarRangeInfo = ProgressBarRangeInfo(uiState.progressFraction(now), 0f..1f)
            },
        )

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = screen * PlaybackScreenDefaults.INFO_BOTTOM - INFO_TOUCH_HEIGHT)
                .height(INFO_TOUCH_HEIGHT)
                .clickable(
                    interactionSource = null, indication = null,
                    enabled = uiState.durationMs > 0L, role = Role.Button,
                    onClickLabel = stringResource(R.string.seek_title), onClick = onOpenSeek,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Only the finger gets the extra room above the title; the text stays between the time and the controls.
            Box(
                Modifier.height(screen * (PlaybackScreenDefaults.INFO_BOTTOM - PlaybackScreenDefaults.INFO_TOP)),
                contentAlignment = Alignment.Center,
            ) { TrackInfo(uiState, showsVolume, screen) }
        }

        PlaybackControls(
            isPlaying = uiState.isPlaying,
            isLoading = uiState.isLoading,
            canSkip = uiState.isConnected,
            onPlayPause = actions.onPlayPause,
            onNext = actions.onNext,
            onPrevious = actions.onPrevious,
            screen = screen,
        )

        ActionButton(
            icon = if (uiState.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            label = stringResource(if (uiState.isLiked) R.string.action_unlike else R.string.action_like),
            onClick = actions.onToggleLike,
            screen = screen,
            selected = uiState.isLiked,
            enabled = uiState.isConnected,
            modifier = Modifier.offset(
                -screen * PlaybackScreenDefaults.SIDE_ACTION_X, screen * PlaybackScreenDefaults.SIDE_ACTION_Y
            ),
        )
        ActionButton(
            icon = Icons.Rounded.LibraryMusic,
            label = stringResource(R.string.library_title),
            onClick = actions.onOpenLibrary,
            screen = screen,
            modifier = Modifier.offset(y = screen * PlaybackScreenDefaults.MIDDLE_ACTION_Y),
        )
        // The device's own icon says at a glance that the phone is not the one playing.
        ActionButton(
            icon = if (uiState.isPhone) Icons.Rounded.MoreHoriz else uiState.selectedTarget.icon,
            label = stringResource(R.string.options_title),
            onClick = { actions.onShowOptions(true) },
            screen = screen,
            modifier = Modifier.offset(
                screen * PlaybackScreenDefaults.SIDE_ACTION_X, screen * PlaybackScreenDefaults.SIDE_ACTION_Y
            ),
        )
    }
}

/** The cover fills the face, darkened towards the edge so that it melts into the bezel and the text stays readable. */
@Composable
internal fun CoverBackdrop(cover: ImageBitmap?) {
    Crossfade(cover, animationSpec = tween(COVER_FADE_MS), label = "cover") { image ->
        if (image != null) {
            Box(Modifier.fillMaxSize()) {
                Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.radialGradient(
                            0f to Color.Black.copy(alpha = 0.50f),
                            0.62f to Color.Black.copy(alpha = 0.66f),
                            1f to Color.Black.copy(alpha = 0.90f),
                        )
                    )
                )
            }
        }
    }
}

/** Keeps the largest text settings from pushing a fixed layout off the round face. */
@Composable
internal fun WithRoomForText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtMost(PlaybackScreenDefaults.MAX_FONT_SCALE)
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), content = content)
}

@Composable
private fun TrackInfo(uiState: WearPlaybackUiState, showsVolume: Boolean, screen: Dp) {
    val colors = MaterialTheme.colorScheme
    WithRoomForText {
        AnimatedContent(
            targetState = showsVolume,
            transitionSpec = {
                (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut())
            },
            contentAlignment = Alignment.Center,
            label = "info",
        ) { volume ->
            if (volume) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(volumeIcon(uiState.volume), contentDescription = null, Modifier.size(22.dp), tint = colors.tertiary)
                    Text(
                        "${VolumeSanitizer.toPercentage(uiState.volume)}%",
                        style = MaterialTheme.typography.numeralExtraSmall, color = colors.tertiary, maxLines = 1,
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        uiState.title.ifBlank { stringResource(R.string.track_unknown_title) },
                        // A few passes are enough to read it: an endless marquee would keep the watch awake.
                        Modifier
                            .width(screen * PlaybackScreenDefaults.TITLE_WIDTH)
                            .fadingSides()
                            .basicMarquee(iterations = 3),
                        color = colors.onBackground,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    val error = uiState.error
                    val status = when {
                        error != null -> stringResource(error.message())
                        uiState.connectionStatus == ConnectionStatus.CONNECTING -> stringResource(R.string.status_connecting)
                        !uiState.isConnected -> stringResource(R.string.status_disconnected)
                        else -> null
                    }
                    Text(
                        status ?: uiState.artist.ifBlank { stringResource(R.string.track_unknown_artist) },
                        Modifier.widthIn(max = screen * PlaybackScreenDefaults.ARTIST_WIDTH),
                        color = if (error != null || uiState.isOffline) colors.error else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Lets a scrolling title fade in and out at its sides instead of being cut through a letter. */
internal fun Modifier.fadingSides(): Modifier = graphicsLayer {
    clip = true
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithContent {
    drawContent()
    val edge = 6.dp.toPx() / size.width
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, edge to Color.Black, 1 - edge to Color.Black, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}

/** A small round action; once [selected] it turns into a tinted rounded square, as toggles do in Expressive. */
@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    screen: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val size = screen * PlaybackScreenDefaults.ACTION_SIZE
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.touchTargetAwareSize(size),
        enabled = enabled,
        shapes = if (selected) IconButtonDefaults.animatedShapes(RoundedCornerShape(size * 0.32f), RoundedCornerShape(size * 0.2f))
        else IconButtonDefaults.animatedShapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (selected) colors.tertiary else colors.surfaceContainerHigh.copy(alpha = 0.85f),
            contentColor = if (selected) colors.onTertiary else colors.onSurface,
        ),
    ) {
        Icon(icon, label, Modifier.size(size * 0.56f))
    }
}

/** Nothing to show yet: says what to do about it, with the one button that helps along the bottom edge. */
@Composable
private fun NothingPlaying(uiState: WearPlaybackUiState, actions: PlaybackActions) {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val colors = MaterialTheme.colorScheme
    val connecting = uiState.connectionStatus == ConnectionStatus.CONNECTING
    val offline = uiState.isOffline
    WithRoomForText { Box(Modifier.fillMaxSize().background(WearBackground)) {
        Column(
            Modifier.align(Alignment.TopCenter).offset(y = screen * 0.14f).width(screen * 0.74f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(screen * 0.24f).background(
                    if (offline) colors.errorContainer else colors.primaryContainer, CookieShape(indent = 0.08f)
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (offline) Icons.Rounded.MobileOff else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    Modifier.size(screen * 0.12f),
                    tint = if (offline) colors.onErrorContainer else colors.onPrimaryContainer,
                )
            }
            Text(
                stringResource(
                    when {
                        connecting -> R.string.status_connecting
                        offline -> R.string.status_disconnected
                        else -> R.string.status_no_playback
                    }
                ),
                Modifier.offset(y = 3.dp),
                color = colors.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                uiState.error?.let { stringResource(it.message()) }
                    ?: stringResource(if (connecting || offline) R.string.hint_open_phone else R.string.hint_library),
                Modifier.offset(y = 3.dp),
                color = if (uiState.error != null) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!connecting) {
            EdgeButton(
                onClick = if (offline) actions.onRetry else actions.onOpenLibrary,
                modifier = Modifier.align(Alignment.BottomCenter),
                buttonSize = if (screen < 210.dp) EdgeButtonSize.ExtraSmall else EdgeButtonSize.Small,
            ) {
                Icon(
                    if (offline) Icons.Rounded.Refresh else Icons.Rounded.LibraryMusic,
                    stringResource(if (offline) R.string.action_retry else R.string.library_title),
                )
            }
        }
    } }
}

/** True for a moment after each change of volume. */
@Composable
private fun showsVolume(revision: Long): Boolean {
    var shown by remember { mutableStateOf(false) }
    val first = remember { revision }
    LaunchedEffect(revision) {
        if (revision != first) {
            shown = true
            delay(VOLUME_DISPLAY_MS)
            shown = false
        }
    }
    return shown
}

/** The wall clock, ticking once a second and only while a song plays on a visible screen. */
@Composable
internal fun rememberNow(uiState: WearPlaybackUiState): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(uiState.isPlaying, uiState.timestamp, uiState.trackId) {
        now = System.currentTimeMillis()
        if (uiState.isPlaying) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    now = System.currentTimeMillis()
                    delay(1_000)
                }
            }
        }
    }
    return now
}

internal fun volumeIcon(volume: Float): ImageVector = when (VolumeSanitizer.toPercentage(volume)) {
    0 -> Icons.AutoMirrored.Rounded.VolumeOff
    in 1..49 -> Icons.AutoMirrored.Rounded.VolumeDown
    else -> Icons.AutoMirrored.Rounded.VolumeUp
}

internal fun PlaybackError.message(): Int = when (this) {
    PlaybackError.UNREACHABLE -> R.string.error_unreachable
    PlaybackError.COMMAND_FAILED -> R.string.error_command
    PlaybackError.VOLUME_FAILED -> R.string.error_volume
    PlaybackError.TARGET_FAILED -> R.string.error_target
    PlaybackError.SEEK_FAILED -> R.string.error_seek
    PlaybackError.STREAM_FAILED -> R.string.error_stream
    PlaybackError.NO_HEADPHONES -> R.string.error_headphones
}

/** Formats a second count as m:ss, or h:mm:ss past an hour. */
internal fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
