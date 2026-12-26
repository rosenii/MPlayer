package com.rosenii.player.player

import com.rosenii.player.ui.formatReleaseDate

/** A song's text tags, from the engine's parsed metadata or a file's own header. */
data class SongTags(
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val releaseDate: String? = null,
    val lyricist: String? = null,
    val composer: String? = null,
    val genre: String? = null,
) {
    /** These tags, with [fallback] filling what is missing (or blank, or an unreadable date). */
    fun orElse(fallback: SongTags): SongTags {
        fun pick(a: String?, b: String?) = a?.takeIf(String::isNotBlank) ?: b?.takeIf(String::isNotBlank)
        return SongTags(
            artist = pick(artist, fallback.artist),
            album = pick(album, fallback.album),
            albumArtist = pick(albumArtist, fallback.albumArtist),
            releaseDate = releaseDate?.takeIf { formatReleaseDate(it) != null } ?: fallback.releaseDate,
            lyricist = pick(lyricist, fallback.lyricist),
            composer = pick(composer, fallback.composer),
            genre = pick(genre, fallback.genre),
        )
    }
}

val PlayerItem.songTags: SongTags
    get() = SongTags(artist, album, albumArtist, releaseDate, lyricist, composer, genre)

fun PlayerItem.withSongTags(tags: SongTags): PlayerItem = copy(
    artist = tags.artist,
    album = tags.album,
    albumArtist = tags.albumArtist,
    releaseDate = tags.releaseDate,
    lyricist = tags.lyricist,
    composer = tags.composer,
    genre = tags.genre,
)
