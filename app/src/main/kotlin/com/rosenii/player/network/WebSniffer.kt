package com.rosenii.player.network

import android.annotation.SuppressLint
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * What TVBox calls "web sniffing" (a parse service of type 0, and the fallback for a play link that is a web
 * page): the page is loaded in an invisible WebView and the first request that looks like a video stream is
 * the answer. Most free video sites keep their stream behind a player page, so without this only sites that
 * hand out direct m3u8 / mp4 links play.
 */
object WebSniffer {
    class Found(val url: String, val headers: Map<String, String>)

    private const val DEFAULT_TIMEOUT_MS = 15_000L
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val MEDIA = Regex("\\.(m3u8|mp4|flv|mkv|mpd|m4v|mov|webm|ts)(?=[?#&/]|$)", RegexOption.IGNORE_CASE)
    private val NOT_MEDIA = Regex("\\.(js|css|png|jpe?g|gif|webp|svg|ico|woff2?|ttf|html?|json|vtt|srt)(?=[?#]|$)", RegexOption.IGNORE_CASE)

    /** Segments of a stream already announced by its playlist are not the stream: only the playlist / file counts. */
    private fun isStream(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#')
        if (NOT_MEDIA.containsMatchIn(path)) return false
        if (path.endsWith(".ts", ignoreCase = true)) return false
        return MEDIA.containsMatchIn(url.substringBefore('#'))
    }

    /**
     * The cookies the page's WebView got from the stream's host (a session cookie some hosts demand) go to the jar
     * of the player's HTTP stack, so the playlist and the segments are asked for the way the page asked.
     */
    private fun shareCookies(streamUrl: String) {
        runCatching {
            val url = streamUrl.toHttpUrlOrNull() ?: return
            val header = android.webkit.CookieManager.getInstance().getCookie(streamUrl).orEmpty()
            val cookies = header.split(';').mapNotNull { okhttp3.Cookie.parse(url, it.trim()) }
            if (cookies.isNotEmpty()) SessionCookies.saveFromResponse(url, cookies)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniff(
        context: Context,
        pageUrl: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): Found? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            var web: WebView? = null
            var done = false
            fun finish(result: Found?) {
                handler.post {
                    if (done) return@post
                    done = true
                    result?.let { shareCookies(it.url) }
                    try {
                        web?.apply {
                            stopLoading()
                            webViewClient = WebViewClient()
                            destroy()
                        }
                    } catch (_: Throwable) {
                    }
                    web = null
                    if (cont.isActive) cont.resume(result)
                }
            }
            try {
                val view = WebView(context.applicationContext)
                web = view
                view.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    blockNetworkImage = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    userAgentString = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: DEFAULT_UA
                }
                view.webViewClient = object : WebViewClient() {
                    // `rules` scripts (click a play button, accept a dialog): the player often appears late, so repeat a few times.
                    override fun onPageFinished(view: WebView, url: String?) {
                        val scripts = WebRules.scriptsFor(url ?: return)
                        if (scripts.isEmpty()) return
                        for (delay in longArrayOf(0L, 1_500L, 3_500L)) {
                            handler.postDelayed({
                                if (done) return@postDelayed
                                scripts.forEach { s ->
                                    runCatching { view.evaluateJavascript("try{" + s + "}catch(e){}", null) }
                                }
                            }, delay)
                        }
                    }

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url.toString()
                        // The configuration's `ads` hosts: neither loaded nor taken for the stream (an ad is often an m3u8 / mp4 too).
                        if (AdHosts.blocks(request.url.host.orEmpty())) {
                            return WebResourceResponse("text/plain", "utf-8", 404, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                        }
                        if (isStream(url) || WebRules.isStream(url)) {
                            val sent = LinkedHashMap<String, String>()
                            request.requestHeaders?.forEach { (k, v) ->
                                if (k.equals("User-Agent", true) || k.equals("Referer", true) || k.equals("Origin", true)) sent[k] = v
                            }
                            finish(Found(url, sent))
                        }
                        return null
                    }
                }
                handler.postDelayed({ finish(null) }, timeoutMs)
                cont.invokeOnCancellation { finish(null) }
                view.loadUrl(pageUrl, headers.filterKeys { !it.equals("User-Agent", true) })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // No WebView on this device, or it failed to start: nothing could be sniffed.
                finish(null)
            }
        }
    }
}
