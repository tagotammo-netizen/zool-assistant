package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class SeeingTest {
    private val apps = setOf("يوتيوب", "الواتساب", "الفيديو", "الكاميرا")
    private fun eyes(s: String, inApp: Boolean = true, screen: Set<String> = emptySet()) =
        Commands.needsEyes(Commands.parseAll(s), inApp, { it in apps }, { it in screen })

    /** His own sentences: none is the name of an app. */
    @Test fun whatIsOnTheScreenIsLookedFor() {
        for (s in listOf("شغل الفيديو الأول", "افتح يوتيوب شغل الفيديو الأول", "افتح يوتيوب وشغل الفيديو الأول", "شغل كده", "شغل الفيديو", "شغل فيديو",
            "افتح الفيديو التاني", "افتح أول محادثة", "اضغط على الفيديو الأول", "افتح الواتساب اللي على اليمين")) assertTrue(s, eyes(s))
        assertTrue("from the home screen too", eyes("افتح يوتيوب شغل الفيديو الأول", inApp = false))
        assertEquals("يوتيوب", Commands.appBefore("يوتيوب شغل الفيديو الاول"))
    }

    @Test fun theQuickCommandsStayQuick() {
        for (s in listOf("افتح يوتيوب", "افتح الواتساب", "كم الساعة", "شغل فيديو محمد وردي", "انزل", "ارجع", "وقف الفيديو", "ولع الكشاف", "الارقام", "شغل القرآن")) assertFalse(s, eyes(s))
        assertFalse("a button that is there is pressed at once", eyes("اضغط على اشتراك", screen = setOf("اشتراك")))
        assertFalse("an app that is not there, at home: said plainly", eyes("افتح تطبيق ما موجود", inApp = false))
        assertNull(Commands.appBefore("يوتيوب")); assertNull(Commands.appBefore("شغل"))
    }

    @Test fun withoutTheWakeWordNothingThatReachesOthers() {
        for (s in listOf("اتصل بأحمد", "ارسل رسالة لأحمد تقول جاي", "ارسل", "طفي المروحة")) assertFalse(s, Commands.parse(s)?.let { Commands.followable(it) } ?: false)
        for (s in listOf("انزل", "ارجع", "شغل الفيديو الأول", "اضغط على بحث")) assertTrue(s, Commands.followable(Commands.parse(s)!!))
    }

    @Test fun theLastStepSavesAQuestion() {
        assertTrue(Agent.parseStep("{\"action\":\"tap\",\"n\":3,\"last\":true}")!!.last); assertFalse(Agent.parseStep("{\"action\":\"tap\",\"n\":3}")!!.last)
        assertTrue(Agent.observation("a", "التاني", emptyList(), emptyList(), 1, "", listOf("The person said: شغل الفيديو الأول")).contains("Just before: The person said: شغل الفيديو الأول"))
    }
}
