package com.rosenii.player.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Why a subscription could not be loaded: [Kind.Fetch] is a network / HTTP failure, [Kind.Parse] unusable content. */
class VodConfigException(val kind: Kind, cause: Throwable? = null) : Exception(cause) {
    enum class Kind { Fetch, Parse }
}

/**
 * Downloads and parses subscriptions, for both platforms. A warehouse (`urls` / `storeHouse`) met here becomes the
 * merge of every entry that could be read. [fetch] is the platform's HTTP text download.
 */
class SubscriptionLoader(
    private val fetch: suspend (String) -> String,
    private val resolve: (String, String) -> String,
) {
    private val downloads = Semaphore(PARALLEL_DOWNLOADS)

    /** The text of [url]; every failure is a [VodConfigException.Kind.Fetch] one. */
    suspend fun download(url: String): String = downloads.withPermit {
        try {
            fetch(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: VodConfigException) {
            throw e
        } catch (e: Exception) {
            throw VodConfigException(VodConfigException.Kind.Fetch, e)
        }
    }

    /** The entries of a collection; empty for anything else. */
    suspend fun collection(text: String, base: String?): List<SubscriptionContent.CollectionItem> =
        withContext(Dispatchers.Default) { SubscriptionContent.collection(text, base, resolve) }

    /** What [text] holds; [base] is the address it came from, null for pasted / file content. */
    suspend fun parse(text: String, base: String?): VodConfig = read(text, base, 0)

    private suspend fun read(text: String, base: String?, depth: Int): VodConfig {
        var failure: Exception? = null
        val (config, entries) = withContext(Dispatchers.Default) {
            try {
                SubscriptionContent.parse(text, base, resolve) to emptyList()
            } catch (e: IllegalArgumentException) {
                // Not a configuration: it may be a warehouse pointing at configurations.
                failure = e
                null to SubscriptionContent.collection(text, base, resolve)
            }
        }
        if (config != null) return config
        if (entries.isEmpty() || depth >= MAX_DEPTH) throw VodConfigException(VodConfigException.Kind.Parse, failure)
        return merge(entries.map { it.address }.distinct().take(MAX_WAREHOUSE_ENTRIES), depth + 1)
    }

    private suspend fun merge(urls: List<String>, depth: Int): VodConfig {
        val gate = Semaphore(PARALLEL_DOWNLOADS)
        val results = coroutineScope {
            urls.map { url ->
                async {
                    gate.withPermit {
                        try {
                            Result.success(read(download(url), url, depth))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }
        val configs = results.mapNotNull { it.getOrNull() }
        if (configs.isEmpty()) {
            val fetchFailed = results.any { (it.exceptionOrNull() as? VodConfigException)?.kind == VodConfigException.Kind.Fetch }
            throw VodConfigException(if (fetchFailed) VodConfigException.Kind.Fetch else VodConfigException.Kind.Parse)
        }
        return VodConfig(
            spider = configs.firstNotNullOfOrNull { it.spider },
            sites = configs.flatMap { it.sites },
            lives = configs.flatMap { it.lives },
            plugins = configs.flatMap { it.plugins }.distinctBy { it.pluginKey },
            settings = mergeSettings(configs.map { it.settings }),
        )
    }

    /** Concatenates the arrays of several settings objects; null when there are none. */
    private fun mergeSettings(all: List<String?>): String? {
        val out = LinkedHashMap<String, MutableList<JsonElement>>()
        for (text in all) {
            val o = text?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonObject ?: continue
            for ((key, value) in o) if (value is JsonArray) out.getOrPut(key) { mutableListOf() }.addAll(value)
        }
        return if (out.isEmpty()) null else JsonObject(out.mapValues { JsonArray(it.value) }).toString()
    }

    private companion object {
        const val MAX_DEPTH = 2
        const val MAX_WAREHOUSE_ENTRIES = 50
        const val PARALLEL_DOWNLOADS = 4
    }
}
