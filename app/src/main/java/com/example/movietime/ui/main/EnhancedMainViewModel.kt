package com.example.movietime.ui.main

import kotlinx.coroutines.CancellationException

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.movietime.data.model.*
import com.example.movietime.data.repository.SimpleEnhancedRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EnhancedMainViewModel @Inject constructor(
    private val repository: SimpleEnhancedRepository,
    private val recommendationService: com.example.movietime.service.RecommendationService,
    private val todayRepository: com.example.movietime.data.repository.TodayRepository,
    private val appRepository: com.example.movietime.data.repository.AppRepository
) : ViewModel() {

    private val _backgroundImage = MutableStateFlow<String?>(null)
    val backgroundImage: StateFlow<String?> = _backgroundImage.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun getDetailedStatistics(): Flow<BasicStatistics> {
        return repository.getDetailedStatistics()
    }

    fun getRecentActivities(): Flow<List<RecentActivityItem>> {
        return repository.getRecentActivities()
    }

    fun loadStatistics() {
        viewModelScope.launch {
            try {
                _isLoading.value = true
                // Trigger a fresh collection of statistics
                repository.getDetailedStatistics().collect { stats ->
                    _isLoading.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
                _isLoading.value = false
            }
        }
    }

    fun loadRecentActivities() {
        viewModelScope.launch {
            try {
                // Activities are loaded via Flow, no need for explicit loading
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }

    fun loadTrendingForBackground(forceRefresh: Boolean = false) {
        if (!forceRefresh && _backgroundImage.value != null) return
        viewModelScope.launch {
            try {
                val result = repository.getTrendingContent("week")
                result.onSuccess { backdropPath ->
                    _backgroundImage.value = backdropPath
                }.onFailure { error ->
                    _error.value = error.message
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }

    // Removed loadUpcomingReleases for now - will implement later

    private val _recommendations = MutableStateFlow<List<Any>>(emptyList())
    val recommendations: StateFlow<List<Any>> = _recommendations.asStateFlow()

    fun loadRecommendations(forceRefresh: Boolean = false) {
        if (!forceRefresh && _recommendations.value.isNotEmpty()) {
            return
        }
        viewModelScope.launch {
            try {
                if (forceRefresh) {
                    recommendationService.invalidateCache()
                }
                val recs = recommendationService.getPersonalizedRecommendations()

                // Чергуємо фільми і серіали для різноманітності стрічки
                val allRecs = buildList {
                    val movies = recs.movies.iterator()
                    val tvShows = recs.tvShows.iterator()
                    while (movies.hasNext() || tvShows.hasNext()) {
                        if (movies.hasNext()) add(movies.next())
                        if (tvShows.hasNext()) add(tvShows.next())
                    }
                }

                _recommendations.value = allRecs
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (_recommendations.value.isEmpty()) {
                    _recommendations.value = emptyList()
                }
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    private val _continueWatching =
        MutableStateFlow<List<com.example.movietime.data.model.ContinueWatchingItem>>(emptyList())
    val continueWatching: StateFlow<List<com.example.movietime.data.model.ContinueWatchingItem>> =
        _continueWatching.asStateFlow()

    fun loadContinueWatching() {
        viewModelScope.launch {
            try {
                val items = todayRepository.getContinueWatchingPreview()
                _continueWatching.value = items
                loadHeroBackdrop(items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }

    // Backdrop for the hero card on the main screen. ContinueWatching items
    // carry only poster paths (local DB has no backdrop), so fetch the hero
    // item's backdrop from TMDB details; the fragment falls back to the
    // poster while this is in flight or if it fails.
    private val _heroBackdrop = MutableStateFlow<String?>(null)
    val heroBackdrop: StateFlow<String?> = _heroBackdrop.asStateFlow()

    private fun loadHeroBackdrop(
        items: List<com.example.movietime.data.model.ContinueWatchingItem>
    ) {
        val hero = items.firstOrNull { it.mediaType == "tv" } ?: items.firstOrNull() ?: return
        viewModelScope.launch {
            _heroBackdrop.value = try {
                if (hero.mediaType == "tv") {
                    appRepository.getTvShowDetails(hero.id).backdropPath
                } else {
                    appRepository.getMovieDetails(hero.id).backdropPath
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }
}
