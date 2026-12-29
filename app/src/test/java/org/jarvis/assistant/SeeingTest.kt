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

    /** His report of the 29th, 22:41: every sentence that went wrong. */
    @Test fun theReportOfThe29th() {
        val his: (String) -> Boolean = { Commands.matchApp(it, listOf("YouTube", "WhatsApp", "الكاميرا")) != null }
        for (s in listOf("افتح اليوتيوب", "افتح يوتيوب", "افتح الواتساب", "افتح الكاميرا")) assertFalse(s, Commands.needsEyes(Commands.parseAll(s), true, his) { false })
        assertTrue("the video is still looked for", Commands.needsEyes(Commands.parseAll("شغل الفيديو الأول"), true, his) { false })
        assertEquals(Cmd.Media("pause"), Commands.parse("وقف اليوتيوب"))
        for (s in listOf("وقف الاجتماع", "وقف الاستماع", "أوقف الاجتماع")) assertEquals(s, Cmd.StopListening, Commands.parse(s))
        assertEquals("only alone", Cmd.Type("وقف الاجتماع"), Commands.parse("اكتب وقف الاجتماع"))
        assertTrue(Commands.isBareWrite("اكتب")); assertFalse(Commands.isBareWrite("اكتب سلام"))
        for (t in listOf("\u200Fجارٍ التحقق من رسائل جديدة.", "جارٍ التحقق من وجود رسائل جديدة", "Checking for new messages")) for (a in listOf("واتساب", "WhatsApp")) assertTrue("$a $t", RepeatFilter.isStatus(a, t))
        assertFalse("a person who writes the same", RepeatFilter.isStatus("محمد", "جارٍ التحقق من رسائل جديدة"))
        assertFalse("messages whose text is hidden", RepeatFilter.isStatus("واتساب", "رسالة جديدة"))
        assertTrue(GeminiChat.explain(GeminiChat.Answer.Fail(GeminiChat.Why.NO_NET, "timeout")).startsWith("النت بطيء"))
        assertTrue(GeminiChat.explain(GeminiChat.Answer.Fail(GeminiChat.Why.NO_NET, "Unable to resolve host")).startsWith("ما قدرت أوصل"))
    }
}
