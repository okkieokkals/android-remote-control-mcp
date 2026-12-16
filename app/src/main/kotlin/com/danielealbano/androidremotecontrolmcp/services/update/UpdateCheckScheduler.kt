package com.danielealbano.androidremotecontrolmcp.services.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

/** Cancels the old periodic update check and enqueues the on-open [UpdateCheckWorker] via WorkManager. */
object UpdateCheckScheduler {
    private const val PERIODIC_WORK_NAME = "update_check_periodic"
    private const val ON_OPEN_WORK_NAME = "update_check_on_open"

    /**
     * Drops any recurring update check. This fork must not poll upstream releases, including a job
     * enqueued by an older build.
     */
    fun schedulePeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    /**
     * Runs a one-off check when the app is opened. [ExistingWorkPolicy.KEEP] collapses rapid
     * foreground transitions into a single in-flight check; the coordinator additionally applies a
     * time-based throttle so completed on-open checks cannot spam the GitHub API.
     */
    fun checkOnOpen(context: Context) {
        val request =
            OneTimeWorkRequestBuilder<UpdateCheckWorker>()
                .setConstraints(networkConstraints())
                .setInputData(workDataOf(UpdateCheckWorker.KEY_ON_OPEN to true))
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ON_OPEN_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun networkConstraints(): Constraints =
        Constraints
            .Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
}
