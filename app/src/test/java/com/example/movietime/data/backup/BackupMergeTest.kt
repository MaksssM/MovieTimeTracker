package com.example.movietime.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeTest {

    private fun watched(id: Int, type: String = "movie") =
        WatchedItemData(id, "T$id", null, null, 100, type, null, null, null, null, null, false, null, null)

    private fun planned(id: Int, type: String = "movie") =
        PlannedItemData(id, "P$id", null, null, 100, type)

    private fun watching(id: Int, type: String = "tv") =
        WatchingItemData(id, "W$id", null, null, 45, type)

    private fun progress(show: Int, season: Int, episode: Int) =
        EpisodeProgressData(show, season, episode)

    @Test
    fun newWatched_filtersExistingByIdAndType() {
        val backup = listOf(watched(1, "movie"), watched(2, "movie"), watched(1, "tv"))
        val result = BackupMerge.newWatched(backup, existing = setOf(1 to "movie"))
        // same numeric id as tv is a different entry and must be kept
        assertEquals(listOf(2 to "movie", 1 to "tv"), result.map { it.id to it.mediaType })
    }

    @Test
    fun newPlannedAndWatching_filterExisting() {
        assertEquals(
            listOf(2),
            BackupMerge.newPlanned(listOf(planned(1), planned(2)), setOf(1 to "movie")).map { it.id }
        )
        assertEquals(
            listOf(3),
            BackupMerge.newWatching(listOf(watching(3), watching(4)), setOf(4 to "tv")).map { it.id }
        )
    }

    @Test
    fun newProgress_filtersExactEpisodeKey() {
        val backup = listOf(progress(10, 1, 1), progress(10, 1, 2), progress(10, 2, 1), progress(11, 1, 1))
        val result = BackupMerge.newProgress(backup, existing = setOf(Triple(10, 1, 1), Triple(11, 1, 1)))
        assertEquals(
            listOf(Triple(10, 1, 2), Triple(10, 2, 1)),
            result.map { Triple(it.tvShowId, it.seasonNumber, it.episodeNumber) }
        )
    }

    @Test
    fun emptyExisting_keepsEverything_emptyBackupKeepsNothing() {
        assertEquals(2, BackupMerge.newWatched(listOf(watched(1), watched(2)), emptySet()).size)
        assertTrue(BackupMerge.newWatched(emptyList(), setOf(1 to "movie")).isEmpty())
        assertTrue(BackupMerge.newProgress(emptyList(), emptySet()).isEmpty())
    }

    @Test
    fun allExisting_nothingToMerge() {
        val existing = setOf(1 to "movie", 2 to "movie")
        assertTrue(BackupMerge.newWatched(listOf(watched(1), watched(2)), existing).isEmpty())
    }
}
