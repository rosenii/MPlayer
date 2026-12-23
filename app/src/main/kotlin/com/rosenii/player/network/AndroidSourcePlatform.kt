package com.rosenii.player.network

import android.content.Context
import com.rosenii.player.AppLog
import com.rosenii.player.CrashLog
import com.rosenii.player.PlayerApplication
import com.rosenii.player.player.DanmakuRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/** OkHttp (the client playback uses too) behind the shared sources' [SourceHttp]. */
private object OkSourceHttp : SourceHttp {
    private val client get() = HttpClients.forPin("")

    private fun request(url: String, headers: Map<String, String>): Request.Builder =
        Request.Builder().url(url).apply { headers.forEach { (name, value) -> header(name, value) } }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: RemoteException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        } catch (e: IllegalArgumentException) {
            throw RemoteException(RemoteException.Reason.InvalidAddress, e.message, e)
        }
    }

    override suspend fun text(url: String, headers: Map<String, String>, timeoutMs: Long, maxBytes: Long): String = io {
        // The site's `timeout` raises the read limit, never lowers it.
        val caller = client.let { base ->
            if (timeoutMs > base.readTimeoutMillis) base.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build() else base
        }
        caller.newCall(request(url, headers).build()).fetch { response ->
            if (!response.isSuccessful) {
                throw RemoteException(
                    when (response.code) {
                        401 -> RemoteException.Reason.Unauthorized
                        403 -> RemoteException.Reason.Forbidden
                        404 -> RemoteException.Reason.NotFound
                        else -> RemoteException.Reason.Server
                    },
                    "HTTP ${response.code}",
                )
            }
            val body = response.body ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
            if (maxBytes > 0L) {
                val source = body.source()
                source.request(maxBytes + 1)
                if (source.buffer.size > maxBytes) throw RemoteException(RemoteException.Reason.InvalidResponse)
            }
            body.string()
        }
    }

    override suspend fun bytes(url: String, headers: Map<String, String>): ByteArray? = try {
        io {
            client.newCall(request(url, headers).build()).fetch { response ->
                if (response.isSuccessful) response.body?.bytes() else null
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override suspend fun peek(url: String, headers: Map<String, String>, length: Int): HttpPeek = io {
        client.newCall(request(url, headers).header("Range", "bytes=0-${length - 1}").build()).fetch { response ->
            val head = ByteArrayOutputStream()
            if (response.isSuccessful) {
                val input = response.body?.byteStream()
                val buffer = ByteArray(length)
                val n = input?.read(buffer) ?: -1
                if (n > 0) head.write(buffer, 0, n)
            }
            HttpPeek(response.code, response.header("Content-Type").orEmpty(), head.toString(Charsets.UTF_8.name()))
        }
    }
}

/** Spider jars, web sniffing and the player's header registry: what only Android has. */
class AndroidSourcePlatform(private val context: Context?) : SourcePlatform {
    override val http: SourceHttp = OkSourceHttp

    override val spiders: SpiderHost? = context?.let { app -> SpiderHost { jar, className, ext, op -> callSpider(app, jar, className, ext, op) } }

    override val sniffer: PageSniffer? = context?.let { app ->
        PageSniffer { page, headers -> WebSniffer.sniff(app, page, headers)?.let { SniffedStream(it.url, it.headers) } }
    }

    override fun registerHeaders(url: String, headers: Map<String, String>) = PlayHeaders.register(url, headers)

    override fun registerLiveHeaders(urls: List<String>, headers: Map<String, String>) = PlayHeaders.registerLive(urls, headers)

    override fun registerHls(url: String) = PlayMime.register(url, PlayMime.HLS)

    override fun onPlayAnswer(playUrl: String, answer: String) {
        val json = runCatching { JSONObject(answer.trim().trimStart('\uFEFF')) }.getOrNull() ?: return
        DanmakuRegistry.register(playUrl, DanmakuRegistry.fromAnswer(json))
    }

    override fun expandProxyUrl(url: String): String = LocalProxyServer.url() + "?" + url.removePrefix("proxy://")

    override fun log(title: String, detail: String) = AppLog.playback(title, detail)

    override fun redact(url: String): String = AppLog.redact(url)

    /** Runs one call on the site's spider (loaded on first use); anything the jar throws becomes a failure. */
    private suspend fun callSpider(context: Context, jar: String, className: String, ext: String, op: SpiderOp): String {
        // Jars may post their own notifications (progress, notices) while loading or running; keep those away.
        SpiderNotificationGuard.watch(context, 30_000L)
        val spider = SpiderRuntime.obtain(context, jar, className, ext)
        return withContext(Dispatchers.IO) {
            try {
                // The jar finds the activity for its dialogs (login QR codes) through its lifecycle callbacks.
                // Detail pages are where config rows (netdisk login) show those dialogs.
                if (op is SpiderOp.Detail) (context.applicationContext as? PlayerApplication)?.refreshSpiderActivity()
                when (op) {
                    SpiderOp.Home -> spider.homeContent(true)
                    SpiderOp.HomeVideo -> spider.homeVideoContent()
                    is SpiderOp.Category -> spider.categoryContent(op.typeId, op.page.toString(), false, HashMap())
                    is SpiderOp.Detail -> spider.detailContent(listOf(op.id))
                    // Page 1 keeps the old call, which every spider has; later pages need the paged one.
                    is SpiderOp.Search -> if (op.page == 1) {
                        spider.searchContent(op.keyword, false)
                    } else {
                        spider.searchContent(op.keyword, false, op.page.toString())
                    }

                    is SpiderOp.Player -> spider.playerContent(op.flag, op.id, emptyList())
                }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                CrashLog.event("A spider call failed", e)
                // The jar's own message ("not configured yet, add a server in the config centre") is what the user
                // can act on; a bare class name tells them nothing. Null / blank messages (NPE, ...) keep the name.
                val hint = e.message?.takeIf { it.isNotBlank() && e !is NullPointerException }
                throw RemoteException(RemoteException.Reason.Server, hint ?: e.javaClass.simpleName, e)
            } finally {
                SpiderNotificationGuard.watch(context, 5_000L)
            }
        }
    }
}

/** The shared [VodProvider] on Android. */
fun VodProvider(context: Context, site: VodSite, spiderJar: String?, labels: VodLabels): VodProvider =
    VodProvider(AndroidSourcePlatform(context), site, spiderJar, labels)

/** The shared [IptvProvider] on Android; lists need neither jars nor sniffing, so no context. */
fun IptvProvider(live: VodLive, ungroupedLabel: String): IptvProvider =
    IptvProvider(AndroidSourcePlatform(null), live, ungroupedLabel)
