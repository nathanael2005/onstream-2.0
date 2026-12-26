package com.nate.tv.presentation.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.GlidingFilterTabs
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun CategoriesScreen(
    viewModel: CategoriesViewModel,
    onMediaClick: (MediaItem) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    val uiState by viewModel.uiState.collectAsState()
    val gridState = rememberLazyGridState()
    val fallbackGridFocus = remember { FocusRequester() }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 8
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadMore()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .padding(horizontal = 36.dp, vertical = 26.dp)
            .focusGroup()
    ) {
        Text(
            text = "Categories",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Most popular & top-rated ${uiState.selectedCategory.label} movies and series — scroll down for more",
            color = Color(0xFF9CA3AF),
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        GlidingFilterTabs(
            options = viewModel.categories.map { it.label },
            selectedOption = uiState.selectedCategory.label,
            onSelect = { label ->
                viewModel.categories.firstOrNull { it.label == label }?.let { opt ->
                    viewModel.selectCategory(opt)
                }
            },
            firstTabFocusRequester = contentFocusRequester,
            onOpenRail = onOpenRail
        )

        Spacer(modifier = Modifier.height(18.dp))

        when {
            uiState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TvCircularProgressIndicator(color = palette.accent)
                }
            }
            uiState.errorMessage != null && uiState.items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = uiState.errorMessage ?: "Failed to load",
                        color = Color(0xFFEF4444),
                        fontSize = 16.sp
                    )
                }
            }
            else -> {
                // Compute TRUE column count dynamically (fixes hardcoded `index % 5 == 0` jump bug!)
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val spacing = 18.dp
                    val minCardWidth = 142.dp
                    val columnCount = (((maxWidth + spacing) / (minCardWidth + spacing)).toInt()).coerceAtLeast(1)

                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columnCount),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .focusRestorer { fallbackGridFocus }
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> "${item.mediaType}_${item.tmdbId}" }
                        ) { index, item ->
                            val isLeftEdge = (index % columnCount) == 0
                            MovieCard(
                                mediaItem = item,
                                onClick = { onMediaClick(item) },
                                modifier = Modifier
                                    .then(if (index == 0) Modifier.focusRequester(fallbackGridFocus) else Modifier)
                                    .openRailOnLeftEdge(
                                        isLeftEdge = isLeftEdge,
                                        onOpenRail = onOpenRail
                                    )
                            )
                        }

                        if (uiState.isLoadingMore) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TvCircularProgressIndicator(
                                        color = palette.accent,
                                        modifier = Modifier.size(36.dp)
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
