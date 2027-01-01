package com.monkopedia.ralkalest

import com.monkopedia.ralkalest.Onboarding.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OnboardingTest {
    @Test
    fun `goes through in order and waits for answers`() {
        var it = Onboarding().next()
        assertEquals(Step.USE, it.step)
        assertEquals(it, it.next())
        it = it.copy(use = Use.ALL).next()
        assertEquals(Step.TELL, it.step)
        assertEquals(it, it.next())
        it = it.copy(tell = Tell.NOTIFY).next()
        assertEquals(Step.CONNECT, it.step)
        assertEquals(Step.FINISH, it.next().step)
    }

    @Test
    fun `goes back the same way, and out at the start`() {
        val all = generateSequence(Onboarding(Step.FINISH, Use.AI, Tell.SHOW)) { it.back() }
        assertEquals(listOf(Step.FINISH, Step.CONNECT, Step.TELL, Step.USE, Step.WELCOME), all.map { it.step }.toList())
        assertNull(Onboarding().back())
    }

    @Test
    fun `changing one answer leads back to the end`() {
        val end = Onboarding(Step.FINISH, Use.AI, Tell.SHOW, later = true)
        assertEquals(end.copy(use = Use.ALL), end.edit(Step.USE).copy(use = Use.ALL).next())
        assertEquals(end, end.edit(Step.TELL).back())
    }

    @Test
    fun `without Android's permission the answer is the other one`() {
        val off = Onboarding(Step.TELL, Use.AI, Tell.NOTIFY).denied()
        assertEquals(Tell.SHOW, off.tell)
        assertEquals(Step.CONNECT, off.next().step)
        assertEquals(Step.TELL, off.back()!!.step)
        val late = Onboarding(Step.FINISH, Use.AI, Tell.SHOW).edit(Step.TELL).copy(tell = Tell.NOTIFY).denied()
        assertEquals(Step.FINISH, late.next().step)
    }

    @Test
    fun `is the same after being put away`() {
        val it = Onboarding(Step.TELL, Use.ALL, null, editing = true, later = true)
        assertEquals(it, Onboarding.at(it.place(), it.use, it.tell))
        assertEquals(Onboarding(), Onboarding.at(null, null, null))
        assertEquals(Step.WELCOME, Onboarding.at("GONE false false", null, null).step)
    }

    @Test
    fun `a start that showed nothing is tried again a day later, three times, and after an update`() {
        val hour = 60 * 60 * 1000L
        var tries = Tries(0, 0)
        var now = 1000 * hour
        assertEquals(true, tries.due(now, hour))
        repeat(2) {
            tries = tries.next(now, hour)
            assertEquals(false, tries.due(now, hour))
            assertEquals(false, tries.due(now + 23 * hour, hour))
            now += 24 * hour
            assertEquals(true, tries.due(now, hour))
        }
        tries = tries.next(now, hour)
        assertEquals(false, tries.due(now + 1000 * hour, hour))
        assertEquals(true, tries.due(now + 2 * hour, now + hour))
        assertEquals(Tries(1, now + 2 * hour), tries.next(now + 2 * hour, now + hour))
    }
}
