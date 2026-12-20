package com.nate.tv.presentation.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
fun SearchScreen(
    viewModel: SearchViewModel,
    onMediaClick: (MediaItem) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val query by viewModel.query.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current

    val keyboardRows = listOf(
        listOf("A", "B", "C", "D", "E", "F"),
        listOf("G", "H", "I", "J", "K", "L"),
        listOf("M", "N", "O", "P", "Q", "R"),
        listOf("S", "T", "U", "V", "W", "X"),
        listOf("Y", "Z", "1", "2", "3", "4"),
        listOf("5", "6", "7", "8", "9", "0"),
        listOf("SPACE", "BACKSPACE", "CLEAR")
    )

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .padding(horizontal = 36.dp, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        // Left Column: Search Bar & TV Keyboard
        Column(
            modifier = Modifier
                .width(320.dp)
                .fillMaxHeight()
        ) {
            // Search Input Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.railSurface)
                    .border(1.5.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (query.isEmpty()) "Type movie or series name..." else query,
                    color = if (query.isEmpty()) Color(0xFF9CA3AF) else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // TV Keyboard Grid
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keyboardRows.forEachIndexed { rowIndex, rowKeys ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowKeys.forEachIndexed { keyIndex, keyText ->
                            var isKeyFocused by remember { mutableStateOf(false) }
                            val isActionKey = keyText.length > 1
                            val keyWidth = if (isActionKey) Modifier.weight(1f) else Modifier.size(42.dp)

                            val keyModifier = if (keyIndex == 0) {
                                keyWidth
                                    .then(if (rowIndex == 0 && contentFocusRequester != null) Modifier.focusRequester(contentFocusRequester) else Modifier)
                                    .focusProperties {
                                        left = drawerFocusRequester
                                    }
                            } else {
                                keyWidth
                            }

                            Box(
                                modifier = keyModifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isKeyFocused) palette.accent
                                        else palette.railSurface
                                    )
                                    .border(
                                        width = if (isKeyFocused) 1.5.dp else 1.dp,
                                        color = if (isKeyFocused) Color.White else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .onFocusChanged { isKeyFocused = it.isFocused || it.hasFocus }
                                    .clickable {
                                        when (keyText) {
                                            "SPACE" -> viewModel.appendCharacter(" ")
                                            "BACKSPACE" -> viewModel.deleteLastCharacter()
                                            "CLEAR" -> viewModel.clearQuery()
                                            else -> viewModel.appendCharacter(keyText.lowercase())
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = when (keyText) {
                                        "SPACE" -> "Space"
                                        "BACKSPACE" -> "Del"
                                        "CLEAR" -> "Clear"
                                        else -> keyText
                                    },
                                    color = if (isKeyFocused) palette.onAccent else Color.White,
                                    fontSize = if (isActionKey) 11.sp else 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right Column: Search Results Grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            when (val state = uiState) {
                is SearchUiState.Idle -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Search movies & TV series",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Use the keyboard on the left or pick a quick topic below",
                            color = Color(0xFF9CA3AF),
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        val quickTopics = listOf("Action", "Marvel", "Sci-Fi", "Comedy", "Thriller", "Anime")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            quickTopics.forEach { topic ->
                                var chipFocused by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (chipFocused) palette.accent else palette.railSurface)
                                        .border(
                                            width = if (chipFocused) 2.dp else 1.dp,
                                            color = if (chipFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .onFocusChanged { chipFocused = it.isFocused || it.hasFocus }
                                        .clickable { viewModel.onQueryChange(topic) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = topic,
                                        color = if (chipFocused) palette.onAccent else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
                is SearchUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        TvCircularProgressIndicator(color = palette.accent)
                    }
                }
                is SearchUiState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.message,
                            color = Color(0xFFEF4444),
                            fontSize = 16.sp
                        )
                    }
                }
                is SearchUiState.Success -> {
                    if (state.results.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No results found for \"${state.query}\"",
                                color = Color(0xFF9CA3AF),
                                fontSize = 16.sp
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 142.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.results, key = { it.tmdbId }) { item ->
                                MovieCard(
                                    mediaItem = item,
                                    onClick = { onMediaClick(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
