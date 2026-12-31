package com.nate.core.data.repository

import com.nate.core.data.api.MediaApiService
import com.nate.core.data.auth.AuthSessionManager
import com.nate.core.data.local.FavoriteEntity
import com.nate.core.data.local.FavoritesDao
import com.nate.core.data.local.PlaybackResumeDao
import com.nate.core.data.local.PlaybackResumeEntity
import com.nate.core.data.local.WatchHistoryDao
import com.nate.core.data.local.WatchHistoryEntity
import com.nate.core.domain.model.Category
import com.nate.core.domain.model.Favorite
import com.nate.core.domain.model.MediaItem
import com.nate.core.domain.model.PlaybackResume
import com.nate.core.domain.model.StreamInfo
import com.nate.core.domain.model.WatchHistory
import com.nate.core.domain.repository.MediaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepositoryImpl @Inject constructor(
    private val apiService: MediaApiService,
    private val watchHistoryDao: WatchHistoryDao,
    private val favoritesDao: FavoritesDao,
    private val playbackResumeDao: PlaybackResumeDao,
    private val authSessionManager: AuthSessionManager? = null
) : MediaRepository {

    @Volatile
    private var cachedTrendingMovies: List<MediaItem> = emptyList()
    @Volatile
    private var cachedTrendingTv: List<MediaItem> = emptyList()
    @Volatile
    private var trendingCachedAtMs: Long = 0L

    // Network API Calls
    override suspend fun getCategories(): List<Category> = withContext(Dispatchers.IO) {
        val categories = mutableListOf<Category>()
        try {
            coroutineScope {
                val trendingMoviesDeferred = async { runCatching { apiService.getTrendingMovies().results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val trendingTvDeferred = async { runCatching { apiService.getTrendingTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val popularMoviesDeferred = async { runCatching { apiService.getPopularMovies().results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val popularTvDeferred = async { runCatching { apiService.getPopularTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val topRatedMoviesDeferred = async { runCatching { apiService.getTopRatedMovies().results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val topRatedTvDeferred = async { runCatching { apiService.getTopRatedTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }

                val trendingMovies = trendingMoviesDeferred.await()
                val trendingTv = trendingTvDeferred.await()
                if (trendingMovies.isNotEmpty() || trendingTv.isNotEmpty()) {
                    cachedTrendingMovies = trendingMovies
                    cachedTrendingTv = trendingTv
                    trendingCachedAtMs = System.currentTimeMillis()
                }
                val popularMovies = popularMoviesDeferred.await()
                val popularTv = popularTvDeferred.await()
                val topRatedMovies = topRatedMoviesDeferred.await()
                val topRatedTv = topRatedTvDeferred.await()

                if (trendingMovies.isNotEmpty()) {
                    categories.add(Category(id = "trending_movies", name = "Trending Movies", items = trendingMovies))
                }
                if (trendingTv.isNotEmpty()) {
                    categories.add(Category(id = "trending_tv", name = "Trending TV Series", items = trendingTv))
                }
                if (popularMovies.isNotEmpty()) {
                    categories.add(Category(id = "popular_movies", name = "Popular Movies", items = popularMovies))
                }
                if (popularTv.isNotEmpty()) {
                    categories.add(Category(id = "popular_tv", name = "Popular TV Shows", items = popularTv))
                }
                if (topRatedMovies.isNotEmpty()) {
                    categories.add(Category(id = "top_rated_movies", name = "Top Rated Movies", items = topRatedMovies))
                }
                if (topRatedTv.isNotEmpty()) {
                    categories.add(Category(id = "top_rated_tv", name = "Top Rated TV Series", items = topRatedTv))
                }
            }
        } catch (_: Exception) {}
        categories
    }

    private fun todayIso(): String = runCatching { java.time.LocalDate.now().toString() }.getOrDefault("2026-12-31")

    override suspend fun getMoviesCategories(): List<Category> = withContext(Dispatchers.IO) {
        val categories = mutableListOf<Category>()
        val today = todayIso()
        try {
            coroutineScope {
                val digitalNewDeferred = async {
                    runCatching {
                        apiService.getDiscoverMovies(
                            genreId = null,
                            page = 1,
                            sortBy = "primary_release_date.desc",
                            releaseType = "4|5|6",
                            releaseDateLte = today
                        ).results.map { it.toDomain("movie") }
                    }.getOrDefault(emptyList())
                }
                val popularDeferred = async {
                    runCatching {
                        apiService.getDiscoverMovies(
                            genreId = null,
                            page = 1,
                            sortBy = "popularity.desc",
                            releaseType = "4|5|6",
                            releaseDateLte = today
                        ).results.map { it.toDomain("movie") }
                    }.getOrDefault(emptyList())
                }
                val topRatedDeferred = async { runCatching { apiService.getTopRatedMovies().results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val actionDeferred = async { runCatching { apiService.getDiscoverMovies("28", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val scifiDeferred = async { runCatching { apiService.getDiscoverMovies("878", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                val comedyDeferred = async { runCatching { apiService.getDiscoverMovies("35", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }

                val digitalNew = digitalNewDeferred.await()
                val popular = popularDeferred.await()
                val topRated = topRatedDeferred.await()
                val action = actionDeferred.await()
                val scifi = scifiDeferred.await()
                val comedy = comedyDeferred.await()

                if (digitalNew.isNotEmpty()) categories.add(Category(id = "digital_hd_movies", name = "New Digital HD Releases", items = digitalNew))
                if (popular.isNotEmpty()) categories.add(Category(id = "popular_movies", name = "Popular HD Movies", items = popular))
                if (topRated.isNotEmpty()) categories.add(Category(id = "top_rated_movies", name = "Top Rated Movies", items = topRated))
                if (action.isNotEmpty()) categories.add(Category(id = "action_movies", name = "Action Blockbusters", items = action))
                if (scifi.isNotEmpty()) categories.add(Category(id = "scifi_movies", name = "Sci-Fi & Fantasy", items = scifi))
                if (comedy.isNotEmpty()) categories.add(Category(id = "comedy_movies", name = "Comedy Hits", items = comedy))
            }
        } catch (_: Exception) {}
        categories
    }

    override suspend fun getTvCategories(): List<Category> = withContext(Dispatchers.IO) {
        val categories = mutableListOf<Category>()
        try {
            coroutineScope {
                val popularDeferred = async { runCatching { apiService.getPopularTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val topRatedDeferred = async { runCatching { apiService.getTopRatedTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val airingTodayDeferred = async { runCatching { apiService.getAiringTodayTv().results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val dramaDeferred = async { runCatching { apiService.getDiscoverTv("18").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                val animationDeferred = async { runCatching { apiService.getDiscoverTv("16").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }

                val popular = popularDeferred.await()
                val topRated = topRatedDeferred.await()
                val airingToday = airingTodayDeferred.await()
                val drama = dramaDeferred.await()
                val animation = animationDeferred.await()

                if (popular.isNotEmpty()) categories.add(Category(id = "popular_tv", name = "Popular TV Shows", items = popular))
                if (topRated.isNotEmpty()) categories.add(Category(id = "top_rated_tv", name = "Top Rated TV Series", items = topRated))
                if (airingToday.isNotEmpty()) categories.add(Category(id = "airing_today_tv", name = "Airing Today", items = airingToday))
                if (drama.isNotEmpty()) categories.add(Category(id = "drama_tv", name = "Drama Series", items = drama))
                if (animation.isNotEmpty()) categories.add(Category(id = "animation_tv", name = "Animation & Anime", items = animation))
            }
        } catch (_: Exception) {}
        categories
    }

    override suspend fun getTrending(page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        try {
            if (page == 1 && System.currentTimeMillis() - trendingCachedAtMs < 60_000L &&
                (cachedTrendingMovies.isNotEmpty() || cachedTrendingTv.isNotEmpty())
            ) {
                return@withContext interleaveDeterministic(cachedTrendingMovies, cachedTrendingTv)
            }
            coroutineScope {
                val moviesDeferred = async { apiService.getTrendingMovies(page).results.map { it.toDomain("movie") } }
                val tvDeferred = async { apiService.getTrendingTv(page).results.map { it.toDomain("tv") } }
                val movies = moviesDeferred.await()
                val tv = tvDeferred.await()
                if (page == 1) {
                    cachedTrendingMovies = movies
                    cachedTrendingTv = tv
                    trendingCachedAtMs = System.currentTimeMillis()
                }
                interleaveDeterministic(movies, tv)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun interleaveDeterministic(movies: List<MediaItem>, tv: List<MediaItem>): List<MediaItem> {
        val result = ArrayList<MediaItem>(movies.size + tv.size)
        val maxLen = maxOf(movies.size, tv.size)
        for (i in 0 until maxLen) {
            if (i < movies.size) result.add(movies[i])
            if (i < tv.size) result.add(tv[i])
        }
        return result
    }

    override suspend fun searchMedia(query: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        try {
            apiService.searchMulti(query, page).results
                .filter { it.posterPath != null || it.backdropPath != null }
                .map { it.toDomain() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun discoverCategory(categoryId: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val today = todayIso()
        try {
            coroutineScope {
                when (categoryId) {
                    "action" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("28", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("10759", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "marvel" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies(null, page, "popularity.desc", companies = "420", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv(null, page, "popularity.desc", companies = "420").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "scifi" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("878", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("10765", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "comedy" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("35", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("35", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "thriller" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("53", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("9648", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "anime" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("16", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("16", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    "horror" -> {
                        apiService.getDiscoverMovies("27", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") }
                    }
                    "drama" -> {
                        val m = async { runCatching { apiService.getDiscoverMovies("18", page, "popularity.desc", releaseType = "4|5|6", releaseDateLte = today).results.map { it.toDomain("movie") } }.getOrDefault(emptyList()) }
                        val t = async { runCatching { apiService.getDiscoverTv("18", page, "popularity.desc").results.map { it.toDomain("tv") } }.getOrDefault(emptyList()) }
                        (m.await() + t.await())
                    }
                    else -> getTrending(page)
                }
                    .filter { !it.posterPath.isNullOrBlank() }
                    .distinctBy { "${it.mediaType}_${it.tmdbId}" }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun getMediaDetail(type: String, tmdbId: String): MediaItem = withContext(Dispatchers.IO) {
        try {
            if (type == "tv") {
                apiService.getTvDetail(tmdbId).toDomain("tv")
            } else {
                apiService.getMovieDetail(tmdbId).toDomain("movie")
            }
        } catch (_: Exception) {
            MediaItem(
                tmdbId = tmdbId,
                title = "Video $tmdbId",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseYear = "",
                genres = emptyList(),
                rating = 0.0,
                runtime = null,
                mediaType = type
            )
        }
    }

    override suspend fun getFullMediaDetail(type: String, tmdbId: String): com.nate.core.domain.model.MediaDetail = withContext(Dispatchers.IO) {
        try {
            val isTv = type == "tv"
            // Single HTTP request fetches cast, director, trailers, transparent logo, IMDb ID & recommendations!
            val dto = if (isTv) apiService.getTvDetail(tmdbId) else apiService.getMovieDetail(tmdbId)
            val mediaItem = dto.toDomain(type)

            val similar = dto.recommendations?.results
                ?.filter { !it.posterPath.isNullOrBlank() }
                ?.map { it.toDomain(type) }
                ?.take(16)
                ?: emptyList()

            val seasonsInfo = dto.seasons?.filter { it.seasonNumber > 0 }?.map {
                com.nate.core.domain.model.SeasonInfo(
                    seasonNumber = it.seasonNumber,
                    name = it.name ?: "Season ${it.seasonNumber}",
                    episodeCount = it.episodeCount ?: 0,
                    posterPath = it.posterPath?.let { p -> "https://image.tmdb.org/t/p/w500$p" }
                )
            } ?: emptyList()

            val castList = dto.credits?.cast
                ?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
                ?.take(8)
                ?: emptyList()
            val directorName = dto.credits?.crew
                ?.firstOrNull { it.job.equals("Director", ignoreCase = true) || it.job.equals("Creator", ignoreCase = true) }
                ?.name
                ?.takeIf { it.isNotBlank() }
            val productionList = dto.productionCompanies
                ?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
                ?.take(3)
                ?: emptyList()
            val countryName = dto.productionCountries
                ?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
                ?.firstOrNull()
                ?: dto.originCountry?.firstOrNull()
            val imdbId = dto.externalIds?.imdbId?.takeIf { it.startsWith("tt") }
            val logoPath = dto.images?.logos
                ?.filter { !it.filePath.isNullOrBlank() && (it.iso6391 == "en" || it.iso6391 == null) }
                ?.sortedWith(compareByDescending<com.nate.core.data.api.TmdbLogoDto> { it.iso6391 == "en" }.thenByDescending { it.voteAverage ?: 0.0 })
                ?.firstOrNull()
                ?.filePath
                ?.let { "https://image.tmdb.org/t/p/w500$it" }
            val trailerKey = dto.videos?.results
                ?.filter { it.site.equals("YouTube", ignoreCase = true) && !it.key.isNullOrBlank() }
                ?.sortedWith(
                    compareByDescending<com.nate.core.data.api.TmdbVideoItemDto> { it.type.equals("Trailer", ignoreCase = true) }
                        .thenByDescending { it.official == true }
                )
                ?.firstOrNull()
                ?.key

            val isDigitalHd = if (isTv) {
                true
            } else {
                com.nate.core.domain.util.CatalogFilter.isVerifiedDigitalOrTvRelease(
                    releaseDates = dto.releaseDates,
                    fallbackReleaseDate = dto.releaseDate
                )
            }

            com.nate.core.domain.model.MediaDetail(
                mediaItem = mediaItem,
                numberOfSeasons = dto.numberOfSeasons ?: seasonsInfo.size,
                numberOfEpisodes = dto.numberOfEpisodes ?: 0,
                genres = dto.genres?.map { it.name } ?: emptyList(),
                runtime = mediaItem.runtime,
                tagline = dto.tagline,
                seasons = seasonsInfo,
                similar = similar,
                cast = castList,
                production = productionList,
                country = countryName,
                imdbId = imdbId,
                logoPath = logoPath,
                trailerKey = trailerKey,
                director = directorName,
                isDigitalHdRelease = isDigitalHd,
                releaseStatus = if (isDigitalHd) "HD" else "IN THEATERS"
            )
        } catch (_: Exception) {
            val baseItem = getMediaDetail(type, tmdbId)
            com.nate.core.domain.model.MediaDetail(
                mediaItem = baseItem,
                numberOfSeasons = if (type == "tv") 1 else 0,
                numberOfEpisodes = 0,
                genres = emptyList(),
                runtime = null,
                tagline = null,
                seasons = emptyList(),
                similar = emptyList()
            )
        }
    }

    override suspend fun getWatchProviders(
        type: String,
        tmdbId: String
    ): List<com.nate.core.domain.model.WatchProviderInfo> = withContext(Dispatchers.IO) {
        try {
            val resp = if (type == "tv") {
                apiService.getTvWatchProviders(tmdbId)
            } else {
                apiService.getMovieWatchProviders(tmdbId)
            }
            val localeCountry = java.util.Locale.getDefault().country.uppercase().ifBlank { "US" }
            val region = resp.results?.get(localeCountry) ?: resp.results?.get("US") ?: return@withContext emptyList()
            buildList {
                region.free?.forEach {
                    add(com.nate.core.domain.model.WatchProviderInfo(it.providerId, it.providerName ?: "Free", it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w92$p" }, "free"))
                }
                region.ads?.forEach {
                    add(com.nate.core.domain.model.WatchProviderInfo(it.providerId, it.providerName ?: "Free w/ Ads", it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w92$p" }, "ads"))
                }
                region.flatrate?.forEach {
                    add(com.nate.core.domain.model.WatchProviderInfo(it.providerId, it.providerName ?: "Stream", it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w92$p" }, "flatrate"))
                }
            }.distinctBy { it.providerId }.take(6)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun getTvSeasonDetail(tvId: String, seasonNumber: Int): com.nate.core.domain.model.SeasonDetail = withContext(Dispatchers.IO) {
        try {
            val dto = apiService.getTvSeasonDetail(tvId, seasonNumber)
            val episodes = dto.episodes?.map { ep ->
                val runtimeStr = ep.runtime?.let { "${it}m" }
                com.nate.core.domain.model.EpisodeItem(
                    id = ep.id,
                    seasonNumber = ep.seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    name = ep.name ?: "Episode ${ep.episodeNumber}",
                    overview = ep.overview ?: "",
                    stillPath = ep.stillPath?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w500$it" },
                    runtime = runtimeStr,
                    voteAverage = ep.voteAverage
                )
            } ?: emptyList()

            com.nate.core.domain.model.SeasonDetail(
                seasonNumber = dto.seasonNumber,
                name = dto.name ?: "Season $seasonNumber",
                episodes = episodes
            )
        } catch (_: Exception) {
            com.nate.core.domain.model.SeasonDetail(
                seasonNumber = seasonNumber,
                name = "Season $seasonNumber",
                episodes = emptyList()
            )
        }
    }

    override suspend fun getStreamInfo(
        tmdbId: String,
        type: String,
        season: Int?,
        episode: Int?
    ): StreamInfo = withContext(Dispatchers.IO) {
        val s = season ?: 1
        val ep = episode ?: 1
        val isTv = type == "tv"

        val mediaItem = runCatching { getMediaDetail(type, tmdbId) }.getOrNull()
        val mediaName = mediaItem?.title ?: if (isTv) "Series" else "Movie"
        val displayTitle = if (isTv) "$mediaName • S${s} E${ep}" else mediaName

        StreamInfo(
            tmdbId = tmdbId,
            title = displayTitle,
            streams = emptyList(),
            subtitles = emptyList()
        )
    }

    private fun com.nate.core.data.api.TmdbMediaDto.toDomain(forcedType: String? = null): MediaItem {
        val detectedType = forcedType ?: mediaType ?: if (title != null) "movie" else "tv"
        val rawDate = releaseDate ?: firstAirDate ?: ""
        return MediaItem(
            tmdbId = id.toString(),
            title = title ?: name ?: "Untitled",
            overview = overview ?: "",
            posterPath = posterPath?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w500$it" },
            backdropPath = backdropPath?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/original$it" },
            releaseYear = rawDate.take(4),
            genres = emptyList(),
            rating = voteAverage ?: 0.0,
            runtime = null,
            mediaType = detectedType,
            releaseDate = rawDate.ifBlank { null }
        )
    }

    private fun com.nate.core.data.api.TmdbDetailDto.toDomain(forcedType: String): MediaItem {
        val rawDate = releaseDate ?: firstAirDate ?: ""
        val runtimeMins = runtime ?: episodeRunTime?.firstOrNull()
        val runtimeStr = runtimeMins?.let {
            if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m"
        }
        return MediaItem(
            tmdbId = id.toString(),
            title = title ?: name ?: "Untitled",
            overview = overview ?: "",
            posterPath = posterPath?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w500$it" },
            backdropPath = backdropPath?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/original$it" },
            releaseYear = rawDate.take(4),
            genres = genres?.map { it.name } ?: emptyList(),
            rating = voteAverage ?: 0.0,
            runtime = runtimeStr,
            mediaType = forcedType,
            releaseDate = rawDate.ifBlank { null }
        )
    }

    // Local Watch History
    override fun getWatchHistory(): Flow<List<WatchHistory>> {
        return watchHistoryDao.getWatchHistory().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun saveWatchHistory(item: WatchHistory) = withContext(Dispatchers.IO) {
        watchHistoryDao.insertWatchHistory(WatchHistoryEntity.fromDomain(item))
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.upsertWatchHistory(item)
        }
    }

    override suspend fun deleteWatchHistory(tmdbId: String) = withContext(Dispatchers.IO) {
        watchHistoryDao.deleteWatchHistory(tmdbId)
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.deleteWatchHistory(tmdbId)
        }
    }

    override suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        watchHistoryDao.clearWatchHistory()
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.clearWatchHistory()
        }
    }

    // Local Favorites
    override fun getFavorites(): Flow<List<Favorite>> {
        return favoritesDao.getFavorites().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override fun isFavorite(tmdbId: String): Flow<Boolean> {
        return favoritesDao.isFavorite(tmdbId).flowOn(Dispatchers.IO)
    }

    override suspend fun saveFavorite(item: Favorite) = withContext(Dispatchers.IO) {
        favoritesDao.insertFavorite(FavoriteEntity.fromDomain(item))
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.upsertFavorite(item)
        }
    }

    override suspend fun deleteFavorite(tmdbId: String) = withContext(Dispatchers.IO) {
        favoritesDao.deleteFavorite(tmdbId)
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.deleteFavorite(tmdbId)
        }
    }

    // Local Playback Resume
    override fun getAllPlaybackResumes(): Flow<List<PlaybackResume>> {
        return playbackResumeDao.getAllPlaybackResumes().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getPlaybackResume(
        tmdbId: String,
        season: Int,
        episode: Int
    ): PlaybackResume? = withContext(Dispatchers.IO) {
        val compositeId = PlaybackResumeEntity.buildId(tmdbId, season, episode)
        playbackResumeDao.getPlaybackResumeById(compositeId)?.toDomain()
    }

    override suspend fun getLatestPlaybackResume(
        tmdbId: String
    ): PlaybackResume? = withContext(Dispatchers.IO) {
        playbackResumeDao.getLatestPlaybackResume(tmdbId)?.toDomain()
    }

    override suspend fun savePlaybackResume(item: PlaybackResume) = withContext(Dispatchers.IO) {
        playbackResumeDao.insertPlaybackResume(PlaybackResumeEntity.fromDomain(item))
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.upsertPlaybackResume(item)
        }
    }

    override suspend fun deletePlaybackResume(tmdbId: String, season: Int, episode: Int) = withContext(Dispatchers.IO) {
        val compositeId = PlaybackResumeEntity.buildId(tmdbId, season, episode)
        playbackResumeDao.deletePlaybackResumeById(compositeId)
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.deletePlaybackResume(tmdbId, season, episode)
        }
    }

    override suspend fun deleteAllPlaybackResumesForMedia(tmdbId: String) = withContext(Dispatchers.IO) {
        playbackResumeDao.deleteAllResumesForMedia(tmdbId)
        if (authSessionManager?.getCurrentSession()?.isSignedIn == true) {
            authSessionManager.deleteAllPlaybackResumesForMedia(tmdbId)
        }
    }

    // Account Isolation & Cloud Sync
    override suspend fun clearLocalUserData() = withContext(Dispatchers.IO) {
        watchHistoryDao.clearWatchHistory()
        favoritesDao.clearAll()
        playbackResumeDao.clearAll()
    }

    override suspend fun pullCloudUserData(): Unit = withContext(Dispatchers.IO) {
        val auth = authSessionManager ?: return@withContext
        if (!auth.getCurrentSession().isSignedIn) return@withContext

        coroutineScope {
            val historyDeferred = async { auth.fetchWatchHistory() }
            val favoritesDeferred = async { auth.fetchFavorites() }
            val resumesDeferred = async { auth.fetchAllPlaybackResumes() }

            val history = historyDeferred.await()
            val favorites = favoritesDeferred.await()
            val resumes = resumesDeferred.await()

            // Timestamp-aware merge: keep newer local progress instead of blindly overwriting with stale cloud rows.
            history?.forEach { item ->
                val local = watchHistoryDao.getWatchHistoryById(item.tmdbId)
                if (local == null || item.lastWatchedTime >= local.lastWatchedTime) {
                    watchHistoryDao.insertWatchHistory(WatchHistoryEntity.fromDomain(item))
                }
            }
            favorites?.forEach { item ->
                val local = favoritesDao.getFavoriteById(item.tmdbId)
                if (local == null || item.addedAt >= local.addedAt) {
                    favoritesDao.insertFavorite(FavoriteEntity.fromDomain(item))
                }
            }
            resumes?.forEach { item ->
                val compositeId = PlaybackResumeEntity.buildId(item.tmdbId, item.seasonNumber, item.episodeNumber)
                val local = playbackResumeDao.getPlaybackResumeById(compositeId)
                if (local == null || item.updatedAt >= local.updatedAt) {
                    playbackResumeDao.insertPlaybackResume(PlaybackResumeEntity.fromDomain(item))
                }
            }
        }
    }
}
