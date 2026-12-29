package com.rosenii.player.desktop

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*

/** Loads the actual QuickJS library of this machine. No network or installed plugin required. */
class DesktopMusicFreeTest {
    @Test
    fun runsAPlugin() = runBlocking {
        val script = """
            var CryptoJS = require('crypto-js');
            module.exports = {
              platform: 'fixture',
              search: async function(query) {
                await new Promise(function(resolve) { setTimeout(resolve, 5); });
                return {query: query, md5: CryptoJS.MD5('abc').toString(), b64: Buffer.from('中文').toString('base64')};
              }
            };
        """.trimIndent()
        // Long and mixed text: the JNI string conversion has its own SIMD path on ARM64.
        val query = "中文 \"quoted\" \\ newline\n 🎵 ".repeat(20)
        val result = DesktopMusicFree.invoke(script, "search", buildJsonArray { add(query) }).jsonObject
        assertEquals(query, result.getValue("query").jsonPrimitive.content)
        assertEquals("900150983cd24fb0d6963f7d28e17f72", result.getValue("md5").jsonPrimitive.content)
        assertEquals("5Lit5paH", result.getValue("b64").jsonPrimitive.content)
    }

    @Test
    fun reportsAPluginError() = runBlocking {
        val script = "module.exports = { search: async function() { throw new Error('boom'); } };"
        val failure = assertFailsWith<IllegalStateException> { DesktopMusicFree.invoke(script, "search", JsonArray(emptyList())) }
        assertContains(failure.message.orEmpty(), "boom")
    }
}
