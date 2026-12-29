package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class GeminiEarTest {

    /** A small stand-in for Google: [script] gets each text message of a connection and returns the answers; null ends it. */
    internal class Fake(val script: (connection: Int, message: String) -> List<String>?) {
        val server = ServerSocket(0)
        val seen = java.util.Collections.synchronizedList(ArrayList<String>())
        @Volatile var connections = 0
        init {
            thread(isDaemon = true) {
                while (true) {
                    val s = try { server.accept() } catch (_: Exception) { return@thread }
                    val id = ++connections
                    val input = DataInputStream(s.getInputStream())
                    val out = s.getOutputStream()
                    try {
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                        out.write("HTTP/1.1 101 Switching Protocols\r\n\r\n".toByteArray())
                        while (true) {
                            input.readUnsignedByte()
                            var n = input.readUnsignedByte() and 0x7F
                            if (n == 126) n = input.readUnsignedShort()
                            val mask = ByteArray(4).also { input.readFully(it) }
                            val d = ByteArray(n).also { input.readFully(it) }
                            for (i in d.indices) d[i] = (d[i].toInt() xor mask[i % 4].toInt()).toByte()
                            val text = String(d)
                            seen.add(text)
                            val answers = script(id, text)
                            if (answers == null) { s.close(); break }
                            for (a in answers) {
                                val b = (if (a.startsWith("CLOSE")) byteArrayOf(3, 0xF0.toByte()) + a.drop(5).toByteArray() else a.toByteArray())
                                out.write(if (a.startsWith("CLOSE")) 0x88 else 0x82)          // JSON in binary frames, as Google does
                                if (b.size < 126) out.write(b.size) else { out.write(126); out.write(b.size shr 8); out.write(b.size and 0xFF) }
                                out.write(b); out.flush()
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }
        val ear get() = GeminiEar("127.0.0.1", server.localPort, tls = false)
    }

    private val ready = """{"setupComplete":{}}"""
    private fun answer(m: String, text: String) = when {
        m.contains("\"setup\"") -> listOf(ready)
        m.contains("activityEnd") -> listOf("""{"serverContent":{"interimInputTranscription":{"text":"زو"}}}""",
            """{"serverContent":{"inputTranscription":{"text":"$text"}}}""", """{"serverContent":{"turnComplete":true}}""")
        else -> emptyList()
    }

    @Test fun oneConnectionForManySentences() {
        val f = Fake { _, m -> answer(m, "زول افتح الواتساب") }
        val ear = f.ear
        repeat(3) { assertEquals("زول افتح الواتساب", ear.transcribe("k", ByteArray(10_000), listOf("ar-EG"), listOf("زول"))) }
        assertEquals(1, f.connections)
        assertEquals(9, f.seen.count { it.contains("audio/pcm;rate=16000") })
    }

    @Test fun idleConnectionThatDiedIsOpenedAgain() {
        var ends = 0
        val f = Fake { _, m -> if (m.contains("activityEnd") && ++ends == 2) null else answer(m, "وقّف") }
        val ear = f.ear
        assertEquals("وقّف", ear.transcribe("k", ByteArray(2000), emptyList(), emptyList()))
        assertEquals("وقّف", ear.transcribe("k", ByteArray(2000), emptyList(), emptyList()))
        assertEquals(2, f.connections)
    }

    @Test fun wrongKeyIsSaidAndNotRepeated() {
        val f = Fake { _, _ -> listOf("CLOSEAPI key not valid. Please pass a valid API key.") }
        try { f.ear.transcribe("bad", ByteArray(2000), emptyList(), emptyList()); fail() }
        catch (e: GeminiEar.Refused) { assertTrue(e.keyWrong); assertFalse(e.busy) }
        assertEquals(1, f.connections)
    }

    @Test fun olderModelWhenTheNewOneIsMissing() {
        val f = Fake { _, m -> if (m.contains(GeminiEar.MODELS[0])) listOf("CLOSEmodels/x is not found for API version v1beta") else answer(m, "نعم") }
        assertEquals("نعم", f.ear.transcribe("k", ByteArray(2000), emptyList(), emptyList()))
        assertTrue(f.seen.any { it.contains(GeminiEar.MODELS[1]) })
    }

    @Test fun wordsWithoutAnEndDoNotWaitLong() {
        val f = Fake { _, m -> answer(m, "كم الساعة").filter { !it.contains("turnComplete") } }
        val t = System.nanoTime()
        assertEquals("كم الساعة", f.ear.transcribe("k", ByteArray(2000), emptyList(), emptyList()))
        assertTrue((System.nanoTime() - t) / 1_000_000 < 3_000)
    }

    @Test fun soundGoesOutWhileThePersonStillTalks() {
        val f = Fake { _, m -> answer(m, "زول كم الساعة") }
        val sound = Sound()
        val got = java.util.concurrent.CompletableFuture<Pair<String, Long>>()
        thread { got.complete(f.ear.transcribe("k", sound, emptyList(), emptyList()) to System.nanoTime()) }
        repeat(10) { sound.add(ByteArray(4096)); Thread.sleep(40) }
        assertTrue("sent before the end: ${f.seen.size}", f.seen.count { it.contains("audio/pcm;rate=16000") } >= 7)
        val end = System.nanoTime(); sound.end()
        val (text, at) = got.get(5, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("زول كم الساعة", text)
        assertTrue("the answer took ${(at - end) / 1_000_000} ms", (at - end) / 1_000_000 < 700)
    }

    @Test fun aDeadConnectionLosesNothingOfASentenceBeingSaid() {
        var starts = 0
        val f = Fake { _, m -> if (m.contains("activityStart") && ++starts == 2) null else answer(m, "تمام") }
        val ear = f.ear
        ear.transcribe("k", ByteArray(2000), emptyList(), emptyList())
        val sound = Sound()
        thread { repeat(5) { sound.add(ByteArray(4096)); Thread.sleep(30) }; sound.end() }
        assertEquals("تمام", ear.transcribe("k", sound, emptyList(), emptyList()))
        assertTrue(f.seen.count { it.contains("audio/pcm;rate=16000") } >= 6)
    }

    @Test fun aNoiseDoesNotBlockTheNextSentence() {
        val f = Fake { _, m -> if (m.contains("\"setup\"")) listOf(ready) else emptyList() }
        val t = System.nanoTime()
        assertEquals("", f.ear.transcribe("k", ByteArray(2000), emptyList(), emptyList()))
        assertTrue((System.nanoTime() - t) / 1_000_000 < GeminiEar.QUIET_MS + 1_000)
    }

    @Test fun wordsWithoutAnEndKeepTheConnection() {
        val f = Fake { _, m -> answer(m, "نعم").filter { !it.contains("turnComplete") } }
        val ear = f.ear
        repeat(3) { assertEquals("نعم", ear.transcribe("k", ByteArray(2000), emptyList(), emptyList())) }
        assertEquals(1, f.connections)
    }

    @Test fun aSentenceThatStartsInAGapIsNotMissed() {
        val v = VoiceStart()
        assertFalse(v.feed(false, 50.0))
        assertFalse("the detector woke in a gap", v.feed(true, 1.0))
        assertTrue("the next sound starts it", v.feed(true, 60.0))
        assertFalse("once only", v.feed(true, 60.0))
        v.feed(false, 1.0); assertTrue(v.feed(true, 60.0))
    }

    @Test fun messages() {
        assertNull(GeminiEar.finalText("""{"serverContent":{"interimInputTranscription":{"text":"زول"}}}"""))
        assertEquals("قال \"تمام\"", GeminiEar.finalText("""{"serverContent": {"inputTranscription": {"languageCode":"ar","text": "قال \"\u062a\u0645\u0627\u0645\""}}}"""))
        val s = GeminiEar.setup("m", listOf("ar-EG"), listOf("أمي \"فاطمة\""))
        assertTrue(s.contains("\"customVocabulary\":[\"أمي \\\"فاطمة\\\"\"]"))
        assertEquals(s.count { it == '{' }, s.count { it == '}' })
    }

    @Test fun vocabulary() {
        val v = Vocabulary.of("جوني", listOf("فاطمة", "فاطمة", "x"))
        assertEquals("جوني", v[0]); assertEquals(1, v.count { it == "فاطمة" }); assertFalse("x" in v); assertTrue(v.size <= 120)
    }

    @Test fun noiseIsDropped() {
        assertEquals("", cleanHeard("ترجمة نانسي قنقر")); assertEquals("", cleanHeard("شكرا للمشاهدة"))
        assertEquals("افتح واتساب", cleanHeard("«افتح واتساب»")); assertEquals("", cleanHeard("Þú lofta hálf á whatsapp."))
        assertEquals("زول افتح whatsapp", cleanHeard("زول افتح whatsapp")); assertEquals("", cleanHeard("你好 زول")); assertEquals("", cleanHeard(".."))
    }

    /** What the offline model really wrote for clear sentences: the meaning must survive, and nothing wrong may happen. */
    @Test fun misheardSentences() {
        fun cmd(s: String) = Commands.stripWake(s)?.let { Commands.parse(it) }
        assertEquals(Cmd.Time, cmd("زول كم الشاعة"))
        assertTrue(cmd("زول كمي الشاع") != Cmd.Global("lock"))
        assertEquals("افتح الواتساب", Commands.stripWake("ذول افتح الواتساب"))
        assertEquals(Cmd.Global("lock"), cmd("زول اقفل الشاشة"))
        assertNull(Commands.stripWake("طول البال كويس"))
        assertNull(Commands.stripWake("شفت ذول هناك قبيل"))
    }

    @Test fun keysNeverGoInTheReport() {
        val text = Report.build(Report.Input("1", "x", "16", emptyList(), 0, null, emptyList(),
            mapOf("gemini_key" to "AIzaSECRET", "ai_key" to "gsk_SECRET", "some_new_key" to "SECRET", "tones" to "true")))
        assertFalse(text.contains("SECRET")); assertTrue(text.contains("tones"))
    }
}
