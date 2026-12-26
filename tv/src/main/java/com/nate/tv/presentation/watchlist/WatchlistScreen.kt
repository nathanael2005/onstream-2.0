package com.nate.tv.presentation.watchlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.CardContextMenuDialog
import com.nate.tv.ui.components.GlidingFilterTabs
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun WatchlistScreen(
    viewModel: WatchlistViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit = onMediaClick,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current
    var selectedFilter by remember { mutableStateOf("All") }
    var contextMenuItem by remember { mutableStateOf<MediaItem?>(null) }
    val gridFallback = remember { FocusRequester() }

    contextMenuItem?.let { item ->
        CardContextMenuDialog(
            mediaItem = item,
            onPlayNow = { onPlayClick(item) },
            onOpenDetails = { onMediaClick(item) },
            isFavorite = selectedFilter != "Watched",
            onToggleFavorite = if (selectedFilter != "Watched") {
                { viewModel.removeFavorite(item.tmdbId) }
            } else null,
            onDismiss = { contextMenuItem = null }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .padding(horizontal = 36.dp, vertical = 28.dp)
            .focusGroup()
    ) {
        when (val state = uiState) {
            is WatchlistUiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    TvCircularProgressIndicator(color = palette.accent)
                }
            }
            is WatchlistUiState.Success -> {
                if (state.favorites.isEmpty() && state.history.none { it.isFinished }) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Your My List is Empty",
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Save movies and TV series using \"Add to my list\" to watch them later.",
                                color = Color(0xFF9CA3AF),
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            var isBtnFocused by remember { mutableStateOf(false) }
                            val btnMod = if (contentFocusRequester != null) {
                                Modifier.focusRequester(contentFocusRequester)
                            } else {
                                Modifier
                            }
                            Box(
                                modifier = btnMod
                                    .openRailOnLeftEdge(isLeftEdge = true, onOpenRail = onOpenRail)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isBtnFocused) Color.White else palette.accent)
                                    .onFocusChanged { isBtnFocused = it.isFocused || it.hasFocus }
                                    .clickable { onOpenRail?.invoke() }
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Browse Catalog",
                                    color = if (isBtnFocused) Color.Black else palette.onAccent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        val myListItems = remember(state.favorites, state.history, selectedFilter) {
                            when (selectedFilter) {
                                "Watched" -> state.history.filter { it.isFinished }.map { hist ->
                                    MediaItem(
                                        tmdbId = hist.tmdbId,
                                        title = hist.title,
                                        overview = "",
                                        posterPath = hist.posterPath,
                                        backdropPath = null,
                                        releaseYear = "",
                                        genres = emptyList(),
                                        rating = 0.0,
                                        runtime = null,
                                        mediaType = hist.mediaType
                                    )
                                }
                                else -> state.favorites
                                    .filter { fav ->
                                        when (selectedFilter) {
                                            "Movies" -> fav.mediaType != "tv"
                                            "TV Series" -> fav.mediaType == "tv"
                                            else -> true
                                        }
                                    }
                                    .map { fav ->
                                        MediaItem(
                                            tmdbId = fav.tmdbId,
                                            title = fav.title,
                                            overview = "",
                                            posterPath = fav.posterPath,
                                            backdropPath = null,
                                            releaseYear = "",
                                            genres = emptyList(),
                                            rating = 0.0,
                                            runtime = null,
                                            mediaType = fav.mediaType
                                        )
                                    }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$selectedFilter (${myListItems.size})",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )

                            GlidingFilterTabs(
                                options = listOf("All", "Movies", "TV Series", "Watched"),
                                selectedOption = selectedFilter,
                                onSelect = { selectedFilter = it },
                                firstTabFocusRequester = contentFocusRequester,
                                onOpenRail = onOpenRail
                            )
                        }

                        if (myListItems.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No titles in $selectedFilter yet.",
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 15.sp
                                )
                            }
                        } else {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val spacing = 18.dp
                                val minCardWidth = 142.dp
                                val columnCount = (((maxWidth + spacing) / (minCardWidth + spacing)).toInt()).coerceAtLeast(1)

                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(columnCount),
                                    contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                                    horizontalArrangement = Arrangement.spacedBy(spacing),
                                    verticalArrangement = Arrangement.spacedBy(spacing),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .focusGroup()
                                        .focusRestorer { gridFallback }
                                ) {
                                    itemsIndexed(
                                        myListItems,
                                        key = { _, it -> "${it.mediaType}_${it.tmdbId}" }
                                    ) { index, mediaItem ->
                                        val isLeftEdge = (index % columnCount) == 0
                                        MovieCard(
                                            mediaItem = mediaItem,
                                            onClick = { onMediaClick(mediaItem) },
                                            onLongClick = { contextMenuItem = mediaItem },
                                            modifier = Modifier
                                                .then(if (index == 0) Modifier.focusRequester(gridFallback) else Modifier)
                                                .openRailOnLeftEdge(
                                                    isLeftEdge = isLeftEdge,
                                                    onOpenRail = onOpenRail
                                                )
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
