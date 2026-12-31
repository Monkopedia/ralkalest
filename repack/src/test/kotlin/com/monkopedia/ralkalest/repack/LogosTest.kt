package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlDocument
import com.reandroid.arsc.value.ValueType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LogosTest {
    private val logos = Logos()

    private fun drawing(vararg lines: String) = ResXmlDocument().apply {
        newElement("vector").run {
            for (line in lines) newElement("path").run {
                createAndroidAttribute("fillColor", 0x01010404).setTypeAndData(ValueType.REFERENCE, 0x0106000b)
                createAndroidAttribute("pathData", 0x01010405).setValueAsString(line)
            }
        }
    }.toBytes()

    private fun paths(bytes: ByteArray) = xml(bytes).documentElement.elements.asSequence().toList().map {
        it.searchAttributeByResourceId(0x01010405).valueAsString to it.searchAttributeByResourceId(0x01010404).data
    }

    private val inColour = arrayOf("M187.79,146.65C197.1,1", "M187.79,143.18C195.19,1", "M187.79,143.18C195.19,1", "M202.4,138.23L187.8,1", "M173.18,138.23L158.59,1", "M187.79,112.93H216.97Z")

    @Test fun `redraws the logo and leaves the rest of the drawing`() {
        val new = paths(logos.replace("res/a.xml", drawing("M1,1h1", *inColour, "M2,2h2")))
        assertEquals(4, new.size)
        assertEquals("M1,1h1" to 0x0106000b, new.first()); assertEquals("M2,2h2" to 0x0106000b, new.last())
        assertEquals(listOf(3, 2), new.subList(1, 3).map { (line, _) -> line.count { it == 'M' } }, "blades, then the ring's two edges")
        for ((line, _) in new.subList(1, 3)) for ((x, y) in Regex("([\\d.]+),([\\d.]+)").findAll(line).map { it.destructured })
            assertTrue(Math.hypot(x.toDouble() - 187.79, y.toDouble() - 129.8) < 33.8, "$x,$y is outside the old logo")
    }

    @Test fun `keeps the colour of a logo in one colour`() {
        val (line, colour) = paths(logos.replace("res/a.xml", drawing("M367,596Q414,643 480,643Q1,1 2,2"))).single()
        assertEquals(5, line.count { it == 'M' }); assertEquals(0x0106000b, colour)
    }

    @Test fun `stops at a logo that's only partly the one it knows`() {
        assertTrue("only a part" in assertFails { logos.replace("res/a.xml", drawing(*inColour.dropLast(1).toTypedArray())) }.message!!)
    }

    @Test fun `leaves other files alone`() {
        for ((name, bytes) in listOf("res/a.xml" to drawing("M1,1h1"), "res/b" to ByteArray(9), "lib/x.so" to ByteArray(9), "assets/locales/en-US.pak" to ByteArray(9)))
            assertSame(bytes, logos.replace(name, bytes))
    }

    /** Files of the web pages, with a table that lets two ids share a file. */
    private fun pak(vararg files: ByteArray): ByteArray {
        val head = ByteBuffer.allocate(12 + (files.size + 1) * 6 + 4).order(ByteOrder.LITTLE_ENDIAN).putInt(5).putInt(1).putShort(files.size.toShort()).putShort(1)
        files.toList().runningFold(head.capacity()) { at, f -> at + f.size }.forEachIndexed { i, at -> head.putShort((i * 10).toShort()).putInt(at) }
        return head.putShort(99).putShort(2).array() + files.reduce { a, b -> a + b }
    }

    @Test fun `puts a picture among the web pages' files and moves the ones after it`() {
        val (one, logo, three) = listOf("one", "Chromium's logo", "three").map { it.toByteArray() }
        val ours = ByteArray(40) { it.toByte() }
        val new = Logos { if (it.contentEquals(logo)) ours else null }.replace("assets/resources.pak+4+", pak(one, logo, three))
        assertContentEquals(pak(one, ours, three), new)
    }

    @Test fun `leaves the web pages' files as they were without a logo`() {
        val pak = pak("one".toByteArray(), ByteArray(0), "three".toByteArray())
        assertContentEquals(pak, logos.replace("assets/resources.pak+4+", pak))
    }

    @Test fun `puts our picture into an animation and drops the rest of the logo`() {
        val file = """{"w":9,"layers":[{"nm":"all","ty":0,"refId":"a"}],"assets":[{"id":"old","w":1,"h":1,"p":"x"},{"id":"kept","w":1,"h":1,"p":"y"},
            {"id":"a","layers":[{"nm":"red","ty":0,"refId":"b"},{"nm":"blue","ty":4},{"nm":"star","ty":2,"refId":"kept"}]},
            {"id":"b","layers":[{"nm":"blade","ty":2,"refId":"old","ip":0,"op":7}]}]}"""
        val new = String(animate(file.toByteArray(), Animation("b", 5.0, 5.0, 4.0, "blue")))
        for (gone in listOf("blade", "\"blue\"", "\"old\"")) assertFalse(gone in new, gone)
        for (there in listOf("\"red\"", "\"star\"", "\"kept\"", "data:image/png;base64,", "\"op\":7")) assertTrue(there in new, there)
    }

    @Test fun `stops a phone build when a logo is missing`() { logos.check(phone = false); assertFails { logos.check(phone = true) } }
}
