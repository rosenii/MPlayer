package com.rosenii.player.player

import com.rosenii.player.KeyValueStore
import kotlin.concurrent.Volatile

private const val KEY_PICKED = "mpv_user_options"
private const val KEY_CUSTOM = "mpv_user_custom"

/** Options the app needs for itself (embedding, output, certificate checks) or that would run code / write files. */
private val Reserved = setOf(
    "wid", "vo", "gpu-context", "force-window", "idle", "keep-open", "audio-display", "pause", "start", "af",
    "glsl-shaders", "glsl-shader", "config", "config-dir", "include", "script", "scripts", "load-scripts",
    "input-conf", "input-ipc-server", "tls-verify", "tls-ca-file", "o", "of", "log-file", "stream-record", "dump-stats",
)

private val ListSuffix = Regex("-(add|append|set|pre|clr|del|remove|toggle)$")
private val OptionName = Regex("[a-z0-9][a-z0-9-]*")

/**
 * The user's advanced mpv settings (Settings → Advanced), shared by every platform that plays through libmpv.
 * [picked] holds the choices made on the page, [custom] the free mpv.conf style text, which wins over them.
 */
data class MpvUserConfig(val picked: Map<String, String> = emptyMap(), val custom: String = "") {

    class Parsed(val options: Map<String, String>, val rejected: List<String>)

    /** `name=value` lines; `--name`, `name` (= yes), `no-name` and `#` comments as in mpv.conf. */
    fun parseCustom(): Parsed {
        val options = LinkedHashMap<String, String>()
        val rejected = ArrayList<String>()
        custom.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val body = line.removePrefix("--")
            var name = body.substringBefore('=').trim()
            var value = if ('=' in body) body.substringAfter('=').trim().removeSurrounding("\"") else "yes"
            if ('=' !in body && name.startsWith("no-")) {
                name = name.removePrefix("no-")
                value = "no"
            }
            if (OptionName.matches(name) && name.replace(ListSuffix, "") !in Reserved) options[name] = value
            else rejected.add(line)
        }
        return Parsed(options, rejected)
    }

    fun options(): Map<String, String> = picked + parseCustom().options

    fun save(store: KeyValueStore) {
        store.edit()
            .putString(KEY_PICKED, picked.entries.joinToString("\n") { "${it.key}=${it.value}" })
            .putString(KEY_CUSTOM, custom)
            .apply()
        active = options()
    }

    companion object {
        /** What the engine applies when it opens the next file. */
        @Volatile
        var active: Map<String, String> = emptyMap()
            private set

        fun read(store: KeyValueStore): MpvUserConfig {
            val picked = store.getString(KEY_PICKED, "").orEmpty().lineSequence()
                .filter { '=' in it }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
            return MpvUserConfig(picked, store.getString(KEY_CUSTOM, "").orEmpty())
        }

        /** Call once at start-up, before the first file is opened. */
        fun load(store: KeyValueStore) {
            active = read(store).options()
        }
    }
}
