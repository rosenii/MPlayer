package com.rosenii.player.network

import kotlinx.serialization.json.*

/** Only JSON values cross the plugin boundary, never Kotlin objects or UI handles. */
fun interface MusicFreeRuntime {
    suspend fun invoke(script: String, method: String, args: JsonArray): JsonElement
}

object MusicFreeInvocation {
    fun call(method: String, args: JsonArray): String {
        require(method in setOf("search", "getMediaSource", "getLyric", "getMusicInfo", "getTopLists",
            "getTopListDetail", "getRecommendSheetTags", "getRecommendSheetsByTag", "getMusicSheetInfo",
            "getArtistWorks", "getAlbumInfo", "getMusicComments", "importMusicSheet"))
        return """
            void (async function() {
                var p = __plugin.default || __plugin;
                var fn = p[${JsonPrimitive(method)}];
                if (typeof fn !== 'function') throw Error('Unsupported MusicFree method');
                var result = await fn.apply(p, JSON.parse(${JsonPrimitive(args.toString())}));
                return JSON.stringify(result === undefined ? null : result);
            })().then(
                function(json) { __hostCall('done', json, ''); },
                function(error) { __hostCall('fail', String(error && error.message || error), ''); }
            );
        """.trimIndent()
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
