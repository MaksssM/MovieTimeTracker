package com.example.movietime.ui.collections

import com.example.movietime.data.db.PlannedItem
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchingItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCollectionsTest {

    private fun planned(id: Int, mediaType: String, runtime: Int?, dateAdded: Long, releaseDate: String? = "2020-01-01") =
        PlannedItem(id, "P$id", null, releaseDate, runtime, mediaType, dateAdded)

    private fun watching(id: Int, mediaType: String) =
        WatchingItem(id, "W$id", null, "2019-05-01", 45, mediaType)

    private fun watched(id: Int, mediaType: String, vote: Double?) =
        WatchedItem(id, "S$id", null, "2018-03-04", 120, mediaType, voteAverage = vote)

    @Test
    fun emptyLibrary_yieldsNoCollections() {
        assertTrue(SmartCollections.build(emptyList(), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun short_onlyMoviesUnder100Min_newestFirst_nullRuntimeExcluded() {
        val result = SmartCollections.build(
            planned = listOf(
                planned(1, "movie", 90, dateAdded = 100),
                planned(2, "movie", 100, dateAdded = 300), // exactly 100: not under 100
                planned(3, "movie", null, dateAdded = 400), // unknown runtime: excluded
                planned(4, "tv", 45, dateAdded = 500), // tv: excluded from short
                planned(5, "movie", 80, dateAdded = 200)
            ),
            watching = emptyList(),
            watched = emptyList()
        )
        val short = result.single { it.id == SmartCollections.ID_SHORT }
        assertEquals(listOf(5, 1), short.items.map { it.id })
        assertEquals("2020", short.items[0].year)
        assertEquals(0f, short.items[0].rating, 0f)
    }

    @Test
    fun top_onlyWatchedAtLeast85_sortedDesc() {
        val result = SmartCollections.build(
            planned = emptyList(),
            watching = emptyList(),
            watched = listOf(
                watched(1, "movie", 8.4),
                watched(2, "movie", 8.5),
                watched(3, "tv", 9.3),
                watched(4, "movie", null),
                watched(5, "movie", 9.0)
            )
        )
        val top = result.single { it.id == SmartCollections.ID_TOP }
        assertEquals(listOf(3, 5, 2), top.items.map { it.id })
        assertEquals(9.3f, top.items[0].rating, 0.001f)
        assertTrue(top.items.all { it.watched })
        assertEquals("2018", top.items[0].year)
    }

    @Test
    fun marathon_watchingTvFirstThenPlannedTvNewest_dedupesAndSkipsMovies() {
        val result = SmartCollections.build(
            planned = listOf(
                planned(7, "tv", 45, dateAdded = 100),
                planned(8, "movie", 120, dateAdded = 999),
                planned(9, "tv", 45, dateAdded = 300),
                planned(7, "tv", 45, dateAdded = 50) // duplicate of watching id 7
            ),
            watching = listOf(
                watching(7, "tv"),
                watching(10, "movie") // watching movies do not belong to marathon
            ),
            watched = emptyList()
        )
        val marathon = result.single { it.id == SmartCollections.ID_MARATHON }
        // watching tv first (7), then planned tv newest first (9, 7-dup dropped by distinct)
        assertEquals(listOf(7, 9), marathon.items.map { it.id })
        assertTrue(marathon.items.all { it.mediaType == "tv" })
    }

    @Test
    fun sameIdDifferentType_areDistinctEntries() {
        val result = SmartCollections.build(
            planned = listOf(planned(1, "movie", 90, dateAdded = 100)),
            watching = listOf(watching(1, "tv")),
            watched = listOf(watched(1, "movie", 9.0))
        )
        assertEquals(3, result.size) // short + top + marathon, id collision across types is fine
    }
}
