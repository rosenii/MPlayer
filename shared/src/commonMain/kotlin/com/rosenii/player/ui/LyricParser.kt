package com.rosenii.player.ui

// Turns lyrics text into [LyricsState.Ready]. Understood, detected from the text itself:
//  - plain text and standard LRC ([mm:ss.xx]line, several leading tags, [offset:]),
//  - enhanced LRC (<mm:ss.xx>word tags inside a line) and word-by-word LRC ([mm:ss.xx] tags between the words),
//  - YRC / QRC style lines ([lineStart,lineDuration] followed by (start,duration,0)word or word(start,duration)),
//  - TTML (Apple Music style: p / span timing, x-bg background vocals, x-translation / x-roman, agents),
//  - a second line with the same timestamp as translation / transliteration, and the plugin translation section.
// Nothing here throws: whatever cannot be read is skipped, and no usable line means null ("no lyrics").

/** Separates the main lyrics from a music plugin's translation inside one text. */
const val LYRIC_TRANSLATION_MARK = "[x-translation]"

private val TimeTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
private val OffsetTag = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
private val MetaTag = Regex("^\\[[A-Za-z#][^\\]]*:.*]$")

/** Either an enhanced `<mm:ss.xx>` tag or an inline `[mm:ss.xx]` tag between words. */
private val InlineTag = Regex("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>|\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
private val BackgroundLine = Regex("^\\[bg:\\s*(.*)]$", RegexOption.IGNORE_CASE)
private val VoicePrefix = Regex("^(?:(v\\d+)|([MFD]))\\s*:\\s*")
private val MsLineHead = Regex("^\\[(\\d+),(\\d+)](.*)$")
private val YrcTag = Regex("\\((\\d+),(\\d+),(-?\\d+)\\)")
private val QrcTag = Regex("\\((\\d+),(\\d+)\\)")

/** A translation sample further than this from every line is not attached to one. */
private const val TRANSLATION_MATCH_MS = 1_500L

/** How long a word sings when nothing says where it ends and the line goes on for longer. */
private const val UNKNOWN_END_MS = 1_200L

fun parseLyrics(source: String): LyricsState.Ready? = runCatching { parseLyricsOrThrow(source) }.getOrNull()

private fun parseLyricsOrThrow(source: String): LyricsState.Ready? {
    var text = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
    if (text.isEmpty()) return null
    // QQ's QRC arrives wrapped in XML: the lyrics are the LyricContent attribute.
    if (text.startsWith("<") && text.contains("LyricContent=\"")) {
        val inner = text.substringAfter("LyricContent=\"").substringBefore("\"")
        if (inner.isNotBlank()) text = unescapeXml(inner)
    }
    if (text.startsWith("<") && Regex("<tt[\\s>:]", RegexOption.IGNORE_CASE).containsMatchIn(text.take(2_000))) {
        return parseTtml(text)
    }
    // The plugin's translation (added by the Android plugin engine) rides behind a marker line.
    val markAt = text.indexOf(LYRIC_TRANSLATION_MARK)
    val main = if (markAt >= 0) text.substring(0, markAt) else text
    val extra = if (markAt >= 0) text.substring(markAt + LYRIC_TRANSLATION_MARK.length) else null
    val parsed = if (main.lineSequence().any { MsLineHead.matches(it.trim()) }) parseMsLines(main) else parseLrc(main)
    if (parsed == null || extra == null || !parsed.synced) return parsed
    val translation = parseLrc(extra)?.takeIf { it.synced } ?: return parsed
    return parsed.copy(lines = attachTranslation(parsed.lines, translation.lines))
}

// ---- Builders ---------------------------------------------------------------------------

private fun finishLines(lines: List<LyricLine>): List<LyricLine> {
    val sorted = lines.sortedBy { it.timeMs }
    return sorted.mapIndexed { index, line ->
        val nextStart = sorted.drop(index + 1).firstOrNull { it.timeMs > line.timeMs }?.timeMs
        val lastWordEnd = line.words.lastOrNull()?.endMs ?: 0L
        val end = when {
            line.endMs > line.timeMs -> line.endMs
            lastWordEnd > line.timeMs -> lastWordEnd
            nextStart != null -> nextStart
            else -> line.timeMs + 4_000L
        }
        // A word without a known end sings until the next one starts (the last until the line ends).
        val words = line.words.mapIndexed { i, word ->
            if (word.endMs > word.startMs) {
                word
            } else {
                // The last word of a line without an end tag does not sing on for the whole gap to the next line.
                val to = line.words.getOrNull(i + 1)?.startMs ?: minOf(end, word.startMs + UNKNOWN_END_MS)
                word.copy(endMs = maxOf(to, word.startMs + 1L))
            }
        }
        line.copy(
            endMs = end,
            words = words,
            background = line.background?.let { bg ->
                bg.copy(
                    endMs = if (bg.endMs > bg.timeMs) bg.endMs else end,
                    words = bg.words.mapIndexed { i, word ->
                        if (word.endMs > word.startMs) word else word.copy(endMs = maxOf(bg.words.getOrNull(i + 1)?.startMs ?: minOf(end, word.startMs + UNKNOWN_END_MS), word.startMs + 1L))
                    },
                )
            },
        )
    }
}

/** A line from words: its text is the words put together. Whitespace-only words are glued to the previous word. */
private fun lineOf(
    timeMs: Long,
    words: List<LyricWord>,
    endMs: Long = 0L,
    voice: Int = 0,
): LyricLine? {
    val merged = mergeBlankWords(words)
    val text = merged.joinToString("") { it.text }.trim()
    if (text.isEmpty()) return null
    return LyricLine(timeMs = timeMs, text = text, endMs = endMs, words = merged, voice = voice)
}

private fun mergeBlankWords(words: List<LyricWord>): List<LyricWord> {
    val out = ArrayList<LyricWord>(words.size)
    for (word in words) {
        if (word.text.isEmpty()) continue
        if (word.text.isBlank() && out.isNotEmpty()) {
            val last = out.removeAt(out.lastIndex)
            out += last.copy(text = last.text + word.text)
        } else if (word.text.isBlank()) {
            continue
        } else {
            out += word
        }
    }
    // Leading whitespace of the first word has no use.
    if (out.isNotEmpty()) out[0] = out[0].copy(text = out[0].text.trimStart())
    return out
}

private fun timeOf(minutes: String, seconds: String, fraction: String): Long? {
    val m = minutes.toLongOrNull() ?: return null
    val s = seconds.toLongOrNull() ?: return null
    val millis = when (fraction.length) {
        0 -> 0L
        1 -> fraction.toLongOrNull()?.times(100L) ?: 0L
        2 -> fraction.toLongOrNull()?.times(10L) ?: 0L
        else -> fraction.take(3).toLongOrNull() ?: 0L
    }
    return (m * 60L + s) * 1_000L + millis
}

// ---- LRC (plain, enhanced, word-by-word) ------------------------------------------------

private fun parseLrc(text: String): LyricsState.Ready? {
    val offset = OffsetTag.find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    val timed = mutableListOf<LyricLine>()
    val plain = mutableListOf<String>()
    for (raw in text.split('\n')) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        // Apple style background vocals: [bg: <00:01.00>ooh <00:01.50>].
        val bg = BackgroundLine.find(line)
        if (bg != null) {
            val owner = timed.lastOrNull() ?: continue
            val words = inlineWords(bg.groupValues[1].trim(), owner.timeMs + offset, offset)
            val bgLine = lineOf(words.firstOrNull()?.startMs ?: owner.timeMs, words)
            if (bgLine != null) timed[timed.lastIndex] = owner.copy(background = bgLine)
            continue
        }
        // Leading tags: [t1][t2]text repeats the line.
        val leading = mutableListOf<Long>()
        var position = 0
        while (true) {
            val tag = TimeTag.find(line, position)
            if (tag == null || tag.range.first != position) break
            leading += timeOf(tag.groupValues[1], tag.groupValues[2], tag.groupValues[3]) ?: break
            position = tag.range.last + 1
        }
        if (leading.isEmpty()) {
            if (!MetaTag.matches(line)) plain += line
            continue
        }
        var rest = line.substring(position).trim()
        var voice = 0
        VoicePrefix.find(rest)?.let { match ->
            voice = if (match.groupValues[1].isNotEmpty()) {
                if (match.groupValues[1].removePrefix("v").toIntOrNull() == 2) 1 else 0
            } else {
                if (match.groupValues[2] == "F") 1 else 0
            }
            rest = rest.substring(match.range.last + 1)
        }
        val firstStart = leading.first()
        val words = inlineWords(rest, firstStart, offset)
        val hasWords = words.size > 1 || (words.size == 1 && InlineTag.containsMatchIn(rest))
        for ((index, start) in leading.withIndex()) {
            val time = (start - offset).coerceAtLeast(0L)
            val built = if (hasWords) {
                val shift = start - firstStart
                lineOf(time, words.map { it.copy(startMs = it.startMs + shift, endMs = if (it.endMs > 0L) it.endMs + shift else 0L) }, voice = voice)
            } else {
                val body = rest.replace(InlineTag, "").trim()
                if (body.isEmpty()) null else LyricLine(time, body, voice = voice)
            }
            if (built != null) timed += built
            if (index == 0 && built == null) break
        }
    }
    if (timed.isNotEmpty()) {
        val lines = pairTranslations(finishLines(timed))
        return LyricsState.Ready(lines, true)
    }
    if (plain.isNotEmpty()) {
        return LyricsState.Ready(plain.map { LyricLine(0L, it) }, false)
    }
    return null
}

/**
 * The words of one line body. [lineStart] is where text before the first tag starts; times in tags are absolute,
 * [offset] is subtracted. A tag ends the word before it and starts the word after it.
 */
private fun inlineWords(body: String, lineStart: Long, offset: Long): List<LyricWord> {
    val words = mutableListOf<LyricWord>()
    var pending = (lineStart - offset).coerceAtLeast(0L)
    var last = 0
    fun flush(upTo: Int, endMs: Long) {
        if (upTo > last) {
            val piece = body.substring(last, upTo)
            if (piece.isNotEmpty()) words += LyricWord(pending, endMs, piece)
        }
    }
    for (tag in InlineTag.findAll(body)) {
        val enhanced = tag.groupValues[1].isNotEmpty()
        val time = (
            if (enhanced) timeOf(tag.groupValues[1], tag.groupValues[2], tag.groupValues[3])
            else timeOf(tag.groupValues[4], tag.groupValues[5], tag.groupValues[6])
            )?.minus(offset)?.coerceAtLeast(0L) ?: continue
        flush(tag.range.first, time)
        pending = time
        last = tag.range.last + 1
    }
    flush(body.length, 0L)
    return words
}

// ---- Translation / transliteration by line pairing -------------------------------------

private fun isLatinOnly(text: String): Boolean = text.all { it.code < 0x250 || !it.isLetter() }

private fun hasNonLatinLetters(text: String): Boolean = text.any { it.isLetter() && it.code >= 0x250 }

/**
 * Lyrics files often list the translation as a second line with the very same timestamp. Only done when most of
 * the lines are paired like that, so a song that merely repeats a timestamp once keeps its lines.
 */
private fun pairTranslations(lines: List<LyricLine>): List<LyricLine> {
    val groups = lines.groupBy { it.timeMs }
    if (groups.size < 2) return lines
    val paired = groups.values.count { it.size > 1 }
    if (paired * 100 < groups.size * 40) return lines
    val out = mutableListOf<LyricLine>()
    for ((_, group) in groups.entries.sortedBy { it.key }) {
        var main = group.first()
        for (extra in group.drop(1)) {
            if (extra.text == main.text) continue
            if (isLatinOnly(extra.text) && hasNonLatinLetters(main.text) && main.transliteration == null && group.size > 2) {
                main = main.copy(transliteration = extra.text)
            } else if (main.translation == null) {
                main = main.copy(translation = extra.text)
            } else if (main.transliteration == null) {
                main = main.copy(transliteration = extra.text)
            }
        }
        out += main
    }
    return out
}

/** Gives each line the text of the translation line closest to its start (within [TRANSLATION_MATCH_MS]). */
private fun attachTranslation(lines: List<LyricLine>, translation: List<LyricLine>): List<LyricLine> {
    if (translation.isEmpty()) return lines
    return lines.map { line ->
        val near = translation.minByOrNull { kotlin.math.abs(it.timeMs - line.timeMs) }
        if (near != null && kotlin.math.abs(near.timeMs - line.timeMs) <= TRANSLATION_MATCH_MS && near.text != line.text) {
            line.copy(translation = line.translation ?: near.text)
        } else {
            line
        }
    }
}

// ---- YRC / QRC style --------------------------------------------------------------------

/** `[start,duration](start,duration,0)word...` (YRC) or `[start,duration]word(start,duration)...` (QRC), all in ms. */
private fun parseMsLines(text: String): LyricsState.Ready? {
    val timed = mutableListOf<LyricLine>()
    for (raw in text.split('\n')) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("{")) continue
        val head = MsLineHead.find(line) ?: continue
        val start = head.groupValues[1].toLongOrNull() ?: continue
        val duration = head.groupValues[2].toLongOrNull() ?: 0L
        val rest = head.groupValues[3]
        val yrc = YrcTag.findAll(rest).toList()
        val words = mutableListOf<LyricWord>()
        if (yrc.isNotEmpty()) {
            for ((i, tag) in yrc.withIndex()) {
                val from = tag.range.last + 1
                val to = yrc.getOrNull(i + 1)?.range?.first ?: rest.length
                val ws = tag.groupValues[1].toLongOrNull() ?: continue
                val wd = tag.groupValues[2].toLongOrNull() ?: 0L
                words += LyricWord(ws, ws + wd, rest.substring(from, to))
            }
        } else {
            val qrc = QrcTag.findAll(rest).toList()
            var from = 0
            for (tag in qrc) {
                val ws = tag.groupValues[1].toLongOrNull()
                val wd = tag.groupValues[2].toLongOrNull() ?: 0L
                if (ws != null) words += LyricWord(ws, ws + wd, rest.substring(from, tag.range.first))
                from = tag.range.last + 1
            }
            if (qrc.isEmpty() && rest.isNotBlank()) words += LyricWord(start, start + duration, rest)
        }
        val built = if (words.isNotEmpty()) {
            lineOf(start, words, start + duration)
        } else {
            rest.trim().takeIf { it.isNotEmpty() }?.let { LyricLine(start, it, endMs = start + duration) }
        }
        if (built != null) timed += built
    }
    if (timed.isEmpty()) return null
    return LyricsState.Ready(finishLines(timed), true)
}

// ---- TTML -------------------------------------------------------------------------------

private class XNode(val name: String, val attrs: Map<String, String>) {
    val children = mutableListOf<Any>() // XNode or String

    fun attr(vararg keys: String): String? = keys.firstNotNullOfOrNull { attrs[it]?.takeIf { v -> v.isNotEmpty() } }

    fun text(): String = buildString {
        for (child in children) {
            when (child) {
                is String -> append(child)
                is XNode -> if (child.name != "br") append(child.text()) else append(' ')
            }
        }
    }

    fun descendants(name: String, into: MutableList<XNode> = mutableListOf()): MutableList<XNode> {
        for (child in children) if (child is XNode) {
            if (child.name == name) into += child
            child.descendants(name, into)
        }
        return into
    }
}

private fun localName(name: String) = name.substringAfter(':')

private val XmlAttribute = Regex("\\s*([^\\s=/>]+)\\s*=\\s*(\"[^\"]*\"|'[^']*')")
private val XmlEntity = Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos);")

/**
 * A small non-validating XML reader for TTML, so that the parser needs no platform XML library.
 * Mismatched or unclosed tags throw, which [parseLyrics] turns into "no lyrics".
 */
private fun parseXml(text: String): XNode? {
    val stack = ArrayList<Pair<String, XNode>>()
    var root: XNode? = null
    var position = 0

    /** The index just past the next [end] at or after [position]. */
    fun after(end: String): Int {
        val at = text.indexOf(end, position)
        require(at >= 0) { "Unterminated XML" }
        return at + end.length
    }

    /** The '>' closing the tag opened at [position]; a '>' inside a quoted attribute does not count. */
    fun tagEnd(): Int {
        var quote: Char? = null
        for (i in position + 1 until text.length) {
            val c = text[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return i
            }
        }
        error("Unterminated XML tag")
    }

    fun addText(value: String) {
        val children = stack.lastOrNull()?.second?.children ?: return
        // Text split by a comment or CDATA section stays one piece.
        val last = children.lastOrNull()
        if (last is String) children[children.lastIndex] = last + value else children.add(value)
    }

    while (position < text.length) {
        if (text[position] != '<') {
            val next = text.indexOf('<', position).let { if (it < 0) text.length else it }
            addText(decodeEntities(text.substring(position, next)))
            position = next
        } else if (text.startsWith("<!--", position)) {
            position = after("-->")
        } else if (text.startsWith("<![CDATA[", position)) {
            val end = after("]]>")
            addText(text.substring(position + 9, end - 3))
            position = end
        } else if (text.startsWith("<?", position)) {
            position = after("?>")
        } else if (text.startsWith("<!", position)) {
            position = after(">")
        } else {
            val end = tagEnd()
            val tag = text.substring(position + 1, end)
            position = end + 1
            if (tag.startsWith("/")) {
                val name = tag.substring(1).trim()
                require(stack.isNotEmpty() && stack.last().first == name) { "Mismatched XML tag" }
                stack.removeAt(stack.lastIndex)
                continue
            }
            val selfClosing = tag.endsWith("/")
            val body = if (selfClosing) tag.dropLast(1) else tag
            val name = body.takeWhile { !it.isWhitespace() }
            require(name.isNotEmpty()) { "Empty XML tag" }
            val attrs = HashMap<String, String>()
            for (match in XmlAttribute.findAll(body.substring(name.length))) {
                val quoted = match.groupValues[2]
                attrs[match.groupValues[1]] = decodeEntities(quoted.substring(1, quoted.length - 1))
            }
            val node = XNode(localName(name).lowercase(), attrs)
            stack.lastOrNull()?.second?.children?.add(node)
            if (root == null) root = node
            if (!selfClosing) stack.add(name to node)
        }
    }
    require(stack.isEmpty()) { "Unclosed XML tag" }
    return root
}

private fun decodeEntities(value: String): String {
    if ('&' !in value) return value
    return XmlEntity.replace(value) { match ->
        val name = match.groupValues[1]
        when {
            name == "amp" -> "&"
            name == "lt" -> "<"
            name == "gt" -> ">"
            name == "quot" -> "\""
            name == "apos" -> "'"
            else -> {
                val code = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else name.drop(1).toIntOrNull()
                codePointText(code) ?: match.value
            }
        }
    }
}

private fun codePointText(code: Int?): String? = when {
    code == null || code < 0 || code > 0x10FFFF -> null
    code <= 0xFFFF -> code.toChar().toString()
    else -> charArrayOf(
        (0xD800 + ((code - 0x10000) shr 10)).toChar(),
        (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar(),
    ).concatToString()
}

/** TTML time expressions: 12.5s, 1200ms, 1:02.5, 00:01:02.500, 1m, 1h. */
private fun ttmlTime(value: String?): Long? {
    val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    Regex("^(\\d+(?:\\.\\d+)?)(ms|h|m|s)$").find(v)?.let { m ->
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        val factor = when (m.groupValues[2]) {
            "ms" -> 1.0
            "s" -> 1_000.0
            "m" -> 60_000.0
            else -> 3_600_000.0
        }
        return (n * factor).toLong()
    }
    val parts = v.split(':')
    if (parts.size > 3) return null
    var total = 0.0
    for (part in parts) total = total * 60.0 + (part.toDoubleOrNull() ?: return null)
    return (total * 1_000.0).toLong()
}

private class TtmlCollector(val parentStart: Long) {
    val words = mutableListOf<LyricWord>()
    var translation: String? = null
    var roman: String? = null
    var background: MutableList<LyricWord>? = null
}

private fun ttmlWalk(node: XNode, into: TtmlCollector, relative: Boolean, inBackground: Boolean) {
    for (child in node.children) {
        when (child) {
            is String -> {
                val target = if (inBackground) into.background!! else into.words
                if (child.isBlank()) {
                    // A space between two timed spans separates the words.
                    if (target.isNotEmpty() && !target.last().text.endsWith(" ") && child.isNotEmpty()) {
                        target[target.lastIndex] = target.last().copy(text = target.last().text + " ")
                    }
                } else if (!inBackground && node.name == "p") {
                    // Line-timed TTML: text straight in the p, without spans.
                    target += LyricWord(0L, 0L, child.replace(Regex("\\s+"), " "))
                }
            }
            is XNode -> {
                if (child.name == "br") continue
                if (child.name != "span") continue
                val role = child.attr("ttm:role", "role")
                when (role) {
                    "x-translation" -> into.translation = child.text().trim().ifEmpty { null }
                    "x-roman" -> into.roman = child.text().trim().ifEmpty { null }
                    "x-bg" -> {
                        if (into.background == null) into.background = mutableListOf()
                        ttmlWalk(child, into, relative, true)
                    }
                    else -> {
                        val nested = child.children.any { it is XNode && it.name == "span" }
                        if (nested) {
                            ttmlWalk(child, into, relative, inBackground)
                        } else {
                            val target = if (inBackground) into.background!! else into.words
                            val begin = ttmlTime(child.attr("begin"))
                            val end = ttmlTime(child.attr("end"))
                            val shift = if (relative) into.parentStart else 0L
                            target += LyricWord(
                                startMs = (begin ?: 0L) + shift,
                                endMs = if (end != null) end + shift else 0L,
                                text = child.text().replace(Regex("\\s+"), " "),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseTtml(text: String): LyricsState.Ready? {
    val root = parseXml(text) ?: return null
    // Apple's iTunesMetadata keeps translations / transliterations apart, keyed by the line's itunes:key.
    val translations = HashMap<String, String>()
    val romans = HashMap<String, String>()
    for (t in root.descendants("translation")) {
        for (entry in t.descendants("text")) {
            val key = entry.attr("for") ?: continue
            entry.text().trim().takeIf { it.isNotEmpty() }?.let { translations[key] = it }
        }
    }
    for (t in root.descendants("transliteration")) {
        for (entry in t.descendants("text")) {
            val key = entry.attr("for") ?: continue
            entry.text().replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }?.let { romans[key] = it }
        }
    }
    val body = root.descendants("body").firstOrNull() ?: root
    val agents = LinkedHashMap<String, Int>()
    val lines = mutableListOf<LyricLine>()
    for (p in body.descendants("p")) {
        val pBegin = ttmlTime(p.attr("begin"))
        val pEnd = ttmlTime(p.attr("end"))
        val collector = TtmlCollector(pBegin ?: 0L)
        // Span times are normally absolute; a first span that starts before its p means they are relative to it.
        val firstSpanBegin = p.descendants("span").firstNotNullOfOrNull { ttmlTime(it.attr("begin")) }
        val relative = pBegin != null && pBegin > 0L && firstSpanBegin != null && firstSpanBegin < pBegin
        ttmlWalk(p, collector, relative, false)
        val agent = p.attr("ttm:agent", "agent")
        val voice = if (agent == null) 0 else (agents.getOrPut(agent) { agents.size } % 2).let { if (agents.size > 1) it else 0 }
        val start = pBegin ?: collector.words.firstOrNull { it.startMs > 0L }?.startMs ?: 0L
        val timedWords = collector.words.map { if (it.startMs == 0L && it.endMs == 0L && pBegin != null) it.copy(startMs = pBegin) else it }
        val hasWordTimes = collector.words.any { it.endMs > 0L }
        val key = p.attr("itunes:key", "key")
        val base: LyricLine? = if (hasWordTimes) {
            lineOf(start, timedWords, pEnd ?: 0L, voice)
        } else {
            val plain = collector.words.joinToString("") { it.text }.trim()
            if (plain.isEmpty()) null else LyricLine(start, plain, endMs = pEnd ?: 0L, voice = voice)
        }
        val bgWords = collector.background
        val bgLine = bgWords?.takeIf { it.isNotEmpty() }?.let { list ->
            lineOf(list.firstOrNull { it.startMs > 0L }?.startMs ?: start, list)
        }
        var line = base
        if (line == null && bgLine != null) line = bgLine.copy(background = null)
        else if (line != null && bgLine != null) line = line.copy(background = bgLine)
        if (line == null) continue
        line = line.copy(
            translation = collector.translation ?: key?.let { translations[it] },
            transliteration = collector.roman ?: key?.let { romans[it] },
        )
        lines += line
    }
    if (lines.isEmpty()) return null
    return LyricsState.Ready(finishLines(lines), true)
}

private fun unescapeXml(text: String): String = text
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
    .replace("&#10;", "\n").replace("&#13;", "").replace("&amp;", "&")
