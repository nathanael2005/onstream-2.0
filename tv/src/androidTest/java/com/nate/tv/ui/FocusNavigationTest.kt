package com.nate.tv.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.components.MovieCard
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.navigation.TvNavigationShell
import com.nate.tv.ui.theme.OnStreamTvTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FocusNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleItem(id: String, title: String) = MediaItem(
        tmdbId = id,
        title = title,
        overview = "Overview $id",
        posterPath = null,
        backdropPath = null,
        releaseYear = "2024",
        genres = emptyList(),
        rating = 8.0,
        runtime = null,
        mediaType = "movie"
    )

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun testDownNavigationNeverJumpsToClosedRail() {
        val row1 = listOf(sampleItem("1", "Movie One"), sampleItem("2", "Movie Two"))
        val row2 = listOf(sampleItem("3", "Movie Three"), sampleItem("4", "Movie Four"))
        var railOpened = false

        composeTestRule.setContent {
            OnStreamTvTheme {
                val drawerRequester = remember { FocusRequester() }
                val contentRequester = remember { FocusRequester() }
                var isRailOpen by remember { mutableStateOf(false) }

                TvNavigationShell(
                    currentRoute = "home",
                    isRailOpen = isRailOpen,
                    onOpenRail = {
                        railOpened = true
                        isRailOpen = true
                    },
                    onCloseRail = { isRailOpen = false },
                    onNavigate = {},
                    drawerFocusRequester = drawerRequester,
                    contentFocusRequester = contentRequester
                ) {
                    Column(modifier = Modifier.fillMaxSize().focusGroup()) {
                        val r1Fallback = remember { FocusRequester() }
                        val r2Fallback = remember { FocusRequester() }
                        LazyRow(modifier = Modifier.focusGroup().focusRestorer { r1Fallback }) {
                            itemsIndexed(row1, key = { _, it -> it.tmdbId }) { idx, item ->
                                MovieCard(
                                    mediaItem = item,
                                    onClick = {},
                                    modifier = Modifier
                                        .then(if (idx == 0) Modifier.focusRequester(contentRequester).focusRequester(r1Fallback) else Modifier)
                                        .openRailOnLeftEdge(idx == 0) {
                                            railOpened = true
                                            isRailOpen = true
                                        }
                                )
                            }
                        }
                        LazyRow(modifier = Modifier.focusGroup().focusRestorer { r2Fallback }) {
                            itemsIndexed(row2, key = { _, it -> it.tmdbId }) { idx, item ->
                                MovieCard(
                                    mediaItem = item,
                                    onClick = {},
                                    modifier = Modifier
                                        .then(if (idx == 0) Modifier.focusRequester(r2Fallback) else Modifier)
                                        .openRailOnLeftEdge(idx == 0) {
                                            railOpened = true
                                            isRailOpen = true
                                        }
                                )
                            }
                        }
                    }
                    LaunchedEffect(Unit) {
                        contentRequester.requestFocus()
                    }
                }
            }
        }

        // Start on Movie One -> press Right -> press Down -> rail MUST remain closed!
        composeTestRule.onNodeWithText("Movie One").assertIsFocused()
        composeTestRule.onNodeWithText("Movie One").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeTestRule.onNodeWithText("Movie Two").assertIsFocused()
        composeTestRule.onNodeWithText("Movie Two").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        assertFalse("DPAD_DOWN must never open the left navigation rail", railOpened)

        // Pressing LEFT from column 0 MUST intentionally open the rail
        composeTestRule.onNodeWithText("Movie Three").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        // Only if focus landed on Movie Three (otherwise navigate to Movie One and press Left)
        if (!railOpened) {
            composeTestRule.onNodeWithText("Movie Four").performKeyInput {
                pressKey(Key.DirectionLeft)
            }
            composeTestRule.onNodeWithText("Movie Three").performKeyInput {
                pressKey(Key.DirectionLeft)
            }
        }
        assertTrue("DPAD_LEFT from left-edge item should open the rail", railOpened)
    }
}
