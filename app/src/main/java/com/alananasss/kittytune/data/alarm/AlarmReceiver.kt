package com.alananasss.kittytune.data.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The system alarm going off, and everything that makes the system forget or misplace one. */
open class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_RING, ACTION_BACKUP -> AlarmCenter.takeDue()?.let { ring(context, it) }
            ACTION_BEAT -> AlarmCenter.beat()?.let { ring(context, it) }
            ACTION_UPCOMING -> AlarmCenter.reload()
            ACTION_SKIP -> AlarmCenter.skip(intent.getLongExtra(EXTRA_ID, -1), intent.getLongExtra(EXTRA_AT, -1))
            ACTION_CANCEL_SNOOZE -> AlarmCenter.cancelSnooze()
            ACTION_ADOPT -> AlarmCenter.adoptSnooze(AlarmSnooze(intent.getLongExtra(EXTRA_ID, -1), intent.getLongExtra(EXTRA_AT, -1)))
            ACTION_WARM_UP -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        withTimeoutOrNull(8_500) { AlarmCenter.warmUpNext() }
                    } finally {
                        pending.finish()
                    }
                }
            }
            // Reboot, update, clock or time zone change, exact alarms allowed again.
            else -> AlarmCenter.reload()
        }
    }

    /** Refused by the system (without the exact alarm permission it may), it is tried again at the next beat. */
    private fun ring(context: Context, trigger: AlarmTrigger) {
        runCatching { AlarmService.ring(context, trigger) }.onFailure { Log.e("AlarmReceiver", "Could not ring", it) }
    }

    companion object {
        const val ACTION_RING = "com.alananasss.kittytune.alarm.RING"
        const val ACTION_WARM_UP = "com.alananasss.kittytune.alarm.WARM_UP"
        const val ACTION_BACKUP = "com.alananasss.kittytune.alarm.BACKUP"
        const val ACTION_BEAT = "com.alananasss.kittytune.alarm.BEAT"
        const val ACTION_UPCOMING = "com.alananasss.kittytune.alarm.UPCOMING"
        const val ACTION_SKIP = "com.alananasss.kittytune.alarm.SKIP"
        const val ACTION_CANCEL_SNOOZE = "com.alananasss.kittytune.alarm.CANCEL_SNOOZE"
        const val ACTION_ADOPT = "com.alananasss.kittytune.alarm.ADOPT"
        const val EXTRA_ID = "id"
        const val EXTRA_AT = "at"
    }
}
