package com.rosenii.player.network

/**
 * The fields the trust dialog shows, read from a DER X.509 certificate. iOS has no API for the issuer or the validity
 * period. Nothing here validates anything: trust is decided by the fingerprint the user accepted.
 */
class CertificateFields(val subject: String, val issuer: String, val notAfterMs: Long, val selfSigned: Boolean)

private class Der(val bytes: ByteArray, var pos: Int, val end: Int) {
    class Node(val tag: Int, val start: Int, val end: Int)

    fun hasNext() = pos < end

    fun next(): Node {
        val tag = bytes[pos++].toInt() and 0xff
        var length = bytes[pos++].toInt() and 0xff
        if (length >= 0x80) {
            val count = length and 0x7f
            require(count in 1..3)
            length = 0
            repeat(count) { length = (length shl 8) or (bytes[pos++].toInt() and 0xff) }
        }
        val start = pos
        require(length <= end - start)
        pos = start + length
        return Node(tag, start, pos)
    }

    fun into(node: Node) = Der(bytes, node.start, node.end)
}

private val nameLabels = mapOf("550403" to "CN", "55040a" to "O", "55040b" to "OU", "550406" to "C", "550407" to "L", "550408" to "ST")

/** Most specific attribute first, as Android shows it ("CN=…,O=…"). */
private fun name(der: Der, node: Der.Node): String {
    val parts = ArrayList<String>()
    val sets = der.into(node)
    while (sets.hasNext()) {
        val attributes = der.into(sets.next())
        while (attributes.hasNext()) {
            val pair = der.into(attributes.next())
            val oid = pair.next()
            val value = pair.next()
            val key = (oid.start until oid.end).joinToString("") { (der.bytes[it].toInt() and 0xff).toString(16).padStart(2, '0') }
            val label = nameLabels[key] ?: continue
            // 0x1e is BMPString (UTF-16 big endian); the other string types are ASCII or UTF-8.
            val text = if (value.tag == 0x1e) {
                (value.start until value.end - 1 step 2).map {
                    (((der.bytes[it].toInt() and 0xff) shl 8) or (der.bytes[it + 1].toInt() and 0xff)).toChar()
                }.toCharArray().concatToString()
            } else {
                der.bytes.decodeToString(value.start, value.end)
            }
            parts.add("$label=$text")
        }
    }
    return parts.asReversed().joinToString(",")
}

/** UTCTime (YYMMDDHHMMSSZ) or GeneralizedTime (YYYYMMDDHHMMSSZ) as epoch milliseconds. */
private fun time(der: Der, node: Der.Node): Long {
    val text = der.bytes.decodeToString(node.start, node.end)
    val utc = node.tag == 0x17
    val yearDigits = if (utc) 2 else 4
    var year = text.substring(0, yearDigits).toInt()
    if (utc) year += if (year < 50) 2000 else 1900
    fun two(index: Int) = text.substring(yearDigits + index * 2, yearDigits + index * 2 + 2).toInt()
    val month = two(0)
    // Days since 1970-01-01 in the proleptic Gregorian calendar, counting years from March.
    val y = (if (month <= 2) year - 1 else year).toLong()
    val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + two(1) - 1
    val days = y * 365 + y / 4 - y / 100 + y / 400 + dayOfYear - 719468
    return (((days * 24 + two(2)) * 60 + two(3)) * 60 + two(4)) * 1000
}

/** Null when [bytes] is not a certificate this can read. */
fun parseCertificateFields(bytes: ByteArray): CertificateFields? = runCatching {
    val outer = Der(bytes, 0, bytes.size)
    val certificate = outer.into(outer.next())
    val tbs = certificate.into(certificate.next())
    // [0] version is optional; then serial number and signature algorithm.
    if (tbs.next().tag == 0xa0) tbs.next()
    tbs.next()
    val issuer = tbs.next()
    val validity = tbs.into(tbs.next())
    validity.next()
    val notAfter = time(validity, validity.next())
    val subject = tbs.next()
    CertificateFields(
        subject = name(tbs, subject),
        issuer = name(tbs, issuer),
        notAfterMs = notAfter,
        selfSigned = bytes.copyOfRange(issuer.start, issuer.end).contentEquals(bytes.copyOfRange(subject.start, subject.end)),
    )
}.getOrNull()
