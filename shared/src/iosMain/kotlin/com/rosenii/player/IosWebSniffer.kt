@file:OptIn(ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.network.AdHosts
import com.rosenii.player.network.PageSniffer
import com.rosenii.player.network.SniffRules
import com.rosenii.player.network.SniffedStream
import com.rosenii.player.network.WebRules
import com.rosenii.player.network.urlHost
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreGraphics.CGRectMake
import platform.Foundation.*
import platform.UIKit.*
import platform.WebKit.*
import platform.darwin.NSObject

private const val HANDLER = "mplayerSniff"
private const val MOBILE_UA =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

/**
 * WKWebView has no request interception, so every frame reports the addresses it asks for: fetch, XHR, media
 * elements and the resource timing list. Each message is "<referer>\n<absolute url>".
 */
private val HOOK = """
(function () {
  if (window.__mplayerSniff) return;
  window.__mplayerSniff = true;
  var seen = {};
  function report(u) {
    try {
      if (!u) return;
      var url = new URL(u, location.href);
      if (url.protocol !== 'http:' && url.protocol !== 'https:') return;
      if (seen[url.href]) return;
      seen[url.href] = true;
      // What a browser's default referrer policy would send.
      var referer = url.origin === location.origin ? location.href : location.origin + '/';
      window.webkit.messageHandlers.$HANDLER.postMessage(referer + '\n' + url.href);
    } catch (e) {}
  }
  var oldFetch = window.fetch;
  if (oldFetch) window.fetch = function (input) {
    report(input && input.url ? input.url : String(input));
    return oldFetch.apply(this, arguments);
  };
  var oldOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (method, url) {
    report(String(url));
    return oldOpen.apply(this, arguments);
  };
  function scan() {
    try {
      var media = document.querySelectorAll('video, audio, source');
      for (var i = 0; i < media.length; i++) {
        media[i].muted = true;
        report(media[i].currentSrc);
        report(media[i].getAttribute('src'));
      }
      var entries = performance.getEntriesByType('resource');
      for (var j = 0; j < entries.length; j++) report(entries[j].name);
    } catch (e) {}
  }
  setInterval(scan, 500);
})();
""".trimIndent()

private class SniffMessages(private val onMessage: (String) -> Unit) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
        (didReceiveScriptMessage.body as? String)?.let(onMessage)
    }
}

/** The iOS counterpart of Android's `WebSniffer`: the page runs in a hidden WKWebView. */
internal object IosWebSniffer : PageSniffer {
    override suspend fun sniff(pageUrl: String, headers: Map<String, String>): SniffedStream? = withContext(Dispatchers.Main) {
        val address = NSURL.URLWithString(pageUrl) ?: return@withContext null
        val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: MOBILE_UA
        val found = CompletableDeferred<SniffedStream>()
        val messages = SniffMessages { message ->
            val url = message.substringAfter('\n')
            val host = urlHost(url).orEmpty()
            if (!AdHosts.blocks(host) && (SniffRules.isStream(url) || WebRules.isStream(url))) {
                found.complete(SniffedStream(url, mapOf("User-Agent" to userAgent, "Referer" to message.substringBefore('\n'))))
            }
        }
        val configuration = WKWebViewConfiguration().apply {
            allowsInlineMediaPlayback = true
            mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeNone
            userContentController.addUserScript(
                WKUserScript(HOOK, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, false),
            )
            userContentController.addScriptMessageHandler(messages, HANDLER)
        }
        val web = WKWebView(CGRectMake(0.0, 0.0, 1.0, 1.0), configuration)
        web.customUserAgent = userAgent
        web.alpha = 0.01
        web.userInteractionEnabled = false
        // A detached web view is throttled, so it sits in the window while it works.
        UIApplication.sharedApplication.keyWindow?.addSubview(web)
        try {
            val request = NSMutableURLRequest.requestWithURL(address)
            headers.filterKeys { !it.equals("User-Agent", true) }.forEach { (name, value) -> request.setValue(value, name) }
            web.loadRequest(request)
            withTimeoutOrNull(SniffRules.TIMEOUT_MS) {
                // `rules` scripts (click a play button, accept a dialog): the player often appears late, so repeat.
                val clicks = launch {
                    for (wait in longArrayOf(1_500L, 2_000L, 3_000L)) {
                        delay(wait)
                        WebRules.scriptsFor(web.URL?.absoluteString ?: pageUrl).forEach {
                            web.evaluateJavaScript("try{$it}catch(e){}", null)
                        }
                    }
                }
                try {
                    found.await()
                } finally {
                    clicks.cancel()
                }
            }
        } finally {
            web.stopLoading()
            web.configuration.userContentController.removeScriptMessageHandlerForName(HANDLER)
            web.removeFromSuperview()
        }
    }
}
