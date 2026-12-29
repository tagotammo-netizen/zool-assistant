package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class BargeAndFeaturesTest {
    private fun wanted(title: String, on: Boolean = true) = Cmd.Feature(title, on).let { Commands.featureCmd(it) ?: it }
    private var t = 0L
    private fun BargeIn.play(ms: Int, level: (Int) -> Double): Boolean { var hit = false; for (i in 0 until ms / 20) { t += 20; if (feed(level(i), true, t)) hit = true }; return hit }

    @Test fun zolDoesNotInterruptHimself() {
        val b = BargeIn()
        assertFalse(b.play(20_000) { 300.0 + 250 * Math.sin(it / 7.0) })             // speech goes up and down
        assertTrue("the person, over it", b.play(500) { 1_400.0 })
    }

    @Test fun aShortNoiseIsNotThePerson() {
        val b = BargeIn(); b.play(2_000) { 40.0 }
        assertFalse(b.play(120) { 5_000.0 }); assertFalse(b.play(1_000) { 40.0 })
    }

    @Test fun aQuietEchoAndANormalVoice() { val b = BargeIn(); b.play(2_000) { 15.0 }; assertTrue(b.play(400) { 120.0 }) }

    @Test fun itLearnsFromAMistake() {
        val b = BargeIn(); b.play(2_000) { 100.0 }
        assertTrue(b.play(300) { 250.0 }); b.wrong()
        assertFalse(b.play(2_000) { 250.0 })
    }

    @Test fun stopWords() {
        for (s in listOf("وقف", "خلاص", "اقفل", "يا زول وقف", "خلاص وقف", "كفاية", "وقف القراية", "وقف وقف وقف", "اسكت يا زول")) assertTrue(s, Commands.isStop(s))
        for (s in listOf("وقف المروحة", "افتح الواتساب", "", "زول", "خلاص افتح الكاميرا")) assertFalse(s, Commands.isStop(s))
        assertEquals("وقف", Commands.lastStop("اضغط على الإعدادات وقف")); assertNull(Commands.lastStop("وقف المروحة"))
    }

    /** Every feature can be started by the name on its button, with any of the usual words. */
    @Test fun everyFeatureByItsName() {
        for (tile in Features.ALL.filter { it.command != "ساعدوني" }) for (v in listOf("شغل ميزة ", "افتح ميزة ", "شغل خاصية ")) {
            if (tile.title.startsWith("أبلغ")) continue
            assertEquals(v + tile.title, wanted(tile.title), Commands.parse(v + tile.title))
        }
        val apps = setOf("البطارية", "الرسائل", "الشاشة", "القرآن", "الاستماع", "الأذكار", "علّم زول", "التلفزيون والكمبيوتر")
        for (tile in Features.ALL.filter { it.command != "ساعدوني" && it.title !in apps }) for (v in listOf("شغل ", "افتح "))
            assertEquals(v + tile.title, wanted(tile.title), Commands.parse(v + tile.title))
        for (tile in Features.ALL.filter { it.command.isNotEmpty() }) assertNotNull(tile.title, Commands.parse(tile.command))
    }

    @Test fun asPeopleSayIt() {
        fun on(s: String, title: String) = assertEquals(s, wanted(title), Commands.parse(s))
        on("افتح بنك الصوت", "بنك صوتك"); on("شغل السبحة", "المسبحة"); on("افتح التقرير", "تقرير مشكلة"); on("شغل اختبار المايك", "اختبار المايك")
        on("شغل ميزة الترجمه", "الترجمة"); on("شغل لي ميزة التحكم بالعين", "التحكم بالعيون"); on("افتح صوت", "صوت زول")
        assertEquals(Cmd.Feature("", true), Commands.parse("افتح الميزات")); assertEquals(Cmd.StopAll, Commands.parse("وقف الميزات"))
    }

    @Test fun stoppingAFeatureNeverStartsIt() {
        for ((said, cmd) in listOf("وقف المسبحة" to Cmd.Tasbeeh(false), "اقفل لوحة الكلام" to Cmd.Board(false), "وقف الأرقام" to Cmd.Numbers(false),
            "وقف ميزة الشاشة ما تقفل" to Cmd.KeepScreen(false), "وقف التحكم بالعيون" to Cmd.Eyes(false), "وقف ميزة غمّق الشاشة" to Cmd.Dim(false),
            "وقف ميزة الزحليقة" to Cmd.Feature("ميزة الزحليقة", false))) assertEquals(said, cmd, Commands.parse(said))
    }

    @Test fun whatWorkedBeforeStillDoes() {
        assertEquals(Cmd.OpenApp("الواتساب"), Commands.parse("افتح الواتساب")); assertEquals(Cmd.OpenApp("الرسائل"), Commands.parse("افتح الرسائل"))
        assertEquals(Cmd.Flashlight(true), Commands.parse("شغل البطارية")); assertEquals(Cmd.QuranCtl("stop"), Commands.parse("وقف القرآن"))
        assertEquals(Cmd.StopListening, Commands.parse("وقف الاستماع")); assertTrue(Commands.parse("شغل سورة الكهف") is Cmd.Quran)
        assertEquals(Cmd.Hush, Commands.parse("خلاص")); assertEquals(Cmd.StopAll, Commands.parse("وقف كل حاجة"))
    }

    @Test fun fromTheReport() {
        assertTrue(Commands.isBareVerb("افتح")); assertFalse(Commands.isBareVerb("افتح الواتساب"))
        assertTrue(Commands.isSelf("\u200Fأنت")); assertTrue(Commands.isSelf("You")); assertFalse(Commands.isSelf("أنتصار"))
    }
}
