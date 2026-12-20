package com.nate.tv.presentation.watchlist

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WatchlistScreen(
    viewModel: WatchlistViewModel,
    onMediaClick: (MediaItem) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current
    var selectedFilter by remember { mutableStateOf("All") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .padding(horizontal = 36.dp, vertical = 28.dp)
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
                if (state.favorites.isEmpty()) {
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
                            } else Modifier
                            Box(
                                modifier = btnMod
                                    .focusProperties { left = drawerFocusRequester }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isBtnFocused) Color.White else palette.accent)
                                    .onFocusChanged { isBtnFocused = it.isFocused || it.hasFocus }
                                    .clickable {
                                        try {
                                            drawerFocusRequester.requestFocus()
                                        } catch (_: Exception) {}
                                    }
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
                        val myListItems = remember(state.favorites, selectedFilter) {
                            state.favorites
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "My List (${myListItems.size})",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf("All", "Movies", "TV Series").forEach { filter ->
                                    val isSelected = selectedFilter == filter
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
                                            .clickable { selectedFilter = filter }
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = filter,
                                            color = when {
                                                isFocused -> palette.onAccent
                                                isSelected -> palette.accent
                                                else -> Color(0xFFD1D5DB)
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 142.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(myListItems, key = { _, it -> it.tmdbId }) { index, mediaItem ->
                                val itemModifier = Modifier
                                    .then(if (index == 0 && contentFocusRequester != null) Modifier.focusRequester(contentFocusRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0) left = drawerFocusRequester
                                    }
                                MovieCard(
                                    mediaItem = mediaItem,
                                    onClick = { onMediaClick(mediaItem) },
                                    modifier = itemModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
