package com.monkopedia.ralkalest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class TurnTest {
    @Test
    fun `waiting ends when the person hands back, and not before`() = runBlocking {
        val turn = Turn()
        turn.give("Sign in")
        assertEquals("Sign in", turn.asked)
        assertFalse(turn.awaitHandBack(50))
        launch { delay(50); turn.handBack() }
        assertTrue(turn.awaitHandBack(5_000))
        assertNull(turn.asked)
    }

    @Test
    fun `remembers that the person didn't do it, until the next turn`() {
        val turn = Turn()
        turn.give("Sign in")
        turn.handBack(undone = true)
        assertTrue(turn.declined)
        assertTrue(turn.unheard)
        turn.give("Sign in")
        assertFalse(turn.declined)
        turn.handBack()
        assertFalse(turn.declined)
    }

    @Test
    fun `asking the same thing again is a new turn`() {
        val turn = Turn()
        turn.give("Sign in")
        val first = turn.current.value
        turn.give("Sign in")
        assertTrue(first !== turn.current.value)
    }
}
