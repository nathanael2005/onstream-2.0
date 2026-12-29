package com.nate.tv.updater

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.nate.core.common.AppLogger
import com.nate.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String
)

object AppUpdater {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/nathanael2005/onstream-2.0/releases/latest"

    @Volatile
    private var sharedClient: OkHttpClient? = null

    fun attachSharedClient(baseClient: OkHttpClient) {
        sharedClient = baseClient.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .build()
    }

    private val fallbackClient: OkHttpClient by lazy {
        val bootstrap = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).build()
        val dohDns = try {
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
        val hybridDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val resolved = try {
                    Dns.SYSTEM.lookup(hostname)
                } catch (_: Exception) {
                    dohDns?.lookup(hostname) ?: emptyList()
                }.ifEmpty {
                    dohDns?.lookup(hostname) ?: emptyList()
                }
                // Prefer IPv4 first to avoid Android TV IPv6 stall/timeout
                val ipv4 = resolved.filterIsInstance<Inet4Address>()
                return ipv4.ifEmpty { resolved }
            }
        }
        OkHttpClient.Builder()
            .dns(hybridDns)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(5, 2, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .build()
    }

    private val client: OkHttpClient
        get() = sharedClient ?: fallbackClient

    suspend fun checkForUpdate(
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NatiTV-Updater/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w("UPDATER", "Update check HTTP ${resp.code}")
                    return@withContext null
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("{")) return@withContext null

                val json = JSONObject(body)
                val tagName = json.optString("tag_name").ifBlank { "1.0.0" }
                val releaseBody = json.optString("body").orEmpty()

                // Prefer explicit <!-- versionCode:X --> marker; otherwise compare semantic versions
                val markerCode = Regex("""versionCode\s*:\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(releaseBody)
                    ?.groupValues?.getOrNull(1)
                    ?.toIntOrNull()
                val remoteVersionName = tagName.removePrefix("v").trim()
                val isNewer = if (markerCode != null) {
                    markerCode > currentVersionCode
                } else {
                    compareSemVer(remoteVersionName, currentVersionName) > 0
                }
                if (!isNewer) {
                    return@withContext null
                }
                val remoteCode = markerCode ?: parseVersionCodeFromTag(tagName)

                val assets = json.optJSONArray("assets") ?: return@withContext null
                var apkUrl = ""
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    val dlUrl = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && dlUrl.startsWith("http")) {
                        apkUrl = dlUrl
                        break
                    }
                }
                if (apkUrl.isBlank()) return@withContext null

                val cleanNotes = releaseBody
                    .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
                    .trim()
                    .ifBlank { "Performance improvements, bug fixes, and UI enhancements." }

                AppUpdateInfo(
                    versionCode = remoteCode,
                    versionName = tagName.removePrefix("v"),
                    apkUrl = apkUrl,
                    changelog = cleanNotes
                )
            }
        } catch (e: Exception) {
            AppLogger.w("UPDATER", "Update check skipped: ${e.message}")
            null
        }
    }

    internal fun compareSemVer(a: String, b: String): Int {
        val pa = Regex("""\d+""").findAll(a).mapNotNull { it.value.toIntOrNull() }.toList()
        val pb = Regex("""\d+""").findAll(b).mapNotNull { it.value.toIntOrNull() }.toList()
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseVersionCodeFromTag(tag: String): Int {
        // Supports v2, v1.2.0 -> 10200, etc.
        val nums = Regex("""\d+""").findAll(tag).mapNotNull { it.value.toIntOrNull() }.toList()
        return when (nums.size) {
            1 -> nums[0]
            2 -> nums[0] * 100 + nums[1]
            3 -> nums[0] * 10000 + nums[1] * 100 + nums[2]
            else -> 0
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, "natitv-update.apk")
            if (outFile.exists()) outFile.delete()

            val req = Request.Builder()
                .url(apkUrl)
                .header("User-Agent", "NatiTV-Updater/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Empty body"))
                val total = body.contentLength()
                var downloaded = 0L

                body.byteStream().use { input ->
                    java.io.BufferedOutputStream(FileOutputStream(outFile), 256 * 1024).use { output ->
                        val buf = ByteArray(256 * 1024)
                        var lastPct = -1
                        var lastEmitTime = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                val frac = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                val pct = (frac * 100).toInt()
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (pct != lastPct && (pct == 100 || now - lastEmitTime >= 250L)) {
                                    lastPct = pct
                                    lastEmitTime = now
                                    withContext(Dispatchers.Main) {
                                        onProgress(frac)
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(installIntent)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            AppLogger.e("UPDATER", "Failed to download/install update", e)
            Result.failure(e)
        }
    }
}
