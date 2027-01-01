package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlDocument
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val KEY = "glic_bottom_bar_button_switch"
/** An invisible character, which SettingsLook.kt in the agent knows the line by. */
private const val MARK = "\u2060"
private val TEXTS = listOf(0x010101e1, 0x010101e9) // android:title and android:summary

/**
 * The browser has a switch of its own for the button that opens the person's AI app, which names Gemini. Ours
 * replaces it. The browser's page needs its line to exist, so that only gets a mark for its texts: then the search in settings
 * has nothing to find, and the agent folds the line away. Without any text it would keep those of the line the list used before.
 */
class GeminiSwitch {
    private var found = 0

    fun replace(name: String, bytes: ByteArray): ByteArray {
        if (!name.startsWith("res/") || !name.endsWith(".xml")) return bytes
        if (listOf(Charsets.UTF_8, Charsets.UTF_16LE).none { bytes.holds(KEY.toByteArray(it)) }) return bytes
        val xml = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
        for (element in xml.recursiveElements().asSequence().filter { e -> e.attributes.asSequence().any { it.valueAsString == KEY } }.toList()) {
            for (id in TEXTS) checkNotNull(element.searchAttributeByResourceId(id)) { "$KEY has other texts than expected" }.setValueAsString(MARK)
            found++
        }
        xml.refreshFull()
        return ByteArrayOutputStream().also { xml.writeBytes(it) }.toByteArray()
    }

    /** Cromite, which the emulators run, has no such button. */
    fun check(phone: Boolean) = check(found == 1 || !phone && found == 0) { "$found switches for the button for Gemini, not 1; see Settings.kt" }

    private fun ByteArray.holds(part: ByteArray) = (0..size - part.size).any { at -> part.indices.all { this[at + it] == part[it] } }
}
