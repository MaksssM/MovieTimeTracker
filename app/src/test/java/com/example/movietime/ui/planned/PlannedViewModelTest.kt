package com.example.movietime.ui.planned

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
class PlannedViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()
    private val repository: AppRepository = mock()
    private val context: Context = mock()

    private lateinit var viewModel: PlannedViewModel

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
        viewModel = PlannedViewModel(repository, context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadPlannedContent_success_updatesLiveData() = runTest {
        val testItems = listOf(
            createWatchedItem(1, "Movie 1", "movie"),
            createWatchedItem(2, "Show 1", "tv")
        )
        whenever(repository.getPlannedItemsSync()).thenReturn(testItems)

        viewModel.loadPlannedContent()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(testItems, viewModel.plannedContent.value)
        assertFalse(viewModel.isLoading.value ?: true)
        assertNull(viewModel.errorMessage.value)
        assertEquals(1, viewModel.getPlannedMoviesCount())
        assertEquals(1, viewModel.getPlannedTvShowsCount())
        assertEquals(2, viewModel.getTotalPlannedCount())
    }

    @Test
    fun loadPlannedContent_failure_setsErrorMessage() = runTest {
        whenever(repository.getPlannedItemsSync()).thenThrow(RuntimeException("Network error"))

        viewModel.loadPlannedContent()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(emptyList<WatchedItem>(), viewModel.plannedContent.value)
        assertFalse(viewModel.isLoading.value ?: true)
        assertTrue(viewModel.errorMessage.value?.contains("Network error") == true)
    }

    @Test
    fun addToPlanned_callsRepositoryAndReloads() = runTest {
        val item = createWatchedItem(5, "New Planned", "movie")
        whenever(repository.getPlannedItemsSync()).thenReturn(listOf(item))

        viewModel.addToPlanned(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToPlanned(item)
        assertEquals(listOf(item), viewModel.plannedContent.value)
    }

    @Test
    fun removeFromPlanned_callsRepositoryAndReloads() = runTest {
        val item = createWatchedItem(5, "To Remove", "movie")
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.removeFromPlanned(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(5, "movie")
        assertEquals(emptyList<WatchedItem>(), viewModel.plannedContent.value)
    }

    @Test
    fun moveToWatched_removesFromPlannedAndAddsToWatched() = runTest {
        val item = createWatchedItem(10, "Move Me", "movie")
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.moveToWatched(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(10, "movie")
        verify(repository).addWatchedItem(item, activityType = "WATCHED")
    }

    @Test
    fun deletePlannedItems_removesEachAndReloads() = runTest {
        val items = listOf(createWatchedItem(1, "A", "movie"), createWatchedItem(2, "B", "tv"))
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.deletePlannedItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(1, "movie")
        verify(repository).removeFromPlanned(2, "tv")
        assertEquals(emptyList<WatchedItem>(), viewModel.plannedContent.value)
    }

    @Test
    fun restorePlannedItems_readdsEach() = runTest {
        val items = listOf(createWatchedItem(3, "A", "movie"))
        whenever(repository.getPlannedItemsSync()).thenReturn(items)

        viewModel.restorePlannedItems(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).addToPlanned(items[0])
    }

    @Test
    fun movePlannedToWatched_removesFromBothListsAndAddsWatched() = runTest {
        val items = listOf(createWatchedItem(4, "A", "movie"), createWatchedItem(5, "B", "tv"))
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.movePlannedToWatched(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(4, "movie")
        verify(repository).removeFromWatching(4, "movie")
        verify(repository).addWatchedItem(items[0], activityType = "WATCHED")
        verify(repository).removeFromPlanned(5, "tv")
        verify(repository).removeFromWatching(5, "tv")
        verify(repository).addWatchedItem(items[1], activityType = "WATCHED")
    }

    @Test
    fun movePlannedToWatching_removesFromPlannedAndAddsWatching() = runTest {
        val items = listOf(createWatchedItem(6, "A", "tv"))
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.movePlannedToWatching(items)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(6, "tv")
        verify(repository).addToWatching(items[0])
    }

    @Test
    fun moveToWatching_removesFromPlannedAndAddsToWatching() = runTest {
        val item = createWatchedItem(12, "Move to Watching", "tv")
        whenever(repository.getPlannedItemsSync()).thenReturn(emptyList())

        viewModel.moveToWatching(item)
        testDispatcher.scheduler.advanceUntilIdle()

        verify(repository).removeFromPlanned(12, "tv")
        verify(repository).addToWatching(item)
    }
}