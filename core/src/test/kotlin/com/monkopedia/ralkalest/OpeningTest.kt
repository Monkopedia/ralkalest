package com.monkopedia.ralkalest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpeningTest {
    private val tried = mutableListOf<String>()
    private val failures = mutableListOf<Exception>()
    private fun way(name: String, does: () -> Boolean) = { tried += name; does() }
    private val locked = way("locked") { throw SecurityException("not for others") }
    private val removed = way("removed") { throw IllegalStateException("gone") }
    private val missing = way("missing") { false }
    private val works = way("works") { true }

    @Test
    fun `goes on after one that fails or isn't there`() {
        assertTrue(firstToOpen(failures::add, locked, removed, missing, works))
        assertEquals(listOf("locked", "removed", "missing", "works"), tried)
        assertEquals(2, failures.size)
    }

    @Test
    fun `opens only one`() {
        assertTrue(firstToOpen(failures::add, works, locked))
        assertEquals(listOf("works"), tried)
    }

    @Test
    fun `says when nothing opened`() {
        assertFalse(firstToOpen(failures::add, missing, removed, locked))
    }
}
