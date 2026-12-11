package com.example.movietime.ui.details

import kotlinx.coroutines.CancellationException

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.movietime.data.model.CastMember
import com.example.movietime.data.model.CrewMember
import com.example.movietime.data.model.MovieResult
import com.example.movietime.data.model.TvShowResult
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.data.db.WatchedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DetailsViewModel @Inject constructor(
    private val repository: AppRepository
) : ViewModel() {

    // Unified holder for either MovieResult or TvShowResult
    private val _item = MutableLiveData<Any?>()
    val item: LiveData<Any?> = _item

    private val _watchedItem = MutableLiveData<WatchedItem?>()
    val watchedItem: LiveData<WatchedItem?> = _watchedItem

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _cast = MutableLiveData<List<CastMember>>()
    val cast: LiveData<List<CastMember>> = _cast

    private val _crew = MutableLiveData<List<CrewMember>>()
    val crew: LiveData<List<CrewMember>> = _crew

    private val _similar = MutableLiveData<List<SimilarTitle>>()
    val similar: LiveData<List<SimilarTitle>> = _similar

    fun loadMovie(movieId: Int) {
        viewModelScope.launch {
            try {
                android.util.Log.d("DetailsViewModel", "Loading movie with ID: $movieId")
                _isLoading.value = true
                val movie = repository.getMovieDetails(movieId)
                _item.value = movie
                // Load watched status
                _watchedItem.value = repository.getWatchedItemById(movieId, "movie")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Error loading movie: ${e.message}")
                _item.value = null
            } finally {
                _isLoading.value = false
            }
        }
        // Load credits in parallel
        viewModelScope.launch {
            try {
                val credits = repository.getMovieCredits(movieId)
                _cast.value = credits?.cast?.take(20) ?: emptyList()
                _crew.value = credits?.crew ?: emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Error loading movie credits: ${e.message}")
            }
        }
    }

    fun loadTvShow(tvShowId: Int) {
        viewModelScope.launch {
            try {
                android.util.Log.d("DetailsViewModel", "Loading TV show with ID: $tvShowId")
                _isLoading.value = true
                val tvShow = repository.getTvShowDetails(tvShowId)
                _item.value = tvShow
                // Load watched status
                _watchedItem.value = repository.getWatchedItemById(tvShowId, "tv")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Error loading TV show: ${e.message}")
                _item.value = null
            } finally {
                _isLoading.value = false
            }
        }
        // Load credits in parallel
        viewModelScope.launch {
            try {
                val credits = repository.getTvCredits(tvShowId)
                _cast.value = credits?.cast?.take(20) ?: emptyList()
                _crew.value = credits?.crew ?: emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Error loading TV credits: ${e.message}")
            }
        }
    }

    fun loadSimilar(itemId: Int, mediaType: String) {
        viewModelScope.launch {
            try {
                val items = if (mediaType == "tv") {
                    repository.getSimilarTvShows(itemId)
                        .map { SimilarTitle(it.id, it.name.orEmpty(), it.posterPath, it.voteAverage, true) }
                        .ifEmpty {
                            repository.getTvShowRecommendations(itemId).map {
                                SimilarTitle(it.id, it.name.orEmpty(), it.posterPath, it.voteAverage, true)
                            }
                        }
                } else {
                    repository.getSimilarMovies(itemId)
                        .map { SimilarTitle(it.id, it.title.orEmpty(), it.posterPath, it.voteAverage, false) }
                        .ifEmpty {
                            repository.getMovieRecommendations(itemId).map {
                                SimilarTitle(it.id, it.title.orEmpty(), it.posterPath, it.voteAverage, false)
                            }
                        }
                }
                _similar.value = items
                    .filter { it.id != itemId }
                    .distinctBy { it.id }
                    .take(15)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Error loading similar: ${e.message}")
                _similar.value = emptyList()
            }
        }
    }

    // Check if watched item exists by id and mediaType
    fun isItemWatched(id: Int, mediaType: String, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getWatchedItemById(id, mediaType)
                callback(found != null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callback(false)
            }
        }
    }

    // Add watched item and remove from other lists (Planned, Watching)
    fun addWatchedItem(item: WatchedItem, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                android.util.Log.d("DetailsViewModel", "Adding watched item: id=${item.id}, title=${item.title}, mediaType=${item.mediaType}, runtime=${item.runtime}")
                
                // Remove from Planned if exists
                try {
                    repository.removeFromPlanned(item.id, item.mediaType)
                    android.util.Log.d("DetailsViewModel", "Removed from planned: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in planned
                }
                
                // Remove from Watching if exists
                try {
                    repository.removeFromWatching(item.id, item.mediaType)
                    android.util.Log.d("DetailsViewModel", "Removed from watching: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in watching
                }
                
                // Add to watched
                repository.addWatchedItem(item, activityType = "WATCHED")
                android.util.Log.d("DetailsViewModel", "Successfully added watched item: ${item.id}")
                // Push to LiveData so badges/buttons update immediately (no reopen needed)
                _watchedItem.value = item
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Failed to add watched item: ${e.message}", e)
                callback(false)
            }
        }
    }

    // Check if item exists in planned list
    fun isItemPlanned(id: Int, mediaType: String, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getPlannedItemById(id, mediaType)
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
                android.util.Log.d("DetailsViewModel", "Successfully added to planned: ${item.id}")
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Failed to add to planned: ${e.message}", e)
                callback(false)
            }
        }
    }

    // Check if item exists in watching list
    fun isItemWatching(id: Int, mediaType: String, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val found = repository.getWatchingItemById(id, mediaType)
                callback(found != null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callback(false)
            }
        }
    }

    // Re-read watched status from DB (e.g. after the episode sheet saved progress)
    fun refreshWatchedItem(id: Int, mediaType: String) {
        viewModelScope.launch {
            try {
                _watchedItem.value = repository.getWatchedItemById(id, mediaType)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Failed to refresh watched item", e)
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
                    android.util.Log.d("DetailsViewModel", "Removed from planned before adding to watching: ${item.id}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Ignore if not in planned
                }
                
                repository.addToWatching(item)
                android.util.Log.d("DetailsViewModel", "Successfully added to watching: ${item.id}")
                callback(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Failed to add to watching: ${e.message}", e)
                callback(false)
            }
        }
    }
    
    // Update user rating for a watched item
    fun updateUserRating(id: Int, mediaType: String, rating: Float, callback: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val existingItem = repository.getWatchedItemById(id, mediaType)
                if (existingItem != null) {
                    val updatedItem = existingItem.copy(userRating = rating)
                    repository.updateWatchedItem(updatedItem)
                    _watchedItem.value = updatedItem
                    android.util.Log.d("DetailsViewModel", "Successfully updated rating to $rating for item $id")
                    callback(true)
                } else {
                    android.util.Log.w("DetailsViewModel", "Item not found in watched list, cannot update rating")
                    callback(false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("DetailsViewModel", "Failed to update rating: ${e.message}", e)
                callback(false)
            }
        }
    }

}
