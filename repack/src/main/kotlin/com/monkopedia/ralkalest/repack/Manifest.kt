package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.arsc.chunk.xml.ResXmlAttribute
import com.reandroid.arsc.chunk.xml.ResXmlElement

private const val NAME = 0x01010003
private const val LABEL = 0x01010001
private const val THEME = 0x01010000
private const val PERMISSION = 0x01010006
private const val EXPORTED = 0x01010010
private const val EXCLUDE_FROM_RECENTS = 0x01010017
private const val AUTHORITIES = 0x01010018
private const val VALUE = 0x01010024
private const val CONFIG_CHANGES = 0x0101001f
private const val COMPONENT_FACTORY = 0x0101057a
private const val THEME_NO_DISPLAY = 0x01030055

private const val CHROMIUM_FACTORY = "org.chromium.chrome.browser.base.SplitCompatAppComponentFactory"
private val PACKAGE_ATTRIBUTES =
    setOf("authorities", "permission", "readPermission", "writePermission", "taskAffinity", "process", "sharedUserId")
private const val OURS = "com.monkopedia.ralkalest"

/** Renames the package, points the app at our component factory, and adds our components. */
fun editManifest(manifest: AndroidManifestBlock, newPackage: String, label: String, harness: Boolean): String {
    val old = manifest.packageName
    // Authorities, permissions and task affinities start with the package name. Class names can too,
    // and those must stay, so go by what the attribute is for.
    val stale = Regex("(?<![\\w.])" + Regex.escape(old) + "(?![\\w])")
    var renamed = 0
    for (element in manifest.recursiveElements()) {
        element as ResXmlElement
        for (attribute in element.attributes) {
            val holdsPackage = attribute.name.substringAfter(':') in PACKAGE_ATTRIBUTES ||
                (attribute.nameId == NAME && "permission" in element.name)
            val value = attribute.valueAsString ?: continue
            if (holdsPackage && stale.containsMatchIn(value)) {
                attribute.setValueAsString(stale.replace(value, newPackage))
                renamed++
            }
        }
    }
    manifest.packageName = newPackage
    println("package $old -> $newPackage, $renamed attributes renamed")

    val app = manifest.applicationElement
    app.getOrCreateAndroidAttribute("label", LABEL).setValueAsString(label)
    app.searchAttributeByResourceId(COMPONENT_FACTORY).run {
        check(valueAsString == CHROMIUM_FACTORY) { "unexpected component factory $valueAsString" }
        setValueAsString("$OURS.boot.AgentComponentFactory")
    }

    app.newElement("service").apply {
        string("name", NAME, "$OURS.RalkalestProviderService")
        bool("exported", EXPORTED, true)
        string("permission", PERMISSION, "com.rousecontext.permission.BIND_MCP_PROVIDER")
        newElement("intent-filter").newElement("action").string("name", NAME, "com.rousecontext.action.MCP_PROVIDER")
        meta("com.rousecontext.provider.NAME") { setValueAsString(label) }
        meta("com.rousecontext.provider.DESCRIPTION") {
            setValueAsString("Lets Claude open and use web pages in this browser, and hand the tab to you when a step is yours.")
        }
        meta("com.rousecontext.provider.PROTOCOL_VERSION") { setTypeAndData(com.reandroid.arsc.value.ValueType.DEC, 1) }
    }
    app.newElement("activity").apply {
        string("name", NAME, "$OURS.ShowTabActivity")
        bool("exported", EXPORTED, false)
        bool("excludeFromRecents", EXCLUDE_FROM_RECENTS, true)
        createAndroidAttribute("theme", THEME).setTypeAndData(com.reandroid.arsc.value.ValueType.REFERENCE, THEME_NO_DISPLAY)
        string("taskAffinity", 0x01010012, "")
    }
    app.newElement("receiver").apply {
        string("name", NAME, "$OURS.HandBackReceiver")
        bool("exported", EXPORTED, false)
    }
    if (harness) {
        // To open the onboarding directly.
        app.newElement("activity").apply {
            string("name", NAME, "$OURS.OnboardingActivity")
            string("permission", PERMISSION, "android.permission.DUMP")
            bool("exported", EXPORTED, true)
            string("taskAffinity", 0x01010012, "$OURS.onboarding")
            // What Chromium's own first run deals with itself: turning, dark and light, sizes and more.
            createAndroidAttribute("configChanges", CONFIG_CHANGES).setTypeAndData(com.reandroid.arsc.value.ValueType.HEX, 0x40001fb3)
        }
        app.newElement("provider").apply {
            string("name", NAME, "$OURS.Harness")
            string("authorities", AUTHORITIES, "$newPackage.harness")
            string("permission", PERMISSION, "android.permission.DUMP")
            bool("exported", EXPORTED, true)
        }
    }
    manifest.refresh()
    return old
}

private fun ResXmlElement.string(name: String, id: Int, value: String) = createAndroidAttribute(name, id).setValueAsString(value)
private fun ResXmlElement.bool(name: String, id: Int, value: Boolean) = createAndroidAttribute(name, id).setValueAsBoolean(value)
private fun ResXmlElement.meta(name: String, value: ResXmlAttribute.() -> Unit) = newElement("meta-data").run {
    string("name", NAME, name)
    createAndroidAttribute("value", VALUE).value()
}
