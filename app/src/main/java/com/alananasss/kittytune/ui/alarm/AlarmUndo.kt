package com.alananasss.kittytune.ui.alarm

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.MusicAlarm
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Deletes an alarm at once and offers to take it back for a while: one deleted by mistake is one that does not ring. */
internal class AlarmUndo(val host: SnackbarHostState, private val deleteThen: (MusicAlarm) -> Unit) {
    fun delete(alarm: MusicAlarm) = deleteThen(alarm)
}

@Composable
internal fun rememberAlarmUndo(onDelete: (Long) -> Unit, onRestore: (MusicAlarm) -> Unit): AlarmUndo {
    val scope = rememberCoroutineScope()
    return remember {
        var offer: Job? = null
        val host = SnackbarHostState()
        AlarmUndo(host) { alarm ->
            onDelete(alarm.id)
            offer?.cancel()
            offer = scope.launch {
                val answer = host.showSnackbar(str("alarm_deleted", AlarmFormat.time(alarm.hour, alarm.minute)), str("alarm_undo"), duration = SnackbarDuration.Long)
                if (answer == SnackbarResult.ActionPerformed) onRestore(alarm)
            }
        }
    }
}
