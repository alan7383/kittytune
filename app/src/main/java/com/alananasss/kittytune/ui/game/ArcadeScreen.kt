@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.alananasss.kittytune.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.player.PlayerViewModel

@Composable
internal fun ArcadeScreen(player: PlayerViewModel, showRunner: Boolean, onBack: () -> Unit, onOpenRunner: () -> Unit) {
    val title = stringResource(if (showRunner) R.string.arcade_runner else R.string.arcade_title)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.btn_close))
                    }
                },
            )
        },
    ) { padding ->
        if (showRunner) {
            LyricRunGame(player, Modifier.padding(padding).padding(horizontal = 16.dp, vertical = 8.dp))
        } else {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ArcadeGameCard(
                    Icons.Rounded.Pets, stringResource(R.string.arcade_runner),
                    stringResource(R.string.arcade_runner_sub), onOpenRunner,
                )
                val snakeTitle = stringResource(R.string.arcade_snake)
                ArcadeGameCard(
                    Icons.Rounded.Timeline, snakeTitle, stringResource(R.string.arcade_snake_sub),
                    onClick = { SnakeGameLauncher.launch(SnakeGameRequest(title = snakeTitle, mode = SnakeGameMode.WAVE)) },
                )
            }
        }
    }
}

@Composable
private fun ArcadeGameCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArcadeBadge(icon, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null)
        }
    }
}

@Composable
private fun ArcadeBadge(icon: ImageVector, size: androidx.compose.ui.unit.Dp) {
    Surface(
        modifier = Modifier.size(size),
        shape = MaterialShapes.SoftBurst.toShape(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(size * 0.53f))
        }
    }
}

internal val ARCADE_GOLD = Color(0xFFE6A700)

@Composable
internal fun ShapeBadge(icon: ImageVector, shape: Shape, container: Color, content: Color, size: Int) {
    Box(Modifier.size(size.dp).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = content, modifier = Modifier.size((size * 0.52f).dp))
    }
}

@Composable
internal fun GameEndCard(
    title: String,
    body: String?,
    icon: ImageVector,
    onRestart: () -> Unit,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(max = 340.dp).graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
            alpha = ((pop.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ArcadeBadge(icon, 68.dp)
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            extra?.invoke(this)
            Spacer(Modifier.height(18.dp))
            Button(onClick = onRestart, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.game_restart), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun BoardScrim(visible: Boolean, content: @Composable () -> Unit) {
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(260), label = "scrim")
    if (opacity < 0.01f) return
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = opacity }
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.42f)).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { if (visible) content() }
}

@Composable
internal fun NewGameButton(onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(52.dp)) {
        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.arcade_new_game))
    }
}
