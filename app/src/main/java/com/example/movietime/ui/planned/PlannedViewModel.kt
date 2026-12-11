package com.example.movietime.ui.planned

import kotlinx.coroutines.CancellationException

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.data.db.WatchedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import com.example.movietime.R
import kotlinx.coroutines.launch
import android.util.Log
import javax.inject.Inject

@HiltViewModel
class PlannedViewModel @Inject constructor(
    private val repository: AppRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _plannedContent = MutableLiveData<List<WatchedItem>>()
    val plannedContent: LiveData<List<WatchedItem>> = _plannedContent

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    fun loadPlannedContent() {
        viewModelScope.launch {
            try {
                _isLoading.value = true
                val content = repository.getPlannedItemsSync()
                _plannedContent.value = content
                _errorMessage.value = null
                Log.d("PlannedViewModel", "Loaded ${content.size} planned items")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error loading planned content", e)
                _plannedContent.value = emptyList()
                _errorMessage.value = context.getString(R.string.error_loading_format, e.localizedMessage ?: "")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun addToPlanned(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.addToPlanned(item)
                loadPlannedContent() // Reload to update the list
                Log.d("PlannedViewModel", "Added item to planned: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error adding to planned", e)
                _errorMessage.value = context.getString(R.string.error_adding_format, e.localizedMessage ?: "")
            }
        }
    }

    fun removeFromPlanned(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.removeFromPlanned(item.id, item.mediaType)
                loadPlannedContent() // Reload to update the list
                Log.d("PlannedViewModel", "Removed item from planned: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error removing from planned", e)
                _errorMessage.value = context.getString(R.string.error_removing_format, e.localizedMessage ?: "")
            }
        }
    }

    fun moveToWatched(item: WatchedItem) {
        viewModelScope.launch {
            try {
                // Remove from planned and watching, add to watched
                repository.removeFromPlanned(item.id, item.mediaType)
                repository.removeFromWatching(item.id, item.mediaType)
                repository.addWatchedItem(item, activityType = "WATCHED")
                loadPlannedContent() // Reload to update the list
                Log.d("PlannedViewModel", "Moved item to watched: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error moving to watched", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun moveToWatching(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.removeFromPlanned(item.id, item.mediaType)
                repository.addToWatching(item)
                loadPlannedContent()
                Log.d("PlannedViewModel", "Moved item to watching: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error moving to watching", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun deletePlannedItems(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach { repository.removeFromPlanned(it.id, it.mediaType) }
                loadPlannedContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error bulk deleting planned", e)
                _errorMessage.value = context.getString(R.string.error_removing_format, e.localizedMessage ?: "")
            }
        }
    }

    fun restorePlannedItems(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach { repository.addToPlanned(it) }
                loadPlannedContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error restoring planned", e)
            }
        }
    }

    fun movePlannedToWatched(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach {
                    repository.removeFromPlanned(it.id, it.mediaType)
                    repository.removeFromWatching(it.id, it.mediaType)
                    repository.addWatchedItem(it, activityType = "WATCHED")
                }
                loadPlannedContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error bulk moving to watched", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun movePlannedToWatching(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach {
                    repository.removeFromPlanned(it.id, it.mediaType)
                    repository.addToWatching(it)
                }
                loadPlannedContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PlannedViewModel", "Error bulk moving to watching", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun getPlannedMoviesCount(): Int {
        return _plannedContent.value?.count { it.mediaType == "movie" } ?: 0
    }

    fun getPlannedTvShowsCount(): Int {
        return _plannedContent.value?.count { it.mediaType == "tv" } ?: 0
    }

    fun getTotalPlannedCount(): Int {
        return _plannedContent.value?.size ?: 0
    }
}
