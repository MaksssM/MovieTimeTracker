package com.example.movietime.data.repository

import com.example.movietime.data.db.TvShowProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextEpisodePickerTest {

    private fun ep(season: Int, episode: Int, watched: Boolean) =
        TvShowProgress(tvShowId = 1, seasonNumber = season, episodeNumber = episode, watched = watched)

    @Test
    fun picksEarliestUnwatchedRegularEpisode() {
        val progress = listOf(
            ep(1, 1, true), ep(1, 2, true), ep(1, 3, false), ep(1, 4, false), ep(2, 1, false)
        )
        assertEquals(1 to 3, NextEpisodePicker.nextUnwatched(progress)?.let { it.seasonNumber to it.episodeNumber })
    }

    @Test
    fun specialsDoNotWinOverRegularSeasons() {
        // True Detective-like: seasons 1-3 watched, S4E1 watched, specials unwatched
        val progress = listOf(
            ep(0, 1, false), ep(0, 2, false),
            ep(1, 1, true), ep(2, 1, true), ep(3, 1, true),
            ep(4, 1, true), ep(4, 2, false), ep(4, 3, false)
        )
        assertEquals(4 to 2, NextEpisodePicker.nextUnwatched(progress)?.let { it.seasonNumber to it.episodeNumber })
    }

    @Test
    fun fallsBackToSpecialsWhenOnlySpecialsRemain() {
        val progress = listOf(ep(1, 1, true), ep(0, 2, false), ep(0, 1, false))
        assertEquals(0 to 1, NextEpisodePicker.nextUnwatched(progress)?.let { it.seasonNumber to it.episodeNumber })
    }

    @Test
    fun allWatchedOrEmpty_returnsNull() {
        assertNull(NextEpisodePicker.nextUnwatched(listOf(ep(1, 1, true), ep(1, 2, true))))
        assertNull(NextEpisodePicker.nextUnwatched(emptyList()))
    }
}
