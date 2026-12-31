package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.arsc.chunk.xml.ResXmlDocument
import com.reandroid.arsc.chunk.xml.ResXmlElement
import com.reandroid.arsc.value.ValueType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

// The launcher icon. Chromium's is Google's trademark. tools/icon.py draws ours.

private const val ICON = 0x01010002
private const val ROUND_ICON = 0x0101052c
private const val DRAWABLE = 0x01010199
private const val VIEWPORT_WIDTH = 0x01010402
private const val VIEWPORT_HEIGHT = 0x01010403
internal const val FILL_COLOR = 0x01010404
internal const val PATH_DATA = 0x01010405
private val DENSITIES = mapOf(160 to "mdpi", 240 to "hdpi", 320 to "xhdpi", 480 to "xxhdpi", 640 to "xxxhdpi")

/**
 * The files in the APK to replace, by name. Android builds the icon from three layers: a background, the
 * picture and a one-colour version. Older places use a whole picture instead.
 */
fun newIcon(table: TableBlock, manifest: AndroidManifestBlock, file: (String) -> ByteArray): Map<String, ByteArray> {
    val new = mutableMapOf<String, ByteArray>()
    fun files(id: Int) = table.getResource(id)!!.asSequence().filterNotNull().filter { it.resValue != null }.map { it.resConfig.densityValue to it.valueAsString }.toList()
    /** Puts our picture in all sizes of a resource, and returns its id. */
    fun picture(name: String, ours: String): Int {
        val pkg = table.listPackages().first()
        val id = checkNotNull(pkg.getResource("mipmap", name)) { "this Chromium has no picture $name" }.resourceId
        files(id).forEach { (density, path) -> new[path] = drawn("$ours-${checkNotNull(DENSITIES[density]) { "$name has a size for density $density" }}.webp") }
        return id
    }
    val front = picture("layered_app_icon", "foreground")
    val back = picture("layered_app_icon_background", "background")
    picture("app_icon", "whole")

    val icons = listOf(ICON, ROUND_ICON).mapNotNull { manifest.applicationElement.searchAttributeByResourceId(it)?.data }.distinct()
    check(icons.isNotEmpty()) { "the manifest names no icon" }
    for (path in icons.flatMap { files(it) }.map { it.second }.distinct()) {
        val layers = xml(file(path))
        check(layers.documentElement.name == "adaptive-icon") { "$path isn't an icon in layers" }
        fun layer(name: String) = layers.documentElement.elements(name).single().searchAttributeByResourceId(DRAWABLE)
        layer("background").setTypeAndData(ValueType.REFERENCE, back)
        layer("foreground").setTypeAndData(ValueType.REFERENCE, front)
        for ((_, flat) in files(layer("monochrome").data)) if (flat !in new) new[flat] = outline(file(flat))
        new[path] = layers.toBytes()
    }
    println("icon: replaced ${new.size} files")
    return new
}

/** Our shape in place of everything in a vector picture. Groups go too, since some builds scale their logo with one. */
private fun outline(bytes: ByteArray): ByteArray {
    val picture = xml(bytes)
    val vector = picture.documentElement
    check(vector.name == "vector") { "the one-colour icon isn't a vector picture" }
    // The size our shape was drawn for.
    for ((name, id) in listOf("viewportWidth" to VIEWPORT_WIDTH, "viewportHeight" to VIEWPORT_HEIGHT)) {
        vector.getOrCreateAndroidAttribute(name, id).setTypeAndData(ValueType.FLOAT, 90f.toRawBits())
    }
    vector.elements.asSequence().toList().forEach { it.removeSelf() }
    vector.newElement("path").run {
        createAndroidAttribute("fillColor", FILL_COLOR).setTypeAndData(ValueType.COLOR_ARGB8, 0xff000000.toInt())
        createAndroidAttribute("pathData", PATH_DATA).setValueAsString(String(drawn("outline.txt")).trim())
    }
    return picture.toBytes()
}

private fun drawn(name: String) = art("icon/$name")

internal fun art(name: String) = checkNotNull(object {}.javaClass.getResourceAsStream("/$name")) { "no picture $name" }.use { it.readBytes() }
internal fun xml(bytes: ByteArray) = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
internal fun ResXmlDocument.toBytes(): ByteArray { refreshFull(); return ByteArrayOutputStream().also { writeBytes(it) }.toByteArray() }
private fun ResXmlElement.elements(name: String): List<ResXmlElement> = getElements(name).asSequence().toList()
