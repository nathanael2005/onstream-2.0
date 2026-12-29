package com.nate.tv.presentation.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.data.local.PlayerSettings
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsDialog(
    playbackSpeed: Float,
    aspectRatioMode: String,
    playerSettings: PlayerSettings,
    onOpenServerSelector: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenAudioTracks: () -> Unit,
    onToggleSpeed: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onCycleAudioMode: () -> Unit = {},
    onToggleFrameRateMatch: () -> Unit = {},
    onToggleShowClock: () -> Unit = {},
    sleepTimerLabel: String = "Off",
    onCycleSleepTimer: () -> Unit = {},
    onOpenExternalPlayer: (() -> Unit)? = null,
    onToggleNerdStats: () -> Unit = {},
    onToggleAutoSubtitles: () -> Unit,
    onCycleSubtitleColor: () -> Unit,
    onCycleSubtitleSize: () -> Unit,
    onCycleSubtitlePosition: () -> Unit,
    onCycleSubtitleOpacity: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAccentPalette.current
    val firstItemFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstItemFocus.requestFocus()
        } catch (_: Exception) {}
    }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.railSurface.copy(alpha = 0.97f))
                .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Player Settings",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "BACK to close",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // ── Stream & Tracks Section ──
                Text(
                    text = "STREAM & TRACKS",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                SettingsRow(
                    label = "Server / Source",
                    value = "Switch",
                    modifier = Modifier.focusRequester(firstItemFocus),
                    onClick = {
                        onDismiss()
                        onOpenServerSelector()
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Video Quality",
                    value = "Select",
                    onClick = {
                        onDismiss()
                        onOpenQuality()
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Audio Track",
                    value = "Select",
                    onClick = {
                        onDismiss()
                        onOpenAudioTracks()
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // ── Playback Section ──
                Text(
                    text = "PLAYBACK",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                SettingsRow(
                    label = "Playback Speed",
                    value = "${playbackSpeed}x",
                    onClick = onToggleSpeed
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Aspect Ratio",
                    value = aspectRatioMode,
                    onClick = onToggleAspectRatio
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Audio Mastering",
                    value = playerSettings.audioMode,
                    onClick = onCycleAudioMode
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Match Content Frame Rate (24p)",
                    value = if (playerSettings.frameRateMatchEnabled) "On" else "Off",
                    onClick = onToggleFrameRateMatch
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Show Local Time (Top-Right)",
                    value = if (playerSettings.showClockInPlayer) "On" else "Off",
                    onClick = onToggleShowClock
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Sleep Timer",
                    value = sleepTimerLabel,
                    onClick = onCycleSleepTimer
                )
                if (onOpenExternalPlayer != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsRow(
                        label = "Open in External Player (VLC / Kodi)",
                        value = "Open",
                        onClick = {
                            onDismiss()
                            onOpenExternalPlayer()
                        }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Stream Stats HUD (INFO key)",
                    value = "Toggle",
                    onClick = {
                        onDismiss()
                        onToggleNerdStats()
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // ── Subtitle Appearance Section ──
                Text(
                    text = "SUBTITLES",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                val previewColor = when (playerSettings.subtitleColor) {
                    "Yellow" -> Color(0xFFFFEA00)
                    "Cyan" -> Color(0xFF00E5FF)
                    "Green" -> Color(0xFF69F0AE)
                    else -> Color.White
                }
                val previewSize = when (playerSettings.subtitleSize) {
                    "Small" -> 13.sp
                    "Large" -> 19.sp
                    "Extra Large" -> 22.sp
                    else -> 16.sp
                }
                val previewAlpha = (playerSettings.subtitleBackgroundOpacity / 100f).coerceIn(0f, 0.9f)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.appBackground)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                        .padding(vertical = 10.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = previewAlpha))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Subtitle Preview (${playerSettings.subtitlePosition})",
                            color = previewColor,
                            fontSize = previewSize,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                SettingsRow(
                    label = "Auto-Enable Subtitles",
                    value = if (playerSettings.autoEnableSubtitles) "On" else "Off",
                    onClick = onToggleAutoSubtitles
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Subtitle Color",
                    value = playerSettings.subtitleColor,
                    onClick = onCycleSubtitleColor
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Subtitle Size",
                    value = playerSettings.subtitleSize,
                    onClick = onCycleSubtitleSize
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Vertical Position",
                    value = playerSettings.subtitlePosition,
                    onClick = onCycleSubtitlePosition
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    label = "Background Opacity",
                    value = "${playerSettings.subtitleBackgroundOpacity}%",
                    onClick = onCycleSubtitleOpacity
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) Color.White.copy(alpha = 0.16f) else palette.appBackground)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isFocused) palette.accent else palette.accentDim)
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                text = value,
                color = if (isFocused) palette.onAccent else palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
