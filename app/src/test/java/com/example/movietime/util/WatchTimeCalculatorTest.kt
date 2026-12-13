package com.example.movietime.util

import com.example.movietime.data.db.WatchedItem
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
}
