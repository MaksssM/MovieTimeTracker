package com.example.movietime.ui.randomizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomizerLogicTest {

    private fun candidate(id: Int, mediaType: String = "movie", year: String? = "2020") =
        RandomMovieCandidate(id, "T$id", null, 7.5, mediaType, year, null)

    @Test
    fun candidateKey_includesTypeSoSameIdDifferentTypesDiffer() {
        assertEquals("movie:5", RandomizerLogic.candidateKey(candidate(5, "movie")))
        assertEquals("tv:5", RandomizerLogic.candidateKey(candidate(5, "tv")))
    }

    @Test
    fun filterFutureYears_dropsFutureKeepsCurrentPastNullAndInvalid() {
        val pool = listOf(
            candidate(1, year = "2027"),
            candidate(2, year = "2026"),
            candidate(3, year = "1999"),
            candidate(4, year = null),
            candidate(5, year = "soon")
        )
        assertEquals(
            listOf(2, 3, 4, 5),
            RandomizerLogic.filterFutureYears(pool, currentYear = 2026).map { it.id }
        )
    }

    @Test
    fun avoidRecentlyPicked_prefersUnseenAndDedupes() {
        val pool = listOf(candidate(1), candidate(2), candidate(2), candidate(3))
        val result = RandomizerLogic.avoidRecentlyPicked(pool, recentKeys = listOf("movie:1"))
        assertEquals(listOf(2, 3), result.map { it.id })
    }

    @Test
    fun avoidRecentlyPicked_exhaustedPoolAvoidsOnlyMostRecent() {
        val pool = listOf(candidate(1), candidate(2))
        // both seen; most recent first in list
        val result = RandomizerLogic.avoidRecentlyPicked(pool, recentKeys = listOf("movie:2", "movie:1"))
        assertEquals(listOf(1), result.map { it.id })
    }

    @Test
    fun avoidRecentlyPicked_singleCandidateAlwaysReturned() {
        val pool = listOf(candidate(1))
        val result = RandomizerLogic.avoidRecentlyPicked(pool, recentKeys = listOf("movie:1"))
        assertEquals(listOf(1), result.map { it.id })
    }

    @Test
    fun avoidRecentlyPicked_emptyPoolAndNoRecents() {
        assertTrue(RandomizerLogic.avoidRecentlyPicked(emptyList(), listOf("movie:1")).isEmpty())
        val pool = listOf(candidate(1), candidate(2))
        assertEquals(listOf(1, 2), RandomizerLogic.avoidRecentlyPicked(pool, emptyList()).map { it.id })
    }

    @Test
    fun needsPoolTopUp_countsDistinctUnseen() {
        val pool = listOf(candidate(1), candidate(2), candidate(3))
        assertTrue(RandomizerLogic.needsPoolTopUp(pool, setOf("movie:1", "movie:2"), minUnseen = 2))
        assertFalse(RandomizerLogic.needsPoolTopUp(pool, setOf("movie:1"), minUnseen = 2))
        // duplicates do not inflate the unseen count
        val dupes = listOf(candidate(1), candidate(1), candidate(1))
        assertTrue(RandomizerLogic.needsPoolTopUp(dupes, emptySet(), minUnseen = 10))
    }
}
