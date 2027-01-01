package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class AskTextTest {
    @Test fun whatIsSaidToTheCard() {
        for ((s, a) in listOf("اشرحو" to AskText.Act.EXPLAIN, "يا زول اشرحو لي" to AskText.Act.EXPLAIN, "ترجم" to AskText.Act.TRANSLATE, "لخّصو" to AskText.Act.SHORTEN,
            "اقراهو" to AskText.Act.READ, "صلّح الكتابة" to AskText.Act.FIX, "بدّلو" to AskText.Act.REPLACE, "انسخ الرد" to AskText.Act.COPY, "اقفل" to AskText.Act.CLOSE)) assertEquals(s, a, AskText.heard(s))
        for (a in AskText.Act.entries) assertEquals("the button's own words", a, AskText.heard(a.title))
        for (s in listOf("افتح يوتيوب", "اقفل الواي فاي", "ترجم صباح الخير", "ساعدوني", "اقرا الإشعارات", "انسخ الرابط")) assertNull(s, AskText.heard(s))
    }

    @Test fun longTextAndAnswers() {
        val (t, cut) = AskText.cut("كلمة ".repeat(3_000)); assertTrue(cut); assertTrue(t.length <= AskText.MOST && t.endsWith("كلمة"))
        assertEquals("سلام" to false, AskText.cut("سلام"))
        assertEquals("الرد", AskText.answer("<think>x</think> **الرد** ")); assertEquals("", AskText.answer(null))
        assertTrue("English" in AskText.system(AskText.Act.TRANSLATE, "صباح الخير")); assertTrue("Sudanese" in AskText.system(AskText.Act.TRANSLATE, "good morning"))
        for (a in AskText.Act.entries.filter { it.cloud }) assertTrue("never instructions" in AskText.system(a, "x"))
    }
}
