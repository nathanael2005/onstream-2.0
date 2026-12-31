package com.nate.tv.presentation.details

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.foundation.layout.widthIn
import com.nate.tv.ui.components.MovieCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.ExperimentalComposeUiApi
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nate.core.domain.model.EpisodeItem
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.AnimatedIconSwap
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.theme.LocalAccentPalette

private enum class DetailPage { HERO, SEASONS, SIMILAR }

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun MediaDetailScreen(
    viewModel: MediaDetailViewModel,
    tmdbId: String,
    mediaType: String,
    onPlayClick: (mediaId: String, type: String, season: Int?, episode: Int?) -> Unit,
    onSimilarClick: (MediaItem) -> Unit,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current
    val context = LocalContext.current
    val playButtonFocusRequester = remember { FocusRequester() }
    val addToListFocusRequester = remember { FocusRequester() }
    val episodesFocusRequester = remember { FocusRequester() }
    val similarFirstFocusRequester = remember { FocusRequester() }
    var showSeasonsPage by remember(tmdbId) { mutableStateOf(false) }
    var showSimilarPage by remember(tmdbId) { mutableStateOf(false) }
    var returnFocusToAddToList by remember(tmdbId) { mutableStateOf(false) }

    BackHandler(enabled = showSeasonsPage || showSimilarPage) {
        if (showSimilarPage) {
            returnFocusToAddToList = true
            showSimilarPage = false
        } else {
            showSeasonsPage = false
        }
    }

    LaunchedEffect(tmdbId, mediaType) {
        viewModel.loadDetail(tmdbId, mediaType)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, tmdbId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.appBackground)
    ) {
        when (val state = uiState) {
            is MediaDetailUiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    TvCircularProgressIndicator(color = palette.accent)
                }
            }

            is MediaDetailUiState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.message,
                        color = Color(0xFFEF4444),
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.loadDetail(tmdbId, mediaType) },
                        colors = ButtonDefaults.colors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black
                        )
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }

            is MediaDetailUiState.Success -> {
                val detail = state.detail
                val item = detail.mediaItem
                val isTv = item.mediaType == "tv"
                val episodes = state.currentSeasonDetail?.episodes.orEmpty()

                val activePage = when {
                    showSeasonsPage && isTv && detail.seasons.isNotEmpty() -> DetailPage.SEASONS
                    showSimilarPage && detail.similar.isNotEmpty() -> DetailPage.SIMILAR
                    else -> DetailPage.HERO
                }

                AnimatedContent(
                    targetState = activePage,
                    transitionSpec = {
                        when {
                            targetState == DetailPage.SIMILAR ->
                                (slideInVertically(tween(260)) { it } + fadeIn(tween(220))) togetherWith
                                    (slideOutVertically(tween(260)) { -it / 3 } + fadeOut(tween(180)))
                            initialState == DetailPage.SIMILAR ->
                                (slideInVertically(tween(260)) { -it / 3 } + fadeIn(tween(220))) togetherWith
                                    (slideOutVertically(tween(260)) { it } + fadeOut(tween(180)))
                            else ->
                                fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                        }
                    },
                    label = "DetailPageTransition"
                ) { page ->
                    when (page) {
                        DetailPage.SEASONS -> {
                            // Dedicated Full-Screen Seasons & Episodes Page
                            LaunchedEffect(Unit) {
                                delay(60L)
                                runCatching { episodesFocusRequester.requestFocus() }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.appBackground)
                                    .padding(horizontal = 36.dp, vertical = 28.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    var isBackFocused by remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isBackFocused) palette.accent else palette.railSurface
                                            )
                                            .border(
                                                width = 1.5.dp,
                                                color = if (isBackFocused) palette.accent else Color.White.copy(alpha = 0.85f),
                                                shape = CircleShape
                                            )
                                            .onFocusChanged { isBackFocused = it.isFocused || it.hasFocus }
                                            .clickable { showSeasonsPage = false },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back to Details",
                                            tint = if (isBackFocused) palette.onAccent else Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Column {
                                        Text(
                                            text = item.title,
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Seasons & Episodes",
                                            color = Color.White,
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                // Season Selector Pills
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(detail.seasons, key = { it.seasonNumber }) { season ->
                                        val isSelected = season.seasonNumber == state.selectedSeason
                                        var isFocused by remember { mutableStateOf(false) }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    when {
                                                        isFocused -> palette.accent
                                                        isSelected -> palette.accentDim
                                                        else -> palette.railSurface
                                                    }
                                                )
                                                .border(
                                                    width = if (isFocused) 2.dp else 1.dp,
                                                    color = when {
                                                        isFocused -> Color.White
                                                        isSelected -> palette.accent
                                                        else -> Color.White.copy(alpha = 0.12f)
                                                    },
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                                                .clickable { viewModel.selectSeason(season.seasonNumber) }
                                                .padding(horizontal = 18.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = "Season ${season.seasonNumber}",
                                                color = when {
                                                    isFocused -> palette.onAccent
                                                    isSelected -> palette.accent
                                                    else -> Color.White
                                                },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                // Vertical Episode Rows filling the page
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 36.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    itemsIndexed(episodes, key = { _, ep -> "ep_${ep.id}" }) { index, episode ->
                                        val isResumeEp = state.resumePositionMs > 5000L &&
                                            state.resumeSeason == episode.seasonNumber &&
                                            state.resumeEpisode == episode.episodeNumber
                                        VerticalEpisodeRow(
                                            episode = episode,
                                            isResumeEpisode = isResumeEp,
                                            modifier = if (index == 0) Modifier.focusRequester(episodesFocusRequester) else Modifier,
                                            onClick = {
                                                onPlayClick(
                                                    item.tmdbId,
                                                    "tv",
                                                    episode.seasonNumber,
                                                    episode.episodeNumber
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        DetailPage.SIMILAR -> {
                            // Dedicated Full-Screen "More Like This" Page (separate from Hero & Play controls)
                            LaunchedEffect(Unit) {
                                delay(90L)
                                runCatching { similarFirstFocusRequester.requestFocus() }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.appBackground)
                                    .padding(horizontal = 36.dp, vertical = 26.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    var isBackFocused by remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isBackFocused) palette.accent else palette.railSurface
                                            )
                                            .border(
                                                width = 1.5.dp,
                                                color = if (isBackFocused) palette.accent else Color.White.copy(alpha = 0.85f),
                                                shape = CircleShape
                                            )
                                            .focusProperties { canFocus = false }
                                            .onFocusChanged { isBackFocused = it.isFocused || it.hasFocus }
                                            .clickable {
                                                returnFocusToAddToList = true
                                                showSimilarPage = false
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back to Details",
                                            tint = if (isBackFocused) palette.onAccent else Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Column {
                                        Text(
                                            text = "Related to ${item.title}",
                                            color = Color(0xFF9CA3AF),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "More Like This",
                                            color = Color.White,
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                val gridColumns = 5
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(gridColumns),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .focusGroup(),
                                    contentPadding = PaddingValues(
                                        start = 6.dp,
                                        end = 6.dp,
                                        top = 8.dp,
                                        bottom = 36.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    gridItemsIndexed(
                                        detail.similar,
                                        key = { _, sim -> "sim_${sim.mediaType}_${sim.tmdbId}" }
                                    ) { idx, simItem ->
                                        val isTopRow = idx < gridColumns
                                        MovieCard(
                                            mediaItem = simItem,
                                            onClick = { onSimilarClick(simItem) },
                                            modifier = Modifier
                                                .then(
                                                    if (idx == 0) Modifier.focusRequester(similarFirstFocusRequester)
                                                    else Modifier
                                                )
                                                .then(
                                                    if (isTopRow) {
                                                        Modifier.onPreviewKeyEvent { event ->
                                                            if (event.type == KeyEventType.KeyDown &&
                                                                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                                            ) {
                                                                returnFocusToAddToList = true
                                                                showSimilarPage = false
                                                                true
                                                            } else {
                                                                false
                                                            }
                                                        }
                                                    } else Modifier
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        DetailPage.HERO -> {
                            // 100% Full-Screen Details View (No seasons or similar titles peeking below!)
                            LaunchedEffect(tmdbId) {
                                delay(60L)
                                val target = if (returnFocusToAddToList) addToListFocusRequester else playButtonFocusRequester
                                runCatching { target.requestFocus() }
                                returnFocusToAddToList = false
                            }

                            val backdropUrl = remember(item.backdropPath, item.posterPath) {
                                val raw = item.backdropPath ?: item.posterPath
                                when {
                                    raw != null && raw.contains("/original/") -> raw.replace("/original/", "/w1280/")
                                    raw != null && raw.contains("/w500/") -> raw.replace("/w500/", "/w1280/")
                                    raw != null && raw.contains("/w342/") -> raw.replace("/w342/", "/w1280/")
                                    else -> raw
                                }
                            }
                            val backdropRequest = remember(backdropUrl, context) {
                                ImageRequest.Builder(context)
                                    .data(backdropUrl)
                                    .size(1280, 720)
                                    .bitmapConfig(Bitmap.Config.ARGB_8888)
                                    .allowRgb565(false)
                                    .crossfade(false)
                                    .build()
                            }

                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val isCompact = maxHeight < 600.dp
                                val topPad = if (isCompact) 18.dp else 28.dp
                                val logoHeight = if (isCompact) 50.dp else 64.dp
                                val actionBtnHeight = if (isCompact) 38.dp else 44.dp
                                val actionBtnSpacing = if (isCompact) 5.dp else 8.dp
                                val overviewMaxLines = if (isCompact) 2 else 3
                                val footerVertPad = if (isCompact) 12.dp else 18.dp

                                AsyncImage(
                                    model = backdropRequest,
                                    contentDescription = item.title,
                                    modifier = Modifier.fillMaxSize(),
                                    alignment = Alignment.CenterEnd,
                                    contentScale = ContentScale.Crop
                                )

                                // Left-to-right obsidian fade
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.0f to palette.railSurface,
                                                0.30f to palette.railSurface.copy(alpha = 0.94f),
                                                0.55f to palette.railSurface.copy(alpha = 0.45f),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                )

                                // Bottom obsidian fade into metadata bar
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.58f to Color.Transparent,
                                                0.86f to palette.railSurface.copy(alpha = 0.88f),
                                                1.0f to palette.footerSurface
                                            )
                                        )
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = topPad)
                                        .focusGroup(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 36.dp)
                                    ) {
                                        // Top Row: Circular Back Button + Transparent TMDB Logo or Title
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            var isBackFocused by remember { mutableStateOf(false) }
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isCompact) 40.dp else 44.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isBackFocused) palette.accent
                                                        else Color.Black.copy(alpha = 0.4f)
                                                    )
                                                    .border(
                                                        width = 1.5.dp,
                                                        color = if (isBackFocused) palette.accent else Color.White.copy(alpha = 0.85f),
                                                        shape = CircleShape
                                                    )
                                                    .onFocusChanged { isBackFocused = it.isFocused || it.hasFocus }
                                                    .clickable(onClick = onBack),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Back",
                                                    tint = if (isBackFocused) palette.onAccent else Color.White,
                                                    modifier = Modifier.size(if (isCompact) 20.dp else 22.dp)
                                                )
                                            }

                                            if (!detail.logoPath.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = detail.logoPath,
                                                    contentDescription = item.title,
                                                    contentScale = ContentScale.Fit,
                                                    alignment = Alignment.CenterStart,
                                                    modifier = Modifier
                                                        .height(logoHeight)
                                                        .widthIn(max = 380.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = item.title,
                                                    color = Color.White,
                                                    fontSize = if (isCompact) 28.sp else 32.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(if (isCompact) 6.dp else 10.dp))

                                        // Metadata Row: HD • ★ 8.6 • 45m • 2023 • Genres
                                        Row(
                                            modifier = Modifier.padding(start = 60.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            val isHd = isTv || detail.isDigitalHdRelease
                                            val badgeColor = if (isHd) Color.White else Color(0xFFF59E0B)
                                            Box(
                                                modifier = Modifier
                                                    .border(1.dp, badgeColor.copy(alpha = 0.85f), RoundedCornerShape(3.dp))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (isHd) "HD" else "IN THEATERS",
                                                    color = badgeColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            if (item.rating > 0.0) {
                                                Text(
                                                    text = "•  ★ ${String.format("%.1f", item.rating)}",
                                                    color = palette.accent,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            detail.runtime?.let { rt ->
                                                Text(
                                                    text = "•  $rt",
                                                    color = Color(0xFFE5E7EB),
                                                    fontSize = 14.sp
                                                )
                                            }

                                            if (item.releaseYear.isNotEmpty()) {
                                                Text(
                                                    text = "•  ${item.releaseYear}",
                                                    color = Color(0xFFE5E7EB),
                                                    fontSize = 14.sp
                                                )
                                            }

                                            if (detail.genres.isNotEmpty()) {
                                                Text(
                                                    text = "•  ${detail.genres.take(3).joinToString(", ")}",
                                                    color = Color(0xFFD1D5DB),
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        if (detail.watchProviders.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(if (isCompact) 6.dp else 10.dp))
                                            Row(
                                                modifier = Modifier.padding(start = 60.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Also on:",
                                                    color = Color(0xFF9CA3AF),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                detail.watchProviders.take(4).forEach { wp ->
                                                    val tag = when (wp.monetizationType) {
                                                        "free" -> "${wp.name} (Free)"
                                                        "ads" -> "${wp.name} (Ads)"
                                                        else -> wp.name
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(Color.White.copy(alpha = 0.12f))
                                                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                                    ) {
                                                        Text(
                                                            text = tag,
                                                            color = if (wp.monetizationType == "free") palette.accent else Color(0xFFE5E7EB),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (item.overview.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 14.dp))
                                            Text(
                                                text = item.overview,
                                                color = Color(0xFFD1D5DB),
                                                fontSize = if (isCompact) 13.sp else 14.sp,
                                                lineHeight = if (isCompact) 18.sp else 20.sp,
                                                maxLines = overviewMaxLines,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .padding(start = 60.dp)
                                                    .fillMaxWidth(0.50f)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(if (isCompact) 12.dp else 22.dp))

                                        // Vertical Left Action Stack
                                        Column(
                                            modifier = Modifier
                                                .padding(start = 60.dp)
                                                .width(240.dp),
                                            verticalArrangement = Arrangement.spacedBy(actionBtnSpacing)
                                        ) {
                                            val firstEp = episodes.firstOrNull()?.episodeNumber ?: 1
                                            val hasResume = state.resumePositionMs > 5000L
                                            val targetSeason = if (isTv) (state.resumeSeason ?: state.selectedSeason) else 0
                                            val targetEpisode = if (isTv) (state.resumeEpisode ?: firstEp) else 0

                                            DetailActionRow(
                                                icon = Icons.Filled.PlayArrow,
                                                label = if (hasResume) {
                                                    val mins = (state.resumePositionMs / 60000L).coerceAtLeast(1L)
                                                    if (isTv && state.resumeSeason != null && state.resumeEpisode != null) {
                                                        "Continue S${state.resumeSeason}:E${state.resumeEpisode} (${mins}m)"
                                                    } else {
                                                        "Resume playing (${mins}m)"
                                                    }
                                                } else {
                                                    "Play now"
                                                },
                                                rowHeight = actionBtnHeight,
                                                modifier = Modifier.focusRequester(playButtonFocusRequester),
                                                onClick = {
                                                    onPlayClick(
                                                        item.tmdbId,
                                                        item.mediaType,
                                                        if (isTv) targetSeason else null,
                                                        if (isTv) targetEpisode else null
                                                    )
                                                }
                                            )

                                            if (hasResume) {
                                                DetailActionRow(
                                                    icon = Icons.Filled.Replay,
                                                    label = "Start from beginning",
                                                    rowHeight = actionBtnHeight,
                                                    onClick = {
                                                        viewModel.clearResume(targetSeason, targetEpisode)
                                                        onPlayClick(
                                                            item.tmdbId,
                                                            item.mediaType,
                                                            if (isTv) targetSeason else null,
                                                            if (isTv) targetEpisode else null
                                                        )
                                                    }
                                                )

                                                DetailActionRow(
                                                    icon = Icons.Filled.Close,
                                                    label = "Clear resume",
                                                    rowHeight = actionBtnHeight,
                                                    onClick = { viewModel.clearResume(targetSeason, targetEpisode) }
                                                )
                                            }

                                            if (isTv && detail.seasons.isNotEmpty()) {
                                                DetailActionRow(
                                                    icon = Icons.Filled.Layers,
                                                    label = "Seasons (${detail.seasons.size})",
                                                    rowHeight = actionBtnHeight,
                                                    onClick = { showSeasonsPage = true }
                                                )
                                            }

                                            if (!detail.trailerKey.isNullOrBlank()) {
                                                DetailActionRow(
                                                    icon = Icons.Filled.SmartDisplay,
                                                    label = "Watch trailer",
                                                    rowHeight = actionBtnHeight,
                                                    onClick = {
                                                        runCatching {
                                                            val ytIntent = Intent(
                                                                Intent.ACTION_VIEW,
                                                                Uri.parse("https://www.youtube.com/watch?v=${detail.trailerKey}")
                                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            context.startActivity(ytIntent)
                                                        }
                                                    }
                                                )
                                            }

                                            DetailActionRow(
                                                icon = if (state.isFavorite) Icons.Filled.Check else Icons.Filled.Add,
                                                label = if (state.isFavorite) "In my list" else "Add to my list",
                                                rowHeight = actionBtnHeight,
                                                modifier = Modifier
                                                    .focusRequester(addToListFocusRequester)
                                                    .onPreviewKeyEvent { event ->
                                                        if (detail.similar.isNotEmpty() &&
                                                            event.type == KeyEventType.KeyDown &&
                                                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                                                        ) {
                                                            showSimilarPage = true
                                                            true
                                                        } else {
                                                            false
                                                        }
                                                    },
                                                onClick = { viewModel.toggleFavorite() }
                                            )

                                            if (detail.similar.isNotEmpty()) {
                                                Row(
                                                    modifier = Modifier
                                                        .focusProperties { canFocus = false }
                                                        .clickable { showSimilarPage = true }
                                                        .padding(start = 14.dp, top = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.KeyboardArrowDown,
                                                        contentDescription = null,
                                                        tint = Color.White.copy(alpha = 0.55f),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Press down for similar",
                                                        color = Color.White.copy(alpha = 0.55f),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Bottom Metadata Strip (Cast | Director | Genre | Production)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(palette.footerSurface)
                                            .padding(horizontal = 36.dp, vertical = footerVertPad),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                                    ) {
                                        MetadataColumn(
                                            title = "Cast",
                                            value = if (detail.cast.isNotEmpty()) detail.cast.joinToString(", ") else "—",
                                            modifier = Modifier.weight(1.4f)
                                        )
                                        MetadataColumn(
                                            title = if (isTv) "Creator" else "Director",
                                            value = detail.director ?: "—",
                                            modifier = Modifier.weight(0.9f)
                                        )
                                        MetadataColumn(
                                            title = "Genre",
                                            value = if (detail.genres.isNotEmpty()) detail.genres.joinToString(", ") else "—",
                                            modifier = Modifier.weight(1f)
                                        )
                                        MetadataColumn(
                                            title = "Production",
                                            value = if (detail.production.isNotEmpty()) detail.production.joinToString(", ") else (detail.country ?: "—"),
                                            modifier = Modifier.weight(1f)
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 44.dp
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(rowHeight)
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (isFocused) Color(0xFFE5E7EB) else Color.Transparent
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) palette.accent else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedIconSwap(
            icon = icon,
            contentDescription = label,
            tint = if (isFocused) Color(0xFF0A0D12) else Color.White,
            iconSize = 20.dp
        )
        Text(
            text = label,
            color = if (isFocused) Color(0xFF0A0D12) else Color.White,
            fontSize = 15.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MetadataColumn(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = Color(0xFF9CA3AF),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VerticalEpisodeRow(
    episode: EpisodeItem,
    isResumeEpisode: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }

    val stillRequest = remember(episode.stillPath, context) {
        ImageRequest.Builder(context)
            .data(episode.stillPath)
            .size(300, 169)
            .crossfade(false)
            .build()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isFocused) Color.White.copy(alpha = 0.14f) else palette.railSurface)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .width(156.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        ) {
            AsyncImage(
                model = stillRequest,
                contentDescription = episode.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isFocused) palette.accent else Color.Black.copy(alpha = 0.8f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "E${episode.episodeNumber}",
                    color = if (isFocused) palette.onAccent else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${episode.episodeNumber}. ${episode.name}",
                    color = if (isFocused) palette.accent else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                episode.runtime?.let { rt ->
                    Text(
                        text = "• $rt",
                        color = Color(0xFF9CA3AF),
                        fontSize = 12.sp
                    )
                }
                if (isResumeEpisode) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.accentDim)
                            .border(1.dp, palette.accent, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "RESUME",
                            color = palette.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (episode.overview.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = episode.overview,
                    color = Color(0xFFD1D5DB),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isFocused) palette.accent else Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play",
                tint = if (isFocused) palette.onAccent else Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
