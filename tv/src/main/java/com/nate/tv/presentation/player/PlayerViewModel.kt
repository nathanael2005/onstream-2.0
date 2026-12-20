package com.nate.tv.presentation.player

import android.content.Context
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.common.AppLogger
import com.nate.core.data.local.PlayerPreferences
import com.nate.core.data.local.PlayerSettings
import com.nate.core.data.player.StreamFallbackManager
import com.nate.core.data.player.SubtitleCue
import com.nate.core.data.player.SubtitleFetcher
import com.nate.core.data.player.SubtitleParser
import com.nate.core.domain.model.EpisodeItem
import com.nate.core.domain.model.PlaybackResume
import com.nate.core.domain.model.StreamLink
import com.nate.core.domain.model.SubtitleLink
import com.nate.core.domain.model.WatchHistory
import com.nate.core.domain.repository.MediaRepository
import com.nate.tv.presentation.player.extractor.WebViewStreamExtractor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val repository: MediaRepository,
    @ApplicationContext appContext: Context
) : ViewModel() {

    private val playerPreferences = PlayerPreferences(appContext)

    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Idle)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _activeStream = MutableStateFlow<StreamLink?>(null)
    val activeStream: StateFlow<StreamLink?> = _activeStream.asStateFlow()

    private val _availableStreams = MutableStateFlow<List<StreamLink>>(emptyList())
    val availableStreams: StateFlow<List<StreamLink>> = _availableStreams.asStateFlow()

    private val _subtitles = MutableStateFlow<List<SubtitleTrack>>(emptyList())
    val subtitles: StateFlow<List<SubtitleTrack>> = _subtitles.asStateFlow()

    private val _externalSubtitles = MutableStateFlow<List<SubtitleLink>>(emptyList())
    val externalSubtitles: StateFlow<List<SubtitleLink>> = _externalSubtitles.asStateFlow()

    private val _activeExternalSubtitleUrl = MutableStateFlow<String?>(null)
    val activeExternalSubtitleUrl: StateFlow<String?> = _activeExternalSubtitleUrl.asStateFlow()

    private val _activeSubtitleCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val activeSubtitleCues: StateFlow<List<SubtitleCue>> = _activeSubtitleCues.asStateFlow()

    private val _subtitlesEnabled = MutableStateFlow(true)
    val subtitlesEnabled: StateFlow<Boolean> = _subtitlesEnabled.asStateFlow()

    private val _playerSettings = MutableStateFlow(PlayerSettings())
    val playerSettings: StateFlow<PlayerSettings> = _playerSettings.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()

    private val _availableEpisodes = MutableStateFlow<List<EpisodeItem>>(emptyList())
    val availableEpisodes: StateFlow<List<EpisodeItem>> = _availableEpisodes.asStateFlow()

    private val _isTvMedia = MutableStateFlow(false)
    val isTvMedia: StateFlow<Boolean> = _isTvMedia.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _aspectRatioMode = MutableStateFlow("Fit")
    val aspectRatioMode: StateFlow<String> = _aspectRatioMode.asStateFlow()

    private val _subtitleDelayMs = MutableStateFlow(0L)
    val subtitleDelayMs: StateFlow<Long> = _subtitleDelayMs.asStateFlow()

    private val _extractorWebView = MutableStateFlow<WebView?>(null)
    val extractorWebView: StateFlow<WebView?> = _extractorWebView.asStateFlow()

    private var fallbackManager: StreamFallbackManager? = null
    private var streamExtractor: WebViewStreamExtractor? = null
    private var pendingResumePosition: Long = 0L
    private var loadMediaJob: Job? = null
    private var subtitleFetchJob: Job? = null
    private var subtitleDownloadJob: Job? = null
    private var lastNextEpisodeTime: Long = 0L

    var tmdbId: String = ""
    var mediaType: String = ""
    var season: Int? = null
    var episode: Int? = null
    var mediaTitle: String = ""
    var subtitleInfo: String? = null
    var posterUrl: String? = null
    var availableEmbedServers: List<EmbedServerOption> = emptyList()
    private var totalSeasons: Int = 0
    private var seasonNumbers: List<Int> = emptyList()

    init {
        viewModelScope.launch {
            playerPreferences.settingsFlow.collectLatest { settings ->
                val isFirst = _playerSettings.value == PlayerSettings() && _uiState.value is PlayerUiState.Idle
                _playerSettings.value = settings
                if (isFirst) {
                    _playbackSpeed.value = settings.defaultPlaybackSpeed
                    _aspectRatioMode.value = settings.defaultAspectRatio
                    _subtitlesEnabled.value = settings.autoEnableSubtitles
                }
            }
        }
    }

    fun loadMedia(
        tmdbId: String,
        type: String,
        season: Int?,
        episode: Int?,
        context: Context,
        resumePositionMs: Long = 0L,
        initialServerIndex: Int = 0,
        forceStartFromBeginning: Boolean = false
    ) {
        loadMediaJob?.cancel()
        subtitleFetchJob?.cancel()
        subtitleDownloadJob?.cancel()
        streamExtractor?.release()
        streamExtractor = null
        _extractorWebView.value = null
        _activeStream.value = null
        _availableStreams.value = emptyList()
        _externalSubtitles.value = emptyList()
        _activeExternalSubtitleUrl.value = null
        _activeSubtitleCues.value = emptyList()
        _subtitleDelayMs.value = 0L
        _subtitlesEnabled.value = _playerSettings.value.autoEnableSubtitles

        this.tmdbId = tmdbId
        this.mediaType = type
        this.season = season
        this.episode = episode
        this.pendingResumePosition = if (forceStartFromBeginning) 0L else resumePositionMs

        val sNum = season ?: 1
        val epNum = episode ?: 1
        val isTv = type.equals("tv", ignoreCase = true) ||
            type.contains("tv", ignoreCase = true) ||
            type.contains("show", ignoreCase = true) ||
            season != null

        _isTvMedia.value = isTv
        if (!isTv) {
            // Ensure previous TV series episodes never leak into movie playback
            _availableEpisodes.value = emptyList()
        }

        val sInfo = if (isTv) "Season $sNum • Episode $epNum" else "Movie"
        this.subtitleInfo = sInfo

        val candidates = WebViewStreamExtractor.buildCandidates(tmdbId, type, season, episode)
        availableEmbedServers = candidates.map {
            EmbedServerOption(
                serverId = it.serverId,
                serverName = it.serverName,
                embedUrl = it.embedUrl,
                wrapInIframe = it.wrapInIframe
            )
        }

        val startServer = availableEmbedServers.getOrElse(initialServerIndex) { availableEmbedServers.first() }
        val defaultEmbedUrl = startServer.embedUrl
        AppLogger.player("loadMedia: tmdbId=$tmdbId, type=$type, season=$season, episode=$episode, resumeMs=$resumePositionMs")

        // Kick off non-blocking automatic subtitle download in parallel for ALL movies & TV series
        startAutoSubtitleFetch(tmdbId, isTv, if (isTv) sNum else null, if (isTv) epNum else null)

        _uiState.value = PlayerUiState.Sniffing(
            title = if (mediaTitle.isNotBlank()) mediaTitle else "Loading...",
            subtitleInfo = sInfo,
            serverName = startServer.serverName,
            statusMessage = "Finding the best stream...",
            fallbackEmbedUrl = defaultEmbedUrl
        )

        loadMediaJob = viewModelScope.launch {
            try {
                // 1. Fast local Room resume lookup (< 5ms) — never block stream extraction on TMDB HTTP!
                val savedResumeMs = when {
                    forceStartFromBeginning -> 0L
                    pendingResumePosition > 0L -> pendingResumePosition
                    else -> runCatching {
                        repository.getPlaybackResume(tmdbId, season ?: 0, episode ?: 0)?.positionMs ?: 0L
                    }.getOrDefault(0L)
                }

                // 2. Start WebView stream extraction IMMEDIATELY
                streamExtractor?.release()
                _extractorWebView.value = null
                streamExtractor = createExtractor(context, isTv, defaultEmbedUrl, savedResumeMs)
                streamExtractor?.startExtractionWithCandidates(candidates, initialServerIndex)

                // 3. Fetch TMDB metadata & season details in parallel without blocking playback start
                if (isTv) {
                    launch {
                        runCatching { repository.getTvSeasonDetail(tmdbId, sNum) }.getOrNull()?.let { seasonDetail ->
                            _availableEpisodes.value = seasonDetail.episodes
                            val currentEp = seasonDetail.episodes.find { it.episodeNumber == epNum }
                            if (currentEp != null) {
                                val updatedSub = "S${sNum}:E${epNum} - ${currentEp.name}"
                                subtitleInfo = updatedSub
                                when (val cur = _uiState.value) {
                                    is PlayerUiState.Sniffing -> _uiState.value = cur.copy(subtitleInfo = updatedSub)
                                    is PlayerUiState.Ready -> _uiState.value = cur.copy(subtitleInfo = updatedSub)
                                    else -> {}
                                }
                            }
                        }
                    }
                    if (seasonNumbers.isEmpty() || totalSeasons <= 0) {
                        launch {
                            runCatching { repository.getFullMediaDetail(type, tmdbId) }.getOrNull()?.let { full ->
                                val validSeasons = full.seasons
                                    .map { it.seasonNumber }
                                    .filter { it > 0 }
                                    .distinct()
                                    .sorted()
                                if (validSeasons.isNotEmpty()) {
                                    seasonNumbers = validSeasons
                                    totalSeasons = validSeasons.maxOrNull() ?: full.numberOfSeasons
                                } else if (full.numberOfSeasons > 0) {
                                    totalSeasons = full.numberOfSeasons
                                }
                            }
                        }
                    }
                } else {
                    subtitleInfo = null
                }

                launch {
                    val mediaDetail = runCatching { repository.getMediaDetail(type, tmdbId) }.getOrNull()
                    if (mediaDetail != null) {
                        mediaTitle = mediaDetail.title
                        posterUrl = mediaDetail.posterPath
                        when (val cur = _uiState.value) {
                            is PlayerUiState.Sniffing -> _uiState.value = cur.copy(title = mediaTitle)
                            is PlayerUiState.Ready -> _uiState.value = cur.copy(title = mediaTitle)
                            else -> {}
                        }
                    } else if (mediaTitle.isBlank()) {
                        mediaTitle = if (isTv) "Series" else "Movie"
                    }
                }
            } catch (e: Exception) {
                AppLogger.error("Fatal error initiating playback extraction", e)
                _uiState.value = PlayerUiState.Error(
                    title = mediaTitle,
                    message = "Unable to start playback. Please retry or switch server.",
                    canRetry = true,
                    fallbackEmbedUrl = defaultEmbedUrl
                )
            }
        }
    }

    private fun startAutoSubtitleFetch(tmdbId: String, isTv: Boolean, season: Int?, episode: Int?) {
        subtitleFetchJob?.cancel()
        subtitleFetchJob = viewModelScope.launch {
            val fetched = SubtitleFetcher.fetchSubtitles(tmdbId, isTv, season, episode)
            if (fetched.isNotEmpty()) {
                val merged = mergeSubtitles(fetched, _externalSubtitles.value)
                _externalSubtitles.value = merged
                if (_subtitlesEnabled.value && _activeExternalSubtitleUrl.value == null) {
                    val candidates = (
                        merged.filter { it.lang == "en" || it.lang.startsWith("en-") } +
                            merged.filterNot { it.lang == "en" || it.lang.startsWith("en-") }
                        ).take(3)
                    for (candidate in candidates) {
                        val raw = SubtitleFetcher.downloadSubtitleText(candidate.url) ?: continue
                        val cues = withContext(Dispatchers.Default) {
                            SubtitleParser.parseCues(raw)
                        }
                        if (cues.isNotEmpty()) {
                            _activeExternalSubtitleUrl.value = candidate.url
                            _activeSubtitleCues.value = cues
                            AppLogger.i("SUBTITLES", "Auto-loaded ${cues.size} cues for ${candidate.label}")
                            break
                        }
                    }
                }
            }
        }
    }

    private fun mergeSubtitles(first: List<SubtitleLink>, second: List<SubtitleLink>): List<SubtitleLink> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<SubtitleLink>()
        for (item in first + second) {
            if (item.url.isNotBlank() && seen.add(item.url)) {
                out.add(item)
            }
        }
        return out
    }

    fun selectExternalSubtitle(subtitle: SubtitleLink) {
        _subtitlesEnabled.value = true
        _activeExternalSubtitleUrl.value = subtitle.url
        subtitleDownloadJob?.cancel()
        subtitleDownloadJob = viewModelScope.launch {
            val raw = SubtitleFetcher.downloadSubtitleText(subtitle.url)
            if (raw != null) {
                val cues = withContext(Dispatchers.Default) {
                    SubtitleParser.parseCues(raw)
                }
                _activeSubtitleCues.value = cues
                AppLogger.i("SUBTITLES", "Loaded ${cues.size} cues for ${subtitle.label}")
            } else {
                _activeSubtitleCues.value = emptyList()
            }
        }
    }

    fun useEmbeddedSubtitleTrack() {
        _subtitlesEnabled.value = true
        _activeExternalSubtitleUrl.value = null
        subtitleDownloadJob?.cancel()
        _activeSubtitleCues.value = emptyList()
    }

    fun disableSubtitles() {
        _subtitlesEnabled.value = false
        _activeExternalSubtitleUrl.value = null
        subtitleDownloadJob?.cancel()
        _activeSubtitleCues.value = emptyList()
    }

    fun resetSubtitleDelay() {
        _subtitleDelayMs.value = 0L
        AppLogger.player("Subtitle delay reset to 0ms")
    }

    fun updateSubtitleSettings(transform: (PlayerSettings) -> PlayerSettings) {
        val updated = transform(_playerSettings.value)
        _playerSettings.value = updated
        viewModelScope.launch {
            playerPreferences.update(transform)
        }
    }

    fun cycleSubtitleColor() {
        val list = PlayerSettings.COLORS
        updateSubtitleSettings { s ->
            val idx = (list.indexOf(s.subtitleColor) + 1) % list.size
            s.copy(subtitleColor = list[idx])
        }
    }

    fun cycleSubtitleSize() {
        val list = PlayerSettings.SIZES
        updateSubtitleSettings { s ->
            val idx = (list.indexOf(s.subtitleSize) + 1) % list.size
            s.copy(subtitleSize = list[idx])
        }
    }

    fun cycleSubtitlePosition() {
        val list = PlayerSettings.POSITIONS
        updateSubtitleSettings { s ->
            val idx = (list.indexOf(s.subtitlePosition) + 1) % list.size
            s.copy(subtitlePosition = list[idx])
        }
    }

    fun cycleSubtitleOpacity() {
        val list = PlayerSettings.OPACITIES
        updateSubtitleSettings { s ->
            val idx = (list.indexOf(s.subtitleBackgroundOpacity) + 1) % list.size
            s.copy(subtitleBackgroundOpacity = list[idx])
        }
    }

    fun toggleAutoEnableSubtitles() {
        updateSubtitleSettings { s ->
            val next = !s.autoEnableSubtitles
            _subtitlesEnabled.value = next
            s.copy(autoEnableSubtitles = next)
        }
    }

    private fun createExtractor(
        context: Context,
        isTv: Boolean,
        defaultEmbedUrl: String,
        savedResumeMs: Long
    ): WebViewStreamExtractor {
        return WebViewStreamExtractor(
            context = context,
            onWebViewCreated = { wv ->
                _extractorWebView.value = wv
            },
            onStreamExtracted = { streamLink ->
                _extractorWebView.value = null
                val updatedList = (_availableStreams.value.filterNot { it.serverId == streamLink.serverId } + streamLink)
                _availableStreams.value = updatedList
                _activeStream.value = streamLink
                fallbackManager = StreamFallbackManager(updatedList).apply {
                    moveToStream(streamLink.serverId)
                }

                // Merge any sidecar subtitles intercepted from the embed into externalSubtitles
                if (streamLink.subtitles.isNotEmpty()) {
                    val merged = mergeSubtitles(_externalSubtitles.value, streamLink.subtitles)
                    _externalSubtitles.value = merged
                    if (_subtitlesEnabled.value && _activeExternalSubtitleUrl.value == null) {
                        val preferred = merged.firstOrNull { it.lang == "en" || it.lang.startsWith("en-") }
                            ?: merged.first()
                        selectExternalSubtitle(preferred)
                    }
                }

                val episodes = _availableEpisodes.value
                val currentSeasonNum = season ?: 1
                val hasNextInSeason = isTv && episode != null && episodes.any { it.episodeNumber > (episode ?: 0) }
                val hasNextSeason = isTv && (
                    seasonNumbers.any { it > currentSeasonNum } ||
                        (totalSeasons > 0 && currentSeasonNum < totalSeasons)
                    )
                val hasNext = hasNextInSeason || hasNextSeason

                AppLogger.player("🎬 Transitioning to Native ExoPlayer Ready state: ${streamLink.url} (resuming at ${savedResumeMs}ms)")

                _uiState.value = PlayerUiState.Ready(
                    title = mediaTitle,
                    subtitleInfo = subtitleInfo,
                    activeStream = streamLink,
                    availableStreams = updatedList,
                    initialPositionMs = savedResumeMs,
                    durationMs = 0L,
                    isPlaying = true,
                    isBuffering = true,
                    playbackSpeed = _playbackSpeed.value,
                    aspectRatioMode = _aspectRatioMode.value,
                    hasNextEpisode = hasNext,
                    fallbackEmbedUrl = defaultEmbedUrl
                )
            },
            onAllExtractionsFailed = {
                _extractorWebView.value = null
                AppLogger.error("All extraction candidates failed.")
                _uiState.value = PlayerUiState.Error(
                    title = mediaTitle,
                    message = "Could not load a playable stream right now. Please retry or choose another server.",
                    canRetry = true,
                    fallbackEmbedUrl = defaultEmbedUrl
                )
            },
            onStatusUpdate = { sName, statusText ->
                val current = _uiState.value
                if (current is PlayerUiState.Sniffing) {
                    _uiState.value = current.copy(
                        serverName = sName,
                        statusMessage = statusText
                    )
                }
            }
        )
    }

    fun selectServerOption(server: EmbedServerOption, context: Context, currentPositionMs: Long = 0L) {
        val alreadyExtracted = _availableStreams.value.firstOrNull { it.serverId == server.serverId }
        if (alreadyExtracted != null) {
            switchServer(alreadyExtracted)
            return
        }

        val idx = availableEmbedServers.indexOfFirst { it.serverId == server.serverId }.coerceAtLeast(0)
        AppLogger.player("🔄 User selected server: ${server.serverName}")
        val extractor = streamExtractor
        if (extractor != null) {
            _uiState.value = PlayerUiState.Sniffing(
                title = mediaTitle,
                subtitleInfo = subtitleInfo,
                serverName = server.serverName,
                statusMessage = "Connecting to ${server.serverName}...",
                fallbackEmbedUrl = server.embedUrl
            )
            extractor.startCandidateByServerId(server.serverId)
        } else {
            loadMedia(
                tmdbId = tmdbId,
                type = mediaType,
                season = season,
                episode = episode,
                context = context,
                resumePositionMs = currentPositionMs,
                initialServerIndex = idx
            )
        }
    }

    fun switchToWebPlayer(server: EmbedServerOption? = null) {
        val chosen = server ?: availableEmbedServers.firstOrNull() ?: return
        AppLogger.player("🌐 Switching to interactive Web Player (${chosen.serverName})")
        streamExtractor?.release()
        streamExtractor = null
        _extractorWebView.value = null
        _uiState.value = PlayerUiState.WebViewFallback(
            title = mediaTitle,
            subtitleInfo = subtitleInfo,
            embedUrl = chosen.embedUrl,
            serverName = chosen.serverName,
            availableEmbedServers = availableEmbedServers,
            wrapInIframe = chosen.wrapInIframe
        )
    }

    fun recoverExpiredToken(currentPositionMs: Long, context: Context) {
        AppLogger.player("⚠️ Mid-playback token expired at ${currentPositionMs}ms. Auto-refreshing stream...")
        loadMedia(tmdbId, mediaType, season, episode, context, resumePositionMs = currentPositionMs)
    }

    fun loadNextEpisode(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastNextEpisodeTime < 600L) return
        lastNextEpisodeTime = now

        if (!_isTvMedia.value) return

        val currentSeasonNum = season ?: 1
        val currentEpNum = episode ?: 1
        val episodesInSeason = _availableEpisodes.value

        // 1. Next episode within the current season
        val nextInSeason = episodesInSeason
            .sortedBy { it.episodeNumber }
            .firstOrNull { it.episodeNumber > currentEpNum }
        if (nextInSeason != null) {
            AppLogger.player("Advancing to next episode: S$currentSeasonNum:E${nextInSeason.episodeNumber} ${nextInSeason.name}")
            loadMedia(
                tmdbId,
                mediaType,
                currentSeasonNum,
                nextInSeason.episodeNumber,
                context,
                resumePositionMs = 0L,
                forceStartFromBeginning = true
            )
            return
        }

        // 2. Fetch current season if not yet loaded, then roll over to next season on finale
        viewModelScope.launch {
            val loadedEpisodes = if (episodesInSeason.isEmpty()) {
                runCatching { repository.getTvSeasonDetail(tmdbId, currentSeasonNum) }
                    .getOrNull()
                    ?.episodes
                    ?.also { _availableEpisodes.value = it }
                    ?: emptyList()
            } else {
                episodesInSeason
            }

            val nextLoaded = loadedEpisodes
                .sortedBy { it.episodeNumber }
                .firstOrNull { it.episodeNumber > currentEpNum }
            if (nextLoaded != null) {
                AppLogger.player("Advancing to next episode (fetched): S$currentSeasonNum:E${nextLoaded.episodeNumber} ${nextLoaded.name}")
                loadMedia(
                    tmdbId,
                    mediaType,
                    currentSeasonNum,
                    nextLoaded.episodeNumber,
                    context,
                    resumePositionMs = 0L,
                    forceStartFromBeginning = true
                )
                return@launch
            }

            // If episode list could not be loaded at all, fall back to sequential next episode
            if (loadedEpisodes.isEmpty()) {
                val fallbackEp = currentEpNum + 1
                AppLogger.player("Episode list unavailable; trying sequential S$currentSeasonNum:E$fallbackEp")
                loadMedia(
                    tmdbId,
                    mediaType,
                    currentSeasonNum,
                    fallbackEp,
                    context,
                    resumePositionMs = 0L,
                    forceStartFromBeginning = true
                )
                return@launch
            }

            val nextSeasonNum = seasonNumbers.firstOrNull { it > currentSeasonNum }
                ?: if (totalSeasons > 0 && currentSeasonNum < totalSeasons) currentSeasonNum + 1
                else currentSeasonNum + 1

            val nextSeasonDetail = runCatching {
                repository.getTvSeasonDetail(tmdbId, nextSeasonNum)
            }.getOrNull()
            val firstEpOfNextSeason = nextSeasonDetail?.episodes
                ?.sortedBy { it.episodeNumber }
                ?.firstOrNull()

            if (firstEpOfNextSeason != null) {
                AppLogger.player("Season finale rollover: S$currentSeasonNum:E$currentEpNum -> S$nextSeasonNum:E${firstEpOfNextSeason.episodeNumber}")
                loadMedia(
                    tmdbId,
                    mediaType,
                    nextSeasonNum,
                    firstEpOfNextSeason.episodeNumber,
                    context,
                    resumePositionMs = 0L,
                    forceStartFromBeginning = true
                )
            } else {
                AppLogger.player("No next season found after S$currentSeasonNum. Series complete.")
                _uiState.value = PlayerUiState.Error(
                    title = mediaTitle,
                    message = "You've reached the end of this series.",
                    canRetry = false
                )
            }
        }
    }

    fun moveToNextStream(): StreamLink? {
        val manager = fallbackManager ?: return null
        if (manager.hasMoreStreams()) {
            val next = manager.moveToNextStream()
            if (next != null) {
                _activeStream.value = next
                val state = _uiState.value
                if (state is PlayerUiState.Ready) {
                    _uiState.value = state.copy(
                        activeStream = next,
                        isBuffering = true
                    )
                }
                return next
            }
        }
        return null
    }

    fun switchServer(stream: StreamLink) {
        val manager = fallbackManager ?: return
        manager.moveToStream(stream.serverId)
        _activeStream.value = stream
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(
                activeStream = stream,
                isBuffering = true
            )
        }
    }

    fun togglePlaybackSpeed() {
        val speeds = PlayerSettings.SPEEDS
        val currentIdx = speeds.indexOfFirst { kotlin.math.abs(it - _playbackSpeed.value) < 0.01f }
        val nextSpeed = speeds[(currentIdx + 1) % speeds.size]
        _playbackSpeed.value = nextSpeed
        updateSubtitleSettings { it.copy(defaultPlaybackSpeed = nextSpeed) }
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(playbackSpeed = nextSpeed)
        }
    }

    fun toggleAspectRatio() {
        val modes = PlayerSettings.ASPECT_RATIOS
        val nextMode = modes[(modes.indexOf(_aspectRatioMode.value) + 1) % modes.size]
        _aspectRatioMode.value = nextMode
        updateSubtitleSettings { it.copy(defaultAspectRatio = nextMode) }
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(aspectRatioMode = nextMode)
        }
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        _subtitleDelayMs.value += deltaMs
        AppLogger.player("Subtitle delay offset: ${_subtitleDelayMs.value}ms")
    }

    fun updateBuffering(buffering: Boolean) {
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(isBuffering = buffering)
        }
    }

    fun updatePlaying(playing: Boolean) {
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(isPlaying = playing)
        }
    }

    fun updateDuration(durationMs: Long) {
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            _uiState.value = state.copy(durationMs = durationMs)
        }
    }

    fun saveResume(
        positionMs: Long,
        durationMs: Long,
        targetTmdbId: String = tmdbId,
        targetSeason: Int = season ?: 0,
        targetEpisode: Int = episode ?: 0,
        targetTitle: String = mediaTitle,
        targetPosterUrl: String? = posterUrl,
        targetMediaType: String = mediaType
    ) {
        if (targetTmdbId.isEmpty()) return
        val isFinished = durationMs > 0 && positionMs >= (durationMs * 0.92).toLong()
        if (!isFinished && positionMs < 5000L) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                if (isFinished) {
                    // Clear resume on finished episodes so rewatching / auto-next never jumps to the end
                    repository.deletePlaybackResume(targetTmdbId, targetSeason, targetEpisode)
                } else {
                    repository.savePlaybackResume(
                        PlaybackResume(
                            tmdbId = targetTmdbId,
                            seasonNumber = targetSeason,
                            episodeNumber = targetEpisode,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            updatedAt = now
                        )
                    )
                }
                if (targetTitle.isNotBlank()) {
                    repository.saveWatchHistory(
                        WatchHistory(
                            tmdbId = targetTmdbId,
                            title = targetTitle,
                            posterPath = targetPosterUrl,
                            mediaType = targetMediaType.ifBlank { "movie" },
                            lastWatchedTime = now,
                            isFinished = isFinished
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    suspend fun getResumePosition(): Long = withContext(Dispatchers.IO) {
        try {
            repository.getPlaybackResume(tmdbId, season ?: 0, episode ?: 0)?.positionMs ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun advanceToNextProvider() {
        AppLogger.player("⏭️ Advancing to next streaming provider...")
        val fallbackUrl = availableEmbedServers.firstOrNull()?.embedUrl ?: ""
        _uiState.value = PlayerUiState.Sniffing(
            title = mediaTitle,
            subtitleInfo = subtitleInfo,
            serverName = "Switching Provider",
            statusMessage = "Advancing to next provider...",
            fallbackEmbedUrl = fallbackUrl
        )
        streamExtractor?.advanceToNextCandidate()
    }

    fun skipCurrentServer() {
        AppLogger.player("⏭️ User skipped server candidate")
        val state = _uiState.value
        if (state is PlayerUiState.Ready) {
            advanceToNextProvider()
        } else {
            streamExtractor?.skipCurrentCandidate()
        }
    }

    fun resetPlayer() {
        AppLogger.player("🧹 Resetting player state and releasing background extractor")
        loadMediaJob?.cancel()
        loadMediaJob = null
        subtitleFetchJob?.cancel()
        subtitleFetchJob = null
        subtitleDownloadJob?.cancel()
        subtitleDownloadJob = null
        _extractorWebView.value = null
        streamExtractor?.release()
        streamExtractor = null
        _activeStream.value = null
        _availableStreams.value = emptyList()
        _subtitles.value = emptyList()
        _externalSubtitles.value = emptyList()
        _activeExternalSubtitleUrl.value = null
        _activeSubtitleCues.value = emptyList()
        _audioTracks.value = emptyList()
        _availableEpisodes.value = emptyList()
        totalSeasons = 0
        seasonNumbers = emptyList()
        _uiState.value = PlayerUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        resetPlayer()
    }
}
