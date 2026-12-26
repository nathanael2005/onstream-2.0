package com.nate.core.data.player

import com.nate.core.domain.model.SourceTier
import com.nate.core.domain.model.StreamLink
import com.nate.core.domain.model.StreamRequest
import com.nate.core.domain.model.StreamSourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Legal, zero-ad, direct-MP4 public-domain feature film resolver backed by archive.org.
 * Implements the unified [StreamSourceProvider] contract alongside Stremio/Debrid/Self-Hosted sources.
 */
class InternetArchiveProvider(
    baseClient: OkHttpClient
) : StreamSourceProvider {

    override val id: String = "internet_archive"
    override val displayName: String = "Archive.org (Public Domain)"
    override val tier: SourceTier = SourceTier.DIRECT_API
    override val isEnabledByDefault: Boolean = true

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    override fun supports(mediaType: String, hasImdbId: Boolean): Boolean {
        return !mediaType.contains("tv", ignoreCase = true)
    }

    override suspend fun resolve(request: StreamRequest): List<StreamLink> = withContext(Dispatchers.IO) {
        if (request.title.isBlank()) return@withContext emptyList()
        runCatching {
            val cleanTitle = request.title.replace("\"", "").trim()
            val yearClause = request.releaseYear.take(4).takeIf { it.length == 4 }?.let { " AND year:$it" }.orEmpty()
            val query = URLEncoder.encode(
                "collection:feature_films AND title:\"$cleanTitle\"$yearClause",
                "UTF-8"
            )
            val searchUrl = "https://archive.org/advancedsearch.php?q=$query&fl[]=identifier&fl[]=title&rows=3&page=1&output=json"
            val searchReq = Request.Builder().url(searchUrl).build()
            val identifier = client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string().orEmpty()
                val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs")
                    ?: return@withContext emptyList()
                if (docs.length() == 0) return@withContext emptyList()
                docs.optJSONObject(0)?.optString("identifier")?.takeIf { it.isNotBlank() }
            } ?: return@withContext emptyList()

            val metaUrl = "https://archive.org/metadata/$identifier"
            val metaReq = Request.Builder().url(metaUrl).build()
            client.newCall(metaReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val files = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files")
                    ?: return@withContext emptyList()
                val bestFile = (0 until files.length())
                    .mapNotNull { files.optJSONObject(it) }
                    .filter { f ->
                        val name = f.optString("name")
                        val fmt = f.optString("format")
                        name.endsWith(".mp4", ignoreCase = true) &&
                            (fmt.equals("MPEG4", ignoreCase = true) || fmt.equals("h.264", ignoreCase = true))
                    }
                    .maxByOrNull { it.optInt("height", 0) }
                    ?: return@withContext emptyList()

                val filename = bestFile.optString("name")
                val mp4Url = "https://archive.org/download/$identifier/$filename"
                listOf(
                    StreamLink(
                        serverId = id,
                        serverName = displayName,
                        url = mp4Url,
                        format = "MP4"
                    )
                )
            }
        }.getOrDefault(emptyList())
    }
}
