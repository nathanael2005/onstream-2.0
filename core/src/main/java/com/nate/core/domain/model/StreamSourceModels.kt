package com.nate.core.domain.model

enum class SourceTier {
    LOCAL_CACHE,
    DIRECT_API,
    SELF_HOSTED,
    DEBRID,
    ADDON,
    IPTV,
    WEBVIEW_FALLBACK
}

data class StreamRequest(
    val tmdbId: String,
    val imdbId: String? = null,
    val title: String = "",
    val releaseYear: String = "",
    val mediaType: String,
    val season: Int? = null,
    val episode: Int? = null
)

/**
 * Unified pluggable resolver contract allowing Stremio Addons, Jellyfin/Emby/Plex/WebDAV,
 * Internet Archive public domain movies, Debrid instant-cache, IPTV/M3U, and WebView fallback
 * to share L0 caching, EWMA health scoring, and the in-player Server Selector.
 */
interface StreamSourceProvider {
    val id: String
    val displayName: String
    val tier: SourceTier
    val isEnabledByDefault: Boolean
    fun supports(mediaType: String, hasImdbId: Boolean): Boolean
    suspend fun resolve(request: StreamRequest): List<StreamLink>
}
