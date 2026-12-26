package com.nate.tv.presentation.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.core.domain.model.SubtitleLink
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SubtitleSelectorDialog(
    subtitlesEnabled: Boolean,
    externalSubtitles: List<SubtitleLink>,
    activeExternalSubtitleUrl: String?,
    embeddedSubtitles: List<SubtitleTrack>,
    subtitleDelayMs: Long,
    onDisableSubtitles: () -> Unit,
    onSelectExternal: (SubtitleLink) -> Unit,
    onSelectEmbedded: (SubtitleTrack) -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onDismiss: () -> Unit,
    activeEmbeddedTrackId: String? = null,
    isDownloading: Boolean = false
) {
    val palette = LocalAccentPalette.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstFocus.requestFocus()
        } catch (_: Exception) {}
    }

    val delaySeconds = String.format("%+.1fs", subtitleDelayMs / 1000f)

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(500.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF50B1120))
                .border(1.5.dp, Color(0xFF334155), RoundedCornerShape(18.dp))
                .padding(24.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Subtitles & Sync",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            isDownloading -> "DOWNLOADING..."
                            subtitlesEnabled -> "ON"
                            else -> "OFF"
                        },
                        color = when {
                            isDownloading -> palette.accent
                            subtitlesEnabled -> Color(0xFF4ADE80)
                            else -> Color(0xFFF87171)
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // ── Timing Sync Offset Controls ──
                Text(
                    text = "SYNC OFFSET",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SyncChipButton(
                        text = "-0.5s",
                        onClick = { onAdjustDelay(-500L) },
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1E293B))
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = delaySeconds,
                            color = if (subtitleDelayMs != 0L) palette.accent else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    SyncChipButton(
                        text = "+0.5s",
                        onClick = { onAdjustDelay(500L) },
                        modifier = Modifier.weight(1f)
                    )
                    SyncChipButton(
                        text = "Reset",
                        onClick = onResetDelay,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // ── Tracks List ──
                Text(
                    text = "AVAILABLE TRACKS (${externalSubtitles.size + embeddedSubtitles.size})",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                ) {
                    // Off Option
                    item {
                        SubtitleOptionRow(
                            title = "Off (Disable Subtitles)",
                            subtitle = "Hide all subtitles",
                            badge = if (!subtitlesEnabled) "ACTIVE" else null,
                            isSelected = !subtitlesEnabled,
                            onClick = onDisableSubtitles,
                            modifier = Modifier.focusRequester(firstFocus)
                        )
                    }

                    // Auto-downloaded / Sidecar External Subtitles
                    items(externalSubtitles, key = { it.url }) { sub ->
                        val isSelected = subtitlesEnabled && activeExternalSubtitleUrl == sub.url
                        SubtitleOptionRow(
                            title = sub.label,
                            subtitle = "${sub.format} • Auto / Online",
                            badge = if (isSelected) "ACTIVE" else sub.format,
                            isSelected = isSelected,
                            onClick = { onSelectExternal(sub) }
                        )
                    }

                    // Embedded Stream Tracks
                    items(embeddedSubtitles) { track ->
                        val trackKey = "${track.id}_${track.trackIndex}"
                        val isSelected = subtitlesEnabled && activeExternalSubtitleUrl == null &&
                            if (activeEmbeddedTrackId != null) activeEmbeddedTrackId == trackKey else track.isSelected
                        SubtitleOptionRow(
                            title = track.label,
                            subtitle = "Embedded stream track",
                            badge = if (isSelected) "ACTIVE" else "STREAM",
                            isSelected = isSelected,
                            onClick = { onSelectEmbedded(track) }
                        )
                    }

                    if (externalSubtitles.isEmpty() && embeddedSubtitles.isEmpty()) {
                        item {
                            Text(
                                text = "Still searching for subtitles or none available for this title.",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SyncChipButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) palette.accent else Color(0xFF151E31))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) Color.White else Color(0xFF24324D),
                shape = RoundedCornerShape(8.dp)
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
            .clickable { onClick() }
            .focusable()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isFocused) Color.Black else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubtitleOptionRow(
    title: String,
    subtitle: String,
    badge: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    isFocused -> palette.accent
                    isSelected -> palette.accentDim
                    else -> Color(0xFF151E31)
                }
            )
            .border(
                width = if (isFocused) 2.dp else if (isSelected) 1.dp else 1.dp,
                color = when {
                    isFocused -> Color.White
                    isSelected -> palette.accent
                    else -> Color(0xFF24324D)
                },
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
            .clickable { onClick() }
            .focusable()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isFocused) Color.Black else Color.White,
                fontSize = 13.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = subtitle,
                color = if (isFocused) Color.Black.copy(alpha = 0.7f) else Color(0xFF94A3B8),
                fontSize = 10.sp
            )
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        when {
                            isFocused -> Color.Black
                            isSelected -> palette.accent
                            else -> Color(0xFF1E293B)
                        }
                    )
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badge,
                    color = when {
                        isFocused -> palette.accent
                        isSelected -> palette.onAccent
                        else -> Color(0xFFCBD5E1)
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
