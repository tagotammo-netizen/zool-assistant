package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class MarksTest {
    private fun box(l: Int, t: Int, r: Int, b: Int) = Marks.Box(l, t, r, b)

    @Test fun numbersStayTheListsNumbers() {
        val m = Marks.place(listOf(box(0, 0, 200, 200), null, box(300, 0, 500, 200), box(5_000, 0, 5_100, 90)), 1080, 2400)
        assertEquals(listOf(1, 3), m.map { it.n })
    }

    @Test fun numbersAreInsideThePictureAndDoNotCoverEachOther() {
        val row = (0 until 8).map { box(it * 130, 2_300, it * 130 + 130, 2_400) }
        val nested = listOf(box(0, 500, 1080, 900), box(0, 500, 540, 900), box(0, 500, 300, 700))
        val m = Marks.place(row + nested, 1080, 2400)
        assertEquals(11, m.size)
        for (a in m) { assertTrue(a.badge.left >= 0 && a.badge.top >= 0 && a.badge.right <= 1080 && a.badge.bottom <= 2400)
            for (b in m) if (a.n < b.n) assertFalse("${a.n} on ${b.n}", a.badge.meets(b.badge)) }
    }

    @Test fun dotsAndWholePagesGetNone() {
        assertFalse(Marks.worth(box(0, 0, 1080, 2400), 1080, 2400)); assertFalse(Marks.worth(box(0, 0, 10, 10), 1080, 2400))
        assertTrue(Marks.worth(box(900, 100, 1020, 220), 1080, 2400))
    }

    @Test fun quickCommands() {
        for (c in listOf("اقفل التطبيق", "اقفل التطبيق ده", "اقفل البرنامج دا", "close this app")) assertEquals(c, Cmd.CloseApp, Commands.parse(c))
        for (c in listOf("التطبيق السابق", "ارجع للتطبيق السابق", "افتح التطبيق القبلو")) assertEquals(c, Cmd.LastApp, Commands.parse(c))
        assertEquals(Cmd.Global("home"), Commands.parse("اطلع من التطبيق")); assertEquals(Cmd.Global("back"), Commands.parse("ارجع"))
    }

    @Test fun aNamelessButtonIsJudgedByWhatItIs() {
        fun press(what: String) = AgentGuard.press(listOf(what, ""), "com.game", "لعبة", false)
        assertEquals(AgentGuard.Risk.ASK, press("")); assertEquals(AgentGuard.Risk.ASK, press("زر الإرسال")); assertEquals(AgentGuard.Risk.FREE, press("سهم يمين"))
        assertEquals("سهم", Agent.parseStep("{\"action\":\"tap\",\"n\":4,\"text\":\"سهم\"}")!!.text)
    }
}
