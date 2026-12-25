@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.ui.common.SettingsSwitch
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.theme.AlarmDigitFonts
import java.time.DayOfWeek
import kotlin.math.roundToInt

/** Digits this tall at this [boldness], 0 (off, a thin outline of a time) to 1 (on). */
@Composable
internal fun alarmDigitStyle(height: Dp, boldness: Float): TextStyle {
    val step = (boldness.coerceIn(0f, 1f) * AlarmDigitFonts.LAST).roundToInt()
    // Sized in dp: these are a drawing of the time, and the tile is made to fit them.
    val size = with(androidx.compose.ui.platform.LocalDensity.current) { height.toSp() }
    return TextStyle(
        fontFamily = AlarmDigitFonts.family(step),
        fontWeight = AlarmDigitFonts.weight(step),
        fontSize = size,
        lineHeight = size * 0.8f,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        fontFeatureSettings = "tnum",
    )
}

/** An alarm as a tile: its hours over its minutes, what it plays, when, and its switch. */
@Composable
internal fun AlarmTile(
    alarm: MusicAlarm,
    now: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    snoozedUntil: Long? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val on = alarm.enabled || snoozedUntil != null
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val container by animateColorAsState(
        when {
            on -> scheme.primaryContainer
            else -> scheme.surfaceContainer
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val content by animateColorAsState(
        when {
            on -> scheme.onPrimaryContainer
            else -> scheme.onSurfaceVariant
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    // The digits swell into their bold cut with the switch instead of snapping to it.
    val boldness by animateFloatAsState(if (on) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec())
    val digits = AlarmFormat.digits(alarm.hour, alarm.minute)
    val time = AlarmFormat.time(alarm.hour, alarm.minute)
    val skipping = alarm.isSkipping(now)

    Column(
        modifier
            .fillMaxWidth()
            .height(248.dp)
            .pressScale(interaction, 0.98f)
            .clip(RoundedCornerShape(32.dp))
            .background(container)
            .hoverable(interaction)
            .clickable(interaction, androidx.compose.material3.ripple(), onClickLabel = str("alarm_edit"), onClick = onClick)
            .padding(start = 20.dp, top = 14.dp, end = 14.dp, bottom = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when {
                snoozedUntil != null -> Icons.Rounded.NotificationsActive
                skipping -> Icons.Rounded.EventBusy
                else -> null
            }
            if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = content)
            else SourceGlyph(alarm.source.kind, content, Modifier.size(18.dp))
            Text(
                alarm.label.ifBlank { AlarmFormat.sourceTitle(alarm.source) },
                Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedVisibility(hovered, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                Row {
                    TileAction(Icons.Rounded.ContentCopy, str("alarm_duplicate"), content.copy(alpha = 0.12f), content, onDuplicate)
                    TileAction(Icons.Rounded.Delete, str("alarm_delete"), scheme.errorContainer, scheme.onErrorContainer, onDelete)
                }
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = time }) {
                if (hero) {
                    BoxWithConstraints {
                        // The widest time there is ("20:00") has to fit, whatever the tile was given.
                        val height = minOf(132.dp, maxWidth / 2.55f)
                        Row(verticalAlignment = Alignment.Bottom) {
                            RollingDigits("${digits.hours}:${digits.minutes}", alarmDigitStyle(height, boldness), content)
                            Meridiem(digits.meridiem, content, height)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column {
                            RollingDigits(digits.hours, alarmDigitStyle(80.dp, boldness), content)
                            RollingDigits(digits.minutes, alarmDigitStyle(80.dp, boldness), content)
                        }
                        Meridiem(digits.meridiem, content, 80.dp)
                    }
                }
            }
            if (hero) AlarmSourceBadge(alarm.source, 92.dp, content, container, Modifier.padding(start = 8.dp, end = 6.dp), active = hovered)
        }
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        !skipping -> AlarmFormat.repeats(alarm, now)
                        else -> alarm.resumesOn(now)?.let { str("alarm_paused_until", AlarmFormat.day(it)) } ?: str("alarm_skipped")
                    },
                    style = MaterialTheme.typography.bodyMediumEmphasized, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    // Two tiles side by side on a phone leave these words little room beside the switch.
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, MaterialTheme.typography.bodyMedium.fontSize),
                )
                val next = snoozedUntil ?: alarm.nextTrigger(now)
                if (next != null) {
                    Text(
                        if (snoozedUntil != null) str("alarm_snoozed_until", AlarmFormat.until(next, now)) else AlarmFormat.until(next, now),
                        style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(9.sp, MaterialTheme.typography.bodySmall.fontSize),
                    )
                }
            }
            AlarmSwitch(on, "$time, ${alarm.label}", container, content, onToggle)
        }
    }
}

@Composable
private fun Meridiem(text: String, color: Color, digitHeight: Dp) {
    if (text.isEmpty()) return
    Text(text, Modifier.padding(start = 6.dp, bottom = digitHeight * 0.08f), style = MaterialTheme.typography.titleSmallEmphasized, color = color, maxLines = 1)
}

/** What a tile offers under the pointer: a square tinted with the tile's own colour, that rounds when pressed. */
@Composable
private fun TileAction(icon: ImageVector, label: String, container: Color, tint: Color, onClick: () -> Unit) {
    FilledIconButton(
        onClick, modifier = Modifier.padding(start = 4.dp).size(34.dp),
        shapes = IconButtonDefaults.shapes(RoundedCornerShape(12.dp), CircleShape),
        colors = IconButtonDefaults.filledIconButtonColors(container, tint),
    ) { Icon(icon, label, Modifier.size(18.dp)) }
}

/** The app's switch, in the colours of what it sits on: some palettes have a primary container that hides a primary switch. */
@Composable
internal fun AlarmSwitch(
    checked: Boolean,
    label: String,
    container: Color = MaterialTheme.colorScheme.onPrimary,
    content: Color = MaterialTheme.colorScheme.primary,
    onChange: (Boolean) -> Unit,
) {
    SettingsSwitch(
        checked = checked,
        onCheckedChange = onChange,
        modifier = Modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedTrackColor = content,
            checkedThumbColor = container,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        checkedIconTint = content,
    )
}

/** None for My Wave: [SourceGlyph] and [WaveSwells] draw it. */
internal fun sourceIcon(kind: AlarmSourceKind): ImageVector? = when (kind) {
    AlarmSourceKind.WAVE -> null
    AlarmSourceKind.LIKES -> Icons.Rounded.Favorite
    AlarmSourceKind.DOWNLOADS -> Icons.Rounded.Download
    AlarmSourceKind.PLAYLIST -> Icons.Rounded.QueueMusic
    AlarmSourceKind.TRACK -> Icons.Rounded.MusicNote
    AlarmSourceKind.CHIME -> Icons.Rounded.NotificationsActive
}

/** The cover of what an alarm plays, or its icon, on a shape that belongs to the kind of source. [active] turns it into another. */
@Composable
internal fun AlarmSourceBadge(source: AlarmSource, size: Dp, container: Color, content: Color, modifier: Modifier = Modifier, active: Boolean = false) {
    val change by animateFloatAsState(if (active) 1f else 0f, spring(0.55f, Spring.StiffnessLow), label = "alarmBadge")
    // Past the end of the morph there is no shape: the spring's overshoot goes to the turn instead.
    val shape = AlarmMorphShape(sourceMorphs.getValue(source.kind), change.coerceIn(0f, 1f))
    // A heart stays upright.
    val lean = if (source.kind == AlarmSourceKind.LIKES) 0f else 20f
    Box(modifier.size(size).graphicsLayer { rotationZ = change * lean }.clip(shape).background(container), Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = change * -lean }, Alignment.Center) {
            if (source.kind == AlarmSourceKind.WAVE) WaveSwells(content, Modifier.fillMaxSize())
            else SourceGlyph(source.kind, content, Modifier.size(size * 0.42f))
            // Larger than its shape, so that turning back upright leaves no corner bare.
            if (source.artwork.isNotBlank()) AlarmArtwork(source.artwork, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f })
        }
    }
}

/** A day of the week: a pill when it is off, a rounded square when it is on. */
@Composable
internal fun DayToggle(day: DayOfWeek, selected: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 8.dp else if (selected) 14.dp else 24.dp, MaterialTheme.motionScheme.fastSpatialSpec())
    val container by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHighest, MaterialTheme.motionScheme.fastEffectsSpec())
    val name = AlarmFormat.fullDay(day)
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(corner))
            .background(container)
            .toggleable(selected, interaction, androidx.compose.material3.ripple(), role = Role.Checkbox, onValueChange = onChange)
            .semantics { contentDescription = name },
        Alignment.Center,
    ) {
        Text(
            AlarmFormat.initial(day),
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        )
    }
}

private val emptyMorph by lazy { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.SoftBurst) }

@Composable
internal fun AlarmsEmpty(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val change by alarmLoop(5_000, 0f, 1f, reverse = true)
        Box(Modifier.size(184.dp).arrive(0), Alignment.Center) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = change * 30f }.clip(AlarmMorphShape(emptyMorph, change)).background(scheme.primaryContainer))
            Box(Modifier.align(Alignment.BottomEnd).size(60.dp).clip(AlarmMorphShape(sourceMorphs.getValue(AlarmSourceKind.TRACK), change)).background(scheme.tertiary), Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, Modifier.size(28.dp), tint = scheme.onTertiary)
            }
            Icon(Icons.Rounded.Alarm, null, Modifier.size(84.dp), tint = scheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(4.dp))
        Text(str("alarms_empty_title"), Modifier.arrive(2), style = MaterialTheme.typography.headlineSmallEmphasized, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            str("alarms_empty_text"), Modifier.arrive(3).widthIn(max = 420.dp),
            style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Button(onCreate, shapes = ButtonDefaults.shapes(), modifier = Modifier.arrive(4).height(56.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(22.dp))
            Text(str("alarm_new"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Something about the alarms worth a sentence, and what can be done about it. */
@Composable
internal fun AlarmNotice(icon: ImageVector, title: String, text: String, warning: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val container = if (warning) scheme.errorContainer else scheme.surfaceContainer
    val content = if (warning) scheme.onErrorContainer else scheme.onSurface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(container).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(if (warning) MaterialShapes.Sunny.toShape() else CircleShape).background(if (warning) scheme.error else scheme.secondaryContainer),
            Alignment.Center,
        ) { Icon(icon, null, Modifier.size(22.dp), tint = if (warning) scheme.onError else scheme.onSecondaryContainer) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = content)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.8f))
        }
        trailing?.invoke()
    }
}
