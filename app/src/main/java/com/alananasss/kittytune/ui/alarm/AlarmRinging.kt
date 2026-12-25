@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmCommand
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.ui.customize.drawMorph
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The song playing, as the ringing screen shows it. */
internal class RingingSong(val title: String, val artist: String, val artwork: String)

/**
 * The colours of a screen that lights up a dark bedroom: the secondary pair, never the primary, and of the two
 * secondaries the darker one. In a light theme the container is close to white, which is the wrong thing to open one's eyes on.
 */
private class WakeColors(val ground: Color, val content: Color)

@Composable
private fun wakeColors(): WakeColors = with(MaterialTheme.colorScheme) {
    if (secondaryContainer.luminance() <= secondary.luminance()) WakeColors(secondaryContainer, onSecondaryContainer) else WakeColors(secondary, onSecondary)
}

/** What the system bars and the edges around the ringing screen are painted with. */
@Composable
internal fun wakeGround(): Color = wakeColors().ground

private val farMorph by lazy { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.SoftBurst) }
private val nearMorph by lazy { Morph(MaterialShapes.Clover4Leaf, MaterialShapes.Flower) }

/**
 * The alarm ringing, filling its window: the time breathing, what plays, and the three ways out. [inside] keeps those
 * clear of the system bars, which the ground and its shapes go under.
 */
@Composable
internal fun AlarmRingingScreen(
    alarm: MusicAlarm,
    song: RingingSong?,
    bell: Boolean,
    now: Long,
    onCommand: (AlarmCommand) -> Unit,
    modifier: Modifier = Modifier,
    inside: Modifier = Modifier,
) {
    val colors = wakeColors()
    val breath by alarmLoop(1_500, 1f, 0.35f, reverse = true)
    val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val digits = AlarmFormat.digits(time.hour, time.minute)

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().background(colors.ground)) {
        val wide = maxWidth > 700.dp && maxWidth > maxHeight
        Shapes(wide, colors.content)
        if (wide) {
            val digitHeight = minOf(maxHeight * 0.4f, maxWidth * 0.26f)
            Row(inside.fillMaxSize().padding(48.dp), Arrangement.spacedBy(48.dp), Alignment.CenterVertically) {
                Time(digits, digitHeight, breath, colors.content, Modifier.weight(1f).arrive(0))
                Column(Modifier.weight(1f).widthIn(max = 480.dp), Arrangement.spacedBy(28.dp)) {
                    About(alarm, song, bell, colors)
                    Actions(alarm, bell, colors, onCommand)
                }
            }
        } else {
            val digitHeight = minOf(maxHeight * 0.25f, maxWidth * 0.62f)
            Column(
                inside.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Time(digits, digitHeight, breath, colors.content, Modifier.weight(1f).arrive(0))
                Column(Modifier.widthIn(max = 480.dp), Arrangement.spacedBy(24.dp)) {
                    About(alarm, song, bell, colors)
                    Actions(alarm, bell, colors, onCommand)
                }
            }
        }
    }
}

/** Two shapes that turn, drift and change behind it all. Read while drawing only: nothing is laid out again for them. */
@Composable
private fun Shapes(wide: Boolean, content: Color) {
    val turn = alarmLoop(60_000, 0f, 1f, reverse = false)
    val change = alarmLoop(7_000, 0f, 1f, reverse = true)
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val large = size.maxDimension
        val phase = turn.value * 2f * PI.toFloat()
        val drift = Offset(cos(phase), sin(phase * 2f)) * 24.dp.toPx()
        val behindTime = if (wide) Offset(size.width * 0.24f, size.height * 0.5f) else Offset(size.width * 0.5f, size.height * 0.3f)
        val corner = if (wide) Offset(size.width * 0.98f, size.height * 0.04f) else Offset(size.width * 0.98f, size.height * 0.98f)
        drawMorph(farMorph, change.value, path, content.copy(alpha = 0.07f), behindTime + drift, large * if (wide) 0.62f else 0.58f, turn.value * 360f)
        drawMorph(nearMorph, change.value, path, content.copy(alpha = 0.05f), corner - drift, large * 0.36f, turn.value * -360f)
    }
}

@Composable
private fun Time(digits: AlarmFormat.Digits, height: Dp, breath: Float, color: Color, modifier: Modifier) {
    val style = alarmDigitStyle(height, breath)
    val time = digits.hours + ":" + digits.minutes + " " + digits.meridiem
    Box(modifier.fillMaxHeight().semantics(mergeDescendants = true) { contentDescription = time.trim() }, Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RollingDigits(digits.hours, style, color)
            RollingDigits(digits.minutes, style, color)
            if (digits.meridiem.isNotEmpty()) Text(digits.meridiem, style = MaterialTheme.typography.headlineMediumEmphasized, color = color)
        }
    }
}

@Composable
private fun About(alarm: MusicAlarm, song: RingingSong?, bell: Boolean, colors: WakeColors) {
    val beat by alarmLoop(1_500, 0f, 1f, reverse = true)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            alarm.label.ifBlank { str("alarm_ringing") }, Modifier.fillMaxWidth().arrive(2),
            style = MaterialTheme.typography.headlineLargeEmphasized, color = colors.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier.fillMaxWidth().arrive(3).clip(RoundedCornerShape(28.dp)).background(colors.content.copy(alpha = 0.1f)).padding(14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            // The cover beats with the digits.
            val morph = sourceMorphs.getValue(if (bell) AlarmSourceKind.CHIME else AlarmSourceKind.WAVE)
            Box(Modifier.size(72.dp).clip(AlarmMorphShape(morph, beat)).background(colors.content), Alignment.Center) {
                Icon(if (bell) Icons.Rounded.NotificationsActive else Icons.Rounded.MusicNote, null, Modifier.size(30.dp), tint = colors.ground)
                if (!bell && song != null && song.artwork.isNotBlank()) AlarmArtwork(song.artwork, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                val title = when {
                    bell -> str("alarm_source_chime")
                    song != null -> song.title
                    else -> AlarmFormat.sourceTitle(alarm.source)
                }
                val subtitle = when {
                    // It was meant to be music: say why it is not.
                    bell && alarm.source.kind != AlarmSourceKind.CHIME -> str("alarm_music_failed")
                    bell -> str("alarm_source_chime_sub")
                    song != null -> song.artist
                    else -> str("alarm_music_starting")
                }
                AnimatedContent(title to subtitle, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "alarmSong") { (first, second) ->
                    Column {
                        Text(first, style = MaterialTheme.typography.titleLargeEmphasized, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(second, style = MaterialTheme.typography.bodyLarge, color = colors.content.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Actions(alarm: MusicAlarm, bell: Boolean, colors: WakeColors, onCommand: (AlarmCommand) -> Unit) {
    val snoozing = remember { MutableInteractionSource() }
    val stopping = remember { MutableInteractionSource() }
    Column(Modifier.arrive(4), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(
                Icons.Rounded.Snooze, str("alarm_snooze"), str("alarm_minutes", alarm.snoozeMinutes),
                colors.content.copy(alpha = 0.16f), colors.content, snoozing, Modifier.weight(grown(snoozing)),
            ) { onCommand(AlarmCommand.SNOOZE) }
            BigButton(
                Icons.Rounded.AlarmOff, str("alarm_stop"), null,
                colors.content, colors.ground, stopping, Modifier.weight(grown(stopping)),
            ) { onCommand(AlarmCommand.STOP) }
        }
        if (!bell) {
            Button(
                { onCommand(AlarmCommand.KEEP_PLAYING) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(60.dp),
                colors = ButtonDefaults.buttonColors(colors.content.copy(alpha = 0.08f), colors.content),
            ) {
                Icon(Icons.Rounded.Headphones, null, Modifier.size(22.dp))
                Text(str("alarm_keep_playing"), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A button held down takes a little of its neighbour's room, as in Material's button groups. */
@Composable
private fun grown(interaction: MutableInteractionSource): Float {
    val pressed by interaction.collectIsPressedAsState()
    val share by animateFloatAsState(if (pressed) 1.18f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "alarmButton")
    return share
}

@Composable
private fun BigButton(
    icon: ImageVector,
    title: String,
    detail: String?,
    container: Color,
    content: Color,
    interaction: MutableInteractionSource,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick, shapes = ButtonDefaults.shapes(RoundedCornerShape(44.dp), RoundedCornerShape(20.dp)), modifier = modifier.height(88.dp),
        colors = ButtonDefaults.buttonColors(container, content), interactionSource = interaction,
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp))
        Column(Modifier.padding(start = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}
