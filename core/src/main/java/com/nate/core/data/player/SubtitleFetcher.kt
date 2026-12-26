package com.nate.core.data.player

import com.nate.core.common.AppLogger
import com.nate.core.domain.model.SubtitleLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Non-blocking external subtitle auto-downloader.
 * - Accepts optional [imdbIdHint] to skip the redundant TMDB external_ids HTTP RTT.
 * - Shares an injected OkHttpClient pool when provided via [attachSharedClient].
 * - Auto-detects UTF-8 vs Windows-1252/Latin1 encoding and caches downloaded SRT/VTT text.
 */
object SubtitleFetcher {

    private const val TMDB_API_KEY = "21a41952baa4e07ec88eecc83aa06014"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val OPENSUB_UA = "TemporaryUserAgent"

    @Volatile
    private var sharedClient: OkHttpClient? = null

    private val textCache = ConcurrentHashMap<String, String>()
    private val listCache = ConcurrentHashMap<String, List<SubtitleLink>>()

    fun attachSharedClient(client: OkHttpClient) {
        sharedClient = client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val fallbackClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun http(): OkHttpClient = sharedClient ?: fallbackClient

    private val LANGUAGE_NAMES = mapOf(
        "en" to "English",
        "eng" to "English",
        "es" to "Spanish",
        "spa" to "Spanish",
        "fr" to "French",
        "fra" to "French",
        "fre" to "French",
        "de" to "German",
        "deu" to "German",
        "ger" to "German",
        "it" to "Italian",
        "ita" to "Italian",
        "pt" to "Portuguese",
        "por" to "Portuguese",
        "pob" to "Portuguese (BR)",
        "ar" to "Arabic",
        "ara" to "Arabic",
        "am" to "Amharic",
        "amh" to "Amharic",
        "hi" to "Hindi",
        "hin" to "Hindi",
        "ru" to "Russian",
        "rus" to "Russian",
        "ja" to "Japanese",
        "jpn" to "Japanese",
        "ko" to "Korean",
        "kor" to "Korean",
        "zh" to "Chinese",
        "zho" to "Chinese",
        "chi" to "Chinese",
        "nl" to "Dutch",
        "nld" to "Dutch",
        "dut" to "Dutch",
        "tr" to "Turkish",
        "tur" to "Turkish",
        "pl" to "Polish",
        "pol" to "Polish",
        "sv" to "Swedish",
        "swe" to "Swedish",
        "id" to "Indonesian",
        "ind" to "Indonesian"
    )

    suspend fun fetchSubtitles(
        tmdbId: String,
        isTv: Boolean,
        season: Int? = null,
        episode: Int? = null,
        imdbIdHint: String? = null
    ): List<SubtitleLink> = withContext(Dispatchers.IO) {
        if (tmdbId.isBlank()) return@withContext emptyList()

        val s = season ?: 1
        val ep = episode ?: 1
        val cacheKey = "${if (isTv) "tv" else "m"}_${tmdbId}_${s}_${ep}"
        listCache[cacheKey]?.let { return@withContext it }

        // 1. Reuse IMDb ID from MediaDetail whenever available (saves 1 full HTTP round-trip!)
        val imdbId = imdbIdHint?.takeIf { it.startsWith("tt") } ?: resolveImdbId(tmdbId, isTv)
        if (imdbId.isNullOrBlank()) {
            AppLogger.w("SUBTITLES", "No IMDb ID found for tmdbId=$tmdbId (isTv=$isTv)")
            return@withContext emptyList()
        }

        // 2. Primary: OpenSubtitles v3 Stremio addon
        val stremioSubs = fetchFromOpenSubtitlesV3(imdbId, isTv, s, ep)
        if (stremioSubs.isNotEmpty()) {
            AppLogger.i("SUBTITLES", "Auto-fetched ${stremioSubs.size} subtitle track(s) from OpenSubtitles v3 for $imdbId")
            if (listCache.size > 30) listCache.clear()
            listCache[cacheKey] = stremioSubs
            return@withContext stremioSubs
        }

        // 3. Fallback: OpenSubtitles legacy REST endpoint
        val restSubs = fetchFromOpenSubtitlesRest(imdbId, isTv, s, ep)
        if (restSubs.isNotEmpty()) {
            AppLogger.i("SUBTITLES", "Auto-fetched ${restSubs.size} subtitle track(s) from OpenSubtitles REST for $imdbId")
            if (listCache.size > 30) listCache.clear()
            listCache[cacheKey] = restSubs
            return@withContext restSubs
        }

        AppLogger.w("SUBTITLES", "No external subtitles found for tmdbId=$tmdbId / imdbId=$imdbId")
        emptyList()
    }

    private fun resolveImdbId(tmdbId: String, isTv: Boolean): String? {
        if (tmdbId.startsWith("tt")) return tmdbId
        val mediaSegment = if (isTv) "tv" else "movie"
        val url = "https://api.themoviedb.org/3/$mediaSegment/$tmdbId/external_ids?api_key=$TMDB_API_KEY"
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            http().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w("SUBTITLES", "TMDB external_ids HTTP ${resp.code} for $mediaSegment/$tmdbId")
                    return null
                }
                val body = resp.body?.string()?.trim().orEmpty()
                val json = JSONObject(body)
                json.optString("imdb_id").takeIf { it.startsWith("tt") }
            }
        } catch (e: Exception) {
            AppLogger.w("SUBTITLES", "Failed to resolve IMDb ID for $tmdbId: ${e.message}")
            null
        }
    }

    private fun fetchFromOpenSubtitlesV3(
        imdbId: String,
        isTv: Boolean,
        season: Int,
        episode: Int
    ): List<SubtitleLink> {
        val url = if (isTv) {
            "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
        } else {
            "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
        }

        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            http().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w("SUBTITLES", "OpenSubtitles v3 HTTP ${resp.code} for $imdbId")
                    return emptyList()
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("{")) return emptyList()

                val root = JSONObject(body)
                val array = root.optJSONArray("subtitles") ?: return emptyList()
                val results = mutableListOf<SubtitleLink>()
                val seenUrls = mutableSetOf<String>()
                val langCounts = mutableMapOf<String, Int>()

                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val subUrl = obj.optString("url").takeIf { it.startsWith("http") } ?: continue
                    if (!seenUrls.add(subUrl)) continue

                    val rawLang = obj.optString("lang").ifBlank { "eng" }.lowercase()
                    val normLang = normalizeLangCode(rawLang)
                    val baseName = LANGUAGE_NAMES[normLang] ?: LANGUAGE_NAMES[rawLang] ?: rawLang.uppercase()
                    val count = (langCounts[normLang] ?: 0) + 1
                    langCounts[normLang] = count
                    val suffix = if (count > 1) " #$count" else ""
                    val releaseHint = obj.optString("releaseFormat").takeIf { it.isNotBlank() }
                        ?.let { " • $it" }.orEmpty()
                    val isVtt = subUrl.contains(".vtt", ignoreCase = true)

                    results.add(
                        SubtitleLink(
                            lang = normLang,
                            label = "$baseName$suffix$releaseHint",
                            url = subUrl,
                            format = if (isVtt) "VTT" else "SRT"
                        )
                    )
                }

                val sorted = results.sortedWith(
                    compareByDescending<SubtitleLink> { it.lang == "en" }
                        .thenBy { it.lang }
                )
                val english = sorted.filter { it.lang == "en" }.take(8)
                val others = sorted.filter { it.lang != "en" }.take(16)
                english + others
            }
        } catch (e: Exception) {
            AppLogger.w("SUBTITLES", "OpenSubtitles v3 fetch error: ${e.message}")
            emptyList()
        }
    }

    private fun fetchFromOpenSubtitlesRest(
        imdbId: String,
        isTv: Boolean,
        season: Int,
        episode: Int
    ): List<SubtitleLink> {
        val numericId = imdbId.removePrefix("tt")
        if (numericId.isBlank()) return emptyList()

        val url = if (isTv) {
            "https://rest.opensubtitles.org/search/episode-$episode/imdbid-$numericId/season-$season/sublanguageid-eng"
        } else {
            "https://rest.opensubtitles.org/search/imdbid-$numericId/sublanguageid-eng"
        }

        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", OPENSUB_UA)
                .header("Accept", "application/json")
                .build()

            http().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w("SUBTITLES", "OpenSubtitles REST HTTP ${resp.code} for $imdbId")
                    return emptyList()
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("[")) return emptyList()

                val array = JSONArray(body)
                val results = mutableListOf<SubtitleLink>()
                val seenUrls = mutableSetOf<String>()

                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val rawUrl = obj.optString("SubDownloadLink").ifBlank {
                        obj.optString("UTF8")
                    }.takeIf { it.startsWith("http") } ?: continue
                    if (!seenUrls.add(rawUrl)) continue

                    val rawLang = obj.optString("ISO639").ifBlank { "en" }.lowercase()
                    val langName = obj.optString("LanguageName").ifBlank { "English" }
                    val index = results.size + 1
                    val suffix = if (index > 1) " #$index" else ""

                    results.add(
                        SubtitleLink(
                            lang = normalizeLangCode(rawLang),
                            label = "$langName$suffix",
                            url = rawUrl,
                            format = "SRT"
                        )
                    )
                    if (results.size >= 8) break
                }
                results
            }
        } catch (e: Exception) {
            AppLogger.w("SUBTITLES", "OpenSubtitles REST fetch error: ${e.message}")
            emptyList()
        }
    }

    private fun normalizeLangCode(code: String): String = when (code.lowercase()) {
        "eng", "en", "en-us", "en-gb" -> "en"
        "spa", "es" -> "es"
        "fra", "fre", "fr" -> "fr"
        "deu", "ger", "de" -> "de"
        "ita", "it" -> "it"
        "por", "pt" -> "pt"
        "pob" -> "pob"
        "ara", "ar" -> "ar"
        "amh", "am" -> "am"
        "hin", "hi" -> "hi"
        "rus", "ru" -> "ru"
        "jpn", "ja" -> "ja"
        "kor", "ko" -> "ko"
        "zho", "chi", "zh" -> "zh"
        "nld", "dut", "nl" -> "nl"
        "tur", "tr" -> "tr"
        "pol", "pl" -> "pl"
        "swe", "sv" -> "sv"
        "ind", "id" -> "id"
        else -> code.lowercase()
    }

    suspend fun downloadSubtitleText(
        url: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext null
        textCache[url]?.let { return@withContext it }
        try {
            val lowerUrl = url.lowercase()
            val isOpenSubtitlesHost = lowerUrl.contains("opensubtitles") || lowerUrl.contains("strem.io")
            val ua = when {
                lowerUrl.contains("opensubtitles.org") -> OPENSUB_UA
                else -> extraHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                    ?: USER_AGENT
            }
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Accept", "*/*")

            // Pass embed Referer/Origin for sniffed sidecar tracks (avoids CDN 403s),
            // while keeping OpenSubtitles requests free of unrelated embed headers.
            if (!isOpenSubtitlesHost && extraHeaders.isNotEmpty()) {
                extraHeaders.forEach { (k, v) ->
                    if ((k.equals("Referer", ignoreCase = true) || k.equals("Origin", ignoreCase = true)) && v.isNotBlank()) {
                        reqBuilder.header(k, v)
                    }
                }
            }

            http().newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w("SUBTITLES", "Subtitle download HTTP ${resp.code} for $url")
                    return@withContext null
                }
                val bytes = resp.body?.bytes() ?: return@withContext null
                if (bytes.isEmpty()) return@withContext null

                val isGzip = bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
                val textBytes = if (isGzip) {
                    GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
                } else {
                    bytes
                }
                val decoded = decodeSmartCharset(textBytes).removePrefix("\uFEFF")
                val trimmed = decoded.trimStart()
                // Never cache HTML/JSON error pages as valid subtitle text
                if (trimmed.isEmpty() ||
                    trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
                    trimmed.startsWith("<html", ignoreCase = true) ||
                    trimmed.startsWith("{\"error", ignoreCase = true)
                ) {
                    AppLogger.w("SUBTITLES", "Rejected non-subtitle response body for $url")
                    return@withContext null
                }
                if (textCache.size > 16) textCache.clear()
                textCache[url] = decoded
                decoded
            }
        } catch (e: Exception) {
            AppLogger.w("SUBTITLES", "Failed to download subtitle file: ${e.message}")
            null
        }
    }

    private fun decodeSmartCharset(bytes: ByteArray): String {
        // Respect UTF-16 BOMs if present
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, Charsets.UTF_16BE)
            }
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        // If replacement chars appear heavily, fall back to Windows-1252 (fixes garbled legacy SRTs)
        val replacementCount = utf8.count { it == '\uFFFD' }
        return if (replacementCount > 2) {
            runCatching { String(bytes, Charset.forName("windows-1252")) }.getOrDefault(utf8)
        } else {
            utf8
        }
    }
}
