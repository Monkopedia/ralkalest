package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ManifestTest {
    private fun edited(harness: Boolean): String {
        val m = AndroidManifestBlock.empty()
        m.packageName = "org.example.browser"
        val app = m.getOrCreateApplicationElement()
        app.createAndroidAttribute("appComponentFactory", 0x0101057a)
            .setValueAsString("org.chromium.chrome.browser.base.SplitCompatAppComponentFactory")
        app.newElement("activity").createAndroidAttribute("name", 0x01010003).setValueAsString("org.example.browser.Main")
        m.documentElement.newElement("uses-permission").createAndroidAttribute("name", 0x01010003)
            .setValueAsString("org.example.browser.permission.X")
        app.newElement("provider").apply {
            createAndroidAttribute("authorities", 0x01010018)
                .setValueAsString("org.example.browser.X;org.example.browser;org.example.browserish")
        }
        m.refresh()
        val copy = AndroidManifestBlock.load(ByteArrayInputStream(bytes(m)))
        assertEquals("org.example.browser", editManifest(copy, "com.new", "Label", harness))
        val again = AndroidManifestBlock.load(ByteArrayInputStream(bytes(copy)))
        assertEquals("com.new", again.packageName)
        return again.recursiveAttributes().asSequence().joinToString("\n") { (it as com.reandroid.arsc.chunk.xml.ResXmlAttribute).let { a -> a.name + "=" + a.valueAsString } }
    }

    private fun bytes(m: AndroidManifestBlock) = ByteArrayOutputStream().also { m.writeBytes(it) }.toByteArray()

    @Test
    fun `renames whole package names only, and adds the service`() {
        val xml = edited(harness = false)
        assertContains(xml, "com.new.X;com.new;org.example.browserish")
        assertContains(xml, "com.monkopedia.ralkalest.RalkalestProviderService")
        assertContains(xml, "com.monkopedia.ralkalest.boot.AgentComponentFactory")
        assertContains(xml, "=org.example.browser.Main")
        assertContains(xml, "=com.new.permission.X")
        assertFalse("Harness" in xml)
        assertContains(xml, "com.monkopedia.ralkalest.OnboardingActivity")
        assertContains(xml, "com.monkopedia.ralkalest.AnswersActivity")
    }

    @Test
    fun `the harness is there only when asked for, behind DUMP`() {
        val xml = edited(harness = true)
        assertContains(xml, "com.new.harness")
        assertContains(xml, "android.permission.DUMP")
    }
}
