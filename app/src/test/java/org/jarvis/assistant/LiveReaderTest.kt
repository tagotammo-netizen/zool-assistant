package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class LiveReaderTest {
    private val ready = """{"setupComplete":{}}"""
    private fun voice(words: String) = listOf("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAAAAAAA"}}]}}}""",
        """{"serverContent":{"outputTranscription":{"text":"$words"}}}""", """{"serverContent":{"turnComplete":true}}""")
    private fun reader(f: GeminiEarTest.Fake) = LiveReader({ true }, "127.0.0.1", f.server.localPort, tls = false)

    @Test fun readsManySentencesOnOneConnection() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else voice("نعم، تفضل.") }
        val r = reader(f)
        repeat(3) { val x = r.read("k", "Zephyr", "نعم، تفضل."); assertEquals(6, x.sound.size); assertTrue(LiveReader.faithful("نعم، تفضل.", x.words)) }
        assertEquals(1, f.connections)
        assertTrue(f.seen[0].contains("Zephyr"))
        assertTrue(GeminiChat.Json.parse(f.seen[0]) != null && GeminiChat.Json.parse(f.seen[1]) != null)
    }

    @Test fun theNextModelWhenOneIsFull() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains(LiveReader.MODELS[0])) listOf("CLOSEquota exceeded") else if (m.contains("\"setup\"")) listOf(ready) else voice("تمام") }
        assertEquals("تمام", reader(f).read("k", "Kore", "تمام").words)
    }

    @Test fun theSameVoiceAsTheConversationUnlessItsDailySessionsAreSpent() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else voice("تمام") }
        assertTrue(reader(f).read("k", null, "تمام").sameVoice)
        assertFalse("no voice named: the usual one", f.seen[0].contains("speechConfig")); assertTrue(f.seen[0].contains(LiveTalk.MODELS[0]))
        val g = GeminiEarTest.Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else voice("تمام") }
        assertFalse(LiveReader({ false }, "127.0.0.1", g.server.localPort, false).read("k", null, "تمام").sameVoice)
        assertTrue(g.seen.last { it.contains("\"setup\"") }.contains(LiveReader.MODELS[1]))
    }

    @Test fun aConnectionThatDiedIsOpenedAgain() {
        var n = 0
        val f = GeminiEarTest.Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else if (++n == 2) null else voice("تمام") }
        val r = reader(f); r.read("k", "Kore", "تمام"); r.read("k", "Kore", "تمام")
        assertEquals(2, f.connections)
    }

    @Test fun aWrongKeyIsSaidOnce() {
        val f = GeminiEarTest.Fake { _, _ -> listOf("CLOSEAPI key not valid") }
        try { reader(f).read("k", "Kore", "x"); fail() } catch (e: GeminiEar.Refused) { assertTrue(e.keyWrong) }
        assertEquals(1, f.connections)
    }

    @Test fun answeringInsteadOfReadingIsNoticed() {
        val q = "أرسل إلى أحمد: «أنا جاي». نعم أو لا؟"
        assertTrue(LiveReader.faithful(q, "أرسل الى احمد انا جاي نعم او لا"))
        assertFalse(LiveReader.faithful(q, "تمام، أرسلت الرسالة"))
        assertFalse(LiveReader.faithful("كيف أساعدك؟", "أهلاً يا زول، أنا كويس والحمد لله، وإنت كيف حالك الليلة وشنو أخبارك"))
        assertTrue(LiveReader.faithful("الساعة 7:15", "الساعة سبعة وربع"))
    }

    @Test fun messagesAndNumbersAreNotKept() {
        assertTrue(LiveReader.keep("نعم، تفضل."))
        assertFalse(LiveReader.keep("آخر رسالة: «جاي»")); assertFalse(LiveReader.keep("البطارية 80 في المية."))
    }

    @Test fun aStoppedTextDoesNotKeepTheNextOneWaiting() {
        val f = GeminiEarTest.Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else if (m.contains("طويل")) voice("طويل").take(1) else voice("تمام") }
        val r = reader(f); var why: Exception? = null
        val t = kotlin.concurrent.thread { try { r.read("k", null, "نص طويل") } catch (e: Exception) { why = e } }
        Thread.sleep(400); r.stop()
        val at = System.nanoTime()
        assertEquals("تمام", r.read("k", null, "تمام").words)
        assertTrue("${(System.nanoTime() - at) / 1_000_000} ms", System.nanoTime() - at < 1_500_000_000L)
        t.join(1_000); assertTrue("$why", why is LiveReader.Stopped)
    }

    @Test fun aLongTextIsReadInParts() {
        val text = (1..40).joinToString(". ") { "الجملة رقم $it في الشاشة" } + " " + "كلمة ".repeat(80).trim()
        val p = LiveReader.parts(text)
        assertTrue(p.size > 3 && p.all { it.length <= 181 })
        assertEquals(text.replace(Regex("\\s+"), " "), p.joinToString(" "))
        assertEquals(listOf("نعم، تفضل."), LiveReader.parts("نعم، تفضل."))
    }
}
