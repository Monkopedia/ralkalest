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
    fun `not for long, and no character is cut in two`() {
        assertEquals("a".repeat(30), AiName.tidy("a".repeat(30))!!.lowercase())
        assertEquals("X" + "a".repeat(28) + "…", AiName.tidy("X" + "a".repeat(5000)))
        val long = AiName.tidy("A" + "😀".repeat(40))!!
        assertEquals("A" + "😀".repeat(28) + "…", long)
    }
}
