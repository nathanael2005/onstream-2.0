package com.nate.tv.presentation.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nate.tv.ui.components.TvDialogSheet
import com.nate.tv.ui.components.TvOptionRow

@Composable
fun QualityDialog(
    currentQuality: String = "Auto (Best)",
    availableTracks: List<VideoQualityTrack> = emptyList(),
    onSelectQuality: (String) -> Unit,
    onSelectTrack: ((VideoQualityTrack) -> Unit)? = null,
    onDismiss: () -> Unit
) {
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

    TvDialogSheet(
        title = "Video Quality",
        subtitle = if (useDynamicTracks) "${availableTracks.size} Renditions" else "Preferred",
        width = 430.dp,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (useDynamicTracks) {
                val isAutoSelected = currentQuality.contains("Auto", ignoreCase = true)
                TvOptionRow(
                    title = "Auto (Best)",
                    description = "Adaptive bitrate — picks sharpest supported stream",
                    badge = if (isAutoSelected) "ACTIVE" else null,
                    isSelected = isAutoSelected,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = {
                        onSelectQuality("Auto (Best)")
                        onDismiss()
                    }
                )
                availableTracks.forEach { track ->
                    val isSelected = !isAutoSelected && track.isSelected
                    TvOptionRow(
                        title = track.label,
                        description = track.description,
                        badge = if (isSelected) "ACTIVE" else null,
                        isSelected = isSelected,
                        onClick = {
                            onSelectTrack?.invoke(track)
                            onDismiss()
                        }
                    )
                }
            } else {
                fallbackQualities.forEachIndexed { index, (quality, desc) ->
                    val isSelected = quality.startsWith(currentQuality.take(4)) ||
                        (quality.startsWith("Auto") && currentQuality.contains("Auto"))
                    TvOptionRow(
                        title = quality,
                        description = desc,
                        badge = if (isSelected) "ACTIVE" else null,
                        isSelected = isSelected,
                        modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = {
                            onSelectQuality(quality)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
