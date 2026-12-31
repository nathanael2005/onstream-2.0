package com.nate.tv.presentation.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.TvCircularProgressIndicator
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onMediaClick: (MediaItem) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val query by viewModel.query.collectAsState()
    val recentQueries by viewModel.recentQueries.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val palette = LocalAccentPalette.current
    val keyboardAnchor = remember { FocusRequester() }
    val resultsAnchor = remember { FocusRequester() }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.onQueryChange(spoken)
                viewModel.commitQuery(spoken)
            }
        }
    }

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
            .padding(horizontal = 36.dp, vertical = 28.dp)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        // Left Column: Search Bar + Voice Button & TV Keyboard
        Column(
            modifier = Modifier
                .width(320.dp)
                .fillMaxHeight()
                .focusGroup()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.railSurface)
                        .border(1.5.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (query.isEmpty()) "Type or speak title..." else query,
                        color = if (query.isEmpty()) Color(0xFF9CA3AF) else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }

                // Voice Search Button (uses native Android TV RecognizerIntent!)
                var isMicFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isMicFocused) palette.accent else palette.railSurface)
                        .border(
                            width = if (isMicFocused) 2.dp else 1.5.dp,
                            color = if (isMicFocused) Color.White else palette.accent.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .onFocusChanged { isMicFocused = it.isFocused || it.hasFocus }
                        .clickable {
                            runCatching {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Search movies & series")
                                }
                                voiceLauncher.launch(intent)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Voice Search",
                        tint = if (isMicFocused) palette.onAccent else palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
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

                            val keyModifier = keyWidth
                                .then(if (rowIndex == 0 && keyIndex == 0) Modifier.focusRequester(keyboardAnchor) else Modifier)
                                .then(
                                    if (rowIndex == 0 && keyIndex == 0 && contentFocusRequester != null) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .openRailOnLeftEdge(isLeftEdge = keyIndex == 0, onOpenRail = onOpenRail)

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

            if (recentQueries.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Searches",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    var isClearFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isClearFocused) palette.accent else palette.railSurface)
                            .border(
                                width = if (isClearFocused) 1.5.dp else 1.dp,
                                color = if (isClearFocused) Color.White else Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .onFocusChanged { isClearFocused = it.isFocused || it.hasFocus }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown &&
                                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                ) {
                                    viewModel.clearHistory()
                                    runCatching { keyboardAnchor.requestFocus() }
                                    true
                                } else false
                            }
                            .clickable {
                                viewModel.clearHistory()
                                runCatching { keyboardAnchor.requestFocus() }
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Clear",
                            color = if (isClearFocused) palette.onAccent else Color(0xFFD1D5DB),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    recentQueries.take(5).forEach { pastQuery ->
                        var isChipFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isChipFocused) palette.accent else palette.railSurface)
                                .border(
                                    width = if (isChipFocused) 1.5.dp else 1.dp,
                                    color = if (isChipFocused) Color.White else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .onFocusChanged { isChipFocused = it.isFocused || it.hasFocus }
                                .clickable { viewModel.onQueryChange(pastQuery) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = pastQuery,
                                color = if (isChipFocused) palette.onAccent else Color(0xFFD1D5DB),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Right Column: Search Results Grid with deterministic keyboard return bridge
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusGroup()
        ) {
            when (val state = uiState) {
                is SearchUiState.Idle -> {
                    if (state.trending.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            TvCircularProgressIndicator(color = palette.accent)
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = "Trending Now",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                            SearchResultsGrid(
                                items = state.trending,
                                keyPrefix = "tr_",
                                onMediaClick = onMediaClick,
                                keyboardAnchor = keyboardAnchor,
                                resultsAnchor = resultsAnchor
                            )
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
                        SearchResultsGrid(
                            items = state.results,
                            keyPrefix = "sr_",
                            onMediaClick = { item ->
                                viewModel.commitQuery(state.query)
                                onMediaClick(item)
                            },
                            keyboardAnchor = keyboardAnchor,
                            resultsAnchor = resultsAnchor
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SearchResultsGrid(
    items: List<MediaItem>,
    keyPrefix: String,
    onMediaClick: (MediaItem) -> Unit,
    keyboardAnchor: FocusRequester,
    resultsAnchor: FocusRequester
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val spacing = 18.dp
        val minCardWidth = 142.dp
        val columnCount = (((maxWidth + spacing) / (minCardWidth + spacing)).toInt()).coerceAtLeast(1)

        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier
                .fillMaxSize()
                .focusGroup()
                .focusRestorer { resultsAnchor }
        ) {
            itemsIndexed(
                items = items,
                // Include mediaType so Movie ID == TV ID NEVER collides!
                key = { _, item -> "${keyPrefix}${item.mediaType}_${item.tmdbId}" }
            ) { index, item ->
                val isLeftEdge = (index % columnCount) == 0
                MovieCard(
                    mediaItem = item,
                    onClick = { onMediaClick(item) },
                    modifier = Modifier
                        .then(if (index == 0) Modifier.focusRequester(resultsAnchor) else Modifier)
                        .then(
                            if (isLeftEdge) {
                                Modifier.onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                                    ) {
                                        try {
                                            keyboardAnchor.requestFocus()
                                        } catch (_: Exception) {}
                                        true
                                    } else {
                                        false
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}
