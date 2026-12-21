package com.rosenii.player

import com.rosenii.player.network.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Exercises the actual Native VM. No network, installed plugin, or credentials required. */
class MusicFreeSmokeTest {
    @Test
    fun asyncSearchAndResolve() = runBlocking {
        val script = """
            module.exports = {
              platform: 'fixture',
              search: async function(q, page, kind) {
                await new Promise(function(resolve) { setTimeout(resolve, 2); });
                if (env.os !== 'ios' || kind !== 'music' || page !== 1) throw Error('bad host');
                return {isEnd:true, data:[{id:42, title:q, token:Buffer.from('abc').toString('base64')}, {id:42}]};
              },
              getMediaSource: async function(song, quality) {
                if (song.token !== 'YWJj' || quality !== 'standard') throw Error('bad item');
                return {url:'https://example.invalid/audio.mp3'};
              }
            };
        """.trimIndent()
        val plugin = MusicPlugin("fixture", "")
        val entry = Subscription(1L, "fixture", script, plugins = listOf(plugin))
        val client = MusicFreeClient(IosMusicFree) { error("Fixture must stay offline") }
        val source = client.load(entry, plugin)
        val query = "中文 \"quoted\" \\ newline\nsecond"
        val page = client.search(source, query, 1)
        assertTrue(page.end)
        val song = page.songs.single()
        assertEquals(query, song.entry.title)
        assertEquals("https://example.invalid/audio.mp3", client.resolve(source, song))
    }

    @Test
    fun disabledSourceDoesNotDownload() = runBlocking {
        val plugin = MusicPlugin("disabled", "https://example.invalid/plugin.js")
        val entry = Subscription(1L, "test", "{}", plugins = listOf(plugin)).withPlugin(plugin, false)
        val client = MusicFreeClient(IosMusicFree) { error("Must not download") }
        val failure = runCatching { client.load(entry, plugin) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }
}
