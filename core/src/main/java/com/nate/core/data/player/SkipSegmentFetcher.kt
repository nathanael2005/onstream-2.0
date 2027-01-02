package com.nate.core.data.player

import androidx.compose.runtime.Immutable
import com.nate.core.common.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class SkipSegmentType(val label: String) {
    RECAP("Skip Recap"),
    INTRO("Skip Intro"),
    OUTRO("Skip Outro")
}

@Immutable
data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long,
    val source: String // "community", "subtitles", "learned"
)

/**
 * 3-Tier Skip Intro / Recap / Outro Engine:
 * - Tier 1: Community timestamps via TheIntroDB / IntroDB public APIs.
 * - Tier 2: Smart subtitle cue pattern detection (`♪`, `[opening theme]`, `[ending theme]`, etc.).
 * - Tier 3: Guardrails ensuring segments are realistic (10s–180s) and never skip near episode end.
 */
object SkipSegmentFetcher {

    private const val MIN_SEGMENT_MS = 10_000L
    private const val MAX_SEGMENT_MS = 180_000L
    private const val MAX_INTRO_START_MS = 7 * 60_000L
    private const val PRE_DIALOGUE_LEAD_MS = 5_000L
    private const val ALIGN_LOOKBACK_MS = 10_000L
    private const val ALIGN_LOOKAHEAD_MS = 25_000L

    private val cache = ConcurrentHashMap<String, List<SkipSegment>>()

    @Volatile
    private var sharedClient: OkHttpClient? = null

    fun attachSharedClient(client: OkHttpClient) {
        sharedClient = client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val fallbackClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private fun http(): OkHttpClient = sharedClient ?: fallbackClient

    suspend fun fetchSegments(
        tmdbId: String,
        imdbId: String?,
        season: Int,
        episode: Int
    ): List<SkipSegment> = withContext(Dispatchers.IO) {
        val key = "${tmdbId}_s${season}_e${episode}"
        cache[key]?.let { return@withContext it }

        // 1. Primary: TheIntroDB (keyed by TMDB ID)
        val theIntroDb = fetchFromTheIntroDb(tmdbId, season, episode)
        if (theIntroDb.isNotEmpty()) {
            AppLogger.i("SKIP", "Loaded ${theIntroDb.size} segment(s) from TheIntroDB for $key")
            if (cache.size > 40) cache.clear()
            cache[key] = theIntroDb
            return@withContext theIntroDb
        }

        // 2. Secondary: IntroDB (keyed by IMDb ID)
        if (!imdbId.isNullOrBlank() && imdbId.startsWith("tt")) {
            val introDb = fetchFromIntroDb(imdbId, season, episode)
            if (introDb.isNotEmpty()) {
                AppLogger.i("SKIP", "Loaded ${introDb.size} segment(s) from IntroDB for $imdbId S${season}E${episode}")
                if (cache.size > 40) cache.clear()
                cache[key] = introDb
                return@withContext introDb
            }
        }

        emptyList()
    }

    private fun fetchFromTheIntroDb(tmdbId: String, season: Int, episode: Int): List<SkipSegment> {
        val url = "https://api.theintrodb.org/v1/media?tmdb_id=$tmdbId&season=$season&episode=$episode"
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            http().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("{")) return@use emptyList()
                val root = JSONObject(body)
                val out = mutableListOf<SkipSegment>()
                parseSegmentObject(root.optJSONObject("recap"), SkipSegmentType.RECAP)?.let(out::add)
                parseSegmentObject(root.optJSONObject("intro"), SkipSegmentType.INTRO)?.let(out::add)
                parseSegmentObject(root.optJSONObject("outro"), SkipSegmentType.OUTRO)?.let(out::add)
                out
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromIntroDb(imdbId: String, season: Int, episode: Int): List<SkipSegment> {
        val url = "https://api.introdb.app/intro?imdb_id=$imdbId&season=$season&episode=$episode"
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            http().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("{")) return@use emptyList()
                val obj = JSONObject(body)
                val seg = parseSegmentObject(obj, SkipSegmentType.INTRO)
                if (seg != null) listOf(seg) else emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun parseSegmentObject(obj: JSONObject?, type: SkipSegmentType): SkipSegment? {
        if (obj == null) return null
        val startMs = when {
            obj.has("start_ms") -> obj.optLong("start_ms", -1L)
            obj.has("start_sec") -> (obj.optDouble("start_sec", -1.0) * 1000.0).toLong()
            obj.has("start") -> (obj.optDouble("start", -1.0) * 1000.0).toLong()
            else -> -1L
        }
        val endMs = when {
            obj.has("end_ms") -> obj.optLong("end_ms", -1L)
            obj.has("end_sec") -> (obj.optDouble("end_sec", -1.0) * 1000.0).toLong()
            obj.has("end") -> (obj.optDouble("end", -1.0) * 1000.0).toLong()
            else -> -1L
        }
        return validateSegment(SkipSegment(type, startMs, endMs, source = "community"))
    }

    /**
     * Tier 2 fallback: detects opening/closing theme music blocks from parsed SRT/VTT cues.
     */
    fun detectFromSubtitles(cues: List<SubtitleCue>): List<SkipSegment> {
        if (cues.isEmpty()) return emptyList()
        val out = mutableListOf<SkipSegment>()

        val introMarkers = listOf("theme music", "opening theme", "intro music", "main title", "♪", "♫")
        val introCues = cues.filter { cue ->
            cue.startMs <= MAX_INTRO_START_MS &&
                introMarkers.any { marker -> cue.text.contains(marker, ignoreCase = true) }
        }

        if (introCues.isNotEmpty()) {
            // Merge contiguous music cues separated by <= 15s into one intro block
            var blockStart = introCues.first().startMs
            var blockEnd = introCues.first().endMs
            for (i in 1 until introCues.size) {
                val cue = introCues[i]
                if (cue.startMs - blockEnd <= 15_000L) {
                    blockEnd = maxOf(blockEnd, cue.endMs)
                } else {
                    if (blockEnd - blockStart >= MIN_SEGMENT_MS) break
                    blockStart = cue.startMs
                    blockEnd = cue.endMs
                }
            }
            validateSegment(SkipSegment(SkipSegmentType.INTRO, blockStart, blockEnd, source = "subtitles"))?.let(out::add)
        }

        val recapMarkers = listOf("previously on", "last time on")
        val recapCue = cues.firstOrNull { cue ->
            cue.startMs <= 90_000L && recapMarkers.any { m -> cue.text.contains(m, ignoreCase = true) }
        }
        if (recapCue != null) {
            val recapEnd = (recapCue.startMs + 45_000L)
            validateSegment(SkipSegment(SkipSegmentType.RECAP, recapCue.startMs, recapEnd, source = "subtitles"))?.let(out::add)
        }

        return alignIntroEndWithSubtitles(out, cues)
    }

    private fun isMusicOrMarkerCue(cue: SubtitleCue): Boolean {
        val text = cue.text.trim()
        if (text.isEmpty()) return true
        val lower = text.lowercase()
        if (text.contains("♪") || text.contains("♫")) return true
        val markers = listOf(
            "theme music", "opening theme", "intro music", "main title",
            "ending theme", "instrumental", "[music]", "(music)",
            "[theme", "(theme", "♪", "♫"
        )
        return markers.any { lower.contains(it) }
    }

    /**
     * Aligns INTRO end times to 5 seconds before the first real dialogue subtitle cue
     * after the music/intro ends, preventing skips from cutting into speech or missing the
     * opening seconds of the scene.
     */
    fun alignIntroEndWithSubtitles(
        segments: List<SkipSegment>,
        cues: List<SubtitleCue>
    ): List<SkipSegment> {
        if (segments.isEmpty() || cues.isEmpty()) return segments
        val dialogueCues = cues.filterNot { isMusicOrMarkerCue(it) }.sortedBy { it.startMs }
        if (dialogueCues.isEmpty()) return segments

        return segments.map { seg ->
            if (seg.type != SkipSegmentType.INTRO) return@map seg
            val windowStart = (seg.endMs - ALIGN_LOOKBACK_MS).coerceAtLeast(seg.startMs + MIN_SEGMENT_MS)
            val windowEnd = seg.endMs + ALIGN_LOOKAHEAD_MS
            val firstDialogue = dialogueCues.firstOrNull { cue ->
                cue.startMs in windowStart..windowEnd
            } ?: return@map seg

            val alignedEnd = (firstDialogue.startMs - PRE_DIALOGUE_LEAD_MS)
                .coerceAtLeast(seg.startMs + MIN_SEGMENT_MS)
            if (alignedEnd != seg.endMs && alignedEnd <= windowEnd) {
                seg.copy(endMs = alignedEnd)
            } else {
                seg
            }
        }
    }

    fun validateSegment(segment: SkipSegment): SkipSegment? {
        if (segment.startMs < 0L || segment.endMs <= segment.startMs) return null
        val len = segment.endMs - segment.startMs
        if (len < MIN_SEGMENT_MS || len > MAX_SEGMENT_MS) return null
        if (segment.type == SkipSegmentType.INTRO && segment.startMs > MAX_INTRO_START_MS) return null
        return segment
    }

    fun findActiveSegment(
        segments: List<SkipSegment>,
        positionMs: Long,
        durationMs: Long = 0L
    ): SkipSegment? {
        if (segments.isEmpty() || positionMs < 0L) return null
        return segments.firstOrNull { seg ->
            if (positionMs !in seg.startMs until seg.endMs) return@firstOrNull false
            if (seg.type == SkipSegmentType.INTRO && durationMs > 0L && seg.endMs >= durationMs - 60_000L) {
                return@firstOrNull false
            }
            true
        }
    }
}
