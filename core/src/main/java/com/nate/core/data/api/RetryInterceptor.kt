package com.nate.core.data.api

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ThreadLocalRandom

/**
 * Fast, cancellation-aware retry interceptor for idempotent requests (GET/HEAD).
 * Uses short jittered exponential backoff instead of multi-second blocking sleeps.
 */
class RetryInterceptor(
    private val maxRetries: Int = 2,
    private val initialDelayMs: Long = 300L
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isIdempotent = request.method.equals("GET", ignoreCase = true) ||
            request.method.equals("HEAD", ignoreCase = true)
        if (!isIdempotent) {
            return chain.proceed(request)
        }

        var response: Response? = null
        var exception: IOException? = null
        var tryCount = 0
        var currentDelay = initialDelayMs

        while (tryCount <= maxRetries) {
            if (chain.call().isCanceled()) {
                throw IOException("Call canceled")
            }
            try {
                exception = null
                if (tryCount > 0) {
                    val jitter = if (currentDelay > 20L) {
                        ThreadLocalRandom.current().nextLong(0L, currentDelay / 3L + 1L)
                    } else 0L
                    Thread.sleep(currentDelay + jitter)
                    currentDelay = (currentDelay * 2).coerceAtMost(1500L)
                }
                response = chain.proceed(request)
                if (response.isSuccessful || (response.code != 408 && response.code < 500)) {
                    return response
                }
                if (tryCount < maxRetries) {
                    response.close()
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Retry interrupted", e)
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                exception = e
            }
            tryCount++
        }

        return response ?: throw exception ?: IOException("Failed to execute request after $maxRetries retries")
    }
}
