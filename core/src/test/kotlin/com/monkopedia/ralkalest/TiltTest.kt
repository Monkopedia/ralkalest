package com.monkopedia.ralkalest

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TiltTest {
    private var now = 1_000_000_000L

    /** Runs frames at [hertz] until the light rests. The places it was at, one for each that was drawn. */
    private fun Tilt.settle(hertz: Int = 60) = buildList {
        repeat(hertz * 5) { now += 1_000_000_000L / hertz; if (frame(now)) add(at) }
        assertTrue(resting)
    }

    @Test
    fun `starts at rest, however the phone is held`() {
        for (x in listOf(0f, 4f, -9.8f)) {
            val tilt = Tilt()
            assertFalse(tilt.reading(x, 3f, 0))
            assertEquals(0f, tilt.at)
            assertFalse(tilt.frame(now))
        }
    }

    @Test
    fun `follows a tilt without a jump, and stops`() {
        val tilt = Tilt()
        tilt.reading(0f, 9f, 0)
        assertTrue(tilt.reading(-4.9f, 9f, 0))
        val path = listOf(0f) + tilt.settle()
        assertEquals(.125f, path.last(), .002f)
        assertTrue(path.zipWithNext().all { (a, b) -> b > a && b - a < .025f })
        assertTrue(path.size < 60, "${path.size} frames")
        assertFalse(tilt.frame(now + 20_000_000))
    }

    @Test
    fun `a quarter of a width on its side, and never more than a whole one`() {
        val tilt = Tilt()
        tilt.reading(0f, 0f, 0)
        tilt.reading(9.8f, 0f, 0)
        assertEquals(-.25f, tilt.settle().last(), .002f)
        tilt.reading(100f, 0f, 0)
        assertEquals(-1f, tilt.settle().last(), .002f)
    }

    @Test
    fun `a phone that lies still draws nothing`() {
        val tilt = Tilt()
        val noise = Random(1)
        tilt.reading(0f, 0f, 0)
        repeat(3000) {
            assertFalse(tilt.reading(noise.nextFloat() * .08f - .04f, 0f, 0))
            now += 16_666_667
            assertFalse(tilt.frame(now))
        }
    }

    @Test
    fun `half a degree already moves it`() {
        val tilt = Tilt()
        tilt.reading(0f, 9.8f, 0)
        assertTrue(tilt.reading(-.0855f, 9.8f, 0))
        assertEquals(.0022f, tilt.settle().last(), .0011f)
    }

    @Test
    fun `draws 60 times a second at most, and is as quick on any screen`() {
        for (hertz in listOf(60, 90, 120, 144)) {
            val tilt = Tilt()
            tilt.reading(0f, 0f, 0)
            tilt.reading(-9.8f, 0f, 0)
            var drawn = 0
            repeat(hertz / 5) { now += 1_000_000_000L / hertz; if (tilt.frame(now)) drawn++ }
            assertTrue(drawn <= 13, "$drawn in a fifth of a second at $hertz Hz")
            assertTrue(abs(tilt.at - .225f) < .0125f, "${tilt.at} at $hertz Hz")
        }
    }

    @Test
    fun `turning the screen goes back to rest from where the light was`() {
        val tilt = Tilt()
        tilt.reading(0f, 9.8f, 0)
        tilt.reading(-4.9f, 9.5f, 0)
        tilt.settle()
        assertTrue(tilt.reading(9.8f, 0f, 1))
        assertEquals(.125f, tilt.at, .002f)
        assertEquals(0f, tilt.settle().last(), .002f)
    }

    @Test
    fun `the same way on the screen is the same way for the light`() {
        // Gravity along the phone's x and y once the right side of what's on the screen goes down.
        for ((quarters, x, y) in listOf(Triple(0, -4.9f, 0f), Triple(1, 0f, 4.9f), Triple(2, 4.9f, 0f), Triple(3, 0f, -4.9f))) {
            val tilt = Tilt()
            tilt.reading(0f, 0f, quarters)
            tilt.reading(x, y, quarters)
            assertEquals(.125f, tilt.settle().last(), .002f, "$quarters quarters")
        }
    }

    @Test
    fun `goes on from where it was after a pause`() {
        val tilt = Tilt()
        tilt.reading(0f, 0f, 0)
        tilt.reading(-4.9f, 0f, 0)
        tilt.settle()
        tilt.pause()
        val before = tilt.at
        now += 600_000_000_000
        assertFalse(tilt.reading(-4.9f, 0f, 0))
        tilt.reading(0f, 0f, 0)
        now += 16_666_667
        assertTrue(tilt.frame(now))
        assertTrue(before - tilt.at in 0f.. .025f)
    }
}
