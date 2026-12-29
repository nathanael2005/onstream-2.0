package com.nate.core.data.repository

import com.nate.core.data.api.MediaApiService
import com.nate.core.data.api.RetryInterceptor
import com.nate.core.data.local.FavoritesDao
import com.nate.core.data.local.PlaybackResumeDao
import com.nate.core.data.local.WatchHistoryDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class MediaRepositoryTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var apiService: MediaApiService
    private lateinit var repository: MediaRepositoryImpl

    private val watchHistoryDao = mock(WatchHistoryDao::class.java)
    private val favoritesDao = mock(FavoritesDao::class.java)
    private val playbackResumeDao = mock(PlaybackResumeDao::class.java)

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        val client = OkHttpClient.Builder()
            .addInterceptor(RetryInterceptor(maxRetries = 2, initialDelayMs = 10))
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        apiService = retrofit.create(MediaApiService::class.java)

        repository = MediaRepositoryImpl(
            apiService = apiService,
            watchHistoryDao = watchHistoryDao,
            favoritesDao = favoritesDao,
            playbackResumeDao = playbackResumeDao
        )
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testGetTrendingMapsTmdbResultsToDomainCorrectly() = runTest {
        val movieJson = """
            {
              "page": 1,
              "total_pages": 1,
              "total_results": 1,
              "results": [
                {
                  "id": 1083381,
                  "title": "Backrooms",
                  "overview": "A strange doorway appears in the basement of a furniture showroom.",
                  "poster_path": "/poster.jpg",
                  "backdrop_path": "/backdrop.jpg",
                  "release_date": "2026-05-27",
                  "vote_average": 7.0
                }
              ]
            }
        """.trimIndent()

        val tvJson = """
            {
              "page": 1,
              "total_pages": 1,
              "total_results": 1,
              "results": [
                {
                  "id": 1396,
                  "name": "Breaking Bad",
                  "overview": "A chemistry teacher diagnosed with cancer.",
                  "poster_path": "/bb.jpg",
                  "backdrop_path": "/bb_bg.jpg",
                  "first_air_date": "2008-01-20",
                  "vote_average": 9.5
                }
              ]
            }
        """.trimIndent()

        mockWebServer.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                return when {
                    request.path?.startsWith("/trending/movie") == true ->
                        MockResponse().setResponseCode(200).setBody(movieJson)
                    request.path?.startsWith("/trending/tv") == true ->
                        MockResponse().setResponseCode(200).setBody(tvJson)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val items = repository.getTrending(1)

        assertEquals(2, items.size)
        val movie = items.first { it.tmdbId == "1083381" }
        assertEquals("Backrooms", movie.title)
        assertEquals("movie", movie.mediaType)
        assertEquals("2026", movie.releaseYear)

        val show = items.first { it.tmdbId == "1396" }
        assertEquals("Breaking Bad", show.title)
        assertEquals("tv", show.mediaType)
        assertEquals("2008", show.releaseYear)
    }

    @Test
    fun testRetryInterceptorSuccessAfterOneFailure() = runTest {
        val detailJson = """
            {
              "id": 550,
              "title": "Fight Club",
              "overview": "An insomniac office worker...",
              "poster_path": "/fc.jpg",
              "backdrop_path": "/fc_bg.jpg",
              "release_date": "1999-10-15",
              "vote_average": 8.4,
              "runtime": 139,
              "genres": [{"id": 18, "name": "Drama"}],
              "tagline": "Mischief. Mayhem. Soap."
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(503).setBody("Service Unavailable"))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailJson))

        val item = repository.getMediaDetail("movie", "550")

        assertEquals("550", item.tmdbId)
        assertEquals("Fight Club", item.title)
        assertEquals("2h 19m", item.runtime)
        assertEquals("1999", item.releaseYear)
    }
}
