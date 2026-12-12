package com.example.movietime.data.repository

import kotlinx.coroutines.CancellationException

import android.util.Log
import android.util.LruCache
import androidx.lifecycle.LiveData
import androidx.lifecycle.asFlow
import com.example.movietime.BuildConfig
import com.example.movietime.data.api.TmdbApi
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchedItemDao
import com.example.movietime.data.db.PlannedItem
import com.example.movietime.data.db.PlannedDao
import com.example.movietime.data.db.WatchingItem
import com.example.movietime.data.db.WatchingDao
import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.db.TvShowProgressDao
import com.example.movietime.data.db.SearchHistoryItem
import com.example.movietime.data.db.SearchHistoryDao
import com.example.movietime.data.db.ActivityEvent
import com.example.movietime.data.db.ActivityEventDao
import com.example.movietime.data.model.MovieResult
import com.example.movietime.data.model.MoviesResponse
import com.example.movietime.data.model.TvShowResult
import com.example.movietime.data.model.TvShowsResponse
import com.example.movietime.data.model.TvSeasonDetails
import com.example.movietime.data.model.TvEpisodeDetails
import com.example.movietime.data.model.CompanyResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

import com.example.movietime.util.LanguageManager

@Singleton
class AppRepository @Inject constructor(
    private val api: TmdbApi,
    private val dao: WatchedItemDao,
    private val plannedDao: PlannedDao,
    private val watchingDao: WatchingDao,
    private val tvShowProgressDao: TvShowProgressDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val activityEventDao: ActivityEventDao,
    private val languageManager: LanguageManager,
    private val apiKey: String
) {

    // LRU-кэш для деталей фильмов и сериалов
    private val movieDetailsCache = LruCache<Int, MovieResult>(50)
    private val tvShowDetailsCache = LruCache<Int, TvShowResult>(50)
    private val seasonDetailsCache = LruCache<String, TvSeasonDetails>(30)

    // Кэш для рекомендаций с TTL
    private data class CachedRecommendations(val data: List<Any>, val timestamp: Long)
    private val recommendationsCache = LruCache<String, CachedRecommendations>(20)
    private val CACHE_TTL_MS = 5 * 60 * 1000L // 5 минут

    /** Скоуп синглтона — переживает Activity.recreate(). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ── Проверяем при первом создании, не нужен ли refresh после смены языка ──
    init {
        if (languageManager.isLibraryRefreshNeeded()) {
            d("init: needs_library_refresh flag detected – launching refresh")
            appScope.launch {
                try {
                    refreshLibraryTitles()
                    languageManager.clearLibraryRefreshFlag()
                    d("init: library refresh completed, flag cleared")
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    e("init: library refresh failed: ${ex.message}", ex)
                }
            }
        }
    }

    /** Очищает ВСЕ in-memory кэши (details + recommendations). */
    fun clearAllCaches() {
        movieDetailsCache.evictAll()
        tvShowDetailsCache.evictAll()
        seasonDetailsCache.evictAll()
        recommendationsCache.evictAll()
        d("clearAllCaches: all LRU caches evicted")
    }

    private inline fun d(message: String) {
        if (BuildConfig.DEBUG) Log.d("AppRepo", message)
    }

    private inline fun e(message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e("AppRepo", message, throwable) else Log.e("AppRepo", message)
    }

    // --- API Methods ---

    /** Параллельный поиск фильмов и сериалов по заданному языку. */
    private suspend fun fetchSearchResults(
        query: String, language: String, page: Int
    ): Pair<List<MovieResult>, List<TvShowResult>> = coroutineScope {
        val movieDeferred = async {
            try {
                api.searchMovies(apiKey, query, language, page).results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                d("Movie search failed ($language): ${e.message}")
                emptyList()
            }
        }
        val tvDeferred = async {
            try {
                api.searchTvShows(apiKey, query, language, page).results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                d("TV search failed ($language): ${e.message}")
                emptyList()
            }
        }
        Pair(movieDeferred.await(), tvDeferred.await())
    }

    /**
     * Поиск фильмов и сериалов. Если с текущим языком результатов 0,
     * повторяет поиск на английском — TMDB может не найти по оригинальному
     * названию при не-en языке ответа.
     */
    suspend fun searchMultiLanguage(query: String, page: Int = 1): List<Any> = coroutineScope {
        if (query.isBlank()) return@coroutineScope emptyList()

        val currentLanguage = languageManager.getApiLanguage()
        d("searchMultiLanguage() query='$query' lang=$currentLanguage page=$page")

        val (movieItems, tvItems) = fetchSearchResults(query, currentLanguage, page)
        d("Primary search results: movies=${movieItems.size} tv=${tvItems.size}")

        // Фоллбэк на английский, если основной язык дал 0 результатов
        if (movieItems.isEmpty() && tvItems.isEmpty() && currentLanguage != "en-US") {
            d("Primary language returned 0 results – retrying with en-US")
            val (enMovies, enTv) = fetchSearchResults(query, "en-US", page)
            d("Fallback en-US results: movies=${enMovies.size} tv=${enTv.size}")

            if (enMovies.isNotEmpty() || enTv.isNotEmpty()) {
                // Пере-запрашиваем найденные элементы на текущем языке параллельно з кешуванням
                val translatedMoviesDeferred = enMovies.map { movie ->
                    async {
                        try {
                            getMovieDetails(movie.id)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) { movie }
                    }
                }
                val translatedTvDeferred = enTv.map { tv ->
                    async {
                        try {
                            getTvShowDetails(tv.id)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) { tv }
                    }
                }
                val translatedMovies = translatedMoviesDeferred.awaitAll()
                val translatedTv = translatedTvDeferred.awaitAll()
                val result = (translatedMovies + translatedTv) as List<Any>
                d("Translated fallback results: ${result.size}")
                return@coroutineScope result
            }
        }

        // Combine and return (no deduplication needed since single language)
        val result = (movieItems + tvItems) as List<Any>
        d("Returning results count=${result.size}")
        result
    }

    // Details endpoints with caching
    suspend fun getMovieDetails(movieId: Int): MovieResult {
        // Проверяем кэш
        movieDetailsCache.get(movieId)?.let { 
            d("Movie details cache HIT for id=$movieId")
            return it 
        }
        // Загружаем и кэшируем
        d("Movie details cache MISS for id=$movieId")
        return api.getMovieDetails(movieId, apiKey, languageManager.getApiLanguage()).also {
            movieDetailsCache.put(movieId, it)
        }
    }

    suspend fun getTvShowDetails(tvId: Int): TvShowResult {
        // Проверяем кэш
        tvShowDetailsCache.get(tvId)?.let { 
            d("TV details cache HIT for id=$tvId")
            return it 
        }
        // Загружаем и кэшируем
        d("TV details cache MISS for id=$tvId")
        return api.getTvShowDetails(tvId, apiKey, languageManager.getApiLanguage()).also {
            tvShowDetailsCache.put(tvId, it)
        }
    }

    suspend fun getPopularMovies(): MoviesResponse {
        return api.getPopularMovies(apiKey, languageManager.getApiLanguage())
    }

    suspend fun getPopularTvShows(): TvShowsResponse {
        return api.getPopularTvShows(apiKey, languageManager.getApiLanguage())
    }

    suspend fun getTopRatedMovies(page: Int = 1): MoviesResponse {
        return api.getTopRatedMovies(apiKey, languageManager.getApiLanguage(), page)
    }

    suspend fun getTopRatedTvShows(page: Int = 1): TvShowsResponse {
        return api.getTopRatedTvShows(apiKey, languageManager.getApiLanguage(), page)
    }

    fun getWatchedItems(): LiveData<List<WatchedItem>> {
        return dao.getAll()
    }

    suspend fun getWatchedItemsSync(): List<WatchedItem> {
        return dao.getAllSync()
    }

    suspend fun getWatchedItemsCount(): Int {
        return dao.getCount()
    }

    suspend fun getAllWatchedSync(): List<WatchedItem> {
        return dao.getAllSync()
    }

    /**
     * Отримує детальну інформацію про сезон з усіма епізодами та їх тривалістю
     * С кэшированием
     */
    suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): TvSeasonDetails {
        val cacheKey = "${tvId}_$seasonNumber"
        // Проверяем кэш
        seasonDetailsCache.get(cacheKey)?.let {
            d("Season details cache HIT for tv=$tvId season=$seasonNumber")
            return it
        }
        // Загружаем и кэшируем
        d("Season details cache MISS for tv=$tvId season=$seasonNumber")
        return api.getSeasonDetails(tvId, seasonNumber, apiKey, languageManager.getApiLanguage()).also {
            seasonDetailsCache.put(cacheKey, it)
        }
    }

    /**
     * Отримує детальну інформацію про епізод
     */
    suspend fun getTvEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int): TvEpisodeDetails {
        return api.getEpisodeDetails(tvId, seasonNumber, episodeNumber, apiKey, languageManager.getApiLanguage())
    }

    /**
     * Отримує детальну інформацію про всі сезони серіалу з епізодами
     */
    suspend fun getAllSeasonsDetails(tvId: Int, totalSeasons: Int): List<TvSeasonDetails> = coroutineScope {
        Log.d("AppRepo", "getAllSeasonsDetails: tvId=$tvId, totalSeasons=$totalSeasons")
        val deferreds = (1..totalSeasons).map { seasonNumber ->
            async {
                try {
                    val seasonDetails = getTvSeasonDetails(tvId, seasonNumber)
                    Log.d("AppRepo", "Loaded season $seasonNumber with ${seasonDetails.episodes?.size} episodes")
                    seasonDetails
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("AppRepo", "Failed to load season $seasonNumber: ${e.message}")
                    null
                }
            }
        }

        val seasons = deferreds.awaitAll().filterNotNull()
        Log.d("AppRepo", "getAllSeasonsDetails completed: loaded ${seasons.size} seasons in parallel")
        seasons
    }

    suspend fun addWatchedItem(
        item: WatchedItem,
        recordActivity: Boolean = true,
        activityType: String? = null
    ) {
        Log.d("AppRepository", "Inserting watched item: id=${item.id}, title=${item.title}, mediaType=${item.mediaType}, runtime=${item.runtime}")
        try {
            val existingItem = dao.getById(item.id, item.mediaType)
            dao.insert(item)
            if (recordActivity) {
                val inferredActivityType = activityType ?: when {
                    existingItem == null -> "WATCHED"
                    item.mediaType == "tv" && existingItem.lastUpdated != item.lastUpdated -> "PROGRESS"
                    else -> null
                }
                inferredActivityType?.let { type ->
                    recordActivity(item.id, item.title, item.posterPath, item.mediaType, type, item.lastUpdated)
                }
            }
            Log.d("AppRepository", "Successfully inserted watched item: ${item.id}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppRepository", "Failed to insert watched item: ${e.message}", e)
            throw e
        }
    }

    suspend fun incrementWatchCount(id: Int, mediaType: String) {
        Log.d("AppRepository", "Incrementing watch count for: id=$id, mediaType=$mediaType")
        try {
            val currentItem = dao.getWatchedItem(id, mediaType)
            if (currentItem != null) {
                val updatedItem = currentItem.copy(
                    watchCount = currentItem.watchCount + 1,
                    lastUpdated = System.currentTimeMillis() // Оновлюємо час останнього перегляду
                )
                dao.update(updatedItem)
                recordActivity(
                    id = updatedItem.id,
                    title = updatedItem.title,
                    posterPath = updatedItem.posterPath,
                    mediaType = updatedItem.mediaType,
                    actionType = "WATCHED",
                    timestamp = updatedItem.lastUpdated
                )
                Log.d("AppRepository", "Successfully incremented watch count to: ${updatedItem.watchCount}")
            } else {
                Log.e("AppRepository", "Item not found for rewatch: id=$id, mediaType=$mediaType")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppRepository", "Failed to increment watch count: ${e.message}", e)
            throw e
        }
    }

    suspend fun deleteWatchedItem(item: WatchedItem) {
        dao.deleteById(item.id, item.mediaType)
    }
    
    // Update existing watched item (for rating updates, etc.)
    suspend fun updateWatchedItem(item: WatchedItem) {
        dao.update(item)
        Log.d("AppRepository", "Updated watched item: id=${item.id}, rating=${item.userRating}")
    }

    // Updated: get watched item by id + mediaType (composite primary key)
    suspend fun getWatchedItemById(id: Int, mediaType: String): WatchedItem? {
        return dao.getById(id, mediaType)
    }

    // --- Planned Content Methods ---
    @Suppress("unused")
    fun getPlannedItems(): LiveData<List<PlannedItem>> {
        return plannedDao.getAll()
    }

    suspend fun getPlannedItemsSync(): List<WatchedItem> {
        return plannedDao.getAllSync().map { plannedItem ->
            WatchedItem(
                id = plannedItem.id,
                title = plannedItem.title,
                posterPath = plannedItem.posterPath,
                releaseDate = plannedItem.releaseDate,
                runtime = plannedItem.runtime,
                mediaType = plannedItem.mediaType
            )
        }
    }

    suspend fun addToPlanned(item: WatchedItem) {
        val existingItem = plannedDao.getById(item.id, item.mediaType)
        val plannedItem = PlannedItem(
            id = item.id,
            title = item.title,
            posterPath = item.posterPath,
            releaseDate = item.releaseDate,
            runtime = item.runtime,
            mediaType = item.mediaType,
            dateAdded = existingItem?.dateAdded ?: System.currentTimeMillis()
        )
        plannedDao.insert(plannedItem)
        if (existingItem == null) {
            recordActivity(
                plannedItem.id,
                plannedItem.title,
                plannedItem.posterPath,
                plannedItem.mediaType,
                "PLANNED",
                plannedItem.dateAdded
            )
        }
    }

    suspend fun removeFromPlanned(id: Int, mediaType: String) {
        plannedDao.deleteById(id, mediaType)
    }

    suspend fun getPlannedItemById(id: Int, mediaType: String): PlannedItem? {
        return plannedDao.getById(id, mediaType)
    }

    suspend fun isItemPlanned(id: Int, mediaType: String): Boolean {
        return getPlannedItemById(id, mediaType) != null
    }

    @Suppress("unused")
    suspend fun getPlannedMoviesCount(): Int {
        return plannedDao.getCountByMediaType("movie")
    }

    @Suppress("unused")
    suspend fun getPlannedTvShowsCount(): Int {
        return plannedDao.getCountByMediaType("tv")
    }

    @Suppress("unused")
    suspend fun getTotalPlannedCount(): Int {
        return plannedDao.getCount()
    }

    // Method to check if an item exists in any list (watched or planned)
    @Suppress("unused")
    suspend fun isItemExists(id: Int, mediaType: String): Pair<Boolean, Boolean> {
        val isWatched = getWatchedItemById(id, mediaType) != null
        val isPlanned = isItemPlanned(id, mediaType)
        return Pair(isWatched, isPlanned)
    }

    // --- Watching Content Methods ---
    @Suppress("unused")
    fun getWatchingItems(): LiveData<List<WatchingItem>> {
        return watchingDao.getAll()
    }

    suspend fun getWatchingItemsSync(): List<WatchedItem> {
        return watchingDao.getAllSync().map { watchingItem ->
            WatchedItem(
                id = watchingItem.id,
                title = watchingItem.title,
                posterPath = watchingItem.posterPath,
                releaseDate = watchingItem.releaseDate,
                runtime = watchingItem.runtime,
                mediaType = watchingItem.mediaType
            )
        }
    }

    /**
     * Returns the original watching rows, including season and episode pointers.
     * UI that tracks individual episodes must not use the WatchedItem projection,
     * because that projection intentionally has no episode-progress fields.
     */
    suspend fun getWatchingItemsRawSync(): List<WatchingItem> = watchingDao.getAllSync()

    /** Saves the lightweight episode pointer used before detailed episode data is loaded. */
    suspend fun updateWatchingEpisodePosition(
        id: Int,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int
    ) {
        val item = watchingDao.getById(id, mediaType) ?: return
        val updatedItem = item.copy(
                currentSeason = seasonNumber,
                currentEpisode = episodeNumber
            )
        watchingDao.insert(updatedItem)
        if (item.currentSeason != seasonNumber || item.currentEpisode != episodeNumber) {
            recordActivity(
                updatedItem.id,
                updatedItem.title,
                updatedItem.posterPath,
                updatedItem.mediaType,
                "PROGRESS"
            )
        }
    }

    suspend fun addToWatching(item: WatchedItem) {
        val existingItem = watchingDao.getById(item.id, item.mediaType)
        val timestamp = existingItem?.dateAdded ?: System.currentTimeMillis()
        val watchingItem = WatchingItem(
            id = item.id,
            title = item.title,
            posterPath = item.posterPath,
            releaseDate = item.releaseDate,
            runtime = item.runtime,
            mediaType = item.mediaType,
            dateAdded = timestamp
        )
        watchingDao.insert(watchingItem)
        if (existingItem == null) {
            recordActivity(
                watchingItem.id,
                watchingItem.title,
                watchingItem.posterPath,
                watchingItem.mediaType,
                "WATCHING",
                watchingItem.dateAdded
            )
        }
    }

    suspend fun removeFromWatching(id: Int, mediaType: String) {
        watchingDao.deleteById(id, mediaType)
    }

    suspend fun getWatchingItemById(id: Int, mediaType: String): WatchingItem? {
        return watchingDao.getById(id, mediaType)
    }

    @Suppress("unused")
    suspend fun isItemWatching(id: Int, mediaType: String): Boolean {
        return getWatchingItemById(id, mediaType) != null
    }

    @Suppress("unused")
    suspend fun getWatchingMoviesCount(): Int {
        return watchingDao.getCountByMediaType("movie")
    }

    @Suppress("unused")
    suspend fun getWatchingTvShowsCount(): Int {
        return watchingDao.getCountByMediaType("tv")
    }

    @Suppress("unused")
    suspend fun getTotalWatchingCount(): Int {
        return watchingDao.getCount()
    }

    /**
     * Consolidates all "seen" or "interacted with" item IDs across all local lists.
     * Used for discovery optimization (deprioritizing seen items in search/dash recommendations).
     */
    suspend fun getAllSeenItemIds(): List<com.example.movietime.data.db.MediaId> {
        val seenIds = mutableListOf<com.example.movietime.data.db.MediaId>()
        try {
            seenIds.addAll(dao.getAllIds())
            seenIds.addAll(plannedDao.getAllIds())
            seenIds.addAll(watchingDao.getAllIds())
            seenIds.addAll(searchHistoryDao.getAllIds())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppRepository", "Error collecting seen item IDs", e)
        }
        return seenIds.distinct()
    }

    fun observeRecentActivity(limit: Int = 10): Flow<List<com.example.movietime.data.model.RecentActivityItem>> =
        activityEventDao.observeRecent(limit.coerceAtLeast(0)).map { events ->
            events.mapNotNull { event ->
                when (event.actionType) {
                    "WATCHED" -> com.example.movietime.data.model.RecentActivityItem.Watched(
                        id = event.mediaId,
                        title = event.title,
                        timestamp = event.timestamp,
                        mediaType = event.mediaType,
                        posterPath = event.posterPath,
                        eventId = event.eventId
                    )
                    "PLANNED" -> com.example.movietime.data.model.RecentActivityItem.Planned(
                        id = event.mediaId,
                        title = event.title,
                        timestamp = event.timestamp,
                        mediaType = event.mediaType,
                        posterPath = event.posterPath,
                        eventId = event.eventId
                    )
                    "WATCHING" -> com.example.movietime.data.model.RecentActivityItem.Watching(
                        id = event.mediaId,
                        title = event.title,
                        timestamp = event.timestamp,
                        mediaType = event.mediaType,
                        posterPath = event.posterPath,
                        eventId = event.eventId
                    )
                    "SEARCHED" -> com.example.movietime.data.model.RecentActivityItem.Searched(
                        id = event.mediaId,
                        title = event.title,
                        timestamp = event.timestamp,
                        mediaType = event.mediaType,
                        posterPath = event.posterPath,
                        eventId = event.eventId
                    )
                    "PROGRESS" -> com.example.movietime.data.model.RecentActivityItem.Progress(
                        id = event.mediaId,
                        title = event.title,
                        timestamp = event.timestamp,
                        mediaType = event.mediaType,
                        posterPath = event.posterPath,
                        eventId = event.eventId
                    )
                    else -> null
                }
            }
        }

    suspend fun getRecentActivity(limit: Int = 10): List<com.example.movietime.data.model.RecentActivityItem> =
        observeRecentActivity(limit).first()

    // --- Search History Methods ---
    
    suspend fun addToSearchHistory(item: SearchHistoryItem) {
        searchHistoryDao.insert(item)
        recordActivity(item.id, item.title, item.posterPath, item.mediaType, "SEARCHED", item.timestamp)
    }
    
    suspend fun addMovieToSearchHistory(movie: MovieResult) {
        val historyItem = SearchHistoryItem(
            id = movie.id,
            title = movie.title ?: "Unknown",
            posterPath = movie.posterPath,
            mediaType = "movie",
            releaseDate = movie.releaseDate,
            voteAverage = movie.voteAverage.toDouble()
        )
        addToSearchHistory(historyItem)
    }
    
    suspend fun addTvShowToSearchHistory(tvShow: TvShowResult) {
        val historyItem = SearchHistoryItem(
            id = tvShow.id,
            title = tvShow.name ?: "Unknown",
            posterPath = tvShow.posterPath,
            mediaType = "tv",
            releaseDate = tvShow.firstAirDate,
            voteAverage = tvShow.voteAverage.toDouble()
        )
        addToSearchHistory(historyItem)
    }
    
    suspend fun clearSearchHistory() {
        searchHistoryDao.deleteAll()
        activityEventDao.clearSearchEvents()
    }
    
    suspend fun removeFromSearchHistory(id: Int, mediaType: String) {
        searchHistoryDao.delete(id, mediaType)
        activityEventDao.deleteSearchEvents(id, mediaType)
    }

    suspend fun recordTvProgressActivity(id: Int, title: String, posterPath: String?) {
        recordActivity(id, title, posterPath, "tv", "PROGRESS")
    }

    private suspend fun recordActivity(
        id: Int,
        title: String,
        posterPath: String?,
        mediaType: String,
        actionType: String,
        timestamp: Long? = null
    ) {
        try {
            activityEventDao.insert(
                ActivityEvent(
                    mediaId = id,
                    title = title,
                    posterPath = posterPath,
                    mediaType = mediaType,
                    actionType = actionType,
                    timestamp = timestamp ?: System.currentTimeMillis()
                )
            )
            activityEventDao.trimToLatest()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e("AppRepository", "Failed to record activity event: ${e.message}", e)
        }
    }

    // --- Recommendations & Similar Content ---

    suspend fun getMovieRecommendations(movieId: Int): List<MovieResult> {
        return try {
            val response = api.getMovieRecommendations(movieId, apiKey, languageManager.getApiLanguage())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getTvShowRecommendations(tvId: Int): List<TvShowResult> {
        return try {
            val response = api.getTvShowRecommendations(tvId, apiKey, languageManager.getApiLanguage())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getSimilarMovies(movieId: Int): List<MovieResult> {
        return try {
            val response = api.getSimilarMovies(movieId, apiKey, languageManager.getApiLanguage())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getSimilarTvShows(tvId: Int): List<TvShowResult> {
        return try {
            val response = api.getSimilarTvShows(tvId, apiKey, languageManager.getApiLanguage())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getUpcomingMovies(): List<MovieResult> {
        return try {
            val response = api.getUpcomingMovies(apiKey, languageManager.getApiLanguage(), languageManager.getRegion())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppRepo", "Failed to get upcoming movies: ${e.message}")
            emptyList()
        }
    }

    suspend fun getUpcomingTvShows(): List<TvShowResult> {
        return try {
            val response = api.getOnTheAirTvShows(apiKey, languageManager.getApiLanguage())
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppRepo", "Failed to get on-the-air TV shows: ${e.message}")
            emptyList()
        }
    }

    // ============ ADVANCED SEARCH / DISCOVER ============

    suspend fun getMovieGenres(): List<com.example.movietime.data.model.Genre> {
        return try {
            val response = api.getMovieGenres(apiKey, languageManager.getApiLanguage())
            d("getMovieGenres success: ${response.genres.size} genres")
            response.genres
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getMovieGenres failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getTvGenres(): List<com.example.movietime.data.model.Genre> {
        return try {
            val response = api.getTvGenres(apiKey, languageManager.getApiLanguage())
            d("getTvGenres success: ${response.genres.size} genres")
            response.genres
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getTvGenres failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getPersonDetails(personId: Int): com.example.movietime.data.model.PersonDetails? {
        return try {
            api.getPersonDetails(personId, apiKey, languageManager.getApiLanguage())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPersonDetails failed: ${e.message}", e)
            null
        }
    }

    suspend fun getPersonCombinedCredits(personId: Int): com.example.movietime.data.model.PersonCombinedCredits? {
        return try {
            api.getPersonCombinedCredits(personId, apiKey, languageManager.getApiLanguage())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPersonCombinedCredits failed: ${e.message}", e)
            null
        }
    }

    suspend fun getAllGenres(): List<com.example.movietime.data.model.Genre> = coroutineScope {
        val movieGenres = async { getMovieGenres() }
        val tvGenres = async { getTvGenres() }
        
        val allGenres = (movieGenres.await() + tvGenres.await())
            .distinctBy { it.id }
            .sortedBy { it.name }
        
        d("getAllGenres: ${allGenres.size} unique genres")
        allGenres
    }

    suspend fun searchPeople(query: String, page: Int = 1): List<com.example.movietime.data.model.Person> {
        if (query.isBlank()) return emptyList()
        return try {
            val response = api.searchPeople(apiKey, query, languageManager.getApiLanguage(), page)
            d("searchPeople success: ${response.results.size} results for '$query' page=$page")
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("searchPeople failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun searchCompanies(query: String): List<CompanyResult> {
        if (query.isBlank()) return emptyList()
        return try {
            val response = api.searchCompanies(apiKey, query)
            d("searchCompanies success: ${response.results.size} results for '$query'")
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("searchCompanies failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getPopularPeople(): List<com.example.movietime.data.model.Person> {
        return try {
            val response = api.getPopularPeople(apiKey, languageManager.getApiLanguage())
            d("getPopularPeople success: ${response.results.size} people")
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPopularPeople failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getPersonDetailsWithLanguage(personId: Int): com.example.movietime.data.model.PersonDetails? {
        return try {
            val result = api.getPersonDetails(personId, apiKey, languageManager.getApiLanguage())
            d("getPersonDetails success: ${result.name}")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPersonDetails failed: ${e.message}", e)
            null
        }
    }

    suspend fun getMovieCredits(movieId: Int): com.example.movietime.data.model.CreditsResponse? {
        return try {
            val result = api.getMovieCredits(movieId, apiKey, languageManager.getApiLanguage())
            d("getMovieCredits success: ${result.cast.size} cast, ${result.crew.size} crew")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getMovieCredits failed: ${e.message}", e)
            null
        }
    }

    suspend fun getTvCredits(tvId: Int): com.example.movietime.data.model.CreditsResponse? {
        return try {
            val result = api.getTvCredits(tvId, apiKey, languageManager.getApiLanguage())
            d("getTvCredits success: ${result.cast.size} cast, ${result.crew.size} crew")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getTvCredits failed: ${e.message}", e)
            null
        }
    }

    suspend fun getCollectionDetails(collectionId: Int): com.example.movietime.data.model.CollectionDetails? {
        return try {
            val result = api.getCollectionDetails(collectionId, apiKey, languageManager.getApiLanguage())
            d("getCollectionDetails success: ${result.name} with ${result.parts.size} parts")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getCollectionDetails failed: ${e.message}", e)
            null
        }
    }

    suspend fun discoverMovies(
        genreIds: List<Int>? = null,
        personId: Int? = null,
        personRole: com.example.movietime.data.model.PersonRole = com.example.movietime.data.model.PersonRole.ANY,
        minRating: Float? = null,
        maxRating: Float? = null,
        year: Int? = null,
        companyId: Int? = null,
        sortBy: String = "popularity.desc",
        page: Int = 1
    ): List<MovieResult> {
        return try {
            val genresStr = genreIds?.joinToString(",")
            
            // Determine person filter based on role
            val withCast = when (personRole) {
                com.example.movietime.data.model.PersonRole.ACTOR -> personId?.toString()
                com.example.movietime.data.model.PersonRole.ANY -> personId?.toString()
                else -> null
            }
            val withCrew = when (personRole) {
                com.example.movietime.data.model.PersonRole.DIRECTOR,
                com.example.movietime.data.model.PersonRole.WRITER,
                com.example.movietime.data.model.PersonRole.PRODUCER -> personId?.toString()
                com.example.movietime.data.model.PersonRole.ANY -> personId?.toString()
                else -> null
            }
            
            val response = api.discoverMovies(
                apiKey = apiKey,
                language = languageManager.getApiLanguage(),
                page = page,
                sortBy = sortBy,
                withGenres = genresStr,
                withCast = withCast,
                withCrew = withCrew,
                withCompanies = companyId?.toString(),
                voteAverageGte = minRating,
                voteAverageLte = maxRating,
                year = year
            )
            
            d("discoverMovies success: ${response.results.size} results (genres=$genresStr, person=$personId, role=$personRole, company=$companyId)")
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("discoverMovies failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun discoverTvShows(
        genreIds: List<Int>? = null,
        personId: Int? = null,
        personRole: com.example.movietime.data.model.PersonRole = com.example.movietime.data.model.PersonRole.ANY,
        minRating: Float? = null,
        maxRating: Float? = null,
        companyId: Int? = null,
        sortBy: String = "popularity.desc",
        page: Int = 1,
        year: Int? = null
    ): List<TvShowResult> {
        return try {
            val genresStr = genreIds?.joinToString(",")
            
            // TMDB discover/tv uses "name" instead of "title" for sorting
            val tvSortBy = sortBy
                .replace("title.asc", "name.asc")
                .replace("title.desc", "name.desc")
                .replace("primary_release_date", "first_air_date")
            
            // Determine person filter based on role (same logic as discoverMovies)
            val withCast = when (personRole) {
                com.example.movietime.data.model.PersonRole.ACTOR -> personId?.toString()
                com.example.movietime.data.model.PersonRole.ANY -> personId?.toString()
                else -> null
            }
            val withCrew = when (personRole) {
                com.example.movietime.data.model.PersonRole.DIRECTOR,
                com.example.movietime.data.model.PersonRole.WRITER,
                com.example.movietime.data.model.PersonRole.PRODUCER -> personId?.toString()
                com.example.movietime.data.model.PersonRole.ANY -> personId?.toString()
                else -> null
            }
            
            val response = api.discoverTvShows(
                apiKey = apiKey,
                language = languageManager.getApiLanguage(),
                page = page,
                sortBy = tvSortBy,
                withGenres = genresStr,
                withCast = withCast,
                withCrew = withCrew,
                withCompanies = companyId?.toString(),
                voteAverageGte = minRating,
                voteAverageLte = maxRating,
                firstAirDateYear = year
            )
            
            d("discoverTvShows success: ${response.results.size} results (genres=$genresStr, person=$personId, role=$personRole, company=$companyId)")
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("discoverTvShows failed: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Top lists: highest-rated titles with a minimum vote count,
     * optionally filtered by a single genre. Page 1 only (20 titles).
     */
    suspend fun discoverTopMovies(genreId: Int? = null, minVotes: Int = 300): List<MovieResult> {
        return try {
            val response = api.discoverMovies(
                apiKey = apiKey,
                language = languageManager.getApiLanguage(),
                page = 1,
                sortBy = "vote_average.desc",
                withGenres = genreId?.toString(),
                voteAverageGte = 7.0f,
                voteCountGte = minVotes
            )
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("discoverTopMovies failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun discoverTopTvShows(genreId: Int? = null, minVotes: Int = 150): List<TvShowResult> {
        return try {
            val response = api.discoverTvShows(
                apiKey = apiKey,
                language = languageManager.getApiLanguage(),
                page = 1,
                sortBy = "vote_average.desc",
                withGenres = genreId?.toString(),
                voteAverageGte = 7.0f,
                voteCountGte = minVotes
            )
            response.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("discoverTopTvShows failed: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Popular discover content for the search entry screen.
     * Two discover calls run in PARALLEL and the result is cached in memory
     * (repository is a singleton, so reopening search within TTL is instant).
     */
    private var popularDiscoverCache: List<Any>? = null
    private var popularDiscoverCacheAt = 0L

    suspend fun getPopularDiscoverContent(ttlMs: Long = 15 * 60 * 1000L): List<Any> = coroutineScope {
        val now = System.currentTimeMillis()
        popularDiscoverCache?.let { cached ->
            if (now - popularDiscoverCacheAt < ttlMs) return@coroutineScope cached
        }
        // Random deep page for variety, both media types at once
        val randomPage = (1..20).random()
        val moviesDeferred = async {
            try {
                api.discoverMovies(
                    apiKey = apiKey,
                    language = languageManager.getApiLanguage(),
                    page = randomPage,
                    sortBy = "vote_count.desc"
                ).results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e("getPopularDiscoverContent movies failed: ${e.message}", e)
                emptyList()
            }
        }
        val tvDeferred = async {
            try {
                api.discoverTvShows(
                    apiKey = apiKey,
                    language = languageManager.getApiLanguage(),
                    page = randomPage,
                    sortBy = "vote_count.desc"
                ).results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e("getPopularDiscoverContent tv failed: ${e.message}", e)
                emptyList()
            }
        }
        val combined = mutableListOf<Any>().apply {
            addAll(moviesDeferred.await())
            addAll(tvDeferred.await())
        }
        popularDiscoverCache = combined
        popularDiscoverCacheAt = now
        combined
    }

    suspend fun discoverByFilters(
        mediaType: String, // "movie", "tv", or "all"
        genreIds: List<Int>? = null,
        personId: Int? = null,
        personRole: com.example.movietime.data.model.PersonRole = com.example.movietime.data.model.PersonRole.ANY,
        minRating: Float? = null,
        maxRating: Float? = null,
        companyId: Int? = null,
        year: Int? = null,
        sortBy: String = "popularity.desc",
        page: Int = 1
    ): List<Any> = coroutineScope {
        val results = mutableListOf<Any>()
        
        when (mediaType) {
            "movie" -> {
                results.addAll(discoverMovies(genreIds, personId, personRole, minRating, maxRating, year, companyId, sortBy, page))
            }
            "tv" -> {
                results.addAll(discoverTvShows(genreIds, personId, personRole, minRating, maxRating, companyId, sortBy, page = page, year = year))
            }
            else -> { // "all"
                val movies = async { discoverMovies(genreIds, personId, personRole, minRating, maxRating, year, companyId, sortBy, page) }
                val tvShows = async { discoverTvShows(genreIds, personId, personRole, minRating, maxRating, companyId, sortBy, page = page, year = year) }
                
                results.addAll(movies.await())
                results.addAll(tvShows.await())
                
                // Sort combined results by the same criteria
                when {
                    sortBy.contains("popularity") -> results.sortByDescending {
                        when (it) {
                            is MovieResult -> it.popularity
                            is TvShowResult -> it.popularity
                            else -> 0f
                        }
                    }
                    sortBy.contains("vote_average") -> results.sortByDescending {
                        when (it) {
                            is MovieResult -> it.voteAverage
                            is TvShowResult -> it.voteAverage
                            else -> 0f
                        }
                    }
                }
            }
        }
        
        d("discoverByFilters: ${results.size} total results for mediaType=$mediaType")
        results
    }

    suspend fun getPersonMovieCredits(personId: Int): com.example.movietime.data.model.PersonMovieCredits? {
        return try {
            val result = api.getPersonMovieCredits(personId, apiKey, languageManager.getApiLanguage())
            d("getPersonMovieCredits success: ${result.cast.size} cast, ${result.crew.size} crew")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPersonMovieCredits failed: ${e.message}", e)
            null
        }
    }

    suspend fun getPersonTvCredits(personId: Int): com.example.movietime.data.model.PersonTvCredits? {
        return try {
            val result = api.getPersonTvCredits(personId, apiKey, languageManager.getApiLanguage())
            d("getPersonTvCredits success: ${result.cast.size} cast, ${result.crew.size} crew")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPersonTvCredits failed: ${e.message}", e)
            null
        }
    }

    // --- Backup Methods ---
    suspend fun deleteAllWatched() {
        try {
            dao.deleteAll()
            d("All watched items deleted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("deleteAllWatched failed: ${e.message}", e)
        }
    }

    suspend fun deleteAllPlanned() {
        try {
            plannedDao.deleteAll()
            d("All planned items deleted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("deleteAllPlanned failed: ${e.message}", e)
        }
    }

    suspend fun deleteAllWatching() {
        try {
            watchingDao.deleteAll()
            d("All watching items deleted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("deleteAllWatching failed: ${e.message}", e)
        }
    }

    suspend fun getWatchedItemsForBackup(): List<WatchedItem> {
        return try {
            dao.getAllSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getWatchedItemsForBackup failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getPlannedItemsForBackup(): List<PlannedItem> {
        return try {
            plannedDao.getAllSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getPlannedItemsForBackup failed: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getWatchingItemsForBackup(): List<WatchingItem> {
        return try {
            watchingDao.getAllSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getWatchingItemsForBackup failed: ${e.message}", e)
            emptyList()
        }
    }

    /** Returns Set of (id, mediaType) pairs for merge-mode backup restore. */
    suspend fun getWatchedItemIds(): Set<Pair<Int, String>> =
        dao.getAllIds().map { it.id to it.mediaType }.toSet()

    suspend fun getPlannedItemIds(): Set<Pair<Int, String>> =
        plannedDao.getAllIds().map { it.id to it.mediaType }.toSet()

    suspend fun getWatchingItemIds(): Set<Pair<Int, String>> =
        watchingDao.getAllIds().map { it.id to it.mediaType }.toSet()

    suspend fun insertPlannedDirect(item: PlannedItem) {
        try {
            plannedDao.insert(item)
            d("Planned item inserted directly: ${item.title}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("insertPlannedDirect failed: ${e.message}", e)
        }
    }

    suspend fun insertWatchingDirect(item: WatchingItem) {
        try {
            watchingDao.insert(item)
            d("Watching item inserted directly: ${item.title}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("insertWatchingDirect failed: ${e.message}", e)
        }
    }

    suspend fun deleteAllEpisodeProgress() {
        try {
            tvShowProgressDao.deleteAll()
            d("All episode progress deleted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("deleteAllEpisodeProgress failed: ${e.message}", e)
        }
    }

    suspend fun getEpisodeProgressForBackup(): List<TvShowProgress> {
        return try {
            tvShowProgressDao.getAllSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getEpisodeProgressForBackup failed: ${e.message}", e)
            emptyList()
        }
    }

    /** Returns Set of (tvShowId, season, episode) triples for merge-mode backup restore. */
    suspend fun getEpisodeProgressKeys(): Set<Triple<Int, Int, Int>> =
        try {
            tvShowProgressDao.getAllSync()
                .map { Triple(it.tvShowId, it.seasonNumber, it.episodeNumber) }
                .toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("getEpisodeProgressKeys failed: ${e.message}", e)
            emptySet()
        }

    suspend fun insertEpisodeProgressDirect(item: TvShowProgress) {
        try {
            tvShowProgressDao.insertEpisode(item)
            d("Episode progress inserted directly: show=${item.tvShowId} S${item.seasonNumber}E${item.episodeNumber}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e("insertEpisodeProgressDirect failed: ${e.message}", e)
        }
    }

    /**
     * Watched-episode progress as a Flow, for live statistics.
     * These are minutes the user really watched but which are not in the
     * watched table yet (shows still in progress).
     */
    fun getWatchedEpisodeProgress(): kotlinx.coroutines.flow.Flow<List<TvShowProgress>> =
        tvShowProgressDao.getAllWatchedFlow()

    /**
     * Обновляет title/overview/posterPath всех элементов библиотеки (watched/planned/watching)
     * из API с учётом текущего языка. Вызывается после смены языка.
     */
    suspend fun refreshLibraryTitles() {
        val lang = languageManager.getApiLanguage()
        try {
            // Watched
            dao.getAllSync().forEach { item ->
                try {
                    if (item.mediaType == "movie") {
                        val m = api.getMovieDetails(item.id, apiKey, lang)
                        movieDetailsCache.put(item.id, m)
                        dao.update(item.copy(
                            title    = m.title     ?: item.title,
                            overview = m.overview  ?: item.overview,
                            posterPath = m.posterPath ?: item.posterPath
                        ))
                    } else {
                        val s = api.getTvShowDetails(item.id, apiKey, lang)
                        tvShowDetailsCache.put(item.id, s)
                        dao.update(item.copy(
                            title    = s.name      ?: item.title,
                            overview = s.overview  ?: item.overview,
                            posterPath = s.posterPath ?: item.posterPath
                        ))
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    d("refreshLibraryTitles: skip watched ${item.id} – ${ex.message}")
                }
            }
            // Planned
            plannedDao.getAllSync().forEach { item ->
                try {
                    if (item.mediaType == "movie") {
                        val m = api.getMovieDetails(item.id, apiKey, lang)
                        plannedDao.insert(item.copy(
                            title      = m.title     ?: item.title,
                            posterPath = m.posterPath ?: item.posterPath
                        ))
                    } else {
                        val s = api.getTvShowDetails(item.id, apiKey, lang)
                        plannedDao.insert(item.copy(
                            title      = s.name      ?: item.title,
                            posterPath = s.posterPath ?: item.posterPath
                        ))
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    d("refreshLibraryTitles: skip planned ${item.id} – ${ex.message}")
                }
            }
            // Watching
            watchingDao.getAllSync().forEach { item ->
                try {
                    if (item.mediaType == "movie") {
                        val m = api.getMovieDetails(item.id, apiKey, lang)
                        watchingDao.insert(item.copy(
                            title      = m.title     ?: item.title,
                            posterPath = m.posterPath ?: item.posterPath
                        ))
                    } else {
                        val s = api.getTvShowDetails(item.id, apiKey, lang)
                        watchingDao.insert(item.copy(
                            title      = s.name      ?: item.title,
                            posterPath = s.posterPath ?: item.posterPath
                        ))
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    d("refreshLibraryTitles: skip watching ${item.id} – ${ex.message}")
                }
            }
            d("refreshLibraryTitles: done, lang=$lang")
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            e("refreshLibraryTitles failed: ${ex.message}", ex)
        }
    }

    /**
     * Запускає фонове оновлення бібліотеки на рівні Singleton-скоупу додатка,
     * щоб процес оновлення не переривався при перезапуску Activity.
     */
    fun triggerLibraryRefresh() {
        appScope.launch {
            try {
                refreshLibraryTitles()
                languageManager.clearLibraryRefreshFlag()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                e("triggerLibraryRefresh failed: ${ex.message}", ex)
            }
        }
    }
}
