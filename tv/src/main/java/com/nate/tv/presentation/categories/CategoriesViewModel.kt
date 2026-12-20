package com.nate.tv.presentation.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.domain.model.MediaItem
import com.nate.core.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CategoryOption(
    val id: String,
    val label: String
)

data class CategoriesUiState(
    val selectedCategory: CategoryOption = CategoryOption("action", "Action"),
    val items: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    val categories: List<CategoryOption> = listOf(
        CategoryOption("action", "Action"),
        CategoryOption("marvel", "Marvel"),
        CategoryOption("scifi", "Sci-Fi"),
        CategoryOption("comedy", "Comedy"),
        CategoryOption("thriller", "Thriller"),
        CategoryOption("anime", "Anime"),
        CategoryOption("horror", "Horror"),
        CategoryOption("drama", "Drama")
    )

    private val _uiState = MutableStateFlow(CategoriesUiState(selectedCategory = categories.first()))
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    private var currentPage = 1
    private var loadJob: Job? = null

    init {
        selectCategory(categories.first())
    }

    fun selectCategory(category: CategoryOption) {
        loadJob?.cancel()
        currentPage = 1
        _uiState.value = CategoriesUiState(
            selectedCategory = category,
            items = emptyList(),
            isLoading = true,
            endReached = false
        )
        loadJob = viewModelScope.launch {
            try {
                val results = repository.discoverCategory(category.id, 1)
                _uiState.value = _uiState.value.copy(
                    items = results,
                    isLoading = false,
                    endReached = results.isEmpty(),
                    errorMessage = null
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Failed to load ${category.label}"
                )
            }
        }
    }

    fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isLoadingMore || current.endReached) return

        val nextPage = currentPage + 1
        _uiState.value = current.copy(isLoadingMore = true)

        viewModelScope.launch {
            try {
                val more = repository.discoverCategory(current.selectedCategory.id, nextPage)
                val existingKeys = _uiState.value.items.map { "${it.mediaType}_${it.tmdbId}" }.toSet()
                val uniqueNew = more.filterNot { "${it.mediaType}_${it.tmdbId}" in existingKeys }
                currentPage = nextPage
                _uiState.value = _uiState.value.copy(
                    items = _uiState.value.items + uniqueNew,
                    isLoadingMore = false,
                    endReached = more.isEmpty()
                )
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(isLoadingMore = false)
            }
        }
    }
}
