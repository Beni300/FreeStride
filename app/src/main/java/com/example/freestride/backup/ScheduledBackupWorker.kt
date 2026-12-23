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
import androidx.work.workDataOf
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
        val mode = inputData.getString(KEY_MODE) ?: MODE_ALL

        if (mode == MODE_LOCAL || mode == MODE_ALL) {
            val localUriStr = prefs.localBackupTreeUri
            if (!localUriStr.isNullOrBlank()) {
                val res = LocalBackupManager.exportBackupToTree(
                    context = applicationContext,
                    treeUri = Uri.parse(localUriStr),
                    database = app.container.database
                )
                if (res.isSuccess) {
                    app.container.userPreferencesRepository.setLastBackupMillis(System.currentTimeMillis())
                }
            }
        }

        if (mode == MODE_DRIVE || mode == MODE_ALL) {
            // Only keep queued Drive backup if explicit consent remains valid;
            // actual OAuth token request happens via interactive user confirmation.
            if (prefs.driveBackupConsented && prefs.driveBackupEnabled && DriveBackupManager.isConfigured()) {
                app.container.userPreferencesRepository.setPendingDriveBackup(true)
            }
        }
        return Result.success()
    }

    companion object {
        private const val LEGACY_WORK_NAME = "freestride_weekly_backup"
        private const val UNIQUE_LOCAL_WORK_NAME = "freestride_weekly_local_backup"
        private const val UNIQUE_DRIVE_WORK_NAME = "freestride_weekly_drive_backup"
        private const val KEY_MODE = "backup_mode"
        private const val MODE_LOCAL = "local"
        private const val MODE_DRIVE = "drive"
        private const val MODE_ALL = "all"

        fun scheduleWeekly(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_WORK_NAME)
            // Offline local SAF backup never requires network connectivity
            val localConstraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .setRequiresBatteryNotLow(true)
                .build()
            val localRequest = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(7, TimeUnit.DAYS)
                .setInputData(workDataOf(KEY_MODE to MODE_LOCAL))
                .setConstraints(localConstraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_LOCAL_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                localRequest
            )

            // Drive backup queueing only runs when connected
            val driveConstraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val driveRequest = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(7, TimeUnit.DAYS)
                .setInputData(workDataOf(KEY_MODE to MODE_DRIVE))
                .setConstraints(driveConstraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_DRIVE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                driveRequest
            )
        }
    }
}
