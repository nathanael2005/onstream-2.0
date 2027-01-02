package com.nate.tv.presentation.player

import android.app.Activity
import android.net.Uri
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.text.style.TextAlign
import com.nate.core.data.player.SubtitleParser
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import com.nate.core.domain.model.SubtitleLink
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.datasource.cache.CacheDataSource
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.view.Surface
import android.view.SurfaceView
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.nate.core.data.player.MediaCacheHolder
import com.nate.core.data.player.SkipSegmentFetcher
import com.nate.core.data.player.SkipSegmentType
import com.nate.core.data.player.StreamCache
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.core.common.AppLogger
import com.nate.core.common.theme.ThemeTokens
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.theme.LocalAccentPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Production-Ready 100% Native Media3/ExoPlayer Screen.
 *
 * Fully integrated with:
 * - Ripple-free screen touch toggle & D-Pad navigation
 * - Immersive edge-to-edge fullscreen (WindowInsetsControllerCompat)
 * - Complete ExoPlayer lifecycle disposal
 * - Jitter-free timeline scrubber
 * - Hardware track compatibility filtering (isTrackSupported)
 * - Exact TrackSelectionOverrides for Subtitles and Audio
 * - Dynamic AspectRatio in AndroidView.update (Fit/Fill/Zoom)
 * - Clamped seeking and auto-next TV episodes
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    tmdbId: String,
    mediaType: String,
    season: Int?,
    episode: Int?,
    forceStartFromBeginning: Boolean = false,
    onNavigateToEpisode: ((season: Int, episode: Int) -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()

    val availableStreams by viewModel.availableStreams.collectAsState()
    val availableEpisodes by viewModel.availableEpisodes.collectAsState()
    val isTvMedia by viewModel.isTvMedia.collectAsState()
    val playbackSpeed by viewModel.playbackSpeed.collectAsState()
    val aspectRatioMode by viewModel.aspectRatioMode.collectAsState()
    val subtitleDelayMs by viewModel.subtitleDelayMs.collectAsState()
    val externalSubtitles by viewModel.externalSubtitles.collectAsState()
    val activeExternalSubtitleUrl by viewModel.activeExternalSubtitleUrl.collectAsState()
    val activeSubtitleCues by viewModel.activeSubtitleCues.collectAsState()
    val thumbnailCues by viewModel.thumbnailCues.collectAsState()
    val skipSegments by viewModel.skipSegments.collectAsState()
    val subtitlesEnabled by viewModel.subtitlesEnabled.collectAsState()
    val subtitleToast by viewModel.subtitleToast.collectAsState()
    val isSubtitleDownloading by viewModel.isSubtitleDownloading.collectAsState()
    val playerSettings by viewModel.playerSettings.collectAsState()
    val extractorWebView by viewModel.extractorWebView.collectAsState()
    val palette = LocalAccentPalette.current

    var activeEmbeddedTrack by remember(tmdbId, season, episode) { mutableStateOf<SubtitleTrack?>(null) }

    // Auto-dismiss subtitle status toast after 3.5 seconds
    LaunchedEffect(subtitleToast?.id) {
        if (subtitleToast != null) {
            delay(3500L)
            viewModel.clearSubtitleToast()
        }
    }

    var showWebInspector by remember { mutableStateOf(false) }
    var showNerdStats by remember { mutableStateOf(false) }
    var sleepTimerOptionIndex by remember { mutableIntStateOf(0) } // 0=Off, 1=30m, 2=60m, 3=90m, 4=End of Ep
    val sleepTimerOptions = remember { listOf("Off", "30 min", "60 min", "90 min", "End of Episode") }
    var sleepTimerDeadlineMs by remember { mutableLongStateOf(0L) }
    var upNextDismissedForEp by remember(tmdbId, season, episode) { mutableStateOf(false) }
    var dismissedSkipKeys by remember(tmdbId, season, episode) { mutableStateOf(setOf<String>()) }
    var autoSkippedKeys by remember(tmdbId, season, episode) { mutableStateOf(setOf<String>()) }
    var videoResolutionLabel by remember(tmdbId, season, episode) { mutableStateOf("") }
    var videoCodecLabel by remember(tmdbId, season, episode) { mutableStateOf("") }
    var videoFps by remember(tmdbId, season, episode) { mutableStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isPlayingState by remember { mutableStateOf(true) }
    var isBufferingState by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var seekStreakMs by remember { mutableLongStateOf(0L) }
    var lastSeekClickTime by remember { mutableLongStateOf(0L) }
    var pendingSeekTargetMs by remember { mutableLongStateOf(-1L) }
    var userActivityTrigger by remember { mutableIntStateOf(0) }

    // Dynamic Track Lists extracted from active stream
    var dynamicSubtitles by remember { mutableStateOf<List<SubtitleTrack>>(emptyList()) }
    var dynamicAudioTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var dynamicVideoTracks by remember { mutableStateOf<List<VideoQualityTrack>>(emptyList()) }

    // Dialog Visibility States
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var showEpisodesDialog by remember { mutableStateOf(false) }
    var currentQuality by remember(playerSettings.preferredQuality) {
        mutableStateOf(playerSettings.preferredQuality)
    }

    val isAnyDialogOpen = showSettingsDialog || showQualityDialog || showSubtitleDialog ||
            showAudioDialog || showServerDialog || showEpisodesDialog

    val rootFocusRequester = remember { FocusRequester() }
    val controlsFocusRequester = remember { FocusRequester() }

    // Single deterministic, state-aware Back handler for the entire PlayerScreen:
    // 1. Web inspector open -> close inspector
    // 2. Any player dialog open -> close dialog
    // 3. Ready playback with controls visible -> hide controls only (video keeps playing)
    // 4. Controls hidden (or non-Ready states like Loading/Error/WebView) -> exit player immediately
    val isInReadyPlayback = uiState is PlayerUiState.Ready
    BackHandler(enabled = true) {
        when {
            showWebInspector -> {
                showWebInspector = false
            }
            isAnyDialogOpen -> {
                showSettingsDialog = false
                showQualityDialog = false
                showSubtitleDialog = false
                showAudioDialog = false
                showServerDialog = false
                showEpisodesDialog = false
            }
            isInReadyPlayback && showControls -> {
                showControls = false
            }
            else -> {
                onBack()
            }
        }
    }

    // 1. Immersive Fullscreen Mode & Screen Keep-Awake
    val activity = context as? Activity
    DisposableEffect(Unit) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val insetsController = if (window != null) WindowCompat.getInsetsController(window, window.decorView) else null
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
    }

    // 2. Lifecycle Cleanup on Exit / Media Switch
    DisposableEffect(tmdbId, mediaType, season, episode, forceStartFromBeginning) {
        onDispose {
            viewModel.resetPlayer()
        }
    }

    // 3. Load media on first compose / key change
    LaunchedEffect(tmdbId, mediaType, season, episode, forceStartFromBeginning) {
        viewModel.loadMedia(
            tmdbId = tmdbId,
            type = mediaType,
            season = season,
            episode = episode,
            context = context,
            forceStartFromBeginning = forceStartFromBeginning
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 0. Active Hidden/Visible Surface for Headless Extractor WebView
        // Keeps Chromium alive on Android TV Leanback so DOM timers, requestAnimationFrame & network run
        // Rendered at full 1080p (fillMaxSize) so HTML5 players and responsive scripts initialize correctly.
        extractorWebView?.let { wv ->
            AndroidView(
                factory = { ctx ->
                    try {
                        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                        wv.isFocusable = showWebInspector
                        wv.isFocusableInTouchMode = showWebInspector
                        wv.isEnabled = showWebInspector
                        wv.isClickable = showWebInspector
                        wv.visibility = if (showWebInspector) android.view.View.VISIBLE else android.view.View.GONE
                        wv.setOnTouchListener { _, _ -> !showWebInspector }
                        if (!showWebInspector) wv.clearFocus()
                        wv
                    } catch (_: Exception) {
                        android.view.View(ctx)
                    }
                },
                update = { view ->
                    try {
                        view.isFocusable = showWebInspector
                        view.isFocusableInTouchMode = showWebInspector
                        view.isEnabled = showWebInspector
                        view.isClickable = showWebInspector
                        view.visibility = if (showWebInspector) android.view.View.VISIBLE else android.view.View.GONE
                        view.setOnTouchListener { _, _ -> !showWebInspector }
                        if (!showWebInspector) view.clearFocus()
                    } catch (_: Exception) {}
                },
                onRelease = { view ->
                    try {
                        view.setOnTouchListener(null)
                        view.clearFocus()
                        (view.parent as? android.view.ViewGroup)?.removeView(view)
                    } catch (_: Exception) {}
                },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (showWebInspector) 1.0f else 0f)
                    .focusProperties { canFocus = showWebInspector }
            )
        }

        when (val state = uiState) {
            // ── 0. Idle State: Player Shell with Nati Loader ─────────────────────────
            is PlayerUiState.Idle -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    TvCircularProgressIndicator(
                        color = palette.accent,
                        modifier = Modifier.size(64.dp)
                    )
                }
            }

            // ── 1. Sniffing State: Open Player UI directly (00:00 / 00:00 + Nati Loader) ──
            is PlayerUiState.Sniffing -> {
                if (showWebInspector) {
                    // Floating Inspector HUD at bottom of screen
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xEE0B1120))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Web Inspector Active",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            Button(
                                onClick = { showWebInspector = false },
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFF3B82F6),
                                    focusedContainerColor = palette.accent
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("Hide Inspector", fontSize = 12.sp, color = Color.White)
                            }

                            Button(
                                onClick = { viewModel.skipCurrentServer() },
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFF1E293B),
                                    focusedContainerColor = palette.accent
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("Skip Server", fontSize = 12.sp, color = Color.White)
                            }

                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFF1E293B),
                                    focusedContainerColor = Color(0xFFDC2626)
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("Cancel", fontSize = 12.sp, color = Color.White)
                            }
                        }
                    }
                } else {
                    val loadingFocus = remember { FocusRequester() }
                    LaunchedEffect(Unit) {
                        try {
                            loadingFocus.requestFocus()
                        } catch (_: Exception) {}
                    }

                    val loadingActions = remember(onBack) {
                        PlaybackActions(
                            onPlayPause = {},
                            onSeekForward = {},
                            onSeekBackward = {},
                            onOpenSettings = { showSettingsDialog = true },
                            onOpenServerSelector = { showServerDialog = true },
                            onOpenSubtitles = { showSubtitleDialog = true },
                            onOpenAudioTracks = {},
                            onOpenQuality = { showQualityDialog = true },
                            onOpenEpisodesSheet = { showEpisodesDialog = true },
                            onNextEpisode = { viewModel.loadNextEpisode(context) },
                            onToggleAspectRatio = { viewModel.toggleAspectRatio() },
                            onToggleSpeed = { viewModel.togglePlaybackSpeed() },
                            onCancelCountdown = {},
                            onBack = onBack
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        TvCircularProgressIndicator(
                            color = palette.accent,
                            modifier = Modifier
                                .size(64.dp)
                                .align(Alignment.Center)
                        )

                        PlayerControls(
                            title = state.title,
                            subtitleInfo = state.subtitleInfo,
                            posterUrl = viewModel.posterUrl,
                            positionMs = 0L,
                            durationMs = 0L,
                            isPlaying = false,
                            isTvMedia = isTvMedia,
                            hasEpisodes = availableEpisodes.isNotEmpty(),
                            seekFeedback = null,
                            actions = loadingActions,
                            onScrubBy = {},
                            onInteraction = {},
                            controlsFocusRequester = loadingFocus
                        )

                        if (showSettingsDialog) {
                            SettingsDialog(
                                playbackSpeed = playbackSpeed,
                                aspectRatioMode = aspectRatioMode,
                                playerSettings = playerSettings,
                                onOpenServerSelector = { showServerDialog = true },
                                onOpenQuality = { showQualityDialog = true },
                                onOpenAudioTracks = {},
                                onToggleSpeed = { viewModel.togglePlaybackSpeed() },
                                onToggleAspectRatio = { viewModel.toggleAspectRatio() },
                                onCycleAudioMode = { viewModel.cycleAudioMode() },
                                onToggleFrameRateMatch = { viewModel.toggleFrameRateMatch() },
                                onToggleShowClock = { viewModel.toggleShowClockInPlayer() },
                                onToggleNerdStats = { showNerdStats = !showNerdStats },
                                onToggleAutoSubtitles = { viewModel.toggleAutoEnableSubtitles() },
                                onCycleSubtitleColor = { viewModel.cycleSubtitleColor() },
                                onCycleSubtitleSize = { viewModel.cycleSubtitleSize() },
                                onCycleSubtitlePosition = { viewModel.cycleSubtitlePosition() },
                                onCycleSubtitleOpacity = { viewModel.cycleSubtitleOpacity() },
                                onDismiss = { showSettingsDialog = false }
                            )
                        }

                        if (showServerDialog) {
                            ServerSelectorDialog(
                                embedServers = viewModel.availableEmbedServers,
                                extractedStreams = availableStreams,
                                activeServerId = null,
                                onSelectServer = { server ->
                                    viewModel.selectServerOption(server, context, 0L)
                                    showServerDialog = false
                                },
                                onDismiss = { showServerDialog = false }
                            )
                        }

                        if (showQualityDialog) {
                            QualityDialog(
                                currentQuality = currentQuality,
                                onSelectQuality = { quality ->
                                    currentQuality = quality
                                    showQualityDialog = false
                                },
                                onDismiss = { showQualityDialog = false }
                            )
                        }

                        if (showSubtitleDialog) {
                            SubtitleSelectorDialog(
                                subtitlesEnabled = subtitlesEnabled,
                                externalSubtitles = externalSubtitles,
                                activeExternalSubtitleUrl = activeExternalSubtitleUrl,
                                embeddedSubtitles = emptyList(),
                                subtitleDelayMs = subtitleDelayMs,
                                onDisableSubtitles = {
                                    activeEmbeddedTrack = null
                                    viewModel.disableSubtitles()
                                    showSubtitleDialog = false
                                },
                                onSelectExternal = { sub ->
                                    activeEmbeddedTrack = null
                                    viewModel.selectExternalSubtitle(sub)
                                    showSubtitleDialog = false
                                },
                                onSelectEmbedded = { showSubtitleDialog = false },
                                onAdjustDelay = { delta -> viewModel.adjustSubtitleDelay(delta) },
                                onResetDelay = { viewModel.resetSubtitleDelay() },
                                onDismiss = { showSubtitleDialog = false },
                                activeEmbeddedTrackId = activeEmbeddedTrack?.let { "${it.id}_${it.trackIndex}" },
                                isDownloading = isSubtitleDownloading
                            )
                        }

                        if (showEpisodesDialog && isTvMedia && availableEpisodes.isNotEmpty()) {
                            EpisodesSheetDialog(
                                episodes = availableEpisodes,
                                currentEpisodeNumber = viewModel.episode ?: episode,
                                onSelectEpisode = { selectedEp ->
                                    viewModel.loadMedia(viewModel.tmdbId.ifBlank { tmdbId }, viewModel.mediaType.ifBlank { mediaType }, viewModel.season ?: season, selectedEp.episodeNumber, context)
                                    showEpisodesDialog = false
                                },
                                onDismiss = { showEpisodesDialog = false }
                            )
                        }
                    }
                }
            }

            // ── 2. Ready State: 100% Native Media3/ExoPlayer Playback ────────────────
            is PlayerUiState.Ready -> {
                val readyState = state

                val okHttpClient = remember(readyState.activeStream.url) {
                    val staticpRegex = Regex(
                        "/staticp/([0-9a-f]{32})/[0-9a-f]{32}/[A-Za-z0-9_-]{22}-([0-9a-f]{1,10})\\.jpg(?:$|\\?|#)",
                        RegexOption.IGNORE_CASE
                    )

                    // Reuse shared Hilt OkHttp pool + CachedHybridDns with STRICT default TLS!
                    // (Eliminates rebuilding OkHttp/DoH per stream and fixes trustAllCerts vulnerability)
                    viewModel.sharedBaseClient.newBuilder()
                        .connectTimeout(12, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .followRedirects(true)
                        .followSslRedirects(true)
                        .addInterceptor { chain ->
                            val request = chain.request()
                            val url = request.url.toString()
                            val lower = url.lowercase()

                            // Serve already-validated manifest from StreamCache to skip duplicate HTTP download!
                            val cachedManifest = StreamCache.consumeManifest(url)
                            if (cachedManifest != null) {
                                val (bodyText, contentType) = cachedManifest
                                return@addInterceptor okhttp3.Response.Builder()
                                    .request(request)
                                    .protocol(okhttp3.Protocol.HTTP_1_1)
                                    .code(200)
                                    .message("OK (StreamCache)")
                                    .body(
                                        okhttp3.ResponseBody.create(
                                            contentType.toMediaTypeOrNull(),
                                            bodyText
                                        )
                                    )
                                    .build()
                            }

                            // Strip restrictive Referer/Origin headers on subtitle files (avoids CloudFront 403)
                            val effectiveReq = if (lower.contains(".srt") || lower.contains(".vtt") || lower.contains("subtitle") || lower.contains("/captions/")) {
                                request.newBuilder()
                                    .removeHeader("Referer")
                                    .removeHeader("referer")
                                    .removeHeader("Origin")
                                    .removeHeader("origin")
                                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                                    .build()
                            } else {
                                request
                            }

                            val response = chain.proceed(effectiveReq)

                            // Strip JPEG photo prefix off VidSrc /plp/ (/staticp/*.jpg) MPEG-TS segments if reached directly
                            val match = staticpRegex.find(url)
                            val body = response.body
                            val rangeHeader = effectiveReq.header("Range")
                            val isStartRange = rangeHeader == null || rangeHeader.startsWith("bytes=0-")
                            if (match != null && response.isSuccessful && body != null && isStartRange) {
                                val cut = try {
                                    match.groupValues[2].toLong(16) - match.groupValues[1].substring(0, 7).toLong(16)
                                } catch (_: Exception) {
                                    0L
                                }
                                if (cut in 1 until 50_000_000L) {
                                    val source = body.source()
                                    source.skip(cut)
                                    val newLen = (body.contentLength() - cut).let { if (it > 0) it else -1L }
                                    return@addInterceptor response.newBuilder()
                                        .body(source.asResponseBody("video/mp2t".toMediaTypeOrNull(), newLen))
                                        .build()
                                }
                            }
                            response
                        }
                        .build()
                }

                val exoPlayer = remember(readyState.activeStream.url) {
                    val headers = readyState.activeStream.headers ?: emptyMap()
                    val userAgent = headers["User-Agent"] ?: headers["user-agent"]
                        ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

                    val okHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
                        .setUserAgent(userAgent)

                    if (headers.isNotEmpty()) {
                        okHttpDataSourceFactory.setDefaultRequestProperties(headers)
                    }

                    val simpleCache = MediaCacheHolder.getCache(context)
                    val upstreamFactory = DefaultDataSource.Factory(context, okHttpDataSourceFactory)
                    val mediaDataSourceFactory = if (simpleCache != null) {
                        CacheDataSource.Factory()
                            .setCache(simpleCache)
                            .setUpstreamDataSourceFactory(upstreamFactory)
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    } else {
                        upstreamFactory
                    }

                    val isHls = readyState.activeStream.url.contains(".m3u8", ignoreCase = true) ||
                        readyState.activeStream.format.equals("hls", ignoreCase = true) ||
                        Regex("/pl[aip]?/[A-Za-z0-9_-]{30,180}").containsMatchIn(readyState.activeStream.url)
                    val mediaSourceFactory = if (isHls) {
                        HlsMediaSource.Factory(mediaDataSourceFactory)
                            .setAllowChunklessPreparation(true) // Faster HLS first-frame startup!
                    } else {
                        DefaultMediaSourceFactory(mediaDataSourceFactory)
                    }

                    // Tuned for instant 1s first-frame start while staying safe on 1GB RAM Android TV
                    val loadControl = DefaultLoadControl.Builder()
                        .setBufferDurationsMs(12000, 30000, 1000, 2500)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .setBackBuffer(5000, true)
                        .build()

                    val bandwidthMeter = DefaultBandwidthMeter.Builder(context)
                        .setInitialBitrateEstimate(viewModel.networkMonitor.estimatedInitialBitrateBps())
                        .build()

                    val trackSelector = DefaultTrackSelector(context).apply {
                        setParameters(
                            buildUponParameters()
                                .clearVideoSizeConstraints()
                                .setForceHighestSupportedBitrate(true)
                                .setExceedVideoConstraintsIfNecessary(false)
                                .setExceedRendererCapabilitiesIfNecessary(false)
                                .setMaxAudioBitrate(Int.MAX_VALUE)
                                .setMaxAudioChannelCount(8)
                                .setPreferredAudioLanguage("en")
                        )
                    }

                    val renderersFactory = DefaultRenderersFactory(context)
                        .setEnableDecoderFallback(true)

                    val audioAttributes = AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build()

                    ExoPlayer.Builder(context, renderersFactory)
                        .setMediaSourceFactory(mediaSourceFactory)
                        .setTrackSelector(trackSelector)
                        .setBandwidthMeter(bandwidthMeter)
                        .setLoadControl(loadControl)
                        .setAudioAttributes(audioAttributes, true)
                        .setHandleAudioBecomingNoisy(true)
                        .setSeekBackIncrementMs(10000)
                        .setSeekForwardIncrementMs(10000)
                        .build()
                }

                // MediaSession for Bluetooth headsets, lock-screen, and TV remotes
                val mediaSession = remember(exoPlayer) {
                    try {
                        MediaSession.Builder(context, exoPlayer).build()
                    } catch (_: Exception) {
                        null
                    }
                }

                // Adaptive Audio Mastering (Cinema / Dialogue Boost / Night Mode)
                // Uses DynamicsProcessing on API 28+ with graceful LoudnessEnhancer fallback.
                DisposableEffect(exoPlayer, playerSettings.audioMode) {
                    var enhancer: LoudnessEnhancer? = null
                    var dynamics: DynamicsProcessing? = null
                    try {
                        val sessionId = exoPlayer.audioSessionId
                        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
                            when (playerSettings.audioMode) {
                                "Cinema" -> {
                                    // Clean flat cinema passthrough (no dynamic boost)
                                }
                                "Night Mode" -> {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                        val cfg = DynamicsProcessing.Config.Builder(
                                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                                            1, true, 0, true, 2, false, 0, true
                                        ).build()
                                        dynamics = DynamicsProcessing(0, sessionId, cfg).apply {
                                            setInputGainAllChannelsTo(2.0f)
                                            enabled = true
                                        }
                                    } else {
                                        enhancer = LoudnessEnhancer(sessionId).apply {
                                            setTargetGain(250)
                                            enabled = true
                                        }
                                    }
                                }
                                else -> { // "Dialogue Boost"
                                    enhancer = LoudnessEnhancer(sessionId).apply {
                                        setTargetGain(450)
                                        enabled = true
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    onDispose {
                        try { dynamics?.release() } catch (_: Exception) {}
                        try { enhancer?.release() } catch (_: Exception) {}
                    }
                }

                DisposableEffect(mediaSession) {
                    onDispose {
                        mediaSession?.release()
                    }
                }

                // Hardware Lifecycle Observer: Pause on background, resume on foreground
                // Capture episode identity per player instance so switching episodes never overwrites the next episode's resume
                DisposableEffect(lifecycleOwner, exoPlayer) {
                    val capturedTmdbId = viewModel.tmdbId
                    val capturedSeason = viewModel.season ?: 0
                    val capturedEpisode = viewModel.episode ?: 0
                    val capturedTitle = viewModel.mediaTitle
                    val capturedPoster = viewModel.posterUrl
                    val capturedType = viewModel.mediaType
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                            exoPlayer.pause()
                            val pos = exoPlayer.currentPosition
                            val dur = exoPlayer.duration
                            if (pos >= 5000L) {
                                viewModel.saveResume(pos, dur, capturedTmdbId, capturedSeason, capturedEpisode, capturedTitle, capturedPoster, capturedType)
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        val pos = exoPlayer.currentPosition
                        val dur = exoPlayer.duration
                        if (pos >= 5000L) {
                            viewModel.saveResume(pos, dur, capturedTmdbId, capturedSeason, capturedEpisode, capturedTitle, capturedPoster, capturedType)
                        }
                        exoPlayer.stop()
                        exoPlayer.clearMediaItems()
                        exoPlayer.release()
                    }
                }

                // End-of-Stream Guard (initial resume position is now passed directly to setMediaItem)
                var hasTriggeredEnded by remember(readyState.activeStream.url) { mutableStateOf(false) }

                // Player Listener & Dynamic Track Extraction
                DisposableEffect(exoPlayer) {
                    val listener = object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            isPlayingState = isPlaying
                            viewModel.updatePlaying(isPlaying)
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            val buffering = playbackState == Player.STATE_BUFFERING
                            isBufferingState = buffering
                            viewModel.updateBuffering(buffering)

                            if (playbackState == Player.STATE_READY) {
                                val dur = exoPlayer.duration.coerceAtLeast(0)
                                durationMs = dur
                                viewModel.updateDuration(dur)
                            }

                            // Auto-advance to next episode once when video completes (and keep show in Continue Watching)
                            if (playbackState == Player.STATE_ENDED && !hasTriggeredEnded) {
                                hasTriggeredEnded = true
                                val finalDur = exoPlayer.duration.coerceAtLeast(0L)
                                if (finalDur > 0L) {
                                    viewModel.saveResume(finalDur, finalDur)
                                }
                                viewModel.loadNextEpisode(context, onNavigateToEpisode)
                            }
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                videoResolutionLabel = "${videoSize.width}×${videoSize.height}"
                            }
                        }

                        override fun onTracksChanged(tracks: Tracks) {
                            val subTracks = mutableListOf<SubtitleTrack>()
                            val audTracks = mutableListOf<AudioTrack>()
                            val vidTracks = mutableListOf<VideoQualityTrack>()

                            for (group in tracks.groups) {
                                val type = group.type
                                for (i in 0 until group.length) {
                                    // Text tracks are software-rendered, exempt from hardware decoder support check
                                    if (type != C.TRACK_TYPE_TEXT && !group.isTrackSupported(i)) continue

                                    val format = group.getTrackFormat(i)
                                    val isSelected = group.isTrackSelected(i)
                                    if (type == C.TRACK_TYPE_VIDEO && isSelected) {
                                        if (format.frameRate > 0f) videoFps = format.frameRate
                                        videoCodecLabel = format.sampleMimeType?.substringAfter("/")?.uppercase() ?: ""
                                    }

                                    if (type == C.TRACK_TYPE_TEXT) {
                                        val label = format.label ?: format.language ?: "Subtitle ${subTracks.size + 1}"
                                        subTracks.add(
                                            SubtitleTrack(
                                                id = format.language ?: "$i",
                                                label = label,
                                                lang = format.language ?: "und",
                                                isSelected = isSelected,
                                                trackGroup = group.mediaTrackGroup,
                                                trackIndex = i
                                            )
                                        )
                                    } else if (type == C.TRACK_TYPE_AUDIO) {
                                        val label = format.label ?: format.language ?: "Audio ${audTracks.size + 1}"
                                        val codecName = when (format.sampleMimeType) {
                                            MimeTypes.AUDIO_AAC -> "AAC"
                                            MimeTypes.AUDIO_AC3 -> "AC3"
                                            MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "EAC3"
                                            MimeTypes.AUDIO_DTS -> "DTS"
                                            MimeTypes.AUDIO_OPUS -> "Opus"
                                            else -> ""
                                        }
                                        val chLabel = when (format.channelCount) {
                                            1 -> "Mono"
                                            2 -> "2.0"
                                            6 -> "5.1"
                                            8 -> "7.1"
                                            else -> if (format.channelCount > 0) "${format.channelCount}ch" else ""
                                        }
                                        val kbps = if (format.bitrate > 0) "${format.bitrate / 1000} kbps" else ""
                                        val detail = listOf(codecName, chLabel, kbps).filter { it.isNotBlank() }.joinToString(" • ")
                                        audTracks.add(
                                            AudioTrack(
                                                index = i,
                                                label = label,
                                                language = format.language ?: "und",
                                                isSelected = isSelected,
                                                trackGroup = group.mediaTrackGroup,
                                                trackIndex = i,
                                                detail = detail.ifBlank { null }
                                            )
                                        )
                                    } else if (type == C.TRACK_TYPE_VIDEO && format.height > 0) {
                                        val tierLabel = when {
                                            format.height >= 2000 || format.width >= 3600 -> "4K UHD"
                                            format.height >= 1000 || format.width >= 1800 -> "1080p FHD"
                                            format.height >= 700 || format.width >= 1200 -> "720p HD"
                                            format.height >= 450 || format.width >= 800 -> "480p SD"
                                            else -> "${format.height}p"
                                        }
                                        val mbps = if (format.bitrate > 0) {
                                            String.format("%.1f Mbps", format.bitrate / 1_000_000f)
                                        } else null
                                        val desc = listOf("${format.width}×${format.height}", mbps)
                                            .filterNotNull()
                                            .joinToString(" • ")
                                        vidTracks.add(
                                            VideoQualityTrack(
                                                label = tierLabel,
                                                description = desc,
                                                width = format.width,
                                                height = format.height,
                                                bitrateBps = format.bitrate,
                                                isSelected = isSelected,
                                                trackGroup = group.mediaTrackGroup,
                                                trackIndex = i
                                            )
                                        )
                                    }
                                }
                            }

                            dynamicSubtitles = subTracks
                            dynamicAudioTracks = audTracks.sortedByDescending { it.isSelected }
                            dynamicVideoTracks = vidTracks
                                .sortedWith(compareByDescending<VideoQualityTrack> { it.height }.thenByDescending { it.bitrateBps })
                                .distinctBy { "${it.height}_${it.bitrateBps / 100_000}" }
                            applyQualityLock(exoPlayer, currentQuality)
                            AppLogger.player("Tracks updated: ${subTracks.size} subtitles, ${audTracks.size} audio, ${dynamicVideoTracks.size} video variants")
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            AppLogger.error("ExoPlayer playback error: ${error.message}", error)
                            val currentPos = exoPlayer.currentPosition
                            AppLogger.player("⚠️ Stream failed (${error.message}) at ${currentPos}ms. Invalidating cache & auto-switching server...")
                            viewModel.invalidateCachedStream()
                            val next = viewModel.moveToNextStream()
                            if (next == null) {
                                viewModel.advanceToNextProvider(
                                    fromPlaybackFailure = true,
                                    failedPositionMs = currentPos.coerceAtLeast(0L)
                                )
                            }
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose {
                        exoPlayer.removeListener(listener)
                    }
                }

                // Load and Prepare Stream with Subtitle Configurations
                LaunchedEffect(readyState.activeStream) {
                    val stream = readyState.activeStream
                    val mimeType = when {
                        stream.url.contains(".m3u8", ignoreCase = true) ||
                            stream.format.equals("hls", ignoreCase = true) ||
                            Regex("/pl[aip]?/[A-Za-z0-9_-]{30,180}").containsMatchIn(stream.url) -> MimeTypes.APPLICATION_M3U8
                        stream.url.contains(".mpd", ignoreCase = true) || stream.format.equals("dash", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
                        stream.url.contains(".mp4", ignoreCase = true) -> MimeTypes.VIDEO_MP4
                        else -> null
                    }

                    // Attach sidecar subtitles
                    val subtitleConfigs = stream.subtitles.map { sub ->
                        val lower = sub.url.lowercase()
                        val isSrt = sub.format.equals("SRT", ignoreCase = true) || lower.contains(".srt")
                        val subMime = if (isSrt) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT

                        MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                            .setMimeType(subMime)
                            .setLanguage(sub.lang)
                            .setLabel(sub.label)
                            .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                    }

                    val mediaItem = MediaItem.Builder()
                        .setUri(stream.url)
                        .apply { if (mimeType != null) setMimeType(mimeType) }
                        .setSubtitleConfigurations(subtitleConfigs)
                        .build()

                    val startPosMs = readyState.initialPositionMs.takeIf { it > 5000L } ?: C.TIME_UNSET
                    if (startPosMs != C.TIME_UNSET) {
                        AppLogger.player("Starting playback at saved resume position: ${startPosMs}ms")
                        exoPlayer.setMediaItem(mediaItem, startPosMs)
                    } else {
                        exoPlayer.setMediaItem(mediaItem)
                    }
                    exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)

                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }

                LaunchedEffect(playbackSpeed) {
                    exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
                }

                // Single source of truth for ExoPlayer native text track selection:
                // - External overlay active or subtitles OFF -> disable & clear native text overrides
                // - Embedded track active -> enable native text and apply the chosen override
                LaunchedEffect(exoPlayer, subtitlesEnabled, activeExternalSubtitleUrl, activeEmbeddedTrack) {
                    val useNativeText = subtitlesEnabled && activeExternalSubtitleUrl == null
                    val builder = exoPlayer.trackSelectionParameters.buildUpon()
                    if (!useNativeText) {
                        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    } else {
                        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        val chosen = activeEmbeddedTrack
                        if (chosen != null) {
                            if (chosen.trackGroup != null && chosen.trackIndex != -1) {
                                builder.setOverrideForType(TrackSelectionOverride(chosen.trackGroup, chosen.trackIndex))
                            } else {
                                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setPreferredTextLanguage(chosen.lang)
                            }
                        }
                    }
                    exoPlayer.trackSelectionParameters = builder.build()
                }

                // 3. Smooth Timeline, Subtitle Sync, Sleep Timer & Periodic Resume Auto-Save
                LaunchedEffect(isPlayingState, isScrubbing, subtitlesEnabled, sleepTimerOptionIndex, sleepTimerDeadlineMs) {
                    var lastSaveMs = 0L
                    while (isActive && isPlayingState && !isScrubbing) {
                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val dur = exoPlayer.duration.coerceAtLeast(0L)
                        if (pendingSeekTargetMs < 0L) {
                            currentPositionMs = pos
                        }
                        if (dur > 0L) {
                            durationMs = dur
                        }
                        val now = System.currentTimeMillis()
                        if (sleepTimerDeadlineMs > 0L && now >= sleepTimerDeadlineMs) {
                            exoPlayer.pause()
                            sleepTimerOptionIndex = 0
                            sleepTimerDeadlineMs = 0L
                            android.widget.Toast.makeText(context, "Sleep timer finished — playback paused", android.widget.Toast.LENGTH_LONG).show()
                        } else if (sleepTimerOptionIndex == 4 && dur > 10_000L && pos >= dur - 2_000L) {
                            exoPlayer.pause()
                            sleepTimerOptionIndex = 0
                            sleepTimerDeadlineMs = 0L
                            android.widget.Toast.makeText(context, "Sleep timer: paused at end of episode", android.widget.Toast.LENGTH_LONG).show()
                        }
                        if (pos > 5000L && now - lastSaveMs >= 15_000L) {
                            lastSaveMs = now
                            viewModel.saveResume(pos, dur)
                        }
                        delay(if (subtitlesEnabled) 150L else 400L)
                    }
                }

                // 4. Auto-hide controls timeout (4s)
                LaunchedEffect(showControls, userActivityTrigger, isPlayingState, isAnyDialogOpen) {
                    if (showControls && !isAnyDialogOpen && isPlayingState) {
                        delay(4000L)
                        showControls = false
                    }
                }

                // 4b. Reliable Focus Hand-off between Player Controls and Root Container on Android TV
                LaunchedEffect(showControls, isAnyDialogOpen) {
                    if (!showControls && !isAnyDialogOpen) {
                        // Wait for exit transition to detach child focus nodes, then anchor focus on root
                        delay(180L)
                        try {
                            rootFocusRequester.requestFocus()
                        } catch (_: Exception) {}
                        delay(180L)
                        try {
                            rootFocusRequester.requestFocus()
                        } catch (_: Exception) {}
                    } else if (showControls && !isAnyDialogOpen) {
                        delay(80L)
                        try {
                            controlsFocusRequester.requestFocus()
                        } catch (_: Exception) {}
                    }
                }

                LaunchedEffect(seekFeedback) {
                    if (seekFeedback != null) {
                        delay(1500L)
                        seekFeedback = null
                        seekStreakMs = 0L
                        pendingSeekTargetMs = -1L
                    }
                }

                fun performSeekBy(deltaMs: Long, labelPrefix: String? = null) {
                    val now = System.currentTimeMillis()
                    val prevSeekClickTime = lastSeekClickTime
                    if (now - prevSeekClickTime < 1400L &&
                        ((deltaMs > 0 && seekStreakMs >= 0) || (deltaMs < 0 && seekStreakMs <= 0))
                    ) {
                        seekStreakMs += deltaMs
                    } else {
                        seekStreakMs = deltaMs
                    }
                    lastSeekClickTime = now

                    val dur = exoPlayer.duration
                    val basePos = if (pendingSeekTargetMs >= 0L && now - prevSeekClickTime < 1400L) {
                        pendingSeekTargetMs
                    } else {
                        exoPlayer.currentPosition.coerceAtLeast(0L)
                    }
                    val target = if (dur > 0L) (basePos + deltaMs).coerceIn(0L, dur) else (basePos + deltaMs).coerceAtLeast(0L)
                    pendingSeekTargetMs = target
                    exoPlayer.seekTo(target)
                    currentPositionMs = target

                    val absSec = kotlin.math.abs(seekStreakMs) / 1000L
                    val formatted = if (absSec >= 60L) {
                        val m = absSec / 60L
                        val s = absSec % 60L
                        if (s == 0L) "${m}m" else "${m}m ${s}s"
                    } else "${absSec}s"
                    val dir = labelPrefix ?: if (deltaMs >= 0) "⏩ +" else "⏪ -"
                    seekFeedback = "$dir$formatted"
                }

                val playbackActions = remember(exoPlayer, onBack) {
                    PlaybackActions(
                        onPlayPause = {
                            userActivityTrigger++
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                        onSeekForward = {
                            userActivityTrigger++
                            performSeekBy(10_000L)
                        },
                        onSeekBackward = {
                            userActivityTrigger++
                            performSeekBy(-10_000L)
                        },
                        onOpenSettings = {
                            userActivityTrigger++
                            showSettingsDialog = true
                        },
                        onOpenServerSelector = {
                            userActivityTrigger++
                            showServerDialog = true
                        },
                        onOpenSubtitles = {
                            userActivityTrigger++
                            showSubtitleDialog = true
                        },
                        onOpenAudioTracks = {
                            userActivityTrigger++
                            showAudioDialog = true
                        },
                        onOpenQuality = {
                            userActivityTrigger++
                            showQualityDialog = true
                        },
                        onOpenEpisodesSheet = {
                            userActivityTrigger++
                            showEpisodesDialog = true
                        },
                        onNextEpisode = {
                            userActivityTrigger++
                            viewModel.loadNextEpisode(context, onNavigateToEpisode)
                        },
                        onToggleAspectRatio = {
                            userActivityTrigger++
                            viewModel.toggleAspectRatio()
                        },
                        onToggleSpeed = {
                            userActivityTrigger++
                            viewModel.togglePlaybackSpeed()
                        },
                        onCancelCountdown = {},
                        onBack = onBack
                    )
                }

                // 5. Root Screen Container with Touch Toggle & TV D-Pad navigation
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            userActivityTrigger++
                            showControls = !showControls
                        }
                        .focusRequester(rootFocusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                val keyCode = event.nativeKeyEvent.keyCode

                                // Never consume Back or reset the auto-hide timer — PlayerScreen's BackHandler owns Back.
                                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                                    return@onPreviewKeyEvent false
                                }

                                // Dedicated Remote Hardware Media Keys: seek continuously without locking out
                                when (keyCode) {
                                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                    KeyEvent.KEYCODE_MEDIA_PLAY,
                                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                        userActivityTrigger++
                                        playbackActions.onPlayPause()
                                        return@onPreviewKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                                        userActivityTrigger++
                                        performSeekBy(-10_000L)
                                        return@onPreviewKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                                        userActivityTrigger++
                                        performSeekBy(10_000L)
                                        return@onPreviewKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_INFO -> {
                                        showNerdStats = !showNerdStats
                                        return@onPreviewKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_CAPTIONS -> {
                                        if (subtitlesEnabled) viewModel.disableSubtitles() else viewModel.toggleAutoEnableSubtitles()
                                        return@onPreviewKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                                        if (isTvMedia) {
                                            viewModel.loadNextEpisode(context, onNavigateToEpisode)
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                                        if (isTvMedia) {
                                            viewModel.loadPreviousEpisode(context, onNavigateToEpisode)
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                                        if (!showControls && exoPlayer.duration > 0L) {
                                            val digit = keyCode - KeyEvent.KEYCODE_0
                                            val pct = digit / 10f
                                            val target = (exoPlayer.duration * pct).toLong()
                                            val delta = target - exoPlayer.currentPosition
                                            performSeekBy(delta, "⏩ ${digit * 10}% ")
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                }

                                // When controls are HIDDEN: Left/Right seek continuously without opening full overlay!
                                // If Skip Intro / Recap / Outro pill is visible, OK/ENTER skips immediately instead of just waking controls.
                                if (!showControls) {
                                    val visibleSkip = if (isTvMedia && !isAnyDialogOpen) {
                                        SkipSegmentFetcher.findActiveSegment(skipSegments, currentPositionMs, durationMs)
                                            ?.takeIf { "${it.type.name}_${it.startMs}" !in dismissedSkipKeys }
                                    } else null
                                    when (keyCode) {
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            performSeekBy(10_000L)
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            performSeekBy(-10_000L)
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_CENTER,
                                        KeyEvent.KEYCODE_ENTER -> {
                                            if (visibleSkip != null) {
                                                val key = "${visibleSkip.type.name}_${visibleSkip.startMs}"
                                                if (visibleSkip.type == SkipSegmentType.OUTRO) {
                                                    dismissedSkipKeys = dismissedSkipKeys + key
                                                    viewModel.loadNextEpisode(context, onNavigateToEpisode)
                                                } else {
                                                    exoPlayer.seekTo(visibleSkip.endMs)
                                                    currentPositionMs = visibleSkip.endMs
                                                    dismissedSkipKeys = dismissedSkipKeys + key
                                                    val msg = if (visibleSkip.type == SkipSegmentType.RECAP) "Skipped recap" else "Skipped intro"
                                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                userActivityTrigger++
                                                showControls = true
                                            }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_UP,
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            userActivityTrigger++
                                            showControls = true
                                            true
                                        }
                                        else -> false
                                    }
                                } else {
                                    userActivityTrigger++
                                    // Allow D-Pad events to flow cleanly to PlayerControls 2D focus grid & seekbar
                                    false
                                }
                            } else false
                        }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (!showControls) {
                                            performSeekBy(10_000L)
                                            true
                                        } else false
                                    }
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (!showControls) {
                                            performSeekBy(-10_000L)
                                            true
                                        } else false
                                    }
                                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                        if (showControls) {
                                            playbackActions.onPlayPause()
                                            true
                                        } else {
                                            userActivityTrigger++
                                            showControls = true
                                            true
                                        }
                                    }
                                    else -> false
                                }
                            } else false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Video Surface (Base of Z-Index)
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = false },
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                player = exoPlayer
                                keepScreenOn = true
                                isFocusable = false
                                isFocusableInTouchMode = false
                                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                resizeMode = when (aspectRatioMode) {
                                    "Fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    "Zoom" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            }
                        },
                        update = { playerView ->
                            playerView.isFocusable = false
                            playerView.isFocusableInTouchMode = false
                            playerView.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            playerView.resizeMode = when (aspectRatioMode) {
                                "Fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                "Zoom" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                            // Match Content Frame Rate (API 30+) eliminates 24fps->60Hz judder on Android TV!
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                                playerSettings.frameRateMatchEnabled &&
                                videoFps in 20f..65f
                            ) {
                                runCatching {
                                    (playerView.videoSurfaceView as? SurfaceView)?.holder?.surface?.setFrameRate(
                                        videoFps,
                                        Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                                    )
                                }
                            }
                        },
                        onRelease = { playerView ->
                            try {
                                playerView.keepScreenOn = false
                                playerView.player = null
                            } catch (_: Exception) {}
                        }
                    )

                    // Synced External Subtitle Overlay (Color / Size / Position / Opacity / Delay)
                    if (subtitlesEnabled && activeSubtitleCues.isNotEmpty()) {
                        val activeCueText = SubtitleParser.findActiveCueText(
                            activeSubtitleCues,
                            currentPositionMs - subtitleDelayMs
                        )
                        if (!activeCueText.isNullOrBlank()) {
                            val subColor = when (playerSettings.subtitleColor) {
                                "Yellow" -> Color(0xFFFFEA00)
                                "Cyan" -> Color(0xFF00E5FF)
                                "Green" -> Color(0xFF69F0AE)
                                else -> Color.White
                            }
                            val subSize = when (playerSettings.subtitleSize) {
                                "Small" -> 16.sp
                                "Large" -> 26.sp
                                "Extra Large" -> 32.sp
                                else -> 21.sp
                            }
                            val bottomPad = when (playerSettings.subtitlePosition) {
                                "High" -> 140.dp
                                "Medium" -> 86.dp
                                else -> 36.dp
                            }
                            val bgAlpha = (playerSettings.subtitleBackgroundOpacity / 100f).coerceIn(0f, 0.9f)

                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 48.dp, vertical = bottomPad)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = bgAlpha))
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = activeCueText,
                                    color = subColor,
                                    fontSize = subSize,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    lineHeight = subSize * 1.25f
                                )
                            }
                        }
                    }

                    // Minimal Seek Toast + Slim Progress Bar when controls are HIDDEN (continuous seeking!)
                    if (!showControls && seekFeedback != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = 120.dp)
                                .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(10.dp))
                                .border(1.5.dp, palette.accent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = seekFeedback ?: "",
                                color = palette.accent,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (durationMs > 0L) {
                            val miniProg = (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 36.dp, vertical = 20.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(miniProg)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(palette.accent)
                                )
                            }
                        }
                    }

                    // Centered Buffering Spinner
                    if (isBufferingState) {
                        TvCircularProgressIndicator(
                            color = palette.accent,
                            modifier = Modifier
                                .size(64.dp)
                                .align(Alignment.Center)
                        )
                    }

                    // Optional Top-Right Local Time Clock (non-focusable, minute-synced)
                    if (playerSettings.showClockInPlayer) {
                        var currentClockText by remember { mutableStateOf("") }
                        LaunchedEffect(Unit) {
                            while (isActive) {
                                val fmt = android.text.format.DateFormat.getTimeFormat(context)
                                currentClockText = fmt.format(java.util.Date())
                                val nowMs = System.currentTimeMillis()
                                val delayToNextMinute = (60_000L - (nowMs % 60_000L)).coerceIn(1_000L, 60_000L)
                                delay(delayToNextMinute)
                            }
                        }
                        if (currentClockText.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = if (showControls) 82.dp else 22.dp, end = 28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = currentClockText,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Live Nerd Stats HUD (toggle with KEYCODE_INFO or Settings)
                    if (showNerdStats) {
                        val bufferedSec = ((exoPlayer.bufferedPosition - currentPositionMs).coerceAtLeast(0L)) / 1000L
                        val topStatsOffset = when {
                            showControls && playerSettings.showClockInPlayer -> 124.dp
                            showControls || playerSettings.showClockInPlayer -> 84.dp
                            else -> 64.dp
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topStatsOffset, end = 28.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xDD0B0D12))
                                .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("STREAM STATS", color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.Black)
                            Text("Source: ${readyState.activeStream.serverName} (${readyState.activeStream.format})", color = Color.White, fontSize = 11.sp)
                            if (videoResolutionLabel.isNotBlank()) {
                                val fpsStr = if (videoFps > 0f) " • ${String.format("%.2f", videoFps)} fps" else ""
                                Text("Video: $videoResolutionLabel $videoCodecLabel$fpsStr", color = Color(0xFFD1D5DB), fontSize = 11.sp)
                            }
                            Text("Buffer: ${bufferedSec}s • Speed: ${playbackSpeed}x • Audio: ${playerSettings.audioMode}", color = Color(0xFFD1D5DB), fontSize = 11.sp)
                        }
                    }

                    // 3-Tier Skip Intro / Recap / Outro Pill (one OK press to skip, optional Auto-Skip)
                    val activeSkipSeg = if (isTvMedia) {
                        SkipSegmentFetcher.findActiveSegment(skipSegments, currentPositionMs, durationMs)
                    } else null
                    val skipKey = activeSkipSeg?.let { "${it.type.name}_${it.startMs}" }

                    LaunchedEffect(activeSkipSeg?.startMs, playerSettings.autoSkipIntro) {
                        val seg = activeSkipSeg ?: return@LaunchedEffect
                        val key = "${seg.type.name}_${seg.startMs}"
                        if (playerSettings.autoSkipIntro && seg.type == SkipSegmentType.INTRO && key !in autoSkippedKeys) {
                            autoSkippedKeys = autoSkippedKeys + key
                            exoPlayer.seekTo(seg.endMs)
                            currentPositionMs = seg.endMs
                            android.widget.Toast.makeText(context, "Skipped intro", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }

                    if (activeSkipSeg != null && skipKey != null && skipKey !in dismissedSkipKeys && !isAnyDialogOpen) {
                        val skipFocus = remember(skipKey) { FocusRequester() }
                        LaunchedEffect(skipKey, showControls) {
                            if (!showControls) {
                                delay(120L)
                                runCatching { skipFocus.requestFocus() }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 36.dp, bottom = if (showControls) 140.dp else 44.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (activeSkipSeg.type == SkipSegmentType.OUTRO) {
                                        dismissedSkipKeys = dismissedSkipKeys + skipKey
                                        viewModel.loadNextEpisode(context, onNavigateToEpisode)
                                    } else {
                                        exoPlayer.seekTo(activeSkipSeg.endMs)
                                        currentPositionMs = activeSkipSeg.endMs
                                        dismissedSkipKeys = dismissedSkipKeys + skipKey
                                        val msg = if (activeSkipSeg.type == SkipSegmentType.RECAP) "Skipped recap" else "Skipped intro"
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .focusRequester(skipFocus),
                                colors = ButtonDefaults.colors(
                                    containerColor = palette.railSurface.copy(alpha = 0.94f),
                                    focusedContainerColor = palette.accent,
                                    contentColor = Color.White,
                                    focusedContentColor = palette.onAccent
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                            ) {
                                val label = if (activeSkipSeg.type == SkipSegmentType.OUTRO) "Skip Outro • Next ›" else "${activeSkipSeg.type.label} ›"
                                Text(
                                    text = label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Interactive Up Next Episode Card (last 18s of TV episode — Play Now or Cancel!)
                    val remainingMs = durationMs - currentPositionMs
                    if (isTvMedia && !showControls && !upNextDismissedForEp && durationMs > 60_000L && remainingMs in 1_000L..18_000L) {
                        val nextEp = availableEpisodes
                            .sortedBy { it.episodeNumber }
                            .firstOrNull { it.episodeNumber > (episode ?: 1) }
                        val upNextTitle = if (nextEp != null) {
                            "E${nextEp.episodeNumber}: ${nextEp.name}"
                        } else {
                            "Next Season Premiere"
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 36.dp, bottom = 36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.railSurface.copy(alpha = 0.96f))
                                .border(1.5.dp, palette.accent, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "UP NEXT IN ${remainingMs / 1000}s",
                                color = palette.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = upNextTitle,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { viewModel.loadNextEpisode(context, onNavigateToEpisode) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = palette.accent,
                                        focusedContainerColor = Color.White,
                                        contentColor = palette.onAccent,
                                        focusedContentColor = Color.Black
                                    ),
                                    shape = ButtonDefaults.shape(RoundedCornerShape(6.dp))
                                ) {
                                    Text("Play Now", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { upNextDismissedForEp = true },
                                    colors = ButtonDefaults.colors(
                                        containerColor = Color.White.copy(alpha = 0.14f),
                                        focusedContainerColor = palette.accent,
                                        contentColor = Color.White,
                                        focusedContentColor = palette.onAccent
                                    ),
                                    shape = ButtonDefaults.shape(RoundedCornerShape(6.dp))
                                ) {
                                    Text("Cancel", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    // Unified Player Controls Overlay (Animated on Top)
                    AnimatedVisibility(
                        visible = showControls,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        PlayerControls(
                            title = readyState.title,
                            subtitleInfo = readyState.subtitleInfo,
                            posterUrl = viewModel.posterUrl,
                            positionMs = currentPositionMs,
                            durationMs = durationMs,
                            isPlaying = isPlayingState,
                            isTvMedia = isTvMedia,
                            hasEpisodes = availableEpisodes.isNotEmpty(),
                            seekFeedback = seekFeedback,
                            actions = playbackActions,
                            onScrubBy = { deltaMs -> performSeekBy(deltaMs) },
                            onInteraction = { userActivityTrigger++ },
                            controlsFocusRequester = controlsFocusRequester,
                            qualityBadge = videoResolutionLabel.ifBlank { currentQuality },
                            serverBadge = readyState.activeStream.serverName,
                            thumbnailCues = thumbnailCues
                        )
                    }
                }

                // Native Dialog Overlays
                if (showSettingsDialog) {
                    SettingsDialog(
                        playbackSpeed = playbackSpeed,
                        aspectRatioMode = aspectRatioMode,
                        playerSettings = playerSettings,
                        onOpenServerSelector = { playbackActions.onOpenServerSelector() },
                        onOpenQuality = { playbackActions.onOpenQuality() },
                        onOpenAudioTracks = { playbackActions.onOpenAudioTracks() },
                        onToggleSpeed = { playbackActions.onToggleSpeed() },
                        onToggleAspectRatio = { playbackActions.onToggleAspectRatio() },
                        onCycleAudioMode = { viewModel.cycleAudioMode() },
                        onToggleFrameRateMatch = { viewModel.toggleFrameRateMatch() },
                        onToggleShowClock = { viewModel.toggleShowClockInPlayer() },
                        sleepTimerLabel = sleepTimerOptions[sleepTimerOptionIndex],
                        onCycleSleepTimer = {
                            val next = (sleepTimerOptionIndex + 1) % sleepTimerOptions.size
                            sleepTimerOptionIndex = next
                            sleepTimerDeadlineMs = when (next) {
                                1 -> System.currentTimeMillis() + 30L * 60L * 1000L
                                2 -> System.currentTimeMillis() + 60L * 60L * 1000L
                                3 -> System.currentTimeMillis() + 90L * 60L * 1000L
                                else -> 0L
                            }
                            android.widget.Toast.makeText(
                                context,
                                "Sleep Timer: ${sleepTimerOptions[next]}",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        },
                        onOpenExternalPlayer = {
                            val url = readyState.activeStream.url
                            val extIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(url), "video/*")
                                putExtra("title", readyState.title)
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            val chooser = android.content.Intent.createChooser(extIntent, "Open stream with...")
                            runCatching {
                                exoPlayer.pause()
                                context.startActivity(chooser)
                            }.onFailure {
                                android.widget.Toast.makeText(context, "No external video player found", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        onToggleNerdStats = { showNerdStats = !showNerdStats },
                        onToggleAutoSubtitles = { viewModel.toggleAutoEnableSubtitles() },
                        onCycleSubtitleColor = { viewModel.cycleSubtitleColor() },
                        onCycleSubtitleSize = { viewModel.cycleSubtitleSize() },
                        onCycleSubtitlePosition = { viewModel.cycleSubtitlePosition() },
                        onCycleSubtitleOpacity = { viewModel.cycleSubtitleOpacity() },
                        onDismiss = { showSettingsDialog = false }
                    )
                }

                if (showQualityDialog) {
                    QualityDialog(
                        currentQuality = currentQuality,
                        availableTracks = dynamicVideoTracks,
                        onSelectQuality = { quality ->
                            currentQuality = quality
                            viewModel.updatePreferredQuality(quality)
                            applyQualityLock(exoPlayer, quality)
                            AppLogger.player("Quality locked to: $quality")
                            showQualityDialog = false
                        },
                        onSelectTrack = { track ->
                            currentQuality = track.label
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearVideoSizeConstraints()
                                .setOverrideForType(TrackSelectionOverride(track.trackGroup, track.trackIndex))
                                .build()
                            AppLogger.player("Quality track selected: ${track.label} (${track.description})")
                            showQualityDialog = false
                        },
                        onDismiss = { showQualityDialog = false }
                    )
                }

                if (showSubtitleDialog) {
                    SubtitleSelectorDialog(
                        subtitlesEnabled = subtitlesEnabled,
                        externalSubtitles = externalSubtitles,
                        activeExternalSubtitleUrl = activeExternalSubtitleUrl,
                        embeddedSubtitles = dynamicSubtitles,
                        subtitleDelayMs = subtitleDelayMs,
                        onDisableSubtitles = {
                            activeEmbeddedTrack = null
                            viewModel.disableSubtitles()
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showSubtitleDialog = false
                        },
                        onSelectExternal = { sub ->
                            activeEmbeddedTrack = null
                            viewModel.selectExternalSubtitle(sub)
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showSubtitleDialog = false
                        },
                        onSelectEmbedded = { track ->
                            activeEmbeddedTrack = track
                            viewModel.useEmbeddedSubtitleTrack(track.label)
                            val builder = exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            if (track.trackGroup != null && track.trackIndex != -1) {
                                builder.setOverrideForType(TrackSelectionOverride(track.trackGroup, track.trackIndex))
                            } else {
                                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setPreferredTextLanguage(track.lang)
                            }
                            exoPlayer.trackSelectionParameters = builder.build()
                            showSubtitleDialog = false
                        },
                        onAdjustDelay = { delta -> viewModel.adjustSubtitleDelay(delta) },
                        onResetDelay = { viewModel.resetSubtitleDelay() },
                        onDismiss = { showSubtitleDialog = false },
                        activeEmbeddedTrackId = activeEmbeddedTrack?.let { "${it.id}_${it.trackIndex}" },
                        isDownloading = isSubtitleDownloading
                    )
                }

                if (showAudioDialog) {
                    AudioTrackSelectorDialog(
                        audioTracks = dynamicAudioTracks,
                        onSelect = { track ->
                            if (track.trackGroup != null && track.trackIndex != -1) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(track.trackGroup, track.trackIndex))
                                    .build()
                            }
                            AppLogger.player("Audio track selected: ${track.label}")
                            showAudioDialog = false
                        },
                        onDismiss = { showAudioDialog = false }
                    )
                }

                if (showServerDialog) {
                    ServerSelectorDialog(
                        embedServers = viewModel.availableEmbedServers,
                        extractedStreams = availableStreams,
                        activeServerId = readyState.activeStream.serverId,
                        onSelectServer = { server ->
                            viewModel.selectServerOption(server, context, currentPositionMs)
                            showServerDialog = false
                        },
                        onDismiss = { showServerDialog = false }
                    )
                }

                if (showEpisodesDialog && isTvMedia && availableEpisodes.isNotEmpty()) {
                    EpisodesSheetDialog(
                        episodes = availableEpisodes,
                        currentEpisodeNumber = viewModel.episode ?: episode,
                        onSelectEpisode = { selectedEp ->
                            viewModel.loadMedia(viewModel.tmdbId.ifBlank { tmdbId }, viewModel.mediaType.ifBlank { mediaType }, viewModel.season ?: season, selectedEp.episodeNumber, context)
                            showEpisodesDialog = false
                        },
                        onDismiss = { showEpisodesDialog = false }
                    )
                }
            }

            // ── 3. Error State ───────────────────────────────────────────────────────
            is PlayerUiState.Error -> {
                if (showWebInspector && extractorWebView != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xEE0B1120))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🔍 Inspecting Failed Page",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            Button(
                                onClick = { showWebInspector = false },
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFF3B82F6),
                                    focusedContainerColor = ThemeTokens.FocusGold
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("👁️ Hide Inspector", fontSize = 12.sp, color = Color.White)
                            }

                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFF1E293B),
                                    focusedContainerColor = Color(0xFFDC2626)
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("Back", fontSize = 12.sp, color = Color.White)
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 48.dp, vertical = 20.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Error",
                                tint = Color.Red,
                                modifier = Modifier.size(44.dp)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = state.title,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = state.message,
                                color = Color.LightGray,
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (state.canRetry) {
                                    Button(
                                        onClick = {
                                            viewModel.loadMedia(
                                                viewModel.tmdbId.ifBlank { tmdbId },
                                                viewModel.mediaType.ifBlank { mediaType },
                                                viewModel.season ?: season,
                                                viewModel.episode ?: episode,
                                                context
                                            )
                                        },
                                        colors = ButtonDefaults.colors(
                                            containerColor = palette.accent,
                                            contentColor = palette.onAccent
                                        ),
                                        shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                                    ) {
                                        Text("Retry", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }

                                if (viewModel.availableEmbedServers.isNotEmpty()) {
                                    Button(
                                        onClick = { showServerDialog = true },
                                        colors = ButtonDefaults.colors(
                                            containerColor = Color(0xFF1E293B),
                                            focusedContainerColor = ThemeTokens.FocusGold
                                        ),
                                        shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                                    ) {
                                        Text("Switch Server", fontSize = 12.sp, color = Color.White)
                                    }
                                }

                                Button(
                                    onClick = onBack,
                                    colors = ButtonDefaults.colors(
                                        containerColor = Color(0xFF1E293B),
                                        contentColor = Color.White
                                    ),
                                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                                ) {
                                    Text("Back", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (showServerDialog) {
                        ServerSelectorDialog(
                            embedServers = viewModel.availableEmbedServers,
                            extractedStreams = availableStreams,
                            activeServerId = null,
                            onSelectServer = { server ->
                                viewModel.selectServerOption(server, context)
                                showServerDialog = false
                            },
                            onDismiss = { showServerDialog = false }
                        )
                    }
                }
            }

            // ── 4. Interactive Web Player Fallback State ─────────────────────────────
            is PlayerUiState.WebViewFallback -> {
                val webFallback = state
                var currentEmbed by remember(webFallback.embedUrl) {
                    mutableStateOf(
                        EmbedServerOption(
                            serverId = "fallback",
                            serverName = webFallback.serverName,
                            embedUrl = webFallback.embedUrl,
                            wrapInIframe = webFallback.wrapInIframe
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            android.webkit.WebView(ctx).apply {
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    mediaPlaybackRequiresUserGesture = false
                                    javaScriptCanOpenWindowsAutomatically = false
                                    setSupportMultipleWindows(false)
                                    mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                    userAgentString = com.nate.tv.presentation.player.extractor.WebViewStreamExtractor.DESKTOP_USER_AGENT
                                }
                                webChromeClient = object : android.webkit.WebChromeClient() {
                                    override fun onCreateWindow(
                                        view: android.webkit.WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?
                                    ): Boolean = false
                                }
                                webViewClient = object : android.webkit.WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: android.webkit.WebView?,
                                        request: android.webkit.WebResourceRequest?
                                    ): Boolean {
                                        val u = request?.url?.toString() ?: return false
                                        val scheme = request.url?.scheme?.lowercase() ?: ""
                                        if (scheme != "http" && scheme != "https" && scheme != "about" && scheme != "blob") return true
                                        val low = u.lowercase()
                                        if (low.contains("iungv") || low.contains("acscdn") || low.contains("llvpn") ||
                                            low.contains("tagivi") || low.contains("adplox") || low.contains("2embed.skin") ||
                                            low.contains("popads") || low.contains("doubleclick") || u.endsWith(".apk")
                                        ) return true
                                        return false
                                    }
                                }
                            }
                        },
                        update = { wv ->
                            val targetTag = currentEmbed.embedUrl
                            if (wv.tag != targetTag) {
                                wv.tag = targetTag
                                if (currentEmbed.wrapInIframe) {
                                    val baseOrigin = Uri.parse(targetTag).let { "${it.scheme}://${it.host}/" }
                                    val html = "<!DOCTYPE html><html><body style='margin:0;padding:0;background:#000;overflow:hidden;'><iframe src='$targetTag' allow='autoplay;fullscreen;encrypted-media' allowfullscreen style='width:100vw;height:100vh;border:0;display:block;'></iframe></body></html>"
                                    wv.loadDataWithBaseURL(baseOrigin, html, "text/html", "UTF-8", null)
                                } else {
                                    wv.loadUrl(targetTag)
                                }
                            }
                        },
                        onRelease = { wv ->
                            try {
                                wv.stopLoading()
                                wv.loadUrl("about:blank")
                                wv.destroy()
                            } catch (_: Exception) {}
                        }
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC0B1120))
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🌐 ${currentEmbed.serverName}",
                            color = ThemeTokens.FocusGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Button(
                            onClick = { showServerDialog = true },
                            colors = ButtonDefaults.colors(
                                containerColor = Color(0xFF1E293B),
                                focusedContainerColor = ThemeTokens.FocusGold
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(6.dp))
                        ) {
                            Text("Server", fontSize = 11.sp, color = Color.White)
                        }
                        Button(
                            onClick = {
                                viewModel.loadMedia(
                                    viewModel.tmdbId.ifBlank { tmdbId },
                                    viewModel.mediaType.ifBlank { mediaType },
                                    viewModel.season ?: season,
                                    viewModel.episode ?: episode,
                                    context
                                )
                            },
                            colors = ButtonDefaults.colors(
                                containerColor = Color(0xFF1E293B),
                                focusedContainerColor = ThemeTokens.FocusGold
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(6.dp))
                        ) {
                            Text("Native Player", fontSize = 11.sp, color = Color.White)
                        }
                        Button(
                            onClick = onBack,
                            colors = ButtonDefaults.colors(
                                containerColor = Color(0xFF1E293B),
                                focusedContainerColor = Color(0xFFDC2626)
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(6.dp))
                        ) {
                            Text("Back", fontSize = 11.sp, color = Color.White)
                        }
                    }

                    if (showServerDialog) {
                        ServerSelectorDialog(
                            embedServers = webFallback.availableEmbedServers,
                            extractedStreams = availableStreams,
                            activeServerId = currentEmbed.serverId,
                            onSelectServer = { server ->
                                currentEmbed = server
                                showServerDialog = false
                            },
                            onDismiss = { showServerDialog = false }
                        )
                    }
                }
            }
        }

        // Global Subtitle Status Banner (shows "Subtitle downloaded successfully" on auto-load & manual switch)
        AnimatedVisibility(
            visible = subtitleToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
        ) {
            val toast = subtitleToast
            if (toast != null) {
                val borderColor = if (toast.isError) Color(0xFFEF4444) else palette.accent
                val textColor = if (toast.isError) Color(0xFFFCA5A5) else Color.White
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xEB0B0F17))
                        .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = toast.message,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun applyQualityLock(exoPlayer: ExoPlayer, quality: String) {
    val builder = exoPlayer.trackSelectionParameters.buildUpon()
        .clearVideoSizeConstraints()
    if (quality.contains("Auto", ignoreCase = true)) {
        // Pick the sharpest, highest-bitrate video rendition the TV hardware decoder supports
        builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setForceHighestSupportedBitrate(true)
    } else {
        builder.setForceHighestSupportedBitrate(false)
        val targetH = when {
            quality.contains("1080") -> 1080
            quality.contains("720") -> 720
            quality.contains("480") -> 480
            else -> 1080
        }
        val targetW = when (targetH) {
            1080 -> 1920
            720 -> 1280
            else -> 854
        }
        var bestGroup: androidx.media3.common.TrackGroup? = null
        var bestIdx = -1
        var bestDiff = Int.MAX_VALUE
        var bestBitrate = -1
        for (group in exoPlayer.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val fmt = group.getTrackFormat(i)
                    // Match by width OR height so 2.39:1 widescreen (e.g. 1920x800) maps properly to 1080p
                    val diffH = if (fmt.height > 0) kotlin.math.abs(fmt.height - targetH) else Int.MAX_VALUE
                    val diffW = if (fmt.width > 0) kotlin.math.abs(fmt.width - targetW) else Int.MAX_VALUE
                    val diff = minOf(diffH, diffW)
                    val br = fmt.bitrate.coerceAtLeast(0)
                    // Tie-break by HIGHEST bitrate so crisp 1080p always beats low-bitrate 1080p
                    if (diff < bestDiff || (diff == bestDiff && br > bestBitrate)) {
                        bestDiff = diff
                        bestBitrate = br
                        bestGroup = group.mediaTrackGroup
                        bestIdx = i
                    }
                }
            }
        }
        if (bestGroup != null && bestIdx >= 0) {
            builder.setOverrideForType(TrackSelectionOverride(bestGroup, bestIdx))
        } else {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        }
    }
    exoPlayer.trackSelectionParameters = builder.build()
}
