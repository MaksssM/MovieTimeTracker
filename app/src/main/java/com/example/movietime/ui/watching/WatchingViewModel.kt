package com.example.movietime.ui.watching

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log
import javax.inject.Inject

@HiltViewModel
class WatchingViewModel @Inject constructor(
    private val repository: AppRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _watchingContent = MutableLiveData<List<WatchedItem>>()
    val watchingContent: LiveData<List<WatchedItem>> = _watchingContent

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    fun loadWatchingContent() {
        viewModelScope.launch {
            try {
                _isLoading.value = true
                val content = repository.getWatchingItemsSync()
                _watchingContent.value = content
                _errorMessage.value = null
                Log.d("WatchingViewModel", "Loaded ${content.size} watching items")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error loading watching content", e)
                _watchingContent.value = emptyList()
                _errorMessage.value = context.getString(R.string.error_loading_format, e.localizedMessage ?: "")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun addToWatching(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.addToWatching(item)
                loadWatchingContent() // Reload to update the list
                Log.d("WatchingViewModel", "Added item to watching: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error adding to watching", e)
                _errorMessage.value = context.getString(R.string.error_adding_format, e.localizedMessage ?: "")
            }
        }
    }

    fun removeFromWatching(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.removeFromWatching(item.id, item.mediaType)
                loadWatchingContent() // Reload to update the list
                Log.d("WatchingViewModel", "Removed item from watching: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error removing from watching", e)
                _errorMessage.value = context.getString(R.string.error_removing_format, e.localizedMessage ?: "")
            }
        }
    }

    fun moveToWatched(item: WatchedItem) {
        viewModelScope.launch {
            try {
                // Remove from watching and add to watched
                repository.removeFromWatching(item.id, item.mediaType)
                repository.addWatchedItem(item, activityType = "WATCHED")
                loadWatchingContent() // Reload to update the list
                Log.d("WatchingViewModel", "Moved item to watched: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error moving to watched", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun moveToPlanned(item: WatchedItem) {
        viewModelScope.launch {
            try {
                repository.removeFromWatching(item.id, item.mediaType)
                repository.addToPlanned(item)
                loadWatchingContent()
                Log.d("WatchingViewModel", "Moved item to planned: ${item.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error moving to planned", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun deleteWatchingItems(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach { repository.removeFromWatching(it.id, it.mediaType) }
                loadWatchingContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error bulk deleting watching", e)
                _errorMessage.value = context.getString(R.string.error_removing_format, e.localizedMessage ?: "")
            }
        }
    }

    fun restoreWatchingItems(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach { repository.addToWatching(it) }
                loadWatchingContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error restoring watching", e)
            }
        }
    }

    fun moveWatchingToWatched(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach {
                    repository.removeFromWatching(it.id, it.mediaType)
                    repository.addWatchedItem(it, activityType = "WATCHED")
                }
                loadWatchingContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error bulk moving to watched", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun moveWatchingToPlanned(items: List<WatchedItem>) {
        viewModelScope.launch {
            try {
                items.forEach {
                    repository.removeFromWatching(it.id, it.mediaType)
                    repository.addToPlanned(it)
                }
                loadWatchingContent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WatchingViewModel", "Error bulk moving to planned", e)
                _errorMessage.value = context.getString(R.string.error_moving_format, e.localizedMessage ?: "")
            }
        }
    }

    fun getWatchingMoviesCount(): Int {
        return _watchingContent.value?.count { it.mediaType == "movie" } ?: 0
    }

    fun getWatchingTvShowsCount(): Int {
        return _watchingContent.value?.count { it.mediaType == "tv" } ?: 0
    }

    fun getTotalWatchingCount(): Int {
        return _watchingContent.value?.size ?: 0
    }
}
