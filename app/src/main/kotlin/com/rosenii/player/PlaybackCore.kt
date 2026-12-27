package com.rosenii.player

import android.content.Context
import android.net.Uri
import com.rosenii.player.network.AudioFeed
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.networkArtworkFile
import com.rosenii.player.player.DecoderChoice
import com.rosenii.player.player.LocalSongTags
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.PREF_SKIP_INTRO_OUTRO
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.SongTags
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.player.VideoColor
import com.rosenii.player.player.androidPlaybackItem
import com.rosenii.player.player.hasActiveQueue
import com.rosenii.player.ui.read
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The part of the playback service that does not depend on the player library: the controller's settings, skipping a
 * queued song that cannot be played, keeping a music site's queue fed and filling the playing song's cover and tags.
 */
internal class PlaybackCore(
    private val context: Context,
    private val controller: PlayerController,
    private val serviceScope: CoroutineScope,
    private val coverScope: CoroutineScope,
    private val coverLimit: Semaphore,
) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private var lazyFailuresInRow = 0
    private var seenLazyResolved = 0

    /** Applies the saved playback settings and the queue's callbacks to the new controller. */
    fun configure(fade: Boolean, channelMode: Int, delayMs: Long) {
        controller.setFadeEnabled(fade)
        controller.setChannelMode(channelMode)
        controller.setAudioDelay(delayMs)
        val decoderPref = prefs.getInt(DecoderChoice.PREF, -1)
        if (decoderPref >= 0) controller.setDecoderMode(decoderPref.coerceIn(0, 1))
        controller.setSkipIntroOutro(prefs.getBoolean(PREF_SKIP_INTRO_OUTRO, false))
        controller.setSkipSettings(SkipSettings.read(SharedPreferencesStore(prefs)))
        controller.setSubtitleStyle(SubtitleStyle.read(SharedPreferencesStore(prefs)))
        controller.setChannelMode(prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2))
        controller.setVideoColor(VideoColor.read(prefs))
        controller.onPrefetchNext = { next -> LazySong.prefetch(context.applicationContext, next.url) }
        controller.onPlaybackFailed = { track, _ ->
            if (track != null && LazySong.isLazy(track.url)) {
                val resolved = LazySong.resolvedCount
                if (resolved != seenLazyResolved) {
                    seenLazyResolved = resolved
                    lazyFailuresInRow = 0
                }
                if (++lazyFailuresInRow <= MAX_SKIPS_IN_ROW && controller.queue.size > 1) {
                    android.widget.Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.queue_song_skipped, track.title),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                    controller.next()
                }
            }
        }
    }

    /**
     * Keeps a music site's queue fed: when the songs left in the queue run low, the next batch of the same list is
     * resolved and appended. This used to run in the activity's composition, so it stopped as soon as the app was
     * in the background (or the activity was gone) even though the playback service was still playing.
     */
    fun startMusicFeedPump() {
        serviceScope.launch {
            var lastId: String? = null
            while (true) {
                delay(250)
                val c = controller
                val track = c.currentTrack
                if (track?.id == lastId) continue
                lastId = track?.id
                if (track != null) fillCurrentCover(track)
                if (!c.hasActiveQueue() || !AudioFeed.owns(track?.url)) continue
                if (c.queue.size - c.currentIndex > AudioFeed.REMAINING) continue
                AudioFeed.loadNext { entries -> appendFeedEntries(entries) }
            }
        }
    }

    private fun appendFeedEntries(entries: List<com.rosenii.player.library.MediaEntry>) {
        if (entries.isEmpty()) return
        serviceScope.launch {
            repeat(20) {
                if (controller.hasActiveQueue()) {
                    controller.append(
                        entries.map {
                            androidPlaybackItem(
                                context,
                                Uri.parse(it.uri),
                                it.title,
                                it.artist,
                                isVideo = it.isVideo,
                            )
                        },
                    )
                    return@launch
                }
                delay(500)
            }
        }
    }

    /** CoverFiller only sees what ExoPlayer plays; this covers the song mpv is playing. */
    private fun fillCurrentCover(track: PlayerItem) {
        if (!VideoBackend.musicOnMpv || track.isVideo) return
        val uri = Uri.parse(track.url)
        if (uri.scheme == "content" || uri.scheme == "file") {
            fillLocalTags(track, uri)
            return
        }
        if (track.artworkUrl != null) return
        val info = SearchSongs.find(track.url)
        if (info == null) {
            // A song of a network source: its embedded cover, for the notification and the queue.
            coverScope.launch {
                val file = coverLimit.withPermit {
                    networkArtworkFile(context.applicationContext, track.url, isVideo = false)
                } ?: return@launch
                serviceScope.launch {
                    if (controller.currentTrack?.id == track.id) controller.updateCurrentArtwork(Uri.fromFile(file).toString())
                }
            }
            return
        }
        coverScope.launch {
            val file = coverLimit.withPermit { NetSongMeta.coverFile(context.applicationContext, info) } ?: return@launch
            serviceScope.launch {
                if (controller.currentTrack?.id == track.id) controller.updateCurrentArtwork(Uri.fromFile(file).toString())
            }
        }
    }

    /** What ExoPlayer reads from a local file by itself: the embedded cover and the artist / album tags. */
    private fun fillLocalTags(track: PlayerItem, uri: Uri) {
        coverScope.launch {
            val tags = coverLimit.withPermit { LocalSongTags.read(context.applicationContext, uri) } ?: return@launch
            if (controller.currentTrack?.id != track.id) return@launch
            controller.updateCurrentTags(SongTags(artist = tags.artist, album = tags.album))
            if (track.artworkUrl == null) tags.cover?.let { controller.updateCurrentArtwork(Uri.fromFile(it).toString()) }
        }
    }

    private companion object {
        const val MAX_SKIPS_IN_ROW = 8
    }
}
