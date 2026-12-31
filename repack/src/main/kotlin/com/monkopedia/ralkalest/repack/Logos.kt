package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.xml.ResXmlElement
import com.reandroid.arsc.value.ValueType
import com.reandroid.json.JSONArray
import com.reandroid.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64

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
    Drawing(12.0, 12.0, 9.0, true, "M6.919,10.699C7.207,9.57", "M20.174,8.25H15.671", "M13.416,17.051C12.295", "M12,15.75C14.071,15.75"),
    Drawing(12.0, 12.0, 12.0, false, "M12,17.995C15.314,17.995", "M17.196,15L12.005,23.99", "M6.804,15L1.613,6.01", "M12,16.75C14.623,16.75", "M12,6H22.381C21.33"),
    Drawing(15.97, 15.25, 8.0, false, "M15.9683 19.2531C18.1774", "M12.5044 17.2539L9.04085", "M19.4323 17.2538L15.9687", "M15.9684 18.4206C17.7173", "M15.9682 11.2539H22.8953"),
    // On a tile, and in the middle of illustrations.
    Drawing(20.0, 20.0, 10.0, true, "M16,20.075C16,21.175 16.392"),
    Drawing(31.0, 31.0, 14.17, true, "M25.333,31.106C25.333,32.665"),
    Drawing(36.0, 36.0, 12.0, true, "M29.226,34.265C29.61,32.76", "M46.898,31H40.895C42.007", "M37.889,42.735C36.393", "M36,41C38.761,41 41,38.761"),
    Drawing(65.0, 65.0, 16.0, true, "M56.798 62.83C57.2813", "M67.1971 73.2332C65.3916", "M71.02 59.03C72.3408", "M65 71.0303C68.3137"),
    Drawing(
        100.65, 50.78, 26.38, false, "M77.8086,37.5884L81.4486", "M100.649,77.1598L108.439", "M123.498,37.5881H100.658", "M100.649,63.9698C107.934",
        "M100.649,61.4903C106.564", "M127.029,50.7795C126.959", "M127.03,50.7802C127.03,39.1502",
    ),
    Drawing(81.5, 74.5, 19.6, false, "M81.5,84.3C86.91,84.3", "M81.5,64.7H98.47C96.75", "M81.5,82.26C85.78", "M89.99,79.4L81.5,94.1", "M73.01,79.4L64.53,64.7"),
    Drawing(200.22, 148.89, 29.9, false, "M200.22,163.83C208.47", "M200.22,160.76C206.77", "M213.16,156.37L200.23", "M187.28,156.37L174.35", "M200.22,133.96H226.07"),
    Drawing(206.41, 213.36, 22.4, true, "M195.1,219.95L195.1,219.95C196.55"),
    Drawing(189.0, 66.0, 21.0, false, "M189,76.5C194.8,76.5", "M189,74.31C193.59", "M179.91,71.25L170.82", "M198.09,71.25L189,87", "M189,55.5H207.18"),
    Drawing(204.32, 132.18, 33.7, false, "M204.32,149.04C213.63", "M204.32,145.57C211.71", "M218.92,140.62L204.33", "M189.71,140.62L175.12", "M204.32,115.32H233.5"),
    Drawing(187.79, 129.8, 33.7, false, "M187.79,146.65C197.1", "M187.79,143.18C195.19", "M202.4,138.23L187.8", "M173.18,138.23L158.59", "M187.79,112.93H216.97"),
)

/** Our picture for each of theirs, by the start of its SHA-256. */
private val PICTURES = mapOf(
    "ef6068737240e2f7" to "flat-24", "f666c8b2fd04a2b1" to "flat-36", "b983b3a0d099e0eb" to "flat-48", "1cd9ed53d7fc992a" to "flat-72",
    "314c4651631bd340" to "disc-130", "313ff7a636fe258a" to "disc-194", "337246b5b7d70102" to "disc-260", "84d45cb4cbf533e7" to "disc-390",
    "6612f8d42ba1e0f1" to "grey-16", "fd7e92a5048e0b1e" to "grey-24", "f650e3bec7d52c06" to "grey-32", "f1945a88e16709c0" to "grey-48",
    "82819e289655934c" to "name-103-light", "5b61d7ee951c30bf" to "name-155-light", "d072904f754f0dcb" to "name-206-light", "1d387467467c6eff" to "name-309-light",
    // On pages of the browser's own, such as chrome://version.
    "8a9918695448c559" to "disc-16", "32ea0cf8a4f67b8f" to "disc-16", "a393eac540413ebb" to "disc-16", "7a431699c78af352" to "disc-24",
    "c29f2c754d619246" to "disc-32", "9fef85f58e6e4a2c" to "disc-32", "926700351f770f2a" to "disc-64", "aa7f129dcfe02276" to "disc-64",
    "ea2d5a7c15ae1e03" to "disc-128", "e14120fdefb8eb45" to "disc-256",
    "fd2ba439f3aad0b5" to "name-97-light", "655d7d7e6d0b2997" to "name-97-dark", "91f827498cde94ab" to "name-194-light", "23195e26c92c275e" to "name-194-dark",
    "62c749f619fed78d" to "name-171-light", "c7ca9560cc2f68e2" to "name-171-dark", "5e0c309f31081c99" to "name-342-light", "06811b84f9b49e06" to "name-342-dark",
)

/**
 * A logo that moves: the group of layers [group] in the file holds it, around ([x], [y]), and the layers
 * named in [parts] are the rest of it.
 */
internal class Animation(val group: String, val x: Double, val y: Double, val radius: Double, vararg val parts: String)

/** By fingerprint, like [PICTURES]. */
private val ANIMATIONS = mapOf(
    // On the sign-in screens. Ours keeps the turning and shrinking of the red blade.
    "a22df5c8d137d674" to Animation("comp_1", 47.5, 47.5, 47.5, "blue", "center", "yellow", "green"),
    // Google Chrome's own logo, in colour.
    "6bb930ae3979f064" to Animation("comp_3", 37.8, 37.7, 37.6),
    "a48a55f835055d1f" to Animation("comp_1", 88.0, 88.0, 81.7),
)

/** How many F-Droid's build has, which is the one for phones. */
private const val DRAWN = 20
private const val PICTURED = 35
private const val ANIMATED = 3

/** [ours] gives our picture for one of theirs, or null. */
class Logos(private val ours: (ByteArray) -> ByteArray? = ::ourPicture) {
    private var drawn = 0
    private var pictured = 0
    private var animated = 0

    /** The file with our logo in place of Chromium's, or the same file if it has none. */
    fun replace(name: String, bytes: ByteArray): ByteArray = when {
        name.startsWith("res/") && name.endsWith(".xml") -> DRAWINGS.firstOrNull { bytes.has(it.lines[0]) }?.let { drawn++; redraw(name, bytes, it) } ?: bytes
        name.startsWith("res/") && name.endsWith(".json") -> ANIMATIONS[fingerprint(bytes)]?.let { animated++; animate(bytes, it) } ?: bytes
        name.startsWith("res/") -> picture(bytes) ?: bytes
        // Android adds the version to the name.
        name.startsWith("assets/") && ".pak" in name && "locales" !in name -> repack(name, bytes)
        else -> bytes
    }

    /** Stops a [phone] build if a known logo is gone: a new Chromium then probably draws it differently. The builds for tests have fewer. */
    fun check(phone: Boolean) {
        println("logos: replaced $drawn drawings, $pictured pictures and $animated animations")
        if (phone) check(drawn >= DRAWN && pictured >= PICTURED && animated >= ANIMATED) {
            "expected $DRAWN drawings, $PICTURED pictures and $ANIMATED animations of Chromium's logo; see Logos.kt"
        }
    }

    private fun picture(bytes: ByteArray) = ours(bytes)?.also { pictured++ }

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

private fun ourPicture(bytes: ByteArray): ByteArray? = PICTURES[fingerprint(bytes)]?.let { art("icon/$it.png") }

private fun fingerprint(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }

/** A Lottie file with our picture as the only layer in [logo]'s group, so it moves the way the group does. */
internal fun animate(file: ByteArray, logo: Animation): ByteArray {
    val all = JSONObject(String(file))
    val assets = all.getJSONArray("assets")
    fun objects(list: JSONArray) = (0 until list.length()).map { list.getJSONObject(it) }
    fun fixed(value: Any) = JSONObject().put("a", 0).put("k", value)
    fun three(x: Double, y: Double, z: Double) = fixed(JSONArray(listOf(x, y, z)))
    val groups = objects(assets).filter { it.has("layers") }
    val group = groups.single { it.getString("id") == logo.group }
    val old = group.getJSONArray("layers").getJSONObject(0)
    val scale = logo.radius / (SIZE / 2) * 100
    val place = JSONObject().put("o", fixed(100)).put("r", fixed(0)).put("p", three(logo.x, logo.y, 0.0))
        .put("a", three(SIZE / 2, SIZE / 2, 0.0)).put("s", three(scale, scale, 100.0))
    val ours = JSONObject().put("ddd", 0).put("ind", 1).put("ty", 2).put("nm", "Ralkalest").put("refId", "ralkalest").put("sr", 1)
        .put("ks", place).put("ao", 0).put("ip", old.get("ip")).put("op", old.get("op")).put("st", 0).put("bm", 0)
    group.put("layers", JSONArray(listOf(ours)))
    for (g in groups) g.put("layers", JSONArray(objects(g.getJSONArray("layers")).filter { it.optString("nm") !in logo.parts }))
    // The pictures it was made of aren't used any more.
    val used = groups.flatMap { g -> objects(g.getJSONArray("layers")).map { it.optString("refId") } }
    val picture = "data:image/png;base64," + Base64.getEncoder().encodeToString(art("icon/disc-${SIZE.toInt()}.png"))
    val kept = objects(assets).filter { it.has("layers") || it.getString("id") in used }
    all.put("assets", JSONArray(kept + JSONObject().put("id", "ralkalest").put("w", SIZE.toInt()).put("h", SIZE.toInt()).put("u", "").put("p", picture).put("e", 1)))
    return all.toString().toByteArray()
}

private const val SIZE = 390.0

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
    fun first(start: String) = old.first { it.line().startsWith(start) }
    fun ResXmlElement.draw(line: String, colour: Int?) {
        searchAttributeByResourceId(PATH_DATA).setValueAsString(line)
        colour?.let { getOrCreateAndroidAttribute("fillColor", FILL_COLOR).setTypeAndData(ValueType.COLOR_ARGB8, it) }
    }
    val (blades, ring) = shape(logo)
    // One colour stays the one it had, since it may follow the theme.
    val kept = if (logo.flat) listOf(first(logo.lines[0]).apply { draw(blades + ring, null) }) else
        listOf(first(logo.lines[0]).apply { draw(blades, ALUMINIUM) }, first(logo.lines[1]).apply { draw(ring, TEAL) })
    old.filter { path -> kept.none { it === path } }.forEach { it.removeSelf() }
    return picture.toBytes()
}

/** Our outline moved to where [logo] is: the three blades, then the ring. It's drawn around 45, 45 with radius 18. */
private fun shape(logo: Drawing): Pair<String, String> {
    val moved = Regex("([\\d.]+),([\\d.]+)").replace(String(art("icon/outline.txt")).trim()) {
        val (x, y) = it.destructured
        "%.3f,%.3f".format(java.util.Locale.ROOT, logo.x + (x.toDouble() - 45) / 18 * logo.radius, logo.y + (y.toDouble() - 45) / 18 * logo.radius)
    }
    val parts = moved.split("Z").dropLast(1).map { it + "Z" }
    return parts.take(3).joinToString("") to parts.drop(3).joinToString("")
}
