package com.nate.tv.ui.components

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import android.view.SoundEffectConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nate.tv.ui.theme.LocalAccentPalette

/**
 * Deterministically opens the left navigation rail ONLY when the user presses DPAD_LEFT
 * on a genuine left-edge item (e.g., index 0 of a LazyRow or column 0 of a grid).
 */
fun Modifier.openRailOnLeftEdge(
    isLeftEdge: Boolean,
    onOpenRail: (() -> Unit)?
): Modifier {
    if (!isLeftEdge || onOpenRail == null) return this
    return this.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown &&
            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
        ) {
            onOpenRail()
            true
        } else {
            false
        }
    }
}

/**
 * Lightweight native Android TV navigation sound effect helper (zero extra allocations).
 */
@Composable
fun rememberTvSoundFeedback(enabled: Boolean = true): (Int) -> Unit {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    return remember(audioManager, enabled) {
        { effect: Int ->
            if (enabled) {
                try {
                    audioManager?.playSoundEffect(effect)
                } catch (_: Exception) {}
            }
        }
    }
}

fun playTvFocusTick(audioManager: AudioManager?) {
    try {
        audioManager?.playSoundEffect(SoundEffectConstants.NAVIGATION_RIGHT)
    } catch (_: Exception) {}
}

/**
 * Unified dark-cinema modal container driven strictly by LocalAccentPalette tokens
 * (replaces duplicated hardcoded hex backgrounds across all player dialogs).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvDialogSheet(
    title: String,
    subtitle: String? = null,
    width: Dp = 460.dp,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalAccentPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(width)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.railSurface.copy(alpha = 0.98f))
                .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .padding(24.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = palette.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                content()
            }
        }
    }
}

/**
 * Unified focus-safe TV option row with deterministic ENTER/DPAD_CENTER handling and badge pill.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvOptionRow(
    title: String,
    description: String? = null,
    badge: String? = null,
    isSelected: Boolean = false,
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
                    else -> palette.cardSurface
                }
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    isFocused -> Color.White
                    isSelected -> palette.accent
                    else -> Color.White.copy(alpha = 0.10f)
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
                } else {
                    false
                }
            }
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isFocused) palette.onAccent else Color.White,
                fontSize = 14.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    color = if (isFocused) palette.onAccent.copy(alpha = 0.72f) else Color(0xFF9CA3AF),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        when {
                            isFocused -> palette.onAccent
                            isSelected -> palette.accent
                            else -> Color.White.copy(alpha = 0.10f)
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badge,
                    color = when {
                        isFocused -> palette.accent
                        isSelected -> palette.onAccent
                        else -> Color(0xFFD1D5DB)
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
