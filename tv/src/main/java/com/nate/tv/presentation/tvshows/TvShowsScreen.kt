package com.nate.tv.presentation.tvshows

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.CardContextMenuDialog
import com.nate.tv.ui.components.CatalogSkeletonScreen
import com.nate.tv.ui.components.HeroBanner
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun TvShowsScreen(
    viewModel: TvShowsViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current
    var contextMenuItem by remember { mutableStateOf<MediaItem?>(null) }

    contextMenuItem?.let { item ->
        CardContextMenuDialog(
            mediaItem = item,
            onPlayNow = { onPlayClick(item) },
            onOpenDetails = { onMediaClick(item) },
            onDismiss = { contextMenuItem = null }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .focusGroup()
    ) {
        when (val state = uiState) {
            is TvShowsUiState.Loading -> {
                CatalogSkeletonScreen()
            }
            is TvShowsUiState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Error: ${state.message}",
                        color = Color(0xFFEF4444),
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.loadTvShows() },
                        modifier = Modifier
                            .then(if (contentFocusRequester != null) Modifier.focusRequester(contentFocusRequester) else Modifier)
                            .openRailOnLeftEdge(isLeftEdge = true, onOpenRail = onOpenRail),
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
            is TvShowsUiState.Success -> {
                val listState = rememberLazyListState()
                val pendingHeroState = remember(state.featured) { mutableStateOf(state.featured) }
                val activeHeroState = remember(state.featured) { mutableStateOf(state.featured) }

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
                    item(key = "tv_hero") {
                        HeroBanner(
                            mediaItem = activeHeroState.value ?: state.featured,
                            onPlayClick = onPlayClick,
                            onDetailsClick = onMediaClick,
                            playFocusRequester = contentFocusRequester,
                            onOpenRail = onOpenRail
                        )
                    }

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
                                        onLongClick = { contextMenuItem = item },
                                        onFocused = { pendingHeroState.value = it },
                                        modifier = Modifier
                                            .then(if (index == 0) Modifier.focusRequester(rowFallback) else Modifier)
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
