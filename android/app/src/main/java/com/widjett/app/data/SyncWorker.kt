package com.widjett.app.data

import android.content.Context
import androidx.work.*
import com.widjett.app.widget.WidgetUpdater
import java.util.concurrent.TimeUnit

/**
 * WorkManager job that runs every 15 minutes (or on-demand after widget edits).
 * Performs bidirectional sync: push local changes then pull desktop updates,
 * with automatic LAN re-discovery if the desktop's IP changed.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db   = WidJettApp.getDatabase(applicationContext)
        val repo = SyncRepository(applicationContext, db)
        var config = repo.loadConfig()

        if (!config.isConfigured) {
            WidgetUpdater.refreshAll(applicationContext)
            return Result.success()
        }

        // 1. Push local -> desktop (re-discover desktop if IP changed)
        var pushResult = repo.pushToDesktop(config)
        if (pushResult is SyncResult.Error && config.token.isNotBlank()) {
            val discovered = repo.autoDiscover(config)
            if (discovered != null) {
                config = discovered
                pushResult = repo.pushToDesktop(config)
            }
        }

        // 2. Pull desktop -> local
        val pullResult = repo.pullFromDesktop(config)

        // Always refresh home screen widgets after sync attempt
        WidgetUpdater.refreshAll(applicationContext)

        return if (pullResult is SyncResult.Error && pushResult is SyncResult.Error) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "widjett_periodic_sync"
        private const val ONCE_WORK_NAME = "widjett_immediate_sync"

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

        /** One-shot immediate sync — called from Sync widget or after quick widget edits */
        fun runOnce(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                ONCE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
