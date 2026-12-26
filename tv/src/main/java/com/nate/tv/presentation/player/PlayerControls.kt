package com.nate.tv.presentation.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.nate.core.data.player.SubtitleParser
import com.nate.core.data.player.ThumbnailCue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.tv.ui.components.AnimatedIconSwap
import com.nate.tv.ui.theme.LocalAccentPalette

/**
 * Minimalist Cinema Player Overlay matching Reference Image 2:
 * - Top-left: Circular Back button + "You're watching" + Title / [S1:E1] Episode
 * - Top-right: Focused action label + icon bar (Next Episode [TV], Episodes [TV], Subtitle, Settings)
 * - Bottom row: Play/Pause + elapsed time + focusable full-width seekbar + total duration
 * - Center stays completely unobstructed.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerControls(
    title: String,
    subtitleInfo: String?,
    posterUrl: String? = null,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isTvMedia: Boolean,
    hasEpisodes: Boolean,
    seekFeedback: String?,
    actions: PlaybackActions,
    onScrubBy: (deltaMs: Long) -> Unit,
    onInteraction: () -> Unit,
    controlsFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    qualityBadge: String? = null,
    serverBadge: String? = null,
    thumbnailCues: List<ThumbnailCue> = emptyList()
) {
    val palette = LocalAccentPalette.current

    fun formatTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val seconds = totalSec % 60L
        val minutes = (totalSec / 60L) % 60L
        val hours = totalSec / 3600L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    val backFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val episodesFocus = remember { FocusRequester() }
    val subtitleFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val seekbarFocus = remember { FocusRequester() }
    val showEpisodes = isTvMedia && hasEpisodes

    var focusedTopLabel by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle Top & Bottom Vignette Scrims (center remains crystal clear)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── TOP BAR ─────────────────────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Top-Left: Circular Back + "You're watching" + Title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    var isBackFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .focusRequester(backFocus)
                            .focusProperties {
                                down = controlsFocusRequester
                                right = if (isTvMedia) nextFocus else subtitleFocus
                            }
                            .clip(CircleShape)
                            .background(
                                if (isBackFocused) palette.accent else Color.Black.copy(alpha = 0.40f)
                            )
                            .border(
                                width = 2.dp,
                                color = if (isBackFocused) palette.accent else Color.White.copy(alpha = 0.9f),
                                shape = CircleShape
                            )
                            .onFocusChanged {
                                val focused = it.isFocused || it.hasFocus
                                isBackFocused = focused
                                if (focused) {
                                    focusedTopLabel = null
                                    onInteraction()
                                }
                            }
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown &&
                                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                ) {
                                    actions.onBack()
                                    true
                                } else false
                            }
                            .clickable { actions.onBack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = if (isBackFocused) palette.onAccent else Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "You're watching",
                            color = Color(0xFF9CA3AF),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal
                        )
                        val displayTitle = if (!subtitleInfo.isNullOrBlank()) {
                            subtitleInfo
                        } else {
                            title
                        }
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val infoPills = listOfNotNull(
                            qualityBadge?.takeIf { it.isNotBlank() },
                            serverBadge?.takeIf { it.isNotBlank() },
                            if (durationMs > positionMs && durationMs > 0L) {
                                val endsAt = remember(durationMs - positionMs) {
                                    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                                    fmt.format(Date(System.currentTimeMillis() + (durationMs - positionMs)))
                                }
                                "Ends at $endsAt"
                            } else null
                        )
                        if (infoPills.isNotEmpty()) {
                            Text(
                                text = infoPills.joinToString("  •  "),
                                color = palette.accent.copy(alpha = 0.90f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Top-Right: Focused Label + Large Action Icon Bar (matches Reference Image 2)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    if (!focusedTopLabel.isNullOrBlank()) {
                        Text(
                            text = focusedTopLabel!!,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (isTvMedia) {
                        TopBarIconButton(
                            icon = Icons.Filled.SkipNext,
                            label = "Next Episode",
                            onClick = {
                                onInteraction()
                                actions.onNextEpisode()
                            },
                            onFocusedChange = { focused ->
                                if (focused) {
                                    focusedTopLabel = "Next Episode"
                                    onInteraction()
                                }
                            },
                            modifier = Modifier
                                .focusRequester(nextFocus)
                                .focusProperties {
                                    left = backFocus
                                    right = if (showEpisodes) episodesFocus else subtitleFocus
                                    down = seekbarFocus
                                }
                        )
                    }

                    if (showEpisodes) {
                        TopBarIconButton(
                            icon = Icons.Filled.Layers,
                            label = "Episodes",
                            onClick = {
                                onInteraction()
                                actions.onOpenEpisodesSheet()
                            },
                            onFocusedChange = { focused ->
                                if (focused) {
                                    focusedTopLabel = "Episodes"
                                    onInteraction()
                                }
                            },
                            modifier = Modifier
                                .focusRequester(episodesFocus)
                                .focusProperties {
                                    left = if (isTvMedia) nextFocus else backFocus
                                    right = subtitleFocus
                                    down = seekbarFocus
                                }
                        )
                    }

                    TopBarIconButton(
                        icon = Icons.Filled.Subtitles,
                        label = "Subtitle",
                        onClick = {
                            onInteraction()
                            actions.onOpenSubtitles()
                        },
                        onFocusedChange = { focused ->
                            if (focused) {
                                focusedTopLabel = "Subtitle"
                                onInteraction()
                            }
                        },
                        modifier = Modifier
                            .focusRequester(subtitleFocus)
                            .focusProperties {
                                left = when {
                                    showEpisodes -> episodesFocus
                                    isTvMedia -> nextFocus
                                    else -> backFocus
                                }
                                right = settingsFocus
                                down = seekbarFocus
                            }
                    )

                    TopBarIconButton(
                        icon = Icons.Filled.Settings,
                        label = "Settings",
                        onClick = {
                            onInteraction()
                            actions.onOpenSettings()
                        },
                        onFocusedChange = { focused ->
                            if (focused) {
                                focusedTopLabel = "Settings"
                                onInteraction()
                            }
                        },
                        modifier = Modifier
                            .focusRequester(settingsFocus)
                            .focusProperties {
                                left = subtitleFocus
                                down = seekbarFocus
                            }
                    )
                }
            }

            // Optional Seek Feedback Pill + Thumbnail Sprite Preview (above bottom bar when scrubbing)
            if (seekFeedback != null) {
                val activeThumb = remember(positionMs, thumbnailCues) {
                    SubtitleParser.findActiveThumbnail(thumbnailCues, positionMs)
                }
                Column(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeThumb != null) {
                        Box(
                            modifier = Modifier
                                .width(176.dp)
                                .height(99.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black)
                                .border(1.5.dp, palette.accent, RoundedCornerShape(8.dp))
                        ) {
                            AsyncImage(
                                model = activeThumb.imageUrl,
                                contentDescription = "Seek Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.80f), RoundedCornerShape(8.dp))
                            .border(1.5.dp, palette.accent, RoundedCornerShape(8.dp))
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = seekFeedback,
                            color = palette.accent,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }

            // ── BOTTOM ROW (Large Play/Pause + 00:13 + Seekbar + 52:45) ────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                var isPlayFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .focusRequester(controlsFocusRequester)
                        .focusProperties {
                            up = backFocus
                            right = seekbarFocus
                        }
                        .graphicsLayer {
                            val s = if (isPlayFocused) 1.15f else 1.0f
                            scaleX = s
                            scaleY = s
                        }
                        .clip(CircleShape)
                        .background(
                            if (isPlayFocused) palette.accent.copy(alpha = 0.25f) else Color.Transparent
                        )
                        .border(
                            width = if (isPlayFocused) 2.dp else 0.dp,
                            color = if (isPlayFocused) palette.accent else Color.Transparent,
                            shape = CircleShape
                        )
                        .onFocusChanged {
                            val focused = it.isFocused || it.hasFocus
                            isPlayFocused = focused
                            if (focused) {
                                focusedTopLabel = null
                                onInteraction()
                            }
                        }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                            ) {
                                onInteraction()
                                actions.onPlayPause()
                                true
                            } else false
                        }
                        .clickable {
                            onInteraction()
                            actions.onPlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedIconSwap(
                        icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = if (isPlayFocused) palette.accent else Color.White,
                        iconSize = 38.dp
                    )
                }

                Text(
                    text = formatTime(positionMs),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )

                FocusableSeekbar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    seekbarFocusRequester = seekbarFocus,
                    upFocusRequester = subtitleFocus,
                    leftFocusRequester = controlsFocusRequester,
                    onScrubBy = onScrubBy,
                    onInteraction = onInteraction,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = formatTime(durationMs),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    onFocusedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(46.dp)
            .graphicsLayer {
                val s = if (isFocused) 1.15f else 1.0f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) palette.accent.copy(alpha = 0.24f) else Color.Transparent)
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) palette.accent else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged {
                val focused = it.isFocused || it.hasFocus
                isFocused = focused
                onFocusedChange(focused)
            }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isFocused) palette.accent else Color.White,
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun FocusableSeekbar(
    positionMs: Long,
    durationMs: Long,
    seekbarFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    onScrubBy: (Long) -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    var isFocused by remember { mutableStateOf(false) }
    var lastScrubTime by remember { mutableLongStateOf(0L) }
    var scrubStreak by remember { mutableIntStateOf(0) }
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(
        modifier = modifier
            .height(28.dp)
            .focusRequester(seekbarFocusRequester)
            .focusProperties {
                up = upFocusRequester
                left = leftFocusRequester
            }
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
                if (isFocused) onInteraction()
            }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val code = event.nativeKeyEvent.keyCode
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        onInteraction()
                        val now = System.currentTimeMillis()
                        scrubStreak = if (now - lastScrubTime < 550L) (scrubStreak + 1).coerceAtMost(12) else 1
                        lastScrubTime = now
                        // Accelerate across multi-minute spans when held or tapped rapidly
                        val stepMs = when {
                            scrubStreak >= 8 -> 120_000L
                            scrubStreak >= 4 -> 60_000L
                            else -> 30_000L
                        }
                        onScrubBy(if (code == KeyEvent.KEYCODE_DPAD_RIGHT) stepMs else -stepMs)
                        true
                    } else false
                } else false
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart
    ) {
        val barWidth = maxWidth
        val thumbSize = if (isFocused) 20.dp else 14.dp
        val trackHeight = if (isFocused) 8.dp else 5.dp

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isFocused) palette.accent else Color.White)
            )
        }

        Box(
            modifier = Modifier
                .offset(x = (barWidth * progress) - (thumbSize / 2))
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
                .border(
                    width = if (isFocused) 2.dp else 0.dp,
                    color = if (isFocused) palette.accent else Color.Transparent,
                    shape = CircleShape
                )
        )
    }
}
