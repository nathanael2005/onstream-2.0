package com.nate.core.di

import android.content.Context
import android.content.pm.ApplicationInfo
import com.nate.core.data.api.MediaApiService
import com.nate.core.data.api.RetryInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * Cached IPv4-first hybrid DNS:
 * 1) 5-min positive cache & 30s negative cache (eliminates repeated DNS lookups across hops)
 * 2) System DNS first (keeps CDN POP aligned with WebView IP tokens)
 * 3) Google DoH fallback when ISP DNS fails or returns empty
 */
class CachedHybridDns(
    private val dohDns: Dns?
) : Dns {
    private data class CacheEntry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val positiveCache = ConcurrentHashMap<String, CacheEntry>()
    private val negativeCache = ConcurrentHashMap<String, Long>()

    override fun lookup(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        positiveCache[hostname]?.let { entry ->
            if (entry.expiresAtMs > now && entry.addresses.isNotEmpty()) {
                return entry.addresses
            }
            positiveCache.remove(hostname)
        }

        val skipSystem = (negativeCache[hostname] ?: 0L) > now
        val resolved = if (!skipSystem) {
            try {
                Dns.SYSTEM.lookup(hostname)
            } catch (_: Exception) {
                negativeCache[hostname] = now + 30_000L
                emptyList()
            }
        } else {
            emptyList()
        }.ifEmpty {
            dohDns?.lookup(hostname) ?: emptyList()
        }

        if (resolved.isEmpty()) {
            throw java.net.UnknownHostException("Unable to resolve $hostname via System DNS or DoH")
        }

        val ipv4First = resolved.filterIsInstance<Inet4Address>().ifEmpty { resolved }
        positiveCache[hostname] = CacheEntry(ipv4First, now + 300_000L)
        return ipv4First
    }
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val BASE_URL = "https://api.themoviedb.org/3/"
    private const val TMDB_API_KEY = "21a41952baa4e07ec88eecc83aa06014"

    @Provides
    @Singleton
    fun provideConnectionPool(): ConnectionPool {
        return ConnectionPool(10, 5, TimeUnit.MINUTES)
    }

    @Provides
    @Singleton
    fun provideHybridDns(connectionPool: ConnectionPool): Dns {
        val bootstrap = OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
        val doh = try {
            DnsOverHttps.Builder()
                .client(bootstrap)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    listOf(
                        InetAddress.getByName("8.8.8.8"),
                        InetAddress.getByName("8.8.4.4")
                    )
                )
                .build()
        } catch (_: Exception) {
            null
        }
        return CachedHybridDns(doh)
    }

    @Provides
    @Singleton
    fun provideLoggingInterceptor(@ApplicationContext context: Context): HttpLoggingInterceptor {
        val isDebug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return HttpLoggingInterceptor().apply {
            // Never log headers in release builds (saves CPU, GC, and avoids leaking tokens)
            level = if (isDebug) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }
    }

    @Provides
    @Singleton
    fun provideRetryInterceptor(): RetryInterceptor {
        return RetryInterceptor(maxRetries = 2, initialDelayMs = 300L)
    }

    @Provides
    @Singleton
    @Named("tmdbApiKeyInterceptor")
    fun provideApiKeyInterceptor(): Interceptor {
        return Interceptor { chain ->
            val original = chain.request()
            val url = original.url.newBuilder()
                .addQueryParameter("api_key", TMDB_API_KEY)
                .build()
            chain.proceed(original.newBuilder().url(url).build())
        }
    }

    @Provides
    @Singleton
    @Named("sharedBaseClient")
    fun provideSharedBaseClient(
        connectionPool: ConnectionPool,
        hybridDns: Dns
    ): OkHttpClient {
        // Strict default TLS & hostname verification — NO trust-all SSL bypass!
        return OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .dns(hybridDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        @Named("sharedBaseClient") baseClient: OkHttpClient,
        loggingInterceptor: HttpLoggingInterceptor,
        retryInterceptor: RetryInterceptor,
        @Named("tmdbApiKeyInterceptor") apiKeyInterceptor: Interceptor
    ): OkHttpClient {
        return baseClient.newBuilder()
            .addInterceptor(apiKeyInterceptor)
            .addInterceptor(loggingInterceptor)
            .addInterceptor(retryInterceptor)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    @Provides
    @Singleton
    fun provideMediaApiService(retrofit: Retrofit): MediaApiService {
        return retrofit.create(MediaApiService::class.java)
    }
}
