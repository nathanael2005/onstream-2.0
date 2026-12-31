package com.nate.core.domain.util

import com.nate.core.data.api.TmdbReleaseDatesResponse
import com.nate.core.domain.model.MediaItem
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Filters out unreleased, missing-artwork, low-rating, and theatrical/CAM-only movies.
 * True HD movies are those with a TMDB release type of:
 * - 4 = Digital (WEB-DL / Streaming)
 * - 5 = Physical (Blu-ray / DVD)
 * - 6 = TV (Broadcast / Cable — allows legitimate HD TV-recorded releases even with hardcoded subs/logos)
 */
object CatalogFilter {

    private val HD_RELEASE_TYPES = setOf(4, 5, 6)

    /**
     * Checks TMDB `release_dates` across all regions for any Digital (4), Physical (5),
     * or TV (6) release date on or before [today].
     * Returns `true` if verified HD-released, `false` if theatrical-only (likely CAM).
     */
    fun isVerifiedDigitalOrTvRelease(
        releaseDates: TmdbReleaseDatesResponse?,
        fallbackReleaseDate: String? = null,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        val allEntries = releaseDates?.results
            ?.flatMap { it.releaseDates.orEmpty() }
            .orEmpty()

        if (allEntries.isEmpty()) {
            // If TMDB returned no release_dates breakdown at all, fall back safely:
            // movies older than 90 days are almost always digitally released; newer ones are CAM risk.
            val parsed = fallbackReleaseDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: return true
            return ChronoUnit.DAYS.between(parsed, today) >= 90
        }

        val hasHdRelease = allEntries.any { entry ->
            val type = entry.type ?: return@any false
            if (type !in HD_RELEASE_TYPES) return@any false
            val dateStr = entry.releaseDate?.take(10) ?: return@any false
            val parsed = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return@any false
            !parsed.isAfter(today)
        }
        if (hasHdRelease) return true

        // Old catalog titles where TMDB only lists theatrical date (> 120 days old) are still digital/HD
        val earliestTheatrical = allEntries
            .filter { it.type in setOf(1, 2, 3) }
            .mapNotNull { it.releaseDate?.take(10)?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() } }
            .minOrNull()
        if (earliestTheatrical != null && ChronoUnit.DAYS.between(earliestTheatrical, today) >= 120) {
            return true
        }

        return false
    }

    fun filterHdQuality(items: List<MediaItem>, hideLikelyCam: Boolean = true): List<MediaItem> {
        val today = runCatching { LocalDate.now() }.getOrNull()
        return items.filter { item ->
            // Must have both poster & backdrop artwork for clean TV cards/hero
            if (item.posterPath.isNullOrBlank() || item.backdropPath.isNullOrBlank()) return@filter false
            // Exclude obvious low-rated / placeholder entries
            if (item.rating in 0.1..4.4) return@filter false

            val rawDate = item.releaseDate
            if (!rawDate.isNullOrBlank() && today != null) {
                val parsed = runCatching { LocalDate.parse(rawDate.take(10)) }.getOrNull()
                if (parsed != null) {
                    // Never show unreleased future titles
                    if (parsed.isAfter(today)) return@filter false

                    // Without per-movie release_dates, movies under 65 days old are frequently CAM-only
                    // regardless of rating (blockbusters often have rating 7.0+ while still in cinemas!).
                    if (hideLikelyCam && item.mediaType == "movie") {
                        val daysSinceRelease = ChronoUnit.DAYS.between(parsed, today)
                        if (daysSinceRelease in 0..64) {
                            return@filter false
                        }
                    }
                }
            }
            true
        }
    }

    fun sortNewestFirst(items: List<MediaItem>): List<MediaItem> {
        return items.sortedByDescending { item ->
            item.releaseDate?.take(10) ?: "${item.releaseYear}-01-01"
        }
    }
}
