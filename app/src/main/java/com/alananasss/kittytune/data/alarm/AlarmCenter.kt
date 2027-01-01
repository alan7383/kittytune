package com.alananasss.kittytune.data.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.core.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The music alarms of the phone: the list, and the system alarm set for the next one.
 *
 * Only the next ring is handed to [AlarmManager], and set again after every change, ring, reboot, update or clock
 * change. setAlarmClock is the one kind of alarm that Doze does not delay, that shows in the status bar, and from
 * which a foreground service may be started.
 */
object AlarmCenter {
    /** The alarm that is ringing. [bell] once the built-in sound has taken over from the music. */
    data class Ringing(val alarm: MusicAlarm, val at: Long, val bell: Boolean)

    private const val TAG = "AlarmCenter"
    private const val WARM_UP_MS = 2 * 60_000L

    /** Should the alarm itself be lost, by a system that held it back or an app that died on it, this one rings. */
    private const val BACKUP_MS = 30_000L

    /** While an alarm rings, how often it is checked that it still does. */
    private const val BEAT_MS = 60_000L
    private const val UPCOMING_MS = 2 * 3_600_000L

    /** While an alarm rings, what it takes to ring again should the app not live to see the end of it. */
    private const val PREF_GUARD = "music_alarm_ringing"
    private const val PREF_UPCOMING = "music_alarm_upcoming"
    private const val PREF_UPCOMING_SHOWN = "music_alarm_upcoming_shown"
    const val PREF_VOLUME_KEYS = "music_alarm_volume_keys"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: Context
    private val prefs: SharedPreferences by lazy { app.getSharedPreferences("player_state", Context.MODE_PRIVATE) }

    private val _alarms = MutableStateFlow<List<MusicAlarm>>(emptyList())
    val alarms: StateFlow<List<MusicAlarm>> = _alarms.asStateFlow()
    private val _snooze = MutableStateFlow<AlarmSnooze?>(null)
    val snooze: StateFlow<AlarmSnooze?> = _snooze.asStateFlow()

    internal val mutableRinging = MutableStateFlow<Ringing?>(null)
    val ringing: StateFlow<Ringing?> = mutableRinging.asStateFlow()

    /** An alarm to create with this music, asked for from a song's menu. The alarms page takes it. */
    val draftSource = MutableStateFlow<AlarmSource?>(null)

    // A field: SharedPreferences only keeps a weak reference to its listeners.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // Null on a clear; a restored backup writes these keys without going through this object.
        if (key == null || key == MusicAlarms.PREF_KEY || key == MusicAlarms.PREF_SNOOZE_KEY) reload()
    }

    /** Once per process, from the application: an alarm that fires starts the process for it. */
    fun init(context: Context) {
        // Not its applicationContext: that is not known yet to an application being created.
        app = context
        scope.launch {
            prefs.registerOnSharedPreferenceChangeListener(listener)
            if (BeforeUnlock.isThisProcess) BeforeUnlock.watch(app) else adopt()
            reload()
            // The app died while it rang. Not at once: the system may be about to start the service again by itself.
            if (guard() != null) scheduleBeat(15_000)
        }
    }

    /** Takes over from what rang before the first unlock. */
    @Synchronized
    private fun adopt() {
        val before = stored()
        val (alarms, put) = runCatching { BeforeUnlock.adopt(app, before, System.currentTimeMillis()) }.getOrNull() ?: return
        standDown()
        if (alarms != before || (put != null && put != storedSnooze())) store(alarms, put ?: storedSnooze())
    }

    /** Leaves the alarms of the process that rings before the unlock to the app. */
    internal fun standDown() {
        val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (action in listOf(AlarmReceiver.ACTION_RING, AlarmReceiver.ACTION_BACKUP)) {
            manager.cancel(broadcast(action, LockedAlarmReceiver::class.java))
        }
    }

    internal fun adoptSnooze(put: AlarmSnooze) = store(snooze = put)

    @Synchronized
    internal fun reload() {
        _alarms.value = MusicAlarms.decode(prefs.getString(MusicAlarms.PREF_KEY, null))
        _snooze.value = MusicAlarms.decodeSnooze(prefs.getString(MusicAlarms.PREF_SNOOZE_KEY, null))
        if (!BeforeUnlock.isThisProcess) runCatching { BeforeUnlock.mirror(app, prefs, _alarms.value, _snooze.value) }
        schedule()
    }

    // --- the list ----------------------------------------------------------------------------

    /** Written at once, not queued: an alarm must survive the phone being switched off right after. */
    @Synchronized
    private fun store(alarms: List<MusicAlarm> = stored(), snooze: AlarmSnooze? = storedSnooze()) {
        prefs.edit()
            .putString(MusicAlarms.PREF_KEY, MusicAlarms.encode(alarms))
            .putString(MusicAlarms.PREF_SNOOZE_KEY, MusicAlarms.encodeSnooze(snooze))
            .commit()
        reload()
    }

    private fun stored() = MusicAlarms.decode(prefs.getString(MusicAlarms.PREF_KEY, null))
    private fun storedSnooze() = MusicAlarms.decodeSnooze(prefs.getString(MusicAlarms.PREF_SNOOZE_KEY, null))
    private fun snoozeWithout(id: Long) = storedSnooze()?.takeIf { it.alarmId != id }

    /** Saves [alarm], new or changed, and switches it on. Its rings up to [skipUntil] are left out. */
    @Synchronized
    fun save(alarm: MusicAlarm, skipUntil: Long? = null) {
        val armed = alarm.armed(System.currentTimeMillis()).let { if (skipUntil != null) it.copy(skipUntil = maxOf(it.skipUntil, skipUntil)) else it }
        val list = stored()
        store(if (list.any { it.id == alarm.id }) list.map { if (it.id == alarm.id) armed else it } else list + armed, snoozeWithout(alarm.id))
        scope.launch { AlarmMusic.warmUp(armed) }
    }

    @Synchronized
    private fun updateOne(id: Long, change: (MusicAlarm) -> MusicAlarm) = store(stored().map { if (it.id == id) change(it) else it })

    @Synchronized
    fun setEnabled(id: Long, enabled: Boolean) {
        if (!enabled) store(snooze = snoozeWithout(id))
        updateOne(id) { if (enabled) it.armed(System.currentTimeMillis()) else it.copy(enabled = false) }
    }

    @Synchronized
    fun delete(id: Long) = store(stored().filterNot { it.id == id }, snoozeWithout(id))

    /** Takes back a deletion. */
    @Synchronized
    fun restore(alarm: MusicAlarm) = store(stored().filterNot { it.id == alarm.id } + alarm.restored(System.currentTimeMillis()))

    /** Leaves out the ring at [at], if it is still the next one: the notification asking may be an old one. */
    fun skip(id: Long, at: Long) = updateOne(id) {
        val now = System.currentTimeMillis()
        if (it.nextTrigger(now) == at) it.skippingNext(now) else it
    }

    // --- options -----------------------------------------------------------------------------

    /** What the volume buttons do to an alarm that rings. */
    enum class VolumeKeys { VOLUME, SNOOZE, STOP, NOTHING }

    var volumeKeys: VolumeKeys
        get() = prefs.getString(PREF_VOLUME_KEYS, null).let { name -> VolumeKeys.entries.firstOrNull { it.name == name } ?: VolumeKeys.VOLUME }
        set(value) {
            prefs.edit().putString(PREF_VOLUME_KEYS, value.name).apply()
            scope.launch { reload() }
        }

    var announces: Boolean
        get() = prefs.getBoolean(PREF_UPCOMING, true)
        set(value) {
            prefs.edit().putBoolean(PREF_UPCOMING, value).remove(PREF_UPCOMING_SHOWN).apply()
            scope.launch { reload() }
        }

    fun cancelSnooze() = store(snooze = null)

    internal fun snooze(alarm: MusicAlarm): Long {
        val at = System.currentTimeMillis() + alarm.snoozeMinutes * 60_000L
        if (BeforeUnlock.isThisProcess && BeforeUnlock.isUnlocked(app)) {
            app.sendBroadcast(
                Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_ADOPT)
                    .putExtra(AlarmReceiver.EXTRA_ID, alarm.id).putExtra(AlarmReceiver.EXTRA_AT, at),
            )
        } else store(snooze = AlarmSnooze(alarm.id, at))
        return at
    }

    fun command(command: AlarmCommand) = AlarmService.commands?.trySend(command)

    // --- the system alarm --------------------------------------------------------------------

    fun canRingOnTime(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    private val receiver get() = if (BeforeUnlock.isThisProcess) LockedAlarmReceiver::class.java else AlarmReceiver::class.java

    private fun broadcast(action: String, to: Class<out AlarmReceiver> = receiver) = PendingIntent.getBroadcast(
        app, 0, Intent(app, to).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Exact, or as near as the system lets it be. */
    private fun AlarmManager.wake(at: Long, operation: PendingIntent) {
        try {
            if (canRingOnTime(app)) setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
            else setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        } catch (refused: SecurityException) {
            setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
    }

    @Synchronized
    private fun schedule() {
        val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val ring = broadcast(AlarmReceiver.ACTION_RING)
        val warmUp = broadcast(AlarmReceiver.ACTION_WARM_UP)
        val backup = broadcast(AlarmReceiver.ACTION_BACKUP)
        val now = System.currentTimeMillis()
        announce(manager, now)
        // Something due already is rung at once: from an alarm, since only that may start the service from here.
        val overdue = MusicAlarms.due(_alarms.value, _snooze.value, now).isNotEmpty()
        val at = if (overdue) now + 1_000 else MusicAlarms.next(_alarms.value, _snooze.value, now)?.at
        if (at == null) {
            manager.cancel(ring)
            manager.cancel(backup)
            manager.cancel(warmUp)
            return
        }
        manager.wake(at + BACKUP_MS, backup)
        if (!canRingOnTime(app)) {
            Log.w(TAG, "Exact alarms are not allowed")
            // Late by some minutes, which still beats silence. The alarms page asks for the permission.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
            return
        }
        val show = PendingIntent.getActivity(
            app, 1, Intent(app, MainActivity::class.java).putExtra(EXTRA_OPEN_ALARMS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), ring)
            if (at - now > WARM_UP_MS) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - WARM_UP_MS, warmUp) else manager.cancel(warmUp)
        } catch (refused: SecurityException) {
            Log.w(TAG, "Exact alarm refused", refused)
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
        }
    }

    /** The notifications of what is to come: an alarm in the next two hours, one put off. */
    private fun announce(manager: AlarmManager, now: Long) {
        AlarmNotifications.showSnoozed(app, _snooze.value?.takeIf { it.at > now }?.let { put -> _alarms.value.firstOrNull { it.id == put.alarmId }?.let { it to put.at } })
        val later = broadcast(AlarmReceiver.ACTION_UPCOMING)
        // Nothing to say on a phone that nobody has unlocked: it could not be acted upon.
        val next = if (announces && !BeforeUnlock.isThisProcess) MusicAlarms.next(_alarms.value, null, now) else null
        if (next == null || next.at - now > UPCOMING_MS) {
            AlarmNotifications.hideUpcoming(app)
            prefs.edit().remove(PREF_UPCOMING_SHOWN).apply()
            if (next == null) manager.cancel(later) else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at - UPCOMING_MS, later)
            return
        }
        manager.cancel(later)
        // Once for each ring: it does not come back after being swiped away.
        val key = "${next.alarm.id}:${next.at}"
        if (prefs.getString(PREF_UPCOMING_SHOWN, null) == key) return
        prefs.edit().putString(PREF_UPCOMING_SHOWN, key).apply()
        AlarmNotifications.showUpcoming(app, next.alarm, next.at)
    }

    // --- an alarm that rings -----------------------------------------------------------------

    private fun guard() = MusicAlarms.decodeSnooze(prefs.getString(PREF_GUARD, null))
    private fun scheduleBeat(delay: Long) =
        (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).wake(System.currentTimeMillis() + delay, broadcast(AlarmReceiver.ACTION_BEAT))

    /** The alarm that should be ringing but is not. Looked at every minute until it has been answered. */
    @Synchronized
    internal fun beat(): AlarmTrigger? {
        val guard = guard() ?: return null
        val shown = ringing.value
        if (shown != null) {
            scheduleBeat(BEAT_MS)
            return null
        }
        val alarm = stored().firstOrNull { it.id == guard.alarmId }
        val age = System.currentTimeMillis() - guard.at
        val patience = (alarm?.silenceMinutes?.takeIf { it > 0 } ?: 60) * 60_000L
        if (alarm == null || age !in 0..patience) {
            prefs.edit().remove(PREF_GUARD).commit()
            if (alarm != null) AlarmNotifications.showMissed(app, alarm, guard.at, str("alarm_missed_interrupted"))
            return null
        }
        scheduleBeat(BEAT_MS)
        // With the built-in sound: the music may be what went wrong.
        return AlarmTrigger(alarm.copy(source = AlarmSource(AlarmSourceKind.CHIME)), guard.at, false)
    }

    /** The ring at [at] was answered, or gave up. */
    @Synchronized
    internal fun answered(alarm: MusicAlarm, at: Long) {
        if (guard() == AlarmSnooze(alarm.id, at)) {
            prefs.edit().remove(PREF_GUARD).commit()
            (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(broadcast(AlarmReceiver.ACTION_BEAT))
        }
    }

    /**
     * Takes what is due off the list and returns the ring to play, if any. What came too late (the phone was off)
     * is reported instead.
     */
    @Synchronized
    internal fun takeDue(): AlarmTrigger? {
        val now = System.currentTimeMillis()
        val due = MusicAlarms.due(stored(), storedSnooze(), now)
        if (due.isEmpty()) {
            reload()
            return null
        }
        val rang = due.filterNot { it.isSnooze }.associate { it.alarm.id to it.at }
        val (late, onTime) = due.partition { now - it.at > MusicAlarms.LATE_GRACE_MS }
        // Two alarms for the same minute are one awakening: the last one set for it rings.
        val ring = onTime.lastOrNull()
        // Before it comes off the list: from here on, one or the other makes it ring.
        if (ring != null) {
            prefs.edit().putString(PREF_GUARD, MusicAlarms.encodeSnooze(AlarmSnooze(ring.alarm.id, ring.at))).commit()
            scheduleBeat(BEAT_MS)
        }
        if (BeforeUnlock.isThisProcess) BeforeUnlock.note(app, due.filterNot { it.isSnooze })
        store(
            stored().map { alarm -> rang[alarm.id]?.let(alarm::afterRinging) ?: alarm },
            if (due.any { it.isSnooze }) null else storedSnooze(),
        )
        late.forEach { AlarmNotifications.showMissed(app, it.alarm, it.at, str("alarm_missed_off")) }
        return ring
    }

    internal suspend fun warmUpNext() {
        MusicAlarms.next(stored(), storedSnooze(), System.currentTimeMillis())?.let { AlarmMusic.warmUp(it.alarm) }
    }

    const val EXTRA_OPEN_ALARMS = "open_alarms"
}
