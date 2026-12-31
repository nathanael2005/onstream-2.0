package com.nate.core.data.api

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

data class TmdbMediaDto(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("vote_average") val voteAverage: Double?,
    @SerializedName("media_type") val mediaType: String?,
    @SerializedName("genre_ids") val genreIds: List<Int>?
)

data class TmdbResponse<T>(
    @SerializedName("page") val page: Int,
    @SerializedName("results") val results: List<T>,
    @SerializedName("total_pages") val totalPages: Int,
    @SerializedName("total_results") val totalResults: Int
)

data class TmdbDetailDto(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("vote_average") val voteAverage: Double?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("genres") val genres: List<TmdbGenreDto>?,
    @SerializedName("tagline") val tagline: String?,
    @SerializedName("status") val status: String?,
    @SerializedName("number_of_seasons") val numberOfSeasons: Int?,
    @SerializedName("number_of_episodes") val numberOfEpisodes: Int?,
    @SerializedName("seasons") val seasons: List<TmdbSeasonInfoDto>?,
    @SerializedName("episode_run_time") val episodeRunTime: List<Int>? = null,
    @SerializedName("production_companies") val productionCompanies: List<TmdbNamedDto>? = null,
    @SerializedName("production_countries") val productionCountries: List<TmdbNamedDto>? = null,
    @SerializedName("origin_country") val originCountry: List<String>? = null,
    @SerializedName("credits") val credits: TmdbCreditsDto? = null,
    @SerializedName("videos") val videos: TmdbVideosDto? = null,
    @SerializedName("images") val images: TmdbImagesDto? = null,
    @SerializedName("external_ids") val externalIds: TmdbExternalIdsDto? = null,
    @SerializedName("recommendations") val recommendations: TmdbResponse<TmdbMediaDto>? = null,
    @SerializedName("release_dates") val releaseDates: TmdbReleaseDatesResponse? = null
)

data class TmdbReleaseDatesResponse(
    @SerializedName("results") val results: List<TmdbCountryReleaseDatesDto>? = null
)

data class TmdbCountryReleaseDatesDto(
    @SerializedName("iso_3166_1") val countryCode: String? = null,
    @SerializedName("release_dates") val releaseDates: List<TmdbReleaseDateEntryDto>? = null
)

data class TmdbReleaseDateEntryDto(
    @SerializedName("type") val type: Int? = null, // 1=Premiere, 2=Limited, 3=Theatrical, 4=Digital, 5=Physical, 6=TV
    @SerializedName("release_date") val releaseDate: String? = null
)

data class TmdbNamedDto(
    @SerializedName("name") val name: String?
)

data class TmdbCreditsDto(
    @SerializedName("cast") val cast: List<TmdbCastDto>?,
    @SerializedName("crew") val crew: List<TmdbCrewDto>? = null
)

data class TmdbCastDto(
    @SerializedName("name") val name: String?
)

data class TmdbCrewDto(
    @SerializedName("name") val name: String?,
    @SerializedName("job") val job: String?
)

data class TmdbVideosDto(
    @SerializedName("results") val results: List<TmdbVideoItemDto>?
)

data class TmdbVideoItemDto(
    @SerializedName("key") val key: String?,
    @SerializedName("site") val site: String?,
    @SerializedName("type") val type: String?,
    @SerializedName("official") val official: Boolean?
)

data class TmdbImagesDto(
    @SerializedName("logos") val logos: List<TmdbLogoDto>?
)

data class TmdbLogoDto(
    @SerializedName("file_path") val filePath: String?,
    @SerializedName("iso_639_1") val iso6391: String?,
    @SerializedName("vote_average") val voteAverage: Double?
)

data class TmdbExternalIdsDto(
    @SerializedName("imdb_id") val imdbId: String?
)

data class TmdbWatchProvidersResponse(
    @SerializedName("id") val id: Int,
    @SerializedName("results") val results: Map<String, TmdbWatchProviderRegionDto>?
)

data class TmdbWatchProviderRegionDto(
    @SerializedName("flatrate") val flatrate: List<TmdbWatchProviderItemDto>? = null,
    @SerializedName("free") val free: List<TmdbWatchProviderItemDto>? = null,
    @SerializedName("ads") val ads: List<TmdbWatchProviderItemDto>? = null,
    @SerializedName("rent") val rent: List<TmdbWatchProviderItemDto>? = null,
    @SerializedName("buy") val buy: List<TmdbWatchProviderItemDto>? = null
)

data class TmdbWatchProviderItemDto(
    @SerializedName("provider_id") val providerId: Int,
    @SerializedName("provider_name") val providerName: String?,
    @SerializedName("logo_path") val logoPath: String?
)

data class TmdbSeasonInfoDto(
    @SerializedName("id") val id: Int,
    @SerializedName("season_number") val seasonNumber: Int,
    @SerializedName("name") val name: String?,
    @SerializedName("episode_count") val episodeCount: Int?,
    @SerializedName("poster_path") val posterPath: String?
)

data class TmdbSeasonDetailDto(
    @SerializedName("id") val id: Int,
    @SerializedName("season_number") val seasonNumber: Int,
    @SerializedName("name") val name: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("episodes") val episodes: List<TmdbEpisodeDto>?
)

data class TmdbEpisodeDto(
    @SerializedName("id") val id: Int,
    @SerializedName("episode_number") val episodeNumber: Int,
    @SerializedName("season_number") val seasonNumber: Int,
    @SerializedName("name") val name: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("still_path") val stillPath: String?,
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("vote_average") val voteAverage: Double?
)

data class TmdbGenreDto(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String
)

interface MediaApiService {

    @GET("trending/movie/day")
    suspend fun getTrendingMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("trending/tv/day")
    suspend fun getTrendingTv(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("movie/popular")
    suspend fun getPopularMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("tv/popular")
    suspend fun getPopularTv(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("movie/top_rated")
    suspend fun getTopRatedMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("tv/top_rated")
    suspend fun getTopRatedTv(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("movie/now_playing")
    suspend fun getNowPlayingMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("tv/airing_today")
    suspend fun getAiringTodayTv(
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("page") page: Int = 1
    ): TmdbResponse<TmdbMediaDto>

    // Single round-trip fetches cast, director, trailers, PNG logos, IMDb ID, recommendations & release_dates!
    @GET("movie/{id}")
    suspend fun getMovieDetail(
        @Path("id") id: String,
        @Query("append_to_response") appendToResponse: String = "credits,videos,images,external_ids,recommendations,release_dates",
        @Query("include_image_language") includeImageLanguage: String = "en,null"
    ): TmdbDetailDto

    @GET("tv/{id}")
    suspend fun getTvDetail(
        @Path("id") id: String,
        @Query("append_to_response") appendToResponse: String = "credits,videos,images,external_ids,recommendations",
        @Query("include_image_language") includeImageLanguage: String = "en,null"
    ): TmdbDetailDto

    @GET("movie/{id}/watch/providers")
    suspend fun getMovieWatchProviders(
        @Path("id") id: String
    ): TmdbWatchProvidersResponse

    @GET("tv/{id}/watch/providers")
    suspend fun getTvWatchProviders(
        @Path("id") id: String
    ): TmdbWatchProvidersResponse

    @GET("tv/{id}/season/{season_number}")
    suspend fun getTvSeasonDetail(
        @Path("id") id: String,
        @Path("season_number") seasonNumber: Int
    ): TmdbSeasonDetailDto

    @GET("movie/{id}/similar")
    suspend fun getSimilarMovies(
        @Path("id") id: String
    ): TmdbResponse<TmdbMediaDto>

    @GET("tv/{id}/similar")
    suspend fun getSimilarTv(
        @Path("id") id: String
    ): TmdbResponse<TmdbMediaDto>

    @GET("discover/movie")
    suspend fun getDiscoverMovies(
        @Query("with_genres") genreId: String?,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_companies") companies: String? = null,
        @Query("with_release_type") releaseType: String? = null,
        @Query("release_date.lte") releaseDateLte: String? = null
    ): TmdbResponse<TmdbMediaDto>

    @GET("discover/tv")
    suspend fun getDiscoverTv(
        @Query("with_genres") genreId: String?,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_companies") companies: String? = null
    ): TmdbResponse<TmdbMediaDto>
}
