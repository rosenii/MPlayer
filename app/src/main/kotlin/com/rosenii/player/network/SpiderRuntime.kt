package com.rosenii.player.network

import android.content.Context
import com.github.catvod.crawler.Spider
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads TVBox spider jars (type 3 sites whose api is `csp_<Name>`): the jar is downloaded once, loaded with
 * a [DexClassLoader] and `com.github.catvod.spider.<Name>` is instantiated and initialised with the site's
 * `ext`. Only dex-converted jars work (the format TVBox spiders are published in). Script spiders (js / py)
 * need their own runtimes and are not handled here.
 */
object SpiderRuntime {
    private const val MAX_JAR_BYTES = 48L * 1024 * 1024
    private const val MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000

    private val loaders = ConcurrentHashMap<String, ClassLoader>()
    private val spiders = ConcurrentHashMap<String, Spider>()
    private val mutex = Mutex()

    /** The spider for [className] (api without `csp_`) from the jar at [jarUrl], created on first use. */
    suspend fun obtain(context: Context, jarUrl: String, className: String, ext: String): Spider =
        withContext(Dispatchers.IO) {
            // Net-disk spiders answer with `127.0.0.1:9978/proxy` addresses and look for that server while they load.
            LocalProxyServer.ensureStarted()
            val key = "$jarUrl|$className|$ext"
            spiders[key] ?: mutex.withLock {
                spiders[key] ?: create(context.applicationContext, jarUrl, className, ext).also { spiders[key] = it }
            }
        }

    /**
     * A request of the local proxy ([LocalProxyServer]): what TVBox does for `/proxy`, the jars' own `Proxy.proxy(params)`
     * (static) first, then the `proxyLocal(params)` of the live spiders. The answer is `{status, mime, stream[, headers]}`.
     */
    fun proxy(params: Map<String, String>): Array<Any?>? {
        for (loader in loaders.values) {
            try {
                val method = loader.loadClass("com.github.catvod.spider.Proxy").getMethod("proxy", Map::class.java)
                @Suppress("UNCHECKED_CAST")
                val answer = method.invoke(null, HashMap(params)) as? Array<Any?>
                if (answer != null && answer.size >= 3 && answer[0] is Number) return answer
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException ?: e
            } catch (_: ClassNotFoundException) {
                // This jar has no proxy class.
            } catch (_: NoSuchMethodException) {
            }
        }
        for (spider in spiders.values) {
            val answer = spider.proxyLocal(HashMap(params))
            if (answer != null && answer.size >= 3 && answer[0] is Number) return answer
        }
        return null
    }

    /** True once a spider jar has been loaded in this process. */
    fun hasLoaded(): Boolean = loaders.isNotEmpty()

    /** True when [className] is defined by one of the loaded spider jars (not by the app or the framework). */
    fun isSpiderClass(className: String): Boolean {
        for (loader in loaders.values) {
            try {
                if (Class.forName(className, false, loader).classLoader === loader) return true
            } catch (_: Throwable) {
                // not visible from this jar
            }
        }
        return false
    }

    private fun create(context: Context, jarUrl: String, className: String, ext: String): Spider {
        try {
            // The toast guard has to be in place before any jar code runs (a no-op once it is).
            SpiderToastGuard.install()
            val loader = loaders[jarUrl] ?: loadJar(context, jarUrl)
            SpiderPopupGuard.ensureRunning()
            val clazz = loader.loadClass("com.github.catvod.spider.$className")
            val spider = clazz.getDeclaredConstructor().newInstance() as Spider
            spider.init(context, ext)
            return spider
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Throwable) {
            // ClassNotFound / LinkageError / a failing init: the jar is not usable for this site.
            throw RemoteException(RemoteException.Reason.Unsupported, "$className: ${e.javaClass.simpleName}", e)
        }
    }

    private fun loadJar(context: Context, jarUrl: String): ClassLoader {
        val dir = File(context.filesDir, "spiders").apply { mkdirs() }
        val file = File(dir, sha1(jarUrl) + ".jar")
        val stale = !file.exists() || file.length() == 0L || System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS
        if (stale) {
            try {
                download(jarUrl, file)
            } catch (e: IOException) {
                // An older copy still works when the refresh fails.
                if (!file.exists() || file.length() == 0L) throw RemoteException(RemoteException.Reason.Network, e.message, e)
            }
        }
        // Android refuses to load code from a writable file.
        file.setReadOnly()
        val optimized = File(context.codeCacheDir, "spiders").apply { mkdirs() }
        val loader = DexClassLoader(file.path, optimized.path, null, SpiderRuntime::class.java.classLoader)
        // Registered before anything of the jar runs: the toasts / dialogs its Init puts up are told apart from the
        // app's own by the loaders in this map (hasLoaded / isSpiderClass), so they must be known by then.
        loaders[jarUrl] = loader
        // TVBox hands the application context to the jar's own Init before any spider is used.
        runCatching {
            loader.loadClass("com.github.catvod.spider.Init").getMethod("init", Context::class.java).invoke(null, context)
        }
        return loader
    }

    private fun download(url: String, target: File) {
        val request = Request.Builder().url(url).header("User-Agent", "okhttp/4.12.0").build()
        HttpClients.forPin("").newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val input = response.body?.byteStream() ?: throw IOException("empty body")
            val tmp = File(target.parentFile, target.name + ".tmp")
            var total = 0L
            tmp.outputStream().use { out ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_JAR_BYTES) throw IOException("jar too large")
                    out.write(buffer, 0, n)
                }
            }
            if (target.exists()) {
                target.setWritable(true)
                target.delete()
            }
            if (!tmp.renameTo(target)) throw IOException("cannot store jar")
        }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
