package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlDocument
import com.reandroid.arsc.value.ValueType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val MARK = "com.monkopedia.ralkalest.boot.MenuMark"
private const val ID = 0x010100d0
private val ATTRIBUTES = mapOf("visibility" to 0x010100dc, "layout_width" to 0x010100f4, "layout_height" to 0x010100f5)

/** Puts a view of ours that takes no room in the browser's menu, so that the agent hears of the menu before it's drawn. */
class MenuWindow(private val list: Int) {
    private val number = ByteArray(4) { (list shr it * 8).toByte() }
    private var found = 0

    fun mark(name: String, bytes: ByteArray): ByteArray {
        if (!name.startsWith("res/") || !name.endsWith(".xml") || !bytes.holds(number)) return bytes
        val xml = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
        if (xml.recursiveElements().asSequence().none { it.searchAttributeByResourceId(ID)?.data == list }) return bytes
        xml.documentElement.newElement(MARK).apply {
            // Android looks them up in the order of their numbers.
            for ((attribute, value) in listOf("visibility" to 2 /* gone */, "layout_width" to 1, "layout_height" to 1)) {
                getOrCreateAndroidAttribute(attribute, ATTRIBUTES.getValue(attribute)).setTypeAndData(ValueType.DEC, value)
            }
        }
        found++
        xml.refreshFull()
        return ByteArrayOutputStream().also { xml.writeBytes(it) }.toByteArray()
    }

    fun check() = check(found == 1) { "$found layouts for the browser's menu, not 1; see Menu.kt" }
}

/** Whether a text is in here, in either of the ways Android's files write it. */
internal fun ByteArray.holds(text: String) = listOf(Charsets.UTF_8, Charsets.UTF_16LE).map(text::toByteArray)
    .any(::holds)

internal fun ByteArray.holds(part: ByteArray) = (0..size - part.size).any { at -> part.indices.all { this[at + it] == part[it] } }
