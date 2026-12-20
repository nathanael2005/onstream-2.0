package com.nate.tv.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.tv.ui.theme.LocalAccentPalette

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
 * Minimized-while-browsing overlay left navigation rail:
 * - Content always keeps a fixed 72.dp start padding (ZERO layout reflow when rail expands!)
 * - Focusing the rail smoothly overlays the expanded 210.dp sidebar with crisp labels.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvNavigationShell(
    currentRoute: String,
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
    var isRailExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.appBackground)
    ) {
        // 1. Main Content (fixed 72.dp offset -> never re-measures when rail opens!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 72.dp)
                .background(palette.appBackground)
        ) {
            content()
        }

        // Subtle scrim behind expanded rail
        if (isRailExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            )
        }

        // 2. Overlay Left Navigation Rail (72.dp collapsed -> 212.dp expanded on focus)
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (isRailExpanded) 212.dp else 72.dp)
                .background(palette.railSurface.copy(alpha = if (isRailExpanded) 0.98f else 0.96f))
                .onFocusChanged { isRailExpanded = it.hasFocus || it.isFocused }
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
                    visible = isRailExpanded,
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
                primaryItems.forEach { item ->
                    val isHome = item == NavItem.Home
                    NavRailRow(
                        item = item,
                        isSelected = currentRoute == item.route,
                        isRailExpanded = isRailExpanded,
                        modifier = if (isHome) Modifier.focusRequester(drawerFocusRequester) else Modifier,
                        contentFocusRequester = contentFocusRequester,
                        onClick = { onNavigate(item.route) }
                    )
                }
            }

            // Bottom Pinned Settings Entry
            NavRailRow(
                item = NavItem.Settings,
                isSelected = currentRoute == NavItem.Settings.route,
                isRailExpanded = isRailExpanded,
                contentFocusRequester = contentFocusRequester,
                onClick = { onNavigate(NavItem.Settings.route) }
            )
        }

        // Subtle divider at collapsed edge
        if (!isRailExpanded) {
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
            .background(
                when {
                    isFocused -> Color.White.copy(alpha = 0.16f)
                    isSelected -> Color.White.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .focusProperties { right = contentFocusRequester }
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(
                    when {
                        isFocused -> palette.accent
                        isSelected -> palette.accent.copy(alpha = 0.7f)
                        else -> Color.Transparent
                    }
                )
        )

        Spacer(modifier = Modifier.width(19.dp))

        Icon(
            imageVector = item.icon,
            contentDescription = item.title,
            tint = when {
                isFocused -> palette.accent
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
