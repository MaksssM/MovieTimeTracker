package com.example.movietime.ui.details

import kotlinx.coroutines.CancellationException

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.movietime.data.model.CastMember
import com.example.movietime.data.model.CrewMember
import com.example.movietime.data.model.TvShowResult
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.data.db.WatchedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TvDetailsViewModel @Inject constructor(
    private val repository: AppRepository
) : ViewModel() {

    private val _tvShow = MutableLiveData<TvShowResult?>()
    val tvShow: LiveData<TvShowResult?> = _tvShow

    private val _watchedItem = MutableLiveData<WatchedItem?>()
    val watchedItem: LiveData<WatchedItem?> = _watchedItem

    private val _cast = MutableLiveData<List<CastMember>>()
    val cast: LiveData<List<CastMember>> = _cast

    private val _crew = MutableLiveData<List<CrewMember>>()
    val crew: LiveData<List<CrewMember>> = _crew

    private val _similar = MutableLiveData<List<SimilarTitle>>()
    val similar: LiveData<List<SimilarTitle>> = _similar

    fun loadTvShow(tvId: Int) {
        viewModelScope.launch {
            try {
                android.util.Log.d("TvDetailsViewModel", "Loading TV show with ID: $tvId")
                val response = repository.getTvShowDetails(tvId)
                android.util.Log.d("TvDetailsViewModel", "TV show loaded successfully: ${response.name}, episodes: ${response.numberOfEpisodes}, seasons: ${response.numberOfSeasons}")
                _tvShow.value = response
                android.util.Log.d("TvDetailsViewModel", "LiveData updated with TV show data")
                
                // Also check if it's watched
                checkIfWatched(tvId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Failed to load TV show: ${e.message}", e)
                _tvShow.value = null
            }
        }
        // Load credits in parallel
        viewModelScope.launch {
            try {
                val credits = repository.getTvCredits(tvId)
                _cast.value = credits?.cast?.take(20) ?: emptyList()
                _crew.value = credits?.crew ?: emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Error loading TV credits: ${e.message}")
            }
        }
    }

    fun loadSimilar(tvId: Int) {
        viewModelScope.launch {
            try {
                val items = repository.getSimilarTvShows(tvId)
                    .map { SimilarTitle(it.id, it.name.orEmpty(), it.posterPath, it.voteAverage, true) }
                    .ifEmpty {
                        repository.getTvShowRecommendations(tvId).map {
                            SimilarTitle(it.id, it.name.orEmpty(), it.posterPath, it.voteAverage, true)
                        }
                    }
                _similar.value = items
                    .filter { it.id != tvId }
                    .distinctBy { it.id }
                    .take(15)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Error loading similar: ${e.message}")
                _similar.value = emptyList()
            }
        }
    }

    private fun checkIfWatched(id: Int) {
        viewModelScope.launch {
            try {
                // Assuming mediaType is "tv" since this is TvDetailsViewModel
                val item = repository.getWatchedItemById(id, "tv")
                _watchedItem.value = item
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _watchedItem.value = null
            }
        }
    }

    fun isItemWatched(id: Int, mediaType: String, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getWatchedItemById(id, mediaType)
                callback(found != null)
                // Update LiveData as well
                _watchedItem.value = found
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callback(false)
            }
        }
    }

    fun addWatchedItem(item: WatchedItem, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                // Remove from Planned if exists
                try {
                    repository.removeFromPlanned(item.id, item.mediaType)
                    android.util.Log.d("TvDetailsViewModel", "Removed from planned: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in planned
                }
                
                // Remove from Watching if exists
                try {
                    repository.removeFromWatching(item.id, item.mediaType)
                    android.util.Log.d("TvDetailsViewModel", "Removed from watching: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in watching
                }
                
                repository.addWatchedItem(item, activityType = "WATCHED")
                android.util.Log.d("TvDetailsViewModel", "Successfully added to watched: ${item.id}")
                // Update LiveData
                _watchedItem.value = item
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Failed to add watched: ${e.message}")
                callback(false)
            }
        }
    }
    
    // Check if item exists in planned list
    fun isItemPlanned(id: Int, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getPlannedItemById(id, "tv")
                callback(found != null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callback(false)
            }
        }
    }
    
    // Add item to planned list and remove from Watching (lists are mutually exclusive)
    fun addToPlanned(item: WatchedItem, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                try {
                    repository.removeFromWatching(item.id, item.mediaType)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in watching
                }
                repository.addToPlanned(item)
                android.util.Log.d("TvDetailsViewModel", "Successfully added to planned: ${item.id}")
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Failed to add to planned: ${e.message}", e)
                callback(false)
            }
        }
    }
    
    // Check if item exists in watching list
    fun isItemWatching(id: Int, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getWatchingItemById(id, "tv")
                callback(found != null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callback(false)
            }
        }
    }
    
    // Add item to watching list and remove from Planned
    fun addToWatching(item: WatchedItem, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                // Remove from Planned if exists
                try {
                    repository.removeFromPlanned(item.id, item.mediaType)
                    android.util.Log.d("TvDetailsViewModel", "Removed from planned before adding to watching: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in planned
                }
                
                repository.addToWatching(item)
                android.util.Log.d("TvDetailsViewModel", "Successfully added to watching: ${item.id}")
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Failed to add to watching: ${e.message}", e)
                callback(false)
            }
        }
    }

    // Re-read watched status from DB (e.g. after the episode sheet saved progress)
    fun refreshWatchedItem(id: Int) {
        viewModelScope.launch {
            try {
                _watchedItem.value = repository.getWatchedItemById(id, "tv")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("TvDetailsViewModel", "Failed to refresh watched item", e)
            }
        }
    }
}
