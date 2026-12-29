package com.rosenii.player.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopCastTest {
    private fun folder() = File.createTempFile("mplayer-test", "").apply { delete(); mkdirs(); deleteOnExit() }

    @Test
    fun byteRanges() {
        assertEquals(0L..9L, byteSpan(null, 10))
        assertEquals(4L..9L, byteSpan("bytes=4-", 10))
        assertEquals(7L..9L, byteSpan("bytes=-3", 10))
        assertNull(byteSpan("bytes=10-", 10))
    }

    @Test
    fun serverSendsTheAskedRangeOnlyForItsToken() {
        val dir = folder()
        val data = ByteArray(1000) { it.toByte() }
        val file = File(dir, "a.mp4").apply { writeBytes(data) }
        val server = DesktopCastServer()
        try {
            val link = server.publishFile(InetAddress.getByName("127.0.0.1"), file, "video/mp4")
            fun open(address: String) = URI(address).toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            val part = open(link).apply { setRequestProperty("Range", "bytes=100-199") }
            assertEquals(206, part.responseCode)
            assertContentEquals(data.copyOfRange(100, 200), part.inputStream.use { it.readBytes() })
            assertEquals(404, open(link.replace(Regex("/[0-9a-f]{32}/"), "/other/")).responseCode)
        } finally {
            server.stop()
            dir.deleteRecursively()
        }
    }

    @Test
    fun downloadsNeverReplaceAndLeaveNothingBehind() {
        val dir = folder()
        try {
            assertEquals("song.mp3", saveStream(dir, "song", "mp3", byteArrayOf(1).inputStream()).name)
            assertEquals("song (2).mp3", saveStream(dir, "song", "mp3", byteArrayOf(2).inputStream()).name)
            assertFailsWith<java.io.IOException> { saveStream(dir, "cut", "mp3", byteArrayOf(1).inputStream(), 9) }
            assertEquals(2, dir.list()!!.size)
            assertEquals("_CON", windowsFileName("CON"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun releaseTags() {
        assertTrue(isNewerVersion("v1.4.10", "1.4.9"))
        assertFalse(isNewerVersion("v1.4.5", "1.4.5"))
        assertFalse(isNewerVersion("nightly", "1.4.5"))
    }
}
