package com.nate.tv.presentation.settings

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.core.data.local.PlayerPreferences
import com.nate.core.data.local.PlayerSettings
import com.nate.core.data.player.ProviderHealthTracker
import com.nate.core.data.player.StreamCache
import com.nate.tv.BuildConfig
import coil.imageLoader
import com.nate.tv.ui.components.TvDialogSheet
import com.nate.tv.ui.components.TvOptionRow
import com.nate.tv.ui.components.openRailOnLeftEdge
import com.nate.tv.ui.theme.AppThemes
import com.nate.tv.ui.theme.LocalAccentPalette
import com.nate.tv.updater.AppUpdateInfo
import com.nate.tv.updater.AppUpdater
import com.nate.tv.updater.UpdateDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppSettingsScreen(
    drawerFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    accountEmail: String? = null,
    isGuest: Boolean = false,
    onSignOut: () -> Unit = {},
    onOpenSignIn: () -> Unit = {},
    onOpenRail: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context.applicationContext) }
    val settings by prefs.settingsFlow.collectAsState(initial = PlayerSettings())
    val palette = LocalAccentPalette.current
    val scope = rememberCoroutineScope()
    var updateStatus by remember { mutableStateOf("v${BuildConfig.VERSION_NAME}") }
    var foundUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var cacheStatus by remember { mutableStateOf("Ready") }
    var healthStatus by remember {
        val count = ProviderHealthTracker.getAllStats().size
        mutableStateOf(if (count > 0) "$count tracked" else "Default")
    }

    foundUpdate?.let { update ->
        UpdateDialog(
            updateInfo = update,
            onDismiss = { foundUpdate = null }
        )
    }

    if (showSignOutConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            try {
                cancelFocus.requestFocus()
            } catch (_: Exception) {}
        }
        TvDialogSheet(
            title = "Sign Out?",
            subtitle = "You'll be returned to the sign-in screen and local synced data will be cleared on this TV.",
            width = 430.dp,
            onDismiss = { showSignOutConfirm = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvOptionRow(
                    title = "Cancel",
                    modifier = Modifier.focusRequester(cancelFocus),
                    onClick = { showSignOutConfirm = false }
                )
                TvOptionRow(
                    title = "Sign Out",
                    description = accountEmail ?: "",
                    badge = "EXIT",
                    isSelected = true,
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    }
                )
            }
        }
    }

    if (showClearCacheConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            try {
                cancelFocus.requestFocus()
            } catch (_: Exception) {}
        }
        TvDialogSheet(
            title = "Clear All Caches?",
            subtitle = "Clears cached stream URLs, manifests, and poster images.",
            width = 430.dp,
            onDismiss = { showClearCacheConfirm = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvOptionRow(
                    title = "Cancel",
                    modifier = Modifier.focusRequester(cancelFocus),
                    onClick = { showClearCacheConfirm = false }
                )
                TvOptionRow(
                    title = "Clear Caches",
                    description = "Frees memory & forces fresh streams",
                    badge = "CLEAR",
                    isSelected = true,
                    onClick = {
                        showClearCacheConfirm = false
                        StreamCache.clearAll()
                        context.imageLoader.memoryCache?.clear()
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { context.imageLoader.diskCache?.clear() }
                        }
                        cacheStatus = "Cleared"
                    }
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            contentFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.appBackground)
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(28.dp)
            )
            Column {
                Text(
                    text = "App & Player Settings",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Customize theme colors, audio mastering, frame-rate matching, subtitles & playback defaults",
                    color = Color(0xFF9CA3AF),
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 0. Account & Private Sync
            item {
                SettingsSectionHeader(
                    icon = Icons.Outlined.PersonOutline,
                    title = "Account & Sign In"
                )
                Spacer(modifier = Modifier.height(10.dp))
                val signedIn = !accountEmail.isNullOrBlank()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsOptionRow(
                        label = if (signedIn) "Account: $accountEmail" else "Status: Guest Mode",
                        value = if (signedIn) "Signed In (Synced)" else "Not Signed In",
                        onOpenRail = onOpenRail,
                        modifier = Modifier.focusRequester(contentFocusRequester),
                        onClick = {
                            if (signedIn) showSignOutConfirm = true else onOpenSignIn()
                        }
                    )
                    if (signedIn) {
                        SettingsOptionRow(
                            label = "Sign Out of Account",
                            value = "Sign Out",
                            onOpenRail = onOpenRail,
                            onClick = { showSignOutConfirm = true }
                        )
                    } else {
                        SettingsOptionRow(
                            label = "Sign In or Create Account",
                            value = "Sign In",
                            onOpenRail = onOpenRail,
                            onClick = onOpenSignIn
                        )
                    }
                }
            }

            // 1. App Theme Accent Picker
            item {
                SettingsSectionHeader(
                    icon = Icons.Outlined.Palette,
                    title = "App & Player Theme Accent"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlayerSettings.THEME_COLORS.chunked(5).forEach { rowThemes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowThemes.forEachIndexed { idx, themeName ->
                                val themePalette = AppThemes.forName(themeName)
                                val isSelected = settings.appThemeColor == themeName
                                var isFocused by remember { mutableStateOf(false) }

                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .openRailOnLeftEdge(isLeftEdge = idx == 0, onOpenRail = onOpenRail)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                isFocused -> Color.White.copy(alpha = 0.16f)
                                                isSelected -> palette.accentDim
                                                else -> palette.railSurface
                                            }
                                        )
                                        .border(
                                            width = if (isFocused) 2.5.dp else if (isSelected) 1.5.dp else 1.dp,
                                            color = when {
                                                isFocused -> Color.White
                                                isSelected -> themePalette.accent
                                                else -> Color.White.copy(alpha = 0.10f)
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                                        .clickable {
                                            scope.launch {
                                                prefs.update { it.copy(appThemeColor = themeName) }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(themePalette.accent)
                                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = themePalette.onAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = themeName,
                                            color = if (isFocused || isSelected) Color.White else Color(0xFFD1D5DB),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = if (isSelected) "Active" else "Select",
                                            color = if (isSelected) themePalette.accent else Color(0xFF6B7280),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Subtitle Defaults + Live Preview
            item {
                SettingsSectionHeader(
                    icon = Icons.Outlined.Subtitles,
                    title = "Subtitle Appearance & Auto-Download"
                )
                Spacer(modifier = Modifier.height(10.dp))

                val previewColor = when (settings.subtitleColor) {
                    "Yellow" -> Color(0xFFFFEA00)
                    "Cyan" -> Color(0xFF00E5FF)
                    "Green" -> Color(0xFF69F0AE)
                    else -> Color.White
                }
                val previewSize = when (settings.subtitleSize) {
                    "Small" -> 14.sp
                    "Large" -> 21.sp
                    "Extra Large" -> 24.sp
                    else -> 17.sp
                }
                val previewAlpha = (settings.subtitleBackgroundOpacity / 100f).coerceIn(0f, 0.9f)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.railSurface)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(vertical = 14.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = previewAlpha))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Subtitle Preview • Auto-downloaded in English",
                            color = previewColor,
                            fontSize = previewSize,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsOptionRow(
                        label = "Auto-Enable Subtitles",
                        value = if (settings.autoEnableSubtitles) "On" else "Off",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch { prefs.update { it.copy(autoEnableSubtitles = !it.autoEnableSubtitles) } }
                        }
                    )
                    SettingsOptionRow(
                        label = "Subtitle Color",
                        value = settings.subtitleColor,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.COLORS[(PlayerSettings.COLORS.indexOf(s.subtitleColor) + 1) % PlayerSettings.COLORS.size]
                                    s.copy(subtitleColor = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Subtitle Size",
                        value = settings.subtitleSize,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.SIZES[(PlayerSettings.SIZES.indexOf(s.subtitleSize) + 1) % PlayerSettings.SIZES.size]
                                    s.copy(subtitleSize = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Vertical Position",
                        value = settings.subtitlePosition,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.POSITIONS[(PlayerSettings.POSITIONS.indexOf(s.subtitlePosition) + 1) % PlayerSettings.POSITIONS.size]
                                    s.copy(subtitlePosition = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Background Opacity",
                        value = "${settings.subtitleBackgroundOpacity}%",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.OPACITIES[(PlayerSettings.OPACITIES.indexOf(s.subtitleBackgroundOpacity) + 1) % PlayerSettings.OPACITIES.size]
                                    s.copy(subtitleBackgroundOpacity = next)
                                }
                            }
                        }
                    )
                }
            }

            // 3. Playback, Cinema Audio & HDMI Frame Rate Matching
            item {
                SettingsSectionHeader(
                    icon = Icons.Outlined.Speed,
                    title = "Playback, Audio & TV Display"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsOptionRow(
                        label = "Audio Mastering Mode",
                        value = settings.audioMode,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.AUDIO_MODES[(PlayerSettings.AUDIO_MODES.indexOf(s.audioMode) + 1) % PlayerSettings.AUDIO_MODES.size]
                                    s.copy(audioMode = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Preferred Video Quality",
                        value = settings.preferredQuality,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.QUALITIES[(PlayerSettings.QUALITIES.indexOf(s.preferredQuality) + 1) % PlayerSettings.QUALITIES.size]
                                    s.copy(preferredQuality = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Match Content Frame Rate (24p Cinema)",
                        value = if (settings.frameRateMatchEnabled) "On" else "Off",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch { prefs.update { it.copy(frameRateMatchEnabled = !it.frameRateMatchEnabled) } }
                        }
                    )
                    SettingsOptionRow(
                        label = "Show Local Time in Player (Top-Right)",
                        value = if (settings.showClockInPlayer) "On" else "Off",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch { prefs.update { it.copy(showClockInPlayer = !it.showClockInPlayer) } }
                        }
                    )
                    SettingsOptionRow(
                        label = "Auto-Skip Intro (TV Series)",
                        value = if (settings.autoSkipIntro) "On" else "Off",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch { prefs.update { it.copy(autoSkipIntro = !it.autoSkipIntro) } }
                        }
                    )
                    SettingsOptionRow(
                        label = "Default Playback Speed",
                        value = "${settings.defaultPlaybackSpeed}x",
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.SPEEDS[(PlayerSettings.SPEEDS.indexOf(s.defaultPlaybackSpeed) + 1) % PlayerSettings.SPEEDS.size]
                                    s.copy(defaultPlaybackSpeed = next)
                                }
                            }
                        }
                    )
                    SettingsOptionRow(
                        label = "Default Aspect Ratio",
                        value = settings.defaultAspectRatio,
                        onOpenRail = onOpenRail,
                        onClick = {
                            scope.launch {
                                prefs.update { s ->
                                    val next = PlayerSettings.ASPECT_RATIOS[(PlayerSettings.ASPECT_RATIOS.indexOf(s.defaultAspectRatio) + 1) % PlayerSettings.ASPECT_RATIOS.size]
                                    s.copy(defaultAspectRatio = next)
                                }
                            }
                        }
                    )
                }
            }

            // 4. Diagnostics & Storage Cache
            item {
                val rt = Runtime.getRuntime()
                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                val maxMb = rt.maxMemory() / (1024 * 1024)
                SettingsSectionHeader(
                    icon = Icons.Outlined.Storage,
                    title = "Cache & Diagnostics"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsOptionRow(
                        label = "Clear Stream & Image Cache",
                        value = cacheStatus,
                        onOpenRail = onOpenRail,
                        onClick = { showClearCacheConfirm = true }
                    )
                    SettingsOptionRow(
                        label = "Reset Server Health Rankings",
                        value = healthStatus,
                        onOpenRail = onOpenRail,
                        onClick = {
                            ProviderHealthTracker.resetAll(context)
                            healthStatus = "Reset"
                        }
                    )
                    SettingsOptionRow(
                        label = "App Memory Usage (Heap)",
                        value = "${usedMb}MB / ${maxMb}MB",
                        onOpenRail = onOpenRail,
                        onClick = {}
                    )
                }
            }

            // 5. App Updates
            item {
                SettingsSectionHeader(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "App Updates"
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsOptionRow(
                    label = "Check for Updates",
                    value = updateStatus,
                    onOpenRail = onOpenRail,
                    onClick = {
                        updateStatus = "Checking..."
                        scope.launch {
                            val update = AppUpdater.checkForUpdate(BuildConfig.VERSION_CODE)
                            if (update != null) {
                                updateStatus = "v${update.versionName} Available"
                                foundUpdate = update
                            } else {
                                updateStatus = "Up to date (v${BuildConfig.VERSION_NAME})"
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String
) {
    val palette = LocalAccentPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            color = palette.accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsOptionRow(
    label: String,
    value: String,
    onOpenRail: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .openRailOnLeftEdge(isLeftEdge = true, onOpenRail = onOpenRail)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) Color.White.copy(alpha = 0.16f) else palette.railSurface)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isFocused) palette.accent else palette.accentDim)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = value,
                color = if (isFocused) palette.onAccent else palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
