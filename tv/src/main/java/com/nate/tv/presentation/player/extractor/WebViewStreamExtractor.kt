package com.nate.tv.presentation.player.extractor

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nate.core.common.AppLogger
import com.nate.core.data.player.ProviderHealthTracker
import com.nate.core.data.player.StreamCache
import com.nate.core.domain.model.StreamLink
import com.nate.core.domain.model.SubtitleLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Production-Hardened Headless Background Multi-Server Stream & Subtitle Interceptor.
 *
 * Runs invisibly on applicationContext in the background, executes client-side JavaScript,
 * blocks ad/popunder/telemetry scripts, bypasses anti-devtools traps, automatically upgrades
 * VidSrc /plp/ JPEG-wrapped streams to clean /pli/ raw MPEG-TS playlists, and intercepts
 * HLS (.m3u8 / /pli/ / /plp/), DASH (.mpd), MP4 streams and sidecar (.vtt / .srt) subtitles.
 */
class WebViewStreamExtractor(
    private val context: Context,
    private val onWebViewCreated: ((WebView?) -> Unit)? = null,
    private val onStreamExtracted: (StreamLink) -> Unit,
    private val onAllExtractionsFailed: () -> Unit,
    private val onStatusUpdate: (serverName: String, progressText: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private val isExtracted = AtomicBoolean(false)
    private val isAdvancing = AtomicBoolean(false)
    private val extractionGeneration = AtomicInteger(0)
    private var currentAttemptIndex = 0
    private var currentCandidateStartMs = 0L
    private var pageProgressSeen = false
    private var embedSources: List<EmbedCandidate> = emptyList()
    private val attemptedServerIds = Collections.synchronizedSet(mutableSetOf<String>())
    private var timeoutRunnable: Runnable? = null
    private var deadCheckRunnable: Runnable? = null
    private var nativeTapRunnable: Runnable? = null
    private var ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var previewThumbnailsUrl: String? = null

    private val interceptedSubtitles = Collections.synchronizedList(mutableListOf<SubtitleLink>())
    private val interceptedSubtitleUrls = Collections.synchronizedSet(mutableSetOf<String>())
    private val attemptedCandidateUrls = Collections.synchronizedSet(mutableSetOf<String>())

    companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        private const val DEAD_PAGE_TIMEOUT_MS = 4_500L
        private const val CANDIDATE_TIMEOUT_MS = 9_000L

        @Volatile
        private var sharedBaseClient: OkHttpClient? = null

        fun attachSharedClient(client: OkHttpClient) {
            sharedBaseClient = client.newBuilder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2500, TimeUnit.MILLISECONDS)
                .build()
        }

        private val VIDSRC_PL_REGEX =
            Regex("/pl[aip]?/[A-Za-z0-9_-]{30,180}(?:/[0-9a-f]{32})?(?:[/?#]|$)", RegexOption.IGNORE_CASE)

        @SuppressLint("StaticFieldLeak")
        private var sharedWebView: WebView? = null
        @Volatile
        private var activeOwner: WebViewStreamExtractor? = null

        fun buildCandidates(
            tmdbId: String,
            mediaType: String,
            season: Int?,
            episode: Int?
        ): List<EmbedCandidate> {
            val s = season ?: 1
            val ep = episode ?: 1
            val isTv = mediaType.equals("tv", ignoreCase = true) ||
                mediaType.contains("tv", ignoreCase = true) ||
                mediaType.contains("show", ignoreCase = true) ||
                season != null

            return listOf(
                EmbedCandidate(
                    serverId = "vidsrc_to",
                    serverName = "🎬 VidSrc Cinema",
                    embedUrl = if (isTv) "https://vidsrc.to/embed/tv/$tmdbId/$s/$ep" else "https://vidsrc.to/embed/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "vidlink_pro",
                    serverName = "⚡ VidLink 1080p",
                    embedUrl = if (isTv) "https://vidlink.pro/tv/$tmdbId/$s/$ep" else "https://vidlink.pro/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "vsembed_ru",
                    serverName = "🎬 VsEmbed Mirror",
                    embedUrl = if (isTv) "https://vsembed.ru/embed/tv/$tmdbId/$s-$ep" else "https://vsembed.ru/embed/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "vidfast_vc",
                    serverName = "⚡ VidFast HD",
                    embedUrl = if (isTv) "https://vidfast.vc/tv/$tmdbId/$s/$ep" else "https://vidfast.vc/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "2embed_cc",
                    serverName = "📺 2Embed HD",
                    embedUrl = if (isTv) "https://www.2embed.cc/embedtv/$tmdbId&s=$s&e=$ep" else "https://www.2embed.cc/embed/$tmdbId",
                    wrapInIframe = true
                ),
                EmbedCandidate(
                    serverId = "vidnest_fun",
                    serverName = "💎 VidNest",
                    embedUrl = if (isTv) "https://vidnest.fun/tv/$tmdbId/$s/$ep" else "https://vidnest.fun/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "111movies_com",
                    serverName = "🎞️ 111Movies",
                    embedUrl = if (isTv) "https://111movies.com/tv/$tmdbId/$s/$ep" else "https://111movies.com/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "videasy_net",
                    serverName = "🍿 Videasy",
                    embedUrl = if (isTv) "https://player.videasy.net/tv/$tmdbId/$s/$ep" else "https://player.videasy.net/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "cinesrc_st",
                    serverName = "🎥 CineSrc",
                    embedUrl = if (isTv) "https://cinesrc.st/embed/tv/$tmdbId?s=$s&e=$ep" else "https://cinesrc.st/embed/movie/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "cinemaos_tech",
                    serverName = "💎 CinemaOS",
                    embedUrl = if (isTv) "https://cinemaos.tech/player/$tmdbId/$s/$ep" else "https://cinemaos.tech/player/$tmdbId"
                ),
                EmbedCandidate(
                    serverId = "vidsrc_sh",
                    serverName = "🎬 VidSrc Core",
                    embedUrl = if (isTv) "https://vidsrc.sh/embed/tv/$tmdbId/$s-$ep" else "https://vidsrc.sh/embed/movie/$tmdbId"
                )
            )
        }
    }

    data class EmbedCandidate(
        val serverId: String,
        val serverName: String,
        val embedUrl: String,
        val wrapInIframe: Boolean = false
    )

    fun startExtraction(
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
        startIndex: Int = 0
    ) {
        val candidates = buildCandidates(tmdbId, mediaType, season, episode)
        startExtractionWithCandidates(candidates, startIndex)
    }

    fun startExtractionWithCandidates(
        candidates: List<EmbedCandidate>,
        startIndex: Int = 0,
        excludedServerIds: Set<String> = emptySet()
    ) {
        val ordered = if (startIndex == 0) {
            ProviderHealthTracker.rankCandidates(context, candidates) { it.serverId }
        } else {
            candidates
        }
        embedSources = ordered
        isExtracted.set(false)
        isAdvancing.set(false)
        extractionGeneration.incrementAndGet()
        attemptedServerIds.clear()
        attemptedServerIds.addAll(excludedServerIds)
        val requestedIdx = startIndex.coerceIn(0, (ordered.size - 1).coerceAtLeast(0))
        currentAttemptIndex = findNextUntriedIndex(requestedIdx, inclusive = true) ?: requestedIdx
        previewThumbnailsUrl = null
        interceptedSubtitles.clear()
        interceptedSubtitleUrls.clear()
        attemptedCandidateUrls.clear()
        ioScope.cancel()
        ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        mainHandler.post {
            initHeadlessWebView()
            tryNextCandidate()
        }
    }

    private fun findNextUntriedIndex(startIdx: Int, inclusive: Boolean): Int? {
        if (embedSources.isEmpty()) return null
        val size = embedSources.size
        val offsetStart = if (inclusive) 0 else 1
        for (offset in offsetStart until size) {
            val idx = (startIdx + offset) % size
            if (!attemptedServerIds.contains(embedSources[idx].serverId)) {
                return idx
            }
        }
        return null
    }

    fun startCandidateByServerId(serverId: String) {
        val idx = embedSources.indexOfFirst { it.serverId == serverId }
        if (idx == -1) return
        mainHandler.post {
            stopPeriodicNativeTaps()
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
            isExtracted.set(false)
            isAdvancing.set(false)
            extractionGeneration.incrementAndGet()
            interceptedSubtitles.clear()
            interceptedSubtitleUrls.clear()
            attemptedCandidateUrls.clear()
            attemptedServerIds.remove(serverId)
            currentAttemptIndex = idx
            initHeadlessWebView()
            tryNextCandidate()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initHeadlessWebView() {
        try {
            var wv = sharedWebView
            if (wv == null) {
                val targetContext = try {
                    context.applicationContext
                } catch (_: Exception) {
                    context
                }
                wv = try {
                    WebView(targetContext)
                } catch (_: Exception) {
                    WebView(context)
                }

                wv!!.apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(1280, 720)
                    layout(0, 0, 1280, 720)
                    setLayerType(android.view.View.LAYER_TYPE_NONE, null)

                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                    }

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = false
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        userAgentString = DESKTOP_USER_AGENT
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                }
                sharedWebView = wv
            } else {
                wv.stopLoading()
                (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                wv.clearHistory()
                wv.onResume()
                wv.resumeTimers()
            }

            val nonNullWv: WebView = wv!!

            nonNullWv.addJavascriptInterface(
                JsBridge(
                    onMediaDetected = { detectedUrl ->
                        handlePotentialStream(detectedUrl, emptyMap())
                    },
                    onSubtitleDetected = { subUrl, lang, label ->
                        captureSubtitle(subUrl, lang, label)
                    }
                ),
                "AndroidSniffer"
            )

            nonNullWv.webViewClient = createWebViewClient()

            nonNullWv.webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    AppLogger.stream("🛡️ Blocked popup window creation")
                    return false
                }

                override fun onCloseWindow(window: WebView?) {
                    AppLogger.stream("🛡️ Blocked window.close()")
                }

                override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                    consoleMessage?.let {
                        val msg = it.message()
                        val level = it.messageLevel()
                        val src = it.sourceId()?.substringAfterLast('/') ?: "js"
                        val line = it.lineNumber()
                        if (level == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                            AppLogger.web("🚨 JS Error: $msg ($src:$line)")
                        } else if (level == android.webkit.ConsoleMessage.MessageLevel.WARNING) {
                            AppLogger.web("⚠️ JS Warn: $msg ($src:$line)")
                        } else if (msg.contains("player", true) || msg.contains("stream", true) ||
                            msg.contains("m3u8", true) || msg.contains("source", true) ||
                            msg.contains("plp", true) || msg.contains("token", true)
                        ) {
                            AppLogger.web("💬 JS: $msg ($src:$line)")
                        }
                    }
                    return true
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (newProgress >= 35) {
                        pageProgressSeen = true
                    }
                    if (newProgress == 100) {
                        AppLogger.web("📄 Page DOM 100% loaded")
                    }
                }
            }

            activeOwner = this
            this.webView = nonNullWv
            onWebViewCreated?.invoke(nonNullWv)

            try {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(nonNullWv, true)
                }
            } catch (e: Exception) {
                AppLogger.error("Failed to enable third-party cookies on WebView", e)
            }
        } catch (e: Exception) {
            AppLogger.error("Failed to initialize headless WebView", e)
        }
    }

    private fun createWebViewClient(): WebViewClient {
        return object : WebViewClient() {
            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                // Enforce strict TLS: cancel expired/invalid SSL cert loads and quarantine provider
                handler?.cancel()
                val failedCandidate = embedSources.getOrNull(currentAttemptIndex)
                if (error?.url != null && failedCandidate != null && !isExtracted.get()) {
                    val host = runCatching { android.net.Uri.parse(error.url).host.orEmpty() }.getOrDefault("")
                    val expectedHost = runCatching { android.net.Uri.parse(failedCandidate.embedUrl).host.orEmpty() }.getOrDefault("")
                    if (host.isNotBlank() && (host.equals(expectedHost, true) || expectedHost.contains(host, true))) {
                        AppLogger.stream("🚫 SSL error on ${failedCandidate.serverName} ($host). Quarantining & advancing...")
                        ProviderHealthTracker.recordFailure(context, failedCandidate.serverId, "SSL")
                        val gen = extractionGeneration.get()
                        mainHandler.post {
                            if (gen == extractionGeneration.get() && !isExtracted.get()) {
                                advanceToNextCandidate()
                            }
                        }
                    }
                }
            }

            private fun handleUrlOverride(reqUrl: android.net.Uri?, isForMainFrame: Boolean): Boolean {
                if (reqUrl == null) return false
                val urlStr = reqUrl.toString()
                val scheme = reqUrl.scheme?.lowercase() ?: ""

                if (scheme == "data") {
                    try {
                        if (urlStr.contains("video/mp4", ignoreCase = true) ||
                            urlStr.contains(".m3u8", ignoreCase = true) ||
                            urlStr.contains(".mp4", ignoreCase = true)
                        ) {
                            if (urlStr.contains("base64,")) {
                                val b64 = urlStr.substringAfter("base64,").substringBefore("\"").substringBefore("'")
                                val decoded = String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                                val matcher = java.util.regex.Pattern
                                    .compile("https?://[^\"'\\s]+\\.(?:mp4|m3u8|mpd)[^\"'\\s]*")
                                    .matcher(decoded)
                                if (matcher.find()) {
                                    handlePotentialStream(matcher.group(), emptyMap())
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    return false
                }

                if (scheme == "about" || scheme == "blob" || scheme == "javascript") {
                    return false
                }

                if (scheme != "http" && scheme != "https") {
                    AppLogger.stream("🛡️ Blocked external intent/app launch ($scheme): $reqUrl")
                    return true
                }

                if (isAdOrMiner(urlStr)) {
                    AppLogger.stream("🛡️ Blocked ad navigation redirect: $reqUrl")
                    return true
                }

                val host = reqUrl.host?.lowercase() ?: ""
                if (host.contains("play.google.com") || host.contains("market.") ||
                    host.contains("t.me") || host.contains("telegram.") || urlStr.endsWith(".apk")
                ) {
                    AppLogger.stream("🛡️ Blocked external store/app hijack: $reqUrl")
                    return true
                }

                // Only guard top-level frame navigations against ad hijacks; allow rotating child iframe player hosts
                if (isForMainFrame && !isAllowedStreamingDomain(host) && !isMediaStream(urlStr) && !isSubtitleTrack(urlStr)) {
                    AppLogger.stream("🛡️ Blocked top-frame hijack redirect ($host): $reqUrl")
                    return true
                }

                return false
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                return handleUrlOverride(request?.url, request?.isForMainFrame ?: false)
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                url: String?
            ): Boolean {
                return handleUrlOverride(url?.let { android.net.Uri.parse(it) }, isForMainFrame = true)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                val lower = url.lowercase()

                if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                    return super.shouldInterceptRequest(view, request)
                }

                if (lower.contains("disable-devtool") || lower.contains("devtools-detector")) {
                    return jsStubResponse(
                        "window.DisableDevtool=function(){return {isDevTool:false}};window.disableDevtool=window.DisableDevtool;"
                    )
                }

                if (lower.contains("wvdetect.js") || lower.contains("adcheck.js")) {
                    return jsStubResponse("/* ok */")
                }

                if (isAdOrMiner(url)) {
                    return emptyResponse()
                }

                if (isSubtitleTrack(lower)) {
                    captureSubtitle(url)
                    return super.shouldInterceptRequest(view, request)
                }

                if (isMediaStream(url)) {
                    val requestHeaders = request.requestHeaders ?: emptyMap()
                    handlePotentialStream(url, requestHeaders)
                }

                // Only rewrite VidSrc landing iframe HTML (/embed/movie/ or /embed/tv/, never /embed/player/ or .php/.js)
                // so autoStart is forced on without duplicating top-level or API requests.
                val isEmbedLanding = (lower.contains("/embed/movie/") || lower.contains("/embed/tv/")) &&
                    !lower.contains("/embed/player/") &&
                    !lower.contains(".php") &&
                    !lower.contains(".js") &&
                    !lower.contains("vidsrc.sh") &&
                    !lower.contains("vidsrc.to") &&
                    !lower.contains("vsembed.ru") &&
                    !lower.contains("2embed.")

                if (isEmbedLanding) {
                    val accept = request.requestHeaders?.get("Accept")?.lowercase() ?: ""
                    if (!request.isForMainFrame && (accept.contains("text/html") || accept.isEmpty() || accept.contains("*/*"))) {
                        try {
                            val reqBuilder = Request.Builder().url(url)
                            request.requestHeaders?.forEach { (k, v) ->
                                if (!k.equals("Accept-Encoding", ignoreCase = true)) {
                                    reqBuilder.addHeader(k, v)
                                }
                            }
                            if (!reqBuilder.build().headers.names().any { it.equals("User-Agent", ignoreCase = true) }) {
                                reqBuilder.addHeader("User-Agent", DESKTOP_USER_AGENT)
                            }
                            try {
                                val cookies = CookieManager.getInstance().getCookie(url)
                                if (!cookies.isNullOrBlank()) {
                                    reqBuilder.header("Cookie", cookies)
                                }
                            } catch (_: Exception) {}

                            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                // Forward any Set-Cookie headers back into WebView's CookieManager
                                try {
                                    val cm = CookieManager.getInstance()
                                    resp.headers("Set-Cookie").forEach { cookie ->
                                        cm.setCookie(url, cookie)
                                    }
                                } catch (_: Exception) {}

                                val contentType = resp.header("Content-Type") ?: "text/html"
                                if (resp.isSuccessful && contentType.contains("text/html", ignoreCase = true)) {
                                    val rawHtml = resp.body?.string() ?: ""
                                    if (rawHtml.contains("autoStart") || rawHtml.contains("bigPlay")) {
                                        val modifiedHtml = rawHtml
                                            .replace("\"autoStart\":false", "\"autoStart\":true")
                                            .replace("\"autoStart\": false", "\"autoStart\": true")
                                            .replace("autoStart:false", "autoStart:true")
                                            .replace("autoStart: false", "autoStart: true")
                                            .replace("\"autoNext\":false", "\"autoNext\":true")
                                            .replace("\"landing\":true", "\"landing\":false")
                                            .replace("\"landing\": true", "\"landing\": false")
                                        AppLogger.stream("🚀 Force-enabled autoStart in embed HTML: $url")
                                        return WebResourceResponse(
                                            "text/html",
                                            "UTF-8",
                                            200,
                                            "OK",
                                            mapOf("Access-Control-Allow-Origin" to "*"),
                                            ByteArrayInputStream(modifiedHtml.toByteArray(Charsets.UTF_8))
                                        )
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            AppLogger.web("AutoStart rewrite fallback for $url: ${e.message}")
                        }
                    }
                }

                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                AppLogger.web("Page started loading: $url")
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                val gen = extractionGeneration.get()
                if (request?.isForMainFrame == true && !isExtracted.get()) {
                    val errDesc = error?.description ?: "Connection failure"
                    val errCode = error?.errorCode ?: 0
                    if (errCode == WebViewClient.ERROR_FAILED_SSL_HANDSHAKE) {
                        val failedCandidate = embedSources.getOrNull(currentAttemptIndex)
                        if (failedCandidate != null) {
                            ProviderHealthTracker.recordFailure(context, failedCandidate.serverId, "SSL")
                        }
                        AppLogger.stream("🚫 SSL handshake failed for ${request.url}. Quarantining & advancing immediately...")
                        mainHandler.post {
                            if (gen == extractionGeneration.get() && !isExtracted.get()) {
                                advanceToNextCandidate()
                            }
                        }
                        return
                    }
                    AppLogger.stream("⚠️ Main frame failed to load ($errCode: $errDesc) for ${request.url}. Advancing in 600ms...")
                    mainHandler.postDelayed({
                        if (gen == extractionGeneration.get() && !isExtracted.get()) {
                            advanceToNextCandidate()
                        }
                    }, 600)
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                val gen = extractionGeneration.get()
                val code = errorResponse?.statusCode ?: 0
                val reason = errorResponse?.reasonPhrase ?: ""
                if (request?.isForMainFrame == true && !isExtracted.get()) {
                    AppLogger.web("⚠️ HTTP Error $code ($reason) for ${request.url}")
                    if (code in 400..599) {
                        AppLogger.stream("⚠️ Provider rejected main frame with HTTP $code ($reason). Advancing...")
                        mainHandler.postDelayed({
                            if (gen == extractionGeneration.get() && !isExtracted.get()) {
                                advanceToNextCandidate()
                            }
                        }, 500)
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                AppLogger.web("Page finished loading: $url")
                if (url != null && !url.startsWith("about:")) {
                    injectSnifferScript(view)
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                val didCrash = detail?.didCrash() == true
                AppLogger.error("🚨 WebView renderer process exited (didCrash=$didCrash). Host app protected.")
                try {
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                } catch (_: Exception) {}
                onWebViewCreated?.invoke(null)
                webView = null
                sharedWebView = null
                val gen = extractionGeneration.get()
                mainHandler.post {
                    try {
                        view?.destroy()
                    } catch (_: Exception) {}
                    if (gen == extractionGeneration.get() && !isExtracted.get()) {
                        advanceToNextCandidate()
                    }
                }
                return true
            }
        }
    }

    private fun startPeriodicNativeTaps() {
        stopPeriodicNativeTaps()
        val gen = extractionGeneration.get()
        val runnable = object : Runnable {
            private var count = 0
            override fun run() {
                if (gen != extractionGeneration.get() || isExtracted.get() || count >= 3) return
                count++
                val wv = webView
                if (wv != null && wv.width > 0 && wv.height > 0) {
                    val cx = wv.width / 2f
                    val cy = wv.height / 2f
                    val now = SystemClock.uptimeMillis()
                    try {
                        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, cx, cy, 0)
                        val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, cx, cy, 0)
                        wv.dispatchTouchEvent(down)
                        wv.dispatchTouchEvent(up)
                        down.recycle()
                        up.recycle()
                    } catch (_: Exception) {}
                }
                mainHandler.postDelayed(this, 3500)
            }
        }
        nativeTapRunnable = runnable
        // Start first gentle center tap at 1.8s so landing-page #bigPlay buttons trigger promptly
        mainHandler.postDelayed(runnable, 1800)
    }

    private fun stopPeriodicNativeTaps() {
        nativeTapRunnable?.let { mainHandler.removeCallbacks(it) }
        nativeTapRunnable = null
    }

    private fun tryNextCandidate() {
        if (isExtracted.get()) return
        val gen = extractionGeneration.get()

        if (embedSources.isEmpty() || attemptedServerIds.size >= embedSources.size) {
            AppLogger.stream("All stream extraction candidates exhausted.")
            stopPeriodicNativeTaps()
            deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            resetWebViewToIdle()
            onAllExtractionsFailed()
            return
        }

        val currentCandidate = embedSources.getOrNull(currentAttemptIndex)
        if (currentCandidate == null || attemptedServerIds.contains(currentCandidate.serverId)) {
            val nextIdx = findNextUntriedIndex(currentAttemptIndex, inclusive = false)
            if (nextIdx == null) {
                AppLogger.stream("All stream extraction candidates exhausted.")
                stopPeriodicNativeTaps()
                resetWebViewToIdle()
                onAllExtractionsFailed()
                return
            }
            currentAttemptIndex = nextIdx
        }

        if (webView == null) {
            initHeadlessWebView()
        }

        val candidate = embedSources[currentAttemptIndex]
        attemptedServerIds.add(candidate.serverId)
        currentCandidateStartMs = SystemClock.elapsedRealtime()
        pageProgressSeen = false
        previewThumbnailsUrl = null
        onStatusUpdate(
            candidate.serverName,
            "Trying ${candidate.serverName} (${attemptedServerIds.size}/${embedSources.size})..."
        )
        AppLogger.stream("Sniffing provider [${attemptedServerIds.size}/${embedSources.size}]: ${candidate.serverName} -> ${candidate.embedUrl}")

        try {
            val wv = webView
            if (wv == null) {
                advanceToNextCandidate()
                return
            }
            if (candidate.wrapInIframe) {
                val baseOrigin = android.net.Uri.parse(candidate.embedUrl).let { "${it.scheme}://${it.host}/" }
                val wrapperHtml = """
                    <!DOCTYPE html>
                    <html><body style="margin:0;padding:0;background:#000;overflow:hidden;">
                    <iframe src="${candidate.embedUrl}" allow="autoplay; fullscreen; picture-in-picture; encrypted-media"
                            allowfullscreen style="width:100vw;height:100vh;border:0;display:block;"></iframe>
                    </body></html>
                """.trimIndent()
                wv.loadDataWithBaseURL(baseOrigin, wrapperHtml, "text/html", "UTF-8", null)
            } else {
                wv.loadUrl(candidate.embedUrl)
            }
            startPeriodicNativeTaps()
        } catch (e: Exception) {
            AppLogger.error("Failed to load candidate URL in headless WebView", e)
            advanceToNextCandidate()
            return
        }

        deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        deadCheckRunnable = Runnable {
            if (gen == extractionGeneration.get() && !isExtracted.get() && !pageProgressSeen) {
                AppLogger.stream("Candidate ${candidate.serverName} showed no load progress after ${DEAD_PAGE_TIMEOUT_MS / 1000.0}s. Skipping early...")
                ProviderHealthTracker.recordFailure(context, candidate.serverId, "DEAD_TIMEOUT")
                advanceToNextCandidate()
            }
        }
        mainHandler.postDelayed(deadCheckRunnable!!, DEAD_PAGE_TIMEOUT_MS)

        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = Runnable {
            if (gen == extractionGeneration.get() && !isExtracted.get()) {
                AppLogger.stream("Candidate ${candidate.serverName} timed out after ${CANDIDATE_TIMEOUT_MS / 1000}s. Advancing...")
                ProviderHealthTracker.recordFailure(context, candidate.serverId, "TIMEOUT")
                advanceToNextCandidate()
            }
        }
        mainHandler.postDelayed(timeoutRunnable!!, CANDIDATE_TIMEOUT_MS)
    }

    fun advanceToNextCandidate(forceAfterPlaybackFailure: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { advanceToNextCandidate(forceAfterPlaybackFailure) }
            return
        }
        if (forceAfterPlaybackFailure) {
            val failedCandidate = embedSources.getOrNull(currentAttemptIndex)
            if (failedCandidate != null) {
                ProviderHealthTracker.recordFailure(context, failedCandidate.serverId, "PLAYBACK_ERROR")
            }
            isExtracted.set(false)
            isAdvancing.set(false)
        } else if (isExtracted.get()) {
            return
        }
        if (isAdvancing.getAndSet(true)) {
            AppLogger.stream("⚠️ Already advancing to next candidate, ignoring duplicate trigger")
            return
        }
        stopPeriodicNativeTaps()
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        extractionGeneration.incrementAndGet()
        interceptedSubtitles.clear()
        interceptedSubtitleUrls.clear()
        attemptedCandidateUrls.clear()

        val nextIdx = findNextUntriedIndex(currentAttemptIndex, inclusive = false)
        if (nextIdx == null) {
            AppLogger.stream("All stream extraction candidates exhausted.")
            isAdvancing.set(false)
            resetWebViewToIdle()
            onAllExtractionsFailed()
            return
        }

        currentAttemptIndex = nextIdx
        val candidate = embedSources[currentAttemptIndex]
        AppLogger.player("⏭️ Advancing to untried candidate #${attemptedServerIds.size + 1}/${embedSources.size}: ${candidate.serverName}")

        webView?.stopLoading()
        webView?.loadUrl("about:blank")
        webView?.clearHistory()

        val gen = extractionGeneration.get()
        mainHandler.postDelayed({
            isAdvancing.set(false)
            if (gen == extractionGeneration.get()) {
                tryNextCandidate()
            }
        }, 200)
    }

    fun skipCurrentCandidate() {
        advanceToNextCandidate()
    }

    private fun captureSubtitle(subtitleUrl: String, explicitLang: String? = null, explicitLabel: String? = null) {
        if (subtitleUrl.contains("thumbnails.vtt", ignoreCase = true) ||
            subtitleUrl.contains("storyboard", ignoreCase = true)
        ) {
            if (previewThumbnailsUrl == null && subtitleUrl.startsWith("http")) {
                previewThumbnailsUrl = subtitleUrl
                AppLogger.stream("🖼️ Captured seekbar thumbnail sprite sheet: $subtitleUrl")
            }
            return
        }
        if (interceptedSubtitleUrls.add(subtitleUrl)) {
            val lower = subtitleUrl.lowercase()
            val format = if (lower.contains(".srt")) "SRT" else "VTT"

            val lang = explicitLang ?: when {
                lower.contains("/en") || lower.contains("_en") || lower.contains("eng") -> "en"
                lower.contains("/am") || lower.contains("_am") || lower.contains("amh") -> "am"
                lower.contains("/es") || lower.contains("_es") || lower.contains("spa") -> "es"
                lower.contains("/fr") || lower.contains("_fr") || lower.contains("fra") -> "fr"
                lower.contains("/ar") || lower.contains("_ar") || lower.contains("ara") -> "ar"
                lower.contains("/de") || lower.contains("_de") || lower.contains("ger") -> "de"
                lower.contains("/it") || lower.contains("_it") || lower.contains("ita") -> "it"
                lower.contains("/pt") || lower.contains("_pt") || lower.contains("por") -> "pt"
                lower.contains("/ru") || lower.contains("_ru") || lower.contains("rus") -> "ru"
                else -> "und"
            }
            val label = explicitLabel ?: when (lang) {
                "en" -> "English"
                "am" -> "Amharic"
                "es" -> "Spanish"
                "fr" -> "French"
                "ar" -> "Arabic"
                "de" -> "German"
                "it" -> "Italian"
                "pt" -> "Portuguese"
                "ru" -> "Russian"
                else -> "Subtitle (${interceptedSubtitles.size + 1})"
            }

            val subLink = SubtitleLink(lang = lang, label = label, url = subtitleUrl, format = format)
            interceptedSubtitles.add(subLink)
            AppLogger.stream("📑 Sniffed sidecar subtitle: $label -> $subtitleUrl")
        }
    }

    private val bootstrapClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .build()

    private val dohDns = try {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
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

    // Use system DNS first to match WebView's IP family/CDN POP (critical for IP-bound tokens),
    // falling back to Google DoH only when ISP DNS fails to resolve a host.
    private val hybridDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: Exception) {
                dohDns?.lookup(hostname) ?: throw e
            }
        }
    }

    private val fallbackHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(hybridDns)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private val httpClient: OkHttpClient
        get() = sharedBaseClient ?: fallbackHttpClient

    private fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") ||
            lower.contains("/hls/") ||
            lower.contains("master.m3u8") ||
            lower.contains("index.m3u8") ||
            lower.contains("playlist.m3u8") ||
            lower.contains("chunklist") ||
            VIDSRC_PL_REGEX.containsMatchIn(url)
    }

    /**
     * Validates a candidate media URL and upgrades VidSrc /plp/ JPEG-wrapped playlists
     * to unwrapped /pli/ MPEG-TS playlists when available.
     * Returns the verified (possibly upgraded) stream URL, or null if invalid/pre-roll ad.
     */
    private fun resolveRealStreamUrl(url: String, headers: Map<String, String>): String? {
        if (url.startsWith("blob:", ignoreCase = true)) {
            return url
        }

        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }

        val candidate = embedSources.getOrNull(currentAttemptIndex) ?: embedSources.firstOrNull()
        val refererDefault = candidate?.embedUrl ?: "https://vidsrc.sh/"

        fun buildReq(targetUrl: String, rangeHeader: Boolean): Request {
            val rb = Request.Builder().url(targetUrl)
            headers.forEach { (k, v) ->
                if (!k.equals("Accept-Encoding", ignoreCase = true)) rb.addHeader(k, v)
            }
            if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                rb.addHeader("User-Agent", DESKTOP_USER_AGENT)
            }
            if (!headers.keys.any { it.equals("Referer", ignoreCase = true) }) {
                if (targetUrl.contains("mooncase", ignoreCase = true) || targetUrl.contains("hakuna", ignoreCase = true)) {
                    rb.addHeader("Referer", "https://bcdn.hakunaymatata.com/")
                } else {
                    rb.addHeader("Referer", refererDefault)
                }
            }
            if (rangeHeader) {
                rb.addHeader("Range", "bytes=0-1024")
            }
            return rb.build()
        }

        // If VidSrc emitted /plp/ (JPEG-wrapped segments), try upgrading to /pli/ (clean MPEG-TS segments)
        if (url.contains("/plp/", ignoreCase = false)) {
            val pliUrl = url.replaceFirst("/plp/", "/pli/")
            try {
                httpClient.newCall(buildReq(pliUrl, rangeHeader = false)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val manifest = resp.body?.string() ?: ""
                        if (manifest.contains("#EXTM3U")) {
                            AppLogger.stream("🚀 Upgraded VidSrc /plp/ -> /pli/ clean MPEG-TS playlist!")
                            return pliUrl
                        }
                    }
                }
            } catch (e: Exception) {
                AppLogger.web("/pli/ upgrade check failed, keeping /plp/: ${e.message}")
            }
        }

        return try {
            if (!isHlsUrl(url) && !url.contains(".mpd", ignoreCase = true)) {
                httpClient.newCall(buildReq(url, rangeHeader = true)).execute().use { response ->
                    val code = response.code
                    val ct = response.header("Content-Type")?.lowercase() ?: ""
                    if (ct.contains("text/html") || ct.contains("application/json")) {
                        AppLogger.stream("🚫 Rejected non-video response ($ct) for: $url")
                        return null
                    }
                    if (code in 200..299) {
                        AppLogger.stream("🎯 Direct stream reachable ($code, $ct): $url")
                        return url
                    } else if (code == 403 || code == 404 || code == 410) {
                        AppLogger.stream("⚠️ Direct stream rejected with HTTP $code: $url")
                        return null
                    }
                    return url
                }
            }

            httpClient.newCall(buildReq(url, rangeHeader = false)).execute().use { response ->
                if (!response.isSuccessful) {
                    val code = response.code
                    AppLogger.stream("🚫 Manifest HTTP $code rejected for $url")
                    return if (code in 400..599) null else url
                }

                val manifest = response.body?.string() ?: return null

                if (url.contains(".mpd", ignoreCase = true) || manifest.contains("<MPD")) {
                    AppLogger.stream("🎯 DASH MPD manifest verified: $url")
                    StreamCache.putManifest(url, manifest, "application/dash+xml")
                    return url
                }

                if (!manifest.contains("#EXTM3U")) {
                    AppLogger.stream("🚫 Ignored non-M3U8 payload for: $url")
                    return null
                }

                if (manifest.contains("#EXT-X-STREAM-INF") || manifest.contains("#EXT-X-MEDIA")) {
                    AppLogger.stream("🎯 Master playlist verified & cached: $url")
                    StreamCache.putManifest(url, manifest)
                    return url
                }

                val segmentCount = manifest.split("#EXTINF").size - 1
                AppLogger.stream("📊 Manifest segment count for $url: $segmentCount")
                if (segmentCount >= 12 || segmentCount == 0) {
                    StreamCache.putManifest(url, manifest)
                    url
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            AppLogger.stream("⚠️ Manifest check error ($url): ${e.message}, defaulting to TRUE")
            url
        }
    }

    private fun handlePotentialStream(mediaUrl: String, headers: Map<String, String>) {
        if (isExtracted.get()) return
        val normalizedKey = mediaUrl.substringBefore("?")
        if (!attemptedCandidateUrls.add(normalizedKey)) return
        val gen = extractionGeneration.get()

        mainHandler.post {
            if (gen != extractionGeneration.get() || isExtracted.get()) return@post

            val candidate = embedSources.getOrNull(currentAttemptIndex) ?: embedSources.firstOrNull()
            val currentWebUrl = webView?.url ?: candidate?.embedUrl ?: ""

            val activeCookie = try {
                val cm = CookieManager.getInstance()
                val c1 = cm.getCookie(currentWebUrl)
                val c2 = candidate?.embedUrl?.let { cm.getCookie(it) }
                val c3 = cm.getCookie(mediaUrl)
                listOfNotNull(c1, c2, c3)
                    .flatMap { it.split(";") }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .joinToString("; ")
            } catch (_: Exception) {
                ""
            }

            val updatedHeaders = headers.toMutableMap()
            if (activeCookie.isNotEmpty() && !updatedHeaders.keys.any { it.equals("Cookie", ignoreCase = true) }) {
                updatedHeaders["Cookie"] = activeCookie
                AppLogger.stream("🍪 Attached active WebView session cookie (${activeCookie.length} chars)")
            }

            ioScope.launch {
                try {
                    val resolvedUrl = resolveRealStreamUrl(mediaUrl, updatedHeaders)
                    if (resolvedUrl != null) {
                        if (gen == extractionGeneration.get() && !isExtracted.getAndSet(true)) {
                            withContext(Dispatchers.Main) {
                                finalizeAndExtractStream(resolvedUrl, updatedHeaders)
                            }
                        }
                    } else {
                        AppLogger.stream("🚫 Ignored invalid or short ad stream: $mediaUrl")
                    }
                } catch (e: Exception) {
                    AppLogger.error("OkHttp validation failed for $mediaUrl: ${e.message}")
                }
            }
        }
    }

    private fun finalizeAndExtractStream(mediaUrl: String, headers: Map<String, String>) {
        stopPeriodicNativeTaps()
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }

        val candidate = embedSources.getOrNull(currentAttemptIndex) ?: embedSources.first()
        val format = when {
            mediaUrl.contains(".mpd", ignoreCase = true) || mediaUrl.contains("manifest.mpd", ignoreCase = true) -> "DASH"
            isHlsUrl(mediaUrl) -> "HLS"
            else -> "MP4"
        }

        val requestHeaders = headers.toMutableMap()

        if (!requestHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            requestHeaders["User-Agent"] = DESKTOP_USER_AGENT
        }

        var explicitReferer: String? = null
        var cleanUrl = mediaUrl
        try {
            val uri = android.net.Uri.parse(mediaUrl)
            val hParam = uri.getQueryParameter("headers") ?: uri.getQueryParameter("referer")
            if (hParam != null) {
                cleanUrl = mediaUrl
                    .replace(Regex("[&?]headers=[^&]*"), "")
                    .replace(Regex("[&?]referer=[^&]*"), "")
                    .replace("?&", "?")
                if (cleanUrl.endsWith("?")) {
                    cleanUrl = cleanUrl.substringBeforeLast("?")
                }

                val decodedHParam = try {
                    java.net.URLDecoder.decode(hParam, "UTF-8")
                } catch (_: Exception) {
                    hParam
                }

                if (decodedHParam.trim().startsWith("{")) {
                    try {
                        val json = org.json.JSONObject(decodedHParam)
                        val keys = json.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = json.optString(k)
                            if (v.isNotBlank()) {
                                requestHeaders[k] = v
                                if (k.equals("Referer", ignoreCase = true)) {
                                    explicitReferer = v
                                } else if (k.equals("Origin", ignoreCase = true)) {
                                    requestHeaders["Origin"] = v
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                if (explicitReferer == null) {
                    if (decodedHParam.contains("hakunaymatata.com", ignoreCase = true) ||
                        decodedHParam.contains("hakunamatata.com", ignoreCase = true)
                    ) {
                        explicitReferer = "https://bcdn.hakunaymatata.com/"
                        requestHeaders["Origin"] = "https://bcdn.hakunaymatata.com"
                    } else if (decodedHParam.startsWith("http", ignoreCase = true)) {
                        explicitReferer = decodedHParam
                    } else if (decodedHParam.contains("Referer:", ignoreCase = true)) {
                        explicitReferer = decodedHParam.substringAfter("Referer:").trim()
                    }
                }
            }
        } catch (_: Exception) {}

        if (explicitReferer == null && (cleanUrl.contains("mooncase", ignoreCase = true) || cleanUrl.contains("hakuna", ignoreCase = true))) {
            explicitReferer = "https://bcdn.hakunaymatata.com/"
            requestHeaders["Origin"] = "https://bcdn.hakunaymatata.com"
        }

        val currentWebUrl = webView?.url?.takeIf { it.isNotBlank() && !it.startsWith("data:") && !it.startsWith("about:") }
        val finalReferer = explicitReferer ?: currentWebUrl ?: candidate.embedUrl
        val originHost = android.net.Uri.parse(finalReferer).let { "${it.scheme ?: "https"}://${it.host ?: ""}" }

        if (!requestHeaders.keys.any { it.equals("Referer", ignoreCase = true) }) {
            requestHeaders["Referer"] = finalReferer
        }
        if (!requestHeaders.keys.any { it.equals("Origin", ignoreCase = true) }) {
            requestHeaders["Origin"] = originHost
        }

        val captureGen = extractionGeneration.get()
        if (extractionGeneration.get() != captureGen || activeOwner !== this) {
            AppLogger.stream("⏭️ Ignoring stale extracted stream from superseded extractor")
            return
        }
        val elapsedMs = (SystemClock.elapsedRealtime() - currentCandidateStartMs).coerceAtLeast(1L)
        ProviderHealthTracker.recordSuccess(context, candidate.serverId, elapsedMs)

        // Zero artificial 650ms sleep: hand verified stream to ExoPlayer immediately!
        val streamLink = StreamLink(
            serverId = candidate.serverId,
            serverName = candidate.serverName,
            url = cleanUrl,
            format = format,
            headers = requestHeaders,
            subtitles = ArrayList(interceptedSubtitles),
            previewThumbnailsUrl = previewThumbnailsUrl
        )

        AppLogger.stream("✅ Native Stream Captured ($format in ${elapsedMs}ms): ${streamLink.url} (${streamLink.subtitles.size} sidecar subs, thumbs=${previewThumbnailsUrl != null})")

        resetWebViewToIdle()
        onStreamExtracted(streamLink)
    }

    private fun isMediaStream(url: String): Boolean {
        val lower = url.lowercase()

        if (lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".png") ||
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".svg") ||
            lower.endsWith(".ico") || lower.endsWith(".woff") || lower.endsWith(".woff2") ||
            lower.endsWith(".ttf") || lower.endsWith(".wasm") ||
            lower.endsWith(".vtt") || lower.endsWith(".srt") ||
            lower.contains("/staticp/") || lower.contains("/content/") ||
            lower.contains("/thumbnails.")
        ) {
            return false
        }

        if (isAdOrMiner(url)) {
            return false
        }

        return lower.contains(".m3u8") ||
            lower.contains(".mpd") ||
            lower.contains(".mp4") ||
            lower.contains("/hls/") ||
            lower.contains("master.m3u8") ||
            lower.contains("index.m3u8") ||
            lower.contains("playlist.m3u8") ||
            lower.contains("manifest.mpd") ||
            lower.contains("chunklist") ||
            lower.contains("tracks-v") ||
            VIDSRC_PL_REGEX.containsMatchIn(url)
    }

    private fun isSubtitleTrack(lower: String): Boolean {
        return lower.endsWith(".vtt") || lower.endsWith(".srt") ||
            lower.contains("thumbnails.vtt") ||
            lower.contains("/subtitles/") || lower.contains("/captions/") ||
            (lower.contains("sub") && (lower.endsWith(".vtt") || lower.endsWith(".srt")))
    }

    private fun isAllowedStreamingDomain(host: String): Boolean {
        val lower = host.lowercase()
        return lower.contains("vidsrc") || lower.contains("vsembed") ||
            lower.contains("vidprime") || lower.contains("vidlink") ||
            lower.contains("vidfast") || lower.contains("2embed") ||
            lower.contains("2vcdn") || lower.contains("vidcore") ||
            lower.contains("vidnest") || lower.contains("cinemaos") ||
            lower.contains("viduki") || lower.contains("videasy") ||
            lower.contains("111movies") || lower.contains("cinesrc") ||
            lower.contains("multiembed") || lower.contains("streamingnow") ||
            lower.contains("autoembed") || lower.contains("orchestranova") ||
            lower.contains("bunnycdn") || lower.contains("cloudfront") ||
            lower.contains("fastly") || lower.contains("akamai") ||
            lower.contains("cloudflare")
    }

    private fun isAdOrMiner(url: String): Boolean {
        val uri = try { android.net.Uri.parse(url) } catch (_: Exception) { null }
        val host = uri?.host?.lowercase() ?: ""
        val path = uri?.path?.lowercase() ?: url.lowercase()

        val adDomains = listOf(
            "doubleclick.net", "googleads", "googlesyndication.com", "googletagservices.com",
            "adservice.google.com", "popads.net", "popcash.net", "adsterra.com", "exoclick.com",
            "adcash.com", "acscdn.com", "propellerads.com", "onclickads.net", "monetag.com",
            "hilltopads.com", "richpush.co", "a-ads.com", "coinhive.com", "crypto-loot.com",
            "innovid.com", "spotxchange.com", "springserve.com", "freewheel.tv", "aniview.com",
            "outbrain.com", "taboola.com", "mgid.com", "revcontent.com", "adnxs.com",
            "rubiconproject.com", "pubmatic.com", "openx.net", "criteo.com", "bidswitch.net",
            "casalemedia.com", "histats.com", "statcounter.com", "hotjar.com", "crazyegg.com",
            "clarity.ms", "google-analytics.com", "googletagmanager.com", "segment.io",
            "mixpanel.com", "whos.amung.us", "tagivi.com", "mc.yandex.ru", "yandex.",
            "cloudflareinsights.com", "iungv.com", "llvpn.com", "adplox.com", "espclnk.com",
            "bet365.com", "1xbet.com", "melbet.com", "mostbet.com", "parimatch.com", "betway.com",
            "trafficjunky.com", "juicyads.com", "trafficfactory.biz", "adbuffs.com",
            "explorads.com", "pushhub.net", "adspredictiv.com", "inadsexchange.com",
            "2embed.skin"
        )

        for (domain in adDomains) {
            if (host.contains(domain) || host.endsWith(domain)) {
                return true
            }
        }

        if (path.contains("/pagead/") || path.contains("/vast/") || path.contains("/vpaid/") ||
            path.contains("/preroll/") || path.contains("/midroll/") || path.contains("/popunder/") ||
            path.contains("/ads/") || path.contains("/adsystem/") || path.contains("/adserver/") ||
            path.contains("disable-devtool") || path.contains("devtools-detector") ||
            path.contains("wv_beacon") || path.contains("at_beacon") || path.contains("ad_beacon")
        ) {
            return true
        }

        return false
    }

    private fun jsStubResponse(jsCode: String): WebResourceResponse {
        val response = WebResourceResponse("application/javascript", "UTF-8", ByteArrayInputStream(jsCode.toByteArray(Charsets.UTF_8)))
        response.setStatusCodeAndReasonPhrase(200, "OK")
        response.responseHeaders = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache"
        )
        return response
    }

    private fun emptyResponse(): WebResourceResponse {
        val response = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        response.setStatusCodeAndReasonPhrase(200, "OK")
        response.responseHeaders = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache",
            "Content-Length" to "0"
        )
        return response
    }

    private fun injectSnifferScript(view: WebView?) {
        val js = """
            (function() {
                try {
                    try {
                        window.open = function() { return null; };
                        window.alert = function() {};
                        window.confirm = function() { return true; };
                        window.prompt = function() { return null; };
                        window.DisableDevtool = function() { return { isDevTool: false }; };
                        window.disableDevtool = window.DisableDevtool;
                        var origReplace = window.location.replace;
                        window.location.replace = function(u) {
                            if (typeof u === 'string' && (u.indexOf('about:blank') !== -1 || u.indexOf('about:') !== -1 || u.indexOf('2embed.skin') !== -1)) {
                                return;
                            }
                            return origReplace.apply(this, arguments);
                        };
                        window.addEventListener('message', function(ev) {
                            if (ev.data && (ev.data.type === 'VS_DEVTOOLS' || ev.data === 'VS_DEVTOOLS')) {
                                try { ev.stopImmediatePropagation(); } catch(e) {}
                            }
                        }, true);
                    } catch(e) {}

                    function checkUrlForStream(u) {
                        if (!u || typeof u !== 'string') return;
                        var l = u.toLowerCase();
                        if (l.indexOf('.m3u8') !== -1 || l.indexOf('.mpd') !== -1 || l.indexOf('.mp4') !== -1 ||
                            l.indexOf('/hls/') !== -1 || l.indexOf('master') !== -1 || l.indexOf('manifest') !== -1 ||
                            /\/pl[aip]?\/[a-z0-9_-]{30,180}/i.test(u)) {
                            if (window.AndroidSniffer) { window.AndroidSniffer.onMediaDetected(u); }
                        }
                        if ((l.indexOf('.vtt') !== -1 || l.indexOf('.srt') !== -1 || l.indexOf('/subtitles/') !== -1) && l.indexOf('thumbnails') === -1) {
                            if (window.AndroidSniffer && window.AndroidSniffer.onSubtitleDetected) {
                                window.AndroidSniffer.onSubtitleDetected(u, 'en', 'English');
                            }
                        }
                    }

                    function extractSubtitlesFromObj(obj, depth) {
                        try {
                            if (!obj || (depth || 0) > 4) return;
                            var nextDepth = (depth || 0) + 1;
                            if (Array.isArray(obj)) {
                                obj.forEach(function(item) { extractSubtitlesFromObj(item, nextDepth); });
                                return;
                            }
                            if (typeof obj === 'object') {
                                var url = obj.file || obj.url || obj.src || obj.link;
                                var label = obj.label || obj.name || obj.language || obj.lang || 'English';
                                var lang = obj.language || obj.lang || obj.srclang || 'en';
                                var kind = (obj.kind || obj.type || '').toLowerCase();
                                if (url && typeof url === 'string' && (url.indexOf('.vtt') !== -1 || url.indexOf('.srt') !== -1 || kind.indexOf('sub') !== -1 || kind.indexOf('cap') !== -1)) {
                                    if (url.indexOf('thumbnails') === -1 && window.AndroidSniffer && window.AndroidSniffer.onSubtitleDetected) {
                                        window.AndroidSniffer.onSubtitleDetected(url, lang, label);
                                    }
                                }
                                if (obj.tracks) extractSubtitlesFromObj(obj.tracks, nextDepth);
                                if (obj.subtitles) extractSubtitlesFromObj(obj.subtitles, nextDepth);
                                if (obj.captions) extractSubtitlesFromObj(obj.captions, nextDepth);
                            }
                        } catch(e) {}
                    }

                    var origJSONParse = JSON.parse;
                    JSON.parse = function() {
                        var res = origJSONParse.apply(this, arguments);
                        try { extractSubtitlesFromObj(res); } catch(e) {}
                        return res;
                    };

                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        this._snifferUrl = url;
                        if (typeof url === 'string') checkUrlForStream(url);
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        var self = this;
                        try {
                            self.addEventListener('load', function() {
                                try {
                                    if (self.responseType === '' || self.responseType === 'text') {
                                        var txt = self.responseText || '';
                                        if (txt.indexOf('#EXTM3U') === 0 && self._snifferUrl && window.AndroidSniffer) {
                                            window.AndroidSniffer.onMediaDetected(self._snifferUrl);
                                        }
                                    }
                                } catch(e) {}
                            });
                        } catch(e) {}
                        return origSend.apply(this, arguments);
                    };

                    if (window.fetch) {
                        var origFetch = window.fetch;
                        window.fetch = function() {
                            var url = (typeof arguments[0] === 'string') ? arguments[0] : (arguments[0] && arguments[0].url);
                            if (url) checkUrlForStream(url);
                            return origFetch.apply(this, arguments).then(function(resp) {
                                try {
                                    var ct = (resp.headers && resp.headers.get('content-type')) || '';
                                    if (ct.indexOf('mpegurl') !== -1 || ct.indexOf('x-mpeg') !== -1) {
                                        if (resp.url && window.AndroidSniffer) window.AndroidSniffer.onMediaDetected(resp.url);
                                    } else if (resp.url && !ct.match(/javascript|css|image|wasm|font|html/i)) {
                                        resp.clone().text().then(function(t) {
                                            if (t && t.trimStart().indexOf('#EXTM3U') === 0 && window.AndroidSniffer) {
                                                window.AndroidSniffer.onMediaDetected(resp.url);
                                            }
                                        }).catch(function(){});
                                    }
                                } catch(e) {}
                                return resp;
                            });
                        };
                    }

                    var originalSrc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
                    if (originalSrc && originalSrc.set) {
                        Object.defineProperty(HTMLMediaElement.prototype, 'src', {
                            set: function(val) {
                                if (typeof val === 'string') checkUrlForStream(val);
                                return originalSrc.set.apply(this, arguments);
                            }
                        });
                    }

                    var handleMsgPayload = function(data) {
                        if (!data) return;
                        if (typeof data === 'string') {
                            try {
                                if (data.indexOf('{') !== -1) data = JSON.parse(data);
                            } catch(e) {}
                        }
                        if (typeof data === 'object') {
                            var u = data.url || data.file || data.src || data.link || data.stream || data.source;
                            if (typeof u === 'string') checkUrlForStream(u);
                        } else if (typeof data === 'string' && data.startsWith('http')) {
                            checkUrlForStream(data);
                        }
                    };

                    window.addEventListener('message', function(ev) {
                        try { handleMsgPayload(ev.data); } catch(e) {}
                    });

                    var origPostMessage = window.postMessage;
                    window.postMessage = function(msg) {
                        try { handleMsgPayload(msg); } catch(e) {}
                        return origPostMessage.apply(this, arguments);
                    };

                    var scanTracks = function() {
                        try {
                            var tracks = document.querySelectorAll('track');
                            for (var i = 0; i < tracks.length; i++) {
                                var t = tracks[i];
                                if (t.src && window.AndroidSniffer && window.AndroidSniffer.onSubtitleDetected) {
                                    window.AndroidSniffer.onSubtitleDetected(t.src, t.srclang || 'en', t.label || t.srclang || 'English');
                                }
                            }
                        } catch(e) {}
                    };
                    scanTracks();
                    var trackInterval = setInterval(scanTracks, 1500);
                    setTimeout(function() { clearInterval(trackInterval); }, 15000);

                    var triggerPlayAndSkipAds = function() {
                        try {
                            var blankLinks = document.querySelectorAll('a[target="_blank"]');
                            for (var j = 0; j < blankLinks.length; j++) {
                                blankLinks[j].removeAttribute('target');
                                blankLinks[j].setAttribute('target', '_self');
                            }

                            var vids = document.getElementsByTagName('video');
                            for (var i = 0; i < vids.length; i++) {
                                var v = vids[i];
                                v.muted = true;
                                if (v.duration && v.duration > 0 && v.duration < 120) {
                                    v.playbackRate = 16.0;
                                }
                                if (v.src) checkUrlForStream(v.src);
                                v.play().catch(function(){});
                            }

                            var skipBtns = document.querySelectorAll('.skip-ad, .jw-skip, .vjs-skip-ad, .video-ad-skip, [class*="skip" i], [aria-label*="skip" i]');
                            skipBtns.forEach(function(b) { try { b.click(); } catch(e) {} });

                            var playElements = document.querySelectorAll(
                                '#bigPlay, .jw-bigplay, .play-btn, .jw-display-icon-container, .vjs-big-play-button, ' +
                                '[aria-label*="Play" i], [title*="Play" i], ' +
                                'button.play, button[class*="play" i], .play-icon, .player-poster'
                            );
                            playElements.forEach(function(el) {
                                try {
                                    el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
                                    el.dispatchEvent(new Event('pointerdown', { bubbles: true, cancelable: true }));
                                } catch(err) {}
                            });
                        } catch(e) {}
                    };
                    triggerPlayAndSkipAds();
                    var playInterval = setInterval(triggerPlayAndSkipAds, 500);
                    setTimeout(function() { clearInterval(playInterval); }, 9000);
                } catch(e) {}
            })();
        """.trimIndent()

        view?.evaluateJavascript(js, null)
    }

    fun pause() {
        mainHandler.post {
            try {
                webView?.pauseTimers()
                webView?.onPause()
            } catch (_: Exception) {}
        }
    }

    fun resume() {
        mainHandler.post {
            try {
                webView?.onResume()
                webView?.resumeTimers()
            } catch (_: Exception) {}
        }
    }

    fun release() {
        extractionGeneration.incrementAndGet()
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        stopPeriodicNativeTaps()
        ioScope.cancel()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            resetWebViewToIdle()
        } else {
            mainHandler.post {
                resetWebViewToIdle()
            }
        }
    }

    private fun resetWebViewToIdle() {
        try {
            stopPeriodicNativeTaps()
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            deadCheckRunnable?.let { mainHandler.removeCallbacks(it) }
            val wv = webView
            webView = null
            // Only reset the singleton sharedWebView if this extractor still owns it!
            // Prevents an old episode's async release() from killing the next episode's load.
            if (activeOwner !== null && activeOwner !== this) {
                return
            }
            activeOwner = null
            onWebViewCreated?.invoke(null)
            wv?.apply {
                stopLoading()
                loadUrl("about:blank")
                clearHistory()
                (parent as? android.view.ViewGroup)?.removeView(this)
                pauseTimers()
            }
        } catch (_: Exception) {}
    }

    private class JsBridge(
        private val onMediaDetected: (String) -> Unit,
        private val onSubtitleDetected: (String, String?, String?) -> Unit
    ) {
        @JavascriptInterface
        fun onMediaDetected(url: String) {
            if (url.isNotBlank() && url.startsWith("http")) {
                onMediaDetected.invoke(url)
            }
        }

        @JavascriptInterface
        fun onSubtitleDetected(url: String, lang: String?, label: String?) {
            if (url.isNotBlank() && url.startsWith("http")) {
                onSubtitleDetected.invoke(url, lang, label)
            }
        }
    }
}
