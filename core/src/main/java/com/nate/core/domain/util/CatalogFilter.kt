package com.nate.core.domain.util

import com.nate.core.domain.model.MediaItem
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Filters out unreleased, missing-artwork, low-rating, and likely CAM-only recent theatrical movies,
 * and sorts verified HD releases newest-first.
 */
object CatalogFilter {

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

                    // Movies released within the last 45 days are frequently CAM-only unless well-rated
                    if (hideLikelyCam && item.mediaType == "movie") {
                        val daysSinceRelease = ChronoUnit.DAYS.between(parsed, today)
                        if (daysSinceRelease in 0..45 && item.rating < 6.8) {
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
