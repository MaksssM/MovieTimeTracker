package com.example.movietime.worker

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.movietime.R
import com.example.movietime.data.repository.AppRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Weekly digest notification: episodes watched in the last 7 days plus how
 * many series are currently in progress. Data comes only from the local
 * Room database, so it works fully offline.
 */
@HiltWorker
class WeeklyDigestWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AppRepository
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting weekly digest work")
        return try {
            val weekAgo = System.currentTimeMillis() - WEEK_MS
            val episodesThisWeek = repository.getEpisodeProgressForBackup().count { progress ->
                progress.watched && (progress.watchedAt ?: 0L) >= weekAgo
            }
            val watchingSeries = repository.getWatchingItemsForBackup().count { it.mediaType == "tv" }

            val res = applicationContext.resources
            val episodesText = res.getQuantityString(
                R.plurals.notif_digest_episodes, episodesThisWeek, episodesThisWeek
            )
            val text = applicationContext.getString(
                R.string.notif_digest_text, episodesText, watchingSeries
            )
            NotificationHelper.createDigestNotification(applicationContext, text)

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error in WeeklyDigestWorker", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "WeeklyDigestWorker"
        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    }
}
