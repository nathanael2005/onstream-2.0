package com.nate.tv.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nate.core.domain.model.MediaItem
import com.nate.tv.ui.theme.LocalAccentPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroBanner(
    mediaItem: MediaItem?,
    onPlayClick: (MediaItem) -> Unit,
    onDetailsClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    playFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null,
    logoUrl: String? = null
) {
    if (mediaItem == null) return

    val palette = LocalAccentPalette.current
    val backdropUrl = remember(mediaItem.backdropPath, mediaItem.posterPath) {
        val raw = mediaItem.backdropPath ?: mediaItem.posterPath
        when {
            raw != null && raw.contains("/original/") -> raw.replace("/original/", "/w1280/")
            raw != null && raw.contains("/w500/") -> raw.replace("/w500/", "/w1280/")
            raw != null && raw.contains("/w342/") -> raw.replace("/w342/", "/w1280/")
            else -> raw
        }
    }

    val context = LocalContext.current
    val imageRequest = remember(backdropUrl, context) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .size(1280, 720)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowRgb565(false)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.railSurface)
    ) {
        // Crossfade ONLY backdrop visuals (never destroy focused action buttons!)
        Crossfade(
            targetState = imageRequest,
            animationSpec = tween(durationMillis = 280),
            label = "HeroBackdropFade"
        ) { req ->
            AsyncImage(
                model = req,
                contentDescription = mediaItem.title,
                modifier = Modifier.fillMaxSize(),
                alignment = Alignment.CenterEnd,
                contentScale = ContentScale.Crop
            )
        }

        // Subtle accent ambient radial glow (zero blur shader -> fast on PowerVR)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.accent.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        radius = 700f
                    )
                )
        )

        // Left-to-right + bottom obsidian fade
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to palette.appBackground,
                        0.28f to palette.appBackground.copy(alpha = 0.92f),
                        0.55f to palette.appBackground.copy(alpha = 0.45f),
                        1.0f to Color.Transparent
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            palette.appBackground.copy(alpha = 0.85f),
                            palette.appBackground
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, bottom = 22.dp, end = 240.dp)
        ) {
            // Crossfade ONLY metadata & title — Play / Details buttons stay stably mounted!
            Crossfade(
                targetState = mediaItem,
                animationSpec = tween(durationMillis = 200),
                label = "HeroTextFade"
            ) { item ->
                Column {
                    if (!logoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = logoUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier
                                .height(62.dp)
                                .widthIn(max = 320.dp)
                        )
                    } else {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "HD",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (item.rating > 0.0) {
                            Text(
                                text = "★ ${String.format("%.1f", item.rating)}",
                                color = palette.accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (item.releaseYear.isNotEmpty()) {
                            Text(
                                text = "•  ${item.releaseYear}",
                                color = Color(0xFFD1D5DB),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Text(
                            text = "•  ${if (item.mediaType == "tv") "TV Series" else "Movie"}",
                            color = Color(0xFF9CA3AF),
                            fontSize = 13.sp
                        )
                    }

                    if (item.overview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.overview,
                            color = Color(0xFFD1D5DB),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Stable, never-destroyed action buttons so D-pad focus NEVER drops!
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                var isPlayFocused by remember { mutableStateOf(false) }
                val playMod = if (playFocusRequester != null) {
                    Modifier.focusRequester(playFocusRequester)
                } else {
                    Modifier
                }

                Button(
                    onClick = { onPlayClick(mediaItem) },
                    modifier = playMod
                        .openRailOnLeftEdge(isLeftEdge = true, onOpenRail = onOpenRail)
                        .onFocusChanged { isPlayFocused = it.isFocused || it.hasFocus },
                    colors = ButtonDefaults.colors(
                        containerColor = palette.accent,
                        focusedContainerColor = Color.White,
                        contentColor = palette.onAccent,
                        focusedContentColor = Color.Black
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) {
                    Text(
                        text = "▶  Play Now",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPlayFocused) Color.Black else palette.onAccent
                    )
                }

                var isDetailsFocused by remember { mutableStateOf(false) }
                Button(
                    onClick = { onDetailsClick(mediaItem) },
                    modifier = Modifier.onFocusChanged { isDetailsFocused = it.isFocused || it.hasFocus },
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        focusedContainerColor = palette.accent,
                        contentColor = Color.White,
                        focusedContentColor = palette.onAccent
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) {
                    Text(
                        text = "Details",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDetailsFocused) palette.onAccent else Color.White
                    )
                }
            }
        }
    }
}
