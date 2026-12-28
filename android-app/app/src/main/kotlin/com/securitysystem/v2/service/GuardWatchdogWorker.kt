package com.securitysystem.v2.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.securitysystem.v2.data.prefs.SecurePrefs
import java.util.concurrent.TimeUnit

class GuardWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = SecurePrefs(applicationContext).load()
        if (settings.guardServiceEnabled && settings.isConfigured) {
            AlarmMonitorService.start(applicationContext)
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "secsys_v2_guard_watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<GuardWatchdogWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
