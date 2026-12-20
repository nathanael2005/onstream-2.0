package com.nate.tv.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.domain.model.Category
import com.nate.core.domain.model.MediaItem
import com.nate.core.domain.model.WatchHistory
import com.nate.core.domain.repository.MediaRepository
import com.nate.core.domain.util.CatalogFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HomeUiState {
    object Loading : HomeUiState
    data class Error(val message: String) : HomeUiState
    data class Success(
        val categories: List<Category>,
        val trending: List<MediaItem>,
        val continueWatching: List<WatchHistory> = emptyList()
    ) : HomeUiState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var latestHistory: List<WatchHistory> = emptyList()

    init {
        observeWatchHistory()
        loadHomeContent()
    }

    private fun observeWatchHistory() {
        viewModelScope.launch {
            repository.getWatchHistory().collectLatest { history ->
                latestHistory = history.filter { !it.isFinished }.take(15)
                val current = _uiState.value
                if (current is HomeUiState.Success) {
                    _uiState.value = current.copy(continueWatching = latestHistory)
                }
            }
        }
    }

    fun loadHomeContent() {
        viewModelScope.launch {
            _uiState.value = HomeUiState.Loading
            try {
                val categoriesDeferred = async { repository.getCategories() }
                val trendingDeferred = async { repository.getTrending(1) }

                val rawCategories = categoriesDeferred.await()
                val rawTrending = CatalogFilter.filterHdQuality(trendingDeferred.await())

                // Restructure Home rows: New HD Releases (newest first) -> Trending Movies -> Popular TV -> Top Rated
                val allFilteredItems = rawCategories.flatMap { it.items } + rawTrending
                val newHdMovies = CatalogFilter.sortNewestFirst(
                    CatalogFilter.filterHdQuality(
                        allFilteredItems.filter { it.mediaType == "movie" }.distinctBy { it.tmdbId }
                    )
                ).take(20)

                val curatedCategories = buildList {
                    if (newHdMovies.isNotEmpty()) {
                        add(Category(id = "new_hd", name = "New HD Releases", items = newHdMovies))
                    }
                    rawCategories.forEach { cat ->
                        val filtered = CatalogFilter.filterHdQuality(cat.items)
                        if (filtered.isNotEmpty()) {
                            add(cat.copy(items = filtered))
                        }
                    }
                }

                _uiState.value = HomeUiState.Success(
                    categories = curatedCategories,
                    trending = rawTrending,
                    continueWatching = latestHistory
                )
            } catch (e: Exception) {
                _uiState.value = HomeUiState.Error(
                    message = e.localizedMessage ?: "Unknown network failure"
                )
            }
        }
    }

    fun clearContinueWatching() {
        viewModelScope.launch {
            runCatching { repository.clearWatchHistory() }
            latestHistory = emptyList()
            val current = _uiState.value
            if (current is HomeUiState.Success) {
                _uiState.value = current.copy(continueWatching = emptyList())
            }
        }
    }
}
