package com.rosenii.player.network

import kotlinx.serialization.json.*

/** Only JSON values cross the plugin boundary, never Kotlin objects or UI handles. */
fun interface MusicFreeRuntime {
    suspend fun invoke(script: String, method: String, args: JsonArray): JsonElement
}

object MusicFreeInvocation {
    /** Answer of a method the plugin does not have. */
    const val UNSUPPORTED = "__unsupported__"

    /** Not a plugin method: `getMediaSource` with a list of qualities tried in order, args = [item, qualities]. */
    const val RESOLVE_MEDIA = "resolveMedia"

    /** Not a plugin method: reads the plugin's `supportedSearchType` property. */
    const val SEARCH_TYPES = "supportedSearchType"

    private val METHODS = setOf(
        SEARCH_TYPES, "search", RESOLVE_MEDIA, "getLyric", "getMusicInfo", "getTopLists", "getTopListDetail",
        "getRecommendSheetTags", "getRecommendSheetsByTag", "getMusicSheetInfo", "getArtistWorks", "getAlbumInfo",
        "getMusicComments", "importMusicSheet",
    )

    /** Methods whose first argument is a song item, which must name the plugin's platform. */
    private val ITEM_METHODS = setOf(RESOLVE_MEDIA, "getLyric", "getMusicInfo")

    /**
     * Aggregating plugins keep the platform's own id in `item._src.<platform>`; an item that lost it (an old favorite,
     * a trimmed copy) has it rebuilt from an id like "netease_123".
     */
    private val ITEM_REPAIR = """
        if (!item._src || typeof item._src !== 'object') {
            var m = /^([A-Za-z]+)_(\d+)${'$'}/.exec(String(item.id || ''));
            if (m) { item._src = {}; item._src[m[1]] = { id: m[2] }; item._srcOrder = [m[1]]; console.warn('item _src rebuilt from id'); }
        }
        console.warn('item id=' + item.id + ' title=' + item.title + ' _src=' + (item._src ? Object.keys(item._src).join('|') : 'none'));
    """.trimIndent()

    private val RESOLVE = """
        var item = args[0], qualities = args[1], first;
        if (typeof p.getMediaSource !== 'function') return JSON.stringify(item.url ? { url: item.url } : null);
        for (var i = 0; i < qualities.length; i++) {
            try {
                var found = await p.getMediaSource(item, qualities[i]);
                if (found && found.url) return JSON.stringify(found);
            } catch (e) {
                first = first || e;
                console.warn('getMediaSource ' + qualities[i] + ': ' + (e && e.message || e));
            }
        }
        if (first) throw first;
        return JSON.stringify(null);
    """.trimIndent()

    fun call(method: String, args: JsonArray): String {
        require(method in METHODS)
        val prepare = if (method in ITEM_METHODS) {
            "var item = args[0] || (args[0] = {}); item.platform = p.platform || item.platform;\n" +
                if (method == RESOLVE_MEDIA) ITEM_REPAIR else ""
        } else {
            ""
        }
        val body = if (method == SEARCH_TYPES) {
            "return JSON.stringify(p.supportedSearchType === undefined ? null : p.supportedSearchType);"
        } else if (method == RESOLVE_MEDIA) {
            RESOLVE
        } else {
            """
                var fn = p[${JsonPrimitive(method)}];
                if (typeof fn !== 'function') return JSON.stringify(${JsonPrimitive(UNSUPPORTED)});
                var result = await fn.apply(p, args);
                return JSON.stringify(result === undefined ? null : result);
            """.trimIndent()
        }
        return "void (async function() {\n" +
            "var p = __plugin.default || __plugin;\n" +
            "var args = JSON.parse(${JsonPrimitive(args.toString())});\n" +
            prepare + "\n" + body + "\n" +
            "})().then(\n" +
            "function(json) { __hostCall('done', json, ''); },\n" +
            "function(error) { __hostCall('fail', String(error && error.message || error), ''); }\n" +
            ");"
    }

    /** QuickJS-KT pumps promise jobs; use suspend bindings instead of Android's polling loop. */
    const val ASYNC_HOST = """
        env.os = 'ios'; process.platform = 'ios';
        __send = function(request) { return __nativeHttp(request); };
        setTimeout = function(fn, ms) {
            var id = ++__timerId, args = Array.prototype.slice.call(arguments, 2);
            var token = {id: id}; __timers.push(token);
            __nativeDelay(String(Math.max(0, Math.min(30000, Number(ms) || 0)))).then(function(){
                if (__timers.indexOf(token) < 0) return;
                clearTimeout(id); fn.apply(null, args);
            });
            return id;
        };
    """
}
