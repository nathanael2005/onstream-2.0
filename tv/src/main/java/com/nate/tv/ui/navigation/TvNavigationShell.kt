package com.nate.tv.ui.navigation

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.tv.ui.theme.LocalAccentPalette
import kotlinx.coroutines.delay

sealed class NavItem(val route: String, val title: String, val icon: ImageVector) {
    data object Search : NavItem("search", "Search", Icons.Outlined.Search)
    data object Categories : NavItem("categories", "Categories", Icons.Outlined.GridView)
    data object Home : NavItem("home", "Home", Icons.Outlined.Home)
    data object Movies : NavItem("movies", "Movies", Icons.Outlined.Movie)
    data object TvShows : NavItem("tv_shows", "TV Series", Icons.Outlined.Tv)
    data object Watchlist : NavItem("watchlist", "My List", Icons.Outlined.AddCircleOutline)
    data object Settings : NavItem("settings", "Settings", Icons.Outlined.Settings)
}

/**
 * Focus-locked overlay left navigation rail for Android TV:
 * - While [isRailOpen] is false, EVERY rail item has `canFocus = false` so pressing
 *   DOWN/UP/OK, scrolling LazyLists, or loading screens can NEVER accidentally jump focus to the rail.
 * - Opens cleanly ONLY when the user explicitly presses DPAD_LEFT on a true left-edge card
 *   (or clicks/taps the rail with an air-mouse).
 * - Content always keeps a fixed 72.dp start padding (ZERO layout reflow when rail expands!).
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun TvNavigationShell(
    currentRoute: String,
    isRailOpen: Boolean,
    isOffline: Boolean = false,
    onOpenRail: () -> Unit,
    onCloseRail: () -> Unit,
    onNavigate: (String) -> Unit,
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    content: @Composable () -> Unit
) {
    val palette = LocalAccentPalette.current
    val primaryItems = remember {
        listOf(
            NavItem.Search,
            NavItem.Categories,
            NavItem.Home,
            NavItem.Movies,
            NavItem.TvShows,
            NavItem.Watchlist
        )
    }
    val allRoutes = remember { primaryItems + NavItem.Settings }
    val itemRequesters = remember { allRoutes.associate { it.route to FocusRequester() } }
    val contentGroupRequester = remember { FocusRequester() }

    // Smooth spring width expansion
    val railWidth by animateDpAsState(
        targetValue = if (isRailOpen) 212.dp else 72.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "rail_width"
    )

    // Deterministically move focus to the active rail item when opened,
    // and cleanly restore focus back to the exact movie/card when closed.
    LaunchedEffect(isRailOpen) {
        if (isRailOpen) {
            delay(40L)
            try {
                (itemRequesters[currentRoute] ?: drawerFocusRequester).requestFocus()
            } catch (_: Exception) {
                runCatching { drawerFocusRequester.requestFocus() }
            }
        } else {
            delay(40L)
            val restored = runCatching { contentGroupRequester.requestFocus(); true }.getOrDefault(false)
            if (!restored) {
                runCatching { contentFocusRequester.requestFocus() }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.appBackground)
    ) {
        // 1. Main Content Container — slides cleanly beside expanded rail (NO overlap!),
        // and uses focusRestorer so DPAD_RIGHT returns straight to your last focused movie.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railWidth)
                .background(palette.appBackground)
                .focusRequester(contentGroupRequester)
                .focusRestorer { contentFocusRequester }
                .focusProperties { canFocus = !isRailOpen }
                .onPreviewKeyEvent {
                    // Prevent scrolling movies behind the rail while navigating the rail itself
                    isRailOpen
                }
                .focusGroup()
        ) {
            content()

            // Subtle offline connectivity banner (non-focusable so it never steals D-pad focus)
            AnimatedVisibility(
                visible = isOffline,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(Color(0xE67F1D1D), CircleShape)
                        .border(1.dp, Color(0xFFF87171), CircleShape)
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Offline — check Wi-Fi connection",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Clickable scrim area over the content pane when expanded (closes rail on air-mouse/touch)
        if (isRailOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = railWidth)
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCloseRail
                    )
            )
        }

        // 2. Overlay Left Navigation Rail (72.dp collapsed -> 212.dp expanded ONLY when intentionally opened)
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(railWidth)
                .background(palette.railSurface.copy(alpha = if (isRailOpen) 0.98f else 0.96f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isRailOpen,
                    onClick = onOpenRail
                )
                .focusGroup()
                .onPreviewKeyEvent { event ->
                    if (isRailOpen && event.type == KeyEventType.KeyDown) {
                        when (event.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onCloseRail()
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
                .padding(vertical = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            // Top Circular Brand Emblem
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.14f))
                        .border(2.dp, palette.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = "Nati TV",
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                AnimatedVisibility(
                    visible = isRailOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = "NATI TV",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp,
                        maxLines = 1
                    )
                }
            }

            // Primary Navigation Stack
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                primaryItems.forEachIndexed { idx, item ->
                    val isHome = item == NavItem.Home
                    val itemReq = itemRequesters.getValue(item.route)
                    val upReq = if (idx > 0) itemRequesters[primaryItems[idx - 1].route] else null
                    val downReq = if (idx < primaryItems.lastIndex) {
                        itemRequesters[primaryItems[idx + 1].route]
                    } else {
                        itemRequesters[NavItem.Settings.route]
                    }

                    NavRailRow(
                        item = item,
                        isSelected = currentRoute == item.route,
                        isRailExpanded = isRailOpen,
                        modifier = Modifier
                            .focusRequester(itemReq)
                            .then(if (isHome) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                        upRequester = upReq,
                        downRequester = downReq,
                        contentFocusRequester = contentFocusRequester,
                        onClick = {
                            onNavigate(item.route)
                            onCloseRail()
                        }
                    )
                }
            }

            // Bottom Pinned Settings Entry
            NavRailRow(
                item = NavItem.Settings,
                isSelected = currentRoute == NavItem.Settings.route,
                isRailExpanded = isRailOpen,
                modifier = Modifier.focusRequester(itemRequesters.getValue(NavItem.Settings.route)),
                upRequester = itemRequesters[primaryItems.last().route],
                downRequester = null,
                contentFocusRequester = contentFocusRequester,
                onClick = {
                    onNavigate(NavItem.Settings.route)
                    onCloseRail()
                }
            )
        }

        // Subtle divider at collapsed edge
        if (!isRailOpen) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(start = 72.dp)
                    .width(1.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NavRailRow(
    item: NavItem,
    isSelected: Boolean,
    isRailExpanded: Boolean,
    upRequester: FocusRequester?,
    downRequester: FocusRequester?,
    contentFocusRequester: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .focusProperties {
                // Only accept focus when rail is open; let DPAD_RIGHT hand off cleanly via onCloseRail() + focusRestorer
                canFocus = isRailExpanded
                if (isRailExpanded) {
                    if (upRequester != null) up = upRequester
                    if (downRequester != null) down = downRequester
                }
            }
            .background(
                when {
                    isFocused && isRailExpanded -> Color.White.copy(alpha = 0.16f)
                    isSelected -> Color.White.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(enabled = isRailExpanded, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(
                    when {
                        isFocused && isRailExpanded -> palette.accent
                        isSelected -> palette.accent.copy(alpha = 0.78f)
                        else -> Color.Transparent
                    }
                )
        )

        Spacer(modifier = Modifier.width(19.dp))

        Icon(
            imageVector = item.icon,
            contentDescription = item.title,
            tint = when {
                isFocused && isRailExpanded -> palette.accent
                isSelected -> Color.White
                else -> Color(0xFF9CA3AF)
            },
            modifier = Modifier.size(23.dp)
        )

        if (isRailExpanded) {
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = item.title,
                color = when {
                    isFocused -> palette.accent
                    isSelected -> Color.White
                    else -> Color(0xFFD1D5DB)
                },
                fontSize = 15.sp,
                fontWeight = if (isFocused || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}
