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
        assertNotEquals("بتكلم… استنى لمن أخلص", JarvisService.instance!!.hearing())
        prefs.edit().remove("gemini_key").remove("ai_gemini").commit()
    }

    @Test fun h4_keysAreKeptEncrypted() {
        prefs.edit().putString("gemini_key", "AQ.plain-key-from-before").commit()
        Secrets.sealOld(app); SystemClock.sleep(300)
        assertFalse(prefs.getString("gemini_key", "")!!.contains("plain"))
        assertEquals("AQ.plain-key-from-before", Secrets.get(app, "gemini_key"))
        prefs.edit().remove("gemini_key").commit()
    }

    @Test fun h5_twoAppsAndTheAssistantButton() {
        val said = say("قسم الشاشة بين الإعدادات والساعة", 9_500)
        healthy("split screen")
        assertTrue("$said", said.any { it.contains("الاتنين") || it.contains("ما قبل") || it.contains("لم أجد") })
        android.util.Log.i("ZolTest", "split: $said")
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
        assertTrue("$said; yellow before $before, after $after", after > before + 1_500)
        shot("9-arrow")
        SystemClock.sleep(9_000)
        assertTrue("it goes away", yellow() < before + 500)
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
