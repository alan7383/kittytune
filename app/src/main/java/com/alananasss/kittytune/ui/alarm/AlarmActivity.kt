package com.alananasss.kittytune.ui.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.alarm.AlarmCenter
import com.alananasss.kittytune.data.alarm.AlarmCommand
import com.alananasss.kittytune.data.alarm.BeforeUnlock
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import com.alananasss.kittytune.ui.theme.getDynamicTypography
import kotlinx.coroutines.flow.MutableStateFlow

/** The ringing alarm, over the lock screen. Leaves with the alarm, however that ends. */
open class AlarmActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(BeforeUnlock.storage(base))

    // Before the window sees them: nothing on this screen takes the volume buttons for itself.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!volume || AlarmCenter.ringing.value == null) return super.dispatchKeyEvent(event)
        val command = when (AlarmCenter.volumeKeys) {
            AlarmCenter.VolumeKeys.VOLUME -> return super.dispatchKeyEvent(event)
            AlarmCenter.VolumeKeys.SNOOZE -> AlarmCommand.SNOOZE
            AlarmCenter.VolumeKeys.STOP -> AlarmCommand.STOP
            AlarmCenter.VolumeKeys.NOTHING -> null
        }
        if (command != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) AlarmCenter.command(command)
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        // Back leaves the screen, not the alarm: it goes on ringing in its notification.
        onBackPressedDispatcher.addCallback(this) { moveTaskToBack(true) }

        setContent {
            AlarmTheme(remember { PlayerPreferences(this) }) {
                val ringing by AlarmCenter.ringing.collectAsState()
                val track by remember { if (BeforeUnlock.isThisProcess) MutableStateFlow(null) else MusicManager.currentTrackFlow }.collectAsState()
                LaunchedEffect(ringing) { if (ringing == null) finishAndRemoveTask() }
                val ground = wakeGround()
                val view = LocalView.current
                SideEffect {
                    WindowCompat.getInsetsController(window, view).run {
                        isAppearanceLightStatusBars = ground.luminance() > 0.5f
                        isAppearanceLightNavigationBars = isAppearanceLightStatusBars
                    }
                }
                Box(Modifier.fillMaxSize().background(ground)) {
                    ringing?.let { shown ->
                        AlarmRingingScreen(
                            alarm = shown.alarm,
                            song = track?.let {
                                RingingSong(it.title.orEmpty(), it.displayArtist.ifBlank { it.user?.username.orEmpty() }, it.artworkUrl.orEmpty())
                            },
                            bell = shown.bell,
                            now = rememberMinute(),
                            onCommand = AlarmCenter::command,
                            inside = Modifier.safeDrawingPadding(),
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, if (BeforeUnlock.isThisProcess) LockedAlarmActivity::class.java else AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

/** The same, on a phone that has not been unlocked since it started. */
class LockedAlarmActivity : AlarmActivity()

/** The theme chosen in the app, outside of its main activity. */
@Composable
private fun AlarmTheme(prefs: PlayerPreferences, content: @Composable () -> Unit) = SoundTuneTheme(
    themeMode = prefs.getThemeMode(),
    dynamicColor = prefs.getDynamicTheme(),
    trackDynamicColor = prefs.getTrackDynamicTheme(),
    pureBlack = prefs.getPureBlack(),
    keyColor = prefs.getKeyColor(),
    colorStyle = prefs.getColorStyle(),
    colorSpec = prefs.getColorSpec(),
    palette = prefs.getThemePalette(),
    darkSlots = ThemeColors.decode(prefs.getThemeColors(isDark = true)),
    lightSlots = ThemeColors.decode(prefs.getThemeColors(isDark = false)),
    typography = remember {
        getDynamicTypography(
            prefs.getCustomFontEnabled(), prefs.getFontWght(), prefs.getFontWdth(), prefs.getFontSlnt(),
            prefs.getFontRond(), prefs.getFontGrad(), prefs.getFontOpsz(),
        )
    },
    content = content,
)
