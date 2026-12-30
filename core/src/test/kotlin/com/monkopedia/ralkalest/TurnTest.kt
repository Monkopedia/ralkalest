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
}
