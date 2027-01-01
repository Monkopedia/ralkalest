package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NamesTest {
    @Test
    fun `puts our name in place of the browser's`() {
        for ((old, new) in mapOf(
            "Chromium" to "Ralkalest",
            "Make Chrome your default" to "Make Ralkalest your default",
            "Google Chrome's toolbar, Chrome’s language" to "Ralkalest's toolbar, Ralkalest’s language",
            "Chrome is made possible by the Chromium open source project" to "Ralkalest is made possible by the Chromium open source project",
            "Chromium is made by the <a href=\"$1\">Chromium</a> open source project" to "Ralkalest is made by the <a href=\"$1\">Chromium</a> open source project",
            "dangerous\$1Chromium can check" to "dangerous\$1Ralkalest can check",
            "chrome_screenshot_%1\$s" to "ralkalest_screenshot_%1\$s",
        )) assertEquals(new, ownName(old, "Ralkalest"))
    }

    @Test
    fun `leaves credits, other products and addresses alone`() {
        for (text in listOf(
            "Copyright The Chromium Authors.", "ChromeOS settings", "Chrome OS", "Chromebook", "the Chrome Web Store", "Google Chrome's Terms of Service",
            "chrome://version", "https://support.google.com/chrome/a", "org.chromium.chrome.browser.Main", "Google Chrome 19 and later", "Google recommends Chrome", "Chrome for Testing",
            "Google Chrome and ChromeOS Additional Terms of Service", "Chrome and Chrome OS additional Terms of Service",
        )) assertEquals(text, ownName(text, "Ralkalest"))
    }

    @Test
    fun `changes the table's texts and stops if there are none`() {
        val table = TableBlock()
        val texts = listOf("About Chrome", "Chrome Web Store", "res/a.xml").map { table.stringPool.getOrCreate(it) }
        assertEquals(1, nameTexts(table, "Ralkalest"))
        assertEquals(listOf("About Ralkalest", "Chrome Web Store", "res/a.xml"), texts.map { it.get() })
        assertFailsWith<IllegalStateException> { nameTexts(table, "Ralkalest") }
    }

    @Test
    fun `finds the English texts`() {
        assertEquals(listOf(true, true, false, false), listOf(
            "assets/fallback-locales/en-US.pak", "assets/locales#lang_en/en-GB.pak", "assets/locales#lang_fr/fr.pak", "assets/resources.pak",
        ).map(::isEnglishText))
    }

    private fun pak(vararg texts: ByteArray, version: Int = 5) = ByteArrayOutputStream().also { out ->
        val aliases = 1
        val b = ByteBuffer.allocate(12 + (texts.size + 1) * 6 + aliases * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(version).putInt(1).putShort(texts.size.toShort()).putShort(aliases.toShort())
        var at = b.capacity()
        texts.forEachIndexed { i, text -> b.putShort((900 + i).toShort()).putInt(at); at += text.size }
        b.putShort(0).putInt(at).putShort(950).putShort(1)
        out.write(b.array()); texts.forEach(out::write)
    }.toByteArray()

    @Test
    fun `moves the texts after one that changes length`() {
        val odd = byteArrayOf(-1, 0, -2) // not UTF-8
        assertContentEquals(
            pak("About Ralkalest".toByteArray(), odd, "".toByteArray(), "Quit Ralkalest…".toByteArray()),
            namePak(pak("About Chromium".toByteArray(), odd, "".toByteArray(), "Quit Chrome…".toByteArray()), "Ralkalest"),
        )
        assertContentEquals(pak(), namePak(pak(), "Ralkalest"))
        assertFailsWith<IllegalStateException> { namePak(pak(version = 4), "Ralkalest") }
    }
}
