package org.jarvis.assistant

import kotlin.math.pow
import kotlin.math.sin

/** How the water in the drawing runs. No Android classes, so it can be tested on the computer. */
object Water {
    /** The line where the two rivers touch is not straight. */
    fun meander(y: Float) = 5f * sin(y / 21 + 0.6f)

    /** How far from the middle a line of water is that would run at [c] if there were no island of radius [island], [y] above or below its centre. */
    fun around(c: Float, y: Float, island: Float, far: Float): Float {
        var lo = 0f; var hi = far
        repeat(30) {
            val m = (lo + hi) / 2; val r2 = m * m + y * y
            val v = if (r2 > island * island) m * (1 - island * island / r2) else 0f
            if (v < c) lo = m else hi = m
        }
        return (lo + hi) / 2
    }

    fun luminance(color: Int): Double {
        fun part(shift: Int): Double { val v = (color ushr shift and 0xFF) / 255.0; return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    fun contrast(a: Int, b: Int): Double { val x = luminance(a) + 0.05; val y = luminance(b) + 0.05; return maxOf(x, y) / minOf(x, y) }
}
