package com.rosenii.player.network

import java.text.Normalizer
import java.util.Locale

/**
 * Takes a song name as found in files ("周传雄《黄昏》 [MP3_LRC]", "01.周传雄-黄昏_320k.mp3") apart and says how well
 * a song of a music source matches it. Plain Kotlin, no Android.
 */
internal object SongNameMatch {
    /** One reading of a name. A name can often be read more than one way ("artist - title" or "title - artist"). */
    data class Guess(val title: String, val artist: String)

    private const val NOISE_WORDS =
        """(?<![A-Za-z])(?:mp3|flac|wav|ape|m4a|aac|ogg|wma|lrc|sq|hq|mv|hi-?res)(?![A-Za-z])|\d{2,4}\s*k(?:bps)?(?![A-Za-z])"""
    private const val NOISE_CN = "无损|無損|音质|音質|高品|超清|高清|官方|完整版|动态歌词|歌词版|含歌词|抖音|热歌|首发"

    private val EXTENSION = Regex("""\.(?:mp3|flac|wav|ape|m4a|aac|ogg|opus|wma|amr|aiff|alac|dsf|dff|mp4|mka)$""", RegexOption.IGNORE_CASE)
    private val WEBSITE = Regex("""(?:www\.)?[A-Za-z0-9-]+\.(?:com|net|cn|org|cc)(?![A-Za-z])""", RegexOption.IGNORE_CASE)
    private val NOISE_BRACKET = Regex(
        """[\[【{(][^\[\]【】{}()]*(?:$NOISE_WORDS|$NOISE_CN)[^\[\]【】{}()]*[\]】})]""", RegexOption.IGNORE_CASE,
    )
    private val EMPTY_BRACKET = Regex("""\[\s*]|【\s*】|\{\s*\}|\(\s*\)""")
    private val TRAILING_NOISE = Regex(
        """(?<![A-Za-z0-9])(?:mp3|flac|wav|m4a|aac|wma|lrc|\d{3}\s*k(?:bps)?|无损音质|无损|高品质|官方版|官方mv|完整版|歌词版|动态歌词)[\s_\-+&|]*$""",
        RegexOption.IGNORE_CASE,
    )
    // "01 - ", "01.", "07 " are track numbers; a lone digit needs a separator and a space ("7 Rings" stays).
    private val TRACK_NUMBER = Regex("""^\d{2,3}\s*[._)\-]\s*|^\d\s*[._)\-]\s+|^0\d\s+""")
    private val BOOK_TITLE = Regex("""《([^《》]+)》""")
    // "电视剧《水浒传》主题曲": the quoted name is a show, not the song.
    private val SHOW = Regex("""(?:电视剧|電視劇|电影|電影|动画|动漫|游戏|综艺)?《[^《》]*》\s*(?:的)?(?:主题曲|主題曲|片头曲|片尾曲|插曲|原声带?)""")
    private val LEADING_BRACKET = Regex("""^[\[【]([^\[\]【】]+)[\]】]\s*(.+)$""")
    // A hyphen without spaces splits only next to a CJK character ("Spider-Man" stays).
    private val SEPARATOR = Regex(
        """\s+[-–—~|]+\s+|\s*[_–—|]+\s*|(?<=[\u3040-\u30ff\u3400-\u9fff\uac00-\ud7af])\s*-\s*|\s*-\s*(?=[\u3040-\u30ff\u3400-\u9fff\uac00-\ud7af])""",
    )
    private val BRACKETS = Regex("""[(\[{（【《][^)\]}）】》]*[)\]}）】》]""")
    private val PUNCTUATION = Regex("""[\p{P}\p{S}\s]+""")
    private val ARTIST_SPLIT = Regex("""\s*[/、,，&;；＋+]\s*|\s+feat\.?\s+|\s+and\s+""", RegexOption.IGNORE_CASE)
    private const val EDGES = " -_–—|~+&.·"

    private fun nfkc(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)

    /** The name without extension, track number, web addresses and format / quality marks. */
    fun clean(name: String): String {
        var t = nfkc(name).trim().replace(EXTENSION, "")
            .replace(NOISE_BRACKET, " ").replace(WEBSITE, " ").replace(EMPTY_BRACKET, " ").trim()
        while (true) {
            val next = t.replace(TRAILING_NOISE, "").trim { it in EDGES }
            if (next.isEmpty() || next == t) break
            t = next
        }
        return t.replace(TRACK_NUMBER, "").replace(Regex("""\s{2,}"""), " ").trim()
    }

    /** The readings of [title] / [artist] (the song's tag), the most likely first. */
    fun parse(title: String, artist: String?): List<Guess> {
        var known = nfkc(artist.orEmpty()).trim()
        if (known.equals("<unknown>", ignoreCase = true)) known = ""
        var name = clean(title)
        name = name.replace(SHOW, " ").trim { it in EDGES }.ifEmpty { name }
        val guesses = mutableListOf<Guess>()

        val book = BOOK_TITLE.find(name)
        if (book != null) {
            val inner = book.groupValues[1].trim()
            val before = name.substring(0, book.range.first).trim { it in EDGES }
            val after = name.substring(book.range.last + 1).trim { it in EDGES }
            val outside = before.ifEmpty { after }
            if (SEPARATOR.containsMatchIn(outside)) {
                // "周杰伦 - 晴天《叶惠美》": the quoted name is the album.
                name = name.removeRange(book.range).trim { it in EDGES }
            } else {
                guesses += Guess(inner, known.ifEmpty { outside })
            }
        }

        if (guesses.isEmpty()) {
            LEADING_BRACKET.find(name)?.let {
                val (head, rest) = it.destructured
                guesses += Guess(rest.trim(), known.ifEmpty { head.trim() })
            }
            val separator = SEPARATOR.find(name)
            val left = separator?.let { name.substring(0, it.range.first).trim() }.orEmpty()
            val right = separator?.let { name.substring(it.range.last + 1).trim() }.orEmpty()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                val mine = artistTokens(known)
                when {
                    known.isEmpty() -> {
                        guesses += Guess(right, left)
                        guesses += Guess(left, right)
                    }
                    norm(left) in mine -> guesses += Guess(right, known)
                    norm(right) in mine -> guesses += Guess(left, known)
                    else -> {
                        guesses += Guess(name, known)
                        guesses += Guess(right, left)
                        guesses += Guess(left, right)
                    }
                }
            }
            guesses += Guess(name, known)
        }
        return guesses.filter { norm(it.title).isNotEmpty() }.distinct()
    }

    /** What to ask the music sources, in order, until one of them has a match. */
    fun queries(guesses: List<Guess>): List<String> {
        val first = guesses.firstOrNull() ?: return emptyList()
        return (listOf("${first.title} ${first.artist}", first.title) + guesses.drop(1).map { "${it.title} ${it.artist}" })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(4)
    }

    private fun norm(text: String?): String {
        val folded = nfkc(text.orEmpty()).lowercase(Locale.ROOT)
        val stripped = folded.replace(BRACKETS, "").replace(PUNCTUATION, "")
        // A title that is nothing but a bracket keeps its letters.
        return stripped.ifEmpty { folded.replace(PUNCTUATION, "") }
    }

    private fun artistTokens(artist: String?): List<String> =
        artist.orEmpty().split(ARTIST_SPLIT).map { norm(it) }.filter { it.isNotEmpty() }

    private fun close(a: String, b: String): Boolean =
        a == b || (minOf(a.length, b.length) >= 2 && (a.contains(b) || b.contains(a)))

    /** 0..1: the best score of a source's song over all readings (title must match; artist and length refine). */
    fun score(guesses: List<Guess>, songTitle: String, songArtist: String?, songMs: Long, durationMs: Long): Double =
        guesses.maxOfOrNull { score(it, songTitle, songArtist, songMs, durationMs) } ?: 0.0

    private fun score(guess: Guess, songTitle: String, songArtist: String?, songMs: Long, durationMs: Long): Double {
        val wanted = norm(guess.title)
        val found = norm(songTitle)
        if (wanted.isEmpty() || found.isEmpty()) return 0.0
        val mine = artistTokens(guess.artist)
        val theirs = artistTokens(songArtist)
        // "周传雄 黄昏" / "黄昏周传雄": the name is exactly this song's artist and title.
        val joined = theirs.joinToString("")
        val both = joined.isNotEmpty() && (wanted == joined + found || wanted == found + joined)
        val titleScore = when {
            both || wanted == found -> 1.0
            close(wanted, found) && minOf(wanted.length, found.length).toDouble() / maxOf(wanted.length, found.length) >= 0.5 -> 0.8
            else -> return 0.0
        }
        val artistScore = when {
            both -> 1.0
            mine.isEmpty() || theirs.isEmpty() -> 0.5
            mine.any { m -> theirs.any { close(m, it) } } -> 1.0
            else -> 0.0
        }
        val durationScore = if (durationMs > 0 && songMs > 0) {
            val diff = kotlin.math.abs(durationMs - songMs)
            when {
                diff <= 3_000 -> 1.0
                diff <= 8_000 -> 0.6
                diff <= 15_000 -> 0.3
                else -> 0.0
            }
        } else {
            0.5
        }
        return 0.55 * titleScore + 0.25 * artistScore + 0.20 * durationScore
    }
}
