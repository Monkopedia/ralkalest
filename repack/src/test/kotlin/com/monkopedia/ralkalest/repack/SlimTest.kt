package com.monkopedia.ralkalest.repack

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class SlimTest {
    @Test
    fun `keeps English texts only`() {
        val gone = listOf("assets/locales#lang_fr/fr.pak", "assets/locales/pt-BR.pak", "assets/locales#lang_en/en-XA.pak")
        val kept = listOf("assets/fallback-locales/en-US.pak", "assets/locales#lang_en/en-GB.pak", "assets/resources.pak", "lib/arm64-v8a/libchrome.so")
        assertEquals(gone, (gone + kept).filter(::isForeignText))
    }

    /** A library of three parts: 0x4000 bytes of data, unwinding tables up to [TEXT], then code and a data segment. */
    private fun library() = ByteArray(0x20200).also { bytes ->
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0x1000 until 0x20000) bytes[i] = (i / 0x1000).toByte()
        b.putInt(0, 0x464c457f); bytes[4] = 2
        b.putLong(32, 64); b.putLong(40, 0x20000)
        b.putShort(56, 3); b.putShort(60, 5); b.putShort(62, 4)
        fun header(i: Int, type: Int, offset: Long, address: Long, size: Long) = (64 + i * 56).let {
            b.putInt(it, type); b.putLong(it + 8, offset); b.putLong(it + 16, address); b.putLong(it + 24, address)
            b.putLong(it + 32, size); b.putLong(it + 40, size); b.putLong(it + 48, 0x4000)
        }
        header(0, 1, 0, 0, 0x18000); header(1, 1, 0x18000, 0x1c000, 0x8000); header(2, EH, 0x4000, 0x4000, 0x100)
        val names = "\u0000.eh_frame_hdr\u0000.eh_frame\u0000.text\u0000.shstrtab\u0000"
        names.toByteArray().copyInto(bytes, 0x201a0)
        fun section(i: Int, name: String, offset: Long, size: Long) = (0x20000 + i * 64).let {
            b.putInt(it, names.indexOf("\u0000$name\u0000") + 1); b.putInt(it + 4, 1)
            b.putLong(it + 16, offset); b.putLong(it + 24, offset); b.putLong(it + 32, size)
        }
        section(1, ".eh_frame_hdr", 0x4000, 0x100); section(2, ".eh_frame", 0x4100, TEXT - 0x4100L)
        section(3, ".text", TEXT.toLong(), 0x4000); section(4, ".shstrtab", 0x201a0, names.length.toLong())
    }

    /** What the loader would put in memory. */
    private fun loaded(elf: ByteArray) = ByteArray(0x24000).also { memory ->
        val b = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until b.getShort(56)) {
            val at = 64 + i * 56
            if (b.getInt(at) != 1) continue
            val from = b.getLong(at + 8).toInt()
            elf.copyInto(memory, b.getLong(at + 16).toInt(), from, from + b.getLong(at + 32).toInt())
        }
    }

    @Test
    fun `cuts the unwinding tables and moves nothing in memory`() {
        val before = library(); val after = cutUnwindTables(before)
        assertEquals(before.size - (TEXT - 0x4000), after.size)
        val a = loaded(before); val b = loaded(after)
        assertContentEquals(a.copyOfRange(TEXT, a.size), b.copyOfRange(TEXT, b.size))
        assertContentEquals(a.copyOfRange(0x1000, 0x4000), b.copyOfRange(0x1000, 0x4000))
        assertContentEquals(ByteArray(TEXT - 0x4000), b.copyOfRange(0x4000, TEXT))
        assertContentEquals(after, cutUnwindTables(after), "a second pass finds nothing to cut")
    }

    private companion object { const val EH = 0x6474e550; const val TEXT = 0x14000 }
}
