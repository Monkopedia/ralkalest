package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlDocument
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class MenuTest {
    private val id = 0x7f010120

    private fun layout(list: Int): ByteArray {
        val xml = ResXmlDocument()
        xml.newElement("FrameLayout").newElement("LinearLayout").newElement("org.chromium.components.browser_ui.widget.list_view.AppMenuListView")
            .getOrCreateAndroidAttribute("id", 0x010100d0).setTypeAndData(com.reandroid.arsc.value.ValueType.REFERENCE, list)
        xml.refreshFull()
        return ByteArrayOutputStream().also { xml.writeBytes(it) }.toByteArray()
    }

    @Test
    fun `puts a view at the end of the menu that takes no room`() {
        val menu = MenuWindow(id)
        val root = ResXmlDocument().apply { readBytes(ByteArrayInputStream(menu.mark("res/a.xml", layout(id)))) }.documentElement
        val children = root.iterator().asSequence().filterIsInstance<com.reandroid.arsc.chunk.xml.ResXmlElement>().toList()
        assertEquals(listOf("LinearLayout", "com.monkopedia.ralkalest.boot.MenuMark"), children.map { it.name })
        // Android needs them in this order.
        assertEquals(listOf(0x010100dc to 2, 0x010100f4 to 1, 0x010100f5 to 1), children[1].attributes.asSequence().map { it.nameId to it.data }.toList())
        menu.check()
    }

    @Test
    fun `leaves other layouts alone and stops without a menu`() {
        val menu = MenuWindow(id)
        val other = layout(id + 1)
        assertSame(other, menu.mark("res/b.xml", other))
        assertFailsWith<IllegalStateException> { menu.check() }
    }
}
