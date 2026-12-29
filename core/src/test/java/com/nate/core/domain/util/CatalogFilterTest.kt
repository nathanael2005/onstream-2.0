package com.nate.core.domain.util

import com.nate.core.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
