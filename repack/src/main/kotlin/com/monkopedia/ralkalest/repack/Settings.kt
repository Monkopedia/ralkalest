package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlDocument
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val KEY = "glic_bottom_bar_button_switch"
private val TEXTS = listOf(0x010101e1, 0x010101e9) // android:title and android:summary

/**
 * The browser has a switch of its own for the button that opens the person's AI app, which names Gemini. Ours
 * replaces it. The browser's page needs its line to exist, so that only loses its texts: then the search in settings has
 * nothing to find, and the agent folds the empty line away.
 */
class GeminiSwitch {
    private var found = 0

    fun replace(name: String, bytes: ByteArray): ByteArray {
        if (!name.startsWith("res/") || !name.endsWith(".xml")) return bytes
        if (listOf(Charsets.UTF_8, Charsets.UTF_16LE).none { bytes.holds(KEY.toByteArray(it)) }) return bytes
        val xml = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
        for (element in xml.recursiveElements().asSequence().filter { e -> e.attributes.asSequence().any { it.valueAsString == KEY } }.toList()) {
            check(TEXTS.count { element.removeAttributesWithId(it) } == TEXTS.size) { "$KEY has other texts than expected" }
            found++
        }
        xml.refreshFull()
        return ByteArrayOutputStream().also { xml.writeBytes(it) }.toByteArray()
    }

    /** Cromite, which the emulators run, has no such button. */
    fun check(phone: Boolean) = check(found == 1 || !phone && found == 0) { "$found switches for the button for Gemini, not 1; see Settings.kt" }

    private fun ByteArray.holds(part: ByteArray) = (0..size - part.size).any { at -> part.indices.all { this[at + it] == part[it] } }
}
