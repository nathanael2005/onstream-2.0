package com.nate.core.data.player

import com.nate.core.domain.model.StreamLink
import java.util.concurrent.ConcurrentHashMap

/**
 * L0 in-memory verified stream URL & manifest cache.
 * Eliminates full WebView re-extraction on replay/retry/resume and prevents
 * double-downloading the HLS manifest between extractor verification and ExoPlayer.
 */
object StreamCache {

    private const val DEFAULT_TTL_MS = 20L * 60L * 1000L // 20 minutes
    private const val MANIFEST_TTL_MS = 3L * 60L * 1000L // 3 minutes
    private const val MAX_ENTRIES = 24
    private val EXP_QUERY_REGEX = Regex("""[?&](?:exp|expires|e)=([0-9]{9,13})""", RegexOption.IGNORE_CASE)

    private data class CachedStream(
        val stream: StreamLink,
        val cachedAtMs: Long,
        val expiresAtMs: Long
    )

    private data class CachedManifest(
        val body: String,
        val contentType: String,
        val expiresAtMs: Long
    )

    private val streamEntries = ConcurrentHashMap<String, CachedStream>()
    private val manifestEntries = ConcurrentHashMap<String, CachedManifest>()

    fun buildKey(tmdbId: String, mediaType: String, season: Int?, episode: Int?): String {
        val normType = if (mediaType.contains("tv", ignoreCase = true) || season != null) "tv" else "movie"
        return "${normType}_${tmdbId}_s${season ?: 0}_e${episode ?: 0}"
    }

    fun getStream(key: String): StreamLink? {
        val entry = streamEntries[key] ?: return null
        val now = System.currentTimeMillis()
        if (entry.expiresAtMs <= now) {
            streamEntries.remove(key)
            return null
        }
        return entry.stream
    }

    fun putStream(key: String, stream: StreamLink) {
        val now = System.currentTimeMillis()
        if (streamEntries.size >= MAX_ENTRIES) {
            val oldestKey = streamEntries.entries.minByOrNull { it.value.cachedAtMs }?.key
            if (oldestKey != null) streamEntries.remove(oldestKey)
        }
        val ttlMs = extractExpiryMs(stream.url, now)
        streamEntries[key] = CachedStream(stream = stream, cachedAtMs = now, expiresAtMs = ttlMs)
    }

    fun invalidateStream(key: String) {
        streamEntries.remove(key)
    }

    fun putManifest(url: String, body: String, contentType: String = "application/vnd.apple.mpegurl") {
        if (body.length > 512_000) return // Guard 1GB TV heap against oversized files
        if (manifestEntries.size >= MAX_ENTRIES) {
            manifestEntries.clear()
        }
        manifestEntries[url] = CachedManifest(
            body = body,
            contentType = contentType,
            expiresAtMs = System.currentTimeMillis() + MANIFEST_TTL_MS
        )
    }

    fun consumeManifest(url: String): Pair<String, String>? {
        val entry = manifestEntries.remove(url) ?: return null
        if (entry.expiresAtMs <= System.currentTimeMillis()) return null
        return entry.body to entry.contentType
    }

    fun clearAll() {
        streamEntries.clear()
        manifestEntries.clear()
    }

    private fun extractExpiryMs(url: String, nowMs: Long): Long {
        val match = EXP_QUERY_REGEX.find(url) ?: return nowMs + DEFAULT_TTL_MS
        val raw = match.groupValues.getOrNull(1)?.toLongOrNull() ?: return nowMs + DEFAULT_TTL_MS
        val expMs = if (raw < 10_000_000_000L) raw * 1000L else raw
        // Apply 90s safety margin so we never return a nearly-expired token
        val safeExp = expMs - 90_000L
        return if (safeExp > nowMs + 15_000L) minOf(safeExp, nowMs + 45L * 60L * 1000L) else nowMs + 60_000L
    }
}
