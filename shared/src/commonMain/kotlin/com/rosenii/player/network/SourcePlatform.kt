package com.rosenii.player.network

/** The start of an HTTP answer, enough to tell a playlist from a web page. */
class HttpPeek(val status: Int, val contentType: String, val head: String) {
    val ok: Boolean get() = status in 200..299
}

/** The HTTP requests of the information sources. Failures are [RemoteException]s. */
interface SourceHttp {
    /**
     * GET as text. [timeoutMs] can only raise the read limit (0 = the default); an answer longer than [maxBytes]
     * (0 = no limit) is rejected.
     */
    suspend fun text(url: String, headers: Map<String, String>, timeoutMs: Long = 0L, maxBytes: Long = 0L): String

    /** GET of artwork; null on any failure. */
    suspend fun bytes(url: String, headers: Map<String, String>): ByteArray?

    /** The status, type and first [length] bytes of a link, without downloading the rest. */
    suspend fun peek(url: String, headers: Map<String, String>, length: Int): HttpPeek
}

/** A call into a TVBox `csp_` spider. */
sealed interface SpiderOp {
    data object Home : SpiderOp
    data object HomeVideo : SpiderOp
    data class Category(val typeId: String, val page: Int) : SpiderOp
    data class Detail(val id: String) : SpiderOp
    data class Search(val keyword: String, val page: Int) : SpiderOp
    data class Player(val flag: String, val id: String) : SpiderOp
}

/** Runs spider jars (Android only). */
fun interface SpiderHost {
    suspend fun call(jarUrl: String, className: String, ext: String, op: SpiderOp): String
}

/** A stream found behind a web page, with the headers it needs. */
class SniffedStream(val url: String, val headers: Map<String, String>)

/** Loads a web page and watches for the stream it plays (Android only). */
fun interface PageSniffer {
    suspend fun sniff(pageUrl: String, headers: Map<String, String>): SniffedStream?
}

/** Everything [VodProvider] and [IptvProvider] need from the platform they run on. */
interface SourcePlatform {
    val http: SourceHttp

    /** Null: type 3 sites are reported as unsupported. */
    val spiders: SpiderHost? get() = null

    /** Null: play links that are web pages can only be resolved by the configuration's JSON parse services. */
    val sniffer: PageSniffer? get() = null

    /** Makes browsing and playback send [headers] to the host of [url]. */
    fun registerHeaders(url: String, headers: Map<String, String>)

    /** The same for the streams of an IPTV list. */
    fun registerLiveHeaders(urls: List<String>, headers: Map<String, String>)

    /** Whether the player can open this address at all. */
    fun canPlay(url: String): Boolean = true

    /** A link found to be an HLS playlist although its address does not say so. */
    fun registerHls(url: String) {}

    /** The answer a site gave for [playUrl] (Android reads its comment / 弹幕 link from it). */
    fun onPlayAnswer(playUrl: String, answer: String) {}

    /** Turns a spider's `proxy://` address into the local proxy's, where there is one. */
    fun expandProxyUrl(url: String): String = url

    fun log(title: String, detail: String) {}

    /** [url] without the parts that must not reach a log. */
    fun redact(url: String): String = url.substringBefore('?')
}
