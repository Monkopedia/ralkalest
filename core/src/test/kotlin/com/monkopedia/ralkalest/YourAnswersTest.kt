package com.monkopedia.ralkalest

import kotlin.test.Test
import kotlin.test.assertEquals

class YourAnswersTest {
    private fun lines(use: String?, tell: String?, blocked: Boolean = false) = yourAnswers(use, tell, blocked).map { it.line to it.now }

    @Test
    fun `says what was answered`() {
        assertEquals(listOf("Used for" to "All my browsing", "When a tab is waiting" to "Send a notification"), lines("ALL", "NOTIFY"))
        assertEquals(listOf("Used for" to "Just AI control", "When a tab is waiting" to "Just show it in Ralkalest"), lines("AI", "SHOW"))
    }

    @Test
    fun `someone without answers has none chosen for them`() {
        assertEquals(listOf("Not chosen yet", "Not chosen yet"), lines(null, null).map { it.second })
        assertEquals("Not chosen yet", lines("from a later version", null).first().second)
    }

    @Test
    fun `doesn't promise a notification that Android holds back`() {
        assertEquals("Notifications are off", lines("ALL", "NOTIFY", blocked = true).last().second)
        // Asked and refused, which leaves the other answer.
        assertEquals("Just show it in Ralkalest", lines("ALL", "SHOW", blocked = true).last().second)
        assertEquals("All my browsing", lines("ALL", "NOTIFY", blocked = true).first().second)
    }

    /** What the onboarding saves: the names of its Use and Tell. */
    @Test
    fun `has the onboarding's names`() {
        assertEquals(mapOf("use" to listOf("AI", "ALL"), "tell" to listOf("NOTIFY", "SHOW")), yourAnswers(null, null, false).associate { q -> q.name to q.answers.map { it.name } })
    }
}
