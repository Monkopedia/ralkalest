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
private const val PATH_DATA = 0x01010405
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
        files(id).forEach { (density, path) -> new[path] = art("$ours-${checkNotNull(DENSITIES[density]) { "$name has a size for density $density" }}.webp") }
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

/** Keeps the size and colour of the first path in a vector picture, and puts our shape in it. */
private fun outline(bytes: ByteArray): ByteArray {
    val vector = xml(bytes)
    val paths = vector.documentElement.descendants().filter { it.name == "path" }.toList()
    paths.first().searchAttributeByResourceId(PATH_DATA).setValueAsString(String(art("outline.txt")).trim())
    paths.drop(1).forEach { it.removeSelf() }
    return vector.toBytes()
}

private fun art(name: String) = checkNotNull(object {}.javaClass.getResourceAsStream("/icon/$name")) { "no picture $name" }.use { it.readBytes() }
private fun xml(bytes: ByteArray) = ResXmlDocument().apply { readBytes(ByteArrayInputStream(bytes)) }
private fun ResXmlDocument.toBytes(): ByteArray { refreshFull(); return ByteArrayOutputStream().also { writeBytes(it) }.toByteArray() }
private fun ResXmlElement.elements(name: String): List<ResXmlElement> = getElements(name).asSequence().toList()
private fun ResXmlElement.descendants(): Sequence<ResXmlElement> = elements.asSequence().flatMap { sequenceOf(it) + it.descendants() }
