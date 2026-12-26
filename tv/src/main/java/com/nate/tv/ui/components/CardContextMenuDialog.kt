package com.nate.tv.ui.components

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
import com.nate.core.domain.model.MediaItem

/**
 * Long-press / KEYCODE_MENU context actions modal for any movie or series card.
 */
@Composable
fun CardContextMenuDialog(
    mediaItem: MediaItem,
    isContinueWatching: Boolean = false,
    onPlayNow: () -> Unit,
    onOpenDetails: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onRemoveFromContinueWatching: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstFocus.requestFocus()
        } catch (_: Exception) {}
    }

    TvDialogSheet(
        title = mediaItem.title,
        subtitle = listOfNotNull(
            mediaItem.releaseYear.takeIf { it.isNotBlank() },
            if (mediaItem.mediaType == "tv") "Series" else "Movie"
        ).joinToString(" • "),
        width = 420.dp,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvOptionRow(
                title = if (isContinueWatching) "Resume Playback" else "Play Now",
                description = "Start streaming immediately",
                badge = "PLAY",
                isSelected = true,
                modifier = Modifier.focusRequester(firstFocus),
                onClick = {
                    onDismiss()
                    onPlayNow()
                }
            )
            TvOptionRow(
                title = "View Details",
                description = "Cast, trailer, episodes & recommendations",
                onClick = {
                    onDismiss()
                    onOpenDetails()
                }
            )
            if (onToggleFavorite != null) {
                TvOptionRow(
                    title = if (isFavorite) "Remove from My List" else "Add to My List",
                    description = if (isFavorite) "Saved in your watchlist" else "Save to watch later",
                    onClick = {
                        onDismiss()
                        onToggleFavorite()
                    }
                )
            }
            if (isContinueWatching && onRemoveFromContinueWatching != null) {
                TvOptionRow(
                    title = "Remove from Continue Watching",
                    description = "Clears saved progress for this title",
                    onClick = {
                        onDismiss()
                        onRemoveFromContinueWatching()
                    }
                )
            }
            TvOptionRow(
                title = "Cancel",
                onClick = onDismiss
            )
        }
    }
}
