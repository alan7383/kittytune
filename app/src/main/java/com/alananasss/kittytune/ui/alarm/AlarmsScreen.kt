@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmSnooze
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.MusicAlarm
import com.alananasss.kittytune.data.alarm.MusicAlarms
import kotlinx.coroutines.delay

internal class AlarmActions(
    val onCreate: () -> Unit,
    val onEdit: (MusicAlarm) -> Unit,
    val onToggle: (MusicAlarm, Boolean) -> Unit,
    val onDuplicate: (MusicAlarm) -> Unit,
    val onDelete: (MusicAlarm) -> Unit,
    val onCancelSnooze: () -> Unit,
)

/** The time, moved on at every minute: what is written here ("in 7 h 20 min") only changes then. */
@Composable
internal fun rememberMinute(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            // Never for long: the clock can be changed, and a wait stands still while the device sleeps.
            delay(minOf(5_000L, 60_050 - System.currentTimeMillis() % 60_000))
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** The alarms, the next one first and larger. [notices] go under the tiles, [header] above them. */
@Composable
internal fun AlarmGrid(
    alarms: List<MusicAlarm>,
    snooze: AlarmSnooze?,
    now: Long,
    actions: AlarmActions,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    minTile: androidx.compose.ui.unit.Dp = 150.dp,
    header: (@Composable () -> Unit)? = null,
    warnings: (@Composable () -> Unit)? = null,
    notices: (@Composable () -> Unit)? = null,
) {
    // A list edited a moment ago is not older than the minute shown on it.
    val moment = remember(alarms, snooze, now) { mutableLongStateOf(maxOf(now, System.currentTimeMillis())) }.longValue
    val next = MusicAlarms.next(alarms, snooze, moment)?.alarm?.id
    val ordered = remember(alarms, next) {
        alarms.sortedWith(compareBy({ it.id != next }, { it.hour }, { it.minute }, { it.id }))
    }
    val list = rememberLazyGridState()
    // The next alarm is the first tile: one just made, or changed, is shown rather than left above the edge.
    var firstShown by remember { mutableStateOf(next) }
    LaunchedEffect(next) {
        if (next != firstShown && next != null) list.animateScrollToItem(0)
        firstShown = next
    }
    LazyVerticalGrid(
        GridCells.Adaptive(minTile),
        modifier.fillMaxSize(),
        state = list,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (header != null) item("header", span = { GridItemSpan(maxLineSpan) }) { header() }
        if (warnings != null) item("warnings", span = { GridItemSpan(maxLineSpan) }) { warnings() }
        if (alarms.isEmpty()) {
            item("empty", span = { GridItemSpan(maxLineSpan) }) { AlarmsEmpty(actions.onCreate) }
        }
        items(ordered, key = { it.id }, span = { GridItemSpan(if (it.id == next) minOf(2, maxLineSpan) else 1) }) { alarm ->
            AlarmTile(
                alarm = alarm,
                now = moment,
                onClick = { actions.onEdit(alarm) },
                onToggle = { on ->
                    if (!on && !alarm.enabled) actions.onCancelSnooze() else actions.onToggle(alarm, on)
                },
                onDuplicate = { actions.onDuplicate(alarm) },
                onDelete = { actions.onDelete(alarm) },
                modifier = Modifier.animateItem().arrive(ordered.indexOf(alarm).coerceAtMost(8) + 1),
                hero = alarm.id == next,
                snoozedUntil = snooze?.takeIf { it.alarmId == alarm.id && it.at > moment }?.at,
            )
        }
        if (notices != null && alarms.isNotEmpty()) item("notices", span = { GridItemSpan(maxLineSpan) }) { notices() }
    }
}

@Composable
internal fun AlarmsHeader(alarms: List<MusicAlarm>, snooze: AlarmSnooze?, now: Long, onCreate: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints {
    val narrow = maxWidth < 520.dp
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(str("alarms_title"), style = MaterialTheme.typography.displaySmallEmphasized, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(nextAlarmText(alarms, snooze, now), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (alarms.isNotEmpty()) {
            if (narrow) {
                androidx.compose.material3.FilledIconButton(onCreate, modifier = Modifier.size(56.dp), shapes = androidx.compose.material3.IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, str("alarm_new"))
                }
            } else {
                Button(onCreate, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(22.dp))
                    Text(str("alarm_new"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    }
}

@Composable
internal fun nextAlarmText(alarms: List<MusicAlarm>, snooze: AlarmSnooze?, now: Long): String {
    val moment = maxOf(now, System.currentTimeMillis())
    val next = MusicAlarms.next(alarms, snooze, moment) ?: return str(if (alarms.isEmpty()) "alarms_subtitle" else "alarms_all_off")
    return str("alarm_next", AlarmFormat.dayAndTime(next.at), AlarmFormat.until(next.at, moment))
}

/** A new alarm: seven in the morning, on the music it is made for. */
internal fun newAlarm(source: AlarmSource?): MusicAlarm =
    MusicAlarm(id = System.currentTimeMillis(), hour = 7, minute = 0, source = source ?: AlarmSource())
        .armed(System.currentTimeMillis())
