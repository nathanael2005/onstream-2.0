package com.nate.tv.presentation.search

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.domain.model.MediaItem
import com.nate.core.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SearchUiState {
    data class Idle(val trending: List<MediaItem> = emptyList()) : SearchUiState
    object Loading : SearchUiState
    data class Success(val query: String, val results: List<MediaItem>) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: MediaRepository,
    @ApplicationContext appContext: Context
) : ViewModel() {

    private val historyPrefs = appContext.getSharedPreferences("search_history_v1", Context.MODE_PRIVATE)
    private val _recentQueries = MutableStateFlow<List<String>>(loadHistory())
    val recentQueries: StateFlow<List<String>> = _recentQueries.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var cachedTrending: List<MediaItem> = emptyList()
    private var searchJob: Job? = null

    private fun loadHistory(): List<String> {
        val raw = historyPrefs.getString("queries", "").orEmpty()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.take(8)
    }

    private fun recordQuery(q: String) {
        val cleaned = q.trim()
        if (cleaned.length < 2) return
        val updated = (listOf(cleaned) + _recentQueries.value.filterNot {
            it.equals(cleaned, ignoreCase = true) ||
                // Drop accidental partial prefixes of the committed query (e.g. "ad", "ado" -> "adolescence")
                (cleaned.length > it.length && cleaned.startsWith(it, ignoreCase = true))
        }).take(8)
        _recentQueries.value = updated
        historyPrefs.edit().putString("queries", updated.joinToString("\n")).apply()
    }

    /**
     * Save a search query ONLY when the user explicitly commits it (selects a result or uses voice search).
     */
    fun commitQuery(query: String = _query.value) {
        recordQuery(query)
    }

    fun clearHistory() {
        _recentQueries.value = emptyList()
        historyPrefs.edit().remove("queries").apply()
    }

    init {
        loadTrending()
    }

    private fun loadTrending() {
        viewModelScope.launch {
            val items = runCatching { repository.getTrending(1) }
                .getOrDefault(emptyList())
                .filter { (it.mediaType == "movie" || it.mediaType == "tv") && !it.posterPath.isNullOrBlank() }
            cachedTrending = items
            if (_query.value.isBlank()) {
                _uiState.value = SearchUiState.Idle(trending = items)
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
        searchJob?.cancel()

        if (newQuery.isBlank()) {
            _uiState.value = SearchUiState.Idle(trending = cachedTrending)
            if (cachedTrending.isEmpty()) loadTrending()
            return
        }

        searchJob = viewModelScope.launch {
            delay(350) // Debounce typing
            _uiState.value = SearchUiState.Loading
            try {
                val results = repository.searchMedia(newQuery, 1)
                    .filter { it.mediaType == "movie" || it.mediaType == "tv" }
                _uiState.value = SearchUiState.Success(newQuery, results)
            } catch (e: Exception) {
                _uiState.value = SearchUiState.Error(e.localizedMessage ?: "Search failed")
            }
        }
    }

    fun appendCharacter(char: String) {
        onQueryChange(_query.value + char)
    }

    fun deleteLastCharacter() {
        if (_query.value.isNotEmpty()) {
            onQueryChange(_query.value.dropLast(1))
        }
    }

    fun clearQuery() {
        onQueryChange("")
    }
}
