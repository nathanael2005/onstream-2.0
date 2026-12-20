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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QualityDialog(
    currentQuality: String = "Auto (Best)",
    availableTracks: List<VideoQualityTrack> = emptyList(),
    onSelectQuality: (String) -> Unit,
    onSelectTrack: ((VideoQualityTrack) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalAccentPalette.current
    val fallbackQualities = listOf(
        "Auto (Best)" to "Adaptive bitrate",
        "1080p FHD" to "Full HD (1920×1080)",
        "720p HD" to "High Definition (1280×720)",
        "480p SD" to "Standard Definition (854×480)"
    )
    val useDynamicTracks = availableTracks.isNotEmpty() && onSelectTrack != null

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstFocus.requestFocus()
        } catch (_: Exception) {}
    }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF50B1120))
                .border(1.5.dp, Color(0xFF334155), RoundedCornerShape(18.dp))
                .padding(24.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Video Quality",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (useDynamicTracks) {
                    val isAutoSelected = currentQuality.contains("Auto", ignoreCase = true)
                    var isAutoFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .focusRequester(firstFocus)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isAutoFocused -> palette.accent
                                    isAutoSelected -> palette.accentDim
                                    else -> Color(0xFF151E31)
                                }
                            )
                            .border(
                                width = if (isAutoFocused) 2.dp else 1.dp,
                                color = when {
                                    isAutoFocused -> Color.White
                                    isAutoSelected -> palette.accent
                                    else -> Color(0xFF24324D)
                                },
                                shape = RoundedCornerShape(10.dp)
                            )
                            .onFocusChanged { isAutoFocused = it.isFocused }
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown &&
                                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                ) {
                                    onSelectQuality("Auto (Best)")
                                    onDismiss()
                                    true
                                } else false
                            }
                            .clickable {
                                onSelectQuality("Auto (Best)")
                                onDismiss()
                            }
                            .focusable()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Auto (Best)",
                                color = if (isAutoFocused) Color.Black else Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (isAutoSelected || isAutoFocused) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = "Adaptive bitrate",
                                color = if (isAutoFocused) Color.Black.copy(alpha = 0.7f) else Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                        if (isAutoSelected) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isAutoFocused) palette.onAccent else palette.accent)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "ACTIVE",
                                    color = if (isAutoFocused) palette.accent else palette.onAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    availableTracks.forEach { track ->
                        val isSelected = !isAutoSelected && track.isSelected
                        var isFocused by remember { mutableStateOf(false) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isFocused -> palette.accent
                                        isSelected -> palette.accentDim
                                        else -> Color(0xFF151E31)
                                    }
                                )
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = when {
                                        isFocused -> Color.White
                                        isSelected -> palette.accent
                                        else -> Color(0xFF24324D)
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .onFocusChanged { isFocused = it.isFocused }
                                .onKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                    ) {
                                        onSelectTrack?.invoke(track)
                                        onDismiss()
                                        true
                                    } else false
                                }
                                .clickable {
                                    onSelectTrack?.invoke(track)
                                    onDismiss()
                                }
                                .focusable()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = track.label,
                                    color = if (isFocused) Color.Black else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = track.description,
                                    color = if (isFocused) Color.Black.copy(alpha = 0.7f) else Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (isFocused) palette.onAccent else palette.accent)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "ACTIVE",
                                        color = if (isFocused) palette.accent else palette.onAccent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                } else {
                    fallbackQualities.forEachIndexed { index, (quality, desc) ->
                        val isSelected = quality.startsWith(currentQuality.take(4)) ||
                            (quality.startsWith("Auto") && currentQuality.contains("Auto"))
                        var isFocused by remember { mutableStateOf(false) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isFocused -> palette.accent
                                        isSelected -> palette.accentDim
                                        else -> Color(0xFF151E31)
                                    }
                                )
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = when {
                                        isFocused -> Color.White
                                        isSelected -> palette.accent
                                        else -> Color(0xFF24324D)
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .onFocusChanged { isFocused = it.isFocused }
                                .onKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                    ) {
                                        onSelectQuality(quality)
                                        onDismiss()
                                        true
                                    } else false
                                }
                                .clickable {
                                    onSelectQuality(quality)
                                    onDismiss()
                                }
                                .focusable()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = quality,
                                    color = if (isFocused) Color.Black else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = desc,
                                    color = if (isFocused) Color.Black.copy(alpha = 0.7f) else Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (isFocused) palette.onAccent else palette.accent)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "ACTIVE",
                                        color = if (isFocused) palette.accent else palette.onAccent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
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
