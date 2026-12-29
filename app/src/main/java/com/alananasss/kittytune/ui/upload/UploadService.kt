package com.alananasss.kittytune.ui.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.upload.UploadState
import com.alananasss.kittytune.data.upload.UploadStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while a track is on its way, so that leaving it does not cut the upload, and says in a
 * notification how far it is. The upload itself stays with [UploadViewModel].
 */
class UploadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val upload = UploadViewModel.current()
        if (intent?.action == CANCEL) {
            upload.cancelUpload()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, ONGOING, progress(upload.uploadState.value as? UploadState.Uploading, upload.title),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (_: RuntimeException) {
            // Android can refuse it, from the background for one: the upload then goes on as long as the app does.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                var shown: Pair<UploadStep, Int>? = null
                upload.uploadState.collect { state ->
                    if (state is UploadState.Uploading) {
                        // Android drops notifications that change too often.
                        val now = state.step to (state.progress * 100).toInt()
                        if (now != shown) {
                            shown = now
                            notify(ONGOING, progress(state, upload.title))
                        }
                    } else {
                        ServiceCompat.stopForeground(this@UploadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        if (!upload.isPageOpen) outcome(state)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android gives this kind of work a few hours a day. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun progress(state: UploadState.Uploading?, title: String) = builder(title)
        .setContentText(str((state?.step ?: UploadStep.FETCHING_POLICY).labelKey))
        .setProgress(100, ((state?.progress ?: 0f) * 100).toInt(), state == null)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(0, str("upload_btn_cancel"), PendingIntent.getService(this, 1, Intent(this, UploadService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun outcome(state: UploadState) {
        when (state) {
            is UploadState.Success -> notify(FINISHED, builder(str("upload_screen_title")).setContentText(UploadViewModel.current().sentCount.let { if (it > 1) str("upload_series_done", it) else str("upload_background_done", state.trackTitle) }).setAutoCancel(true).build())
            is UploadState.Error -> {
                val why = str(state.messageKey, state.formatArg.orEmpty())
                notify(FINISHED, builder(str("upload_error_title")).setContentText(why).setStyle(NotificationCompat.BigTextStyle().bigText(why)).setAutoCancel(true).build())
            }
            else -> Unit
        }
    }

    private fun notify(id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(this).notify(id, notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed; the upload does not need them.
        }
    }

    private fun builder(title: String): NotificationCompat.Builder {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, str("upload_screen_title"), NotificationManager.IMPORTANCE_LOW))
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
    }

    companion object {
        private const val CHANNEL = "kittytune_uploads"
        private const val CANCEL = "cancel"
        private const val ONGOING = 7301
        private const val FINISHED = 7302

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, UploadService::class.java))
            } catch (_: IllegalStateException) {
                // Not from the background, says Android: the upload goes on while the app is there.
            }
        }
    }
}
