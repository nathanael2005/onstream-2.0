package com.nate.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.nate.core.common.theme.ThemeTokens

@Immutable
data class AppAccentPalette(
    val name: String,
    val accent: Color,
    val accentDim: Color,
    val onAccent: Color,
    val appBackground: Color = Color(0xFF0B0D12),
    val railSurface: Color = Color(0xFF12151C),
    val footerSurface: Color = Color(0xFF1A1E26),
    val cardSurface: Color = Color(0xFF151922)
)

object AppThemes {
    val Lime = AppAccentPalette(
        name = "Lime",
        accent = Color(0xFFA3E635),
        accentDim = Color(0x33A3E635),
        onAccent = Color(0xFF0A0D12)
    )
    val Slate = AppAccentPalette(
        name = "Slate",
        accent = Color(0xFF627A89),
        accentDim = Color(0x33627A89),
        onAccent = Color.White
    )
    val Gold = AppAccentPalette(
        name = "Gold",
        accent = Color(0xFFFFC107),
        accentDim = Color(0x33FFC107),
        onAccent = Color(0xFF0A0D12)
    )
    val Cyan = AppAccentPalette(
        name = "Cyan",
        accent = Color(0xFF00E5FF),
        accentDim = Color(0x3300E5FF),
        onAccent = Color(0xFF0A0D12)
    )
    val Emerald = AppAccentPalette(
        name = "Emerald",
        accent = Color(0xFF10B981),
        accentDim = Color(0x3310B981),
        onAccent = Color(0xFF0A0D12)
    )
    val Violet = AppAccentPalette(
        name = "Violet",
        accent = Color(0xFFA855F7),
        accentDim = Color(0x33A855F7),
        onAccent = Color.White
    )
    val Crimson = AppAccentPalette(
        name = "Crimson",
        accent = Color(0xFFEF4444),
        accentDim = Color(0x33EF4444),
        onAccent = Color.White
    )
    val Amber = AppAccentPalette(
        name = "Amber",
        accent = Color(0xFFF97316),
        accentDim = Color(0x33F97316),
        onAccent = Color(0xFF0A0D12)
    )
    val Rose = AppAccentPalette(
        name = "Rose",
        accent = Color(0xFFF43F5E),
        accentDim = Color(0x33F43F5E),
        onAccent = Color.White
    )
    val Indigo = AppAccentPalette(
        name = "Indigo",
        accent = Color(0xFF6366F1),
        accentDim = Color(0x336366F1),
        onAccent = Color.White
    )

    fun forName(name: String): AppAccentPalette = when (name) {
        "Slate" -> Slate
        "Gold" -> Gold
        "Cyan" -> Cyan
        "Emerald" -> Emerald
        "Violet" -> Violet
        "Crimson" -> Crimson
        "Amber" -> Amber
        "Rose" -> Rose
        "Indigo" -> Indigo
        else -> Lime
    }
}

val LocalAccentPalette = staticCompositionLocalOf { AppThemes.Lime }

@OptIn(ExperimentalTvMaterial3Api::class)
val TvDarkColorScheme = darkColorScheme(
    background = Color(0xFF0B0D12),
    primary = Color(0xFFA3E635),
    secondary = ThemeTokens.AccentBurgundy,
    surface = Color(0xFF12151C),
    onBackground = ThemeTokens.TextWhite,
    onPrimary = Color(0xFF0A0D12),
    onSecondary = ThemeTokens.TextWhite,
    onSurface = ThemeTokens.TextWhite,
    border = Color(0xFFA3E635)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun OnStreamTvTheme(
    themeColorName: String = "Lime",
    content: @Composable () -> Unit
) {
    val palette = AppThemes.forName(themeColorName)
    val scheme = TvDarkColorScheme.copy(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        border = palette.accent
    )
    CompositionLocalProvider(LocalAccentPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
