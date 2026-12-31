package com.novaos.launcher

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.io.File

/**
 * Lightweight Android-supported JobService that runs ONLY while the device is idle and charging.
 * Trims stale swap segments and expired temporary files — zero persistent foreground services.
 */
class NovaMaintenanceJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? NovaApplication ?: return false
        Thread {
            runCatching {
                val sevenDaysMs = 7L * 24L * 3600L * 1000L
                app.container.memoryManager.swapStore.trimOlderThan(sevenDaysMs)
                // Clean any temporary benchmark files left in cacheDir
                File(cacheDir, "nova_io_bench.tmp").takeIf { it.exists() }?.delete()
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 4096

        fun schedulePeriodic(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val existing = scheduler.getPendingJob(JOB_ID)
            if (existing != null) return
            val component = ComponentName(context, NovaMaintenanceJobService::class.java)
            val job = JobInfo.Builder(JOB_ID, component)
                .setRequiresDeviceIdle(true)
                .setRequiresCharging(true)
                .setPeriodic(24L * 60L * 60L * 1000L) // Once per day when idle + charging
                .build()
            runCatching { scheduler.schedule(job) }
        }
    }
}
