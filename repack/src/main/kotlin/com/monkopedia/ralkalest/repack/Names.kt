package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

// The browser's own name in its texts. Chromium keeps them in two places: Android's resource table, and
// one .pak file for each language, for pages of its own and what its library shows.

// Credits, Google's terms, what Google recommends and other products keep their names. ChromeOS, Chromebook and Chromecast are
// single words, so they never match.
private val OTHERS = listOf(
    "Authors", "Projects", "(?:</a>)? open source", "OS\\b", "Web ?[Ss]tore", "Enterprise", "DevTools", "Browser Cloud Management",
    "for iOS", "for Testing", "Terms", "(?:&|and) Chrome ?OS [Aa]dditional Terms", "(?:versions? )?\\d",
).joinToString("|") { if (it.startsWith("(?:</a>)")) it else " $it" }
private val OWN = Regex("(?<![A-Za-z_]|recommends )(?:Google )?Chrom(?:e|ium)\\b(?!$OTHERS|['’]s Terms)")
private val FILES = Regex("^chrome_(?=screenshot_|qrcode_)")

fun ownName(text: String, name: String): String = text.replace(OWN, Regex.escapeReplacement(name)).replace(FILES, Regex.escapeReplacement(name.lowercase() + "_"))

/** Puts [name] in the table's texts, and says how many changed. */
fun nameTexts(table: TableBlock, name: String): Int {
    var changed = 0
    for (item in table.stringPool.iterator().asSequence().toList()) {
        val old = item.get() ?: continue
        val new = ownName(old, name)
        if (new == old) continue
        check(!item.hasStyle()) { "\"$old\" has styling by position, which a new name would shift" }
        item.set(new)
        changed++
    }
    check(changed > 0) { "no text in the table names the browser; see Names.kt" }
    return changed
}

private const val PAK_VERSION = 5
private const val UTF8 = 1

/**
 * Puts [name] in a .pak file of texts. A header of 12 bytes (version, encoding, number of texts, number of
 * aliases), then an id and offset for each text and one for the end, then the aliases, then the texts.
 */
fun namePak(pak: ByteArray, name: String): ByteArray {
    val b = ByteBuffer.wrap(pak).order(ByteOrder.LITTLE_ENDIAN)
    check(b.getInt(0) == PAK_VERSION && pak[4].toInt() == UTF8) { "texts in an unknown format" }
    val count = b.getShort(8).toInt() and 0xffff
    val aliases = b.getShort(10).toInt() and 0xffff
    fun entry(i: Int) = 12 + i * 6
    fun offset(i: Int) = b.getInt(entry(i) + 2)
    val start = entry(count + 1) + aliases * 4
    check(offset(0) == start && offset(count) == pak.size) { "texts aren't where they should be" }
    val out = pak.copyOf(start)
    val o = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
    val texts = ByteArrayOutputStream()
    for (i in 0 until count) {
        o.putInt(entry(i) + 2, start + texts.size())
        val old = pak.copyOfRange(offset(i), offset(i + 1))
        val text = old.decodeToString()
        val new = ownName(text, name)
        // Untouched ones stay byte for byte, whatever they hold.
        texts.write(if (new == text) old else new.encodeToByteArray())
    }
    o.putInt(entry(count) + 2, start + texts.size())
    return out + texts.toByteArray()
}
