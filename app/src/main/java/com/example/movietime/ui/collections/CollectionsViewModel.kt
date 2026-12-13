package com.example.movietime.ui.collections

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.retryWhen

import androidx.lifecycle.*
import com.example.movietime.data.db.UserCollection
import com.example.movietime.data.repository.AppRepository
import com.example.movietime.data.repository.CollectionWithCount
import com.example.movietime.data.repository.CollectionsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val repository: CollectionsRepository,
    private val appRepository: AppRepository
) : ViewModel() {

    private companion object {
        const val TAG = "CollectionsViewModel"
    }

    private val _collections = MutableLiveData<List<CollectionWithCount>>()
    val collections: LiveData<List<CollectionWithCount>> = _collections

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _smart = MutableLiveData<List<SmartCollection>>()
    val smart: LiveData<List<SmartCollection>> = _smart

    init {
        // Reactive source: Room re-emits on any collections/items change, so the
        // list stays in sync (create/rename/delete/add/remove item) without manual
        // reloads or onResume refreshes.
        viewModelScope.launch {
            _isLoading.value = true
            try {
                repository.observeCollectionsWithCounts()
                    .retryWhen { cause, attempt ->
                        // Bounded backoff restart instead of dying silently on the
                        // first Room/IO failure (which would freeze the list forever).
                        android.util.Log.w(TAG, "Collections stream failed (attempt $attempt), retrying", cause)
                        _isLoading.value = true
                        if (attempt >= 5) {
                            false
                        } else {
                            kotlinx.coroutines.delay(500L * (attempt + 1))
                            true
                        }
                    }
                    .collect { result ->
                        _collections.value = result
                        _isLoading.value = false
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Collections stream terminated", e)
                _isLoading.value = false
            }
        }
        loadSmartCollections()
    }

    fun loadSmartCollections() {
        viewModelScope.launch {
            try {
                _smart.value = SmartCollections.build(
                    appRepository.getPlannedItemsForBackup(),
                    appRepository.getWatchingItemsForBackup(),
                    appRepository.getWatchedItemsForBackup()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _smart.value = emptyList()
            }
        }
    }

    fun loadCollections() {
        // Back-compat no-op: the reactive stream in init already keeps the list
        // in sync (create/rename/delete/add/remove item). Kept so existing call
        // sites compile; a one-shot write here could race the stream and leave
        // a stale snapshot on screen.
    }

    fun createCollection(name: String, description: String?) {
        viewModelScope.launch {
            try {
                // Assign a random default emoji or let user pick (later)
                val defaultEmojis = listOf("🎬", "🍿", "⭐", "❤️", "🔥", "📺", "📂")
                val emoji = defaultEmojis.random()
                
                repository.createCollection(name, description, emoji)
                loadCollections() // Refresh list
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch {
            try {
                repository.deleteCollection(id)
                loadCollections()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Handle error
            }
        }
    }
}
