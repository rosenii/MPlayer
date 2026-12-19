package com.rosenii.player.library

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Parent id of everything that sits directly in the private space (not inside a private folder). */
const val PRIVATE_ROOT = ""

/**
 * A local video / music file that really lives in the private space: it was moved out of the device's media library
 * into the app's own storage (see [PrivateVault]), where the system and other apps cannot scan it.
 *
 * [stored] is the random file name in the vault; the rest is what the library knew about the file, kept so it can be
 * listed (and put back where it came from) without reading the file again. [uri] is derived from [stored] when the
 * index is loaded and is not persisted.
 */
@Immutable
data class PrivateFile(
    val stored: String,
    val originalName: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val dateAddedMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    /** Library folder path the file came from (blank: unknown), used to put it back on restore. */
    val originFolder: String,
    val isVideo: Boolean,
    val uri: String,
)

/** The list entry for a file of the private space. */
fun PrivateFile.toMediaEntry(): MediaEntry = MediaEntry(
    // Negative, so it can never meet an id of the MediaStore.
    id = -(stored.hashCode().toLong() and 0x7fffffffL) - 1L,
    uri = uri,
    fileName = originalName,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    dateAddedMs = dateAddedMs,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    folderPath = "",
    folderName = "",
    isVideo = isVideo,
)

private fun PrivateFile.toFavorite(addedAt: Long): FavoriteItem = FavoriteItem(
    kind = FavoriteKind.LocalMedia,
    name = title,
    target = uri,
    isVideo = isVideo,
    addedAt = addedAt,
    artist = artist,
)

/**
 * Something that sits in the private space. Files moved in from the device carry a [file]; everything else (network
 * folders and files, sites, and what an older version only marked as private) is just a marker that hides the item
 * from the rest of the app. It reuses [FavoriteItem] (and so its stable [FavoriteItem.key]), which lets every screen
 * ask "is this private?" with the same key it uses for favorites. [parentId] is [PRIVATE_ROOT] or the id of the
 * [PrivateFolder] it sits in.
 */
@Immutable
data class PrivateItem(
    val item: FavoriteItem,
    val parentId: String = PRIVATE_ROOT,
    val file: PrivateFile? = null,
)

/**
 * A folder of the private space. [origin] is the library folder it was made from when a device folder was moved in
 * (blank for a folder created here); moving more files of that folder in later lands in the same private folder.
 */
@Immutable
data class PrivateFolder(
    val id: String,
    val name: String,
    val parentId: String = PRIVATE_ROOT,
    val addedAt: Long = 0L,
    val origin: String = "",
)

/** One file that was copied into the vault and whose original ([source]) still has to be deleted. */
class StagedFile(val key: String, val source: Uri)

/** What [PrivateSpaceStore.stage] copied in: the originals to delete next, and the folders it had to create. */
class StagedMove(val files: List<StagedFile>, val folderIds: List<String>) {
    val isEmpty: Boolean get() = files.isEmpty()

    operator fun plus(other: StagedMove) = StagedMove(files + other.files, folderIds + other.folderIds)

    companion object {
        val None = StagedMove(emptyList(), emptyList())
    }
}

class StageResult(val move: StagedMove, val failed: Int)

/**
 * Reads the encrypted index on a background thread as the process starts. Opening it needs the Android Keystore,
 * which can take a long time the first time; done on the main thread while the UI was being built it was a large part
 * of the blank start-up screen. The first store created takes the result (waiting only if it is still running), so
 * nothing private is ever shown before the index is known.
 */
object PrivateSpaceWarmup {
    private var warm: java.util.concurrent.FutureTask<VaultIndex>? = null

    fun prewarm(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (warm != null) return
            val task = java.util.concurrent.FutureTask { PrivateVault(app).readIndex() }
            warm = task
            Thread(task, "private-space-warmup").apply { isDaemon = true }.start()
        }
    }

    /** The index when it has been read already; null (and it stays to be taken) when that is still running. */
    internal fun takeIfDone(): VaultIndex? = if (synchronized(this) { warm?.isDone == true }) take() else null

    internal fun take(): VaultIndex? {
        val task = synchronized(this) { warm.also { warm = null } } ?: return null
        return runCatching { task.get() }.getOrNull()
    }
}

/**
 * The private space. Local videos and music are really moved into it: copied into the app's no-backup storage and
 * deleted from the device's library, so neither the system's media scanner nor any other app can find them.
 * Those files are stored as they are; what is encrypted is the index that says what they are, where they came
 * from and how they are arranged (see [PrivateVault]). Network items cannot be moved, so they are only marked, as
 * before. Everything in here is hidden from Home, Media, search, favorites and recents (the app filters it out with
 * the keys of [items]); it only shows up inside the private space page.
 *
 * Order of a move, so that nothing is lost: copy into the vault, record it in the index, and only then delete the
 * original. If the user refuses that last step, [rollback] throws the copy away again.
 */
@Stable
class PrivateSpaceStore(context: Context) {
    private val app = context.applicationContext
    private val vault = PrivateVault(app)

    /** Where an older version kept its (plain) list; read once and then removed. */
    private val legacyPrefs = app.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "private-space-index").apply { isDaemon = true }
    }

    var items by mutableStateOf<List<PrivateItem>>(emptyList())
        private set

    var folders by mutableStateOf<List<PrivateFolder>>(emptyList())
        private set

    /** True while files are being copied in or out, which can take a while for big videos. */
    var busy by mutableStateOf(false)
        private set

    /**
     * False until the index was read. Until then nothing is known to be public, so the app shows no favorites,
     * recents or media, and nothing is written over the stored index.
     */
    var ready by mutableStateOf(false)
        private set

    init {
        load()
    }

    fun isPrivate(key: String): Boolean = items.any { it.item.key == key }

    /** Marks [list] (items that cannot be moved, such as network folders) as private in the folder [parentId]. */
    fun add(list: List<FavoriteItem>, parentId: String = PRIVATE_ROOT) {
        val known = items.mapTo(HashSet()) { it.item.key }
        val now = System.currentTimeMillis()
        val added = list
            .filter { known.add(it.key) }
            .map { PrivateItem(it.copy(addedAt = now), parentId) }
        if (added.isEmpty()) return
        items = added + items
        persist()
    }

    /** The "Add to private space" switch of the Manage dialog, for items that are only marked. */
    fun setPrivate(item: FavoriteItem, private: Boolean) {
        if (private) add(listOf(item)) else remove(item.key)
    }

    /** Un-marks a marker item. Files that live in the vault go back through [restore] instead. */
    fun remove(key: String) {
        val updated = items.filterNot { it.item.key == key && it.file == null }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    fun createFolder(name: String, parentId: String = PRIVATE_ROOT) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        newFolder(clean, parentId, origin = "")
        persist()
    }

    fun renameFolder(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val updated = folders.map { if (it.id == id) it.copy(name = clean) else it }
        if (updated == folders) return
        folders = updated
        persist()
    }

    /** Drops what was imported from a network source that was deleted. */
    fun removeSource(sourceId: Long) {
        val updated = items.filterNot {
            (it.item.kind == FavoriteKind.RemoteFolder || it.item.kind == FavoriteKind.RemoteFile) &&
                it.item.sourceId == sourceId
        }
        if (updated.size == items.size) return
        items = updated
        persist()
    }

    // ---------------------------------------------------------------- moving files in and out

    /**
     * Copies [entries] into the vault and lists them in the private space, in [parentId] or, when [folderName] is
     * given, in a private folder of that name (made from the library folder [folderOrigin]). The originals are NOT
     * deleted: the caller does that next (after the user's consent on Android 11+) with [StageResult.move], and calls
     * [rollback] when it cannot. [StageResult.failed] counts the entries that could not be copied.
     */
    suspend fun stage(
        entries: List<MediaEntry>,
        parentId: String = PRIVATE_ROOT,
        folderName: String? = null,
        folderOrigin: String = "",
    ): StageResult {
        if (entries.isEmpty()) return StageResult(StagedMove.None, 0)
        busy = true
        try {
            val needed = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val copied: List<Pair<MediaEntry, PrivateFile>> = withContext(Dispatchers.IO) {
                if (vault.freeBytes() < needed + SPACE_MARGIN_BYTES) {
                    emptyList()
                } else {
                    entries.mapNotNull { entry -> copyIn(entry)?.let { entry to it } }
                }
            }
            if (copied.isEmpty()) return StageResult(StagedMove.None, entries.size)

            val now = System.currentTimeMillis()
            var createdFolderId: String? = null
            val targetParent = if (folderName != null) {
                folders.firstOrNull { folderOrigin.isNotEmpty() && it.parentId == parentId && it.origin == folderOrigin }?.id
                    ?: newFolder(folderName.trim().ifEmpty { "?" }, parentId, folderOrigin).also { createdFolderId = it.id }.id
            } else {
                parentId
            }
            val added = copied.map { (_, file) ->
                PrivateItem(item = file.toFavorite(now), parentId = targetParent, file = file)
            }
            items = added + items

            if (!persistNow()) {
                // The index could not be written (e.g. the Keystore refused): nothing may depend on these copies.
                val keys = added.mapTo(HashSet()) { it.item.key }
                items = items.filterNot { it.item.key in keys }
                createdFolderId?.let { id -> folders = folders.filterNot { it.id == id } }
                withContext(Dispatchers.IO) { copied.forEach { (_, file) -> vault.delete(file.stored) } }
                return StageResult(StagedMove.None, entries.size)
            }
            val files = copied.mapIndexed { index, (entry, _) -> StagedFile(added[index].item.key, Uri.parse(entry.uri)) }
            return StageResult(StagedMove(files, listOfNotNull(createdFolderId)), entries.size - copied.size)
        } finally {
            busy = false
        }
    }

    /**
     * Undoes [stage] for [move] (or only for the files whose key is in [onlyKeys]): the copies leave the private
     * space again. Called when the originals could not be deleted, so the file is not in two places.
     */
    suspend fun rollback(move: StagedMove, onlyKeys: Set<String>? = null) {
        val keys = move.files.map { it.key }.filterTo(HashSet()) { onlyKeys == null || it in onlyKeys }
        if (keys.isEmpty()) return
        val stored = items.filter { it.item.key in keys }.mapNotNull { it.file?.stored }
        items = items.filterNot { it.item.key in keys }
        if (move.folderIds.isNotEmpty()) {
            folders = folders.filterNot { folder -> folder.id in move.folderIds && items.none { it.parentId == folder.id } }
        }
        persistNow()
        withContext(Dispatchers.IO) { stored.forEach { vault.delete(it) } }
    }

    /**
     * Takes things out of the private space: every file of [itemKeys], and everything inside [folderIds] (and their
     * folders), goes back into the device's media library, then leaves the vault. Markers are simply dropped.
     * Returns how many files could not be put back; those stay in the private space.
     */
    suspend fun restore(itemKeys: Set<String>, folderIds: Collection<String>): Int {
        if (itemKeys.isEmpty() && folderIds.isEmpty()) return 0
        busy = true
        try {
            val doomed = HashSet<String>(folderIds)
            var grew = true
            while (grew) {
                grew = false
                folders.forEach { if (it.parentId in doomed && doomed.add(it.id)) grew = true }
            }
            val targets = items.filter { it.item.key in itemKeys || it.parentId in doomed }
            val restored = withContext(Dispatchers.IO) {
                targets.filter { target ->
                    val file = target.file
                    file == null || vault.copyOut(file)
                }
            }
            val failed = targets.size - restored.size
            val doneKeys = restored.mapTo(HashSet()) { it.item.key }
            items = items.filterNot { it.item.key in doneKeys }

            // A folder goes once nothing is left in it (deepest first, as its children go first).
            var changed = true
            while (changed) {
                val empty = folders
                    .filter { folder ->
                        folder.id in doomed && items.none { it.parentId == folder.id } && folders.none { it.parentId == folder.id }
                    }
                    .mapTo(HashSet()) { it.id }
                changed = empty.isNotEmpty()
                if (changed) folders = folders.filterNot { it.id in empty }
            }
            persistNow()
            // Only after the index no longer lists them are the vault copies deleted.
            withContext(Dispatchers.IO) { restored.forEach { entry -> entry.file?.let { vault.delete(it.stored) } } }
            return failed
        } finally {
            busy = false
        }
    }

    private fun copyIn(entry: MediaEntry): PrivateFile? {
        val stored = vault.copyIn(Uri.parse(entry.uri), entry.fileName, entry.sizeBytes) ?: return null
        return PrivateFile(
            stored = stored,
            originalName = entry.fileName,
            title = entry.title,
            artist = entry.artist,
            album = entry.album,
            durationMs = entry.durationMs,
            dateAddedMs = entry.dateAddedMs,
            sizeBytes = entry.sizeBytes,
            mimeType = entry.mimeType,
            originFolder = entry.folderPath,
            isVideo = entry.isVideo,
            uri = vault.uriOf(stored),
        )
    }

    private fun newFolder(name: String, parentId: String, origin: String): PrivateFolder {
        val folder = PrivateFolder(
            id = UUID.randomUUID().toString(),
            name = name,
            parentId = parentId,
            addedAt = System.currentTimeMillis(),
            origin = origin,
        )
        folders = listOf(folder) + folders
        return folder
    }

    // ---------------------------------------------------------------- the encrypted index

    /**
     * Never waits on the main thread: decrypting the index goes through the Android Keystore, which can take hundreds
     * of milliseconds on a cold start and held up the first frame.
     */
    private fun load() {
        PrivateSpaceWarmup.takeIfDone()?.let {
            applyIndex(it)
            return
        }
        busy = true
        writer.execute {
            // A failure leaves [ready] false: showing nothing is better than showing what should be hidden.
            val index = runCatching { PrivateSpaceWarmup.take() ?: vault.readIndex() }.getOrNull() ?: return@execute
            Handler(Looper.getMainLooper()).post {
                applyIndex(index)
                busy = false
            }
        }
    }

    private fun applyIndex(index: VaultIndex) {
        when (index) {
            is VaultIndex.Ok -> {
                runCatching {
                    val root = JSONObject(index.json)
                    items = parseItems(root.optJSONArray(KEY_ITEMS))
                    folders = parseFolders(root.optJSONArray(KEY_FOLDERS))
                }
                deleteOrphansLater()
            }

            VaultIndex.Missing -> {
                migrateLegacy()
                deleteOrphansLater()
            }

            // The key is gone, so the old index is useless; it is kept aside and the vault files are left alone.
            VaultIndex.Unreadable -> vault.setUnreadableIndexAside()
        }
        ready = true
    }

    /** Older versions only marked things as private, in plain SharedPreferences. They move into the index once. */
    private fun migrateLegacy() {
        val oldItems = legacyPrefs.getString(KEY_ITEMS, null)
        val oldFolders = legacyPrefs.getString(KEY_FOLDERS, null)
        if (oldItems == null && oldFolders == null) return
        runCatching {
            items = parseItems(oldItems?.let(::JSONArray))
            folders = parseFolders(oldFolders?.let(::JSONArray))
        }
        if (vault.writeIndex(snapshot())) {
            legacyPrefs.edit().clear().apply()
        }
    }

    private fun deleteOrphansLater() {
        val referenced = items.mapNotNull { it.file?.stored }.toHashSet()
        writer.execute { vault.deleteOrphans(referenced) }
    }

    private fun parseItems(array: JSONArray?): List<PrivateItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val json = array.optJSONObject(i) ?: continue
                val kind = FavoriteKind.entries.firstOrNull { it.name == json.optString(KEY_KIND) } ?: continue
                val parent = json.optString(KEY_PARENT, PRIVATE_ROOT)
                val fileJson = json.optJSONObject(KEY_FILE)
                if (fileJson != null) {
                    // A file that is no longer in the vault cannot be listed.
                    val file = parseFile(fileJson) ?: continue
                    val added = json.optLong(KEY_ADDED, 0L)
                    add(PrivateItem(item = file.toFavorite(added), parentId = parent, file = file))
                    continue
                }
                val target = json.optString(KEY_TARGET, "")
                if (target.isEmpty() && kind != FavoriteKind.RemoteFolder) continue
                add(
                    PrivateItem(
                        item = FavoriteItem(
                            kind = kind,
                            name = json.optString(KEY_NAME, target),
                            target = target,
                            sourceId = json.optLong(KEY_SOURCE, 0L),
                            isVideo = json.optBoolean(KEY_VIDEO, false),
                            thumbnailUri = json.optString(KEY_THUMB, "").takeIf { it.isNotEmpty() },
                            addedAt = json.optLong(KEY_ADDED, 0L),
                            siteKey = json.optString(KEY_SITE, ""),
                            artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
                        ),
                        parentId = parent,
                    ),
                )
            }
        }
    }

    private fun parseFile(json: JSONObject): PrivateFile? {
        val stored = json.optString(KEY_STORED, "")
        if (stored.isEmpty() || !vault.fileOf(stored).isFile) return null
        return PrivateFile(
            stored = stored,
            originalName = json.optString(KEY_NAME, stored),
            title = json.optString(KEY_TITLE, json.optString(KEY_NAME, stored)),
            artist = json.optString(KEY_ARTIST, "").takeIf { it.isNotEmpty() },
            album = json.optString(KEY_ALBUM, "").takeIf { it.isNotEmpty() },
            durationMs = json.optLong(KEY_DURATION, 0L),
            dateAddedMs = json.optLong(KEY_ADDED, 0L),
            sizeBytes = json.optLong(KEY_SIZE, 0L),
            mimeType = json.optString(KEY_MIME, "").takeIf { it.isNotEmpty() },
            originFolder = json.optString(KEY_ORIGIN, ""),
            isVideo = json.optBoolean(KEY_VIDEO, false),
            uri = vault.uriOf(stored),
        )
    }

    private fun parseFolders(array: JSONArray?): List<PrivateFolder> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val json = array.optJSONObject(i) ?: continue
                val id = json.optString(KEY_ID, "")
                if (id.isEmpty()) continue
                add(
                    PrivateFolder(
                        id = id,
                        name = json.optString(KEY_NAME, ""),
                        parentId = json.optString(KEY_PARENT, PRIVATE_ROOT),
                        addedAt = json.optLong(KEY_ADDED, 0L),
                        origin = json.optString(KEY_ORIGIN, ""),
                    ),
                )
            }
        }
    }

    private fun snapshot(): String {
        val itemArray = JSONArray()
        items.forEach { entry ->
            val item = entry.item
            val json = JSONObject()
                .put(KEY_KIND, item.kind.name)
                .put(KEY_ADDED, item.addedAt)
                .put(KEY_PARENT, entry.parentId)
            val file = entry.file
            if (file != null) {
                json.put(
                    KEY_FILE,
                    JSONObject()
                        .put(KEY_STORED, file.stored)
                        .put(KEY_NAME, file.originalName)
                        .put(KEY_TITLE, file.title)
                        .put(KEY_ARTIST, file.artist.orEmpty())
                        .put(KEY_ALBUM, file.album.orEmpty())
                        .put(KEY_DURATION, file.durationMs)
                        .put(KEY_ADDED, file.dateAddedMs)
                        .put(KEY_SIZE, file.sizeBytes)
                        .put(KEY_MIME, file.mimeType.orEmpty())
                        .put(KEY_ORIGIN, file.originFolder)
                        .put(KEY_VIDEO, file.isVideo),
                )
            } else {
                json.put(KEY_NAME, item.name)
                    .put(KEY_TARGET, item.target)
                    .put(KEY_SOURCE, item.sourceId)
                    .put(KEY_VIDEO, item.isVideo)
                    .put(KEY_THUMB, item.thumbnailUri.orEmpty())
                    .put(KEY_SITE, item.siteKey)
                    .put(KEY_ARTIST, item.artist.orEmpty())
            }
            itemArray.put(json)
        }
        val folderArray = JSONArray()
        folders.forEach { folder ->
            folderArray.put(
                JSONObject()
                    .put(KEY_ID, folder.id)
                    .put(KEY_NAME, folder.name)
                    .put(KEY_PARENT, folder.parentId)
                    .put(KEY_ADDED, folder.addedAt)
                    .put(KEY_ORIGIN, folder.origin),
            )
        }
        return JSONObject().put(KEY_VERSION, 1).put(KEY_ITEMS, itemArray).put(KEY_FOLDERS, folderArray).toString()
    }

    /** Saves in the background; for changes that do not move any file. */
    private fun persist() {
        if (!ready) return
        val json = snapshot()
        writer.execute { vault.writeIndex(json) }
    }

    /** Saves and waits, for changes that something irreversible (deleting an original) depends on. */
    private suspend fun persistNow(): Boolean {
        if (!ready) return false
        val json = snapshot()
        return withContext(Dispatchers.IO) { writer.submit(Callable { vault.writeIndex(json) }).get() }
    }

    private companion object {
        const val LEGACY_PREFS_NAME = "private_space"
        const val SPACE_MARGIN_BYTES = 64L * 1024L * 1024L
        const val KEY_VERSION = "v"
        const val KEY_ITEMS = "items"
        const val KEY_FOLDERS = "folders"
        const val KEY_FILE = "file"
        const val KEY_STORED = "stored"
        const val KEY_ID = "id"
        const val KEY_KIND = "kind"
        const val KEY_NAME = "name"
        const val KEY_TITLE = "title"
        const val KEY_ALBUM = "album"
        const val KEY_DURATION = "duration"
        const val KEY_SIZE = "size"
        const val KEY_MIME = "mime"
        const val KEY_ORIGIN = "origin"
        const val KEY_SITE = "site"
        const val KEY_ARTIST = "artist"
        const val KEY_TARGET = "target"
        const val KEY_SOURCE = "source"
        const val KEY_VIDEO = "video"
        const val KEY_THUMB = "thumb"
        const val KEY_ADDED = "added"
        const val KEY_PARENT = "parent"
    }
}
