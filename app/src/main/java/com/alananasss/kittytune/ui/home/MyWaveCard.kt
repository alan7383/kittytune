package com.alananasss.kittytune.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import com.alananasss.kittytune.ui.design.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.alananasss.kittytune.ui.design.FilledTonalIconButton
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.wave.MyWave.WaveMode
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.game.ArcadeLauncher
import com.alananasss.kittytune.ui.player.PlayerViewModel

@Composable
fun MyWaveCard(
    playerViewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    onArcade: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = playerViewModel.isMyWaveActive
    val isLoading = playerViewModel.isWaveLoading

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = scheme.surfaceContainer,
    ) {
        Column {
            WaveHero(
                track = if (isActive) playerViewModel.currentTrack else null,
                isPlaying = isActive && playerViewModel.isPlaying,
                isStarting = isLoading && !isActive,
                onPlayPause = {
                    if (playerViewModel.isMyWaveActive) playerViewModel.togglePlayPause()
                    else playerViewModel.startMyWave()
                },
                onOpenArcade = { onArcade?.invoke() ?: ArcadeLauncher.open() },
            )
            WaveModes(
                selected = playerViewModel.waveMode,
                isRefreshing = isActive && isLoading,
                onSelect = { playerViewModel.startMyWave(it) },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun WaveHero(
    track: Track?,
    isPlaying: Boolean,
    isStarting: Boolean,
    onPlayPause: () -> Unit,
    onOpenArcade: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(18.dp)) {
            val showArtwork = maxWidth >= 264.dp * LocalDensity.current.fontScale
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.wave_title),
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (track == null) {
                            Text(
                                text = stringResource(R.string.wave_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Text(
                                text = track.title?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.untitled_track),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.displayArtist.orEmpty().ifBlank { stringResource(R.string.unknown_artist) },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (showArtwork) {
                        WaveArtwork(track?.artworkUrl, isPlaying, Modifier.size(100.dp))
                    }
                }
                WaveActions(isPlaying, isStarting, onPlayPause, onOpenArcade)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WaveArtwork(artworkUrl: String?, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val angle by animateFloatAsState(
        targetValue = if (isPlaying) 12f else -12f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Wave artwork rotation",
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .rotate(angle)
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(scheme.secondary)
        )
        Box(
            modifier = Modifier
                .fillMaxSize(0.76f)
                .clip(CircleShape)
                .background(scheme.onSecondary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(42.dp),
                tint = scheme.secondary,
            )
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WaveActions(
    isPlaying: Boolean,
    isStarting: Boolean,
    onPlayPause: () -> Unit,
    onOpenArcade: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tonalActionColor = scheme.onSecondaryContainer.copy(alpha = 0.12f).compositeOver(scheme.secondaryContainer)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onPlayPause,
            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            enabled = !isStarting,
            shapes = ButtonDefaults.shapes(
                shape = if (isPlaying) RoundedCornerShape(18.dp) else CircleShape,
                pressedShape = RoundedCornerShape(12.dp),
            ),
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.secondary,
                contentColor = scheme.onSecondary,
                disabledContainerColor = tonalActionColor,
                disabledContentColor = scheme.onSecondaryContainer,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isStarting) {
                    LoadingIndicator(modifier = Modifier.size(24.dp), color = LocalContentColor.current)
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        FilledTonalIconButton(
            onClick = hapticAction(HapticKind.UI, onOpenArcade),
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = tonalActionColor,
                contentColor = scheme.onSecondaryContainer,
            ),
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = stringResource(R.string.arcade_title),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WaveModes(
    selected: WaveMode,
    isRefreshing: Boolean,
    onSelect: (WaveMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val fontScale = LocalDensity.current.fontScale
        val columns = when {
            maxWidth >= 520.dp * fontScale -> 4
            maxWidth >= 252.dp * fontScale -> 2
            else -> 1
        }
        Column {
            WaveMode.entries.chunked(columns).forEach { row ->
                ExpressiveConnectedButtonGroup(
                    options = row,
                    selectedOption = selected,
                    onOptionSelected = onSelect,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    checkedContainerColor = scheme.secondaryContainer,
                    checkedContentColor = scheme.onSecondaryContainer,
                    uncheckedContainerColor = scheme.surfaceContainerHigh,
                    uncheckedContentColor = scheme.onSurfaceVariant,
                    hapticOnSelect = false,
                    iconSpacing = 6.dp,
                    iconProvider = { mode ->
                        if (mode == selected && isRefreshing) {
                            LoadingIndicator(modifier = Modifier.size(18.dp), color = LocalContentColor.current)
                        } else {
                            Icon(
                                imageVector = when (mode) {
                                    WaveMode.BALANCED -> Icons.Rounded.AutoAwesome
                                    WaveMode.FAVORITES -> Icons.Rounded.Favorite
                                    WaveMode.DISCOVER -> Icons.Rounded.Explore
                                    WaveMode.POPULAR -> Icons.AutoMirrored.Rounded.TrendingUp
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    labelProvider = { mode ->
                        Text(
                            text = stringResource(
                                when (mode) {
                                    WaveMode.BALANCED -> R.string.wave_mode_balanced
                                    WaveMode.FAVORITES -> R.string.wave_mode_favorites
                                    WaveMode.DISCOVER -> R.string.wave_mode_discover
                                    WaveMode.POPULAR -> R.string.wave_mode_popular
                                }
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (mode == selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}
