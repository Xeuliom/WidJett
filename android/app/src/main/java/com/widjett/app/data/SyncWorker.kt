package com.widjett.app.data

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/**
 * WorkManager job that runs every 15 minutes on Wi-Fi.
 * Does a bidirectional sync: pull from desktop then push local changes.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db     = WidJettApp.database
        val repo   = SyncRepository(applicationContext, db)
        val config = repo.loadConfig()

        if (!config.isConfigured) return Result.success()

        // 1. Push local → desktop
        val pushResult = repo.pushToDesktop(config)
        // 2. Pull desktop → local
        val pullResult = repo.pullFromDesktop(config)

        return if (pullResult is SyncResult.Error && pushResult is SyncResult.Error) {
            // Both failed — retry later
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "widjett_periodic_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        /** One-shot immediate sync — called when user taps "Sync Now" */
        fun runOnce(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
