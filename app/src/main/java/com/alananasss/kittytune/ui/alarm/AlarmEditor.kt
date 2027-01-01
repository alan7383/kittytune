@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.data.alarm.MusicAlarms
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.pressScale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

private val AlarmSaver = Saver<MusicAlarm, String>({ MusicAlarms.encode(listOf(it)) }, { MusicAlarms.decode(it).firstOrNull() })

/** Everything about one alarm. [onSave] gets the alarm and the moment up to which its rings are skipped, if any are. */
@Composable
internal fun AlarmEditor(
    alarm: MusicAlarm,
    isNew: Boolean,
    onSave: (MusicAlarm, skipUntil: Long?) -> Unit,
    onDismiss: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var draft by rememberSaveable(alarm.id, stateSaver = AlarmSaver) { mutableStateOf(alarm) }
    var skip by rememberSaveable(alarm.id) { mutableStateOf(System.currentTimeMillis().let { alarm.isSkipping(it) && alarm.resumesOn(it) == null }) }
    // As an epoch day: what is kept across a rotation has to be plain.
    var pausedUntil by rememberSaveable(alarm.id) { mutableStateOf(alarm.resumesOn(System.currentTimeMillis())?.toEpochDay()) }
    var dayPicked by rememberSaveable(alarm.id) { mutableStateOf(alarm.hasChosenDate(System.currentTimeMillis())) }
    var choosingMusic by rememberSaveable { mutableStateOf(false) }
    fun save() {
        val now = System.currentTimeMillis()
        val armed = draft.armed(now)
        val quiet = when {
            !draft.repeats -> null
            pausedUntil != null -> armed.pausedUntil(LocalDate.ofEpochDay(pausedUntil!!))
            skip -> armed.skippingNext(now)
            else -> null
        }
        onSave(draft, quiet?.skipUntil)
    }

    AnimatedContent(
        choosingMusic,
        Modifier.onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && it.isCtrlPressed) { save(); true } else false
        },
        transitionSpec = {
            val way = if (targetState) 1 else -1
            (slideInHorizontally { way * it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -way * it / 4 } + fadeOut())
        },
    ) { music ->
        if (music) {
            AlarmMusicPicker(
                selected = draft.source,
                onSelect = { draft = draft.copy(source = it); choosingMusic = false },
                onBack = { choosingMusic = false },
            )
        } else {
            Column {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            str(if (isNew) "alarm_new" else "alarm_edit"), Modifier.weight(1f).padding(start = 4.dp),
                            style = MaterialTheme.typography.headlineSmallEmphasized, fontWeight = FontWeight.Bold,
                        )
                        if (!isNew) {
                            IconButton(onDuplicate, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.ContentCopy, str("alarm_duplicate")) }
                            IconButton(onDelete, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Delete, str("alarm_delete"), tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                    TimeCard(draft) { hour, minute -> draft = draft.at(hour, minute, dayPicked) }
                    Spacer(Modifier.size(10.dp))
                    EditorGroup(1, buildList {
                        add { MusicRow(it, draft) { choosingMusic = true } }
                        if (draft.source.kind in MIXES) add { shape ->
                            SettingsItem(
                                shape = shape, title = str("menu_shuffle"), icon = Icons.Rounded.Shuffle,
                                hasSwitch = true, switchState = draft.shuffle, onSwitchChange = { draft = draft.copy(shuffle = it) },
                            )
                        }
                        add { LabelRow(it, draft.label) { text -> draft = draft.copy(label = text) } }
                    })
                    Column(Modifier.arrive(2)) { SettingsGroupTitle(str("alarm_repeat")) }
                    RepeatGroup(
                        draft, skip, pausedUntil?.let(LocalDate::ofEpochDay),
                        onSkip = { skip = it; if (it) pausedUntil = null },
                        onPause = { pausedUntil = it?.toEpochDay(); if (it != null) skip = false },
                    ) { draft = it; dayPicked = it.date != null }
                    Spacer(Modifier.size(20.dp))
                    SoundGroup(draft) { draft = it }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onDismiss, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(56.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                    ) { Text(str("btn_cancel"), style = MaterialTheme.typography.titleMedium, maxLines = 1) }
                    Button(::save, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1.6f).height(56.dp)) {
                        Text(str("btn_save"), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
                    }
                }
            }
        }
    }
}

private val MIXES = setOf(AlarmSourceKind.LIKES, AlarmSourceKind.DOWNLOADS, AlarmSourceKind.PLAYLIST)

/** Rows joined into one block, as on the settings pages. */
@Composable
private fun EditorGroup(order: Int, rows: List<@Composable (Shape) -> Unit>) {
    Column(Modifier.arrive(order).fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row -> row(getSettingsShape(rows.size, index)) }
    }
}

/** A row of the group with something of its own in it, in the colours and measures of the app's settings rows. */
@Composable
private fun EditorRow(shape: Shape, onClick: (() -> Unit)? = null, clickLabel: String? = null, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = clickLabel, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) { content() }
}

@Composable
private fun TimeCard(alarm: MusicAlarm, onChange: (Int, Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var picking by rememberSaveable { mutableStateOf(false) }
    val digits = AlarmFormat.digits(alarm.hour, alarm.minute)
    val interaction = remember { MutableInteractionSource() }
    val time = AlarmFormat.time(alarm.hour, alarm.minute)
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 20.dp else 36.dp, MaterialTheme.motionScheme.fastSpatialSpec())
    Column(
        Modifier
            .arrive(0)
            .fillMaxWidth()
            .pressScale(interaction, 0.98f)
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(scheme.primaryContainer)
            .clickable(interaction, androidx.compose.material3.ripple(), onClickLabel = str("alarm_pick_time")) { picking = true }
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.semantics(mergeDescendants = true) { contentDescription = time }, verticalAlignment = Alignment.Bottom) {
            val style = alarmDigitStyle(112.dp, 1f)
            // The wheel turns the number under the pointer; a click opens the dial.
            RollingDigits(digits.hours, style, scheme.onPrimaryContainer, Modifier.turnedByWheel { onChange((alarm.hour + it).mod(24), alarm.minute) })
            RollingDigits(":", style, scheme.onPrimaryContainer.copy(alpha = 0.6f))
            RollingDigits(digits.minutes, style, scheme.onPrimaryContainer, Modifier.turnedByWheel { onChange(alarm.hour, (alarm.minute + it).mod(60)) })
            if (digits.meridiem.isNotEmpty()) {
                Text(digits.meridiem, Modifier.padding(start = 8.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLargeEmphasized, color = scheme.onPrimaryContainer)
            }
        }
        val now = rememberMinute()
        val next = alarm.armed(now).nextOccurrence(now)
        Text(
            if (next == null) "" else AlarmFormat.until(next, now),
            style = MaterialTheme.typography.titleSmallEmphasized, color = scheme.onPrimaryContainer.copy(alpha = 0.85f),
        )
    }
    if (picking) {
        TimeDialog(alarm.hour, alarm.minute, onDismiss = { picking = false }) { hour, minute ->
            onChange(hour, minute)
            picking = false
        }
    }
}

@Composable
private fun Modifier.turnedByWheel(onTurn: (Int) -> Unit): Modifier {
    val turn by androidx.compose.runtime.rememberUpdatedState(onTurn)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.first()
                val delta = change.scrollDelta.y
                if (delta != 0f) turn(if (delta > 0) -1 else 1)
                change.consume()
            }
        }
    }
}

@Composable
private fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    var typedHour by rememberSaveable { mutableStateOf(hour) }
    var typedMinute by rememberSaveable { mutableStateOf(minute) }
    // A new dial each time it comes back, set to what was typed.
    val state = androidx.compose.runtime.key(typing) { rememberTimePickerState(typedHour, typedMinute, alarmIs24Hour()) }
    fun pick() = if (typing) onPick(typedHour, typedMinute) else onPick(state.hour, state.minute)
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(16.dp),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(str("alarm_pick_time"), Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (typing) AlarmTimeInput(typedHour, typedMinute, { h, m -> typedHour = h; typedMinute = m }, ::pick) else TimePicker(state)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ if (!typing) { typedHour = state.hour; typedMinute = state.minute }; typing = !typing }, shapes = IconButtonDefaults.shapes()) {
                        Icon(if (typing) Icons.Rounded.Schedule else Icons.Rounded.Dialpad, str(if (typing) "alarm_use_dial" else "alarm_type_time"))
                    }
                    Spacer(Modifier.size(width = 72.dp, height = 1.dp))
                    TextButton(onDismiss, shapes = ButtonDefaults.shapes()) { Text(str("btn_cancel")) }
                    Button(::pick, shapes = ButtonDefaults.shapes()) { Text(str("btn_ok")) }
                }
            }
        }
    }
}

@Composable
private fun MusicRow(shape: Shape, alarm: MusicAlarm, onChoose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    EditorRow(shape, onChoose, str("alarm_choose_music")) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AlarmSourceBadge(alarm.source, 64.dp, scheme.tertiary, scheme.onTertiary)
            Column(Modifier.weight(1f)) {
                Text(str("alarm_wake_up_to"), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                Text(AlarmFormat.sourceTitle(alarm.source), style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = AlarmFormat.sourceSubtitle(alarm.source)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LabelRow(shape: Shape, label: String, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.titleMedium
    val name = str("alarm_label")
    EditorRow(shape) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(scheme.secondaryContainer), Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.Label, null, Modifier.size(24.dp), tint = scheme.onSecondaryContainer)
            }
            BasicTextField(
                label, { onChange(it.take(60)) },
                Modifier.weight(1f).semantics { contentDescription = name }.trackTextInput(),
                textStyle = style.copy(color = scheme.onSurface),
                singleLine = true,
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                decorationBox = { field ->
                    Column {
                        Text(name, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                        Box {
                            if (label.isEmpty()) Text(str("alarm_label_hint"), style = style, color = scheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            field()
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun RepeatGroup(
    alarm: MusicAlarm,
    skip: Boolean,
    pausedUntil: LocalDate?,
    onSkip: (Boolean) -> Unit,
    onPause: (LocalDate?) -> Unit,
    onChange: (MusicAlarm) -> Unit,
) {
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingPause by rememberSaveable { mutableStateOf(false) }
    EditorGroup(3, buildList {
        add { shape ->
            EditorRow(shape) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Choices(
                        listOf("alarm_once" to emptySet(), "alarm_weekdays" to AlarmFormat.WEEKDAYS, "alarm_weekends" to AlarmFormat.WEEKEND, "alarm_every_day" to AlarmFormat.EVERY_DAY),
                        { it.second == alarm.days }, { str(it.first) },
                    ) { onChange(alarm.copy(days = it.second, date = null)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AlarmFormat.week().forEach { day ->
                            DayToggle(
                                day, day in alarm.days,
                                { on -> onChange(alarm.copy(days = if (on) alarm.days + day else alarm.days - day, date = null)) },
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        if (alarm.repeats) {
            add { shape ->
                SettingsItem(shape = shape, title = str("alarm_skip_next"), icon = Icons.Rounded.EventBusy, hasSwitch = true, switchState = skip, onSwitchChange = onSkip)
            }
            add { shape ->
                SettingsItem(
                    shape = shape, title = str("alarm_pause"), icon = Icons.Rounded.BeachAccess,
                    subtitle = pausedUntil?.let { str("alarm_pause_until", AlarmFormat.day(it)) } ?: str("alarm_pause_text"),
                    hasSwitch = true, switchState = pausedUntil != null,
                    onSwitchChange = { on -> if (on) pickingPause = true else onPause(null) },
                    onClick = { pickingPause = true },
                )
            }
        } else add { shape ->
            SettingsItem(
                shape = shape, title = str("alarm_date"), icon = Icons.Rounded.CalendarMonth,
                subtitle = alarm.armed(System.currentTimeMillis()).date?.let { AlarmFormat.day(it) }.orEmpty(),
                onClick = { pickingDate = true },
            )
        }
    })
    if (pickingPause) {
        val tomorrow = LocalDate.now().plusDays(1)
        DateDialog(pausedUntil ?: tomorrow.plusDays(6), onDismiss = { pickingPause = false }, first = tomorrow) {
            onPause(it)
            pickingPause = false
        }
    }
    if (pickingDate) {
        DateDialog(alarm.armed(System.currentTimeMillis()).date ?: LocalDate.now(), onDismiss = { pickingDate = false }) {
            onChange(alarm.copy(days = emptySet(), date = it))
            pickingDate = false
        }
    }
}

@Composable
private fun DateDialog(date: LocalDate, onDismiss: () -> Unit, first: LocalDate = LocalDate.now(), onPick: (LocalDate) -> Unit) {
    // The picker counts in UTC days, whatever the time zone.
    val earliest = remember { first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= earliest
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } },
                shapes = ButtonDefaults.shapes(), enabled = state.selectedDateMillis != null,
            ) { Text(str("btn_ok")) }
        },
        dismissButton = { TextButton(onDismiss, shapes = ButtonDefaults.shapes()) { Text(str("btn_cancel")) } },
    ) { DatePicker(state) }
}

@Composable
private fun SoundGroup(alarm: MusicAlarm, onChange: (MusicAlarm) -> Unit) {
    EditorGroup(5, buildList {
        add { shape ->
            SettingsItem(
                shape = shape, title = str("alarm_volume"), icon = Icons.AutoMirrored.Rounded.VolumeUp, trailingText = "${(alarm.volume * 100).roundToInt()} %",
                hasSlider = true, sliderValue = alarm.volume, sliderRange = 0.05f..1f, onSliderChange = { onChange(alarm.copy(volume = it)) },
            )
        }
        add { ChoiceRow(it, str("alarm_fade"), listOf(0, 15, 30, 60, 120, 300), alarm.fadeSeconds, AlarmFormat::seconds) { value -> onChange(alarm.copy(fadeSeconds = value)) } }
        add { ChoiceRow(it, str("alarm_snooze"), listOf(5, 10, 15, 20, 30), alarm.snoozeMinutes, { m -> str("alarm_minutes", m) }) { value -> onChange(alarm.copy(snoozeMinutes = value)) } }
        add {
            ChoiceRow(it, str("alarm_silence_after"), listOf(5, 10, 15, 30, 0), alarm.silenceMinutes, { m -> if (m == 0) str("alarm_never") else str("alarm_minutes", m) }) { value ->
                onChange(alarm.copy(silenceMinutes = value))
            }
        }
        if (ALARM_CAN_VIBRATE) add { shape ->
            SettingsItem(
                shape = shape, title = str("alarm_vibrate"), icon = Icons.Rounded.Vibration,
                hasSwitch = true, switchState = alarm.vibrate, onSwitchChange = { onChange(alarm.copy(vibrate = it)) },
            )
        }
    })
}

@Composable
internal fun ChoiceRow(shape: Shape, title: String, options: List<Int>, selected: Int, label: (Int) -> String, onSelect: (Int) -> Unit) {
    EditorRow(shape) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            // A value set on another device stays visible, and chosen.
            Choices((options + selected).distinct(), { it == selected }, { label(it) }, onSelect)
        }
    }
}

/** One choice among a few: buttons that go from round to square when chosen, and wrap rather than shrink. */
@Composable
private fun <T> Choices(options: List<T>, isSelected: (T) -> Boolean, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            ToggleButton(
                checked = isSelected(option),
                onCheckedChange = { onSelect(option) },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ToggleButtonDefaults.colors(
                    containerColor = scheme.surfaceContainerHighest, contentColor = scheme.onSurfaceVariant,
                    checkedContainerColor = scheme.primary, checkedContentColor = scheme.onPrimary,
                ),
            ) { Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}
