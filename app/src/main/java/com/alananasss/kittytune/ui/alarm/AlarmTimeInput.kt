@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The number typed so far in a two-digit field, given what was typed. Null when it cannot be one of [allowed]. */
internal fun typedNumber(text: String, allowed: IntRange): Int? = text.toIntOrNull()?.takeIf { it in allowed }

/**
 * What a field shows after [typed] went into it: digits only, and when two of them make no hour, the last one starts
 * a new number instead of being refused.
 */
internal fun typedDigits(typed: String, allowed: IntRange): String {
    val digits = typed.filter(Char::isDigit).map(Char::digitToInt).joinToString("").takeLast(2)
    return if (digits.length == 2 && digits.toInt() > allowed.last) digits.takeLast(1) else digits
}

/** Whether nothing more can be added to [digits]: "3" is a whole hour, "1" may become "15". */
internal fun isComplete(digits: String, allowed: IntRange): Boolean =
    digits.length == 2 || (digits.isNotEmpty() && digits.toInt() * 10 > allowed.last)

/**
 * The time, typed. Material's own field puts the cursor behind the hour, and sends what is typed there to the minutes:
 * here a field is taken whole when it is entered, so that typing replaces it, and a finished hour leads to the minutes.
 */
@Composable
internal fun AlarmTimeInput(hour: Int, minute: Int, onChange: (Int, Int) -> Unit, onDone: () -> Unit) {
    val is24 = alarmIs24Hour()
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Row(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        val hours = if (is24) 0..23 else 1..12
        val shown = if (is24) hour else if (hour % 12 == 0) 12 else hour % 12
        NumberField(shown, hours, str("alarm_hour"), Modifier.focusRequester(first), ImeAction.Next, onFull = { second.requestFocus() }, onDone = { second.requestFocus() }) {
            onChange(if (is24) it else it % 12 + if (hour >= 12) 12 else 0, minute)
        }
        Text(":", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurface)
        NumberField(minute, 0..59, str("alarm_minute"), Modifier.focusRequester(second), ImeAction.Done, onFull = {}, onDone = onDone) { onChange(hour, it) }
        if (!is24) {
            val names = remember { DateTimeFormatter.ofPattern("a", alarmLocale()).let { listOf(it.format(LocalTime.of(6, 0)), it.format(LocalTime.of(18, 0))) } }
            androidx.compose.foundation.layout.Column(Modifier.padding(start = 6.dp)) {
                names.forEachIndexed { half, name ->
                    ToggleButton(hour / 12 == half, { onChange(hour % 12 + half * 12, minute) }) { Text(name, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun NumberField(
    value: Int,
    allowed: IntRange,
    name: String,
    modifier: Modifier,
    action: ImeAction,
    onFull: () -> Unit,
    onDone: () -> Unit,
    onChange: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    fun written() = value.toString().padStart(2, '0')
    var text by remember { mutableStateOf(TextFieldValue(written())) }
    // The click that enters the field puts the cursor somewhere right after: that is not a choice to be kept.
    var entering by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            entering = true
            text = TextFieldValue(written()).let { it.copy(selection = TextRange(0, it.text.length)) }
            kotlinx.coroutines.delay(250)
            entering = false
        } else text = TextFieldValue(written())
    }
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.size(width = 104.dp, height = 88.dp).clip(shape)
            .background(if (focused) scheme.primaryContainer else scheme.surfaceContainerHighest)
            .then(if (focused) Modifier.border(2.dp, scheme.primary, shape) else Modifier),
        Alignment.Center,
    ) {
        BasicTextField(
            text,
            { typed ->
                if (typed.text == text.text) {
                    text = if (entering) text else typed
                } else {
                    entering = false
                    val digits = typedDigits(typed.text, allowed)
                    text = TextFieldValue(digits, TextRange(digits.length))
                    typedNumber(digits, allowed)?.let(onChange)
                    if (isComplete(digits, allowed)) onFull()
                }
            },
            modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = name }.trackTextInput(),
            textStyle = MaterialTheme.typography.displayMedium.copy(color = if (focused) scheme.onPrimaryContainer else scheme.onSurface, textAlign = TextAlign.Center),
            singleLine = true,
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = action),
            keyboardActions = KeyboardActions(onAny = { onDone() }),
        )
    }
}
