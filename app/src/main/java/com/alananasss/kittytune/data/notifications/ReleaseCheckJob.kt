package com.alananasss.kittytune.data.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Looks for the releases of followed artists while the app is closed, about every half hour. SoundCloud's app does
 * not have to: its servers wake it up. Android may space these out to save the battery.
 */
class ReleaseCheckJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { AppNotifiers.checkReleases(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    /** Cut short, by a lost network for one: the next round picks up from the same place. */
    override fun onStopJob(params: JobParameters): Boolean = false

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID = 7301
        private const val EVERY_MS = 30 * 60_000L

        /** On or off after the settings. One already waiting is left alone: setting it again would restart its wait. */
        fun arrange(context: Context) {
            runCatching {
                val jobs = context.getSystemService(JobScheduler::class.java) ?: return
                val prefs = PlayerPreferences(context)
                if (!prefs.getActivityNotificationsEnabled() || !prefs.getReleaseNotificationsEnabled()) return jobs.cancel(ID)
                if (jobs.getPendingJob(ID) != null) return
                jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(context, ReleaseCheckJob::class.java))
                        .setPeriodic(EVERY_MS)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build(),
                )
            }
        }
    }
}
