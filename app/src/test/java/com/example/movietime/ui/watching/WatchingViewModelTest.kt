package com.example.movietime.ui.watching

import android.content.Context
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.repository.AppRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class WatchingViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()
    private val repository: AppRepository = mock()
    private val context: Context = mock()

    private lateinit var viewModel: WatchingViewModel

    private fun createWatchedItem(id: Int, title: String, mediaType: String): WatchedItem {
        return WatchedItem(
            id = id,
            title = title,
            posterPath = null,
            releaseDate = null,
            runtime = 120,
            mediaType = mediaType
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        whenever(context.getString(any<Int>(), any<String>())).thenAnswer { it.arguments[1].toString() }
        viewModel = WatchingViewModel(repository, context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadWatchingContent_success_updatesLiveData() = runTest {
        val testItems = listOf(
            createWatchedItem(10, "Ongoing Show", "tv"),
            createWatchedItem(20, "Currently Watching Movie", "movie")
        )
        whenever(repository.getWatchingItemsSync()).thenReturn(testItems)

        viewModel.loadWatchingContent()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(testItems, viewModel.watchingContent.value)
        assertFalse(viewModel.isLoading.value ?: true)
        assertNull(viewModel.errorMessage.value)
        assertEquals(1, viewModel.getWatchingMoviesCount())
        assertEquals(1, viewModel.getWatchingTvShowsCount())
        assertEquals(2, viewModel.getTotalWatchingCount())
    }

    @Test
    fun loadWatchingContent_error_setsErrorMessage() = runTest {
        whenever(repository.getWatchingItemsSync()).thenThrow(RuntimeException("DB failure"))

        viewModel.loadWatchingContent()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(emptyList<WatchedItem>(), viewModel.watchingContent.value)
        assertFalse(viewModel.isLoading.value ?: true)
        assertTrue(viewModel.errorMessage.value?.contains("DB failure") == true)
    }

    @Test
    fun addToWatching_callsRepositoryAndReloads() = runTest {
        val item = createWatchedItem(30, "Severance", "tv")
        whenever(repository.getWatchingItemsSync()).thenReturn(listOf(item))

        viewModel.addToWatching(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToWatching(item)
        assertEquals(listOf(item), viewModel.watchingContent.value)
    }

    @Test
    fun removeFromWatching_callsRepositoryAndReloads() = runTest {
        val item = createWatchedItem(30, "Severance", "tv")
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.removeFromWatching(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(30, "tv")
        assertEquals(emptyList<WatchedItem>(), viewModel.watchingContent.value)
    }

    @Test
    fun moveToWatched_removesFromWatchingAndAddsToWatched() = runTest {
        val item = createWatchedItem(30, "Severance", "tv")
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.moveToWatched(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(30, "tv")
        verify(repository).addWatchedItem(item, activityType = "WATCHED")
    }

    @Test
    fun moveToPlanned_removesFromWatchingAndAddsToPlanned() = runTest {
        val item = createWatchedItem(30, "Severance", "tv")
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.moveToPlanned(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(30, "tv")
        verify(repository).addToPlanned(item)
    }

    @Test
    fun deleteWatchingItems_removesEachAndReloads() = runTest {
        val items = listOf(createWatchedItem(1, "A", "tv"), createWatchedItem(2, "B", "movie"))
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.deleteWatchingItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(1, "tv")
        verify(repository).removeFromWatching(2, "movie")
        assertEquals(emptyList<WatchedItem>(), viewModel.watchingContent.value)
    }

    @Test
    fun restoreWatchingItems_readdsEach() = runTest {
        val items = listOf(createWatchedItem(3, "A", "tv"))
        whenever(repository.getWatchingItemsSync()).thenReturn(items)

        viewModel.restoreWatchingItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToWatching(items[0])
    }

    @Test
    fun moveWatchingToWatched_removesAndAddsWatchedForEach() = runTest {
        val items = listOf(createWatchedItem(4, "A", "tv"), createWatchedItem(5, "B", "movie"))
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.moveWatchingToWatched(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(4, "tv")
        verify(repository).addWatchedItem(items[0], activityType = "WATCHED")
        verify(repository).removeFromWatching(5, "movie")
        verify(repository).addWatchedItem(items[1], activityType = "WATCHED")
    }

    @Test
    fun moveWatchingToPlanned_removesAndAddsPlannedForEach() = runTest {
        val items = listOf(createWatchedItem(6, "A", "tv"))
        whenever(repository.getWatchingItemsSync()).thenReturn(emptyList())

        viewModel.moveWatchingToPlanned(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromWatching(6, "tv")
        verify(repository).addToPlanned(items[0])
    }
}