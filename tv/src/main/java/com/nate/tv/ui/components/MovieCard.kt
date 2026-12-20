package com.nate.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MovieCard(
    mediaItem: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: ((MediaItem) -> Unit)? = null
) {
    val palette = LocalAccentPalette.current
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }

    val posterUrl = remember(mediaItem.posterPath) {
        val raw = mediaItem.posterPath
        when {
            raw != null && raw.contains("/w500/") -> raw.replace("/w500/", "/w342/")
            raw != null && raw.contains("/original/") -> raw.replace("/original/", "/w342/")
            else -> raw
        }
    }

    val imageRequest = remember(posterUrl, context) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .size(342, 513)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = modifier
            .width(142.dp)
            .graphicsLayer {
                val s = if (isFocused) 1.07f else 1.0f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged {
                val nowFocused = it.isFocused || it.hasFocus
                if (nowFocused != isFocused) {
                    isFocused = nowFocused
                    if (nowFocused) {
                        onFocused?.invoke(mediaItem)
                    }
                }
            }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .width(142.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.cardSurface)
                .border(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = mediaItem.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            if (mediaItem.rating > 0.0) {
                val formattedRating = remember(mediaItem.rating) {
                    "★ ${String.format("%.1f", mediaItem.rating)}"
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(
                            Color.Black.copy(alpha = 0.82f),
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formattedRating,
                        color = palette.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(
                        if (isFocused) palette.accent else Color.Black.copy(alpha = 0.78f),
                        RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (mediaItem.mediaType == "tv") "TV" else "HD",
                    color = if (isFocused) palette.onAccent else Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = mediaItem.title,
            color = if (isFocused) palette.accent else Color(0xFFE5E7EB),
            fontSize = 13.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        if (mediaItem.releaseYear.isNotEmpty()) {
            Text(
                text = mediaItem.releaseYear,
                color = if (isFocused) Color.White.copy(alpha = 0.85f) else Color(0xFF9CA3AF),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}
