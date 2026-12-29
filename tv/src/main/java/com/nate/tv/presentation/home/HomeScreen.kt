package com.nate.tv.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.core.domain.model.PlaybackResume
import com.nate.core.domain.model.WatchHistory
import com.nate.tv.ui.components.CardContextMenuDialog
import com.nate.tv.ui.components.CatalogSkeletonScreen
import com.nate.tv.ui.components.ContinueWatchingCard
import com.nate.tv.ui.components.HeroBanner
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvDialogSheet
import com.nate.tv.ui.components.TvOptionRow
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.LocalAccentPalette

private fun formatResumeTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val s = totalSec % 60L
    val m = (totalSec / 60L) % 60L
    val h = totalSec / 3600L
    return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    onResumeClick: (tmdbId: String, mediaType: String, season: Int?, episode: Int?, forceStartFromBeginning: Boolean) -> Unit = { id, type, _, _, _ ->
        onPlayClick(MediaItem(id, "", "", null, null, "", emptyList(), 0.0, null, type))
    },
    contentFocusRequester: FocusRequester,
    drawerFocusRequester: FocusRequester,
    onOpenRail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current

    var contextMenuItem by remember { mutableStateOf<MediaItem?>(null) }
    var contextIsCw by remember { mutableStateOf(false) }
    var resumePromptTarget by remember { mutableStateOf<Pair<WatchHistory, PlaybackResume?>?>(null) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    resumePromptTarget?.let { (hist, resume) ->
        val isTv = hist.mediaType == "tv"
        val s = if (isTv) (resume?.seasonNumber?.takeIf { it > 0 } ?: 1) else null
        val ep = if (isTv) (resume?.episodeNumber?.takeIf { it > 0 } ?: 1) else null
        val savedPosMs = resume?.positionMs ?: 0L
        val continueTitle = when {
            isTv && s != null && ep != null && savedPosMs > 5_000L ->
                "Continue S$s E$ep • ${formatResumeTime(savedPosMs)}"
            isTv && s != null && ep != null ->
                "Continue S$s E$ep"
            savedPosMs > 5_000L ->
                "Continue from ${formatResumeTime(savedPosMs)}"
            else -> "Continue Watching"
        }
        val mediaItem = MediaItem(
            tmdbId = hist.tmdbId,
            title = hist.title,
            overview = "",
            posterPath = hist.posterPath,
            backdropPath = hist.posterPath,
            releaseYear = "",
            genres = emptyList(),
            rating = 0.0,
            runtime = null,
            mediaType = hist.mediaType
        )
        val firstOptFocus = remember { FocusRequester() }
        LaunchedEffect(hist.tmdbId) {
            try {
                firstOptFocus.requestFocus()
            } catch (_: Exception) {}
        }
        TvDialogSheet(
            title = hist.title,
            subtitle = if (isTv && s != null && ep != null) "Series • Season $s Episode $ep" else "Movie • Saved progress",
            width = 430.dp,
            onDismiss = { resumePromptTarget = null }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvOptionRow(
                    title = continueTitle,
                    description = "Resume where you stopped",
                    badge = "RESUME",
                    isSelected = true,
                    modifier = Modifier.focusRequester(firstOptFocus),
                    onClick = {
                        resumePromptTarget = null
                        onResumeClick(hist.tmdbId, hist.mediaType, s, ep, false)
                    }
                )
                TvOptionRow(
                    title = "Start Over",
                    description = if (isTv && s != null && ep != null) "Play S$s E$ep from 00:00" else "Restart from the beginning (00:00)",
                    onClick = {
                        resumePromptTarget = null
                        onResumeClick(hist.tmdbId, hist.mediaType, s, ep, true)
                    }
                )
                TvOptionRow(
                    title = "View Details",
                    description = "Cast, trailer, episodes & more",
                    onClick = {
                        resumePromptTarget = null
                        onMediaClick(mediaItem)
                    }
                )
                TvOptionRow(
                    title = "Remove from Continue Watching",
                    description = "Clears saved progress for this title",
                    onClick = {
                        resumePromptTarget = null
                        viewModel.removeFromContinueWatching(hist.tmdbId)
                    }
                )
                TvOptionRow(
                    title = "Cancel",
                    onClick = { resumePromptTarget = null }
                )
            }
        }
    }

    if (showClearHistoryConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            try {
                cancelFocus.requestFocus()
            } catch (_: Exception) {}
        }
        TvDialogSheet(
            title = "Clear Watch History?",
            subtitle = "This removes all items from Continue Watching.",
            width = 400.dp,
            onDismiss = { showClearHistoryConfirm = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvOptionRow(
                    title = "Cancel",
                    modifier = Modifier.focusRequester(cancelFocus),
                    onClick = { showClearHistoryConfirm = false }
                )
                TvOptionRow(
                    title = "Clear All History",
                    description = "Cannot be undone",
                    badge = "CLEAR",
                    isSelected = true,
                    onClick = {
                        showClearHistoryConfirm = false
                        viewModel.clearContinueWatching()
                    }
                )
            }
        }
    }

    contextMenuItem?.let { item ->
        CardContextMenuDialog(
            mediaItem = item,
            isContinueWatching = contextIsCw,
            onPlayNow = { onPlayClick(item) },
            onOpenDetails = { onMediaClick(item) },
            onRemoveFromContinueWatching = if (contextIsCw) {
                { viewModel.removeFromContinueWatching(item.tmdbId) }
            } else null,
            onDismiss = {
                contextMenuItem = null
                contextIsCw = false
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .focusGroup()
    ) {
        when (val state = uiState) {
            is HomeUiState.Loading -> {
                CatalogSkeletonScreen()
            }
            is HomeUiState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "An error occurred: ${state.message}",
                        color = Color(0xFFEF4444),
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.loadHomeContent() },
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .openRailOnLeftEdge(isLeftEdge = true, onOpenRail = onOpenRail),
                        colors = ButtonDefaults.colors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black
                        )
                    ) {
                        Text(text = "Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }
            is HomeUiState.Success -> {
                val listState = rememberLazyListState()
                val defaultHero = state.categories.firstOrNull()?.items?.firstOrNull()
                    ?: state.trending.firstOrNull()
                // Lift hero state OUTSIDE LazyColumn item {} so scrolling down never resets it!
                val pendingHeroState = remember(defaultHero) { mutableStateOf(defaultHero) }
                val activeHeroState = remember(defaultHero) { mutableStateOf(defaultHero) }
                val firstCwCardRequester = remember { FocusRequester() }

                LaunchedEffect(pendingHeroState.value) {
                    kotlinx.coroutines.delay(260L)
                    activeHeroState.value = pendingHeroState.value
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusGroup(),
                    contentPadding = PaddingValues(
                        start = 28.dp,
                        end = 28.dp,
                        top = 16.dp,
                        bottom = 48.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    // 1. Dynamic Full-Bleed Featured Spotlight (buttons stay mounted -> zero focus loss!)
                    item(key = "hero_banner") {
                        HeroBanner(
                            mediaItem = activeHeroState.value ?: defaultHero,
                            onPlayClick = onPlayClick,
                            onDetailsClick = onMediaClick,
                            playFocusRequester = contentFocusRequester,
                            onOpenRail = onOpenRail
                        )
                    }

                    // 2. 16:9 Continue Watching Row with live progress bars & instant resume
                    if (state.continueWatching.isNotEmpty()) {
                        item(key = "continue_watching_row") {
                            val cwRowState = rememberSaveable("cw_row", saver = LazyListState.Saver) {
                                LazyListState()
                            }
                            Column(modifier = Modifier.focusGroup()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp, start = 4.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Continue Watching",
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val clearFocused = remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .focusProperties { down = firstCwCardRequester }
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (clearFocused.value) palette.accent
                                                else Color.White.copy(alpha = 0.10f)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (clearFocused.value) Color.White else Color.White.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .onFocusChanged { clearFocused.value = it.isFocused || it.hasFocus }
                                            .clickable { showClearHistoryConfirm = true }
                                            .padding(horizontal = 12.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = "Clear History",
                                            color = if (clearFocused.value) palette.onAccent else Color(0xFFD1D5DB),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                LazyRow(
                                    state = cwRowState,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusGroup()
                                        .focusRestorer { firstCwCardRequester }
                                ) {
                                    itemsIndexed(state.continueWatching, key = { _, h -> "cw_${h.tmdbId}" }) { index, hist ->
                                        val resume = state.resumeMap[hist.tmdbId]
                                        val progress = if (resume != null && resume.durationMs > 0L) {
                                            (resume.positionMs.toFloat() / resume.durationMs.toFloat()).coerceIn(0.03f, 0.99f)
                                        } else {
                                            0.08f
                                        }
                                        val isTv = hist.mediaType == "tv"
                                        val badge = when {
                                            isTv && resume != null && resume.seasonNumber > 0 && resume.episodeNumber > 0 ->
                                                "S${resume.seasonNumber} E${resume.episodeNumber}"
                                            isTv -> "TV"
                                            else -> "HD"
                                        }
                                        val remainingMin = if (resume != null && resume.durationMs > resume.positionMs) {
                                            ((resume.durationMs - resume.positionMs) / 60_000L).coerceAtLeast(1L)
                                        } else null
                                        val subText = remainingMin?.let { "${it}m left" }

                                        val mediaItem = MediaItem(
                                            tmdbId = hist.tmdbId,
                                            title = hist.title,
                                            overview = "",
                                            posterPath = hist.posterPath,
                                            backdropPath = hist.posterPath,
                                            releaseYear = "",
                                            genres = emptyList(),
                                            rating = 0.0,
                                            runtime = null,
                                            mediaType = hist.mediaType
                                        )
                                        ContinueWatchingCard(
                                            title = hist.title,
                                            imageUrl = hist.posterPath,
                                            mediaType = hist.mediaType,
                                            progressFraction = progress,
                                            badgeText = badge,
                                            subtitleText = subText,
                                            onClick = {
                                                resumePromptTarget = hist to resume
                                            },
                                            onLongClick = {
                                                contextMenuItem = mediaItem
                                                contextIsCw = true
                                            },
                                            modifier = Modifier
                                                .then(if (index == 0) Modifier.focusRequester(firstCwCardRequester) else Modifier)
                                                .openRailOnLeftEdge(isLeftEdge = index == 0, onOpenRail = onOpenRail)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Curated HD & Newest-First Categories (focusGroup + focusRestorer per row!)
                    itemsIndexed(state.categories, key = { _, cat -> cat.id }) { _, category ->
                        val rowFallback = remember(category.id) { FocusRequester() }
                        val rowState = rememberSaveable(category.id, saver = LazyListState.Saver) {
                            LazyListState()
                        }
                        Column(modifier = Modifier.focusGroup()) {
                            Text(
                                text = category.name,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 10.dp, start = 4.dp)
                            )
                            LazyRow(
                                state = rowState,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .focusRestorer { rowFallback }
                            ) {
                                itemsIndexed(category.items, key = { _, item -> "${category.id}_${item.tmdbId}" }) { index, item ->
                                    MovieCard(
                                        mediaItem = item,
                                        onClick = { onMediaClick(item) },
                                        onLongClick = {
                                            contextMenuItem = item
                                            contextIsCw = false
                                        },
                                        onFocused = { pendingHeroState.value = it },
                                        modifier = Modifier
                                            .then(if (index == 0) Modifier.focusRequester(rowFallback) else Modifier)
                                            .openRailOnLeftEdge(isLeftEdge = index == 0, onOpenRail = onOpenRail)
                                    )
                                }
                            }
                        }
                    }

                    // 4. Ranked Top-10 Trending Today
                    if (state.trending.isNotEmpty()) {
                        item(key = "trending_row") {
                            val trendingFallback = remember { FocusRequester() }
                            val trendingRowState = rememberSaveable("trending_row", saver = LazyListState.Saver) {
                                LazyListState()
                            }
                            Column(modifier = Modifier.focusGroup()) {
                                Text(
                                    text = "Top 10 Trending Today",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 10.dp, start = 4.dp)
                                )
                                LazyRow(
                                    state = trendingRowState,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusGroup()
                                        .focusRestorer { trendingFallback }
                                ) {
                                    itemsIndexed(state.trending, key = { _, item -> "tr_${item.mediaType}_${item.tmdbId}" }) { index, item ->
                                        MovieCard(
                                            mediaItem = item,
                                            onClick = { onMediaClick(item) },
                                            onLongClick = {
                                                contextMenuItem = item
                                                contextIsCw = false
                                            },
                                            onFocused = { pendingHeroState.value = it },
                                            rankBadge = if (index < 10) index + 1 else null,
                                            modifier = Modifier
                                                .then(if (index == 0) Modifier.focusRequester(trendingFallback) else Modifier)
                                                .openRailOnLeftEdge(isLeftEdge = index == 0, onOpenRail = onOpenRail)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
