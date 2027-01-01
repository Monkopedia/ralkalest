package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/** repack <in.apk> <out.apk> <package> <label> <boot dex dir> <agent dex dir> [--harness]. Output still needs zipalign and signing. */
fun main(args: Array<String>) {
    if (args.size < 6) {
        System.err.println("usage: repack <in.apk> <out.apk> <package> <label> <boot dex dir> <agent dex dir> [--harness] [--target=N]")
        exitProcess(2)
    }
    val (input, output, newPackage, label, bootDir) = args
    val harness = "--harness" in args
    val target = args.firstOrNull { it.startsWith("--target=") }?.substringAfter('=')?.toInt()
    ZipFile(input).use { apk ->
        val manifest = AndroidManifestBlock.load(ByteArrayInputStream(apk.bytes("AndroidManifest.xml")))
        val old = editManifest(manifest, newPackage, label, harness)
        target?.let { println("targetSdk ${manifest.targetSdkVersion} -> $it"); manifest.targetSdkVersion = it }
        val manifestBytes = ByteArrayOutputStream().also { manifest.writeBytes(it) }.toByteArray()
        val table = TableBlock.load(ByteArrayInputStream(apk.bytes("resources.arsc")))
        for (name in VIEWS) checkNotNull(table.listPackages().first().getResource("id", name)) { "this Chromium has no view called $name, which our own parts look for" }
        val icon = newIcon(table, manifest) { apk.bytes(it) }
        val unwindable = apk.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") && it.endsWith("/libchrome.so") }.toSet()
        val logos = Logos()
        val switch = GeminiSwitch()
        val menu = MenuWindow(table.listPackages().first().getResource("id", "app_menu_list")!!.resourceId)
        var texts = 0
        val dexCount = generateSequence(1) { it + 1 }.takeWhile { apk.getEntry(dexName(it)) != null }.count()

        ZipOutputStream(File(output).outputStream().buffered(1 shl 20)).use { out ->
            for (entry in apk.entries()) {
                if (entry.name.startsWith("META-INF/") && entry.name.substringAfterLast('.') in setOf("RSA", "SF", "MF", "EC")) continue
                if (isForeignText(entry.name)) { texts++; continue }
                val bytes = when (entry.name) {
                    "AndroidManifest.xml" -> manifestBytes
                    "resources.arsc" -> keepEnglish(apk.bytes(entry.name), label).also { renameTablePackage(it, old, newPackage) }
                    in icon -> icon.getValue(entry.name)
                    in unwindable -> cutUnwindTables(apk.bytes(entry.name))
                    else -> if (isEnglishText(entry.name)) namePak(apk.bytes(entry.name), label) else menu.mark(entry.name, switch.replace(entry.name, logos.replace(entry.name, apk.bytes(entry.name))))
                }
                out.add(entry.name, bytes, entry.method)
            }
            val phone = apk.entries().asSequence().any { it.name.startsWith("lib/arm64-v8a/") }
            logos.check(phone)
            switch.check(phone)
            menu.check()
            File(bootDir, "classes.dex").let { out.add(dexName(dexCount + 1), it.readBytes(), ZipEntry.STORED) }
            val agent = File(args[5]).listFiles { f -> f.name.endsWith(".dex") }!!.sortedBy { it.name }
            agent.forEach { out.add("assets/ralkalest/${it.name}", it.readBytes(), ZipEntry.DEFLATED) }
            for (name in LOOK) out.add("assets/ralkalest/look/$name", art("look/$name"), ZipEntry.DEFLATED)
            out.add("assets/ralkalest/look/disc.png", art("icon/disc-390.png"), ZipEntry.STORED)
            println("page texts: dropped $texts languages")
            println("boot dex is ${dexName(dexCount + 1)}; agent dex: ${agent.joinToString { "${it.name} ${it.length()}" }}; harness: $harness")
        }
    }
}

/** Views of the browser that our own parts look for by name. */
private val VIEWS = listOf(
    "app_menu_list", "bottom_app_bar_container", "coordinator", "extra_button", "glic_menu_id", "menu_item_icon", "menu_item_text", "tab_switcher_button", "tab_switcher_view_holder",
    // Settings
    "action_bar", "app_bar_layout", "edge_to_edge_base_layout", "preferences_header", "recycler_view", "search_box", "settings_activity", "settings_content",
)

/** The theme's pictures and font, for the screens we add. */
private val LOOK = listOf("heroq-d.jpg", "heroq-l.jpg", "menuq-d.jpg", "menuq-l.jpg", "teal.jpg", "Sora.ttf", "Sora-OFL.txt")

private fun dexName(n: Int) = if (n == 1) "classes.dex" else "classes$n.dex"

private fun ZipFile.bytes(name: String) = getInputStream(getEntry(name)).use { it.readBytes() }

private fun ZipOutputStream.add(name: String, bytes: ByteArray, how: Int) {
    putNextEntry(ZipEntry(name).apply {
        method = how
        time = 315_550_800_000 // 1980, so builds don't differ by clock
        if (how == ZipEntry.STORED) {
            size = bytes.size.toLong()
            compressedSize = size
            crc = CRC32().apply { update(bytes) }.value
        }
    })
    write(bytes)
    closeEntry()
}

/**
 * Resource lookups by name use the app's package, so the table has to follow the rename. The name is
 * a fixed 128-character field, which is why this can patch in place instead of rebuilding 34 MB.
 */
fun renameTablePackage(table: ByteArray, old: String, new: String) {
    fun u16(at: Int) = (table[at].toInt() and 0xff) or ((table[at + 1].toInt() and 0xff) shl 8)
    fun u32(at: Int) = u16(at) or (u16(at + 2) shl 16)
    var at = u16(2) // past the table header
    var patched = 0
    while (at < table.size) {
        if (u16(at) == 0x0200) {
            val name = String(CharArray(128) { u16(at + 12 + it * 2).toChar() }).substringBefore('\u0000')
            println("resource package: $name")
            if (name == old) {
                for (i in 0 until 128) {
                    val c = new.getOrElse(i) { '\u0000' }.code
                    table[at + 12 + i * 2] = c.toByte()
                    table[at + 13 + i * 2] = (c shr 8).toByte()
                }
                patched++
            }
        }
        at += u32(at + 4)
    }
    println("resource packages renamed: $patched")
}
