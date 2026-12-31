package com.nate.core.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playerPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "player_preferences")

@Immutable
data class PlayerSettings(
    val appThemeColor: String = "Lime",
    val autoEnableSubtitles: Boolean = true,
    val subtitleColor: String = "White",
    val subtitleSize: String = "Medium",
    val subtitlePosition: String = "Low",
    val subtitleBackgroundOpacity: Int = 50,
    val defaultPlaybackSpeed: Float = 1.0f,
    val defaultAspectRatio: String = "Fit",
    val audioMode: String = "Dialogue Boost",
    val frameRateMatchEnabled: Boolean = true,
    val preferredQuality: String = "Auto (Best)",
    val navSoundEnabled: Boolean = true,
    val showClockInPlayer: Boolean = false,
    val autoSkipIntro: Boolean = false
) {
    companion object {
        val THEME_COLORS = listOf(
            "Lime", "Slate", "Gold", "Cyan", "Emerald",
            "Violet", "Crimson", "Amber", "Rose", "Indigo"
        )
        val COLORS = listOf("White", "Yellow", "Cyan", "Green")
        val SIZES = listOf("Small", "Medium", "Large", "Extra Large")
        val POSITIONS = listOf("Low", "Medium", "High")
        val OPACITIES = listOf(0, 25, 50, 80)
        val SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val ASPECT_RATIOS = listOf("Fit", "Fill", "Zoom")
        val AUDIO_MODES = listOf("Cinema", "Dialogue Boost", "Night Mode")
        val QUALITIES = listOf("Auto (Best)", "1080p FHD", "720p HD", "480p SD")
    }
}

class PlayerPreferences(private val context: Context) {

    private object Keys {
        val APP_THEME_COLOR = stringPreferencesKey("app_theme_color")
        val AUTO_ENABLE_SUBTITLES = booleanPreferencesKey("auto_enable_subtitles")
        val SUBTITLE_COLOR = stringPreferencesKey("subtitle_color")
        val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        val SUBTITLE_POSITION = stringPreferencesKey("subtitle_position")
        val SUBTITLE_BG_OPACITY = intPreferencesKey("subtitle_bg_opacity")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val DEFAULT_ASPECT_RATIO = stringPreferencesKey("default_aspect_ratio")
        val AUDIO_MODE = stringPreferencesKey("audio_mode")
        val FRAME_RATE_MATCH = booleanPreferencesKey("frame_rate_match")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val NAV_SOUND_ENABLED = booleanPreferencesKey("nav_sound_enabled")
        val SHOW_CLOCK_IN_PLAYER = booleanPreferencesKey("show_clock_in_player")
        val AUTO_SKIP_INTRO = booleanPreferencesKey("auto_skip_intro")
    }

    val settingsFlow: Flow<PlayerSettings> = context.playerPrefsDataStore.data.map { prefs ->
        PlayerSettings(
            appThemeColor = prefs[Keys.APP_THEME_COLOR] ?: "Lime",
            autoEnableSubtitles = prefs[Keys.AUTO_ENABLE_SUBTITLES] ?: true,
            subtitleColor = prefs[Keys.SUBTITLE_COLOR] ?: "White",
            subtitleSize = prefs[Keys.SUBTITLE_SIZE] ?: "Medium",
            subtitlePosition = prefs[Keys.SUBTITLE_POSITION] ?: "Low",
            subtitleBackgroundOpacity = prefs[Keys.SUBTITLE_BG_OPACITY] ?: 50,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
            defaultAspectRatio = prefs[Keys.DEFAULT_ASPECT_RATIO] ?: "Fit",
            audioMode = prefs[Keys.AUDIO_MODE] ?: "Dialogue Boost",
            frameRateMatchEnabled = prefs[Keys.FRAME_RATE_MATCH] ?: true,
            preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "Auto (Best)",
            navSoundEnabled = prefs[Keys.NAV_SOUND_ENABLED] ?: true,
            showClockInPlayer = prefs[Keys.SHOW_CLOCK_IN_PLAYER] ?: false,
            autoSkipIntro = prefs[Keys.AUTO_SKIP_INTRO] ?: false
        )
    }

    suspend fun update(transform: (PlayerSettings) -> PlayerSettings) {
        context.playerPrefsDataStore.edit { prefs ->
            val current = PlayerSettings(
                appThemeColor = prefs[Keys.APP_THEME_COLOR] ?: "Lime",
                autoEnableSubtitles = prefs[Keys.AUTO_ENABLE_SUBTITLES] ?: true,
                subtitleColor = prefs[Keys.SUBTITLE_COLOR] ?: "White",
                subtitleSize = prefs[Keys.SUBTITLE_SIZE] ?: "Medium",
                subtitlePosition = prefs[Keys.SUBTITLE_POSITION] ?: "Low",
                subtitleBackgroundOpacity = prefs[Keys.SUBTITLE_BG_OPACITY] ?: 50,
                defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
                defaultAspectRatio = prefs[Keys.DEFAULT_ASPECT_RATIO] ?: "Fit",
                audioMode = prefs[Keys.AUDIO_MODE] ?: "Dialogue Boost",
                frameRateMatchEnabled = prefs[Keys.FRAME_RATE_MATCH] ?: true,
                preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "Auto (Best)",
                navSoundEnabled = prefs[Keys.NAV_SOUND_ENABLED] ?: true,
                showClockInPlayer = prefs[Keys.SHOW_CLOCK_IN_PLAYER] ?: false,
                autoSkipIntro = prefs[Keys.AUTO_SKIP_INTRO] ?: false
            )
            val next = transform(current)
            prefs[Keys.APP_THEME_COLOR] = next.appThemeColor
            prefs[Keys.AUTO_ENABLE_SUBTITLES] = next.autoEnableSubtitles
            prefs[Keys.SUBTITLE_COLOR] = next.subtitleColor
            prefs[Keys.SUBTITLE_SIZE] = next.subtitleSize
            prefs[Keys.SUBTITLE_POSITION] = next.subtitlePosition
            prefs[Keys.SUBTITLE_BG_OPACITY] = next.subtitleBackgroundOpacity
            prefs[Keys.DEFAULT_SPEED] = next.defaultPlaybackSpeed
            prefs[Keys.DEFAULT_ASPECT_RATIO] = next.defaultAspectRatio
            prefs[Keys.AUDIO_MODE] = next.audioMode
            prefs[Keys.FRAME_RATE_MATCH] = next.frameRateMatchEnabled
            prefs[Keys.PREFERRED_QUALITY] = next.preferredQuality
            prefs[Keys.NAV_SOUND_ENABLED] = next.navSoundEnabled
            prefs[Keys.SHOW_CLOCK_IN_PLAYER] = next.showClockInPlayer
            prefs[Keys.AUTO_SKIP_INTRO] = next.autoSkipIntro
        }
    }
}
