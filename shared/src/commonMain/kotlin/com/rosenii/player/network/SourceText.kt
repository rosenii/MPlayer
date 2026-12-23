package com.rosenii.player.network

/** Text helpers the information sources share: URL coding and resolving, HTML clean-up and request headers. */

private const val HEX = "0123456789ABCDEF"

/** The `application/x-www-form-urlencoded` form, byte for byte what `java.net.URLEncoder` writes (space is `+`). */
fun formEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val n = byte.toInt() and 255
        val c = n.toChar()
        when {
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".-*_" -> append(c)
            c == ' ' -> append('+')
            else -> append('%').append(HEX[n shr 4]).append(HEX[n and 15])
        }
    }
}

/** The reverse of [formEncode]; a `%` that is not followed by two hex digits throws. */
fun formDecode(text: String): String {
    val out = ArrayList<Byte>(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '+' -> {
                out.add(' '.code.toByte())
                i++
            }

            c == '%' -> {
                require(i + 2 < text.length) { "Incomplete escape" }
                out.add(text.substring(i + 1, i + 3).toInt(16).toByte())
                i += 3
            }

            else -> {
                val end = if (c.isHighSurrogate() && i + 1 < text.length) i + 2 else i + 1
                text.substring(i, end).encodeToByteArray().forEach { out.add(it) }
                i = end
            }
        }
    }
    return out.toByteArray().decodeToString()
}

private val HTTP_URL = Regex("^(https?)://([^/?#]*)([^?#]*)(\\?[^#]*)?(#.*)?$", RegexOption.IGNORE_CASE)

/** The host of an http(s) address in lower case, without user info or port; null for anything else. */
fun urlHost(url: String): String? {
    val authority = HTTP_URL.find(url.trim())?.groupValues?.get(2)?.substringAfterLast('@') ?: return null
    val host = if (authority.startsWith('[')) authority.substringAfter('[').substringBefore(']') else authority.substringBefore(':')
    return host.lowercase().takeIf { it.isNotEmpty() && it.none { c -> c.isWhitespace() } }
}

fun isHttpUrl(url: String): Boolean = urlHost(url) != null

/** [ref] against the address [base] (RFC 3986 §5); null when [base] is not an http(s) address. */
fun resolveUrl(base: String, ref: String): String? {
    val from = HTTP_URL.find(base.trim()) ?: return null
    if (urlHost(base) == null) return null
    val r = ref.trim()
    if (r.isEmpty()) return base.substringBefore('#')
    if (Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(r)) return r.takeIf(::isHttpUrl)
    val scheme = from.groupValues[1].lowercase()
    if (r.startsWith("//")) return "$scheme:$r"
    val origin = "$scheme://${from.groupValues[2]}"
    val basePath = from.groupValues[3].ifEmpty { "/" }
    val baseQuery = from.groupValues[4]
    if (r.startsWith("#")) return origin + basePath + baseQuery + r
    if (r.startsWith("?")) return origin + basePath + r
    val cut = r.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) r.length else it }
    val path = r.substring(0, cut)
    val merged = if (path.startsWith("/")) path else basePath.substringBeforeLast('/') + "/" + path
    return origin + removeDotSegments(merged) + r.substring(cut)
}

private fun removeDotSegments(path: String): String {
    val parts = path.removePrefix("/").split('/')
    val out = ArrayList<String>()
    parts.forEachIndexed { index, part ->
        val last = index == parts.lastIndex
        when (part) {
            "." -> if (last) out.add("")
            ".." -> {
                if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                if (last) out.add("")
            }

            else -> out.add(part)
        }
    }
    return "/" + out.joinToString("/")
}

/** [url] with each parameter of [params] set (replacing one of the same name); null when it is not http(s). */
fun withQuery(url: String, params: List<Pair<String, String>>): String? {
    val match = HTTP_URL.find(url.trim()) ?: return null
    if (urlHost(url) == null) return null
    val names = params.mapTo(HashSet()) { it.first }
    val kept = match.groupValues[4].removePrefix("?").split('&')
        .filter { it.isNotEmpty() && it.substringBefore('=') !in names }
    val added = params.map { (name, value) -> "${percentEncodeQuery(name)}=${percentEncodeQuery(value)}" }
    val path = match.groupValues[3].ifEmpty { "/" }
    return "${match.groupValues[1].lowercase()}://${match.groupValues[2]}$path?" + (kept + added).joinToString("&")
}

private fun percentEncodeQuery(value: String): String = formEncode(value).replace("+", "%20")

private val HTML_BREAK = Regex("<\\s*br\\s*/?\\s*>", RegexOption.IGNORE_CASE)
private val HTML_BLOCK = Regex("<\\s*/?\\s*(p|div|li|ul|ol|h[1-6]|blockquote)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val HTML_TAG = Regex("<[^<>]*>")
private val ENTITY = Regex("&(#[xX]?[0-9A-Fa-f]+|[A-Za-z]+);")
private val ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "ensp" to " ",
    "emsp" to " ", "middot" to "·", "hellip" to "…", "mdash" to "—", "ndash" to "–", "lsquo" to "‘",
    "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "times" to "×", "copy" to "©",
)

fun decodeEntities(text: String): String = ENTITY.replace(text) { match ->
    val body = match.groupValues[1]
    if (body.startsWith("#")) {
        val hex = body.length > 1 && (body[1] == 'x' || body[1] == 'X')
        val code = body.substring(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
        when {
            code == null || code <= 0 || code > 0x10FFFF -> match.value
            code < 0x10000 -> code.toChar().toString()
            else -> {
                val v = code - 0x10000
                charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
            }
        }
    } else {
        ENTITIES[body] ?: match.value
    }
}

/** Descriptions come with HTML tags and entities: the plain text of them. */
fun htmlToText(html: String): String {
    if (html.isBlank()) return ""
    var text = html.replace(Regex("[ \\t\\r\\n]+"), " ")
    text = HTML_BREAK.replace(text, "\n")
    text = HTML_BLOCK.replace(text, "\n\n")
    text = HTML_TAG.replace(text, "")
    return decodeEntities(text)
        .replace(Regex("[ \\t]*\\n[ \\t]*"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

/** Headers the HTTP stack owns; a subscription must not set them. */
private val FORBIDDEN_HEADERS = setOf("host", "content-length", "transfer-encoding", "connection", "range", "accept-encoding")
private val HEADER_NAME = Regex("[A-Za-z0-9_-]+")

/** Drops header names / values an HTTP client would reject and the ones it owns. */
fun cleanHeaders(headers: Map<String, String>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for ((name, value) in headers) {
        val n = name.trim()
        val v = value.trim()
        if (n.isEmpty() || !HEADER_NAME.matches(n) || n.lowercase() in FORBIDDEN_HEADERS) continue
        if (v.any { it == '\r' || it == '\n' || it == '\u0000' }) continue
        out[n] = v
    }
    return out
}
