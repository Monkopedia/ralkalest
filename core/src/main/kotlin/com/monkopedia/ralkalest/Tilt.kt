package com.monkopedia.ralkalest

import kotlin.math.abs
import kotlin.math.exp

/**
 * Where the light on the metal is, from the pull of gravity. 0 is where the drawings have it, and -1 and 1 are a whole
 * width to the left and right of that. It counts from how the phone was held at the first reading, so it starts at rest.
 */
class Tilt {
    var at = 0f
        private set
    private var target = 0f
    private var zero = Float.NaN
    private var turned = 0
    private var last = 0L

    /** Whether the light has got to where the phone's tilt puts it. */
    val resting get() = abs(target - at) < NEAR

    /**
     * Gravity along the phone's own axes in m/s², and how far the screen is turned, in quarters. True if the light has
     * to move. Turning the screen makes how it's held then the new start, and the light goes back to rest from where it is.
     */
    fun reading(x: Float, y: Float, quarters: Int): Boolean {
        val across = when (quarters and 3) { 1 -> -y; 2 -> -x; 3 -> y; else -> x }
        if (!across.isFinite()) return false
        if (zero.isNaN() || quarters != turned) { zero = across; turned = quarters; target = 0f; return !resting }
        val to = ((zero - across) / FULL).coerceIn(-1f, 1f)
        // A sensor is never quite still, even if the phone is.
        if (abs(to - target) >= STEP) target = to
        return !resting
    }

    /** The next frame, at [nanos]. True if the light moved, so never for more than 60 in a second. */
    fun frame(nanos: Long): Boolean {
        if (resting) { last = 0; return false }
        val since = nanos - last
        if (last != 0L && since < FRAME) return false
        // The first one after a rest has nothing to count from.
        val seconds = if (last == 0L || since > LATE) 1 / 60f else since / 1e9f
        last = nanos
        at += (target - at) * (1 - exp(-seconds / EASE))
        return true
    }

    /** No more frames will come for now. The light stays where it is. */
    fun pause() { last = 0 }

    private companion object {
        /** Four times gravity, so on its side is a quarter of a width, and 30 degrees from upright an eighth. */
        const val FULL = 39.2f
        /** About a third of a degree. */
        const val STEP = .0015f
        /** A pixel or so on a phone. */
        const val NEAR = .001f
        const val EASE = .084f
        /** A little less than a 60th of a second, since frames don't come exactly on time. */
        const val FRAME = 15_200_000L
        const val LATE = 50_000_000L
    }
}
