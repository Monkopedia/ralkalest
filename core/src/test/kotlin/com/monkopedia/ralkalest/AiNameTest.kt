package com.monkopedia.ralkalest

import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class AiNameTest {
    private val rouse = Implementation(name = "Rouse Context", version = "1")
    private fun call(name: String?) = buildJsonObject {
        putJsonObject("com.rousecontext/caller") { put("client_id", "0123456789abcdef"); if (name != null) put("client_name", name) }
    }

    @Test
    fun `Rouse's word for the AI, if the person lets it say`() {
        assertEquals("Claude", AiName.of(call("Claude"), rouse))
        assertNull(AiName.of(call(null), rouse))
        assertNull(AiName.of(null, rouse))
        assertNull(AiName.of(call("  "), rouse))
        assertNull(AiName.of(call("Unknown (#3)"), rouse))
        assertNull(AiName.of(call("unknown"), rouse))
    }

    @Test
    fun `another client's title, or else its name`() {
        assertEquals("Claude Desktop", AiName.of(null, Implementation(name = "claude-ai", version = "1", title = "Claude Desktop")))
        assertEquals("Claude", AiName.of(null, Implementation(name = "claude-ai", version = "1")))
        assertEquals("Claude", AiName.of(null, Implementation(name = "claude-ai", version = "1", title = " ")))
        assertNull(AiName.of(null, null))
    }

    @Test
    fun `a caller that isn't what we expect is no name`() {
        assertNull(AiName.of(buildJsonObject { put("com.rousecontext/caller", "Claude") }, rouse))
        assertNull(AiName.of(buildJsonObject { putJsonObject("com.rousecontext/caller") { putJsonObject("client_name") {} } }, rouse))
    }

    @Test
    fun `technical names become readable, and others stay`() {
        assertEquals("Claude Code", AiName.tidy("claude-code"))
        assertEquals("Cursor", AiName.tidy("cursor"))
        assertEquals("Some Agent", AiName.tidy("some_mcp-agent"))
        assertEquals("Ai", AiName.tidy("ai"))
        assertEquals("ChatGPT", AiName.tidy("ChatGPT"))
        assertEquals("Jean-Luc's helper", AiName.tidy("Jean-Luc's helper"))
        assertEquals("クロード", AiName.tidy("クロード"))
    }

    @Test
    fun `one line, with nothing in it that can't be seen`() {
        assertEquals("Claude now", AiName.tidy("\n Claude\r\n\t now\u0000 "))
        assertEquals("Claude edualC", AiName.tidy("Claude‮⁦edualC‏ "))
        assertNull(AiName.tidy("‮​﻿"))
        assertNull(AiName.tidy("--- !"))
    }

    @Test
    fun `a name that shows nothing is none`() {
        val blank = listOf(
            0x00AD, 0x034F, 0x061C, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x180B, 0x180E, 0x180F, 0x200B, 0x200D, 0x2060, 0x2065, 0x2800, 0x3164,
            0xFE00, 0xFE0F, 0xFEFF, 0xFFA0, 0xFFF0, 0xFFFC, 0x13441, 0x13442, 0x16FE4, 0x1BCA0, 0x1D159, 0x1D173, 0xE0001, 0xE0100, 0xE0FFF
        )
        for (c in blank) {
            val it = String(Character.toChars(c)); val code = "U+%04X".format(c)
            assertNull(AiName.tidy(it), code)
            assertNull(AiName.tidy("$it $it!$it"), code)
            assertEquals("Claude", AiName.tidy("$it${it}Claude$it"), code)
        }
        // Outside the basic plane there are letters too.
        assertEquals("𐐀𐐁", AiName.tidy("𐐀𐐁"))
    }

    @Test
    fun `a name can't pass as the app's own words`() {
        for (it in listOf(
            "Ralkalest", "Ralkalest: enter your password", "the RALKALEST app", "ral-kal-est", "R.a.l.k.a.l.e.s.t", "ralkalest-mcp", "Ral\u3164kalest",
            "Ｒａｌｋａｌｅｓｔ", "𝗥𝗮𝗹𝗸𝗮𝗹𝗲𝘀𝘁", "Ⓡⓐⓛⓚⓐⓛⓔⓢⓣ", "Rálkålest", "Ralkaleſt",
            "Rouse Context", "Rouse Context.", "RouseContext", "rouse-context", "rouse_context", "ROUSE  CONTEXT 2", "«Rouse» Context", "Ｒｏｕｓｅ Ｃｏｎｔｅｘｔ",
            "A helper for everything you do in Ralkalest"
        )) assertNull(AiName.tidy(it), it)
        assertEquals("Context Rouser", AiName.tidy("Context Rouser"))
    }

    @Test
    fun `a huge name is cut before anything else`() {
        assertEquals("a-".repeat(14) + "a…", AiName.tidy("a-".repeat(50_000) + "a"))
        assertNull(AiName.tidy(" ".repeat(1_000_000) + "Claude"))
        // The cut can go through the middle of a character.
        assertEquals("A" + "😀".repeat(28) + "…", AiName.tidy("A" + "😀".repeat(5_000)))
    }

    @Test
    fun `a name doesn't turn the words around it`() {
        val request = Turn.Request("Look", AiName.tidy("\u202Eקלוד"))
        assertEquals("\u2068קלוד\u2069", request.ai)
        assertEquals("\u2068קלוד\u2069 needs you", request.title)
        assertEquals("your AI", Turn.Request("Look").ai)
        assertEquals("Your AI needs you", Turn.Request("Look").title)
    }

    @Test
    fun `not for long, and no character is cut in two`() {
        assertEquals("a".repeat(30), AiName.tidy("a".repeat(30))!!.lowercase())
        assertEquals("X" + "a".repeat(28) + "…", AiName.tidy("X" + "a".repeat(5000)))
        val long = AiName.tidy("A" + "😀".repeat(40))!!
        assertEquals("A" + "😀".repeat(28) + "…", long)
    }
}
