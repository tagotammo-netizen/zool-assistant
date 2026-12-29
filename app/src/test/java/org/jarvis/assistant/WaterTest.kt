package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class WaterTest {
    @Test fun theWaterGoesRoundTheIsland() {
        for (c in listOf(1f, 20f, 60f, 120f)) {
            assertTrue("beside it", Water.around(c, 0f, 74f, 400f) >= 74f)
            assertEquals("far from it, straight on", c, Water.around(c, 5_000f, 74f, 400f), 1f)
        }
        val across = (1..20).map { Water.around(it * 8f, 30f, 74f, 400f) }
        assertEquals("lines never cross", across, across.sorted())
    }

    /** Read in the sun and by weak eyes: 4.5 to 1 at least. */
    @Test fun everyTextCanBeRead() {
        val white = 0xFFFFFFFF.toInt(); val bg = 0xFFE8F0E3.toInt(); val sand = 0xFFF3E8D0.toInt(); val ink = 0xFF12302C.toInt(); val muted = 0xFF47615A.toInt()
        val river = 0xFF0D5F63.toInt()
        for ((a, b) in listOf(ink to bg, ink to white, ink to sand, muted to bg, muted to white, river to bg, river to white, white to river, 0xFFC9441F.toInt() to white,
            white to 0xFFB3131F.toInt(), white to 0xFF1B6E45.toInt(), 0xFF1B6E45.toInt() to bg, 0xFF8A5200.toInt() to white, 0xFFB3131F.toInt() to bg))
            assertTrue("${Integer.toHexString(a)} on ${Integer.toHexString(b)}: ${Water.contrast(a, b)}", Water.contrast(a, b) >= 4.5)
    }
}
