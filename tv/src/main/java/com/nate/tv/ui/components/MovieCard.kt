package com.nate.tv.ui.components

import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MovieCard(
    mediaItem: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: ((MediaItem) -> Unit)? = null,
    rankBadge: Int? = null
) {
    val palette = LocalAccentPalette.current
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "movie_card_scale"
    )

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
            .zIndex(if (isFocused) 2f else 0f)
            .width(142.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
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
            .onKeyEvent { event ->
                if (onLongClick != null &&
                    event.type == KeyEventType.KeyDown &&
                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU
                ) {
                    onLongClick()
                    true
                } else {
                    false
                }
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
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

            if (rankBadge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )
                Text(
                    text = "$rankBadge",
                    color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.92f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 2.dp)
                )
            }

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

/**
 * 16:9 Landscape Continue Watching card with resume progress bar, episode pill & remaining time.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingCard(
    title: String,
    imageUrl: String?,
    mediaType: String,
    progressFraction: Float,
    badgeText: String?,
    subtitleText: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cw_card_scale"
    )

    val resolvedUrl = remember(imageUrl) {
        when {
            imageUrl != null && imageUrl.contains("/original/") -> imageUrl.replace("/original/", "/w500/")
            imageUrl != null && imageUrl.contains("/w342/") -> imageUrl.replace("/w342/", "/w500/")
            else -> imageUrl
        }
    }

    val imageRequest = remember(resolvedUrl, context) {
        ImageRequest.Builder(context)
            .data(resolvedUrl)
            .size(480, 270)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .width(228.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .width(228.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.cardSurface)
                .border(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = if (isFocused) palette.accent else Color.White.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            )

            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(
                            if (isFocused) palette.accent else Color.Black.copy(alpha = 0.78f),
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = if (isFocused) palette.onAccent else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Bottom progress bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0.03f, 1f))
                        .height(4.dp)
                        .background(palette.accent)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = title,
            color = if (isFocused) palette.accent else Color(0xFFE5E7EB),
            fontSize = 13.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        if (!subtitleText.isNullOrBlank()) {
            Text(
                text = subtitleText,
                color = if (isFocused) Color.White.copy(alpha = 0.85f) else Color(0xFF9CA3AF),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        } else {
            Text(
                text = if (mediaType == "tv") "Continue Series" else "Resume Movie",
                color = Color(0xFF9CA3AF),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}
