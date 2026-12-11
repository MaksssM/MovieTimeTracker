package com.example.movietime.worker

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.movietime.data.backup.BackupManager
import com.example.movietime.data.repository.AppRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Weekly safety backup: an internal copy (restorable from Settings →
 * Manage backups, last [com.example.movietime.data.backup.MAX_AUTO_BACKUPS]
 * kept) plus a copy in Downloads/MovieTime (survives uninstall, last 5 kept).
 * Runs fully offline/local.
 */
@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AppRepository
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting auto-backup work")
        return try {
            val backupManager = BackupManager(applicationContext, repository)
            val internal = backupManager.createAutoBackup()
            val downloads = backupManager.createAutoBackupToDownloads()
            if (internal.isFailure || downloads.isFailure) {
                Log.e(
                    TAG,
                    "Auto-backup failed: internal=${internal.exceptionOrNull()} " +
                        "downloads=${downloads.exceptionOrNull()}"
                )
                Result.retry()
            } else {
                Log.d(
                    TAG,
                    "Auto-backup done: internal=${internal.getOrNull()} " +
                        "downloads=${downloads.getOrNull()}"
                )
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error in AutoBackupWorker", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "AutoBackupWorker"
    }
}
