package com.monkopedia.ralkalest.repack

import com.reandroid.arsc.chunk.TableBlock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

// What a phone doesn't need, taken out of the APK. Android runs the library and reads the texts
// straight from the APK, so a smaller APK is a smaller installed app.

private val PAGE_TEXTS = Regex("assets/(?:\\w+-)?locales(?:#lang_\\w+)?/([\\w-]+)\\.pak(?:\\+.*)?")

/** Chromium's own texts, one file for each language. It falls back to en-US where one is missing. */
fun isForeignText(entry: String): Boolean =
    PAGE_TEXTS.matchEntire(entry)?.groupValues?.get(1)?.let { it == "en-XA" || !(it == "en" || it.startsWith("en-")) } ?: false

/** Chromium's own texts in a language we keep. */
fun isEnglishText(entry: String): Boolean = PAGE_TEXTS.matches(entry) && !isForeignText(entry)

/** Drops every language but English from the resource table, and puts [name] in its texts. The ids stay, since the code uses them. */
fun keepEnglish(bytes: ByteArray, name: String): ByteArray {
    val table = TableBlock.load(ByteArrayInputStream(bytes))
    var dropped = 0
    for (pkg in table.listPackages()) {
        for (type in pkg.listSpecTypePairs()) {
            for (block in type.typeBlocks.asSequence().toList()) {
                val config = block.resConfig
                if (config.language in setOf(null, "", "en") && config.region != "XA") continue
                type.typeBlockArray.remove(block)
                dropped++
            }
        }
    }
    // Which texts are still used is only worked out on loading.
    val rest = TableBlock.load(ByteArrayInputStream(table.bytes()))
    rest.stringPool.removeUnusedStrings()
    val named = nameTexts(rest, name)
    val out = rest.bytes()
    println("resources: dropped $dropped foreign blocks, put our name in $named texts, ${bytes.size} -> ${out.size} bytes")
    return out
}

private fun TableBlock.bytes(): ByteArray {
    // The first pass still writes some offsets from before strings were removed.
    refresh(); refresh()
    return ByteArrayOutputStream().also { writeBytes(it) }.toByteArray()
}

private const val LOAD = 1
private const val EH_FRAME = 0x6474e550
private const val NOBITS = 8

/**
 * Cuts the stack unwinding tables out of a 64-bit library. They're only for describing a native
 * crash: Chromium is built without exceptions. No address changes. The segment that holds them
 * becomes two, with a hole between, and the second takes the program header that pointed at them.
 */
fun cutUnwindTables(elf: ByteArray): ByteArray {
    val b = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
    check(b.getInt(0) == 0x464c457f && elf[4].toInt() == 2) { "not a 64-bit library" }
    val phoff = b.getLong(32).toInt()
    val shoff = b.getLong(40).toInt()
    val headers = (0 until b.getShort(56)).map { i -> elf.copyOfRange(phoff + i * 56, phoff + (i + 1) * 56) }
    val sections = (0 until b.getShort(60)).map { shoff + it * 64 }
    val names = b.getLong(sections[b.getShort(62).toInt()] + 24).toInt()
    fun name(section: Int): String {
        val at = names + b.getInt(section)
        return String(elf, at, (at until elf.size).first { elf[it].toInt() == 0 } - at)
    }
    val tables = sections.filter { name(it) == ".eh_frame" || name(it) == ".eh_frame_hdr" }.sortedBy { b.getLong(it + 24) }
    if (tables.size != 2 || headers.none { it.i32(0) == EH_FRAME }) return elf.also { println("no unwind tables to cut") }
    val from = b.getLong(tables[0] + 24)
    val to = b.getLong(tables[1] + 24) + b.getLong(tables[1] + 32)
    // Only padding may stand between the two.
    check(b.getLong(tables[1] + 24) - b.getLong(tables[0] + 24) - b.getLong(tables[0] + 32) in 0..64) { "something stands between the unwind tables" }

    val align = headers.filter { it.i32(0) == LOAD }.maxOf { it.i64(48) }
    val cutFrom = (from + align - 1) / align * align
    val cutTo = to / align * align
    val cut = cutTo - cutFrom
    if (cut <= 0) return elf.also { println("unwind tables too small to cut") }
    val holder = headers.single { it.i32(0) == LOAD && it.i64(8) <= from && to <= it.i64(8) + it.i64(32) }
    // The hole has to end on a page in memory too, and file and memory offsets already agree page by page.
    val delta = holder.i64(16) - holder.i64(8)
    check(delta % align == 0L) { "the segment isn't aligned" }

    val first = holder.copyOf().also { it.i64(32, cutFrom - holder.i64(8)); it.i64(40, cutFrom - holder.i64(8)) }
    val second = holder.copyOf().also {
        it.i64(8, cutFrom)
        it.i64(16, cutTo + delta); it.i64(24, cutTo + delta)
        it.i64(32, holder.i64(8) + holder.i64(32) - cutTo); it.i64(40, holder.i64(8) + holder.i64(40) - cutTo)
    }
    val out = ByteArray((elf.size - cut).toInt())
    System.arraycopy(elf, 0, out, 0, cutFrom.toInt())
    System.arraycopy(elf, cutTo.toInt(), out, cutFrom.toInt(), (elf.size - cutTo).toInt())
    val o = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
    fun moved(offset: Long) = when { offset >= cutTo -> offset - cut; offset <= cutFrom -> offset; else -> cutFrom }

    // Loaders want the segments in address order, so the second half goes right after the first.
    val shifted = headers.filter { it.i32(0) != EH_FRAME }.flatMap { h ->
        if (h === holder) listOf(first, second) else listOf(h.copyOf().also { it.i64(8, moved(h.i64(8))) })
    }
    check(shifted.size == headers.size) { "${shifted.size} program headers in place of ${headers.size}" }
    shifted.forEachIndexed { i, h -> h.copyInto(out, phoff + i * 56) }
    val newShoff = moved(shoff.toLong()).toInt()
    o.putLong(40, newShoff.toLong())
    sections.forEachIndexed { i, old ->
        val s = newShoff + i * 64
        o.putLong(s + 24, moved(b.getLong(old + 24)))
        if (old in tables) o.putInt(s + 4, NOBITS)
    }
    println("unwind tables: cut $cut bytes at $cutFrom, ${elf.size} -> ${out.size} bytes")
    return out
}

private fun ByteArray.buffer() = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
private fun ByteArray.i32(at: Int) = buffer().getInt(at)
private fun ByteArray.i64(at: Int) = buffer().getLong(at)
private fun ByteArray.i64(at: Int, value: Long) { buffer().putLong(at, value) }
