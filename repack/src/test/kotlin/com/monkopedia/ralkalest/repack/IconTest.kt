package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.arsc.chunk.xml.ResXmlDocument
import com.reandroid.arsc.value.ValueType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class IconTest {
    private val table = TableBlock()
    private val pkg = table.newPackage(0x7f, "org.chromium.chrome")
    private val sizes = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")

    private fun resource(config: String, type: String, name: String, path: String) = pkg.getOrCreate(config, type, name).apply { setValueAsString(path) }.resourceId
    private fun pictures(name: String) = sizes.map { resource("-$it", "mipmap", name, "res/$name-$it") }.first()
    private fun xml(bytes: ByteArray) = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
    private fun bytes(doc: ResXmlDocument): ByteArray { doc.refreshFull(); return ByteArrayOutputStream().also { doc.writeBytes(it) }.toByteArray() }

    private val flat = bytes(ResXmlDocument().apply {
        val vector = newElement("vector")
        for (id in listOf(0x01010402, 0x01010403)) vector.createAndroidAttribute("viewport", id).setTypeAndData(ValueType.FLOAT, 24f.toRawBits())
        // As Cromite does: big paths, shrunk by the group around them.
        vector.newElement("group").run {
            for (id in listOf(0x01010324, 0x01010325)) createAndroidAttribute("scale", id).setTypeAndData(ValueType.FLOAT, .1f.toRawBits())
            for (d in listOf("M0,0h1", "M1,1h1", "M2,2h1")) newElement("path").createAndroidAttribute("pathData", 0x01010405).setValueAsString(d)
        }
    })

    private fun icon(): Map<String, ByteArray> {
        val flatId = resource("", "drawable", "flat", "res/flat.xml")
        val iconId = resource("", "drawable", "ic_launcher", "res/icon.xml")
        val layers = bytes(ResXmlDocument().apply {
            newElement("adaptive-icon").run {
                for ((name, id) in listOf("background" to 0x0106000b, "foreground" to 0x7f010000, "monochrome" to flatId))
                    newElement(name).createAndroidAttribute("drawable", 0x01010199).setTypeAndData(ValueType.REFERENCE, id)
            }
        })
        val manifest = AndroidManifestBlock().apply {
            packageName = "org.chromium.chrome"
            getOrCreateApplicationElement().createAndroidAttribute("icon", 0x01010002).setTypeAndData(ValueType.REFERENCE, iconId)
        }
        return newIcon(table, manifest) { mapOf("res/icon.xml" to layers, "res/flat.xml" to flat).getValue(it) }
    }

    @Test fun `replaces every layer in every size`() {
        val front = pictures("layered_app_icon"); val back = pictures("layered_app_icon_background"); pictures("app_icon")
        val new = icon()
        assertEquals(17, new.size)
        for (name in listOf("layered_app_icon", "layered_app_icon_background", "app_icon")) for (size in sizes) {
            assertEquals("WEBP", String(new.getValue("res/$name-$size"), 8, 4))
        }
        assertEquals(15, new.filterKeys { !it.endsWith(".xml") }.values.map { it.toList() }.toSet().size, "each picture is its own")
        val layers = xml(new.getValue("res/icon.xml")).documentElement
        fun shows(layer: String) = layers.getElement(layer).searchAttributeByResourceId(0x01010199).data
        assertEquals(back, shows("background")); assertEquals(front, shows("foreground"))
    }

    @Test fun `leaves nothing of the old shape in the one-colour version`() {
        listOf("layered_app_icon", "layered_app_icon_background", "app_icon").forEach(::pictures)
        val vector = xml(icon().getValue("res/flat.xml")).documentElement
        val path = vector.elements.asSequence().single()
        assertEquals("path", path.name, "nothing around it that could move or shrink it")
        assertTrue(path.searchAttributeByResourceId(0x01010405).valueAsString.length > 1_000)
        for (id in listOf(0x01010402, 0x01010403)) assertEquals(90f, Float.fromBits(vector.searchAttributeByResourceId(id).data))
    }

    @Test fun `stops when Chromium's icon isn't where it was`() {
        pictures("app_icon")
        assertTrue("layered_app_icon" in assertFails { icon() }.message!!)
    }
}
