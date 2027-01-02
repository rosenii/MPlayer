package com.rosenii.player.backup

import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.SubscriptionJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock

enum class RestoreMode {
    /** Lists are replaced, settings are taken from the backup. */
    Overwrite,
    /** Lists are joined, settings are taken from the backup. */
    Merge,
    /** Lists are joined, this device's settings win (WebDAV sync). */
    Sync,
}

/**
 * Builds, joins and restores backups. A restore is only staged ([stage]); [applyPending] writes it at the next
 * launch, before any store is loaded, so the running app cannot write its old lists over it.
 */
object BackupManager {
    private const val APP = "mplayer"
    private const val VERSION = 1
    private const val MAX_HISTORY = 500
    private const val MAX_SETTING_CHARS = 64 * 1024
    /** Cipher id of the passwords of a staged restore; no network source can have it. */
    private const val PENDING_CIPHER_ID = -79L

    /** The text of a backup of everything on this device. */
    fun create(storage: BackupStorage, includePasswords: Boolean): String {
        val sources = storage.sources.load().map { if (includePasswords) it else it.copy(password = "") }
        val slots = BackupSlot.entries.mapNotNull { slot ->
            storage.read(slot)?.let { slot.key to if (slot == BackupSlot.Subscriptions) strip(it) else it }
        }.toMap()
        // An oversized value is a cache rather than a setting.
        val settings = storage.settings().filter { (key, v) -> isPortable(key) && v.value.length <= MAX_SETTING_CHARS }
        return encode(storage.platform, sources, slots, settings)
    }

    /**
     * [plain] in the form that may leave the app. A backup with passwords is only ever written encrypted, so this
     * throws without a [password] rather than writing it in the clear. Slow when it encrypts.
     */
    fun protect(storage: BackupStorage, plain: String, includePasswords: Boolean, password: String): String =
        if (includePasswords) BackupCrypto.encrypt(plain, password, storage.platform) else plain

    /** True for a plain (not encrypted) backup this version can read. */
    fun isValid(text: String): Boolean = parse(text) != null

    fun stage(storage: BackupStorage, text: String, mode: RestoreMode): Boolean {
        val backup = parse(text) ?: return false
        // The staged file waits on disk: its passwords are sealed with this device's cipher.
        val secrets = buildJsonObject {
            backup.sources.filter { it.password.isNotEmpty() }.forEach { put(it.id.toString(), it.password) }
        }
        val sealed = if (secrets.isEmpty()) "" else storage.cipher.encrypt(PENDING_CIPHER_ID, secrets.toString())
        if (secrets.isNotEmpty() && sealed.isEmpty()) return false
        val stripped = encode(storage.platform, backup.sources.map { it.copy(password = "") }, backup.slots, backup.settings)
        storage.writePending(
            buildJsonObject {
                put("mode", mode.name)
                put("backup", stripped)
                put("secrets", sealed)
            }.toString(),
        )
        return true
    }

    /** Called once at launch. The staged file is removed first, so a bad one cannot break every launch. */
    fun applyPending(storage: BackupStorage) {
        runCatching {
            val raw = storage.readPending() ?: return
            storage.deletePending()
            val pending = Json.parseToJsonElement(raw) as JsonObject
            val mode = RestoreMode.valueOf(pending.text("mode"))
            var backup = parse(pending.text("backup")) ?: return
            val sealed = pending.text("secrets")
            if (sealed.isNotEmpty()) {
                val plain = storage.cipher.decrypt(PENDING_CIPHER_ID, sealed)
                storage.cipher.forget(PENDING_CIPHER_ID)
                val secrets = Json.parseToJsonElement(plain) as JsonObject
                backup = Backup(
                    backup.sources.map { it.copy(password = secrets.text(it.id.toString())) },
                    backup.slots,
                    backup.settings,
                )
            }
            apply(storage, backup, mode)
        }
    }

    /** [remote] joined with this device's data, as a new backup to upload. */
    fun mergeForSync(storage: BackupStorage, remote: String, includePasswords: Boolean): String {
        val there = parse(remote) ?: return create(storage, includePasswords)
        val here = parse(create(storage, includePasswords)) ?: error("unreadable local backup")
        val slots = (here.slots.keys + there.slots.keys).associateWith { key ->
            val slot = BackupSlot.entries.firstOrNull { it.key == key }
            val mine = here.slots[key]
            val theirs = there.slots[key]
            if (slot != null && mine != null && theirs != null) join(slot, mine, theirs) else (mine ?: theirs).orEmpty()
        }
        val sources = joinSources(here.sources, there.sources)
            .map { if (includePasswords) it else it.copy(password = "") }
        return encode(storage.platform, sources, slots, there.settings + here.settings)
    }

    private fun apply(storage: BackupStorage, backup: Backup, mode: RestoreMode) {
        val local = storage.sources.load()
        val sources = when (mode) {
            RestoreMode.Overwrite -> backup.sources.map { s ->
                // A backup made without passwords keeps the ones already here.
                if (s.password.isNotEmpty()) s else s.copy(password = local.firstOrNull { it.id == s.id }?.password.orEmpty())
            }
            RestoreMode.Merge -> joinSources(backup.sources, local)
            RestoreMode.Sync -> joinSources(local, backup.sources)
        }
        storage.sources.save(sources)

        val incoming = backup.slots.toMutableMap()
        adaptHistory(storage, incoming)
        incoming[BackupSlot.Subscriptions.key]?.let {
            incoming[BackupSlot.Subscriptions.key] = refill(it, storage.read(BackupSlot.Subscriptions))
        }
        for (slot in BackupSlot.entries) {
            val theirs = incoming[slot.key] ?: continue
            val mine = storage.read(slot)
            val value = when {
                mode == RestoreMode.Overwrite || mine == null -> theirs
                mode == RestoreMode.Merge -> join(slot, theirs, mine)
                else -> join(slot, mine, theirs)
            }
            storage.write(slot, value)
        }

        var settings = backup.settings.filterKeys(::isPortable)
        if (mode == RestoreMode.Sync) {
            val present = storage.settings().keys
            settings = settings.filterKeys { it !in present }
        }
        // Platforms differ in how they type numbers; a value this device already has keeps its local type.
        val current = storage.settings()
        storage.writeSettings(settings.mapValues { (key, v) -> retype(v, current[key]?.type) })
    }

    private fun remote(address: String) = address.startsWith("http", ignoreCase = true)

    /** Leaves out what a remote subscription's address gives again; the switched-off sets stay. */
    private fun strip(raw: String): String = runCatching {
        SubscriptionJson.encode(
            SubscriptionJson.decode(raw).map {
                if (remote(it.address)) it.copy(sites = emptyList(), lives = emptyList(), plugins = emptyList()) else it
            },
        )
    }.getOrDefault(raw)

    /** Gives stripped subscriptions the lists this device already has; the rest are loaded after the restart. */
    private fun refill(incoming: String, mine: String?): String = runCatching {
        val local = SubscriptionJson.decode(mine.orEmpty().ifBlank { "[]" }).associateBy { it.address }
        SubscriptionJson.encode(
            SubscriptionJson.decode(incoming).map { sub ->
                val old = local[sub.address]
                if (old != null && remote(sub.address) && sub.sites.isEmpty() && sub.lives.isEmpty() && sub.plugins.isEmpty()) {
                    sub.copy(sites = old.sites, lives = old.lives, plugins = old.plugins)
                } else {
                    sub
                }
            },
        )
    }.getOrDefault(incoming)

    private fun retype(value: BackupValue, local: Char?): BackupValue {
        if (local == null || local == value.type || local !in "ilf" || value.type !in "ilf") return value
        val number = value.value.toDoubleOrNull() ?: return value
        val text = if (local == 'f') number.toFloat().toString() else number.toLong().toString()
        return BackupValue(local, text)
    }

    /** Moves history entries to the stores this platform reads. */
    private fun adaptHistory(storage: BackupStorage, slots: MutableMap<String, String>) {
        val main = BackupSlot.History.key
        val streams = BackupSlot.StreamHistory.key
        val vod = BackupSlot.VodHistory.key
        if (storage.splitHistory) {
            val (remote, rest) = objects(slots[main]).partition { it.text("uri").startsWith("http", ignoreCase = true) }
            if (remote.isNotEmpty()) {
                slots[streams] = history(remote, objects(slots[streams]))
                slots[main] = JsonArray(rest).toString()
            }
        } else if (streams in slots || vod in slots) {
            slots[main] = history(objects(slots[main]), objects(slots[streams]) + objects(slots[vod]))
            slots.remove(streams)
            slots.remove(vod)
        }
    }

    /** The union of two lists; where both have an item, [first]'s wins. */
    private fun join(slot: BackupSlot, first: String, second: String): String = runCatching {
        when (slot) {
            BackupSlot.Subscriptions -> {
                val a = SubscriptionJson.decode(first)
                val ids = a.mapTo(HashSet()) { it.id }
                val addresses = a.mapTo(HashSet()) { it.address }
                SubscriptionJson.encode(
                    a + SubscriptionJson.decode(second).filter { it.id !in ids && (it.address.isBlank() || it.address !in addresses) },
                )
            }
            BackupSlot.Favorites -> {
                val seen = FavoritesStore.parseStored(first).mapTo(HashSet()) { it.key }
                val extra = objects(second).filter { item ->
                    FavoritesStore.parseStored(JsonArray(listOf(item)).toString()).firstOrNull()?.key?.let(seen::add) == true
                }
                JsonArray(objects(first) + extra).toString()
            }
            BackupSlot.Playlists -> joinPlaylists(first, second)
            BackupSlot.History, BackupSlot.StreamHistory, BackupSlot.VodHistory -> history(objects(first), objects(second))
            BackupSlot.MusicBinding, BackupSlot.VideoBinding, BackupSlot.RadioBinding -> {
                val a = Binding.decode(first)
                val b = Binding.decode(second)
                Binding(a.bound + b.bound, a.active.ifBlank { b.active }).encode()
            }
        }
    }.getOrDefault(first)

    private fun joinPlaylists(first: String, second: String): String {
        fun songs(list: JsonObject) = (list["songs"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        fun key(song: JsonObject) = "${song.text("kind")}|${song.text("site")}|${song.text("target")}"
        val lists = LinkedHashMap<String, JsonObject>()
        objects(first).forEach { lists[it.text("id")] = it }
        objects(second).forEach { other ->
            val id = other.text("id")
            val mine = lists[id]
            lists[id] = if (mine == null) {
                other
            } else {
                val seen = songs(mine).mapTo(HashSet(), ::key)
                JsonObject(mine + ("songs" to JsonArray(songs(mine) + songs(other).filter { seen.add(key(it)) })))
            }
        }
        return JsonArray(lists.values.toList()).toString()
    }

    /** One entry per address: the one opened last, with the larger listen count. Newest first. */
    private fun history(first: List<JsonObject>, second: List<JsonObject>): String {
        fun number(o: JsonObject, key: String) = o.text(key).toLongOrNull() ?: 0L
        val byUri = LinkedHashMap<String, JsonObject>()
        (first + second).forEach { entry ->
            val uri = entry.text("uri")
            val old = byUri[uri]
            byUri[uri] = if (old == null) {
                entry
            } else {
                val newer = if (number(entry, "updated") > number(old, "updated")) entry else old
                val count = maxOf(number(entry, "count"), number(old, "count"))
                JsonObject(newer + ("count" to JsonPrimitive(count)))
            }
        }
        return JsonArray(byUri.values.sortedByDescending { number(it, "updated") }.take(MAX_HISTORY)).toString()
    }

    private fun joinSources(first: List<NetworkSource>, second: List<NetworkSource>): List<NetworkSource> {
        val others = second.associateBy { it.id }
        val kept = first.map { s -> if (s.password.isNotEmpty()) s else s.copy(password = others[s.id]?.password.orEmpty()) }
        fun identity(s: NetworkSource) = listOf(s.type.name, s.address, s.username, s.rootPath)
        val ids = kept.mapTo(HashSet()) { it.id }
        val known = kept.mapTo(HashSet(), ::identity)
        return kept + second.filter { it.id !in ids && identity(it) !in known }
    }

    // ---- which settings travel ----------------------------------------------------------------

    /** Data lists (carried as [BackupSlot]s) and state that only makes sense on the device that wrote it. */
    private val excluded = setOf(
        "sources", "network_sources_v2", "ios_network_sources_v1", "network_subscriptions_v1", "items", "favorites_v2",
        "local_favorites_v1", "entries", "local_history_v2", "local_recents", "stream_history", "vod_resume",
        "playlists_v2", "local_playlists_v1", "ios_music_bound_sites_v1",
        "pro_unlocked", "library_folder", "debug_log_enabled", "update_ignored_version", "emby_favorites",
        "emby_favorites_migrated", "ios_home_current_reset_v1", "ios_video_download_tasks_v1",
        "ios_net_music_cache_index_v1",
    )
    private val excludedPrefixes = listOf(
        "backup_", "private_", "ios_hidden_photos", "ios_download_source_", "discover_binding.", "type.",
        "Apple", "NS", "WebKit", "com.", "AK", "PK", "INNext", "MSV",
    )

    fun isPortable(key: String): Boolean =
        key !in excluded && excludedPrefixes.none(key::startsWith) && !key.contains("fetched_meta") &&
            !key.contains("song_meta_tried")

    // ---- format -------------------------------------------------------------------------------

    private class Backup(
        val sources: List<NetworkSource>,
        val slots: Map<String, String>,
        val settings: Map<String, BackupValue>,
    )

    private fun encode(
        platform: String,
        sources: List<NetworkSource>,
        slots: Map<String, String>,
        settings: Map<String, BackupValue>,
    ): String = buildJsonObject {
        put("app", APP)
        put("version", VERSION)
        put("createdAt", Clock.System.now().toEpochMilliseconds())
        put("platform", platform)
        put(
            "sources",
            JsonArray(
                sources.map { s ->
                    buildJsonObject {
                        put("id", s.id)
                        put("type", s.type.name)
                        put("name", s.name)
                        put("address", s.address)
                        put("username", s.username)
                        put("password", s.password)
                        put("certSha256", s.trustedCertSha256)
                        put("rootPath", s.rootPath)
                    }
                },
            ),
        )
        put("data", JsonObject(slots.mapValues { JsonPrimitive(it.value) }))
        put(
            "settings",
            JsonObject(
                settings.mapValues { (_, v) ->
                    buildJsonObject {
                        put("t", v.type.toString())
                        put("v", v.value)
                    }
                },
            ),
        )
    }.toString()

    /** Null for anything that is not a backup this version can read. */
    private fun parse(text: String): Backup? = runCatching {
        val root = Json.parseToJsonElement(text.removePrefix("\uFEFF")) as JsonObject
        if (root.text("app") != APP || (root.text("version").toIntOrNull() ?: 0) !in 1..VERSION) return@runCatching null
        val sources = (root["sources"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { o ->
            val type = NetworkSourceType.entries.firstOrNull { it.name == o.text("type") } ?: return@mapNotNull null
            NetworkSource(
                id = o.text("id").toLongOrNull() ?: return@mapNotNull null,
                type = type,
                name = o.text("name"),
                address = o.text("address"),
                username = o.text("username"),
                password = o.text("password"),
                trustedCertSha256 = o.text("certSha256"),
                rootPath = o.text("rootPath").ifBlank { "/" },
            )
        }
        val slots = (root["data"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as JsonPrimitive).content }
        val settings = (root["settings"] as? JsonObject).orEmpty().mapValues { (_, v) ->
            val o = v as JsonObject
            BackupValue(o.text("t").firstOrNull() ?: 's', o.text("v"))
        }
        Backup(sources, slots, settings)
    }.getOrNull()

    private fun objects(raw: String?): List<JsonObject> = raw?.let {
        runCatching { (Json.parseToJsonElement(it) as JsonArray).filterIsInstance<JsonObject>() }.getOrNull()
    }.orEmpty()

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.content.orEmpty()
}

/** The bound sites of the music page or of a Discover row, in the one shape a backup stores. */
data class Binding(val bound: Set<String>, val active: String = "") {
    fun encode(): String = buildJsonObject {
        put("bound", JsonArray(bound.map { JsonPrimitive(it) }))
        put("active", active)
    }.toString()

    companion object {
        fun decode(text: String): Binding = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            Binding(
                (o["bound"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.toSet(),
                (o["active"] as? JsonPrimitive)?.content.orEmpty(),
            )
        }.getOrDefault(Binding(emptySet()))
    }
}
