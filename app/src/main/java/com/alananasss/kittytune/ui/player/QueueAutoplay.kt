package com.alananasss.kittytune.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.rememberAppHaptics

/**
 * The line where the listener's songs stop and autoplay's begin, with its switch at the end.
 *
 * It stays at the end of the queue while there is nothing under it, so that autoplay can be turned back on from
 * the place it was turned off.
 */
@Composable
internal fun AutoplayHeader(vm: PlayerViewModel, hasSongs: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isOn = vm.autoplayEnabled
    val interactions = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    val labelColor by animateColorAsState(
        when {
            !isOn -> scheme.onSurfaceVariant
            else -> scheme.onSurface
        },
        tween(150), label = "autoplay_label",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = isOn, interactionSource = interactions, indication = null, role = Role.Switch, onValueChange = {
                haptics.perform(HapticKind.UI)
                vm.setAutoplay(it)
            })
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.pref_autoplay),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        SeparatorLine(isMoving = isOn && !hasSongs && vm.isAutoplaySearching, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        SmallSwitch(isOn)
    }
}

/** A hairline; while songs are being looked for, a light runs along it. */
@Composable
private fun SeparatorLine(isMoving: Boolean, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val light = MaterialTheme.colorScheme.primary
    val moving = if (isMoving) {
        val at = rememberInfiniteTransition(label = "autoplay_search")
            .animateFloat(-0.4f, 1f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "autoplay_search_at")
        Modifier.drawBehind {
            val start = size.width * at.value
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, light, Color.Transparent), start, start + size.width * 0.4f))
        }
    } else Modifier
    Box(modifier.height(1.dp).clip(CircleShape).background(line).then(moving))
}

/** Shows the state only: the whole line is what gets pressed. */
@Composable
private fun SmallSwitch(isOn: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val track by animateColorAsState(if (isOn) scheme.primary else scheme.outlineVariant, tween(150), label = "autoplay_track")
    val thumb by animateColorAsState(if (isOn) scheme.onPrimary else scheme.onSurfaceVariant, tween(150), label = "autoplay_thumb")
    val thumbAt by animateDpAsState(if (isOn) 15.dp else 3.dp, tween(150), label = "autoplay_thumb_at")
    Box(Modifier.size(30.dp, 18.dp).clip(CircleShape).background(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset { IntOffset(thumbAt.roundToPx(), 0) }.size(12.dp).clip(CircleShape).background(thumb))
    }
}
