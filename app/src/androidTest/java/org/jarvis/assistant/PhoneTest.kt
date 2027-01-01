package org.jarvis.assistant

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Zol on a real Android system (an emulator in the cloud build): installed new, its service on, every screen opened,
 * every feature pressed. It fails when anything crashes, answers with an internal error, or does not do what it said.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PhoneTest {

    private val inst: Instrumentation = InstrumentationRegistry.getInstrumentation()
    // without this flag a test switches every accessibility service off, Zol too
    private val ui: UiAutomation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val app: Context = inst.targetContext
    private val prefs = app.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun sh(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).bufferedReader().use { it.readText() }

    private fun shot(name: String) { SystemClock.sleep(700); sh("screencap -p /sdcard/Download/zol-$name.png") }

    private fun wait(what: String, ms: Long = 15_000, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) { if (ok()) return; SystemClock.sleep(200) }
        fail("$what. The chat: " + history().takeLast(12))
    }

    private fun history(): List<String> { var l = emptyList<String>(); inst.runOnMainSync { l = JarvisService.history.toList() }; return l }

    /** The app whose screen is in front. (The focused window can be the emulator's own "launcher is not responding" box.) */
    private fun front() = Regex("(?:topResumedActivity|mResumedActivity)[=:].*? ([\\w.]+)/").find(sh("dumpsys activity activities"))?.groupValues?.get(1).orEmpty()

    /** Say (type) a command and give back what Zol answered. */
    private fun say(text: String, ms: Long = 900): List<String> {
        inst.runOnMainSync { JarvisService.history.clear(); JarvisService.instance!!.handleText(text) }
        SystemClock.sleep(ms)
        return history()
    }

    private fun open(cls: Class<*>, extra: String? = null): android.app.Activity =
        inst.startActivitySync(Intent(app, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .apply { extra?.let { putExtra(MainActivity.EXTRA_OPEN, it) } })

    @Before fun ready() {
        for (p in listOf("RECORD_AUDIO", "CALL_PHONE", "READ_CONTACTS", "SEND_SMS", "ANSWER_PHONE_CALLS", "CAMERA",
            "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "POST_NOTIFICATIONS", "READ_MEDIA_IMAGES", "BLUETOOTH_CONNECT", "BLUETOOTH_ADVERTISE"))
            sh("pm grant ${app.packageName} android.permission.$p")
        if (JarvisService.instance == null) {
            sh("settings put secure enabled_accessibility_services ${app.packageName}/${app.packageName}.JarvisService")
            sh("settings put secure accessibility_enabled 1")
        }
        wait("The service did not start") { JarvisService.instance != null }
        assertNull("Zol crashed before: ${prefs.getString("last_crash", "")}", prefs.getString("last_crash", null))
        sh("settings put global hide_error_dialogs 1")
        prefs.edit().putBoolean("auto_update", false).commit()
    }

    private fun healthy(after: String) {
        assertNotNull("The service died after «$after»", JarvisService.instance)
        val bad = history().filter { it.contains("حدث خطأ") || it.contains("Error:") }
        assertTrue("«$after» gave an internal error: $bad", bad.isEmpty())
    }

    @Test fun a_firstOpenShowsTheGuide() {
        prefs.edit().remove("wizard_done").remove("tested").commit()
        val a = open(MainActivity::class.java)
        shot("1-first-open")
        assertFalse(a.isFinishing)
        prefs.edit().putBoolean("wizard_done", true).commit()
    }

    @Test fun b_homeScreen() { open(MainActivity::class.java); shot("2-home"); healthy("home") }

    @Test fun c_everySwitchInSettingsCanBePressed() {
        val a = open(MainActivity::class.java)
        val switches = ArrayList<MaterialSwitch>()
        fun walk(v: View) { if (v is MaterialSwitch) switches.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        inst.runOnMainSync { walk(a.window.decorView) }
        assertTrue("found ${switches.size}", switches.size > 20)
        // these two leave the app for a system page or ask for a key: tested by themselves
        val apart = listOf(R.id.switchReadNotifs, R.id.switchVoiceNotes, R.id.switchCloudStt)
        for (s in switches.filter { it.id !in apart }) {
            repeat(2) { inst.runOnMainSync { s.isChecked = !s.isChecked }; SystemClock.sleep(80) }
            healthy(s.text.toString())
        }
    }

    @Test fun d_everyFeatureTile() {
        open(FeaturesActivity::class.java)
        shot("3-features")
        // the emergency call is not made from a test
        for (tile in Features.ALL.filter { it.command.isNotEmpty() && it.command != "ساعدوني" }) {
            val said = say(tile.command)
            healthy(tile.title)
            assertFalse("«${tile.title}» is not understood: $said", said.any { it.contains("لم أفهم") || it.contains("ما فهمت") })
        }
        say("وقف كل حاجه")
        sh("input keyevent KEYCODE_WAKEUP")
    }

    /** A lesson left open once swallowed every later command and learned it with a wrong meaning. */
    @Test fun d2_aLessonNeverSwallowsACommand() {
        say("دربني")
        assertTrue("${say("كم الساعة")}", history().any { it.contains("الساعة") && !it.contains("كيف تقول") })
        assertEquals("", prefs.getString("phrases", "").orEmpty())
        say("دربني"); say("وقف كل حاجه")
        assertFalse("${say("البطارية")}", history().any { it.contains("كيف تقول") })
    }

    @Test fun e_commandsDoWhatTheySay() {
        open(MainActivity::class.java)
        say("افتح الإعدادات", 2500)
        wait("Settings did not open; in front: ${front()}") { front().contains("settings") }
        shot("4-opened-settings")
        val numbers = say("الأرقام", 1500)
        assertTrue("$numbers", numbers.any { it.contains("الرقم") })
        shot("5-numbers")
        say("الرئيسية", 2000)
        wait("Home did not open; in front: ${front()}") { !front().contains("settings") && !front().contains("jarvis") }
        assertTrue(say("كم الساعة").any { it.contains("الساعة") })
        assertTrue(say("البطارية").any { it.contains("المية") })
        assertTrue(say("احسب خمسة زائد سبعة").any { it.contains("12") })
        healthy("commands")
    }

    @Test fun f_listeningStartsAndStops() {
        open(MainActivity::class.java)
        inst.runOnMainSync { JarvisService.history.clear(); JarvisService.instance!!.startListening() }
        SystemClock.sleep(5000)
        val s = JarvisService.instance!!
        // a phone with no speech engine at all must say so, never stay silent
        assertTrue("${history()}", s.listening || history().any { it.contains("محرك استماع") })
        shot("6-listening")
        // after Zol was cut off while talking, the microphone opens again by itself
        say("مساعدة", 600); say("اسكت", 300)
        SystemClock.sleep(5000)
        if (s.listening) assertNotEquals("بفتح المايك…", s.hearing())
        inst.runOnMainSync { s.stopListening() }
        SystemClock.sleep(500)
        assertFalse(s.listening)
        healthy("listening")
    }

    @Test fun g_theAgentSaysWhatIsMissing() {
        prefs.edit().remove("gemini_key").putString("ai_url", "").putString("ai_model", "").commit()
        assertTrue(say("نفذ افتح الساعة").any { it.contains("مفتاح Gemini") })
    }

    /** Google itself answers here: a wrong key must be called a wrong key. */
    @Test fun h_aWrongKeyIsToldByGoogle() {
        val chat = GeminiChat().ask("AIzaSyWrongWrongWrongWrongWrongWrongWro", "s", "u")
        assertTrue("$chat", chat is GeminiChat.Answer.Fail && chat.why == GeminiChat.Why.BAD_KEY)
        val ear = GeminiEar().check("AIzaSyWrongWrongWrongWrongWrongWrongWro", listOf("ar-EG"))
        assertTrue("$ear", ear is GeminiEar.Refused)
        // and in the app: a question that needs the key gets the reason, not "I did not understand"
        prefs.edit().putString("gemini_key", "AIzaSyWrongWrongWrongWrongWrongWrongWro").putBoolean("ai_gemini", true).commit()
        val said = say("منو اخترع التلفون القديم زاتو", 9000)
        assertTrue("$said", said.any { it.contains("المفتاح") })
        prefs.edit().remove("gemini_key").remove("ai_gemini").commit()
    }

    /** The live conversation on a real system: asked for without a key, then with a wrong one, it says why and gives the microphone back. */
    @Test fun h2_liveTalkFailsPlainlyAndCleansUp() {
        prefs.edit().remove("gemini_key").commit()
        assertTrue("${say("المحادثة الحية")}", history().any { it.contains("مفتاح") })
        open(MainActivity::class.java)
        prefs.edit().putString("gemini_key", "AIzaSyWrongWrongWrongWrongWrongWrongWro").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).commit()
        say("المحادثة الحية", 1500)
        wait("The refusal was not told", 25_000) { history().any { it.contains("انتهت المحادثة") } }
        assertTrue("${history()}", history().any { it.contains("المفتاح") || it.contains("اتقطعت") })
        assertFalse("المحادثة" in JarvisService.instance!!.running())
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").commit()
        healthy("live talk")
    }

    /** The warm voice cannot be had (wrong key): the phone's voice says it, and Zol listens again. */
    @Test fun h3_theVoiceNeverLeavesHimSilentOrStuck() {
        prefs.edit().putString("gemini_key", Secrets.seal("AIzaSyWrongWrongWrongWrongWrongWrongWro")).putBoolean("ai_gemini", true).commit()
        assertTrue(JarvisService.instance!!.warmVoiceOn())
        say("كم الساعة", 12_000)
        healthy("voice")
        assertNotEquals("بتكلم… قول «وقف» لو داير أسكت", JarvisService.instance!!.hearing())
        prefs.edit().remove("gemini_key").remove("ai_gemini").commit()
    }

    @Test fun h4_keysAreKeptEncrypted() {
        prefs.edit().putString("gemini_key", "AQ.plain-key-from-before").commit()
        Secrets.sealOld(app); SystemClock.sleep(300)
        assertFalse(prefs.getString("gemini_key", "")!!.contains("plain"))
        assertEquals("AQ.plain-key-from-before", Secrets.get(app, "gemini_key"))
        prefs.edit().remove("gemini_key").commit()
    }

    @Test fun h5_theAssistantButton() {
        app.startActivity(Intent(Intent.ACTION_ASSIST).setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        SystemClock.sleep(2_500)
        healthy("assistant")
        inst.runOnMainSync { JarvisService.instance!!.stopListening() }
        say("الرئيسية", 1_000)
    }

    /** The arrow must be seen, not only drawn: its yellow is looked for in a picture of the screen. */
    @Test fun h6_theArrowIsSeen() {
        open(FeaturesActivity::class.java); SystemClock.sleep(1_000)
        fun yellow(): Int {
            val b = ui.takeScreenshot().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            return px.count { val r = it shr 16 and 255; val g = it shr 8 and 255; val bl = it and 255; r > 240 && g in 180..205 && bl < 40 }
        }
        val before = yellow()
        val said = say("وين زر رجوع", 1_300)
        val after = yellow()
        assertTrue("$said; yellow before $before, after $after", after > before + 350)
        shot("9-arrow")
        SystemClock.sleep(9_000)
        assertTrue("it goes away", yellow() < before + 150)
    }

    /** Google's part, played by the test on the phone itself: [script] gets each message and gives the answers. */
    private class Google(val script: (String) -> List<String>) {
        val server = java.net.ServerSocket(0)
        val seen: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
        @Volatile private var out: java.io.OutputStream? = null
        @Volatile var picture: String? = null
        init {
            kotlin.concurrent.thread(isDaemon = true) {
                while (true) {
                    val s = try { server.accept() } catch (_: Exception) { return@thread }
                    val input = java.io.DataInputStream(s.getInputStream()); val o = s.getOutputStream()
                    try {
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                        o.write("HTTP/1.1 101 Switching Protocols\r\n\r\n".toByteArray()); out = o
                        while (true) {
                            input.readUnsignedByte()
                            var n = (input.readUnsignedByte() and 0x7F).toLong()
                            if (n == 126L) n = input.readUnsignedShort().toLong() else if (n == 127L) n = input.readLong()
                            val mask = ByteArray(4).also { input.readFully(it) }
                            val d = ByteArray(n.toInt()).also { input.readFully(it) }
                            for (i in d.indices) d[i] = (d[i].toInt() xor mask[i % 4].toInt()).toByte()
                            val text = String(d)
                            if ("image/jpeg" in text) picture = text.substringAfter("\"data\":\"").substringBefore('"')
                            if ("realtimeInput" !in text || "\"text\"" in text) seen.add(text)
                            script(text).forEach { send(it) }
                        }
                    } catch (_: Exception) {}
                }
            }
        }
        @Synchronized fun send(m: String) {
            val b = m.toByteArray(); val o = out ?: return
            o.write(0x82)
            if (b.size < 126) o.write(b.size) else if (b.size < 65536) { o.write(126); o.write(b.size shr 8); o.write(b.size and 0xFF) }
            else { o.write(127); for (i in 7 downTo 0) o.write((b.size.toLong() shr (8 * i)).toInt() and 0xFF) }
            o.write(b); o.flush()
        }
        private var id = 0
        fun ask(tool: String, args: String): String { val c = "c${++id}"; send("""{"toolCall":{"functionCalls":[{"id":"$c","name":"$tool","args":$args}]}}"""); return c }
        fun said(words: String) = send("""{"serverContent":{"outputTranscription":{"text":"$words"}}}""")
        fun heard(words: String) = send("""{"serverContent":{"inputTranscription":{"text":"$words"}}}""")
    }

    /** A whole conversation: many orders one after another, features by name, "وقف" and then going on. */
    @Test fun h7_aLongConversation() {
        val g = Google { if ("\"setup\"" in it) listOf("""{"setupComplete":{}}""") else emptyList() }
        JarvisService.testServer = g.server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).commit()
        val service = JarvisService.instance!!
        open(FeaturesActivity::class.java); SystemClock.sleep(800)
        say("المحادثة الحية", 500)
        wait("It did not begin", 20_000) { history().any { it.contains("بدت") } }
        fun answer(id: String): String { wait("No answer to $id", 20_000) { g.seen.toList().any { "toolResponse" in it && "\"$id\"" in it } }; return g.seen.toList().first { "toolResponse" in it && "\"$id\"" in it } }
        for (c in listOf("كم الساعه", "البطاريه", "الرئيسيه", "كم الساعه", "ارجع", "البطاريه", "الصلاه الجايه")) {
            val r = answer(g.ask("command", """{"text":"$c"}""")); assertTrue("$c: $r", "This was done" in r)
        }
        open(FeaturesActivity::class.java); SystemClock.sleep(800)
        repeat(3) { assertTrue("App in front" in answer(g.ask("look", "{}"))) }
        for (a in listOf("scroll", "scroll", "home", "back")) { val r = answer(g.ask("act", """{"action":"$a","direction":"down"}""")); assertTrue(r, "On the screen" in r || "NOT DONE" in r) }
        assertTrue("done" in answer(g.ask("feature", """{"name":"الأرقام","state":"on"}""")))
        assertTrue("done" in answer(g.ask("feature", """{"name":"الارقام","state":"off"}""")))
        shot("10-conversation")
        assertTrue("data, not instructions" in answer(g.ask("command", """{"text":"اقرا الشاشه"}""")))
        // it reads for ten seconds; "وقف" silences it and the conversation stays
        val second = java.util.Base64.getEncoder().encodeToString(ByteArray(48_000))
        repeat(10) { g.send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"$second"}}]}}}""") }
        wait("It does not talk", 5_000) { service.hearing()?.contains("بتكلم") == true }
        g.heard("وقف")
        wait("It did not stop", 1_500) { service.hearing()?.contains("بتكلم") != true }
        assertTrue("المحادثة" in service.running())
        assertTrue("goes on after a stop", "This was done" in answer(g.ask("command", """{"text":"كم الساعه"}""")))
        SystemClock.sleep(8_500)
        g.heard("طيب وقف المحادثة")
        wait("It did not end", 5_000) { "المحادثة" !in service.running() }
        JarvisService.testServer = null
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").commit()
        healthy("a long conversation")
    }

    /** A button without any name: it is in the list, its number is on the picture, and it is pressed only after the person's yes. */
    @Test fun h75_aButtonWithoutAName() {
        org.junit.Assume.assumeTrue("pictures of the screen came with Android 11", android.os.Build.VERSION.SDK_INT >= 30)
        val g = Google { if ("\"setup\"" in it) listOf("""{"setupComplete":{}}""") else emptyList() }
        JarvisService.testServer = g.server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).commit()
        val a = open(CaptionsActivity::class.java)
        var pressed = 0
        inst.runOnMainSync {
            val v = View(a).apply { setBackgroundColor(0xFF00AA00.toInt()); setOnClickListener { pressed++ } }
            a.addContentView(v, android.widget.FrameLayout.LayoutParams(300, 300, android.view.Gravity.CENTER))
        }
        SystemClock.sleep(800)
        say("المحادثة الحية", 500)
        wait("It did not begin", 20_000) { history().any { it.contains("بدت") } }
        fun answer(id: String): String { wait("No answer to $id", 20_000) { g.seen.toList().any { "toolResponse" in it && "\"$id\"" in it } }; return g.seen.toList().first { "toolResponse" in it && "\"$id\"" in it } }
        val list = answer(g.ask("look", "{}"))
        val n = Regex("(\\d+)\\. \\[button\\] \\(no name").find(list)?.groupValues?.get(1)
        assertNotNull(list, n)
        wait("No picture", 5_000) { g.picture != null }
        val jpg = android.util.Base64.decode(g.picture, 0)
        val b = android.graphics.BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
        java.io.File(app.getExternalFilesDir(null), "marks.jpg").writeBytes(jpg)
        sh("cp ${app.getExternalFilesDir(null)}/marks.jpg /sdcard/Download/zol-11-marks.png")
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val marked = px.count { (it shr 16 and 255) > 180 && (it shr 8 and 255) < 50 && (it and 255) in 70..150 }
        assertTrue("numbers on the picture: $marked in ${b.width}x${b.height}", marked > 300)
        // Zol's own screens always ask first
        assertTrue("WAITING" in answer(g.ask("act", """{"action":"tap","n":$n,"text":"المربع الأخضر"}""")))
        assertEquals(0, pressed)
        assertTrue("no yes yet", "NOT DONE" in answer(g.ask("confirm", "{}")))
        g.said("أضغط المربع؟"); g.heard("أيوه"); SystemClock.sleep(300)
        answer(g.ask("confirm", "{}"))
        assertEquals("pressed once, after the yes", 1, pressed)
        g.heard("اقفل المحادثة")
        wait("It did not end", 5_000) { "المحادثة" !in JarvisService.instance!!.running() }
        JarvisService.testServer = null
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").commit()
        healthy("nameless")
    }

    /** The phone's own keys, pressed as hardware from the computer beside it. (Keys sent by "input keyevent" go around the service.) */
    private fun realKey(name: Int, seconds: String) { android.util.Log.i("ZolCall", " KEY $name $seconds"); SystemClock.sleep(((seconds.toDouble() + 2.0) * 1000).toLong()) }

    @Test fun h76_volumeKey() {
        val audio = app.getSystemService(android.media.AudioManager::class.java); val m = android.media.AudioManager.STREAM_MUSIC
        val s = JarvisService.instance!!
        fun level() = audio.getStreamVolume(m)
        fun press(key: Int, seconds: String = "0.1") = realKey(key, seconds)
        inst.runOnMainSync { s.stopListening() }; audio.setStreamVolume(m, 8, 0); SystemClock.sleep(500)
        press(114)                                        // the first press may only bring up the phone's volume panel
        val shown = level(); assertTrue("one press: 8 -> $shown", shown in 7..8)
        press(114); assertEquals("one press, one step", shown - 1, level())
        press(114); assertEquals("and again", shown - 2, level())
        press(115); assertEquals("up as well", shown - 1, level())
        press(115); assertEquals(shown, level())
        assertFalse("short presses are only the volume", s.listening)
        val before = level()
        press(114, "1.3"); assertTrue("held: Zol listens", s.listening); assertEquals("held: the sound is as it was", before, level())
        inst.runOnMainSync { s.stopListening() }
        // Zol is busy just then: the hold is still known, by the key's own clock
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ SystemClock.sleep(1_800) }, 100)
        press(114, "1.0"); SystemClock.sleep(1_000)
        assertTrue("held while Zol was busy", s.listening); assertEquals("the sound came back", before, level())
        inst.runOnMainSync { s.stopListening() }
        // the sound is off: holding still calls him
        audio.setStreamVolume(m, 0, 0); SystemClock.sleep(500); press(114, "1.0"); assertTrue("held with no sound", s.listening)
        inst.runOnMainSync { s.stopListening() }; audio.setStreamVolume(m, 6, 0)
        healthy("volume key")
    }

    @Test fun h77_closeAndGoBackToAnApp() {
        say("افتح الإعدادات", 3_000)
        val settings = front()
        assertTrue(settings, settings.contains("settings"))
        say("الرئيسية", 2_000)
        say("التطبيق السابق", 3_000)
        assertEquals("${history()}", settings, front())
        val said = say("اقفل التطبيق ده", 9_000)
        android.util.Log.i("ZolTest", "close: $said")
        assertTrue("$said", said.any { it.contains("قفلت") || it.contains("طلعت من") })
        assertNotEquals(settings, front())
        healthy("close")
    }

    /** A real incoming call from the emulator's network cannot be made here, so the ringing itself is played: asked by name, and nothing left over. */
    @Test fun h78_anIncomingCall() {
        val s = JarvisService.instance!!
        inst.runOnMainSync { s.stopListening(); JarvisService.history.clear() }
        s.ringing("com.whatsapp", "نفوه", emptyList())
        s.ringing("com.whatsapp", "نفوه", emptyList())
        SystemClock.sleep(700)
        assertEquals("${history()}", 1, history().count { it.contains("نفوه متصل بيك. أرد ولا أرفض") })
        wait("It listens for the answer or says why not", 5_000) { s.listening || history().any { it.contains("محرك") } }
        SystemClock.sleep(3_000)                              // the phone is not ringing: it is over
        assertFalse("listening is off again, as it was", s.listening)
        healthy("a call")
        assertTrue("${say("رقم اثنين")}", history().none { it.contains("Done") || it.contains("There is no") })
    }

    /** The ringtone is low only for the question. It is loud again while the phone still rings, and after a crash. */
    @Test fun h785_theRingtoneComesBack() {
        val s = JarvisService.instance!!
        val audio = app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val ringer = android.media.AudioManager.STREAM_RING
        fun level() = audio.getStreamVolume(ringer)
        val first = level()
        sh("cmd notification set_dnd off"); audio.setStreamVolume(ringer, 5, 0); SystemClock.sleep(300)
        assertEquals(5, level())
        try {
            JarvisService.testRinging = true
            s.ringing("com.whatsapp", "نفوه", emptyList()); val began = SystemClock.elapsedRealtime()
            wait("It never went low", 2_000) { level() == 1 }
            wait("The ringtone stayed low: ${level()}", 14_000) { level() == 5 }
            android.util.Log.i("ZolTest", "ring back after ${SystemClock.elapsedRealtime() - began} ms")
            // still the same call: its notification is renewed, and the ringtone is left alone
            repeat(8) { s.ringing("com.whatsapp", "نفوه", emptyList()); SystemClock.sleep(500); assertEquals(5, level()) }
            JarvisService.testRinging = false; SystemClock.sleep(2_500); assertEquals(5, level())

            // the caller gives up during the question
            JarvisService.testRinging = true; s.ringing("com.whatsapp", "نفوه", emptyList()); wait("Not low", 2_000) { level() == 1 }
            JarvisService.testRinging = false; wait("Low after the call", 4_000) { level() == 5 }

            // the person turns it down themselves: theirs stays
            JarvisService.testRinging = true; s.ringing("com.whatsapp", "نفوه", emptyList()); wait("Not low", 2_000) { level() == 1 }
            audio.setStreamVolume(ringer, 3, 0); JarvisService.testRinging = false; SystemClock.sleep(3_000); assertEquals(3, level())
        } finally { JarvisService.testRinging = false; SystemClock.sleep(1_500); audio.setStreamVolume(ringer, first, 0) }
        healthy("the ringtone")
    }

    /** Silent, vibrate, general and "do not disturb": first without the permission, then with it. */
    @Test fun h786_howThePhoneRings() {
        val audio = app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        fun mode() = audio.ringerMode
        fun zen() = sh("settings get global zen_mode").trim()
        try {
            sh("cmd notification disallow_dnd ${app.packageName}"); audio.ringerMode = 2; SystemClock.sleep(500)
            assertTrue("${say("الوضع الصامت", 1_500)}", history().any { "محتاج إذنك" in it }); assertEquals(2, mode())
            sh("cmd notification allow_dnd ${app.packageName}"); SystemClock.sleep(800)
            say("الوضع الصامت", 1_000); assertEquals("${history()}", 0, mode())
            say("الوضع العام", 1_000); assertEquals("${history()}", 2, mode()); assertTrue(audio.getStreamVolume(android.media.AudioManager.STREAM_RING) > 0)
            val shakes = app.getSystemService(android.os.Vibrator::class.java).hasVibrator()
            say("وضع الاهتزاز", 1_000); assertEquals("${history()}", if (shakes) 1 else 2, mode()); if (!shakes) assertTrue(history().any { "ما فيهو هزاز" in it })
            say("الوضع العادي", 1_000); assertEquals("${history()}", 2, mode())
            say("شغل عدم الإزعاج", 2_000); assertNotEquals("${history()}", "0", zen())
            say("اقفل عدم الإزعاج", 2_000); assertEquals("${history()}", "0", zen())
        } finally { sh("cmd notification allow_dnd ${app.packageName}"); audio.ringerMode = 2; sh("cmd notification set_dnd off") }
        healthy("the phone's modes")
    }

    /** A real call, made from the computer beside the phone: announced, answered by voice, nothing heard during it, and listening again after it. */
    @Test fun h787_aRealCall() {
        val s = JarvisService.instance!!
        val audio = app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val ringer = android.media.AudioManager.STREAM_RING
        fun computer(what: String) { android.util.Log.i("ZolCall", what) }
        sh("cmd notification allow_listener ${app.packageName}/${app.packageName}.JarvisNotifications"); prefs.edit().putBoolean("read_notifs", true).commit()
        SystemClock.sleep(1_500); val first = audio.getStreamVolume(ringer); audio.setStreamVolume(ringer, 5, 0)
        inst.runOnMainSync { s.startListening(false); JarvisService.history.clear() }; assertTrue(s.listening)
        try {
            computer("RING")
            wait("The call was not announced; mode=${audio.mode}", 30_000) { history().any { "متصل بيك" in it } }
            assertTrue("low for the question", audio.getStreamVolume(ringer) < 5)
            wait("The ringtone stayed low", 14_000) { audio.getStreamVolume(ringer) == 5 }
            assertEquals("and it rings still", android.media.AudioManager.MODE_RINGTONE, audio.mode)
            inst.runOnMainSync { s.processResults(listOf("رد")) }
            wait("Not answered: mode=${audio.mode}", 12_000) { audio.mode == android.media.AudioManager.MODE_IN_CALL }
            wait("Zol listens to the call", 4_000) { !s.listening }
            inst.runOnMainSync { s.startListening(false) }; SystemClock.sleep(17_000)        // his own watchdog looks every 15 s
            assertFalse("${history()}", s.listening)
            computer("HANG")
            wait("He did not listen again: mode=${audio.mode}", 15_000) { s.listening }
            assertTrue("${history()}", history().any { "بدت مكالمة" in it } && history().any { "انتهت المكالمة" in it })
        } finally { computer("HANG"); SystemClock.sleep(2_000); inst.runOnMainSync { s.stopListening() }; audio.setStreamVolume(ringer, first, 0); prefs.edit().putBoolean("read_notifs", false).commit() }
        healthy("a real call")
    }

    /** A song plays on the phone while Zol listens: he notices, stays well, and the commands for it do no harm. */
    @Test fun h79_overASong() {
        val s = JarvisService.instance!!
        val rate = 16_000
        val tone = ShortArray(rate * 12) { (Math.sin(it * 2 * Math.PI * 440 / rate) * 6_000).toInt().toShort() }
        val track = android.media.AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(tone.size * 2).build()
        track.write(tone, 0, tone.size)
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("stt_cloud", true).commit()
        inst.runOnMainSync { s.startListening(false) }
        SystemClock.sleep(1_500)
        track.play()
        SystemClock.sleep(6_000)
        healthy("a song"); assertTrue(s.listening)
        for (c in listOf("وقف الفيديو", "كمل الفيديو", "الفيديو البعدو", "وطي صوت الفيديو", "تخطى الإعلان")) { val said = say(c, 700); healthy(c); assertFalse("$c: $said", said.any { it.contains("لم أفهم") || it.contains("أفكر") }) }
        track.stop(); track.release()
        inst.runOnMainSync { s.stopListening() }
        prefs.edit().remove("gemini_key").putBoolean("stt_cloud", false).commit()
    }

    /** From his report: to the end in one order, and a list of features opened without a question. */
    @Test fun h795_toTheEndAndTheLists() {
        val g = Google { if ("\"setup\"" in it) listOf("""{"setupComplete":{}}""") else emptyList() }
        JarvisService.testServer = g.server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).commit()
        open(FeaturesActivity::class.java); SystemClock.sleep(800)
        say("المحادثة الحية", 500)
        wait("It did not begin", 20_000) { history().any { it.contains("بدت") } }
        fun answer(id: String): String { wait("No answer to $id", 24_000) { g.seen.toList().any { "toolResponse" in it && "\"$id\"" in it } }; return g.seen.toList().first { "toolResponse" in it && "\"$id\"" in it } }
        val end = answer(g.ask("act", """{"action":"scroll","direction":"bottom"}"""))
        assertTrue(end, "it ends here" in end)
        val n = Regex("(\\d+)\\. \\[button\\] الإعداد والصيانة").find(end)?.groupValues?.get(1)
        assertNotNull("the last list is on the screen: $end", n)
        val list = answer(g.ask("act", """{"action":"tap","n":$n}"""))
        assertTrue("opened at once: $list", "WAITING" !in list && "تقرير مشكلة" in list)
        answer(g.ask("act", """{"action":"back"}"""))
        answer(g.ask("command", """{"text":"افتح تطبيق زول"}""")).let { assertTrue(it, "This was done" in it && "no such command" !in it) }
        g.heard("اقفل المحادثة")
        wait("It did not end", 5_000) { "المحادثة" !in JarvisService.instance!!.running() }
        JarvisService.testServer = null
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").commit()
        healthy("to the end")
    }

    /** The ordinary "يا زول": he opens an app and does something in it with one sentence, then goes on without being called. */
    @Test fun h796_heLooksAndDoes() {
        val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        val server = java.net.ServerSocket(0)
        // Gemini's part: press what is asked for, by its place in the list it was given
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val c = try { server.accept() } catch (_: Exception) { break }
                try {
                    val input = java.io.DataInputStream(c.getInputStream()); val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    val size = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt()
                    val body = if (size != null) ByteArray(size).also { input.readFully(it) }.toString(Charsets.UTF_8) else {
                        val b = java.io.ByteArrayOutputStream()
                        while (true) { val l = StringBuilder(); while (!l.endsWith("\r\n")) l.append(input.read().toChar()); val n = l.trim().toString().toInt(16)
                            if (n == 0) break; b.write(ByteArray(n).also { input.readFully(it) }); input.readFully(ByteArray(2)) }
                        b.toString("UTF-8")
                    }
                    asked.add(body)
                    val network = Regex("(\\d+)\\. \\[[^\\]]*\\] (?:Network|الشبكة)").find(body)?.groupValues?.get(1)
                    val step = when {
                        "ونسة" in body -> """{\"action\":\"done\",\"text\":\"\"}"""
                        network != null -> """{\"action\":\"tap\",\"n\":$network,\"last\":true}"""
                        else -> """{\"action\":\"say\",\"text\":\"ما لقيتو\"}"""
                    }
                    val answer = """{"candidates":[{"content":{"parts":[{"text":"$step"}]},"finishReason":"STOP"}]}""".toByteArray()
                    c.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(answer); flush() }
                } catch (_: Exception) {} finally { c.close() }
            }
        }
        JarvisService.testServer = server.localPort; JarvisService.testChat = server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).putBoolean("agent_on", true).commit()
        say("الرئيسية", 1_500)
        val said = say("افتح الإعدادات اضغط الخيار الأول", 500)
        wait("Nobody was asked: $said", 15_000) { asked.isNotEmpty() }
        wait("It was not finished; ${asked.map { it.takeLast(1200) }}", 25_000) { history().any { it.contains("تمام") } }
        assertEquals("one question was enough", 1, asked.size)
        assertTrue("Settings in front", front().contains("settings"))
        val titles = history(); android.util.Log.i("ZolTest", "seeing: $titles")
        assertTrue("$titles", titles.any { it.contains("بعاين الشاشة") } && titles.any { it.contains("tap") })
        say("ارجع", 1_500)
        healthy("looking and doing")
        server.close(); JarvisService.testServer = null; JarvisService.testChat = null
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").putBoolean("agent_on", false).commit()
    }

    /** A slow line: an old answer does not come after a new order, and a silence is explained. Then "اكتب" and what to write. */
    @Test fun h797_aSlowLine() {
        val server = java.net.ServerSocket(0); var delay = 5_000L; val calls = java.util.concurrent.atomic.AtomicInteger()
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val c = try { server.accept() } catch (_: Exception) { break }
                kotlin.concurrent.thread(isDaemon = true) {
                    try {
                        calls.incrementAndGet(); val began = SystemClock.elapsedRealtime(); val input = c.getInputStream(); c.soTimeout = 500
                        val b = ByteArray(8192)
                        while (SystemClock.elapsedRealtime() - began < delay) try { if (input.read(b) < 0) break } catch (_: java.net.SocketTimeoutException) {}
                        val answer = """{"candidates":[{"content":{"parts":[{"text":"{\"reply\":\"كلام قديم\"}"}]},"finishReason":"STOP"}]}""".toByteArray()
                        c.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(answer); flush() }
                    } catch (_: Exception) {} finally { c.close() }
                }
            }
        }
        JarvisService.testServer = server.localPort; JarvisService.testChat = server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).commit()
        say("احكي لي عن تاريخ سواكن زمان", 500)
        wait("In time it is said", 10_000) { history().any { "كلام قديم" in it } }
        say("احكي لي عن تاريخ سواكن زمان", 1_500)
        inst.runOnMainSync { JarvisService.instance!!.handleText("الساعة كم") }
        wait("The old answer was not dropped", 10_000) { history().any { "رد متأخر" in it } }
        assertTrue("${history()}", history().none { "كلام قديم" in it } && history().any { "الساعة" in it && "زول:" in it })
        delay = 60_000
        say("احكي لي عن تاريخ سواكن زمان", 500)
        wait("The silence was not explained", 14_500) { history().any { "النت بطيء" in it } }
        assertTrue("it went to Google each time", calls.get() >= 3)
        server.close(); JarvisService.testServer = null; JarvisService.testChat = null
        prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").commit()

        val main = open(MainActivity::class.java); val field = main.findViewById<android.widget.EditText>(R.id.input)
        inst.runOnMainSync { field.setText(""); field.requestFocus() }
        SystemClock.sleep(800)
        assertTrue("${say("اكتب", 300)}", history().any { "أكتب شنو" in it })
        inst.runOnMainSync { JarvisService.instance!!.processResults(listOf("سلام عليكم كيف حالكم")) }
        wait("It was not written: ${history()}", 5_000) { "سلام عليكم" in field.text.toString() }
        healthy("a slow line")
    }

    /** Straight to the place: a settings page and its switch, the text in a field, down to a word, removing an app, closing all. */
    @Test fun h7975_straightThere() {
        fun place() = sh("settings get secure location_mode").trim()
        sh("cmd location set-location-enabled true"); SystemClock.sleep(500)
        say("اقفل تحديد الموقع", 500)
        SystemClock.sleep(9_000); shot("14-place"); android.util.Log.i("ZolTest", "place: ${place()} ${history()}")
        wait("Location did not go off: ${place()}", 25_000) { place() == "0" && history().any { "قفلت تحديد الموقع" in it || "فتح سؤال" in it } }
        if (history().any { "فتح سؤال" in it }) say("ارجع", 1_200)                  // Android 16 tells what that means, in a box
        say("شغل تحديد الموقع", 500)
        wait("Location did not come on: ${place()}", 25_000) { history().any { "شغّلت تحديد الموقع" in it } }
        sh("cmd location set-location-enabled true")
        fun wifi() = sh("settings get global wifi_on").trim() != "0"
        fun air() = sh("settings get global airplane_mode_on").trim() == "1"
        sh("svc wifi enable"); wait("no Wi-Fi to begin with", 10_000) { wifi() }
        // Android keeps this page for accessibility tools: Zol sees it, and what is on it is not for the cloud
        say("افتح إعدادات الواي فاي", 3_000)
        inst.runOnMainSync { val s = JarvisService.instance!!; android.util.Log.i("ZolTest", "hidden=${s.hiddenOnScreen()}"); if (android.os.Build.VERSION.SDK_INT >= 34) { assertTrue("private and not seen as such", s.hiddenOnScreen()); assertFalse(s.screenText(), "AndroidWifi" in s.screenText()) } }
        say("اقفل الواي فاي", 500); wait("Wi-Fi is still on", 30_000) { !wifi() && history().any { "قفلت الواي فاي" in it } }
        say("افتح الواي فاي", 500); wait("Wi-Fi is still off", 30_000) { wifi() && history().any { "شغّلت الواي فاي" in it } }
        try {
            assertTrue("asked first: ${say("شغل وضع الطيران")}", history().any { "نعم أو لا" in it } && !air())
            say("نعم", 500); wait("Not on", 30_000) { air() && history().any { "شغّلت وضع الطيران" in it } }
            say("اقفل وضع الطيران", 500); wait("Not off", 30_000) { !air() && history().any { "قفلت وضع الطيران" in it } }
        } finally { sh("cmd connectivity airplane-mode disable") }
        fun night() = "yes" in sh("cmd uimode night")
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            say("شغل الوضع الداكن", 500); wait("Not dark: ${sh("cmd uimode night")}", 30_000) { night() }; SystemClock.sleep(2_500)
            say("اقفل الوضع الداكن", 500); wait("Still dark", 30_000) { !night() }; SystemClock.sleep(1_500)
        }
        say("افتح إعدادات البلوتوث", 1_500); assertTrue(front(), "settings" in front())
        say("الرئيسية", 1_200)

        sh("am start -a android.settings.SETTINGS --activity-clear-task"); SystemClock.sleep(2_500)
        val word = if (app.resources.configuration.locales[0].language == "ar") "النظام" else "System"
        say("انزل لحد ما تلقى $word", 500)
        wait("$word was not found", 25_000) { history().any { "لقيتها" in it } }
        say("انزل لحد ما تلقى قزقزقز", 500)
        wait("It never gave up", 40_000) { history().any { "ما لقيت" in it } }
        say("الرئيسية", 1_200)

        val main = open(MainActivity::class.java); val field = main.findViewById<android.widget.EditText>(R.id.input)
        fun text(): String { var x = ""; inst.runOnMainSync { x = field.text.toString() }; return x }
        inst.runOnMainSync { field.setText("سلام يا أحمد"); field.setSelection(field.text.length); field.requestFocus() }; SystemClock.sleep(800)
        assertTrue("${say("انسخ")}", history().any { "نسختو" in it })
        say("امسح"); assertEquals("", text())
        say("تراجع"); assertEquals("سلام يا أحمد", text())
        say("امسح"); say("الصق"); assertEquals("سلام يا أحمد", text())
        say("حدد الكل"); say("قص"); assertEquals("", text())

        assertTrue("${say("احذف تطبيق زول")}", history().any { "ده أنا" in it })
        assertTrue("${say("الساعة كم في دبي")}", history().any { "في دبي" in it }); assertTrue("${say("المساحة كم")}", history().any { "جيجا" in it })
        sh("am start -a android.settings.SETTINGS"); SystemClock.sleep(1_500)
        say("اقفل كل التطبيقات", 500)
        wait("Close all said nothing", 40_000) { history().any { "قفلت كل" in it || "ما لقيت زر" in it } }
        android.util.Log.i("ZolTest", "closeall: ${history()}")
        assertTrue("closed: ${history()}", history().any { "قفلت كل" in it })
        healthy("straight there")
    }

    /** Words marked in any app: Zol is in the menu, answers on a card by finger and by voice, and gives the corrected words back. */
    @Test fun h7977_askAboutMarkedWords() {
        val menu = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"), 0)
        assertTrue("Zol is not in the menu", menu.any { it.activityInfo.packageName == app.packageName && it.loadLabel(app.packageManager).toString() == "اسأل زول" })
        val server = java.net.ServerSocket(0); val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val c = try { server.accept() } catch (_: Exception) { break }
                try {
                    c.soTimeout = 700; val got = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
                    try { while (true) { val n = c.getInputStream().read(b); if (n < 0) break; got.write(b, 0, n) } } catch (_: java.net.SocketTimeoutException) {}
                    val body = got.toString("UTF-8"); asked.add(body)
                    val words = if ("Correct the spelling" in body) "مرحباً يا أحمد" else if ("Explain the text" in body) "يعني الموعد اتأجل" else "رد"
                    val answer = """{"candidates":[{"content":{"parts":[{"text":"$words"}]},"finishReason":"STOP"}]}""".toByteArray()
                    c.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(answer); flush() }
                } catch (_: Exception) {} finally { c.close() }
            }
        }
        JarvisService.testServer = server.localPort; JarvisService.testChat = server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).commit()
        fun card(words: String, readOnly: Boolean) = inst.startActivitySync(Intent(Intent.ACTION_PROCESS_TEXT).setClass(app, AskTextActivity::class.java).setType("text/plain").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Intent.EXTRA_PROCESS_TEXT, words).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, readOnly)) as AskTextActivity
        try {
            val a = card("تم تأجيل الموعد", true); wait("The card is not up", 5_000) { AskTextActivity.current === a }
            SystemClock.sleep(800); assertEquals("opening it sends nothing", 0, asked.size)
            inst.runOnMainSync { JarvisService.history.clear(); JarvisService.instance!!.handleText("اشرحو") }
            wait("No explanation", 12_000) { a.result == "يعني الموعد اتأجل" }
            assertTrue("تم تأجيل الموعد" in asked.toList().last()); SystemClock.sleep(700); shot("15-ask")
            assertTrue("the words are not kept: ${history()}", history().none { "الموعد" in it })
            inst.runOnMainSync { JarvisService.instance!!.handleText("اقفل") }; wait("It did not close", 5_000) { a.isFinishing }

            val b = card("مرحبن يا احمد", false); wait("The card is not up", 5_000) { AskTextActivity.current === b }
            inst.runOnMainSync { JarvisService.instance!!.handleText("صلّح الكتابة") }; wait("Not corrected", 12_000) { b.result == "مرحباً يا أحمد" }
            inst.runOnMainSync { JarvisService.instance!!.handleText("بدّلو") }; wait("Not given back", 5_000) { b.replaced == "مرحباً يا أحمد" && b.isFinishing }
        } finally {
            server.close(); JarvisService.testServer = null; JarvisService.testChat = null; prefs.edit().remove("gemini_key").remove("ai_gemini").commit()
        }
        healthy("marked words")
    }

    /** Told once about an app: kept, read back, given to the model in that app and in no other, and deleted after a yes. */
    @Test fun h7978_notesForAnApp() {
        prefs.edit().remove("app_notes").commit()
        val server = java.net.ServerSocket(0); val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val c = try { server.accept() } catch (_: Exception) { break }
                try {
                    c.soTimeout = 700; val got = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
                    try { while (true) { val n = c.getInputStream().read(b); if (n < 0) break; got.write(b, 0, n) } } catch (_: java.net.SocketTimeoutException) {}
                    asked.add(got.toString("UTF-8"))
                    val answer = """{"candidates":[{"content":{"parts":[{"text":"{\"action\":\"done\",\"text\":\"خلصت\"}"}]},"finishReason":"STOP"}]}""".toByteArray()
                    c.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(answer); flush() }
                } catch (_: Exception) {} finally { c.close() }
            }
        }
        JarvisService.testServer = server.localPort; JarvisService.testChat = server.localPort
        prefs.edit().putString("gemini_key", "AIzaSyTestTestTestTestTestTestTestTestT").putBoolean("ai_gemini", true).putBoolean("ai_screen", true).putBoolean("agent_on", true).commit()
        try {
            say("افتح الإعدادات", 3_500)
            assertTrue("${say("تذكر هنا إن الخيار المهم هو الشبكة")}", history().any { "يعني" in it })
            assertTrue("${say("تذكر هنا كلمة السر أسد")}", history().any { "ما بحفظها" in it })
            assertTrue("${say("ملاحظاتي")}", history().any { "الشبكة" in it && "أسد" !in it })
            asked.clear(); say("نفذ اختار الخيار المهم", 500); wait("The model was not asked", 15_000) { asked.size > 0 }
            assertTrue("the note did not go with it", "الخيار المهم هو الشبكة" in asked.toList().first()); wait("not finished", 10_000) { history().any { "خلصت" in it } }
            say("الرئيسية", 2_000); asked.clear(); say("نفذ اختار الخيار المهم", 500); wait("The model was not asked", 15_000) { asked.size > 0 }
            assertFalse("the note went out from another screen", "هو الشبكة" in asked.toList().first()); wait("not finished", 10_000) { history().any { "خلصت" in it } }
            say("افتح الإعدادات", 3_000)
            // a nickname finds the person in the phone's own contacts, with the letter stuck to it; nothing is sent without a yes
            sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:zol --bind account_name:s:zol")
            val id = Regex("_id=(\\d+)").findAll(sh("content query --uri content://com.android.contacts/raw_contacts --projection _id")).last().groupValues[1]
            sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Othmanzol")
            sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:0912000111")
            SystemClock.sleep(1_000)
            say("تذكر هنا أخوي هو Othmanzol")
            assertTrue("${say("ارسل رسالة لأخوي تقول وصلت")}", history().any { "Othmanzol" in it && "نعم أو لا" in it }); say("لا")
            say("امسح آخر ملاحظة"); say("امسح آخر ملاحظة"); assertEquals("", prefs.getString("app_notes", ""))
        } finally {
            server.close(); JarvisService.testServer = null; JarvisService.testChat = null
            prefs.edit().remove("gemini_key").remove("ai_gemini").remove("ai_screen").remove("app_notes").commit()
        }
        healthy("notes")
    }

    /** The look: pictures for the eye of whoever builds it. */
    @Test fun h798_theLook() {
        open(MainActivity::class.java)
        inst.runOnMainSync { JarvisService.history.clear(); JarvisService.history.addAll(listOf("سمعت: يا زول افتح يوتيوب شغّل الفيديو الأول", "زول: تمام، شغّلتو ليك.")); JarvisService.instance!!.startListening(false) }
        open(MainActivity::class.java); SystemClock.sleep(1_500)
        shot("12-home-listening")
        inst.runOnMainSync { JarvisService.instance!!.stopListening() }
        say("لوحة الكلام", 1_200); shot("13-board"); say("اقفل لوحة الكلام", 600)
        healthy("the look")
    }

    /** Reading the screen stops at a word, and Zol is ready at once. */
    @Test fun h8_readingStops() {
        open(FeaturesActivity::class.java); SystemClock.sleep(800)
        say("اقرا الشاشة", 1_500)
        assertTrue("القراية" in JarvisService.instance!!.running())
        say("وقف", 600)
        assertFalse("${JarvisService.instance!!.running()}", "القراية" in JarvisService.instance!!.running())
        assertTrue("${say("كم الساعة")}", history().any { it.contains("الساعة") })
        healthy("reading")
    }

    /** Features by their names, the ones that need a screen too. */
    @Test fun h9_featuresByVoice() {
        for (c in listOf("شغل ميزة الأرقام", "وقف الأرقام", "شغل ميزة لوحة الكلام", "اقفل لوحة الكلام", "شغل المسبحة", "وقف المسبحة", "افتح بنك الصوت", "افتح التقرير", "افتح الميزات")) {
            val said = say(c, 1_300)
            healthy(c)
            assertFalse("$c: $said", said.any { it.contains("لم أجد تطبيق") || it.contains("لم أفهم") || it.contains("أفكر") })
        }
        assertEquals(app.packageName, front())
        say("وقف كل حاجة")
    }

    @Test fun i_keyBoxAndOtherScreensOpen() {
        val a = open(MainActivity::class.java)
        inst.runOnMainSync { a.findViewById<View>(R.id.btnGeminiKey).performClick() }
        shot("7-key")
        for (c in listOf(VoiceBankActivity::class.java, CaptionsActivity::class.java, FeaturesActivity::class.java)) { open(c); SystemClock.sleep(800); healthy(c.simpleName) }
        for (e in listOf("wizard", "voice")) { open(MainActivity::class.java, e); SystemClock.sleep(800); healthy(e) }
        shot("8-voice-settings")
    }
}
