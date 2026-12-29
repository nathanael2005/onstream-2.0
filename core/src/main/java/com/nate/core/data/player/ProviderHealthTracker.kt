package com.nate.core.data.player

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Adaptive EWMA Provider Health Tracker.
 * Automatically ranks the fastest healthy streaming providers first and quarantines
 * broken/SSL-expired/403 hosts on temporary cooldown so movie open times stay fast.
 */
object ProviderHealthTracker {

    private const val PREFS_NAME = "provider_health_v1"
    private const val PREF_KEY = "stats_json"
    private const val ALPHA = 0.35 // EWMA smoothing weight for latest observation
    private const val FAILURE_COOLDOWN_MS = 10L * 60L * 1000L // 10 min after 2+ failures
    private const val SSL_COOLDOWN_MS = 60L * 60L * 1000L // 1 hour after SSL cert error

    data class Stats(
        val successEwma: Double = 0.5,
        val latencyEwmaMs: Double = 3000.0,
        val consecutiveFailures: Int = 0,
        val cooldownUntilMs: Long = 0L,
        val lastFailureReason: String? = null
    )

    private val statsMap = ConcurrentHashMap<String, Stats>()
    @Volatile
    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val raw = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(PREF_KEY, null)
                if (!raw.isNullOrBlank()) {
                    val root = JSONObject(raw)
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        val o = root.optJSONObject(id) ?: continue
                        statsMap[id] = Stats(
                            successEwma = o.optDouble("s", 0.5),
                            latencyEwmaMs = o.optDouble("l", 3000.0),
                            consecutiveFailures = o.optInt("f", 0),
                            cooldownUntilMs = o.optLong("c", 0L),
                            lastFailureReason = o.optString("r").ifBlank { null }
                        )
                    }
                }
            }
            loaded = true
        }
    }

    fun recordSuccess(context: Context, serverId: String, latencyMs: Long) {
        init(context)
        val prev = statsMap[serverId] ?: Stats()
        val updated = Stats(
            successEwma = (prev.successEwma * (1.0 - ALPHA)) + ALPHA,
            latencyEwmaMs = (prev.latencyEwmaMs * (1.0 - ALPHA)) + (latencyMs.coerceIn(100L, 15_000L) * ALPHA),
            consecutiveFailures = 0,
            cooldownUntilMs = 0L,
            lastFailureReason = null
        )
        statsMap[serverId] = updated
        persist(context)
    }

    fun recordFailure(context: Context, serverId: String, reason: String) {
        init(context)
        val prev = statsMap[serverId] ?: Stats()
        val fails = prev.consecutiveFailures + 1
        val now = System.currentTimeMillis()
        val isSsl = reason.contains("ssl", ignoreCase = true) || reason.contains("cert", ignoreCase = true)
        val cooldown = when {
            isSsl -> now + SSL_COOLDOWN_MS
            fails >= 2 -> now + FAILURE_COOLDOWN_MS
            else -> 0L
        }
        statsMap[serverId] = Stats(
            successEwma = prev.successEwma * (1.0 - ALPHA),
            latencyEwmaMs = prev.latencyEwmaMs,
            consecutiveFailures = fails,
            cooldownUntilMs = cooldown,
            lastFailureReason = reason
        )
        persist(context)
    }

    fun <T> rankCandidates(
        context: Context,
        candidates: List<T>,
        idSelector: (T) -> String
    ): List<T> {
        init(context)
        val now = System.currentTimeMillis()
        val (healthy, cooled) = candidates.partition { item ->
            val st = statsMap[idSelector(item)]
            st == null || st.cooldownUntilMs <= now
        }
        fun score(item: T, originalIndex: Int): Double {
            val st = statsMap[idSelector(item)] ?: return 0.50 - (originalIndex * 0.005)
            val latencyFactor = 1.0 - (st.latencyEwmaMs / 10_000.0).coerceIn(0.0, 0.85)
            return (st.successEwma * 0.72) + (latencyFactor * 0.28) - (originalIndex * 0.002)
        }
        val indexMap = candidates.withIndex().associate { idSelector(it.value) to it.index }
        val sortedHealthy = healthy.sortedByDescending { score(it, indexMap[idSelector(it)] ?: 0) }
        val sortedCooled = cooled.sortedBy { statsMap[idSelector(it)]?.cooldownUntilMs ?: 0L }
        return sortedHealthy + sortedCooled
    }

    fun getStats(serverId: String): Stats? = statsMap[serverId]

    fun getAllStats(): Map<String, Stats> = statsMap.toMap()

    fun resetAll(context: Context) {
        statsMap.clear()
        loaded = true
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(PREF_KEY)
                .apply()
        }
    }

    private fun persist(context: Context) {
        runCatching {
            val root = JSONObject()
            statsMap.forEach { (id, st) ->
                root.put(
                    id,
                    JSONObject()
                        .put("s", st.successEwma)
                        .put("l", st.latencyEwmaMs)
                        .put("f", st.consecutiveFailures)
                        .put("c", st.cooldownUntilMs)
                        .put("r", st.lastFailureReason ?: "")
                )
            }
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_KEY, root.toString())
                .apply()
        }
    }
}
