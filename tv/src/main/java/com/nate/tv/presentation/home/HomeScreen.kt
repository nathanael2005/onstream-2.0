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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import com.nate.tv.ui.components.HeroBanner
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    contentFocusRequester: FocusRequester,
    drawerFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
    ) {
        when (val state = uiState) {
            is HomeUiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    TvCircularProgressIndicator(color = palette.accent)
                }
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
                val pendingHeroState = remember(defaultHero) { mutableStateOf(defaultHero) }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 28.dp,
                        end = 28.dp,
                        top = 16.dp,
                        bottom = 48.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    // 1. Dynamic Full-Bleed Featured Spotlight (isolated & debounced so scrolling never lags)
                    item {
                        val pending = pendingHeroState.value
                        val activeHero = remember(defaultHero) { mutableStateOf(defaultHero) }
                        LaunchedEffect(pending) {
                            kotlinx.coroutines.delay(260L)
                            activeHero.value = pending
                        }
                        HeroBanner(
                            mediaItem = activeHero.value ?: defaultHero,
                            onPlayClick = onPlayClick,
                            onDetailsClick = onMediaClick,
                            playFocusRequester = contentFocusRequester
                        )
                    }

                    // 2. Continue Watching Row (only on Home screen when resume history exists)
                    if (state.continueWatching.isNotEmpty()) {
                        item {
                            Column {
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
                                            .clickable { viewModel.clearContinueWatching() }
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
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                ) {
                                    itemsIndexed(state.continueWatching, key = { _, h -> "cw_${h.tmdbId}" }) { index, hist ->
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
                                        val itemModifier = if (index == 0) {
                                            Modifier.focusProperties { left = drawerFocusRequester }
                                        } else Modifier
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

                    // 3. Curated HD & Newest-First Categories
                    itemsIndexed(state.categories, key = { _, cat -> cat.id }) { _, category ->
                        Column {
                            Text(
                                text = category.name,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 10.dp, start = 4.dp)
                            )
                            val rowState = rememberSaveable(category.id, saver = LazyListState.Saver) {
                                LazyListState()
                            }
                            LazyRow(
                                state = rowState,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                itemsIndexed(category.items, key = { _, item -> "${category.id}_${item.tmdbId}" }) { index, item ->
                                    val itemModifier = if (index == 0) {
                                        Modifier.focusProperties { left = drawerFocusRequester }
                                    } else Modifier
                                    MovieCard(
                                        mediaItem = item,
                                        onClick = { onMediaClick(item) },
                                        onFocused = { pendingHeroState.value = it },
                                        modifier = itemModifier
                                    )
                                }
                            }
                        }
                    }

                    // 4. Trending Today (HD Filtered)
                    if (state.trending.isNotEmpty()) {
                        item {
                            Column {
                                Text(
                                    text = "Trending Today",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 10.dp, start = 4.dp)
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                ) {
                                    itemsIndexed(state.trending, key = { _, item -> "tr_${item.tmdbId}" }) { index, item ->
                                        val itemModifier = if (index == 0) {
                                            Modifier.focusProperties { left = drawerFocusRequester }
                                        } else Modifier
                                        MovieCard(
                                            mediaItem = item,
                                            onClick = { onMediaClick(item) },
                                            onFocused = { pendingHeroState.value = it },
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
    }
}
