package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test
import java.util.Collections

class LiveTalkTest {
    private class Seen : LiveTalk.Events {
        val log: MutableList<String> = Collections.synchronizedList(ArrayList())
        var tool: (String, String, Map<String, String>) -> Unit = { _, _, _ -> }
        override fun ready() { log.add("ready") }
        override fun voice(pcm24k: ByteArray) { log.add("voice ${pcm24k.size}") }
        override fun interrupted() { log.add("interrupted") }
        override fun heard(text: String) { log.add("heard $text") }
        override fun said(text: String) { log.add("said $text") }
        override fun turnOver() { log.add("over") }
        override fun tool(id: String, name: String, args: Map<String, String>) { log.add("tool $name $args"); tool.invoke(id, name, args) }
        override fun cancelled(ids: List<String>) { log.add("cancelled $ids") }
        override fun ended(why: GeminiEar.Refused?) { log.add("ended ${why?.busy} ${why?.keyWrong}") }
        fun wait(what: String) { val end = System.nanoTime() + 6_000_000_000L; while (System.nanoTime() < end) { if (log.toList().any { it.startsWith(what) }) return; Thread.sleep(10) }; fail("no $what in $log") }
    }
    private val ready = """{"setupComplete":{}}"""
    private fun talk(f: GeminiEarTest.Fake, e: Seen) = LiveTalk(e, "127.0.0.1", f.server.localPort, tls = false)

    @Test fun aWholeTurn() {
        val f = GeminiEarTest.Fake { _, m -> when {
            m.contains("\"setup\"") -> listOf(ready)
            m.contains("audio/pcm") -> listOf("""{"serverContent":{"inputTranscription":{"text":"كم الساعة"}}}""",
                """{"toolCall":{"functionCalls":[{"id":"c1","name":"act","args":{"action":"tap","n":7}}]}}""")
            m.contains("toolResponse") -> listOf("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAAA"}}]},"outputTranscription":{"text":"تلاتة"}}}""",
                """{"serverContent":{"turnComplete":true}}""")
            else -> emptyList() } }
        val e = Seen(); val t = talk(f, e)
        e.tool = { id, name, _ -> t.answer(id, name, "قال \"تم\"\nسطر") }
        t.start("k", "أنت زول"); e.wait("ready")
        t.audio(ByteArray(3200)); e.wait("over"); t.stop()
        assertTrue("${e.log}", "tool act {action=tap, n=7}" in e.log)
        assertTrue("voice 3" in e.log && "said تلاتة" in e.log && "heard كم الساعة" in e.log)
        val answer = GeminiChat.Json.parse(f.seen.first { it.contains("toolResponse") }) as Map<*, *>
        assertTrue(answer.toString().contains("id=c1"))
    }

    @Test fun googleAsksForANewConnectionAndTheTalkGoesOn() {
        val f = GeminiEarTest.Fake { c, m -> when {
            m.contains("\"setup\"") && c == 1 -> listOf(ready, """{"sessionResumptionUpdate":{"newHandle":"H1","resumable":true}}""", """{"goAway":{"timeLeft":"5s"}}""")
            m.contains("\"setup\"") -> listOf(ready, """{"serverContent":{"outputTranscription":{"text":"لسه معاك"}}}""")
            else -> emptyList() } }
        val e = Seen(); val t = talk(f, e)
        t.start("k", "s"); e.wait("said لسه معاك"); t.stop()
        assertTrue("picked up where it was", f.seen.last { it.contains("\"setup\"") }.contains("\"handle\":\"H1\""))
        assertEquals("greets once", 1, e.log.count { it == "ready" })
    }

    @Test fun theFreeLimitEndsItAtOnce() {
        val f = GeminiEarTest.Fake { _, _ -> listOf("CLOSEYou exceeded your current quota") }
        val e = Seen(); talk(f, e).start("k", "s"); e.wait("ended true")
        assertEquals("each model once, none twice", LiveTalk.MODELS.size, f.connections)
    }

    @Test fun whenTheDailyTalksAreUsedUpTheNextModelTalks() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains(LiveTalk.MODELS[0])) listOf("CLOSEYou exceeded your current quota") else listOf(ready) }
        val e = Seen(); val t = talk(f, e); t.start("k", "s", "Kore"); e.wait("ready"); t.stop()
        assertFalse(e.log.any { it.startsWith("ended") })
        assertTrue(f.seen.last().contains("\"voiceName\":\"Kore\""))
    }

    @Test fun anOlderModelWhenTheNewestIsNotThere() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains(LiveTalk.MODELS[0])) listOf("CLOSEmodels/x is not found for API version v1beta") else listOf(ready) }
        val e = Seen(); val t = talk(f, e); t.start("k", "s"); e.wait("ready"); t.stop()
        assertTrue(f.seen.any { it.contains(LiveTalk.MODELS[1]) })
    }

    @Test fun aLostNetworkIsGivenUpAfterAFewTries() {
        val f = GeminiEarTest.Fake { _, _ -> null }
        val e = Seen(); talk(f, e).start("k", "s"); e.wait("ended")
        assertEquals(3, f.connections)
    }

    @Test fun theSetupIsProperJson() {
        val s = GeminiChat.Json.parse(LiveTalk.setup("m", "قل \"نعم\"\nوبس", "h")) as Map<*, *>
        val setup = s["setup"] as Map<*, *>
        val tools = ((setup["tools"] as List<*>)[0] as Map<*, *>)["functionDeclarations"] as List<*>
        assertEquals(listOf("command", "feature", "look", "act", "point", "confirm", "end_talk"), tools.map { (it as Map<*, *>)["name"] })
        assertTrue(tools.all { (it as Map<*, *>)["behavior"] == "BLOCKING" })
    }

    /** Sending depends on this: only a clear yes is a yes. */
    @Test fun onlyAClearYesIsAYes() {
        for (y in listOf("نعم", "أيوه أرسلها", "تمام يا زول", "Yes.", "ايوا طوالي")) assertEquals(y, true, LiveTalk.answerIn(y))
        for (n in listOf("لا", "لا ما ترسلها", "لا تمام كدا بس ما ترسل", "استنى", "no wait")) assertEquals(n, false, LiveTalk.answerIn(n))
        for (u in listOf("", "ما ترسلها", "الساعة كم", "ما عارف", "قول ليهو نعم أنا جاي بكرة الصباح مع أخوي إن شاء الله")) assertNull(u, LiveTalk.answerIn(u))
    }

    @Test fun pointingToAButton() {
        assertEquals(Cmd.Point("الارسال"), Commands.parse("وين زر الارسال"))
        assertEquals(Cmd.Point("رجوع"), Commands.parse("وريني زر رجوع"))
        assertTrue(Commands.parse("وين القبلة") !is Cmd.Point)
    }

    @Test fun goodbyeAndHowToStart() {
        assertTrue(LiveTalk.isGoodbye("خلاص.")); assertTrue(LiveTalk.isGoodbye("مع السلامة يا زول".removeSuffix(" يا زول")))
        assertFalse(LiveTalk.isGoodbye("خلاص افتح الواتساب"))
        assertEquals(Cmd.Talk(true), Commands.parse("المحادثة الحية")); assertEquals(Cmd.Talk(true), Commands.parse("اتكلم معاي"))
        assertEquals(Cmd.Talk(false), Commands.parse("اقفل المحادثة"))
    }

    /** The commands the model is told about must be ones Zol knows. */
    @Test fun theCommandsTaughtToTheModelWork() {
        for (c in listOf("افتح الواتساب", "اتصل ب احمد", "ارسل رساله ل احمد تقول جاي", "ارسل لاحمد واتساب تقول جاي", "رد بتمام", "منبه الساعه 7 30", "موقت 5 دقائق",
            "ذكرني بالدوا الساعه 8", "ولع المروحه", "ولع الكشاف", "علي الصوت", "اقرا الاشعارات", "البطاريه", "كم الساعه", "الصلاه الجايه", "شغل سوره الكهف", "التقط صوره", "الرئيسيه", "ارجع"))
            assertEquals(c, 1, Commands.parseAll(c).size)
    }

    /** Zol works on something, the connection is renewed meanwhile: the answer must reach the model, or it waits for ever. */
    @Test fun anAnswerIsNotLostWhenTheConnectionIsRenewed() {
        val f = GeminiEarTest.Fake { c, m -> when {
            m.contains("\"setup\"") && c == 1 -> listOf(ready, """{"sessionResumptionUpdate":{"newHandle":"H1","resumable":true}}""",
                """{"toolCall":{"functionCalls":[{"id":"c1","name":"act","args":{"action":"home"}}]}}""", """{"goAway":{"timeLeft":"1s"}}""")
            m.contains("\"setup\"") -> listOf(ready, """{"serverContent":{"outputTranscription":{"text":"رجعت"}}}""")
            else -> emptyList() } }
        val e = Seen(); val t = talk(f, e)
        t.start("k", "s"); e.wait("tool act"); e.wait("said رجعت")
        t.answer("c1", "act", "DID IT")
        val end = System.nanoTime() + 3_000_000_000L
        while (System.nanoTime() < end && f.seen.none { it.contains("DID IT") }) Thread.sleep(10)
        t.stop()
        val got = f.seen.first { it.contains("DID IT") }
        assertTrue(got, got.contains("realtimeInput") && got.contains("act"))
    }

    @Test fun anotherModelIsToldWhatWasSaid() {
        val f = GeminiEarTest.Fake { c, m -> when {
            m.contains("\"setup\"") && c == 1 -> listOf(ready, """{"serverContent":{"inputTranscription":{"text":"افتح الواتساب"}}}""", """{"serverContent":{"turnComplete":true}}""", "CLOSEquota exceeded")
            m.contains("\"setup\"") -> listOf(ready, """{"serverContent":{"outputTranscription":{"text":"معاك"}}}""")
            else -> emptyList() } }
        val e = Seen(); val t = talk(f, e); t.start("k", "s"); e.wait("said معاك"); t.stop()
        assertTrue(f.seen.last { it.contains("\"setup\"") }.contains("افتح الواتساب"))
    }

    @Test fun stoppingTheWordsIsNotEndingTheTalk() {
        assertTrue(LiveTalk.isFarewell("طيب، وقف المحادثة.")); assertTrue(LiveTalk.isFarewell("مع السلامة"))
        assertFalse(LiveTalk.isFarewell("خلاص")); assertFalse(LiveTalk.isFarewell("وقف"))
        assertTrue(LiveTalk.isGoodbye("طيب وقف المحادثة"))
    }
}
