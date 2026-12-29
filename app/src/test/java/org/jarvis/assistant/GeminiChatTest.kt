package org.jarvis.assistant

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class GeminiChatTest {

    private data class Seen(val model: String, val key: String?, val bearer: String?, val body: String)

    private val seen = ArrayList<Seen>()
    private var server: HttpServer? = null

    /** A stand-in for Google: [reply] gets the model and the body, and gives the status and the answer. */
    private fun google(reply: (model: String, body: String) -> Pair<Int, String>): GeminiChat {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { x ->
            val model = x.requestURI.path.substringAfterLast('/').substringBefore(':')
            val body = x.requestBody.readBytes().toString(Charsets.UTF_8)
            seen.add(Seen(model, x.requestHeaders.getFirst("x-goog-api-key"), x.requestHeaders.getFirst("Authorization"), body))
            val (code, text) = reply(model, body)
            val b = text.toByteArray()
            x.sendResponseHeaders(code, b.size.toLong())
            x.responseBody.use { it.write(b) }
        }
        s.start()
        server = s
        return GeminiChat("http://127.0.0.1:${s.address.port}/v1beta")
    }

    @After fun stop() { server?.stop(0) }

    private fun said(text: String) = """{"candidates":[{"content":{"parts":[{"text":"${text.replace("\"", "\\\"")}"}],"role":"model"},"finishReason":"STOP"}]}"""
    private fun error(code: Int, status: String, message: String, reason: String = "") =
        """{"error":{"code":$code,"message":"$message","status":"$status","details":[{"reason":"$reason"}]}}"""

    @Test fun newKeysGoInGooglesOwnHeader() {
        val a = google { _, _ -> 200 to said("تمام") }.ask("AQ.Ab8_x-y", "s", "u")
        assertEquals(GeminiChat.Answer.Ok("تمام", GeminiChat.MODELS[0]), a)
        assertEquals("AQ.Ab8_x-y", seen[0].key)
        assertNull("a second credential makes Google refuse", seen[0].bearer)
    }

    @Test fun thinkingHasRoomEvenForAShortAnswer() {
        google { _, _ -> 200 to said("{}") }.ask("k", "s", "u", json = true, room = 200)
        val body = GeminiChat.Json.parse(seen[0].body) as Map<*, *>
        val config = body["generationConfig"] as Map<*, *>
        assertTrue((config["maxOutputTokens"] as Double) >= 2048)
        assertEquals("application/json", config["responseMimeType"])
    }

    @Test fun quotesNewlinesAndPicturesAreSentWhole() {
        google { _, _ -> 200 to said("x") }.ask("k", "قال \"نعم\"\nو\\لا", "u", listOf("QUJD"))
        val body = GeminiChat.Json.parse(seen[0].body) as Map<*, *>
        val system = (((body["systemInstruction"] as Map<*, *>)["parts"] as List<*>)[0] as Map<*, *>)["text"]
        assertEquals("قال \"نعم\"\nو\\لا", system)
        val parts = ((body["contents"] as List<*>)[0] as Map<*, *>)["parts"] as List<*>
        assertEquals("QUJD", ((parts[1] as Map<*, *>)["inlineData"] as Map<*, *>)["data"])
    }

    @Test fun aRetiredOrFullModelIsSkipped() {
        val a = google { m, _ -> when (m) {
            "my-old-model" -> 404 to error(404, "NOT_FOUND", "models/my-old-model is not found")
            GeminiChat.MODELS[0] -> 429 to error(429, "RESOURCE_EXHAUSTED", "quota")
            GeminiChat.MODELS[1] -> 503 to error(503, "UNAVAILABLE", "overloaded")
            else -> 200 to said("ok") } }.ask("k", "s", "u", first = "my-old-model")
        assertEquals(GeminiChat.Answer.Ok("ok", GeminiChat.MODELS[2]), a)
        assertEquals(4, seen.size)
    }

    @Test fun aWrongKeyIsSaidOnceAndClearly() {
        val a = google { _, _ -> 400 to error(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key.", "API_KEY_INVALID") }
            .ask("wrong", "s", "u") as GeminiChat.Answer.Fail
        assertEquals(GeminiChat.Why.BAD_KEY, a.why)
        assertEquals("no use trying other models", 1, seen.size)
        assertTrue(GeminiChat.explain(a).contains("المفتاح"))
    }

    @Test fun everyKindOfRefusalIsToldApart() {
        fun why(code: Int, status: String, message: String, reason: String = "") = GeminiChat.failure(code, error(code, status, message, reason)).why
        assertEquals(GeminiChat.Why.BAD_KEY, why(401, "UNAUTHENTICATED", "Expected OAuth 2 access token", "ACCESS_TOKEN_TYPE_UNSUPPORTED"))
        assertEquals(GeminiChat.Why.REGION, why(400, "FAILED_PRECONDITION", "User location is not supported for the API use."))
        assertEquals(GeminiChat.Why.NOT_ALLOWED, why(403, "PERMISSION_DENIED", "Your project has been denied access."))
        assertEquals(GeminiChat.Why.LIMIT, why(429, "RESOURCE_EXHAUSTED", "quota"))
        assertEquals(GeminiChat.Why.BUSY, GeminiChat.failure(502, "<html>bad gateway</html>").why)
    }

    @Test fun whenAllAreFullTheLimitIsTheReason() {
        val a = google { m, _ -> if (m == GeminiChat.MODELS.last()) 404 to error(404, "NOT_FOUND", "gone")
            else 429 to error(429, "RESOURCE_EXHAUSTED", "quota") }.ask("k", "s", "u")
        assertEquals(GeminiChat.Why.LIMIT, (a as GeminiChat.Answer.Fail).why)
    }

    @Test fun aModelWithoutTheThinkingSettingIsAskedWithoutIt() {
        val a = google { _, b -> if (b.contains("thinkingConfig")) 400 to error(400, "INVALID_ARGUMENT", "Thinking level is not supported for this model.")
            else 200 to said("ok") }.ask("k", "s", "u")
        assertTrue(a is GeminiChat.Answer.Ok)
        assertEquals(2, seen.size)
    }

    @Test fun anEmptyAnswerIsAFailureNotAnEmptySentence() {
        val cut = google { _, _ -> 200 to """{"candidates":[{"content":{"role":"model"},"finishReason":"MAX_TOKENS"}]}""" }.ask("k", "s", "u")
        assertEquals(GeminiChat.Why.OTHER, (cut as GeminiChat.Answer.Fail).why)
    }

    @Test fun theModelsThoughtsAreNotReadOut() {
        val a = google { _, _ -> 200 to """{"candidates":[{"content":{"parts":[{"text":"hmm","thought":true},{"text":"نعم"}]}}]}""" }.ask("k", "s", "u")
        assertEquals("نعم", (a as GeminiChat.Answer.Ok).text)
    }

    @Test fun noInternetIsSaidAsNoInternet() {
        val chat = google { _, _ -> 200 to said("x") }
        server?.stop(0)
        assertEquals(GeminiChat.Why.NO_NET, (chat.ask("k", "s", "u") as GeminiChat.Answer.Fail).why)
    }

    @Test fun pastedKeysAreCleaned() {
        assertEquals("AQ.Ab8_x-y", GeminiChat.cleanKey("\u200F AQ.Ab8_\nx-y \u200E"))
        assertEquals("AIzaSy", GeminiChat.cleanKey("\"AIzaSy\""))
        assertEquals("", GeminiChat.cleanKey("مفتاح"))
        assertFalse(GeminiChat.masked("AQ.Ab8abcdefghijk").contains("abcdef"))
    }
}
