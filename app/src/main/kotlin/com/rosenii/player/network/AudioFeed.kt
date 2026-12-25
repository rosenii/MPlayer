package com.rosenii.player.network

import com.rosenii.player.library.MediaEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The songs of a music source (a VOD music site) that follow the one the user tapped. Resolving a song's stream
 * can be a spider call, so they are not resolved all at once: [loadNext] resolves [BATCH] songs in the background
 * and hands them over; the music player asks for the next batch when its queue is nearly played through.
 * Lives outside any screen, because the page that started it is left as soon as the player opens.
 */
object AudioFeed {
    const val BATCH = 30
    /** The next batch is fetched when this many songs (the playing one included) are left in the queue. */
    const val REMAINING = 3
    private const val PARALLEL = 4
    private const val MAX_EMPTY_BATCHES = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var provider: EmbyBackend? = null
    private var folder = ""
    /** Identity of the music site the feed comes from (see [SearchSongs]); null for other sources. */
    private var siteKey: String? = null
    private var pending: List<EmbyItem> = emptyList()
    private var generation = 0
    private var loading = false
    private val queued = HashSet<String>()

    /** Starts a new feed (any earlier one is dropped): [following] are the songs after the one playing from [firstUrl]. */
    fun begin(provider: EmbyBackend, following: List<EmbyItem>, folder: String, firstUrl: String, siteKey: String? = null) {
        synchronized(lock) {
            generation++
            this.siteKey = siteKey
            this.provider = provider
            this.folder = folder
            pending = following
            loading = false
            queued.clear()
            queued += firstUrl
        }
    }

    /** Ends the feed (a song that has no followers, or a source without a music queue). */
    fun clear() {
        synchronized(lock) {
            generation++
            provider = null
            siteKey = null
            pending = emptyList()
            loading = false
            queued.clear()
        }
    }

    /** True when [uri] is a song this feed put in the queue, i.e. the player is still playing the feed's songs. */
    fun owns(uri: String?): Boolean = uri != null && synchronized(lock) { uri in queued }

    /**
     * Resolves the next batch in the background and passes it to [deliver] (on the main thread). Does nothing
     * while a batch is loading or when no songs are left; a batch in which nothing could be resolved is skipped.
     */
    fun loadNext(deliver: (List<MediaEntry>) -> Unit) {
        val gen: Int
        val source: EmbyBackend
        val name: String
        val site: String?
        var batch: List<EmbyItem>
        synchronized(lock) {
            val p = provider ?: return
            if (loading || pending.isEmpty()) return
            loading = true
            gen = generation
            source = p
            name = folder
            site = siteKey
            batch = pending.take(BATCH)
            pending = pending.drop(BATCH)
        }
        scope.launch {
            var entries = emptyList<MediaEntry>()
            var attempts = 0
            while (true) {
                entries = resolve(source, batch, name, site)
                if (entries.isNotEmpty() || ++attempts >= MAX_EMPTY_BATCHES) break
                val next = synchronized(lock) {
                    if (gen != generation || pending.isEmpty()) null else pending.take(BATCH).also { pending = pending.drop(BATCH) }
                } ?: break
                batch = next
            }
            val current = synchronized(lock) {
                if (gen != generation) {
                    false
                } else {
                    loading = false
                    entries.forEach { queued += it.uri }
                    true
                }
            }
            if (current && entries.isNotEmpty()) withContext(Dispatchers.Main) { deliver(entries) }
        }
    }

    private suspend fun resolve(source: EmbyBackend, items: List<EmbyItem>, folder: String, siteKey: String?): List<MediaEntry> {
        val gate = Semaphore(PARALLEL)
        return coroutineScope {
            items.map { item ->
                async {
                    gate.withPermit {
                        try {
                            // A search result of a VOD site is a title, not a song: its first play line is the song.
                            val playable = if (item.isPlayable) item else source.firstPlayable(item)
                            if (playable == null) {
                                null
                            } else {
                                val url = source.immediatePlaybackUrl(playable) ?: source.playbackUrl(playable)
                                if (siteKey != null) {
                                    SearchSongs.register(
                                        url,
                                        SearchSongInfo(
                                            siteKey = siteKey,
                                            siteName = folder,
                                            itemId = item.id,
                                            title = item.displayTitle,
                                            artist = SearchSongs.artistOf(item),
                                            coverUrl = source.imageUrl(item, EmbyImageType.Primary),
                                            durationMs = item.runtimeMs,
                                        ),
                                    )
                                }
                                entryFor(item, url, folder)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }.awaitAll()
        }.filterNotNull()
    }

    /** A source's song as a queue entry of the music player. */
    fun entryFor(item: EmbyItem, url: String, folder: String) = MediaEntry(
        id = item.id.hashCode().toLong(),
        uri = url,
        fileName = item.name,
        title = item.displayTitle,
        artist = item.seriesName?.takeIf { it.isNotBlank() }
            ?: item.officialRating?.takeIf { item.isFolder && it.isNotBlank() },
        album = null,
        durationMs = item.runtimeMs,
        dateAddedMs = 0L,
        sizeBytes = 0L,
        mimeType = null,
        folderPath = folder,
        folderName = folder,
        isVideo = false,
    )
}
