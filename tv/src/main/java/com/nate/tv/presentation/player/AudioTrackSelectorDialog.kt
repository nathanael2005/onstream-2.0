package com.nate.tv.presentation.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
fun AudioTrackSelectorDialog(
    audioTracks: List<AudioTrack>,
    onSelect: (AudioTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstFocus.requestFocus()
        } catch (_: Exception) {}
    }

    TvDialogSheet(
        title = "Audio Track",
        subtitle = if (audioTracks.isEmpty()) "Default" else "${audioTracks.size} Tracks",
        width = 440.dp,
        onDismiss = onDismiss
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
        ) {
            if (audioTracks.isEmpty()) {
                item {
                    TvOptionRow(
                        title = "Default Audio Stream",
                        description = "Using stream's primary audio track",
                        badge = "ACTIVE",
                        isSelected = true,
                        modifier = Modifier.focusRequester(firstFocus),
                        onClick = onDismiss
                    )
                }
            } else {
                itemsIndexed(audioTracks) { index, track ->
                    TvOptionRow(
                        title = track.label,
                        description = track.detail,
                        badge = if (track.isSelected) "ACTIVE" else null,
                        isSelected = track.isSelected,
                        modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = {
                            onSelect(track)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
