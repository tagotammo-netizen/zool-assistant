package org.jarvis.assistant

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * One question to Gemini, over Google's own address and with the key in Google's own header. (The OpenAI-style address
 * takes the key as a "Bearer" token, and Google's newer keys, which start with "AQ.", are often refused there.)
 * Tries the next model when one is gone, busy or over its free limit.
 * No Android classes, so it can be tested on the computer.
 */
class GeminiChat(private val base: String = "https://generativelanguage.googleapis.com/v1beta") {

    enum class Why { BAD_KEY, NOT_ALLOWED, REGION, LIMIT, BUSY, MODEL_GONE, NO_NET, BLOCKED, OTHER }

    sealed interface Answer {
        data class Ok(val text: String, val model: String) : Answer
        data class Fail(val why: Why, val detail: String) : Answer
    }

    /**
     * [images]: JPEG in base64. [json]: the answer must be one JSON object. [first]: the model to try first.
     * [room]: the most tokens for the answer; the model's own thinking is counted in it, so it is never made small.
     * Blocking: never on the main thread.
     */
    fun ask(key: String, system: String, user: String, images: List<String> = emptyList(), json: Boolean = false,
            first: String = "", room: Int = ROOM): Answer {
        var last = Answer.Fail(Why.OTHER, "")
        for (model in (listOf(first) + MODELS).filter { it.isNotBlank() }.distinct()) {
            var a = once(key, model, body(system, user, images, json, room, think = true))
            // an older model that does not know the thinking setting: the same question without it
            if (a is Answer.Fail && a.why == Why.OTHER && a.detail.contains("think", true))
                a = once(key, model, body(system, user, images, json, room, think = false))
            when (a) {
                is Answer.Ok -> return a
                is Answer.Fail -> {
                    // what is wrong with the key or the network is wrong for every model
                    if (a.why !in listOf(Why.LIMIT, Why.BUSY, Why.MODEL_GONE)) return a
                    // "over the limit" says more to the person than "the last old model is gone"
                    if (last.detail.isEmpty() || last.why == Why.MODEL_GONE) last = a
                }
            }
        }
        return last
    }

    private fun once(key: String, model: String, body: String): Answer {
        var con: HttpURLConnection? = null
        return try {
            con = URL("$base/models/$model:generateContent").openConnection() as HttpURLConnection
            con.requestMethod = "POST"
            con.doOutput = true
            con.connectTimeout = 10_000
            con.readTimeout = 45_000
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            con.setRequestProperty("x-goog-api-key", key)
            con.outputStream.use { it.write(body.toByteArray()) }
            val code = con.responseCode
            val raw = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code in 200..299) read(raw, model) else failure(code, raw)
        } catch (e: IOException) {
            Answer.Fail(Why.NO_NET, e.message ?: e.javaClass.simpleName)
        } catch (e: Exception) {                         // a key with letters a header cannot carry
            Answer.Fail(Why.BAD_KEY, e.message ?: e.javaClass.simpleName)
        } finally { con?.disconnect() }
    }

    companion object {
        /** Best first. All are in Google's list of current models; one that goes away is skipped. */
        val MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite")
        const val ROOM = 2048

        /** A key as it was pasted: without spaces, line ends and the invisible marks Arabic keyboards and WhatsApp add. */
        fun cleanKey(pasted: String): String = pasted.filter { it in '!'..'~' }.trim('"', '\'', ',', ';')

        /** "AQ.A…x9Kd": enough to recognise a key, not enough to use it. */
        fun masked(key: String) = if (key.length < 12) "••••" else key.take(4) + "…" + key.takeLast(4)

        fun body(system: String, user: String, images: List<String>, json: Boolean, room: Int, think: Boolean): String = buildString {
            append("{\"systemInstruction\":{\"parts\":[{\"text\":").append(q(system)).append("}]},")
            append("\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":").append(q(user)).append('}')
            for (i in images) append(",{\"inlineData\":{\"mimeType\":\"image/jpeg\",\"data\":\"").append(i).append("\"}}")
            append("]}],\"generationConfig\":{\"maxOutputTokens\":").append(maxOf(room, ROOM))
            if (json) append(",\"responseMimeType\":\"application/json\"")
            if (think) append(",\"thinkingConfig\":{\"thinkingLevel\":\"low\"}")
            append("}}")
        }

        internal fun q(s: String) = buildString {
            append('"')
            for (c in s) when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c == '\n' -> append("\\n")
                c < ' ' -> append(' ')
                else -> append(c)
            }
            append('"')
        }

        private fun read(raw: String, model: String): Answer {
            val root = Json.parse(raw) as? Map<*, *> ?: return Answer.Fail(Why.OTHER, "unreadable answer")
            val first = (root["candidates"] as? List<*>)?.firstOrNull() as? Map<*, *>
            val parts = (first?.get("content") as? Map<*, *>)?.get("parts") as? List<*>
            val text = parts.orEmpty().mapNotNull { it as? Map<*, *> }.filter { it["thought"] != true }
                .joinToString("") { it["text"] as? String ?: "" }.trim()
            if (text.isNotEmpty()) return Answer.Ok(text, model)
            val reason = (first?.get("finishReason") ?: (root["promptFeedback"] as? Map<*, *>)?.get("blockReason"))?.toString().orEmpty()
            return Answer.Fail(if (reason in listOf("", "STOP", "MAX_TOKENS")) Why.OTHER else Why.BLOCKED, "empty answer $reason".trim())
        }

        /** Google's error, sorted into what the person can do about it. */
        fun failure(code: Int, raw: String): Answer.Fail {
            val error = (Json.parse(raw) as? Map<*, *>)?.get("error") as? Map<*, *>
            val message = (error?.get("message") as? String).orEmpty()
            val status = (error?.get("status") as? String).orEmpty()
            val all = "$status $message $raw"
            fun has(vararg words: String) = words.any { all.contains(it, true) }
            val why = when {
                has("location is not supported") -> Why.REGION
                has("API_KEY_INVALID", "api key not valid", "api key expired", "ACCESS_TOKEN_TYPE_UNSUPPORTED") || code == 401 -> Why.BAD_KEY
                code == 429 || has("RESOURCE_EXHAUSTED") -> Why.LIMIT
                code == 403 -> Why.NOT_ALLOWED
                code == 404 -> Why.MODEL_GONE
                code >= 500 -> Why.BUSY
                else -> Why.OTHER
            }
            return Answer.Fail(why, "$code $status ${message.take(160)}".trim())
        }

        /** What went wrong and what to do, in the person's words. */
        fun explain(f: Answer.Fail): String = when (f.why) {
            Why.BAD_KEY -> "Google رفضت المفتاح. اتأكد إنك نسختو كلو، أو اعمل مفتاح جديد من aistudio.google.com/apikey"
            Why.NOT_ALLOWED -> "المفتاح موجود، لكن ما مسموح ليهو يستعمل Gemini. اعمل مفتاح جديد من aistudio.google.com/apikey"
            Why.REGION -> "Google بتقول الخدمة ما متاحة من مكانك. لو شغّال VPN اقفلو أو غيّر الدولة"
            Why.LIMIT -> "المفتاح وصل الحد المجاني. استنى شوية وجرّب تاني"
            Why.BUSY -> "سيرفر Google مزحوم هسي. جرّب بعد دقيقة"
            Why.MODEL_GONE -> "موديلات Gemini البعرفها زول ما بقت متاحة. حدّث زول"
            Why.NO_NET -> if (f.detail.contains("timeout", true) || f.detail.contains("timed out", true)) "النت بطيء شديد، وGoogle ما ردت في وقتها. جرّب تاني" else "ما قدرت أوصل لـ Google. راجع النت"
            Why.BLOCKED -> "Gemini ما رضى يرد على الطلب ده"
            Why.OTHER -> "Gemini رد بخطأ ما متوقع"
        }
    }

    /** A small JSON reader (Android's own is not there in tests on the computer). Null when the text is not JSON. */
    internal object Json {
        fun parse(s: String): Any? = try { Reader(s).run { val v = value(0); skip(); if (at == s.length) v else null } } catch (_: Exception) { null }

        private class Reader(val s: String) {
            var at = 0
            fun skip() { while (at < s.length && s[at].isWhitespace()) at++ }
            private fun eat(c: Char) { skip(); require(s[at] == c); at++ }
            private fun next(): Char { skip(); return s[at] }

            fun value(depth: Int): Any? {
                require(depth < 60)
                return when (next()) {
                    '{' -> {
                        eat('{')
                        val m = LinkedHashMap<String, Any?>()
                        if (next() == '}') { at++; return m }
                        while (true) {
                            skip()
                            val k = string(); eat(':'); m[k] = value(depth + 1)
                            if (next() == ',') at++ else { eat('}'); return m }
                        }
                        @Suppress("UNREACHABLE_CODE") m
                    }
                    '[' -> {
                        eat('[')
                        val l = ArrayList<Any?>()
                        if (next() == ']') { at++; return l }
                        while (true) {
                            l.add(value(depth + 1))
                            if (next() == ',') at++ else { eat(']'); return l }
                        }
                        @Suppress("UNREACHABLE_CODE") l
                    }
                    '"' -> string()
                    else -> {
                        val from = at
                        while (at < s.length && s[at] !in ",]} \n\r\t") at++
                        when (val w = s.substring(from, at)) { "true" -> true; "false" -> false; "null" -> null; else -> w.toDouble() }
                    }
                }
            }

            private fun string(): String {
                require(s[at] == '"'); at++
                val out = StringBuilder()
                while (s[at] != '"') {
                    val c = s[at++]
                    if (c != '\\') { out.append(c); continue }
                    when (val e = s[at++]) {
                        'n' -> out.append('\n'); 't' -> out.append('\t'); 'r' -> out.append('\r'); 'b' -> out.append('\b'); 'f' -> out.append('\u000C')
                        'u' -> { out.append(s.substring(at, at + 4).toInt(16).toChar()); at += 4 }
                        else -> out.append(e)
                    }
                }
                at++
                return out.toString()
            }
        }
    }
}
