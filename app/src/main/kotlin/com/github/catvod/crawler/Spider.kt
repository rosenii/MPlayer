package com.github.catvod.crawler

import android.content.Context

/**
 * The TVBox spider API. Site jars (`csp_*` sites of type 3) contain classes that extend this one; the host
 * app has to provide it under exactly this name, so it is kept as is (see proguard-rules.pro).
 */
abstract class Spider {
    open fun init(context: Context) {}

    open fun init(context: Context, extend: String?) {
        init(context)
    }

    open fun homeContent(filter: Boolean): String? = ""

    open fun homeVideoContent(): String? = ""

    open fun categoryContent(tid: String?, pg: String?, filter: Boolean, extend: HashMap<String, String>?): String? = ""

    open fun detailContent(ids: List<String>?): String? = ""

    open fun searchContent(key: String?, quick: Boolean): String? = ""

    /** Paged search; a spider that does not override it has no pages after the first. */
    open fun searchContent(key: String?, quick: Boolean, pg: String?): String? = ""

    open fun playerContent(flag: String?, id: String?, vipFlags: List<String>?): String? = ""

    /** The answer to a request of the local proxy (`/proxy?...`): `{status, mime, stream[, headers]}`, or null. */
    open fun proxyLocal(params: Map<String, String>?): Array<Any?>? = null

    open fun liveContent(url: String?): String? = ""

    open fun manualVideoCheck(): Boolean = false

    open fun isVideoFormat(url: String?): Boolean = false

    open fun destroy() {}
}
