package com.example.freestride.backup

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.freestride.FreeStrideApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class ScheduledBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FreeStrideApp ?: return Result.failure()
        val prefs = app.container.userPreferencesRepository.preferences.first()
        var didAnyBackup = false

        // Local SAF folder backup if user explicitly picked a folder
        val localUriStr = prefs.localBackupTreeUri
        if (!localUriStr.isNullOrBlank()) {
            val res = LocalBackupManager.exportBackupToTree(
                context = applicationContext,
                treeUri = Uri.parse(localUriStr),
                database = app.container.database
            )
            if (res.isSuccess) didAnyBackup = true
        }

        // Only keep queued Drive backup if explicit consent remains valid;
        // actual OAuth token request happens via interactive user confirmation.
        if (prefs.driveBackupConsented && prefs.driveBackupEnabled && DriveBackupManager.isConfigured()) {
            app.container.userPreferencesRepository.setPendingDriveBackup(true)
        }

        if (didAnyBackup) {
            app.container.userPreferencesRepository.setLastBackupMillis(System.currentTimeMillis())
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "freestride_weekly_backup"

        fun scheduleWeekly(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
