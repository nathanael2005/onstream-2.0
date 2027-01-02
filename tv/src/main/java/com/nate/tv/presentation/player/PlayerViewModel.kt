package com.nate.tv.presentation.player

import android.content.Context
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.common.AppLogger
import com.nate.core.common.NetworkMonitor
import com.nate.core.data.local.PlayerPreferences
import com.nate.core.data.local.PlayerSettings
import com.nate.core.data.player.InternetArchiveProvider
import com.nate.core.data.player.ProviderHealthTracker
import com.nate.core.data.player.SkipSegment
import com.nate.core.data.player.SkipSegmentFetcher
import com.nate.core.data.player.StreamCache
import com.nate.core.data.player.StreamFallbackManager
import com.nate.core.data.player.SubtitleCue
import com.nate.core.data.player.SubtitleFetcher
import com.nate.core.data.player.SubtitleParser
import com.nate.core.data.player.ThumbnailCue
import com.nate.core.domain.model.EpisodeItem
import com.nate.core.domain.model.PlaybackResume
import com.nate.core.domain.model.StreamLink
import com.nate.core.domain.model.StreamRequest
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Named

data class SubtitleStatusToast(
    val id: Long,
    val message: String,
    val isError: Boolean = false
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val repository: MediaRepository,
    val networkMonitor: NetworkMonitor,
    @Named("sharedBaseClient") val sharedBaseClient: OkHttpClient,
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

    private val _thumbnailCues = MutableStateFlow<List<ThumbnailCue>>(emptyList())
    val thumbnailCues: StateFlow<List<ThumbnailCue>> = _thumbnailCues.asStateFlow()

    private val _skipSegments = MutableStateFlow<List<SkipSegment>>(emptyList())
    val skipSegments: StateFlow<List<SkipSegment>> = _skipSegments.asStateFlow()

    private val _subtitlesEnabled = MutableStateFlow(true)
    val subtitlesEnabled: StateFlow<Boolean> = _subtitlesEnabled.asStateFlow()

    private val _subtitleToast = MutableStateFlow<SubtitleStatusToast?>(null)
    val subtitleToast: StateFlow<SubtitleStatusToast?> = _subtitleToast.asStateFlow()

    private val _isSubtitleDownloading = MutableStateFlow(false)
    val isSubtitleDownloading: StateFlow<Boolean> = _isSubtitleDownloading.asStateFlow()

    private var userManuallySelectedSubtitle: Boolean = false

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
    private var thumbnailDownloadJob: Job? = null
    private var skipSegmentFetchJob: Job? = null
    private var lastNextEpisodeTime: Long = 0L
    private var hasAppliedInitialPrefs: Boolean = false
    private var cachedImdbId: String? = null
    private var loadStartedAtMs: Long = 0L
    private val archiveProvider by lazy { InternetArchiveProvider(sharedBaseClient) }

    var tmdbId: String = ""
    var mediaType: String = ""
    var season: Int? = null
    var episode: Int? = null
    var mediaTitle: String = ""
    var subtitleInfo: String? = null
    var posterUrl: String? = null
    var availableEmbedServers: List<EmbedServerOption> = emptyList()
    private val failedServerIds = mutableSetOf<String>()
    private var lastCandidates: List<WebViewStreamExtractor.EmbedCandidate> = emptyList()
    private var lastAppContext: Context? = null
    private var lastIsTv: Boolean = false
    private var lastDefaultEmbedUrl: String = ""
    private var totalSeasons: Int = 0
    private var seasonNumbers: List<Int> = emptyList()

    init {
        viewModelScope.launch {
            playerPreferences.settingsFlow.collectLatest { settings ->
                _playerSettings.value = settings
                // Explicit boolean guard fixes bug where saved prefs matching defaults were skipped
                if (!hasAppliedInitialPrefs) {
                    hasAppliedInitialPrefs = true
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
        thumbnailDownloadJob?.cancel()
        skipSegmentFetchJob?.cancel()
        streamExtractor?.release()
        streamExtractor = null
        _extractorWebView.value = null
        _activeStream.value = null
        _availableStreams.value = emptyList()
        _externalSubtitles.value = emptyList()
        _activeExternalSubtitleUrl.value = null
        _activeSubtitleCues.value = emptyList()
        _thumbnailCues.value = emptyList()
        _skipSegments.value = emptyList()
        _subtitleDelayMs.value = 0L
        _subtitleToast.value = null
        _isSubtitleDownloading.value = false
        userManuallySelectedSubtitle = false
        _subtitlesEnabled.value = _playerSettings.value.autoEnableSubtitles
        loadStartedAtMs = android.os.SystemClock.elapsedRealtime()
        cachedImdbId = null
        failedServerIds.clear()
        lastAppContext = context.applicationContext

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

        val rawCandidates = WebViewStreamExtractor.buildCandidates(tmdbId, type, season, episode)
        val candidates = ProviderHealthTracker.rankCandidates(context, rawCandidates) { it.serverId }
        lastCandidates = candidates
        lastIsTv = isTv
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
        lastDefaultEmbedUrl = defaultEmbedUrl
        val cacheKey = StreamCache.buildKey(tmdbId, type, season, episode)
        AppLogger.player("loadMedia: tmdbId=$tmdbId, type=$type, season=$season, episode=$episode, resumeMs=$resumePositionMs")

        // Kick off non-blocking automatic subtitle download & Skip Intro lookup in parallel
        startAutoSubtitleFetch(tmdbId, isTv, if (isTv) sNum else null, if (isTv) epNum else null, cachedImdbId)
        if (isTv) {
            startSkipSegmentFetch(tmdbId, cachedImdbId, sNum, epNum)
        }

        _uiState.value = PlayerUiState.Sniffing(
            title = if (mediaTitle.isNotBlank()) mediaTitle else "Loading...",
            subtitleInfo = sInfo,
            serverName = startServer.serverName,
            statusMessage = "Finding the best stream...",
            fallbackEmbedUrl = defaultEmbedUrl
        )

        loadMediaJob = viewModelScope.launch {
            try {
                // 0. Refresh saved preferences on every load so Settings changes apply immediately
                runCatching { playerPreferences.settingsFlow.first() }.getOrNull()?.let { prefs ->
                    hasAppliedInitialPrefs = true
                    _playerSettings.value = prefs
                    _playbackSpeed.value = prefs.defaultPlaybackSpeed
                    _aspectRatioMode.value = prefs.defaultAspectRatio
                    _subtitlesEnabled.value = prefs.autoEnableSubtitles
                }

                // 1. Fast local Room resume lookup (< 5ms)
                val savedResumeMs = when {
                    forceStartFromBeginning -> 0L
                    pendingResumePosition > 0L -> pendingResumePosition
                    else -> runCatching {
                        repository.getPlaybackResume(tmdbId, season ?: 0, episode ?: 0)?.positionMs ?: 0L
                    }.getOrDefault(0L)
                }

                // 2. L0 StreamCache instant hit (< 50ms) when opening default server
                val cachedStream = if (initialServerIndex == 0) StreamCache.getStream(cacheKey) else null
                if (cachedStream != null) {
                    val elapsed = android.os.SystemClock.elapsedRealtime() - loadStartedAtMs
                    AppLogger.player("⚡ L0 StreamCache HIT in ${elapsed}ms -> ${cachedStream.serverName}")
                    transitionToReady(cachedStream, isTv, defaultEmbedUrl, savedResumeMs)
                } else {
                    // 3. Start WebView stream extraction IMMEDIATELY (health-ranked)
                    streamExtractor = createExtractor(context, isTv, defaultEmbedUrl, savedResumeMs)
                    streamExtractor?.startExtractionWithCandidates(candidates, initialServerIndex)
                }

                // 4. Fetch TMDB metadata & season details in parallel without blocking playback start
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
                } else {
                    subtitleInfo = null
                }

                launch {
                    val full = runCatching { repository.getFullMediaDetail(type, tmdbId) }.getOrNull()
                    if (full != null) {
                        val mediaDetail = full.mediaItem
                        mediaTitle = mediaDetail.title
                        posterUrl = mediaDetail.posterPath
                        cachedImdbId = full.imdbId
                        if (!isTv && !full.isDigitalHdRelease) {
                            showSubtitleToast("Heads up: not digitally released yet (may be CAM)", isError = true)
                        }
                        if (isTv && _skipSegments.value.isEmpty() && full.imdbId != null) {
                            startSkipSegmentFetch(tmdbId, full.imdbId, sNum, epNum)
                        }
                        if (isTv && (seasonNumbers.isEmpty() || totalSeasons <= 0)) {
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
                        when (val cur = _uiState.value) {
                            is PlayerUiState.Sniffing -> _uiState.value = cur.copy(title = mediaTitle)
                            is PlayerUiState.Ready -> _uiState.value = cur.copy(title = mediaTitle)
                            else -> {}
                        }
                        // Non-blocking check for legal public-domain direct MP4s (movies only)
                        if (!isTv && archiveProvider.supports(type, full.imdbId != null)) {
                            launch {
                                val archiveLinks = archiveProvider.resolve(
                                    StreamRequest(
                                        tmdbId = tmdbId,
                                        imdbId = full.imdbId,
                                        title = mediaDetail.title,
                                        releaseYear = mediaDetail.releaseYear,
                                        mediaType = type
                                    )
                                )
                                if (archiveLinks.isNotEmpty()) {
                                    val merged = (_availableStreams.value.filterNot { it.serverId == archiveProvider.id } + archiveLinks)
                                    _availableStreams.value = merged
                                    AppLogger.stream("📚 Archive.org public-domain MP4 available for ${mediaDetail.title}")
                                }
                            }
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

    private fun startSkipSegmentFetch(
        tmdbId: String,
        imdbId: String?,
        season: Int,
        episode: Int
    ) {
        skipSegmentFetchJob?.cancel()
        skipSegmentFetchJob = viewModelScope.launch {
            val segments = SkipSegmentFetcher.fetchSegments(tmdbId, imdbId, season, episode)
            if (segments.isNotEmpty()) {
                val cues = _activeSubtitleCues.value
                _skipSegments.value = if (cues.isNotEmpty()) {
                    SkipSegmentFetcher.alignIntroEndWithSubtitles(segments, cues)
                } else {
                    segments
                }
            }
        }
    }

    private fun showSubtitleToast(message: String, isError: Boolean = false) {
        _subtitleToast.value = SubtitleStatusToast(
            id = System.nanoTime(),
            message = message,
            isError = isError
        )
    }

    fun clearSubtitleToast() {
        _subtitleToast.value = null
    }

    private fun startAutoSubtitleFetch(
        tmdbId: String,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        imdbIdHint: String? = null
    ) {
        subtitleFetchJob?.cancel()
        subtitleFetchJob = viewModelScope.launch {
            val fetched = SubtitleFetcher.fetchSubtitles(tmdbId, isTv, season, episode, imdbIdHint)
            if (fetched.isNotEmpty()) {
                val merged = mergeSubtitles(fetched, _externalSubtitles.value)
                _externalSubtitles.value = merged
                // Never overwrite a track the user already picked manually (or disabled)
                if (!userManuallySelectedSubtitle && _subtitlesEnabled.value && _activeExternalSubtitleUrl.value == null) {
                    val candidates = (
                        merged.filter { it.lang == "en" || it.lang.startsWith("en-") } +
                            merged.filterNot { it.lang == "en" || it.lang.startsWith("en-") }
                        ).take(4)
                    val headers = _activeStream.value?.headers ?: emptyMap()
                    for (candidate in candidates) {
                        if (userManuallySelectedSubtitle || !_subtitlesEnabled.value || _activeExternalSubtitleUrl.value != null) {
                            break
                        }
                        val raw = SubtitleFetcher.downloadSubtitleText(candidate.url, headers) ?: continue
                        val cues = withContext(Dispatchers.Default) {
                            SubtitleParser.parseCues(raw)
                        }
                        if (cues.isNotEmpty()) {
                            // Re-check after suspend so auto-load never clobbers a user choice
                            if (!userManuallySelectedSubtitle && _subtitlesEnabled.value && _activeExternalSubtitleUrl.value == null) {
                                _activeExternalSubtitleUrl.value = candidate.url
                                _activeSubtitleCues.value = cues
                                AppLogger.i("SUBTITLES", "Auto-loaded ${cues.size} cues for ${candidate.label}")
                                showSubtitleToast("Subtitle downloaded successfully • ${candidate.label}")
                                // Tier 2 Skip Intro fallback & 5s pre-dialogue alignment:
                                // - If community DB had none, detect opening/recap markers from subtitles (aligned 5s before dialogue)
                                // - If community DB already loaded, snap its INTRO end to 5s before the first real dialogue line
                                if (isTv) {
                                    if (_skipSegments.value.isEmpty()) {
                                        val detected = SkipSegmentFetcher.detectFromSubtitles(cues)
                                        if (detected.isNotEmpty()) {
                                            _skipSegments.value = detected
                                            AppLogger.i("SKIP", "Detected ${detected.size} skip segment(s) from subtitles")
                                        }
                                    } else {
                                        val aligned = SkipSegmentFetcher.alignIntroEndWithSubtitles(_skipSegments.value, cues)
                                        if (aligned != _skipSegments.value) {
                                            _skipSegments.value = aligned
                                            AppLogger.i("SKIP", "Aligned skip intro end to 5s before first dialogue cue")
                                        }
                                    }
                                }
                            }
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

    fun selectExternalSubtitle(subtitle: SubtitleLink, isUserAction: Boolean = true) {
        if (isUserAction) {
            userManuallySelectedSubtitle = true
        }
        val previousUrl = _activeExternalSubtitleUrl.value
        val previousCues = _activeSubtitleCues.value
        val previousEnabled = _subtitlesEnabled.value

        _subtitlesEnabled.value = true
        _isSubtitleDownloading.value = true
        if (isUserAction) {
            showSubtitleToast("Downloading subtitle: ${subtitle.label}...")
        }
        subtitleDownloadJob?.cancel()
        subtitleDownloadJob = viewModelScope.launch {
            val headers = _activeStream.value?.headers ?: emptyMap()
            val raw = SubtitleFetcher.downloadSubtitleText(subtitle.url, headers)
            val cues = if (raw != null) {
                withContext(Dispatchers.Default) {
                    SubtitleParser.parseCues(raw)
                }
            } else {
                emptyList()
            }
            _isSubtitleDownloading.value = false
            if (cues.isNotEmpty()) {
                _activeExternalSubtitleUrl.value = subtitle.url
                _activeSubtitleCues.value = cues
                AppLogger.i("SUBTITLES", "Loaded ${cues.size} cues for ${subtitle.label}")
                showSubtitleToast("Subtitle downloaded successfully • ${subtitle.label}")
            } else {
                // Revert so the dialog doesn't claim a failed track is ACTIVE
                if (isUserAction) {
                    _subtitlesEnabled.value = previousEnabled
                    _activeExternalSubtitleUrl.value = previousUrl
                    _activeSubtitleCues.value = previousCues
                    showSubtitleToast("Subtitle failed to load — try another track", isError = true)
                }
                AppLogger.w("SUBTITLES", "Failed to load valid cues for ${subtitle.label} (${subtitle.url})")
            }
        }
    }

    fun useEmbeddedSubtitleTrack(label: String? = null) {
        userManuallySelectedSubtitle = true
        _subtitlesEnabled.value = true
        _activeExternalSubtitleUrl.value = null
        _isSubtitleDownloading.value = false
        subtitleDownloadJob?.cancel()
        _activeSubtitleCues.value = emptyList()
        if (!label.isNullOrBlank()) {
            showSubtitleToast("Subtitle changed • $label")
        }
    }

    fun disableSubtitles() {
        userManuallySelectedSubtitle = true
        _subtitlesEnabled.value = false
        _activeExternalSubtitleUrl.value = null
        _isSubtitleDownloading.value = false
        subtitleDownloadJob?.cancel()
        _activeSubtitleCues.value = emptyList()
        showSubtitleToast("Subtitles turned off")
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

    fun cycleAudioMode() {
        val list = PlayerSettings.AUDIO_MODES
        updateSubtitleSettings { s ->
            val idx = (list.indexOf(s.audioMode) + 1) % list.size
            s.copy(audioMode = list[idx])
        }
    }

    fun toggleFrameRateMatch() {
        updateSubtitleSettings { s ->
            s.copy(frameRateMatchEnabled = !s.frameRateMatchEnabled)
        }
    }

    fun toggleShowClockInPlayer() {
        updateSubtitleSettings { s ->
            s.copy(showClockInPlayer = !s.showClockInPlayer)
        }
    }

    fun updatePreferredQuality(quality: String) {
        updateSubtitleSettings { s ->
            s.copy(preferredQuality = quality)
        }
    }

    fun invalidateCachedStream() {
        val cacheKey = StreamCache.buildKey(tmdbId, mediaType, season, episode)
        StreamCache.invalidateStream(cacheKey)
    }

    private fun loadThumbnailSprites(vttUrl: String?) {
        thumbnailDownloadJob?.cancel()
        if (vttUrl.isNullOrBlank()) {
            _thumbnailCues.value = emptyList()
            return
        }
        thumbnailDownloadJob = viewModelScope.launch {
            val raw = SubtitleFetcher.downloadSubtitleText(vttUrl) ?: return@launch
            val cues = withContext(Dispatchers.Default) {
                SubtitleParser.parseThumbnailVtt(raw, vttUrl)
            }
            if (cues.isNotEmpty()) {
                _thumbnailCues.value = cues
                AppLogger.i("PLAYER", "Loaded ${cues.size} seekbar preview thumbnails")
            }
        }
    }

    private fun transitionToReady(
        streamLink: StreamLink,
        isTv: Boolean,
        defaultEmbedUrl: String,
        savedResumeMs: Long
    ) {
        val updatedList = (_availableStreams.value.filterNot { it.serverId == streamLink.serverId } + streamLink)
        _availableStreams.value = updatedList
        _activeStream.value = streamLink
        fallbackManager = StreamFallbackManager(updatedList).apply {
            moveToStream(streamLink.serverId)
        }

        if (streamLink.subtitles.isNotEmpty()) {
            val merged = mergeSubtitles(_externalSubtitles.value, streamLink.subtitles)
            _externalSubtitles.value = merged
            if (!userManuallySelectedSubtitle && _subtitlesEnabled.value && _activeExternalSubtitleUrl.value == null) {
                val preferred = merged.firstOrNull { it.lang == "en" || it.lang.startsWith("en-") }
                    ?: merged.first()
                selectExternalSubtitle(preferred, isUserAction = false)
            }
        }

        loadThumbnailSprites(streamLink.previewThumbnailsUrl)

        val episodes = _availableEpisodes.value
        val currentSeasonNum = season ?: 1
        val hasNextInSeason = isTv && episode != null && episodes.any { it.episodeNumber > (episode ?: 0) }
        val hasNextSeason = isTv && (
            seasonNumbers.any { it > currentSeasonNum } ||
                (totalSeasons > 0 && currentSeasonNum < totalSeasons)
            )
        val hasNext = hasNextInSeason || hasNextSeason
        val elapsedMs = android.os.SystemClock.elapsedRealtime() - loadStartedAtMs

        AppLogger.player("🎬 Ready in ${elapsedMs}ms (${streamLink.serverName}): ${streamLink.url} (resume=${savedResumeMs}ms)")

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
                val cacheKey = StreamCache.buildKey(tmdbId, mediaType, season, episode)
                StreamCache.putStream(cacheKey, streamLink)
                transitionToReady(streamLink, isTv, defaultEmbedUrl, savedResumeMs)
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

    fun loadPreviousEpisode(
        context: Context,
        onNavigateToEpisode: ((season: Int, episode: Int) -> Unit)? = null
    ) {
        if (!_isTvMedia.value) return
        val currentSeasonNum = season ?: 1
        val currentEpNum = episode ?: 1
        val prev = _availableEpisodes.value
            .sortedByDescending { it.episodeNumber }
            .firstOrNull { it.episodeNumber < currentEpNum }
        if (prev != null) {
            if (onNavigateToEpisode != null) {
                onNavigateToEpisode(currentSeasonNum, prev.episodeNumber)
            } else {
                loadMedia(
                    tmdbId,
                    mediaType,
                    currentSeasonNum,
                    prev.episodeNumber,
                    context,
                    resumePositionMs = 0L,
                    forceStartFromBeginning = true
                )
            }
        }
    }

    fun recoverExpiredToken(currentPositionMs: Long, context: Context) {
        AppLogger.player("⚠️ Mid-playback token expired at ${currentPositionMs}ms. Invalidating cache & auto-refreshing...")
        invalidateCachedStream()
        loadMedia(tmdbId, mediaType, season, episode, context, resumePositionMs = currentPositionMs)
    }

    private fun recordNextEpisodePointer(
        targetTmdbId: String,
        targetTitle: String,
        targetPosterUrl: String?,
        nextSeason: Int,
        nextEpisode: Int
    ) {
        if (targetTmdbId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                repository.savePlaybackResume(
                    PlaybackResume(
                        tmdbId = targetTmdbId,
                        seasonNumber = nextSeason,
                        episodeNumber = nextEpisode,
                        positionMs = 0L,
                        durationMs = 0L,
                        updatedAt = now
                    )
                )
                val safeTitle = targetTitle.ifBlank { "Series #$targetTmdbId" }
                repository.saveWatchHistory(
                    WatchHistory(
                        tmdbId = targetTmdbId,
                        title = safeTitle,
                        posterPath = targetPosterUrl,
                        mediaType = "tv",
                        lastWatchedTime = now,
                        isFinished = false
                    )
                )
            }
        }
    }

    fun loadNextEpisode(
        context: Context,
        onNavigateToEpisode: ((season: Int, episode: Int) -> Unit)? = null
    ) {
        val now = System.currentTimeMillis()
        if (now - lastNextEpisodeTime < 600L) return
        lastNextEpisodeTime = now

        if (!_isTvMedia.value) return

        val currentTmdbId = tmdbId
        val currentTitle = mediaTitle
        val currentPoster = posterUrl
        val currentSeasonNum = season ?: 1
        val currentEpNum = episode ?: 1
        val episodesInSeason = _availableEpisodes.value

        fun launchEpisode(nextSeason: Int, nextEp: Int) {
            recordNextEpisodePointer(currentTmdbId, currentTitle, currentPoster, nextSeason, nextEp)
            if (onNavigateToEpisode != null) {
                onNavigateToEpisode(nextSeason, nextEp)
            } else {
                loadMedia(
                    currentTmdbId,
                    mediaType,
                    nextSeason,
                    nextEp,
                    context,
                    resumePositionMs = 0L,
                    forceStartFromBeginning = true
                )
            }
        }

        // 1. Next episode within the current season
        val nextInSeason = episodesInSeason
            .sortedBy { it.episodeNumber }
            .firstOrNull { it.episodeNumber > currentEpNum }
        if (nextInSeason != null) {
            AppLogger.player("Advancing to next episode: S$currentSeasonNum:E${nextInSeason.episodeNumber} ${nextInSeason.name}")
            launchEpisode(currentSeasonNum, nextInSeason.episodeNumber)
            return
        }

        // 2. Fetch current season if not yet loaded, then roll over to next season on finale
        viewModelScope.launch {
            val loadedEpisodes = if (episodesInSeason.isEmpty()) {
                runCatching { repository.getTvSeasonDetail(currentTmdbId, currentSeasonNum) }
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
                launchEpisode(currentSeasonNum, nextLoaded.episodeNumber)
                return@launch
            }

            // If episode list could not be loaded at all, fall back to sequential next episode
            if (loadedEpisodes.isEmpty()) {
                val fallbackEp = currentEpNum + 1
                AppLogger.player("Episode list unavailable; trying sequential S$currentSeasonNum:E$fallbackEp")
                launchEpisode(currentSeasonNum, fallbackEp)
                return@launch
            }

            val nextSeasonNum = seasonNumbers.firstOrNull { it > currentSeasonNum }
                ?: if (totalSeasons > 0 && currentSeasonNum < totalSeasons) currentSeasonNum + 1
                else currentSeasonNum + 1

            val nextSeasonDetail = runCatching {
                repository.getTvSeasonDetail(currentTmdbId, nextSeasonNum)
            }.getOrNull()
            val firstEpOfNextSeason = nextSeasonDetail?.episodes
                ?.sortedBy { it.episodeNumber }
                ?.firstOrNull()

            if (firstEpOfNextSeason != null) {
                AppLogger.player("Season finale rollover: S$currentSeasonNum:E$currentEpNum -> S$nextSeasonNum:E${firstEpOfNextSeason.episodeNumber}")
                launchEpisode(nextSeasonNum, firstEpOfNextSeason.episodeNumber)
            } else {
                AppLogger.player("No next season found after S$currentSeasonNum. Series complete.")
                _uiState.value = PlayerUiState.Error(
                    title = currentTitle,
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
        val episodeFinished = durationMs > 0 && positionMs >= (durationMs * 0.92).toLong()
        if (!episodeFinished && positionMs < 5000L) return

        val normalizedType = if (
            targetMediaType.equals("tv", ignoreCase = true) ||
            targetMediaType.contains("tv", ignoreCase = true) ||
            targetMediaType.contains("show", ignoreCase = true) ||
            targetSeason > 0
        ) "tv" else "movie"

        // Only mark the entire WatchHistory entry as finished for:
        // - Movies when >= 92% watched
        // - TV series ONLY when we've positively confirmed it's the final episode of the final season.
        // Otherwise, finishing one episode keeps the TV show visible in Continue Watching!
        val isSeriesConfirmedComplete = if (normalizedType == "tv" && episodeFinished && totalSeasons > 0) {
            val maxEpInSeason = _availableEpisodes.value.maxOfOrNull { it.episodeNumber } ?: 0
            val isLastSeason = targetSeason >= (seasonNumbers.maxOrNull() ?: totalSeasons)
            isLastSeason && maxEpInSeason > 0 && targetEpisode >= maxEpInSeason
        } else {
            false
        }
        val historyFinished = if (normalizedType == "tv") isSeriesConfirmedComplete else episodeFinished

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                if (episodeFinished) {
                    // Clear resume on finished episode so rewatching it starts at 00:00
                    repository.deletePlaybackResume(targetTmdbId, targetSeason, targetEpisode)
                    // For TV shows that aren't finished yet, point Continue Watching at the next episode
                    if (normalizedType == "tv" && !isSeriesConfirmedComplete && targetSeason > 0 && targetEpisode > 0) {
                        val nextEpInSeason = _availableEpisodes.value
                            .sortedBy { it.episodeNumber }
                            .firstOrNull { it.episodeNumber > targetEpisode }
                        val nextS = if (nextEpInSeason != null) targetSeason else targetSeason
                        val nextE = nextEpInSeason?.episodeNumber ?: (targetEpisode + 1)
                        repository.savePlaybackResume(
                            PlaybackResume(
                                tmdbId = targetTmdbId,
                                seasonNumber = nextS,
                                episodeNumber = nextE,
                                positionMs = 0L,
                                durationMs = 0L,
                                updatedAt = now
                            )
                        )
                    }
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
                val safeTitle = targetTitle.ifBlank {
                    if (normalizedType == "tv") "Series #$targetTmdbId" else "Movie #$targetTmdbId"
                }
                repository.saveWatchHistory(
                    WatchHistory(
                        tmdbId = targetTmdbId,
                        title = safeTitle,
                        posterPath = targetPosterUrl,
                        mediaType = normalizedType,
                        lastWatchedTime = now,
                        isFinished = historyFinished
                    )
                )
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

    fun advanceToNextProvider(fromPlaybackFailure: Boolean = false, failedPositionMs: Long = 0L) {
        val currentServerId = _activeStream.value?.serverId
        if (currentServerId != null) {
            failedServerIds.add(currentServerId)
            lastAppContext?.let {
                ProviderHealthTracker.recordFailure(it, currentServerId, "PLAYBACK_ERROR")
            }
        }
        if (failedPositionMs > 0L) {
            pendingResumePosition = failedPositionMs
        }
        AppLogger.player("⏭️ Advancing to next streaming provider (fromPlaybackFailure=$fromPlaybackFailure, failedCount=${failedServerIds.size})...")
        val fallbackUrl = availableEmbedServers.firstOrNull()?.embedUrl ?: lastDefaultEmbedUrl
        _uiState.value = PlayerUiState.Sniffing(
            title = mediaTitle,
            subtitleInfo = subtitleInfo,
            serverName = "Switching Provider",
            statusMessage = "Switching to next working server...",
            fallbackEmbedUrl = fallbackUrl
        )
        val extractor = streamExtractor
        if (extractor != null) {
            extractor.advanceToNextCandidate(forceAfterPlaybackFailure = fromPlaybackFailure)
        } else {
            val ctx = lastAppContext
            val candidates = lastCandidates
            if (ctx != null && candidates.isNotEmpty() && failedServerIds.size < candidates.size) {
                val resumeMs = if (failedPositionMs > 0L) failedPositionMs else pendingResumePosition
                val newExtractor = createExtractor(ctx, lastIsTv, fallbackUrl, resumeMs)
                streamExtractor = newExtractor
                newExtractor.startExtractionWithCandidates(
                    candidates = candidates,
                    startIndex = 0,
                    excludedServerIds = failedServerIds
                )
            } else {
                _uiState.value = PlayerUiState.Error(
                    title = mediaTitle,
                    message = "All servers failed for this title. Please retry later.",
                    canRetry = true,
                    fallbackEmbedUrl = fallbackUrl
                )
            }
        }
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
        thumbnailDownloadJob?.cancel()
        thumbnailDownloadJob = null
        skipSegmentFetchJob?.cancel()
        skipSegmentFetchJob = null
        _extractorWebView.value = null
        streamExtractor?.release()
        streamExtractor = null
        _activeStream.value = null
        _availableStreams.value = emptyList()
        _subtitles.value = emptyList()
        _externalSubtitles.value = emptyList()
        _activeExternalSubtitleUrl.value = null
        _activeSubtitleCues.value = emptyList()
        _thumbnailCues.value = emptyList()
        _skipSegments.value = emptyList()
        _subtitleToast.value = null
        _isSubtitleDownloading.value = false
        userManuallySelectedSubtitle = false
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
