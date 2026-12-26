@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class, kotlinx.cinterop.UnsafeNumber::class)

package com.rosenii.player

import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.quickJs
import com.rosenii.player.network.MusicFreeBridge
import com.rosenii.player.network.MusicFreeInvocation
import com.rosenii.player.network.MusicFreeRuntime
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.*
import platform.Foundation.*
import platform.posix.arc4random_buf
import kotlin.io.encoding.Base64

/** A fresh VM and ephemeral network session per invocation. Only bundled modules can be required. */
internal object IosMusicFree : MusicFreeRuntime {
    private val modules = setOf("crypto-js", "qs", "he", "dayjs", "big-integer", "cheerio", "url", "usp")
    private val slots = Semaphore(2)
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private fun host(op: String, input: String): String {
        require(input.length <= 8 * 1024 * 1024)
        return when (op) {
            "module" -> {
                require(input in modules)
                val path = NSBundle.mainBundle.pathForResource(input, ofType = "js", inDirectory = "musicfree") ?: error("Missing module: $input")
                NSString.create(contentsOfFile = path, encoding = NSUTF8StringEncoding, error = null)?.toString() ?: error("Unreadable module")
            }
            "random" -> ByteArray(input.toInt().coerceIn(0, 65536)).also { bytes ->
                if (bytes.isNotEmpty()) bytes.usePinned { arc4random_buf(it.addressOf(0), bytes.size.convert()) }
            }.toHexString()
            "utf8hex" -> input.encodeToByteArray().toHexString()
            "hex2utf8" -> input.hexToByteArray().decodeToString()
            "hex2b64" -> Base64.encode(input.hexToByteArray())
            "b642hex" -> Base64.decode(input.filterNot { it.isWhitespace() }).toHexString()
            else -> ""
        }
    }

    override suspend fun invoke(script: String, method: String, args: JsonArray): JsonElement = slots.withPermit {
        require(script.length in 1..4_194_304)
        val call = MusicFreeInvocation.call(method, args)
        val budget = if (method == "importMusicSheet") 60_000L else 30_000L
        withContext(Dispatchers.Default) {
            withTimeout(budget) {
                // Shared cookie / credential storage: plugins that log in (NetEase, QQ, ...) keep their session
                // between invocations, like Android's shared OkHttp cookie jar. The VM is still new per call.
                val config = NSURLSessionConfiguration.defaultSessionConfiguration
                config.HTTPCookieStorage = NSHTTPCookieStorage.sharedHTTPCookieStorage
                config.URLCredentialStorage = NSURLCredentialStorage.sharedCredentialStorage
                val session = NSURLSession.sessionWithConfiguration(config)
                val requests = Semaphore(4)
                try {
                    quickJs {
                        memoryLimit = 64L * 1024 * 1024
                        // JS promises are not JSON strings. Deliver the settled value through
                        // a typed host callback rather than coercing the evaluation result.
                        val completion = CompletableDeferred<String>()
                        function<String>("__hostCall") { values ->
                            val op = values.firstOrNull()?.toString().orEmpty()
                            val input = values.getOrNull(1)?.toString().orEmpty()
                            when (op) {
                                "done" -> { completion.complete(input); "" }
                                "fail" -> { completion.completeExceptionally(IllegalStateException("MusicFree $method failed: ${input.take(160)}")); "" }
                                else -> host(op, input)
                            }
                        }
                        asyncFunction<String>("__nativeHttp") { values ->
                            requests.withPermit { request(session, values.single().toString()) }
                        }
                        asyncFunction<String>("__nativeDelay") { values ->
                            delay(values.single().toString().toDouble().toLong().coerceIn(0, 30000)); ""
                        }
                        evaluate<Unit>(MusicFreeBridge.PRELUDE + MusicFreeInvocation.ASYNC_HOST + "\nvoid 0;", "host.js")
                        evaluate<Unit>(MusicFreeBridge.wrap(script) + "\nvoid 0;", "plugin.js")
                        evaluate<Unit>(call, "call.js")
                        val result = completion.await()
                        require(result.length in 1..8_388_608) { "Invalid MusicFree $method result size: ${result.length}" }
                        try {
                            Json.parseToJsonElement(result)
                        } catch (_: IllegalArgumentException) {
                            error("MusicFree $method returned invalid JSON (${result.length} characters)")
                        }
                    }
                } finally {
                    session.invalidateAndCancel()
                }
            }
        }
    }

    private suspend fun request(session: NSURLSession, input: String): String {
        require(input.length <= 1_048_576)
        val obj = Json.parseToJsonElement(input).jsonObject
        fun value(name: String) = (obj[name] as? JsonPrimitive)?.contentOrNull
        val url = NSURL.URLWithString(value("url") ?: error("Missing URL")) ?: error("Invalid URL")
        require(url.scheme?.lowercase() in setOf("http", "https") && !url.host.isNullOrBlank() && url.user == null)
        val method = value("method")?.uppercase() ?: "GET"
        require(method in setOf("GET", "POST", "HEAD", "OPTIONS", "PUT", "PATCH", "DELETE"))
        val req = NSMutableURLRequest.requestWithURL(url)
        req.setHTTPMethod(method)
        req.setTimeoutInterval((value("timeout")?.toLongOrNull() ?: 15000L).coerceIn(1000, 30000) / 1000.0)
        var hasUserAgent = false
        (obj["headers"] as? JsonObject)?.forEach { (name, field) ->
            val content = (field as? JsonPrimitive)?.contentOrNull ?: return@forEach
            if (name.equals("user-agent", ignoreCase = true)) hasUserAgent = true
            if (name.lowercase() !in setOf("host", "content-length", "transfer-encoding", "connection") &&
                name.none { it <= ' ' || it == ':' } && content.none { it == '\r' || it == '\n' }) req.setValue(content, name)
        }
        if (!hasUserAgent) req.setValue(USER_AGENT, "User-Agent")
        if (method != "GET" && method != "HEAD") value("body")?.let { req.setHTTPBody((it as NSString).dataUsingEncoding(NSUTF8StringEncoding)) }
        return suspendCancellableCoroutine { continuation ->
            val task = session.dataTaskWithRequest(req) { data, response, error ->
                continuation.resumeWith(runCatching {
                    val http = response as? NSHTTPURLResponse
                    buildJsonObject {
                        if (error != null || http == null || (data?.length ?: 0UL) > 8_388_608UL) {
                            put("error", "HTTP request failed or exceeded response limit")
                        } else {
                            put("status", http.statusCode)
                            put("url", http.URL?.absoluteString ?: url.absoluteString)
                            putJsonObject("headers") { http.allHeaderFields.forEach { (k, v) -> put(k.toString().lowercase(), v.toString()) } }
                            if (value("binary") == "true") put("bodyB64", data?.base64EncodedStringWithOptions(0UL).orEmpty())
                            else put("body", data?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString() }.orEmpty())
                        }
                    }.toString()
                })
            }
            continuation.invokeOnCancellation { task.cancel() }
            task.resume()
        }
    }
}
