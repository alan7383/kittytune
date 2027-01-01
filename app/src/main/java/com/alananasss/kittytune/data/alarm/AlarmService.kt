package com.alananasss.kittytune.data.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.sync.ConnectManager
import com.alananasss.kittytune.ui.alarm.AlarmFormat
import com.alananasss.kittytune.ui.player.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Rings: keeps the phone awake, plays, vibrates and puts [com.alananasss.kittytune.ui.alarm.AlarmActivity] on screen. */
open class AlarmService : Service() {
    private val scope: CoroutineScope = MainScope()
    private var ringJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = AlarmCommand.entries.firstOrNull { it.name == intent?.action }
        if (command != null) {
            commands?.trySend(command)
            if (ringJob?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        val alarm = MusicAlarms.decode(intent?.getStringExtra(EXTRA_ALARM)).firstOrNull()
        if (alarm == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val at = intent?.getLongExtra(EXTRA_AT, 0L) ?: 0L
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(
            this, AlarmNotifications.RINGING_ID,
            AlarmNotifications.ringing(this, alarm, AlarmFormat.sourceTitle(alarm.source)), type,
        )
        val previous = ringJob
        ringJob = scope.launch {
            // Shown before the one it replaces goes, whose screen would close otherwise.
            AlarmCenter.mutableRinging.value = AlarmCenter.Ringing(alarm, at, bell = alarm.source.kind == AlarmSourceKind.CHIME)
            previous?.let { it.cancel(); it.join() }
            ring(alarm, at)
            ServiceCompat.stopForeground(this@AlarmService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        // Killed while it rings, it is started again with the same alarm.
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun ring(alarm: MusicAlarm, at: Long) {
        val channel = AlarmRinger.commands()
        commands = channel
        AlarmCenter.mutableRinging.value = AlarmCenter.Ringing(alarm, at, bell = alarm.source.kind == AlarmSourceKind.CHIME)
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KittyTune:Alarm")
        wakeLock.acquire(if (alarm.silenceMinutes > 0) (alarm.silenceMinutes + 1) * 60_000L else 6 * 3_600_000L)
        val vibrator = if (alarm.vibrate) vibrator() else null
        val deck = PlayerDeck()
        var outcome: AlarmOutcome? = null
        try {
            vibrator?.let(::vibrate)
            outcome = AlarmRinger.ring(
                alarm = alarm,
                deck = deck,
                bell = AndroidAlarmBell(this),
                commands = channel,
                onBell = {
                    AlarmCenter.mutableRinging.value = AlarmCenter.mutableRinging.value?.copy(bell = true)
                    if (alarm.source.kind != AlarmSourceKind.CHIME) AlarmNotifications.updateRinging(this, alarm, str("alarm_music_failed"))
                },
                clock = SystemClock::elapsedRealtime,
            )
        } finally {
            vibrator?.cancel()
            deck.release(keepPlaying = outcome == AlarmOutcome.KEPT_PLAYING)
            if (wakeLock.isHeld) wakeLock.release()
            commands = null
            AlarmCenter.mutableRinging.update { shown -> shown?.takeUnless { it.alarm.id == alarm.id && it.at == at } }
        }
        if (outcome != null) withContext(Dispatchers.IO) { AlarmCenter.answered(alarm, at) }
        when (outcome) {
            AlarmOutcome.SNOOZED -> withContext(Dispatchers.IO) { AlarmCenter.snooze(alarm) }
            AlarmOutcome.SILENCED -> AlarmNotifications.showMissed(this, alarm, at, whyUnheard(alarm))
            else -> Unit
        }
    }

    private fun whyUnheard(alarm: MusicAlarm): String {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val quiet = audio.getStreamVolume(AudioManager.STREAM_ALARM) * 5 < audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        return listOfNotNull(str("alarm_missed_unanswered", alarm.silenceMinutes), if (quiet) str("alarm_volume_low_title") + "." else null).joinToString(" ")
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (getSystemService(VIBRATOR_SERVICE) as? Vibrator)

    private fun vibrate(vibrator: Vibrator) {
        // A swell and a rest, rather than a phone rattling on a bedside table.
        val timings = longArrayOf(60, 60, 60, 60, 80, 120, 260, 1_100)
        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, intArrayOf(40, 60, 85, 115, 150, 190, 235, 0), 0)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0, 500, 1_100), 0)
        }
        // As an alarm: "do not disturb" lets it through as it does the sound.
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, attributes)
    }

    private inner class PlayerDeck : AlarmDeck {
        private var player: PlayerViewModel? = null
        private var music: AlarmMusic.Playable? = null
        private val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        override suspend fun start(alarm: MusicAlarm): Boolean {
            val app = KittyTuneApp.instance
            withContext(Dispatchers.IO) { app.ensurePlayerDependencies() }
            music = AlarmMusic.resolve(alarm) ?: return false
            // On this phone, even if the music was last sent to another device.
            ConnectManager.activateLocalRenderer()
            val started = app.playerViewModel
            MusicManager.setAlarmRouting(true)
            started.beginAlarmPlayback()
            player = started
            replay()
            return true
        }

        override fun replay() {
            val music = music ?: return
            player?.playPlaylist(music.tracks, 0, music.context, maintainPlayerState = true, respectShuffle = false)
        }

        override val state: AlarmDeck.State
            get() {
                val player = player ?: return AlarmDeck.State.LOADING
                return when {
                    player.playbackFailed -> AlarmDeck.State.FAILED
                    // The engine's own word: the view model says "playing" from the moment it was asked to.
                    MusicManager.isAudible -> AlarmDeck.State.PLAYING
                    player.isLoading -> AlarmDeck.State.LOADING
                    MusicManager.isQueueOver -> AlarmDeck.State.ENDED
                    MusicManager.playWhenReadyRequested -> AlarmDeck.State.LOADING
                    else -> AlarmDeck.State.PAUSED
                }
            }

        override fun setLevel(level: Float) {
            // Somebody already on the phone does not need the whole of it in their ear.
            val onCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
            player?.setAlarmLevel(if (onCall) level * 0.125f else level)
        }

        /** Also music that was already on when a chime rings. */
        override fun pause() {
            player?.pause() ?: if (!BeforeUnlock.isThisProcess) MusicManager.pauseIfPlaying() else Unit
        }

        fun release(keepPlaying: Boolean) {
            val player = player ?: return
            if (!keepPlaying) player.pause()
            MusicManager.setAlarmRouting(false)
            player.endAlarmPlayback()
        }
    }

    companion object {
        private const val EXTRA_ALARM = "alarm"
        private const val EXTRA_AT = "at"

        @Volatile
        internal var commands: Channel<AlarmCommand>? = null

        internal val component get() = if (BeforeUnlock.isThisProcess) LockedAlarmService::class.java else AlarmService::class.java

        internal fun ring(context: Context, trigger: AlarmTrigger) = ContextCompat.startForegroundService(
            context,
            Intent(context, component)
                .putExtra(EXTRA_ALARM, MusicAlarms.encode(listOf(trigger.alarm)))
                .putExtra(EXTRA_AT, trigger.at),
        )
    }
}
