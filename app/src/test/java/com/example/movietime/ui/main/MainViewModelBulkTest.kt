package com.example.movietime.ui.main

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchingItem
import com.example.movietime.data.repository.AppRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelBulkTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()
    private val repository: AppRepository = mock()

    private lateinit var viewModel: MainViewModel

    private fun item(id: Int, mediaType: String = "movie") =
        WatchedItem(id, "T$id", null, "2020-01-01", 120, mediaType)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        whenever(repository.getWatchedItems()).thenReturn(MutableLiveData(emptyList()))
        whenever(repository.getWatchingItems()).thenReturn(MutableLiveData(emptyList()))
        whenever(repository.getWatchedEpisodeProgress()).thenReturn(flowOf(emptyList()))
        viewModel = MainViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun deleteWatchedItems_deletesEachItem() = runTest {
        val items = listOf(item(1), item(2, "tv"))
        viewModel.deleteWatchedItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository, times(1)).deleteWatchedItem(item(1))
        verify(repository, times(1)).deleteWatchedItem(item(2, "tv"))
    }

    @Test
    fun deleteWatchedItems_emptyList_callsNothing() = runTest {
        viewModel.deleteWatchedItems(emptyList())
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository, never()).deleteWatchedItem(any())
    }

    @Test
    fun restoreWatchedItems_readdsWithoutActivityRecord() = runTest {
        val items = listOf(item(7), item(8))
        viewModel.restoreWatchedItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addWatchedItem(item(7), recordActivity = false)
        verify(repository).addWatchedItem(item(8), recordActivity = false)
    }

    @Test
    fun moveWatchedToPlanned_addsThenDeletesEach() = runTest {
        val items = listOf(item(10), item(11))
        viewModel.moveWatchedToPlanned(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToPlanned(item(10))
        verify(repository).addToPlanned(item(11))
        verify(repository).deleteWatchedItem(item(10))
        verify(repository).deleteWatchedItem(item(11))
    }

    @Test
    fun moveWatchedToWatching_addsThenDeletesEach() = runTest {
        val items = listOf(item(20, "tv"))
        viewModel.moveWatchedToWatching(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToWatching(item(20, "tv"))
        verify(repository).deleteWatchedItem(item(20, "tv"))
    }

    @Test
    fun statistics_countMoviesAndTvAndSumRuntimeTimesWatchCount() = runTest {
        val items = listOf(
            WatchedItem(1, "M", null, null, 100, "movie", watchCount = 2),
            WatchedItem(2, "S", null, null, null, "tv"),
            WatchedItem(3, "M2", null, null, 50, "movie")
        )
        whenever(repository.getWatchedItems()).thenReturn(MutableLiveData(items))

        // loadStatistics collects the flow produced by the (stubbed) repository call above
        val vm = MainViewModel(repository)
        vm.loadStatistics()
        testDispatcher.scheduler.advanceUntilIdle()

        val stats = vm.getWatchedStatistics().value
        assertEquals(250, stats.totalMinutes)
        assertEquals(2, stats.movieCount)
        assertEquals(1, stats.tvShowCount)
    }

    @Test
    fun statistics_includesInProgressTvProgressMinutes() = runTest {
        val watched = listOf(WatchedItem(1, "M", null, null, 100, "movie"))
        val watching = listOf(WatchingItem(2, "S", null, null, 900, "tv"))
        val progress = listOf(
            TvShowProgress(2, 1, 1, episodeRuntime = 40, watched = true),
            TvShowProgress(2, 1, 2, episodeRuntime = 30, watched = true),
            TvShowProgress(2, 1, 3, episodeRuntime = 50, watched = false)
        )
        whenever(repository.getWatchedItems()).thenReturn(MutableLiveData(watched))
        whenever(repository.getWatchingItems()).thenReturn(MutableLiveData(watching))
        whenever(repository.getWatchedEpisodeProgress()).thenReturn(flowOf(progress))

        val vm = MainViewModel(repository)
        vm.loadStatistics()
        testDispatcher.scheduler.advanceUntilIdle()

        val stats = vm.getWatchedStatistics().value
        // 100 min movie + 40 + 30 watched TV minutes; the manual watching runtime (900) is not counted.
        assertEquals(170, stats.totalMinutes)
        assertEquals(1, stats.movieCount)
        assertEquals(0, stats.tvShowCount)
    }
}
