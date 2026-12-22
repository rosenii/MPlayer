package com.rosenii.player.network

/** One `<response>` of a PROPFIND answer. */
data class WebDavResource(
    val href: String,
    val displayName: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val contentType: String?,
    val isCollection: Boolean,
) {
    /** Percent-decoded path of [href], without origin, query or outer slashes. */
    val path: String
        get() {
            val noOrigin = if ("://" in href) href.substringAfter("://").substringAfter('/', "") else href
            return decode(noOrigin.substringBefore('?').substringBefore('#')).trim('/')
        }

    private fun decode(text: String): String {
        val bytes = text.encodeToByteArray()
        val out = ByteArray(bytes.size)
        var i = 0
        var n = 0
        while (i < bytes.size) {
            val hex = if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                text(bytes, i + 1).toIntOrNull(16)
            } else {
                null
            }
            out[n++] = hex?.toByte() ?: bytes[i]
            i += if (hex != null) 3 else 1
        }
        return out.decodeToString(0, n)
    }

    private fun text(bytes: ByteArray, from: Int): String = bytes.decodeToString(from, from + 2)
}

/** A child of the listed directory; [name] is its last path segment, decoded. */
data class WebDavChild(val name: String, val resource: WebDavResource)

/** WebDAV request body and response parsing shared by all platforms; the HTTP calls stay with each platform. */
object WebDavListing {
    const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:getcontentlength/><d:getlastmodified/><d:getcontenttype/><d:resourcetype/></d:prop></d:propfind>"""

    private val TOKEN = Regex(
        """<!\[CDATA\[([\s\S]*?)]]>|<!--[\s\S]*?-->|<[?!][^>]*>|<(/?)([^\s/>]+)[^>]*?(/?)>|([^<]+)""",
    )
    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** Accepts dav(s):// and webdav(s):// spellings; an address without a scheme gets [defaultScheme]. */
    fun normalizeAddress(address: String, defaultScheme: String): String {
        val text = address.trim()
        val scheme = text.substringBefore("://", "").lowercase()
        val rest = text.substringAfter("://")
        return when (scheme) {
            "webdavs", "davs" -> "https://$rest"
            "webdav", "dav" -> "http://$rest"
            "" -> "$defaultScheme://$text"
            else -> text
        }
    }

    /** Null when [status] is a successful PROPFIND answer. */
    fun propfindError(status: Int): RemoteException? {
        val reason = when (status) {
            200, 207 -> return null
            401 -> RemoteException.Reason.Unauthorized
            403 -> RemoteException.Reason.Forbidden
            404 -> RemoteException.Reason.NotFound
            else -> RemoteException.Reason.Server
        }
        return RemoteException(reason, "WebDAV HTTP $status")
    }

    /**
     * Entries of a Depth: 1 answer without the directory itself and hidden entries.
     * [selfPath] is the listed directory's decoded path without outer slashes.
     */
    fun children(xml: String, selfPath: String): List<WebDavChild> = parse(xml).mapIndexedNotNull { index, item ->
        val name = item.path.substringAfterLast('/').ifBlank { item.displayName }
        val isSelf = item.path == selfPath ||
            (index == 0 && item.isCollection && item.path.substringAfterLast('/') == selfPath.substringAfterLast('/'))
        if (isSelf || name.isBlank() || name.startsWith(".")) null else WebDavChild(name, item)
    }

    /** Throws [RemoteException] when [xml] is not a multistatus document. */
    fun parse(xml: String): List<WebDavResource> {
        val result = ArrayList<WebDavResource>()
        val fields = HashMap<String, String>()
        val text = StringBuilder()
        var collection = false
        var multistatus = false
        for (match in TOKEN.findAll(xml)) {
            val (cdata, closing, tag, selfClosing, plain) = match.destructured
            if (tag.isEmpty()) {
                text.append(cdata).append(unescape(plain))
                continue
            }
            val name = tag.substringAfter(':').lowercase()
            if (closing.isEmpty()) {
                text.clear()
                when (name) {
                    "multistatus" -> multistatus = true
                    "response" -> {
                        fields.clear()
                        collection = false
                    }
                    "collection" -> collection = true
                }
                if (selfClosing.isEmpty()) continue
            }
            val value = text.toString().trim()
            text.clear()
            if (name == "response") {
                result += WebDavResource(
                    href = fields["href"].orEmpty(),
                    displayName = fields["displayname"].orEmpty(),
                    sizeBytes = fields["getcontentlength"]?.toLongOrNull() ?: 0L,
                    modifiedMs = parseDate(fields["getlastmodified"].orEmpty()),
                    contentType = fields["getcontenttype"],
                    isCollection = collection,
                )
            } else if (value.isNotEmpty() && name !in fields) {
                fields[name] = value
            }
        }
        if (!multistatus) throw RemoteException(RemoteException.Reason.InvalidResponse)
        return result
    }

    private fun unescape(text: String): String = ENTITY.replace(text) { m ->
        val e = m.groupValues[1]
        when {
            e == "amp" -> "&"
            e == "lt" -> "<"
            e == "gt" -> ">"
            e == "quot" -> "\""
            e == "apos" -> "'"
            else -> {
                val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                when {
                    code == null || code > 0x10FFFF -> m.value
                    code < 0x10000 -> code.toChar().toString()
                    else -> charArrayOf(
                        (0xD800 + ((code - 0x10000) shr 10)).toChar(),
                        (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar(),
                    ).concatToString()
                }
            }
        }
    }

    /** RFC 1123, RFC 850 or ISO 8601 in GMT, as epoch milliseconds; 0 when unreadable. */
    fun parseDate(text: String): Long {
        val iso = Regex("""(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)""").find(text)
        if (iso != null) {
            val v = iso.groupValues.drop(1).map { it.toInt() }
            return millis(v[0], v[1], v[2], v[3], v[4], v[5])
        }
        val m = Regex("""(\d{1,2})[ -]([A-Za-z]{3})[ -](\d{2,4}) (\d\d):(\d\d):(\d\d)""").find(text) ?: return 0L
        val (day, mon, year, h, min, s) = m.destructured
        val month = MONTHS.indexOf(mon.lowercase()) + 1
        if (month == 0) return 0L
        val y = year.toInt().let { if (year.length == 2) (if (it < 70) 2000 + it else 1900 + it) else it }
        return millis(y, month, day.toInt(), h.toInt(), min.toInt(), s.toInt())
    }

    private fun millis(year: Int, month: Int, day: Int, h: Int, min: Int, s: Int): Long {
        val y = if (month <= 2) year - 1 else year
        val era = y / 400
        val yoe = y - era * 400
        val doy = (153 * ((month + 9) % 12) + 2) / 5 + day - 1
        val days = era * 146097L + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
        return (days * 86400 + h * 3600 + min * 60 + s) * 1000
    }
}
