package com.rosenii.player.library

private const val MAX_FILES = 3000
private const val TRIM_EXTRA = 200
private const val MAX_LYRICS_BYTES = 2 * 1024 * 1024
private const val MAX_COVER_BYTES = 8 * 1024 * 1024

/** The one directory a [SongMetaCache] lives in; only file access is platform code. */
interface MetaFiles {
    fun read(name: String): ByteArray?
    /** Replaces the file as a whole, so a reader never sees half of it. */
    fun write(name: String, bytes: ByteArray)
    /** File names, least recently written first. */
    fun oldestFirst(): List<String>
    fun delete(name: String)
}

/** Lyrics and covers fetched from the network, kept under a hash of the song's key. */
class SongMetaCache(private val files: MetaFiles) {
    fun readLyrics(key: String): String? =
        readPickedLyrics(key) ?: read(sha1Hex(key) + ".lrc", MAX_LYRICS_BYTES)?.decodeToString()

    fun readCover(key: String): ByteArray? = readPickedCover(key) ?: read(sha1Hex(key) + ".jpg", MAX_COVER_BYTES)

    /** What the user fetched again by hand: it also replaces the song's own lyrics / cover. */
    fun readPickedLyrics(key: String): String? = read(sha1Hex(key) + ".pick.lrc", MAX_LYRICS_BYTES)?.decodeToString()

    fun readPickedCover(key: String): ByteArray? = read(sha1Hex(key) + ".pick.jpg", MAX_COVER_BYTES)

    fun writePickedLyrics(key: String, text: String) =
        write(sha1Hex(key) + ".pick.lrc", text.encodeToByteArray(), MAX_LYRICS_BYTES)

    fun writePickedCover(key: String, bytes: ByteArray) = write(sha1Hex(key) + ".pick.jpg", bytes, MAX_COVER_BYTES)

    /** The music source the song's stored data came from; fetching again goes on with the next one. */
    fun readSource(key: String): String? = read(sha1Hex(key) + ".src", 4096)?.decodeToString()

    fun writeSource(key: String, source: String) = write(sha1Hex(key) + ".src", source.encodeToByteArray(), 4096)

    fun writeLyrics(key: String, text: String) = write(sha1Hex(key) + ".lrc", text.encodeToByteArray(), MAX_LYRICS_BYTES)

    fun writeCover(key: String, bytes: ByteArray) = write(sha1Hex(key) + ".jpg", bytes, MAX_COVER_BYTES)

    private fun read(name: String, limit: Int): ByteArray? =
        runCatching { files.read(name)?.takeIf { it.size in 1..limit } }.getOrNull()

    private fun write(name: String, bytes: ByteArray, limit: Int) {
        if (bytes.size !in 1..limit) return
        // A full disk must not reach the player: the song is simply fetched again next time.
        runCatching {
            files.write(name, bytes)
            val all = files.oldestFirst()
            if (all.size > MAX_FILES) all.take(all.size - MAX_FILES + TRIM_EXTRA).forEach(files::delete)
        }
    }
}

/** SHA-1 as lower-case hex: the file names Android has always used. */
fun sha1Hex(text: String): String {
    val input = text.encodeToByteArray()
    val data = ByteArray((input.size + 8) / 64 * 64 + 64)
    input.copyInto(data)
    data[input.size] = 0x80.toByte()
    val bits = input.size.toLong() * 8
    for (i in 0 until 8) data[data.size - 1 - i] = (bits shr (8 * i)).toByte()
    val h = intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt())
    val w = IntArray(80)
    for (block in data.indices step 64) {
        for (i in 0 until 16) {
            var word = 0
            for (j in 0 until 4) word = (word shl 8) or (data[block + i * 4 + j].toInt() and 0xFF)
            w[i] = word
        }
        for (i in 16 until 80) w[i] = (w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]).rotateLeft(1)
        var a = h[0]
        var b = h[1]
        var c = h[2]
        var d = h[3]
        var e = h[4]
        for (i in 0 until 80) {
            val (f, k) = when {
                i < 20 -> ((b and c) or (b.inv() and d)) to 0x5A827999
                i < 40 -> (b xor c xor d) to 0x6ED9EBA1
                i < 60 -> ((b and c) or (b and d) or (c and d)) to 0x8F1BBCDC.toInt()
                else -> (b xor c xor d) to 0xCA62C1D6.toInt()
            }
            val next = a.rotateLeft(5) + f + e + k + w[i]
            e = d
            d = c
            c = b.rotateLeft(30)
            b = a
            a = next
        }
        h[0] += a
        h[1] += b
        h[2] += c
        h[3] += d
        h[4] += e
    }
    return h.joinToString("") { it.toUInt().toString(16).padStart(8, '0') }
}
