package com.nate.core.domain.util

import com.nate.core.data.api.TmdbCountryReleaseDatesDto
import com.nate.core.data.api.TmdbReleaseDateEntryDto
import com.nate.core.data.api.TmdbReleaseDatesResponse
import com.nate.core.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CatalogFilterTest {

    private fun makeItem(
        id: String,
        rating: Double = 7.5,
        poster: String? = "https://image.tmdb.org/t/p/w500/p.jpg",
        backdrop: String? = "https://image.tmdb.org/t/p/original/b.jpg",
        releaseDate: String? = "2023-05-01"
    ) = MediaItem(
        tmdbId = id,
        title = "Title $id",
        overview = "",
        posterPath = poster,
        backdropPath = backdrop,
        releaseYear = releaseDate?.take(4) ?: "2023",
        genres = emptyList(),
        rating = rating,
        runtime = null,
        mediaType = "movie",
        releaseDate = releaseDate
    )

    @Test
    fun filterHdQualityDropsMissingArtworkAndLowRatings() {
        val items = listOf(
            makeItem("good", rating = 7.8),
            makeItem("no_poster", poster = null),
            makeItem("no_backdrop", backdrop = ""),
            makeItem("low_rating", rating = 3.2),
            makeItem("future", releaseDate = "2099-01-01")
        )
        val filtered = CatalogFilter.filterHdQuality(items)
        assertEquals(listOf("good"), filtered.map { it.tmdbId })
    }

    @Test
    fun sortNewestFirstOrdersDescendingByDate() {
        val items = listOf(
            makeItem("old", releaseDate = "2020-01-01"),
            makeItem("newest", releaseDate = "2024-08-15"),
            makeItem("mid", releaseDate = "2022-06-10")
        )
        val sorted = CatalogFilter.sortNewestFirst(items)
        assertEquals(listOf("newest", "mid", "old"), sorted.map { it.tmdbId })
    }

    @Test
    fun theatricalOnlyMovieIsNotVerifiedDigitalHd() {
        val today = LocalDate.of(2026, 12, 31)
        val releaseDates = TmdbReleaseDatesResponse(
            results = listOf(
                TmdbCountryReleaseDatesDto(
                    countryCode = "US",
                    releaseDates = listOf(
                        TmdbReleaseDateEntryDto(type = 3, releaseDate = "2026-12-18T00:00:00.000Z")
                    )
                )
            )
        )
        assertFalse(CatalogFilter.isVerifiedDigitalOrTvRelease(releaseDates, "2026-12-18", today))
    }

    @Test
    fun digitalAndTvBroadcastReleasesAreVerifiedHd() {
        val today = LocalDate.of(2026, 12, 31)
        val digital = TmdbReleaseDatesResponse(
            results = listOf(
                TmdbCountryReleaseDatesDto(
                    countryCode = "US",
                    releaseDates = listOf(
                        TmdbReleaseDateEntryDto(type = 3, releaseDate = "2026-12-01T00:00:00.000Z"),
                        TmdbReleaseDateEntryDto(type = 4, releaseDate = "2026-12-25T00:00:00.000Z")
                    )
                )
            )
        )
        val tvBroadcast = TmdbReleaseDatesResponse(
            results = listOf(
                TmdbCountryReleaseDatesDto(
                    countryCode = "GB",
                    releaseDates = listOf(
                        TmdbReleaseDateEntryDto(type = 6, releaseDate = "2026-12-20T00:00:00.000Z")
                    )
                )
            )
        )
        assertTrue(CatalogFilter.isVerifiedDigitalOrTvRelease(digital, "2026-12-01", today))
        assertTrue(CatalogFilter.isVerifiedDigitalOrTvRelease(tvBroadcast, "2026-12-20", today))
    }
}
