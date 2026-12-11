package com.example.movietime.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.movietime.R
import com.example.movietime.ui.main.MainActivity

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.movietime.worker.AutoBackupWorker
import com.example.movietime.worker.EpisodeNotificationWorker
import java.util.concurrent.TimeUnit

object NotificationHelper {

    private const val CHANNEL_ID_EPISODES = "new_episodes_channel"
    private const val CHANNEL_ID_RELEASES = "new_releases_channel"
    private const val WORK_TAG_EPISODES = "check_new_episodes"
    private const val WORK_TAG_DIGEST = "weekly_digest"
    private const val WORK_TAG_AUTO_BACKUP = "auto_backup"
    private const val WORK_NAME_AUTO_BACKUP_NOW = "auto_backup_now"
    private const val DIGEST_NOTIFICATION_ID = 7001

    fun scheduleEpisodeNotifications(context: Context, enableNotifications: Boolean) {
        val workManager = WorkManager.getInstance(context)

        if (enableNotifications) {
            // Check every 12 hours
            val episodeCheckWork = PeriodicWorkRequestBuilder<EpisodeNotificationWorker>(
                12, TimeUnit.HOURS
            ).addTag(WORK_TAG_EPISODES).build()

            workManager.enqueueUniquePeriodicWork(
                WORK_TAG_EPISODES,
                ExistingPeriodicWorkPolicy.UPDATE, // Update if settings changed or just keep
                episodeCheckWork
            )
        } else {
            workManager.cancelAllWorkByTag(WORK_TAG_EPISODES)
        }
    }

    fun scheduleWeeklyDigest(context: Context, enableDigest: Boolean) {
        val workManager = WorkManager.getInstance(context)

        if (enableDigest) {
            val digestWork = PeriodicWorkRequestBuilder<WeeklyDigestWorker>(
                7, TimeUnit.DAYS
            ).addTag(WORK_TAG_DIGEST).build()

            workManager.enqueueUniquePeriodicWork(
                WORK_TAG_DIGEST,
                ExistingPeriodicWorkPolicy.UPDATE,
                digestWork
            )
        } else {
            workManager.cancelAllWorkByTag(WORK_TAG_DIGEST)
        }
    }

    /**
     * Weekly auto-backup (internal + Downloads/MovieTime). Enabling also
     * enqueues a one-time backup right away so the first copy exists
     * immediately instead of a week later.
     */
    fun scheduleAutoBackup(context: Context, enableAutoBackup: Boolean) {
        val workManager = WorkManager.getInstance(context)

        if (enableAutoBackup) {
            val periodicWork = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                7, TimeUnit.DAYS
            ).addTag(WORK_TAG_AUTO_BACKUP).build()

            workManager.enqueueUniquePeriodicWork(
                WORK_TAG_AUTO_BACKUP,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicWork
            )

            val oneTimeWork = OneTimeWorkRequestBuilder<AutoBackupWorker>().build()
            workManager.enqueueUniqueWork(
                WORK_NAME_AUTO_BACKUP_NOW,
                ExistingWorkPolicy.REPLACE,
                oneTimeWork
            )
        } else {
            workManager.cancelAllWorkByTag(WORK_TAG_AUTO_BACKUP)
            workManager.cancelUniqueWork(WORK_NAME_AUTO_BACKUP_NOW)
        }
    }

    fun createDigestNotification(context: Context, text: String) {
        createNotificationChannel(context, CHANNEL_ID_RELEASES, context.getString(R.string.notif_channel_releases))

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context, DIGEST_NOTIFICATION_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_RELEASES)
            .setSmallIcon(R.drawable.ic_tv)
            .setContentTitle(context.getString(R.string.notif_digest_title))
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(DIGEST_NOTIFICATION_ID, notification)
    }

    fun createEpisodeNotification(context: Context, showTitle: String, episodeTitle: String, seasonNumber: Int, episodeNumber: Int, posterPath: String?) {
        createNotificationChannel(context, CHANNEL_ID_EPISODES, context.getString(R.string.notif_channel_episodes))

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("target_fragment", "tv_details")
            putExtra("show_title", showTitle)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, showTitle.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_EPISODES)
            .setSmallIcon(R.drawable.ic_tv)
            .setContentTitle(showTitle)
            .setContentText(context.getString(R.string.notif_new_episode_text, seasonNumber, episodeNumber, episodeTitle))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(showTitle.hashCode(), notification)
    }

    fun createReleaseNotification(context: Context, title: String, releaseDate: String, mediaType: String) {
        createNotificationChannel(context, CHANNEL_ID_RELEASES, context.getString(R.string.notif_channel_releases))

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context, title.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val typeText = if (mediaType == "movie") context.getString(R.string.notif_type_movie)
                       else context.getString(R.string.notif_type_tv)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_RELEASES)
            .setSmallIcon(R.drawable.ic_movie)
            .setContentTitle(context.getString(R.string.notif_type_prefix, typeText, title))
            .setContentText(context.getString(R.string.notif_release_text, releaseDate))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(title.hashCode(), notification)
    }

    private fun createNotificationChannel(context: Context, channelId: String, channelName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Sporadic notifications about new episodes"
            }
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }
}
