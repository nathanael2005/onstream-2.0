package com.nate.tv.presentation.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.domain.model.Favorite
import com.nate.core.domain.model.MediaDetail
import com.nate.core.domain.model.SeasonDetail
import com.nate.core.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface MediaDetailUiState {
    object Loading : MediaDetailUiState
    data class Error(val message: String) : MediaDetailUiState
    data class Success(
        val detail: MediaDetail,
        val selectedSeason: Int,
        val currentSeasonDetail: SeasonDetail?,
        val isFavorite: Boolean,
        val resumePositionMs: Long = 0L,
        val resumeSeason: Int? = null,
        val resumeEpisode: Int? = null
    ) : MediaDetailUiState
}

@HiltViewModel
class MediaDetailViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<MediaDetailUiState>(MediaDetailUiState.Loading)
    val uiState: StateFlow<MediaDetailUiState> = _uiState.asStateFlow()

    private var currentTmdbId: String = ""
    private var currentMediaType: String = ""
    private var currentDetail: MediaDetail? = null
    private var currentSeason: Int = 1
    private var isFavoriteState: Boolean = false
    private var loadDetailJob: Job? = null

    fun loadDetail(tmdbId: String, mediaType: String) {
        loadDetailJob?.cancel()
        currentTmdbId = tmdbId
        currentMediaType = mediaType
        isFavoriteState = false
        loadDetailJob = viewModelScope.launch {
            _uiState.value = MediaDetailUiState.Loading
            try {
                // Parallel fetch: Room resume + single bundled TMDB detail + watch providers!
                // Eliminates the old waterfall that fetched Season 1 and threw it away when resuming Season 4.
                val (detail, latestResume, providers) = coroutineScope {
                    val detailDef = async { repository.getFullMediaDetail(mediaType, tmdbId) }
                    val resumeDef = async {
                        runCatching {
                            if (mediaType == "tv") repository.getLatestPlaybackResume(tmdbId)
                            else repository.getPlaybackResume(tmdbId, 0, 0)
                        }.getOrNull()
                    }
                    val providersDef = async {
                        runCatching { repository.getWatchProviders(mediaType, tmdbId) }.getOrDefault(emptyList())
                    }
                    Triple(detailDef.await(), resumeDef.await(), providersDef.await())
                }

                val enrichedDetail = detail.copy(watchProviders = providers)
                if (currentTmdbId != tmdbId) return@launch
                currentDetail = enrichedDetail

                val savedResumeMs = latestResume?.positionMs ?: 0L
                val resumeSeason = if (mediaType == "tv" && savedResumeMs > 5000L) {
                    latestResume?.seasonNumber?.takeIf { it > 0 }
                } else null
                val resumeEpisode = if (mediaType == "tv" && savedResumeMs > 5000L) {
                    latestResume?.episodeNumber?.takeIf { it > 0 }
                } else null

                var seasonDetail: SeasonDetail? = null
                if (mediaType == "tv") {
                    val targetSeason = resumeSeason
                        ?: enrichedDetail.seasons.firstOrNull { it.seasonNumber > 0 }?.seasonNumber
                        ?: 1
                    currentSeason = targetSeason
                    seasonDetail = runCatching { repository.getTvSeasonDetail(tmdbId, targetSeason) }.getOrNull()
                }

                _uiState.value = MediaDetailUiState.Success(
                    detail = enrichedDetail,
                    selectedSeason = currentSeason,
                    currentSeasonDetail = seasonDetail,
                    isFavorite = isFavoriteState,
                    resumePositionMs = savedResumeMs,
                    resumeSeason = resumeSeason,
                    resumeEpisode = resumeEpisode
                )

                launch {
                    repository.isFavorite(tmdbId).collectLatest { isFav ->
                        isFavoriteState = isFav
                        val state = _uiState.value
                        if (state is MediaDetailUiState.Success && state.detail.mediaItem.tmdbId == tmdbId) {
                            _uiState.value = state.copy(isFavorite = isFav)
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.value = MediaDetailUiState.Error(
                    message = e.localizedMessage ?: "Failed to load media details"
                )
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        currentSeason = seasonNumber
        viewModelScope.launch {
            try {
                val seasonDetail = repository.getTvSeasonDetail(currentTmdbId, seasonNumber)
                val state = _uiState.value
                if (state is MediaDetailUiState.Success) {
                    _uiState.value = state.copy(
                        selectedSeason = seasonNumber,
                        currentSeasonDetail = seasonDetail
                    )
                }
            } catch (_: Exception) {}
        }
    }

    fun toggleFavorite() {
        val detail = currentDetail ?: return
        viewModelScope.launch {
            if (isFavoriteState) {
                repository.deleteFavorite(currentTmdbId)
            } else {
                repository.saveFavorite(
                    Favorite(
                        tmdbId = currentTmdbId,
                        title = detail.mediaItem.title,
                        posterPath = detail.mediaItem.posterPath,
                        mediaType = currentMediaType,
                        addedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun refreshResume() {
        if (_uiState.value !is MediaDetailUiState.Success) return
        val isTv = currentMediaType == "tv"
        viewModelScope.launch {
            val latestResume = runCatching {
                if (isTv) repository.getLatestPlaybackResume(currentTmdbId)
                else repository.getPlaybackResume(currentTmdbId, 0, 0)
            }.getOrNull()
            val savedResumeMs = latestResume?.positionMs ?: 0L
            val resumeSeason = if (isTv && savedResumeMs > 5000L) {
                latestResume?.seasonNumber?.takeIf { it > 0 }
            } else null
            val resumeEpisode = if (isTv && savedResumeMs > 5000L) {
                latestResume?.episodeNumber?.takeIf { it > 0 }
            } else null
            val latest = _uiState.value
            if (latest is MediaDetailUiState.Success) {
                _uiState.value = latest.copy(
                    resumePositionMs = savedResumeMs,
                    resumeSeason = resumeSeason,
                    resumeEpisode = resumeEpisode
                )
            }
        }
    }

    fun clearResume(season: Int = 0, episode: Int = 0) {
        viewModelScope.launch {
            runCatching {
                repository.deleteAllPlaybackResumesForMedia(currentTmdbId)
                repository.deleteWatchHistory(currentTmdbId)
            }
            val state = _uiState.value
            if (state is MediaDetailUiState.Success) {
                _uiState.value = state.copy(
                    resumePositionMs = 0L,
                    resumeSeason = null,
                    resumeEpisode = null
                )
            }
        }
    }
}
