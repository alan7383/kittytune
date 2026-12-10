package com.alananasss.kittytune.ui.player.pixel

import com.alananasss.kittytune.ui.glass.glass
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import com.alananasss.kittytune.ui.design.Button
import androidx.compose.material3.ButtonDefaults
import com.alananasss.kittytune.ui.design.FilledIconButton
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.theme.GoogleSansRounded
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

@Composable
fun DismissUndoBar(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.player_dismissed_message),
    onUndo: () -> Unit,
    onClose: () -> Unit,
    durationMillis: Long = 4000L
) {
    val progress = remember { Animatable(1f) }

    val currentOnClose by androidx.compose.runtime.rememberUpdatedState(onClose)
    LaunchedEffect(key1 = text) {
        progress.snapTo(1f)
        progress.animateTo(
            targetValue = 0f,
            animationSpec = tween(
                durationMillis = durationMillis.toInt(),
                easing = LinearEasing
            )
        )
        currentOnClose()
    }

    val undoContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            // Animated background progress fill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = progress.value.coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }
                    .background(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        shape = AbsoluteSmoothCornerShape(
                            cornerRadiusTR = 12.dp,
                            smoothnessAsPercentTL = 60,
                            cornerRadiusTL = 12.dp,
                            smoothnessAsPercentTR = 60,
                            cornerRadiusBR = 12.dp,
                            smoothnessAsPercentBL = 60,
                            cornerRadiusBL = 12.dp,
                            smoothnessAsPercentBR = 60
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .weight(1f, fill = false),
                    text = text,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = GoogleSansRounded
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        onClick = onUndo
                    ) {
                        Text(
                            text = stringResource(R.string.common_undo),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledIconButton(
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        onClick = onClose
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
    if (com.alananasss.kittytune.ui.glass.glassEnabled(com.alananasss.kittytune.ui.glass.GlassComponent.SNACKBARS)) {
        val glassShape = com.kyant.shapes.Capsule()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 14.dp)
                .semantics { }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {})
                }
                .glass(
                    shape = glassShape,
                    level = com.alananasss.kittytune.ui.glass.GlassLevel.Chrome,
                    shadow = com.alananasss.kittytune.ui.glass.GlassShadow.Floating
                )
                .clip(glassShape)
        ) {
            undoContent()
        }
    } else {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 14.dp)
            .clipToBounds()
            .semantics { }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {})
            },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp
    ) {
        undoContent()
    }
    }
}
