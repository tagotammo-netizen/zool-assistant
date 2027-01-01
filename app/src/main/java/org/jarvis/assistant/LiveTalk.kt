package org.jarvis.assistant

import java.io.IOException
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue

/**
 * A live conversation over the Gemini Live API: the person's voice goes out as it is said, the model's voice comes
 * back, and the model may ask Zol to do something on the phone ([Events.tool]). It only asks: what is done, and what
 * needs the person's yes, is decided by Zol. The connection is renewed by itself when Google ends it (every ten minutes).
 * No Android classes, so it can be tested on the computer. The events come on the reader's thread.
 */
class LiveTalk(private val events: Events, private val host: String = "generativelanguage.googleapis.com",
               private val port: Int = 443, private val tls: Boolean = true) {

    interface Events {
        fun ready()
        fun voice(pcm24k: ByteArray)
        /** The person spoke over the model: what is still to be played is dropped. */
        fun interrupted()
        fun heard(text: String)
        fun said(text: String)
        fun turnOver()
        fun tool(id: String, name: String, args: Map<String, String>)
        fun cancelled(ids: List<String>)
        /** The conversation cannot go on. [why]: Google's refusal, or null for a lost connection. */
        fun ended(why: GeminiEar.Refused?)
    }

    private val out = LinkedBlockingQueue<String>()
    @Volatile private var ws: GeminiEar.Ws? = null
    @Volatile private var closed = false
    @Volatile private var live = false
    @Volatile private var handle: String? = null
    private var model = 0
    @Volatile private var line = 0                          // which connection this is
    private val askedOn = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val owed = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val told = ArrayDeque<String>()                 // the last things said, for a model that was not there
    private val turnHeard = StringBuilder()
    private val turnSaid = StringBuilder()

    /** [voice]: one of Google's voices, or null for its usual one. */
    fun start(key: String, system: String, voice: String? = null) {
        Thread({ run(key, system, voice) }, "zol-talk").start()
    }

    fun stop() { closed = true; live = false; ws?.close(); out.offer("") }

    /** 16 kHz mono 16-bit sound from the microphone. Dropped while there is no connection. */
    fun audio(pcm: ByteArray) {
        if (!live || out.size > 150) return                    // a network too slow for speech: old sound is worth nothing
        out.offer("""{"realtimeInput":{"audio":{"data":"${b64(pcm)}","mimeType":"audio/pcm;rate=16000"}}}""")
    }

    fun picture(jpegBase64: String) { if (live) out.offer("""{"realtimeInput":{"video":{"data":"$jpegBase64","mimeType":"image/jpeg"}}}""") }

    fun text(t: String) { if (live) out.offer("""{"realtimeInput":{"text":${GeminiChat.q(t)}}}""") }

    fun answer(id: String, name: String, result: String) {
        // the connection was renewed while Zol worked: the new one did not ask, so it is told in words, or it would wait for ever
        if (!live || askedOn.remove(id)?.let { it != line } == true) {
            val words = "[From Zol on the phone, not from the person] The result of \"$name\", which you asked for before: $result"
            if (live) text(words) else owed.add(words)
            return
        }
        out.offer("""{"toolResponse":{"functionResponses":[{"id":${GeminiChat.q(id)},"name":${GeminiChat.q(name)},"response":{"result":${GeminiChat.q(result)}}}]}}""")
    }

    private fun run(key: String, system: String, voice: String?) {
        var failures = 0
        var first = true
        while (!closed) {
            var lived = false
            try {
                if (!first && handle == null) keepTurn()
                val w = GeminiEar.Ws.open(host, port, GeminiEar.PATH + key, tls)
                ws = w
                if (closed) { w.close(); return }
                w.send(setup(MODELS[model], if (first || handle != null) system else system + recap(), handle, voice))
                val until = System.nanoTime() + 12_000_000_000L
                while (true) {
                    val m = w.receive(12_000) ?: throw IOException("setup")
                    if (m.contains("\"setupComplete\"")) break
                    if (System.nanoTime() > until) throw IOException("setup")
                }
                lived = true
                out.clear()
                line++
                live = true
                while (true) text(owed.poll() ?: break)
                val sender = Thread({ send(w) }, "zol-talk-out").also { it.start() }
                if (first) { first = false; events.ready() }
                try { read(w) } finally { live = false; out.offer(""); w.close(); sender.join(500) }
                failures = 0                                   // Google asked for a new connection: no failure
            } catch (e: Exception) {
                live = false
                ws?.close()
                if (closed) return
                val r = e as? GeminiEar.Refused
                // gone, or its free talks for today are used up: the next model
                if (r != null && (r.busy || (!lived && r.modelGone)) && model < MODELS.size - 1) { model++; handle = null; continue }
                if (r != null && (r.keyWrong || r.busy)) { events.ended(r); return }
                if (!lived) handle = null                      // the old conversation cannot be picked up: a new one
                else failures = 0
                if (++failures >= 3) { events.ended(r); return }
                try { Thread.sleep(500L * failures) } catch (_: InterruptedException) { return }
            }
        }
    }

    private fun keepTurn() {
        if (turnHeard.isNotBlank()) told.addLast("Person: " + turnHeard.toString().trim().take(300))
        if (turnSaid.isNotBlank()) told.addLast("You: " + turnSaid.toString().trim().take(300))
        turnHeard.clear(); turnSaid.clear()
        while (told.size > 12) told.removeFirst()
    }

    private fun recap() = if (told.isEmpty()) "" else "\nThe conversation already began. Go on from here, do not greet again:\n" + told.joinToString("\n")

    private fun send(w: GeminiEar.Ws) {
        try {
            while (!closed && live) {
                val m = out.take()
                if (m.isNotEmpty() && live) w.send(m)
            }
        } catch (_: Exception) { w.close() }                   // the reader notices and connects again
    }

    /** Reads until Google says it will close the connection soon. */
    private fun read(w: GeminiEar.Ws) {
        while (!closed) {
            val raw = w.receive(1_000) ?: continue
            val m = GeminiChat.Json.parse(raw) as? Map<*, *> ?: continue
            (m["sessionResumptionUpdate"] as? Map<*, *>)?.let { u -> if (u["resumable"] != false) (u["newHandle"] as? String)?.takeIf { it.isNotEmpty() }?.let { handle = it } }
            (m["toolCallCancellation"] as? Map<*, *>)?.let { c -> events.cancelled((c["ids"] as? List<*>).orEmpty().map { it.toString() }) }
            ((m["toolCall"] as? Map<*, *>)?.get("functionCalls") as? List<*>)?.forEach { f ->
                val c = f as? Map<*, *> ?: return@forEach
                val args = (c["args"] as? Map<*, *>).orEmpty().entries.associate { (k, v) ->
                    k.toString() to if (v is Double && v == Math.rint(v)) v.toLong().toString() else v?.toString().orEmpty() }
                askedOn[c["id"]?.toString().orEmpty()] = line
                events.tool(c["id"]?.toString().orEmpty(), c["name"]?.toString().orEmpty(), args)
            }
            (m["serverContent"] as? Map<*, *>)?.let { s ->
                if (s["interrupted"] == true) events.interrupted()
                ((s["inputTranscription"] as? Map<*, *>)?.get("text") as? String)?.takeIf { it.isNotEmpty() }?.let { turnHeard.append(it); events.heard(it) }
                ((s["outputTranscription"] as? Map<*, *>)?.get("text") as? String)?.takeIf { it.isNotEmpty() }?.let { turnSaid.append(it); events.said(it) }
                ((s["modelTurn"] as? Map<*, *>)?.get("parts") as? List<*>)?.forEach { p ->
                    val d = (p as? Map<*, *>)?.get("inlineData") as? Map<*, *> ?: return@forEach
                    if (d["mimeType"].toString().startsWith("audio/")) (d["data"] as? String)?.let { events.voice(Base64.getDecoder().decode(it)) }
                }
                if (s["turnComplete"] == true) keepTurn()
                if (s["turnComplete"] == true) events.turnOver()
            }
            if (m.containsKey("goAway")) return
        }
    }

    companion object {
        /** The newest first; the next one is tried when Google says a model does not exist. */
        val MODELS = listOf("gemini-live-1", "gemini-4-live", "gemini-3.8-live")

        private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

        private fun tool(name: String, about: String, vararg args: Pair<String, String>, need: List<String> = emptyList()) =
            """{"name":"$name","description":${GeminiChat.q(about)},"behavior":"BLOCKING","parameters":{"type":"OBJECT","properties":{""" +
                args.joinToString(",") { (k, d) -> "\"$k\":{\"type\":\"${if (k in setOf("n", "x", "y")) "INTEGER" else "STRING"}\",\"description\":${GeminiChat.q(d)}}" } +
                "}" + (if (need.isEmpty()) "" else ",\"required\":" + need.joinToString(",", "[", "]") { "\"$it\"" }) + "}}"

        val TOOLS = listOf(
            tool("command", "Do one everyday thing at once with Zol's own command, in Arabic. This is the fastest way: always prefer it to pressing buttons. " +
                "Forms: افتح <app> | تذكر في <app> <what to remember there> | ملاحظات <app> | اتصل ب <name> | ارسل رساله ل <name> تقول <text> | ارسل ل<name> واتساب تقول <text> | رد ب<text> | منبه الساعه <h> <m> | " +
                "موقت <n> دقائق | ذكرني ب<text> الساعه <h> | ولع <device> | طفي <device> | ولع الكشاف | علي الصوت | وطي الصوت | اقرا الاشعارات | البطاريه | كم الساعه | " +
                "الصلاه الجايه | شغل سوره <name> | التقط صوره | اقفل التطبيق | التطبيق السابق | الرئيسيه | ارجع | افتح اعدادات <الواي فاي, البلوتوث, الصوت...> | شغل الواي فاي | اقفل البلوتوث | الوضع الصامت | الوضع العام | وضع الاهتزاز | شغل عدم الازعاج | شغل توفير الطاقه | شغل الوضع الداكن | شغل بيانات الهاتف | شغل نقطه الاتصال | وديني ل<place> | وين اقرب <what> | " +
                "نزل تطبيق <name> | احذف تطبيق <name> | انسخ | الصق | حدد الكل | تراجع | انزل لحد ما تلقي <words> | الساعه كم في <city> | <n> ميل كم كيلو | المساحه كم | اقفل كل التطبيقات", "text" to "the command", need = listOf("text")),
            tool("feature", "Turn one of Zol's own features on or off, or open it. Use it whenever they name a feature or say ميزة. Names: " +
                Features.ALL.filter { it.command != "ساعدوني" }.joinToString(" | ") { it.title } + " | كل الميزات (opens the list)",
                "name" to "the feature's name from the list", "state" to "on or off", need = listOf("name", "state")),
            tool("look", "See the screen now: the app in front, a numbered list of what is on it, and a picture with the same numbers drawn on it. Call it before you answer anything about the screen; it changes by itself."),
            tool("act", "One step on the screen, using a number from the newest list. Gives back what changed and the new list.",
                "action" to "tap, type, scroll, back, home, open, wait, or tap_xy for something on the picture that has no number", "n" to "the element's number, for tap and type",
                "text" to "the words for type; the app's name for open; for tap_xy, or an element with no name: what it is, as you see it on the picture",
                "x" to "for tap_xy: 0 (left) to 1000 (right)", "y" to "for tap_xy: 0 (top) to 1000 (bottom)", "direction" to "for scroll: down or up (one screen), bottom or top (all the way, in one step)", need = listOf("action")),
            tool("point", "Show the person where something is, without pressing it: a ring around it and your words beside it. Always use it when they ask where something is or how to do something (وين، كيف، وريني، علّمني): look, then point, one step at a time.",
                "n" to "the element's number from the newest list", "text" to "two to six words, such as: اضغط هنا", need = listOf("n", "text")),
            tool("confirm", "After a tool said WAITING and you asked the person: call this as soon as they answered. Zol checks their own words, and does it only after a clear yes."),
            tool("end_talk", "The person wants to finish the conversation. Say a short goodbye first."),
        )

        fun setup(model: String, system: String, handle: String?, voice: String? = null): String =
            """{"setup":{"model":"models/$model","generationConfig":{"responseModalities":["AUDIO"]${if (voice == null) "" else ",\"speechConfig\":{\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":" + GeminiChat.q(voice) + "}}}"}},""" +
                """"systemInstruction":{"parts":[{"text":${GeminiChat.q(system)}}]},"tools":[{"functionDeclarations":[${TOOLS.joinToString(",")}]}],""" +
                """"realtimeInputConfig":{"automaticActivityDetection":{"silenceDurationMs":700,"prefixPaddingMs":300}},""" +
                """"inputAudioTranscription":{},"outputAudioTranscription":{},"contextWindowCompression":{"slidingWindow":{}},""" +
                """"sessionResumption":{${if (handle == null) "" else "\"handle\":" + GeminiChat.q(handle)}}}}"""

        private val NO = setOf("لا", "لالا", "الغي", "الغيها", "الغاء", "بلاش", "استني", "اصبر", "وقف", "خلاص", "no", "cancel", "stop", "wait", "dont", "not")
        private val YES = setOf("نعم", "ايوه", "ايوا", "اي", "ايي", "اها", "تمام", "اكيد", "موافق", "ارسل", "ارسلها", "رسل", "رسلها", "اعملها", "اضغط", "طوالي",
            "yes", "yeah", "yep", "ok", "okay", "sure")

        /** The person's answer to a question, from their own words. Null when it is not a clear yes or no: then nothing is done. */
        fun answerIn(said: String): Boolean? {
            val w = Commands.normalize(said).split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
            return when {
                w.isEmpty() || w.size > 8 -> null
                w.any { it in NO } -> false
                w.any { it == "ما" || it.startsWith("مات") } -> null      // "ما ترسلها", "ما عارف"
                w.any { it in YES } -> true
                else -> null
            }
        }

        /** The conversation itself is to end, not only what is being said now. */
        fun isFarewell(said: String): Boolean = Commands.normalize(said).let { n -> ("محادثه" in n && listOf("اقفل", "وقف", "انهي", "خلاص", "قفل").any { it in n }) || "مع السلامه" in n || "goodbye" in n } &&
            said.trim().split(Regex("\\s+")).size <= 6

        /** Words that end the conversation by themselves, whatever the model makes of them. */
        fun isGoodbye(said: String): Boolean = Commands.normalize(said).replace(Regex("[^\\p{L} ]"), "").trim().removePrefix("يا ").removePrefix("زول ").trim() in
            setOf("خلاص", "وقف", "كفايه", "مع السلامه", "باي", "اقفل المحادثه", "وقف المحادثه", "انهي المحادثه", "stop", "bye", "goodbye") || isFarewell(said)
    }
}
