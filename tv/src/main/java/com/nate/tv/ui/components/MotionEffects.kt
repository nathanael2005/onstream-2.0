package com.nate.tv.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nate.tv.ui.theme.LocalAccentPalette

/**
 * High-craft, 1GB-TV-safe Skeleton Handoff placeholder.
 * Uses a single lightweight alpha pulse (zero per-frame gradient allocations).
 */
@Composable
fun CatalogSkeletonScreen(
    modifier: Modifier = Modifier
) {
    val palette = LocalAccentPalette.current
    val transition = rememberInfiniteTransition(label = "skeleton_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )
    val shimmerColor = palette.cardSurface

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        // Hero banner skeleton
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(14.dp))
                .graphicsLayer { alpha = pulseAlpha }
                .background(shimmerColor)
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 28.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(260.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Box(
                    modifier = Modifier
                        .width(180.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .width(116.dp)
                            .height(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accent.copy(alpha = 0.25f))
                    )
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                }
            }
        }

        // Poster row skeletons
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .width(160.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .graphicsLayer { alpha = pulseAlpha }
                        .background(Color.White.copy(alpha = 0.12f))
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    userScrollEnabled = false
                ) {
                    items(7) {
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .graphicsLayer { alpha = pulseAlpha },
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(142.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(shimmerColor)
                            )
                            Box(
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tap Pill Glide filter bar:
 * A single accent pill glides smoothly behind the active option using spring physics.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun GlidingFilterTabs(
    options: List<String>,
    selectedOption: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    firstTabFocusRequester: FocusRequester? = null,
    onOpenRail: (() -> Unit)? = null
) {
    val palette = LocalAccentPalette.current
    val density = LocalDensity.current
    val itemOffsets = remember { mutableStateMapOf<String, Float>() }
    val itemWidths = remember { mutableStateMapOf<String, Int>() }

    val targetOffsetDp: Dp = with(density) { (itemOffsets[selectedOption] ?: 0f).toDp() }
    val targetWidthDp: Dp = with(density) { (itemWidths[selectedOption] ?: 0).toDp() }

    val animatedOffset by animateDpAsState(
        targetValue = targetOffsetDp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pill_offset"
    )
    val animatedWidth by animateDpAsState(
        targetValue = targetWidthDp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pill_width"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.railSurface)
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(4.dp)
    ) {
        // Sliding active pill
        if (animatedWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .offset(x = animatedOffset)
                    .width(animatedWidth)
                    .height(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(palette.accent)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option == selectedOption
                var isFocused by remember { mutableStateOf(false) }
                val textColor by animateColorAsState(
                    targetValue = when {
                        isSelected -> palette.onAccent
                        isFocused -> Color.White
                        else -> Color(0xFFD1D5DB)
                    },
                    animationSpec = tween(160),
                    label = "tab_text_color"
                )

                Box(
                    modifier = Modifier
                        .then(
                            if (index == 0 && firstTabFocusRequester != null) {
                                Modifier.focusRequester(firstTabFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .openRailOnLeftEdge(isLeftEdge = index == 0, onOpenRail = onOpenRail)
                        .onGloballyPositioned { coords ->
                            itemOffsets[option] = coords.positionInParent().x
                            itemWidths[option] = coords.size.width
                        }
                        .height(34.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .border(
                            width = if (isFocused && !isSelected) 1.5.dp else 0.dp,
                            color = if (isFocused && !isSelected) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(7.dp)
                        )
                        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                        .clickable { onSelect(option) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Crossfade icon swap with gentle spring scale (Toggle squash + Crossfade icons).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AnimatedIconSwap(
    icon: ImageVector,
    contentDescription: String?,
    tint: Color,
    iconSize: Dp,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(tween(150)) + scaleIn(
                initialScale = 0.65f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )).togetherWith(
                fadeOut(tween(110)) + scaleOut(targetScale = 0.72f)
            )
        },
        label = "icon_swap",
        modifier = modifier
    ) { targetIcon ->
        Icon(
            imageVector = targetIcon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}
