package com.rosenii.player.ui

/** One lyric / subtitle line with the time range it is on screen. */
data class TimedTextLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Parses the text formats MPlayer reads from files next to a song or video: LRC lyrics (with multiple time tags
 * and an optional `[offset:]`), SRT and WebVTT subtitles. Plain Kotlin, so Android and iOS share the same rules.
 */
object TimedText {
    private val lrcTime = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val lrcOffset = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val srtTime = Regex("""(?:(\d{1,3}):)?(\d{1,2}):(\d{1,2})[,.](\d{1,3})\s*-->\s*(?:(\d{1,3}):)?(\d{1,2}):(\d{1,2})[,.](\d{1,3})""")

    fun parse(raw: String): List<TimedTextLine> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = if (srtTime.containsMatchIn(text)) parseSrt(text) else parseLrc(text)
        return lines.filter { it.text.isNotBlank() }.sortedBy { it.startMs }
    }

    private fun parseLrc(text: String): List<TimedTextLine> {
        val offset = lrcOffset.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val merged = LinkedHashMap<Long, StringBuilder>()
        for (line in text.lines()) {
            val times = lrcTime.findAll(line).toList()
            if (times.isEmpty()) continue
            val content = lrcTime.replace(line, "").trim()
            if (content.isEmpty()) continue
            for (match in times) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val frac = match.groupValues[3].let { value ->
                    when (value.length) {
                        0 -> 0L
                        1 -> (value.toLongOrNull() ?: 0L) * 100L
                        2 -> (value.toLongOrNull() ?: 0L) * 10L
                        else -> value.take(3).toLongOrNull() ?: 0L
                    }
                }
                val at = (min * 60_000L + sec * 1_000L + frac - offset).coerceAtLeast(0L)
                val builder = merged.getOrPut(at) { StringBuilder() }
                if (builder.isNotEmpty()) builder.append('\n')
                builder.append(content)
            }
        }
        val starts = merged.keys.sorted()
        return starts.mapIndexed { i, start ->
            val next = starts.getOrNull(i + 1) ?: (start + 6_000L)
            TimedTextLine(start, next, merged.getValue(start).toString())
        }
    }

    private fun parseSrt(text: String): List<TimedTextLine> {
        val result = ArrayList<TimedTextLine>()
        var currentStart = -1L
        var currentEnd = -1L
        val body = StringBuilder()
        fun flush() {
            if (currentStart >= 0L) {
                val content = body.toString().trim()
                if (content.isNotEmpty()) result += TimedTextLine(currentStart, currentEnd.coerceAtLeast(currentStart + 500L), content)
            }
            currentStart = -1L
            currentEnd = -1L
            body.clear()
        }
        for (raw in text.lines()) {
            val line = raw.trimEnd()
            if (line.isBlank()) {
                flush()
                continue
            }
            val match = srtTime.find(line)
            if (match != null) {
                flush()
                currentStart = timeMs(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
                currentEnd = timeMs(match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8])
            } else if (currentStart >= 0L) {
                if (body.isNotEmpty()) body.append('\n')
                body.append(line)
            }
        }
        flush()
        return result
    }

    private fun timeMs(h: String?, m: String, s: String, frac: String): Long {
        val millis = when (frac.length) {
            0 -> 0L
            1 -> (frac.toLongOrNull() ?: 0L) * 100L
            2 -> (frac.toLongOrNull() ?: 0L) * 10L
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return (h?.toLongOrNull() ?: 0L) * 3_600_000L + (m.toLongOrNull() ?: 0L) * 60_000L +
            (s.toLongOrNull() ?: 0L) * 1_000L + millis
    }

    /** The line active at [positionMs], or -1 before the first one. */
    fun indexAt(lines: List<TimedTextLine>, positionMs: Long): Int {
        var found = -1
        for (i in lines.indices) {
            if (lines[i].startMs <= positionMs) found = i else break
        }
        return found
    }

    /** What the subtitle overlay shows at [positionMs]; null between lines and before the first one. */
    fun active(lines: List<TimedTextLine>, positionMs: Long): String? {
        val i = indexAt(lines, positionMs)
        if (i < 0) return null
        val line = lines[i]
        return line.text.takeIf { positionMs <= line.endMs }
    }
}
