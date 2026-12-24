package com.rosenii.player.player

import com.rosenii.player.KeyValueStore

/** What happens when a video ends. The names are stored under [PlaybackModes.VIDEO_KEY], as on Android. */
enum class VideoPlayMode { RepeatOne, RepeatAll, Shuffle, Stop }

/** Music play mode. The numbers are stored under [PlaybackModes.MUSIC_KEY], as on Android. */
enum class MusicPlayMode(val storedValue: Int, val queueMode: QueueMode) {
    Sequential(0, QueueMode.RepeatAll),
    Shuffle(1, QueueMode.Shuffle),
    RepeatOne(2, QueueMode.RepeatOne),
    ;

    companion object {
        fun fromStored(value: Int): MusicPlayMode = entries.firstOrNull { it.storedValue == value } ?: Sequential

        /** The saved mode of a controller queue mode (sequential and repeat-all both mean in-order music). */
        fun fromQueueMode(mode: QueueMode): MusicPlayMode = when (mode) {
            QueueMode.Shuffle -> Shuffle
            QueueMode.RepeatOne -> RepeatOne
            else -> Sequential
        }
    }
}

/** Reading and writing the play-mode preferences shared by both platforms. */
object PlaybackModes {
    const val MUSIC_KEY = "music_play_mode"
    const val VIDEO_KEY = "video_play_mode"

    fun readMusic(store: KeyValueStore): MusicPlayMode =
        MusicPlayMode.fromStored(store.getInt(MUSIC_KEY, MusicPlayMode.Sequential.storedValue))

    fun writeMusic(store: KeyValueStore, mode: MusicPlayMode) {
        store.edit().putInt(MUSIC_KEY, mode.storedValue).apply()
    }

    fun readVideo(store: KeyValueStore): VideoPlayMode =
        VideoPlayMode.entries.firstOrNull { it.name == store.getString(VIDEO_KEY, null) } ?: VideoPlayMode.Stop

    fun writeVideo(store: KeyValueStore, mode: VideoPlayMode) {
        store.edit().putString(VIDEO_KEY, mode.name).apply()
    }

    fun queueMode(mode: VideoPlayMode): QueueMode = when (mode) {
        VideoPlayMode.RepeatOne -> QueueMode.RepeatOne
        VideoPlayMode.RepeatAll -> QueueMode.RepeatAll
        VideoPlayMode.Shuffle -> QueueMode.Shuffle
        VideoPlayMode.Stop -> QueueMode.Sequential
    }

    fun videoPlayMode(mode: QueueMode): VideoPlayMode = when (mode) {
        QueueMode.RepeatOne -> VideoPlayMode.RepeatOne
        QueueMode.RepeatAll -> VideoPlayMode.RepeatAll
        QueueMode.Shuffle -> VideoPlayMode.Shuffle
        QueueMode.Sequential -> VideoPlayMode.Stop
    }
}
