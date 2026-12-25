package com.alananasss.kittytune.data.alarm

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.UserManager
import androidx.core.content.ContextCompat
import java.io.File
import java.time.ZoneId

/**
 * Alarms between a reboot and the first unlock.
 *
 * A phone that updates itself at night waits at its lock screen with everything the app stores still encrypted:
 * no list of alarms, no music, no account. The alarms are therefore also copied to the storage that is readable
 * then, and rung from there with the built-in sound.
 *
 * That happens in a process of its own ([LockedAlarmReceiver] and the other Locked components), where every
 * preference is read from that copy. The app proper never has to run with its data missing. Once the phone is
 * unlocked the app takes over again, and [adopt] tells it what has rung meanwhile.
 */
object BeforeUnlock {
    /** As in the manifest. */
    private const val PROCESS = ":beforeunlock"
    private const val RANG_FILE = "alarms_before_unlock"
    private const val RANG = "rang"

    /** What the ringing screen is drawn with, and the language it speaks. */
    private val LOOK = setOf(
        "app_language_code", "app_theme_mode", "pure_black_enabled", "dynamic_theme_enabled", "key_color", "theme_palette",
        "theme_colors_dark", "theme_colors_light", "color_style", "color_spec", "custom_font_enabled",
    )

    /** Whether this is the process that rings before the first unlock. */
    val isThisProcess: Boolean by lazy {
        val name = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
        else runCatching { File("/proc/self/cmdline").readText().trim('\u0000', ' ') }.getOrDefault("")
        name.endsWith(PROCESS)
    }

    /** [base] reading its preferences from the copy, in that process; itself anywhere else. */
    fun storage(base: Context): Context = if (isThisProcess) base.createDeviceProtectedStorageContext() else base

    fun isUnlocked(context: Context): Boolean = (context.getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked

    private fun open(context: Context, file: String) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(file, Context.MODE_PRIVATE)

    /** Copies what would be needed from [prefs], the app's own. */
    fun mirror(context: Context, prefs: SharedPreferences, alarms: List<MusicAlarm>, snooze: AlarmSnooze?) {
        val all = prefs.all
        open(context, "player_state").edit().apply {
            clear()
            LOOK.forEach { key ->
                when (val value = all[key]) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                }
            }
            all[AlarmCenter.PREF_VOLUME_KEYS]?.let { putString(AlarmCenter.PREF_VOLUME_KEYS, it.toString()) }
            // Titles and covers stay behind: this copy is not encrypted with the phone's code.
            putString(MusicAlarms.PREF_KEY, MusicAlarms.encode(alarms.map { it.copy(source = AlarmSource(AlarmSourceKind.CHIME)) }))
            putString(MusicAlarms.PREF_SNOOZE_KEY, MusicAlarms.encodeSnooze(snooze))
        }.commit()
    }

    /** Remembers what has rung here, for [adopt]. */
    internal fun note(context: Context, rang: List<AlarmTrigger>) {
        val file = open(context, RANG_FILE)
        val lines = file.getString(RANG, null).orEmpty().split(',').filter { it.isNotBlank() } +
            rang.map { MusicAlarms.encodeSnooze(AlarmSnooze(it.alarm.id, it.at)).orEmpty() }
        file.edit().putString(RANG, lines.takeLast(20).joinToString(",")).commit()
    }

    /** [alarms] without what has already rung before the unlock, and the alarm put off there, if any. */
    fun adopt(context: Context, alarms: List<MusicAlarm>, now: Long): Pair<List<MusicAlarm>, AlarmSnooze?> {
        val rang = open(context, RANG_FILE).getString(RANG, null).orEmpty().split(',').mapNotNull(MusicAlarms::decodeSnooze)
        val put = MusicAlarms.decodeSnooze(open(context, "player_state").getString(MusicAlarms.PREF_SNOOZE_KEY, null))?.takeIf { it.at > now }
        return settle(alarms, rang) to put
    }

    /** Only a ring that [alarms] still expects counts: the note is never erased, and an alarm may have been set again since. */
    internal fun settle(alarms: List<MusicAlarm>, rang: List<AlarmSnooze>, zone: ZoneId = ZoneId.systemDefault()): List<MusicAlarm> = alarms.map { alarm ->
        rang.filter { it.alarmId == alarm.id }.sortedBy { it.at }
            .fold(alarm) { left, ring -> if (left.nextTrigger(ring.at - 1, zone) == ring.at) left.afterRinging(ring.at) else left }
    }

    /** Follows the clock, and steps aside for the app at the unlock. */
    internal fun watch(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_UNLOCKED) AlarmCenter.standDown() else AlarmCenter.reload()
            }
        }
        val filter = IntentFilter(Intent.ACTION_USER_UNLOCKED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}

class LockedAlarmReceiver : AlarmReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Unlocked, the app rings its own alarms. What already rings here is seen through to its end.
        if (BeforeUnlock.isUnlocked(context) && intent.action != ACTION_BEAT) return
        super.onReceive(context, intent)
    }
}

class LockedAlarmService : AlarmService()
