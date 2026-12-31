package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlElement
import com.reandroid.arsc.value.ValueType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

// Chromium's logo inside the app. The build scrambles its names, so it's found by what it looks like: a
// drawing by its lines, a picture by its fingerprint. Another build of Chromium may draw it anew.

private const val ALUMINIUM = 0xff8f989f.toInt()
private const val TEAL = 0xff26a69a.toInt()

/** How its lines start, where the logo sits in the drawing, and whether it's in one colour. */
private class Drawing(val x: Double, val y: Double, val radius: Double, val flat: Boolean, vararg val lines: String)

private val DRAWINGS = listOf(
    Drawing(480.0, 480.0, 400.0, true, "M367,596Q414,643 480,643"),
    Drawing(12.0, 12.0, 10.0, true, "M12,12m-4,0a4,4 0,1 1,8 0", "M12,18c-2.22,0 -4.16", "M12,6h7.99C18.16,3.58", "M21.16,8h-4.7C17.42"),
    Drawing(12.0, 12.0, 10.0, true, "M9.18,14.9q1.18,1.17 2.82"),
    Drawing(12.0, 12.0, 12.0, false, "M12,17.995C15.314,17.995", "M17.196,15L12.005,23.99", "M6.804,15L1.613,6.01", "M12,16.75C14.623,16.75", "M12,6H22.381C21.33"),
    Drawing(15.97, 15.25, 8.0, false, "M15.9683 19.2531C18.1774", "M12.5044 17.2539L9.04085", "M19.4323 17.2538L15.9687", "M15.9684 18.4206C17.7173", "M15.9682 11.2539H22.8953"),
    // In the middle of an illustration.
    Drawing(187.79, 129.8, 33.7, false, "M187.79,146.65C197.1", "M187.79,143.18C195.19", "M202.4,138.23L187.8", "M173.18,138.23L158.59", "M187.79,112.93H216.97"),
)

/** Our picture for each of theirs, by the start of its SHA-256. */
private val PICTURES = mapOf(
    "ef6068737240e2f7" to "flat-24", "f666c8b2fd04a2b1" to "flat-36", "b983b3a0d099e0eb" to "flat-48", "1cd9ed53d7fc992a" to "flat-72",
    "314c4651631bd340" to "disc-130", "313ff7a636fe258a" to "disc-194", "337246b5b7d70102" to "disc-260", "84d45cb4cbf533e7" to "disc-390",
    // On pages of the browser's own, such as chrome://version.
    "8a9918695448c559" to "disc-16", "32ea0cf8a4f67b8f" to "disc-16", "a393eac540413ebb" to "disc-16", "7a431699c78af352" to "disc-24",
    "c29f2c754d619246" to "disc-32", "9fef85f58e6e4a2c" to "disc-32", "926700351f770f2a" to "disc-64", "aa7f129dcfe02276" to "disc-64",
    "ea2d5a7c15ae1e03" to "disc-128", "e14120fdefb8eb45" to "disc-256",
    "fd2ba439f3aad0b5" to "name-97-light", "655d7d7e6d0b2997" to "name-97-dark", "91f827498cde94ab" to "name-194-light", "23195e26c92c275e" to "name-194-dark",
    "62c749f619fed78d" to "name-171-light", "c7ca9560cc2f68e2" to "name-171-dark", "5e0c309f31081c99" to "name-342-light", "06811b84f9b49e06" to "name-342-dark",
)

/** What every build of Chromium we use has. */
private const val DRAWN = 4
private const val PICTURED = 8

class Logos {
    private var drawn = 0
    private var pictured = 0

    /** The file with our logo in place of Chromium's, or the same file if it has none. */
    fun replace(name: String, bytes: ByteArray): ByteArray = when {
        name.startsWith("res/") && name.endsWith(".xml") -> DRAWINGS.firstOrNull { bytes.has(it.lines[0]) }?.let { drawn++; redraw(name, bytes, it) } ?: bytes
        name.startsWith("res/") -> picture(bytes) ?: bytes
        // Android adds the version to the name.
        name.startsWith("assets/") && ".pak" in name && "locales" !in name -> repack(name, bytes)
        else -> bytes
    }

    /** Stops the build if a new Chromium draws its logo differently, so it can't slip back in. */
    fun check() {
        println("logos: replaced $drawn drawings and $pictured pictures")
        check(drawn >= DRAWN && pictured >= PICTURED) { "Chromium's logo isn't drawn the way it was; see Logos.kt" }
    }

    private fun picture(bytes: ByteArray): ByteArray? {
        val print = MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }
        return PICTURES[print]?.let { pictured++; art("$it.png") }
    }

    /**
     * The web pages' files, version 5: a header, a table of ids and offsets with one more at the end, ids that
     * share another's file, then the files. Only the offsets change.
     */
    private fun repack(name: String, pak: ByteArray): ByteArray {
        val b = ByteBuffer.wrap(pak).order(ByteOrder.LITTLE_ENDIAN)
        check(b.getInt(0) == 5) { "$name has version ${b.getInt(0)}" }
        val count = b.getShort(8).toInt() and 0xffff
        fun entry(i: Int) = 12 + i * 6 + 2
        val at = (0..count).map { b.getInt(entry(it)) }
        val files = at.zipWithNext { from, to -> pak.copyOfRange(from, to) }.map { picture(it) ?: it }
        val head = ByteBuffer.wrap(pak.copyOf(at[0])).order(ByteOrder.LITTLE_ENDIAN)
        files.runningFold(at[0]) { to, file -> to + file.size }.forEachIndexed { i, to -> head.putInt(entry(i), to) }
        return head.array() + files.fold(ByteArray(files.sumOf { it.size }) to 0) { (all, to), file -> file.copyInto(all, to); all to to + file.size }.first
    }
}

/** Texts in a drawing are in one of these two forms. */
private fun ByteArray.has(text: String) = listOf(Charsets.UTF_8, Charsets.UTF_16LE).any { set ->
    val find = text.toByteArray(set)
    (0..size - find.size).any { at -> find.indices.all { this[at + it] == find[it] } }
}

private fun redraw(name: String, bytes: ByteArray, logo: Drawing): ByteArray {
    val picture = xml(bytes)
    fun ResXmlElement.paths(): List<ResXmlElement> = elements.asSequence().toList().flatMap { if (it.name == "path") listOf(it) else it.paths() }
    fun ResXmlElement.line() = searchAttributeByResourceId(PATH_DATA).valueAsString
    val old = picture.documentElement.paths().filter { path -> logo.lines.any { path.line().startsWith(it) } }
    for (line in logo.lines) check(old.any { it.line().startsWith(line) }) { "$name has only a part of Chromium's logo" }
    fun ResXmlElement.draw(line: String, colour: Int?) {
        searchAttributeByResourceId(PATH_DATA).setValueAsString(line)
        colour?.let { getOrCreateAndroidAttribute("fillColor", FILL_COLOR).setTypeAndData(ValueType.COLOR_ARGB8, it) }
    }
    val (blades, ring) = shape(logo)
    // One colour stays the one it had, since it may follow the theme.
    if (logo.flat) old[0].draw(blades + ring, null) else { old[0].draw(blades, ALUMINIUM); old[1].draw(ring, TEAL) }
    old.drop(if (logo.flat) 1 else 2).forEach { it.removeSelf() }
    return picture.toBytes()
}

/** Our outline moved to where [logo] is: the three blades, then the ring. It's drawn around 45, 45 with radius 18. */
private fun shape(logo: Drawing): Pair<String, String> {
    val moved = Regex("([\\d.]+),([\\d.]+)").replace(String(art("outline.txt")).trim()) {
        val (x, y) = it.destructured
        "%.3f,%.3f".format(java.util.Locale.ROOT, logo.x + (x.toDouble() - 45) / 18 * logo.radius, logo.y + (y.toDouble() - 45) / 18 * logo.radius)
    }
    val parts = moved.split("Z").dropLast(1).map { it + "Z" }
    return parts.take(3).joinToString("") to parts.drop(3).joinToString("")
}
