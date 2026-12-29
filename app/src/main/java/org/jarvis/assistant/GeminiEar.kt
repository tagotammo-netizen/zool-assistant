package org.jarvis.assistant

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** One sentence while it is being said: the microphone adds to it, the sender takes from it, and it can be read again. */
class Sound {
    private var buf = ByteArray(16_000 * 2 * 4)
    private var size = 0
    private var ended = false

    @Synchronized fun add(data: ByteArray, n: Int = data.size) {
        if (ended) return
        if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n))
        System.arraycopy(data, 0, buf, size, n); size += n
        (this as Object).notifyAll()
    }

    @Synchronized fun end() { ended = true; (this as Object).notifyAll() }

    @Synchronized fun bytes(): ByteArray = buf.copyOf(size)

    /** The next [n] bytes from [at], waiting for them; fewer at the end, null when there is no more. */
    @Synchronized fun read(at: Int, n: Int): ByteArray? {
        val until = System.nanoTime() + 3_000_000_000L       // the microphone went away in the middle: that is the end
        while (!ended && size - at < n) {
            val left = (until - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            (this as Object).wait(left)
        }
        return if (at >= size) null else buf.copyOfRange(at, minOf(size, at + n))
    }

    companion object { fun of(pcm: ByteArray) = Sound().apply { add(pcm); end() } }
}

/**
 * Listening with Google's speech model over the Gemini Live API. The ear cuts out one sentence on the phone and only
 * that sentence is sent. The connection stays open between sentences, so only the first one waits for it, and the
 * model is told the words to expect (Sudanese words, the names the person taught Zol).
 * No Android classes, so it can be tested on the computer.
 */
class GeminiEar(private val host: String = "generativelanguage.googleapis.com", private val port: Int = 443, private val tls: Boolean = true) {

    /** The service refused. [keyWrong]: the key is not accepted; [busy]: the free limit was reached for now. */
    class Refused(val reason: String) : IOException(reason) {
        val keyWrong get() = listOf("api key", "api_key", "permission", "unauthenticated", "401", "403").any { reason.contains(it, true) }
        val busy get() = listOf("quota", "exhausted", "429", "rate limit", "overloaded", "unavailable").any { reason.contains(it, true) }
        val modelGone get() = reason.contains("model", true) && listOf("not found", "not supported", "404").any { reason.contains(it, true) }
    }

    private var ws: Ws? = null
    private var openFor = ""
    private var openedAt = 0L
    private var model = 0

    /** What was said in 16 kHz mono 16-bit [pcm]; empty when no words were heard. Blocking: never on the main thread. */
    fun transcribe(key: String, pcm: ByteArray, langs: List<String>, vocabulary: List<String>): String =
        transcribe(key, Sound.of(pcm), langs, vocabulary)

    /** The same while the person still talks: the sound goes out as it comes, so the words are there soon after the last one. */
    @Synchronized
    fun transcribe(key: String, sound: Sound, langs: List<String>, vocabulary: List<String>): String {
        while (true) {
            val fresh = ws == null
            try {
                return once(key, sound, langs, vocabulary)
            } catch (e: Refused) {
                close()
                if (e.modelGone && model < MODELS.size - 1) { model++; continue }
                if (fresh || e.keyWrong || e.busy) throw e          // else: the session ended while it was idle
            } catch (e: IOException) {
                close()
                if (fresh) throw e                                    // an idle connection had died: open a new one, once
            }
        }
    }

    @Synchronized
    fun close() { ws?.close(); ws = null }

    /** Does Google let this [key] listen? Opens a session and closes it, sending no sound. Null when it does, or why not. */
    fun check(key: String, langs: List<String>): IOException? = try {
        connect(key, langs, emptyList()); null
    } catch (e: IOException) { e } finally { close() }

    /** Open a session, on the first model Google still has. */
    @Synchronized
    private fun connect(key: String, langs: List<String>, vocabulary: List<String>) {
        while (true) try { session(key, langs, vocabulary); return } catch (e: Refused) {
            close()
            if (e.modelGone && model < MODELS.size - 1) model++ else throw e
        }
    }

    /** The open session for these settings, or a new one. */
    private fun session(key: String, langs: List<String>, vocabulary: List<String>): Ws {
        val want = "$key|$langs|${vocabulary.hashCode()}|$model"
        if (ws != null && (openFor != want || System.nanoTime() - openedAt > MAX_SESSION_NS)) close()
        return ws ?: Ws.open(host, port, PATH + key, tls).also { w ->
            try {
                w.send(setup(MODELS[model], langs, vocabulary))
                val end = System.nanoTime() + 10_000_000_000L
                while (true) {
                    val m = w.receive(10_000) ?: throw SocketTimeoutException("setup")
                    if (m.contains("\"setupComplete\"")) break
                    if (System.nanoTime() > end) throw SocketTimeoutException("setup")
                }
            } catch (e: Exception) { w.close(); throw e }
            ws = w; openFor = want; openedAt = System.nanoTime()
        }
    }

    private fun once(key: String, sound: Sound, langs: List<String>, vocabulary: List<String>): String {
        val w = session(key, langs, vocabulary)
        while (w.receive(1) != null) {}                       // what came late belongs to the sentence before
        w.send("""{"realtimeInput":{"activityStart":{}}}""")
        var at = 0
        while (true) {
            val piece = sound.read(at, 4096) ?: break
            w.send("""{"realtimeInput":{"audio":{"data":"${Base64.getEncoder().encodeToString(piece)}","mimeType":"audio/pcm;rate=16000"}}}""")
            at += piece.size
        }
        w.send("""{"realtimeInput":{"activityEnd":{}}}""")
        val text = StringBuilder()
        // a noise gets no answer at all: do not keep the person waiting for it. Once words are on the way, wait longer.
        var end = System.nanoTime() + QUIET_MS * 1_000_000L
        while (true) {
            val left = ((end - System.nanoTime()) / 1_000_000).toInt()
            // the words are here but not the end of the turn: a short wait for more, no longer
            val m = if (left <= 0) null else w.receive(if (text.isBlank()) left else minOf(left, 400))
            if (m == null) { if (text.isBlank()) close(); break }
            if (m.contains("nterimInputTranscription")) end = maxOf(end, System.nanoTime() + 6_000_000_000L)
            finalText(m)?.let { text.append(it) }
            if (turnOver(m)) break
        }
        return text.toString().trim()
    }

    companion object {
        /** The newest first; the next one is tried when Google says a model does not exist. */
        val MODELS = listOf("gemini-transcribe-live-1", "gemini-3.5-transcribe-live")
        internal const val PATH = "/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="
        const val QUIET_MS = 4_000L
        private const val MAX_SESSION_NS = 9 * 60 * 1_000_000_000L       // Google ends a session after ten minutes

        fun setup(model: String, langs: List<String>, vocabulary: List<String>): String =
            """{"setup":{"model":"models/$model","generationConfig":{"responseModalities":["TEXT"]},""" +
                """"realtimeInputConfig":{"automaticActivityDetection":{"disabled":true}},""" +
                """"inputAudioTranscription":{"languageCodes":${list(langs)},"customVocabulary":${list(vocabulary)},"mode":"VERBATIM"}}}"""

        private fun list(items: List<String>) = items.joinToString(",", "[", "]") { quote(it) }

        fun quote(s: String): String = buildString {
            append('"')
            for (c in s) when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c < ' ' -> append(' ')
                else -> append(c)
            }
            append('"')
        }

        private val FINAL = Regex("\"inputTranscription\"\\s*:\\s*\\{[^{}]*?\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        private val OVER = Regex("\"(turnComplete|generationComplete)\"\\s*:\\s*true")

        /** The finished words in a server message (guesses made while the person still talks are not taken). */
        fun finalText(message: String): String? = FINAL.find(message)?.groupValues?.get(1)?.let { unescape(it) }

        fun turnOver(message: String) = OVER.containsMatchIn(message)

        private fun unescape(s: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i++]
                if (c != '\\' || i >= s.length) { out.append(c); continue }
                when (val e = s[i++]) {
                    'n', 'r', 't' -> out.append(' ')
                    'b', 'f' -> {}
                    'u' -> { s.substring(i, minOf(i + 4, s.length)).toIntOrNull(16)?.let { out.append(it.toChar()) }; i += 4 }
                    else -> out.append(e)
                }
            }
            return out.toString()
        }
    }

    /** A small WebSocket client: text out, text in, one reader. */
    internal class Ws(private val sock: Socket) {
        private val input: InputStream = sock.getInputStream().buffered()
        private val out = sock.getOutputStream()

        fun send(text: String) = frame(1, text.toByteArray())

        private fun frame(opcode: Int, data: ByteArray) {
            val mask = ByteArray(4).also { java.security.SecureRandom().nextBytes(it) }
            val b = ByteArrayOutputStream(data.size + 14)
            b.write(0x80 or opcode)
            when {
                data.size < 126 -> b.write(0x80 or data.size)
                data.size < 65536 -> { b.write(0x80 or 126); b.write(data.size shr 8); b.write(data.size and 0xFF) }
                else -> { b.write(0x80 or 127); for (i in 7 downTo 0) b.write(((data.size.toLong() shr (8 * i)) and 0xFF).toInt()) }
            }
            b.write(mask)
            for (i in data.indices) b.write(data[i].toInt() xor mask[i % 4].toInt())
            synchronized(out) { out.write(b.toByteArray()); out.flush() }
        }

        private fun byte(): Int = input.read().also { if (it < 0) throw IOException("closed") }

        /** One whole message, or null when none started within [ms]. */
        fun receive(ms: Int): String? {
            val all = ByteArrayOutputStream()
            val end = System.nanoTime() + ms * 1_000_000L
            while (true) {
                sock.soTimeout = if (all.size() > 0) 10_000 else ((end - System.nanoTime()) / 1_000_000).toInt().coerceAtLeast(1)
                val b0 = try { byte() } catch (e: SocketTimeoutException) { if (all.size() > 0) throw e; return null }
                sock.soTimeout = 10_000                               // a frame that started is read to its end
                val b1 = byte()
                var len = (b1 and 0x7F).toLong()
                if (len == 126L) len = ((byte() shl 8) or byte()).toLong()
                else if (len == 127L) { len = 0; repeat(8) { len = (len shl 8) or byte().toLong() } }
                if (len > 4_000_000) throw IOException("too long")
                val data = ByteArray(len.toInt())
                var got = 0
                while (got < data.size) { val n = input.read(data, got, data.size - got); if (n < 0) throw IOException("closed"); got += n }
                when (b0 and 0x0F) {
                    0, 1, 2 -> { all.write(data); if (b0 and 0x80 != 0) return all.toString("UTF-8") }   // Google sends JSON as binary too
                    8 -> throw Refused(if (data.size > 2) String(data, 2, data.size - 2) else "closed")
                    9 -> frame(10, data)
                }
            }
        }

        fun close() { try { sock.close() } catch (_: Exception) {} }

        companion object {
            fun open(host: String, port: Int, path: String, tls: Boolean): Ws {
                val plain = Socket()
                try {
                    plain.connect(InetSocketAddress(host, port), 8_000)
                    plain.soTimeout = 10_000
                    plain.tcpNoDelay = true
                    val sock = if (!tls) plain else (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, host, port, true).also {
                        // a plain SSL socket does not check whose certificate it is unless asked to
                        (it as SSLSocket).sslParameters = it.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                        it.startHandshake()
                    }
                    val key = Base64.getEncoder().encodeToString(ByteArray(16).also { java.security.SecureRandom().nextBytes(it) })
                    sock.getOutputStream().write(("GET $path HTTP/1.1\r\nHost: $host\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray())
                    val raw = sock.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) {               // byte by byte: a message may follow at once
                        val c = raw.read()
                        if (c < 0 || head.length > 16_000) throw IOException("no answer")
                        head.append(c.toChar())
                    }
                    if (!head.startsWith("HTTP/1.1 101")) throw Refused(head.lines().first())
                    return Ws(sock)
                } catch (e: Exception) { try { plain.close() } catch (_: Exception) {}; throw e }
            }
        }
    }
}

/** The words Zol expects to hear: they are sent with the sound, so the model writes them instead of a near word. */
object Vocabulary {
    private val SUDANESE = listOf("داير", "دايرة", "عايز", "هسع", "هسي", "شنو", "وين", "كدا", "ياخ", "زول", "يازول", "عليهو", "ليهو", "معاهو",
        "رسّل", "ولّع", "طفّي", "اقفل", "افتح", "اتصل", "شغّل", "وقّف", "كمّل", "استنى", "ساعدوني", "الحقوني", "ذكّرني", "صحّيني", "بكرة", "امبارح",
        "الليلة", "الموية", "المروحة", "الضو", "التلفون", "الواتساب", "الفيسبوك", "يوتيوب", "بنكك", "الإشعارات", "المكالمة", "الأرقام", "الشبكة",
        "نفّذ", "أبلغ المرافق", "لوحة الكلام", "الأذكار", "القبلة", "سورة", "نوّمني", "المسبحة", "انزل", "اطلع", "ارجع", "الرئيسية")

    /** [taught]: names and words the person taught Zol themselves; the phone's contacts are never sent. */
    fun of(wake: String, taught: List<String>): List<String> =
        (listOf(wake) + taught + SUDANESE).map { it.trim() }.filter { it.length in 2..40 }.distinct().take(120)
}

/** Lines speech models make up from noise or silence (they learned them from subtitles). */
private val INVENTED = listOf("نانسي قنقر", "اشتركوا في القناة", "اشترك في القناة", "شكرا للمشاهدة", "شكراً للمشاهدة",
    "ترجمة الفيلم", "Thank you for watching", "Subscribe")

/** What was heard, or empty when it is an invented line or not Arabic or English at all. */
fun cleanHeard(text: String): String {
    val clean = text.replace(Regex("[\"«»]"), "").replace(Regex("<[^>]{1,20}>"), " ").replace(Regex("\\s+"), " ").trim()
    if (clean.length < 2 || INVENTED.any { clean.contains(it, ignoreCase = true) }) return ""
    val letters = clean.filter { it.isLetter() }
    if (letters.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in '\u0600'..'\u06FF' }) return ""   // another language: not us
    return if (letters.isEmpty() && clean.none { it.isDigit() }) "" else clean
}
