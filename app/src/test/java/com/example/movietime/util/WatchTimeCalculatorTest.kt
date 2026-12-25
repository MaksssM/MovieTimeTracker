package com.example.movietime.util

import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchingItem
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchTimeCalculatorTest {

    private fun movie(runtime: Int?, watchCount: Int = 1) =
        WatchedItem(1, "M", null, null, runtime, "movie", watchCount = watchCount)

    private fun tv(runtime: Int?, episodeRuntime: Int?, totalEpisodes: Int?, watchCount: Int = 1) =
        WatchedItem(
            2, "S", null, null, runtime, "tv",
            episodeRuntime = episodeRuntime, totalEpisodes = totalEpisodes, watchCount = watchCount
        )

    @Test
    fun movie_usesRuntimeTimesWatchCount() {
        assertEquals(300L, WatchTimeCalculator.itemMinutes(movie(100, watchCount = 3)))
    }

    @Test
    fun tv_prefersStoredRuntimeSum() {
        // runtime already equals the sum of episode runtimes for a completed series
        assertEquals(420L, WatchTimeCalculator.itemMinutes(tv(runtime = 420, episodeRuntime = 42, totalEpisodes = 10)))
    }

    @Test
    fun tv_fallsBackToEpisodeRuntimeTimesEpisodes() {
        assertEquals(420L, WatchTimeCalculator.itemMinutes(tv(runtime = null, episodeRuntime = 42, totalEpisodes = 10)))
        assertEquals(840L, WatchTimeCalculator.itemMinutes(tv(runtime = null, episodeRuntime = 42, totalEpisodes = 10, watchCount = 2)))
    }

    @Test
    fun tv_legacyRowWithoutEpisodeRuntime_defaults45() {
        assertEquals(450L, WatchTimeCalculator.itemMinutes(tv(runtime = null, episodeRuntime = null, totalEpisodes = 10)))
    }

    @Test
    fun missingData_countsZero() {
        assertEquals(0L, WatchTimeCalculator.itemMinutes(movie(null)))
        assertEquals(0L, WatchTimeCalculator.itemMinutes(tv(runtime = null, episodeRuntime = null, totalEpisodes = null)))
        assertEquals(0L, WatchTimeCalculator.itemMinutes(movie(0)))
    }

    @Test
    fun total_sumsAllItems() {
        val items = listOf(movie(100, watchCount = 2), tv(420, 42, 10))
        assertEquals(620L, WatchTimeCalculator.totalMinutes(items))
        assertEquals(0L, WatchTimeCalculator.totalMinutes(emptyList()))
    }

    private fun watching(id: Int, mediaType: String = "tv", runtime: Int? = 900) =
        WatchingItem(id, "S$id", null, null, runtime, mediaType)

    private fun progress(showId: Int, season: Int, episode: Int, runtime: Int?, watched: Boolean = true) =
        TvShowProgress(showId, season, episode, episodeRuntime = runtime, watched = watched)

    @Test
    fun inProgress_summedWatchedEpisodeMinutesOnly() {
        val watched = listOf(movie(100))
        val watching = listOf(watching(10, runtime = 900))
        val progress = listOf(
            progress(10, 1, 1, 42),
            progress(10, 1, 2, 38),
            progress(10, 1, 3, 60, watched = false),
            progress(10, 1, 4, null)
        )
        // Manual watching runtime (900) must not leak into the total; only watched episode runtimes count.
        assertEquals(80L, WatchTimeCalculator.inProgressMinutes(watched, watching, progress))
        assertEquals(180L, WatchTimeCalculator.totalMinutes(watched, watching, progress))
    }

    @Test
    fun inProgress_showAlsoInWatched_isNotDoubleCounted() {
        val watched = listOf(tv(runtime = 420, episodeRuntime = 42, totalEpisodes = 10))
        val watching = listOf(watching(2))
        val progress = listOf(
            progress(2, 1, 1, 42),
            progress(2, 1, 2, 42)
        )
        assertEquals(0L, WatchTimeCalculator.inProgressMinutes(watched, watching, progress))
        assertEquals(420L, WatchTimeCalculator.totalMinutes(watched, watching, progress))
    }

    @Test
    fun inProgress_onlyTvRowsPresentInWatchingCount() {
        val progress = listOf(progress(10, 1, 1, 45), progress(20, 1, 1, 50))
        // 10 is being watched as TV; 20 is not in watching; movie watching rows are ignored.
        val watching = listOf(watching(10), watching(30, mediaType = "movie"))
        assertEquals(45L, WatchTimeCalculator.inProgressMinutes(emptyList(), watching, progress))
        assertEquals(0L, WatchTimeCalculator.inProgressMinutes(emptyList(), emptyList(), progress))
    }
}
