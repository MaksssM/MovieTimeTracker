package com.example.movietime.data.repository

import kotlinx.coroutines.CancellationException

import android.content.Context
import android.util.Log
import com.example.movietime.R
import com.example.movietime.data.api.TmdbApi
import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.db.TvShowProgressDao
import com.example.movietime.data.db.WatchedItemDao
import com.example.movietime.data.db.WatchingDao
import com.example.movietime.data.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton
import com.example.movietime.util.LanguageManager
import com.example.movietime.BuildConfig

/** Pure classification of a TMDB ISO air date relative to an explicit "today". */
object NextEpisodeAir {

    enum class Kind { TODAY, TOMORROW, FUTURE, PAST, INVALID }

    fun parse(airDateIso: String): LocalDate? = try {
        LocalDate.parse(airDateIso)
    } catch (e: Exception) {
        null
    }

    fun classify(airDateIso: String, today: LocalDate): Kind {
        val airDate = parse(airDateIso) ?: return Kind.INVALID
        return when (val days = ChronoUnit.DAYS.between(today, airDate)) {
            0L -> Kind.TODAY
            1L -> Kind.TOMORROW
            else -> if (days > 0) Kind.FUTURE else Kind.PAST
        }
    }
}

/** Picks the "next episode" label target from per-episode progress. */
object NextEpisodePicker {

    /**
     * Earliest unwatched episode. Season 0 (Specials) sorts first by number,
     * which would wrongly label the next episode as e.g. S0E1 for a show the
     * user is watching in season 4 — so regular seasons win while any remain.
     */
    fun nextUnwatched(progress: List<TvShowProgress>): TvShowProgress? {
        val unwatchedRegular = progress.filter { !it.watched && it.seasonNumber > 0 }
        val pool = unwatchedRegular.ifEmpty { progress.filter { !it.watched } }
        return pool.minByOrNull { it.seasonNumber * 1000 + it.episodeNumber }
    }
}

/**
 * Repository for the "Today" digest screen.
 * Aggregates data from multiple sources for the daily digest.
 */
@Singleton
class TodayRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tmdbApi: TmdbApi,
    private val watchedItemDao: WatchedItemDao,
    private val watchingDao: WatchingDao,
    private val tvShowProgressDao: TvShowProgressDao,
    private val languageManager: LanguageManager
) {
    private val apiKey = BuildConfig.TMDB_API_KEY
    
    companion object {
        private const val TAG = "TodayRepository"
    }

    /**
     * Get the complete Today digest
     */
    suspend fun getTodayDigest(): TodayDigest = withContext(Dispatchers.IO) {
        val today = Calendar.getInstance()
        val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
        val dateString = dateFormat.format(today.time)
        
        // Get greeting based on time of day
        val greeting = getGreeting(today.get(Calendar.HOUR_OF_DAY))
        
        // Load data in parallel
        val newEpisodesDeferred = async { getNewEpisodes() }
        val todayReleasesDeferred = async { getTodayReleases() }
        val upcomingDeferred = async { getUpcomingThisWeek() }
        val continueWatchingDeferred = async { getContinueWatching() }
        val tipsDeferred = async { getPersonalTips() }
        
        TodayDigest(
            greeting = greeting,
            date = dateString,
            newEpisodes = newEpisodesDeferred.await(),
            todayReleases = todayReleasesDeferred.await(),
            upcomingThisWeek = upcomingDeferred.await(),
            trendingNews = getTrendingNews(),
            personalTips = tipsDeferred.await(),
            continueWatching = continueWatchingDeferred.await()
        )
    }
    
    private fun getGreeting(hour: Int): String {
        return when (hour) {
            in 5..11 -> context.getString(R.string.good_morning)
            in 12..17 -> context.getString(R.string.good_afternoon)
            in 18..22 -> context.getString(R.string.good_evening)
            else -> context.getString(R.string.good_night)
        }
    }
    
    /**
     * Get new episodes for TV shows the user is watching
     */
    private suspend fun getNewEpisodes(): List<NewEpisodeItem> {
        val episodes = mutableListOf<NewEpisodeItem>()
        
        try {
            // Get all TV shows user is watching
            val watchingTvShows = watchingDao.getAllSync()
                .filter { it.mediaType == "tv" }
            
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.DAY_OF_YEAR, -7) // Last 7 days
            val weekAgo = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
            
            // Check each show for new episodes
            for (show in watchingTvShows.take(20)) { // Limit API calls
                try {
                    val details = tmdbApi.getTvShowDetails(
                        tvId = show.id,
                        apiKey = apiKey,
                        language = getLanguage()
                    )
                    
                    // Get the latest 2 seasons to catch more recent episodes
                    val numberOfSeasons = details.numberOfSeasons ?: 0
                    if (numberOfSeasons > 0) {
                        val seasonsToCheck = listOf(numberOfSeasons, (numberOfSeasons - 1).coerceAtLeast(1))
                            .distinct()
                            .take(2)
                        
                        for (seasonNum in seasonsToCheck) {
                            try {
                                val seasonDetails = tmdbApi.getSeasonDetails(
                                    tvId = show.id,
                                    seasonNumber = seasonNum,
                                    apiKey = apiKey,
                                    language = getLanguage()
                                )
                                
                                // Find episodes that aired recently
                                seasonDetails.episodes?.forEach { episode ->
                                    val airDate = episode.airDate
                                    if (airDate != null && airDate >= weekAgo && airDate <= today) {
                                        // Check if user already watched this episode
                                        val episodeNum = episode.episodeNumber ?: 0
                                        val isWatched = tvShowProgressDao.isEpisodeWatched(
                                            show.id,
                                            seasonNum,
                                            episodeNum
                                        ) ?: false

                                        episodes.add(
                                            NewEpisodeItem(
                                                tvShowId = show.id,
                                                tvShowName = show.title,
                                                posterPath = show.posterPath,
                                                backdropPath = details.backdropPath,
                                                seasonNumber = seasonNum,
                                                episodeNumber = episodeNum,
                                                episodeName = episode.name,
                                                airDate = airDate,
                                                overview = episode.overview,
                                                runtime = episode.runtime,
                                                voteAverage = episode.voteAverage ?: 0f,
                                                isWatched = isWatched
                                            )
                                        )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Error fetching season $seasonNum for ${show.title}: ${e.message}")
                        }
                    }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching episodes for ${show.title}: ${e.message}")
                }
            }
            
            // Sort by air date (newest first) and limit
            episodes.sortByDescending { it.airDate }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error getting new episodes: ${e.message}")
        }
        
        return episodes.take(10)
    }
    
    /**
     * Get movies and TV shows releasing today
     */
    private suspend fun getTodayReleases(): List<TodayReleaseItem> {
        val releases = mutableListOf<TodayReleaseItem>()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        
        try {
            // Get upcoming movies
            val upcomingMovies = tmdbApi.getUpcomingMovies(
                apiKey = apiKey,
                language = getLanguage(),
                region = "UA"
            )
            
            upcomingMovies.results
                .filter { it.releaseDate == today }
                .forEach { movie ->
                    releases.add(
                        TodayReleaseItem(
                            id = movie.id,
                            title = movie.title ?: "",
                            posterPath = movie.posterPath,
                            backdropPath = movie.backdropPath,
                            releaseDate = movie.releaseDate,
                            mediaType = "movie",
                            voteAverage = movie.voteAverage ?: 0f,
                            overview = movie.overview,
                            genres = emptyList(),
                            isInWatchlist = false
                        )
                    )
                }
            
            // Get TV shows airing today
            val airingToday = tmdbApi.getOnTheAirTvShows(
                apiKey = apiKey,
                language = getLanguage()
            )
            
            airingToday.results
                .filter { it.firstAirDate == today }
                .forEach { show ->
                    releases.add(
                        TodayReleaseItem(
                            id = show.id,
                            title = show.name ?: "",
                            posterPath = show.posterPath,
                            backdropPath = show.backdropPath,
                            releaseDate = show.firstAirDate,
                            mediaType = "tv",
                            voteAverage = show.voteAverage,
                            overview = show.overview,
                            genres = emptyList(),
                            isInWatchlist = false
                        )
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error getting today releases: ${e.message}")
        }
        
        return releases.sortedByDescending { it.voteAverage }.take(10)
    }
    
    /**
     * Get upcoming releases for this week
     */
    private suspend fun getUpcomingThisWeek(): List<TodayReleaseItem> {
        val releases = mutableListOf<TodayReleaseItem>()
        
        val calendar = Calendar.getInstance()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        calendar.add(Calendar.DAY_OF_YEAR, 7)
        val nextWeek = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        
        try {
            // Get upcoming movies for this week
            val upcomingMovies = tmdbApi.getUpcomingMovies(
                apiKey = apiKey,
                language = getLanguage(),
                region = "UA"
            )
            
            upcomingMovies.results
                .filter { 
                    val date = it.releaseDate
                    date != null && date > today && date <= nextWeek 
                }
                .forEach { movie ->
                    releases.add(
                        TodayReleaseItem(
                            id = movie.id,
                            title = movie.title ?: "",
                            posterPath = movie.posterPath,
                            backdropPath = movie.backdropPath,
                            releaseDate = movie.releaseDate,
                            mediaType = "movie",
                            voteAverage = movie.voteAverage,
                            overview = movie.overview,
                            genres = emptyList(),
                            isInWatchlist = false
                        )
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error getting upcoming releases: ${e.message}")
        }
        
        return releases.sortedBy { it.releaseDate }.take(15)
    }
    
    /**
     * Get shows/movies user should continue watching
     */
    /**
     * Continue-watching preview for the home carousel.
     * Public read-only view of the same computation the Today screen uses.
     */
    suspend fun getContinueWatchingPreview(): List<ContinueWatchingItem> =
        getContinueWatching()

    private suspend fun getContinueWatching(): List<ContinueWatchingItem> {
        val items = mutableListOf<ContinueWatchingItem>()
        
        try {
            // Get TV shows with progress
            val watchingShows = watchingDao.getAllSync()
                .filter { it.mediaType == "tv" }
            
            for (show in watchingShows.take(10)) {
                val progress = tvShowProgressDao.getProgressForShowSync(show.id)
                if (progress.isNotEmpty()) {
                    val totalEpisodes = progress.size
                    val watchedEpisodes = progress.count { it.watched }
                    
                    if (watchedEpisodes < totalEpisodes) {
                        // Find the next unwatched episode (regular seasons before Specials)
                        val nextUnwatched = NextEpisodePicker.nextUnwatched(progress)
                        
                        val lastWatched = progress
                            .filter { it.watched }
                            .maxByOrNull { it.seasonNumber * 1000 + it.episodeNumber }

                        // Best-effort: when does the next (unaired) episode drop?
                        val details = try {
                            tmdbApi.getTvShowDetails(show.id, apiKey, languageManager.getApiLanguage())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                        val nextAirLabel = details?.nextEpisodeToAir?.airDate
                            ?.let { nextEpisodeAirLabel(it) }
                        val rating = details?.voteAverage?.takeIf { it > 0f }

                        items.add(
                            ContinueWatchingItem(
                                id = show.id,
                                title = show.title,
                                posterPath = show.posterPath,
                                backdropPath = null, // WatchingItem doesn't have backdropPath
                                mediaType = "tv",
                                progress = watchedEpisodes.toFloat() / totalEpisodes,
                                lastWatchedEpisode = lastWatched?.let { "S${it.seasonNumber}E${it.episodeNumber}" },
                                nextEpisode = nextUnwatched?.let { "S${it.seasonNumber}E${it.episodeNumber}" },
                                totalEpisodes = totalEpisodes,
                                watchedEpisodes = watchedEpisodes,
                                nextAirDateLabel = nextAirLabel,
                                rating = rating
                            )
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error getting continue watching: ${e.message}")
        }
        
        return items.sortedByDescending { it.progress }.take(5)
    }

    /** Localized label for a TMDB air date ("2026-12-20"); null = no upcoming episode. */
    private fun nextEpisodeAirLabel(airDateIso: String): String? {
        val airDate = NextEpisodeAir.parse(airDateIso) ?: return null
        return when (NextEpisodeAir.classify(airDateIso, LocalDate.now())) {
            NextEpisodeAir.Kind.TODAY -> context.getString(R.string.next_episode_today)
            NextEpisodeAir.Kind.TOMORROW -> context.getString(R.string.next_episode_tomorrow)
            NextEpisodeAir.Kind.FUTURE -> SimpleDateFormat("d MMM", Locale.getDefault()).format(
                Date.from(airDate.atStartOfDay(ZoneId.systemDefault()).toInstant())
            )
            NextEpisodeAir.Kind.PAST, NextEpisodeAir.Kind.INVALID -> null
        }
    }
    
    /**
     * Generate personal tips based on user activity
     */
    private suspend fun getPersonalTips(): List<PersonalTip> {
        val tips = mutableListOf<PersonalTip>()
        
        try {
            // Tip: Continue watching if there's progress
            val continueWatching = getContinueWatching()
            if (continueWatching.isNotEmpty()) {
                val show = continueWatching.first()
                tips.add(
                    PersonalTip(
                        id = "continue_${show.id}",
                        type = TipType.CONTINUE_WATCHING,
                        title = context.getString(R.string.tip_continue_watching),
                        description = context.getString(R.string.tip_continue_watching_desc, show.title, show.nextEpisode ?: ""),
                        actionText = context.getString(R.string.continue_watching),
                        relatedItemId = show.id,
                        relatedItemType = "tv"
                    )
                )
            }
            
            // Tip: Check watched count for milestone
            val watchedCount = watchedItemDao.getCount()
            if (watchedCount > 0 && watchedCount % 10 == 0) {
                tips.add(
                    PersonalTip(
                        id = "milestone_$watchedCount",
                        type = TipType.MILESTONE_REACHED,
                        title = context.getString(R.string.tip_milestone_title),
                        description = context.getString(R.string.tip_milestone_desc, watchedCount),
                        actionText = context.getString(R.string.view_statistics)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error generating tips: ${e.message}")
        }
        
        return tips.take(3)
    }
    
    /**
     * Get trending news (placeholder - would need external news API)
     */
    private fun getTrendingNews(): List<NewsItem> {
        // This would typically come from a movie news API
        // For now, return empty - could be implemented with RSS feeds or news APIs
        return emptyList()
    }
    
    private fun getLanguage(): String {
        return languageManager.getApiLanguage()
    }
}
