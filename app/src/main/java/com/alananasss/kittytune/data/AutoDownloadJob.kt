package com.alananasss.kittytune.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lets the automatic downloads go on with the app closed: a few times a day for what was liked elsewhere, and as soon
 * as the right network is there when something is left to fetch. Android gives each go about ten minutes; cut short,
 * it is started again for the rest.
 */
class AutoDownloadJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            val again = runCatching {
                (application as KittyTuneApp).ensurePlayerDependencies()
                AutoDownloadLibrary.start()
                AutoDownloadLibrary.runOnce()
            }.getOrDefault(true)
            jobFinished(params, again && params.jobId == REST_ID)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = params.jobId == REST_ID

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val REGULAR_ID = 7302
        private const val REST_ID = 7303
        private const val EVERY_MS = 6 * 3_600_000L

        /** [unfinished] asks for another go once the network allows it. */
        fun arrange(context: Context, on: Boolean, unfinished: Boolean) {
            runCatching {
                val jobs = context.getSystemService(JobScheduler::class.java) ?: return
                if (!on) {
                    jobs.cancel(REGULAR_ID)
                    jobs.cancel(REST_ID)
                    return
                }
                val network = if (DownloadWifiOnly.isOn) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
                fun job(id: Int) = JobInfo.Builder(id, ComponentName(context, AutoDownloadJob::class.java))
                    .setRequiredNetworkType(network)
                    .setPersisted(true)
                // One already waiting is left alone: setting it again would restart its wait, or stop it while it runs.
                if (jobs.getPendingJob(REGULAR_ID)?.networkType != network) {
                    jobs.schedule(job(REGULAR_ID).setPeriodic(EVERY_MS).setRequiresStorageNotLow(true).build())
                }
                if (unfinished && jobs.getPendingJob(REST_ID)?.networkType != network) {
                    jobs.schedule(job(REST_ID).setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build())
                }
            }
        }
    }
}
