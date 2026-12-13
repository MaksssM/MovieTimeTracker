package com.example.movietime.data.backup

import kotlinx.coroutines.CancellationException

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.movietime.BuildConfig
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.PlannedItem
import com.example.movietime.data.db.WatchingItem
import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.repository.AppRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

const val CURRENT_BACKUP_VERSION = 3
const val MAX_AUTO_BACKUPS = 3
const val MAX_DOWNLOADS_AUTO_BACKUPS = 5

@Serializable
data class BackupData(
    val version: Int = CURRENT_BACKUP_VERSION,
    val createdAt: String = "",
    val deviceName: String = "",
    val appVersion: String = "",
    val watchedCount: Int = 0,
    val plannedCount: Int = 0,
    val watchingCount: Int = 0,
    val watched: List<WatchedItemData> = emptyList(),
    val planned: List<PlannedItemData> = emptyList(),
    val watching: List<WatchingItemData> = emptyList(),
    // v3: per-episode progress of TV shows (absent in older backups -> empty)
    val progressCount: Int = 0,
    val progress: List<EpisodeProgressData> = emptyList()
)

/** Lightweight class to parse only the header fields from a backup file. */
@Serializable
data class BackupMetadata(
    val version: Int = 1,
    val createdAt: String = "",
    val deviceName: String = "",
    val appVersion: String = "",
    val watchedCount: Int = 0,
    val plannedCount: Int = 0,
    val watchingCount: Int = 0
)

@Serializable
data class WatchedItemData(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val releaseDate: String?,
    val runtime: Int?,
    val mediaType: String,
    val overview: String?,
    val voteAverage: Double?,
    val userRating: Float?,
    val episodeRuntime: Int?,
    val totalEpisodes: Int?,
    val isOngoing: Boolean = false,
    val status: String?,
    val genreIds: String?,
    val watchCount: Int = 1,
    val lastUpdated: Long? = null
)

@Serializable
data class PlannedItemData(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val releaseDate: String?,
    val runtime: Int?,
    val mediaType: String,
    val dateAdded: Long = System.currentTimeMillis()
)

@Serializable
data class WatchingItemData(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val releaseDate: String?,
    val runtime: Int?,
    val mediaType: String,
    val dateAdded: Long = System.currentTimeMillis(),
    val currentEpisode: Int? = null,
    val currentSeason: Int? = null
)

@Serializable
data class EpisodeProgressData(
    val tvShowId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String? = null,
    val episodeRuntime: Int? = null,
    val watched: Boolean = false,
    val watchedAt: Long? = null
)

/** Pure merge filters: backup entries whose identity is not already in the library. */
object BackupMerge {

    fun newWatched(backup: List<WatchedItemData>, existing: Set<Pair<Int, String>>): List<WatchedItemData> =
        backup.filter { (it.id to it.mediaType) !in existing }

    fun newPlanned(backup: List<PlannedItemData>, existing: Set<Pair<Int, String>>): List<PlannedItemData> =
        backup.filter { (it.id to it.mediaType) !in existing }

    fun newWatching(backup: List<WatchingItemData>, existing: Set<Pair<Int, String>>): List<WatchingItemData> =
        backup.filter { (it.id to it.mediaType) !in existing }

    fun newProgress(
        backup: List<EpisodeProgressData>,
        existing: Set<Triple<Int, Int, Int>>
    ): List<EpisodeProgressData> =
        backup.filter { Triple(it.tvShowId, it.seasonNumber, it.episodeNumber) !in existing }
}

class BackupManager(
    private val context: Context,
    private val repository: AppRepository
) {
    companion object {
        private const val TAG = "BackupManager"
        const val BACKUP_DIR = "backups"
        private const val JSON_EXT = "json"
        const val AUTO_BACKUP_PREFIX = "auto_"

        val jsonConfig = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    private val backupDir = File(context.filesDir, BACKUP_DIR).also { it.mkdirs() }

    // ── Core Helpers ─────────────────────────────────────────────────────────

    private suspend fun buildBackupData(): BackupData {
        val watchedItems = repository.getWatchedItemsForBackup()
        val plannedItems = repository.getPlannedItemsForBackup()
        val watchingItems = repository.getWatchingItemsForBackup()
        val progressItems = repository.getEpisodeProgressForBackup()

        val watchedData = watchedItems.map { item ->
            WatchedItemData(
                id = item.id, title = item.title, posterPath = item.posterPath,
                releaseDate = item.releaseDate, runtime = item.runtime, mediaType = item.mediaType,
                overview = item.overview, voteAverage = item.voteAverage, userRating = item.userRating,
                episodeRuntime = item.episodeRuntime, totalEpisodes = item.totalEpisodes,
                isOngoing = item.isOngoing, status = item.status, genreIds = item.genreIds,
                watchCount = item.watchCount, lastUpdated = item.lastUpdated
            )
        }
        val plannedData = plannedItems.map { item ->
            PlannedItemData(
                id = item.id, title = item.title, posterPath = item.posterPath,
                releaseDate = item.releaseDate, runtime = item.runtime,
                mediaType = item.mediaType, dateAdded = item.dateAdded
            )
        }
        val watchingData = watchingItems.map { item ->
            WatchingItemData(
                id = item.id, title = item.title, posterPath = item.posterPath,
                releaseDate = item.releaseDate, runtime = item.runtime,
                mediaType = item.mediaType, dateAdded = item.dateAdded,
                currentEpisode = item.currentEpisode, currentSeason = item.currentSeason
            )
        }
        val progressData = progressItems.map { ep ->
            EpisodeProgressData(
                tvShowId = ep.tvShowId, seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber, episodeName = ep.episodeName,
                episodeRuntime = ep.episodeRuntime, watched = ep.watched,
                watchedAt = ep.watchedAt
            )
        }

        return BackupData(
            version = CURRENT_BACKUP_VERSION,
            createdAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()),
            deviceName = Build.MODEL,
            appVersion = BuildConfig.VERSION_NAME,
            watchedCount = watchedData.size,
            plannedCount = plannedData.size,
            watchingCount = watchingData.size,
            watched = watchedData,
            planned = plannedData,
            watching = watchingData,
            progressCount = progressData.size,
            progress = progressData
        )
    }

    private suspend fun applyBackupData(backup: BackupData, merge: Boolean) {
        if (!merge) {
            repository.deleteAllWatched()
            repository.deleteAllPlanned()
            repository.deleteAllWatching()
            repository.deleteAllEpisodeProgress()
            backup.watched.forEach { repository.addWatchedItem(watchedItemFromData(it), recordActivity = false) }
            backup.planned.forEach { repository.insertPlannedDirect(plannedItemFromData(it)) }
            backup.watching.forEach { repository.insertWatchingDirect(watchingItemFromData(it)) }
            backup.progress.forEach { repository.insertEpisodeProgressDirect(progressFromData(it)) }
        } else {
            val existingWatched = repository.getWatchedItemIds()
            val existingPlanned = repository.getPlannedItemIds()
            val existingWatching = repository.getWatchingItemIds()
            val existingProgress = repository.getEpisodeProgressKeys()
            BackupMerge.newWatched(backup.watched, existingWatched)
                .forEach { repository.addWatchedItem(watchedItemFromData(it), recordActivity = false) }
            BackupMerge.newPlanned(backup.planned, existingPlanned)
                .forEach { repository.insertPlannedDirect(plannedItemFromData(it)) }
            BackupMerge.newWatching(backup.watching, existingWatching)
                .forEach { repository.insertWatchingDirect(watchingItemFromData(it)) }
            BackupMerge.newProgress(backup.progress, existingProgress)
                .forEach { repository.insertEpisodeProgressDirect(progressFromData(it)) }
        }
    }

    // ── Item Converters ──────────────────────────────────────────────────────

    private fun watchedItemFromData(data: WatchedItemData) = WatchedItem(
        id = data.id, title = data.title, posterPath = data.posterPath,
        releaseDate = data.releaseDate, runtime = data.runtime, mediaType = data.mediaType,
        overview = data.overview, voteAverage = data.voteAverage, userRating = data.userRating,
        episodeRuntime = data.episodeRuntime, totalEpisodes = data.totalEpisodes,
        isOngoing = data.isOngoing, status = data.status, genreIds = data.genreIds,
        watchCount = data.watchCount, lastUpdated = data.lastUpdated
    )

    private fun plannedItemFromData(data: PlannedItemData) = PlannedItem(
        id = data.id, title = data.title, posterPath = data.posterPath,
        releaseDate = data.releaseDate, runtime = data.runtime,
        mediaType = data.mediaType, dateAdded = data.dateAdded
    )

    private fun watchingItemFromData(data: WatchingItemData) = WatchingItem(
        id = data.id, title = data.title, posterPath = data.posterPath,
        releaseDate = data.releaseDate, runtime = data.runtime,
        mediaType = data.mediaType, dateAdded = data.dateAdded,
        currentEpisode = data.currentEpisode, currentSeason = data.currentSeason
    )

    private fun progressFromData(data: EpisodeProgressData) = TvShowProgress(
        tvShowId = data.tvShowId, seasonNumber = data.seasonNumber,
        episodeNumber = data.episodeNumber, episodeName = data.episodeName,
        episodeRuntime = data.episodeRuntime, watched = data.watched,
        watchedAt = data.watchedAt
    )

    // ── Auto-backup cleanup ──────────────────────────────────────────────────

    private fun cleanupAutoBackups() {
        backupDir.listFiles { f -> f.isFile && f.name.startsWith(AUTO_BACKUP_PREFIX) }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_AUTO_BACKUPS)
            ?.forEach { it.delete() }
    }

    // ── Public API ───────────────────────────────────────────────────────────

    suspend fun createBackup(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ts = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())
            val file = File(backupDir, "backup_$ts.json")
            val backup = buildBackupData()
            file.writeText(jsonConfig.encodeToString(BackupData.serializer(), backup))
            Log.d(TAG, "Backup created: ${file.name}")
            file.absolutePath
        }
    }

    suspend fun createBackupToUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val backup = buildBackupData()
            val jsonString = jsonConfig.encodeToString(BackupData.serializer(), backup)
            context.contentResolver.openOutputStream(uri)?.use { it.write(jsonString.toByteArray()) }
                ?: error("Failed to open output stream")
            Log.d(TAG, "Backup exported to URI: $uri")
            uri.toString()
        }
    }

    /** Creates an automatic safety backup. Keeps only [MAX_AUTO_BACKUPS] auto-backups. */
    suspend fun createAutoBackup(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ts = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())
            val file = File(backupDir, "${AUTO_BACKUP_PREFIX}${ts}.json")
            val backup = buildBackupData()
            file.writeText(jsonConfig.encodeToString(BackupData.serializer(), backup))
            cleanupAutoBackups()
            Log.d(TAG, "Auto-backup created: ${file.name}")
            file.absolutePath
        }
    }

    /**
     * Same auto-backup, but copied to Downloads/MovieTime via MediaStore so it
     * survives an uninstall. Keeps only [MAX_DOWNLOADS_AUTO_BACKUPS] newest
     * files there. No-op success on API < 29 (internal auto-backup still runs).
     */
    suspend fun createAutoBackupToDownloads(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return@runCatching "skipped-pre-q"
            }
            val ts = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())
            val name = "${AUTO_BACKUP_PREFIX}${ts}.json"
            val jsonString = jsonConfig.encodeToString(
                BackupData.serializer(), buildBackupData()
            )

            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/MovieTime"
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: error("Failed to create Downloads entry")

            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(jsonString.toByteArray())
                } ?: error("Failed to open output stream")
                val done = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, done, null, null)
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }

            pruneDownloadsAutoBackups()
            Log.d(TAG, "Auto-backup exported to Downloads: $name")
            uri.toString()
        }
    }

    private fun pruneDownloadsAutoBackups() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val uris = mutableListOf<Uri>()
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.RELATIVE_PATH
        )
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND " +
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf(
                "${AUTO_BACKUP_PREFIX}%",
                "%${Environment.DIRECTORY_DOWNLOADS}/MovieTime%"
            ),
            "${MediaStore.Downloads.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            while (cursor.moveToNext()) {
                uris += Uri.withAppendedPath(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    cursor.getLong(idColumn).toString()
                )
            }
        }
        uris.drop(MAX_DOWNLOADS_AUTO_BACKUPS).forEach { uri ->
            context.contentResolver.delete(uri, null, null)
        }
    }

    suspend fun restoreBackup(filePath: String, merge: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            require(file.exists()) { "Backup file not found" }
            val backup = jsonConfig.decodeFromString(BackupData.serializer(), file.readText())
            applyBackupData(backup, merge)
            Log.d(TAG, "Backup restored (merge=$merge): ${file.name}")
            "OK"
        }
    }

    suspend fun restoreBackupFromUri(context: Context, uri: Uri, merge: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val jsonString = context.contentResolver.openInputStream(uri)
                ?.use { it.bufferedReader().readText() }
                ?: error("Failed to read backup file")
            val backup = jsonConfig.decodeFromString(BackupData.serializer(), jsonString)
            applyBackupData(backup, merge)
            Log.d(TAG, "Backup restored from URI (merge=$merge)")
            "OK"
        }
    }

    suspend fun getBackupListAsync(): List<BackupFile> = withContext(Dispatchers.IO) {
        backupDir.listFiles { f -> f.isFile && f.extension == JSON_EXT }
            ?.mapNotNull { file ->
                try {
                    val meta = jsonConfig.decodeFromString(BackupMetadata.serializer(), file.readText())
                    BackupFile(
                        name = file.name,
                        path = file.absolutePath,
                        sizeKb = file.length() / 1024,
                        dateModified = file.lastModified(),
                        watchedCount = meta.watchedCount,
                        plannedCount = meta.plannedCount,
                        watchingCount = meta.watchingCount,
                        deviceName = meta.deviceName,
                        appVersion = meta.appVersion,
                        version = meta.version,
                        isAutoBackup = file.name.startsWith(AUTO_BACKUP_PREFIX)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Legacy backup without metadata
                    BackupFile(
                        name = file.name,
                        path = file.absolutePath,
                        sizeKb = file.length() / 1024,
                        dateModified = file.lastModified(),
                        isAutoBackup = file.name.startsWith(AUTO_BACKUP_PREFIX)
                    )
                }
            }
            ?.sortedByDescending { it.dateModified }
            ?: emptyList()
    }

    // Legacy: kept for gradual migration
    fun getBackupList(): List<BackupFile> = emptyList()

    suspend fun deleteBackup(filePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            require(file.delete()) { "Failed to delete file" }
            "Backup deleted"
        }
    }

    fun getBackupsDirPath(): String = backupDir.absolutePath
}

data class BackupFile(
    val name: String,
    val path: String,
    val sizeKb: Long,
    val dateModified: Long,
    val watchedCount: Int = -1,
    val plannedCount: Int = -1,
    val watchingCount: Int = -1,
    val deviceName: String = "",
    val appVersion: String = "",
    val version: Int = 1,
    val isAutoBackup: Boolean = false
)
