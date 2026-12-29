package com.rosenii.player.desktop

import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.quickJs
import com.rosenii.player.network.HttpClients
import com.rosenii.player.network.MusicFreeBridge
import com.rosenii.player.network.MusicFreeInvocation
import com.rosenii.player.network.MusicFreeRuntime
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val MAX_BODY = 8L * 1024 * 1024
/** Plugins probe a stream's first bytes with `Range`; a server that ignores it is cut off here. */
private const val MAX_RANGE_BODY = 256L * 1024
internal const val PLUGIN_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/** MusicFree plugins in QuickJS, a fresh engine per call; the desktop twin of the iOS runtime. */
internal object DesktopMusicFree : MusicFreeRuntime {
    private val modules = setOf("crypto-js", "qs", "he", "dayjs", "big-integer", "cheerio", "url", "usp")
    private val slots = Semaphore(2)
    private val random = SecureRandom()

    /**
     * quickjs-kt ships no Windows ARM64 library: the package brings its own quickjs.dll in the app resources
     * (scripts/build-quickjs-windows-arm64.sh). Null elsewhere, where the one inside the library's jar is used.
     */
    private val bundledLibraryDir: String? =
        if (System.getProperty("os.name").startsWith("Windows") && System.getProperty("os.arch") == "aarch64") {
            System.getProperty("compose.application.resources.dir").orEmpty()
        } else {
            null
        }

    init {
        // Read by quickjs-kt when the first engine loads the library.
        bundledLibraryDir?.let { System.setProperty("com.dokar.quickjs.library.path", it) }
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun unhex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun host(op: String, input: String): String {
        require(input.length <= MAX_BODY)
        return when (op) {
            "module" -> {
                require(input in modules)
                DesktopMusicFree::class.java.classLoader.getResourceAsStream("musicfree/$input.js")
                    ?.bufferedReader()?.use { it.readText() } ?: error("Missing module: $input")
            }
            "random" -> hex(ByteArray(input.toInt().coerceIn(0, 65_536)).also(random::nextBytes))
            "utf8hex" -> hex(input.toByteArray())
            "hex2utf8" -> String(unhex(input), Charsets.UTF_8)
            "hex2b64" -> Base64.getEncoder().encodeToString(unhex(input))
            "b642hex" -> hex(Base64.getMimeDecoder().decode(input))
            else -> ""
        }
    }

    override suspend fun invoke(script: String, method: String, args: JsonArray): JsonElement {
        check(bundledLibraryDir == null || File(bundledLibraryDir, "quickjs.dll").isFile) { "缺少 quickjs.dll，请重新安装" }
        require(script.length in 1..4_194_304)
        val call = MusicFreeInvocation.call(method, args)
        val budget = if (method == "importMusicSheet") 60_000L else 30_000L
        return slots.withPermit {
            withContext(Dispatchers.Default) {
                // A plain timeout would look like a cancellation to the callers.
                withTimeoutOrNull(budget) { run(script, method, call) } ?: error("插件没有响应（超时）")
            }
        }
    }

    private suspend fun run(script: String, method: String, call: String): JsonElement {
        val requests = Semaphore(4)
        return quickJs {
            memoryLimit = 64L * 1024 * 1024
            val completion = CompletableDeferred<String>()
            function<String>("__hostCall") { values ->
                val op = values.firstOrNull()?.toString().orEmpty()
                val input = values.getOrNull(1)?.toString().orEmpty()
                when (op) {
                    "done" -> { completion.complete(input); "" }
                    "fail" -> {
                        completion.completeExceptionally(IllegalStateException("MusicFree $method failed: ${input.take(160)}"))
                        ""
                    }
                    else -> host(op, input)
                }
            }
            asyncFunction<String>("__nativeHttp") { values ->
                requests.withPermit { request(values.single().toString()) }
            }
            asyncFunction<String>("__nativeDelay") { values ->
                delay(values.single().toString().toDouble().toLong().coerceIn(0, 30_000)); ""
            }
            evaluate<Unit>(MusicFreeBridge.PRELUDE + MusicFreeInvocation.ASYNC_HOST + "\nvoid 0;", "host.js")
            evaluate<Unit>(MusicFreeBridge.wrap(script) + "\nvoid 0;", "plugin.js")
            evaluate<Unit>(call, "call.js")
            val result = completion.await()
            require(result.length in 1..MAX_BODY) { "Invalid MusicFree $method result size: ${result.length}" }
            Json.parseToJsonElement(result)
        }
    }

    /** Every outcome is an answer for the script, also a bad request. */
    private suspend fun request(input: String): String = try {
        val obj = Json.parseToJsonElement(input).jsonObject
        fun value(name: String) = (obj[name] as? JsonPrimitive)?.contentOrNull
        val method = value("method")?.uppercase() ?: "GET"
        val builder = Request.Builder().url(value("url") ?: error("Missing URL"))
        var contentType: String? = null
        var hasUserAgent = false
        var ranged = false
        (obj["headers"] as? JsonObject)?.forEach { (name, field) ->
            val content = (field as? JsonPrimitive)?.contentOrNull ?: return@forEach
            if (name.equals("content-type", true)) contentType = content
            if (name.equals("user-agent", true)) hasUserAgent = true
            if (name.equals("range", true)) ranged = true
            builder.header(name, content)
        }
        if (!hasUserAgent) builder.header("User-Agent", PLUGIN_USER_AGENT)
        val body = if (method == "GET" || method == "HEAD") null else value("body").orEmpty().toRequestBody(contentType?.toMediaTypeOrNull())
        builder.method(method, body)
        val follow = value("follow") != "false"
        val client = HttpClients.forPin("").newBuilder()
            .callTimeout((value("timeout")?.toLongOrNull() ?: 15_000L).coerceIn(1_000, 30_000), TimeUnit.MILLISECONDS)
            .followRedirects(follow).followSslRedirects(follow).build()
        send(client.newCall(builder.build()), value("binary") == "true", ranged)
    } catch (e: IllegalArgumentException) {
        failure(e)
    } catch (e: IllegalStateException) {
        if (e is kotlin.coroutines.cancellation.CancellationException) throw e
        failure(e)
    }

    private fun failure(e: Exception) = buildJsonObject { put("error", e.message ?: e.toString()) }.toString()

    private suspend fun send(call: Call, binary: Boolean, ranged: Boolean): String = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resume(failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(runCatching { response.use { answer(it, binary, ranged) } }
                    .getOrElse { buildJsonObject { put("error", it.message ?: "HTTP request failed") }.toString() })
            }
        })
    }

    private fun answer(response: Response, binary: Boolean, ranged: Boolean): String {
        val source = response.body?.source()
        val cut = binary && ranged
        val limit = if (cut) MAX_RANGE_BODY else MAX_BODY
        source?.request(limit + 1)
        if (!cut && (source?.buffer?.size ?: 0L) > limit) throw IOException("响应数据过大")
        return buildJsonObject {
            put("status", response.code)
            put("url", response.request.url.toString())
            putJsonObject("headers") {
                response.headers.names().forEach { put(it.lowercase(), response.headers.values(it).joinToString(", ")) }
            }
            if (binary) {
                val bytes = source?.buffer?.readByteArray(minOf(source.buffer.size, limit)) ?: ByteArray(0)
                put("bodyB64", Base64.getEncoder().encodeToString(bytes))
            } else {
                put("body", response.body?.string().orEmpty())
            }
        }.toString()
    }
}
