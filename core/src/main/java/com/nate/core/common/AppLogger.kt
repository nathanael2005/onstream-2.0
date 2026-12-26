package com.nate.core.common

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Low-GC Centralized Logger for Nati TV / OnStream.
 * Uses a bounded ArrayDeque ring buffer and ThreadLocal SimpleDateFormat,
 * avoiding full-queue list copies on every log event (critical on 1GB RAM TVs).
 */
object AppLogger {
    private const val MASTER_TAG = "NateTV"
    private const val MAX_ON_SCREEN_LOGS = 200
    private const val EMIT_INTERVAL_MS = 250L

    private val lock = Any()
    private val ringBuffer = ArrayDeque<String>(MAX_ON_SCREEN_LOGS)
    private var lastEmitMs = 0L

    private val _liveLogs = MutableStateFlow<List<String>>(emptyList())
    val liveLogs: StateFlow<List<String>> = _liveLogs.asStateFlow()

    @Volatile
    var liveLoggingEnabled: Boolean = false

    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    }

    private fun pushLog(formatted: String, forceEmit: Boolean = false) {
        val now = System.currentTimeMillis()
        var snapshot: List<String>? = null
        synchronized(lock) {
            if (ringBuffer.size >= MAX_ON_SCREEN_LOGS) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(formatted)
            // Only allocate snapshot list when inspector is listening or on errors, throttled
            if (forceEmit || (liveLoggingEnabled && now - lastEmitMs >= EMIT_INTERVAL_MS)) {
                lastEmitMs = now
                snapshot = ArrayList(ringBuffer)
            }
        }
        snapshot?.let { _liveLogs.value = it }
    }

    fun getSnapshot(): List<String> = synchronized(lock) { ArrayList(ringBuffer) }

    fun d(category: String, message: String) {
        val formatted = formatMessage(category, message)
        Log.d(MASTER_TAG, formatted)
        pushLog(formatted)
    }

    fun i(category: String, message: String) {
        val formatted = formatMessage(category, message)
        Log.i(MASTER_TAG, formatted)
        pushLog(formatted)
    }

    fun w(category: String, message: String, throwable: Throwable? = null) {
        val formatted = if (throwable != null) {
            val f = formatMessage(category, message)
            Log.w(MASTER_TAG, f, throwable)
            "$f (${throwable.message})"
        } else {
            val f = formatMessage(category, message)
            Log.w(MASTER_TAG, f)
            f
        }
        pushLog(formatted)
    }

    fun e(category: String, message: String, throwable: Throwable? = null) {
        val formatted = if (throwable != null) {
            val f = formatMessage(category, message)
            Log.e(MASTER_TAG, f, throwable)
            "$f (${throwable.message})"
        } else {
            val f = formatMessage(category, message)
            Log.e(MASTER_TAG, f)
            f
        }
        pushLog(formatted, forceEmit = true)
    }

    fun player(message: String) = i("🎬 PLAYER", message)
    fun network(message: String) = i("🌐 NETWORK", message)
    fun stream(message: String) = i("⚡ STREAM", message)
    fun web(message: String) = i("🕸️ WEBVIEW", message)
    fun nav(message: String) = d("🧭 NAV", message)
    fun error(message: String, t: Throwable? = null) = e("❌ ERROR", message, t)

    private fun formatMessage(category: String, message: String): String {
        val time = timeFormatter.get()?.format(Date()) ?: "--:--:--"
        return "[$time $category] $message"
    }
}
