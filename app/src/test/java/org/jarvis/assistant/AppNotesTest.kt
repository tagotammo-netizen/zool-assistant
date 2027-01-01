package org.jarvis.assistant

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class AppNotesTest {
    private fun p(s: String) = Commands.parse(s)
    @After fun end() { Commands.appNames = emptySet() }

    @Test fun whatIsANote() {
        assertEquals(Cmd.NoteAdd("واتساب", "أخوي هو أحمد عثمان"), p("في واتساب، أخوي هو أحمد عثمان"))
        assertEquals(Cmd.NoteAdd("واتساب", "أخوي هو أحمد"), p("تذكر في واتساب إن أخوي هو أحمد"))
        assertEquals(Cmd.NoteAdd("يوتيوب", "قناتي المفضلة الجزيرة"), p("في يوتيوب، قناتي المفضلة الجزيرة"))
        assertEquals(Cmd.NoteAdd("فيسبوك", "ما تضغط على الإعلانات"), p("في فيسبوك، ما تضغط على الإعلانات"))
        assertEquals(Cmd.NoteAdd("", "الزر الأخضر هو الحفظ"), p("تذكر هنا إن الزر الأخضر هو الحفظ"))
        assertEquals(Cmd.NoteAdd("يوتيوب", "شغل بدون صوت"), p("لما أكون في يوتيوب شغل بدون صوت"))
        assertFalse(p("في دفتر اليوم أخوي هو أحمد") is Cmd.NoteAdd)
        Commands.appNames = setOf("دفتر اليوم"); assertEquals(Cmd.NoteAdd("دفتر اليوم", "أخوي هو أحمد"), p("في دفتر اليوم أخوي هو أحمد"))
    }

    @Test fun whatIsNoNote() {
        for (s in listOf("في يوتيوب شغل قرآن", "في يوتيوب شغلي فيديو جديد", "في واتساب افتح محادثة أحمد", "افتح واتساب", "تذكر إن أمي هي فاطمة", "ذكرني بالدوا الساعة خمسة", "ارسل لأحمد واتساب تقول أنا في البيت",
            "امسح", "امسح تطبيق واتساب", "اكتب في واتساب أخوي هو أحمد")) assertFalse("$s ${p(s)}", p(s) is Cmd.NoteAdd || p(s) is Cmd.NoteClear || p(s) is Cmd.NoteList)
        assertEquals(Cmd.Remember("أمي هي فاطمة"), p("تذكر إن أمي هي فاطمة"))
    }

    @Test fun readingAndDeleting() {
        assertEquals(Cmd.NoteList("واتساب"), p("ملاحظاتي في واتساب شنو؟")); assertEquals(Cmd.NoteList("واتساب"), p("ملاحظات واتساب")); assertEquals(Cmd.NoteList(""), p("ملاحظاتي"))
        assertEquals(Cmd.NoteClear("واتساب"), p("امسح ملاحظات واتساب")); assertEquals(Cmd.NoteClear("", true), p("امسح آخر ملاحظة"))
    }

    @Test fun keptAndUsed() {
        var l = emptyList<AppNotes.Note>()
        l = AppNotes.add(l, AppNotes.Note("wa", "أخوي هو أحمد")); l = AppNotes.add(l, AppNotes.Note("wa", "ما ترسل صور")); l = AppNotes.add(l, AppNotes.Note("fb", "صاحبي هو علي"))
        l = AppNotes.add(l, AppNotes.Note("wa", "أخوي هو عثمان"))
        assertEquals("the newest wins", "عثمان", AppNotes.alias(l, "wa", "أخوي")); assertEquals(3, l.size)
        assertEquals("said for another app, and only one is meant", "علي", AppNotes.alias(l, "sms", "صاحبي")); assertNull(AppNotes.alias(l, "wa", "أمي"))
        assertNull("two different people: not guessed", AppNotes.alias(AppNotes.add(l, AppNotes.Note("fb", "أخوي هو خالد")), "sms", "أخوي"))
        assertEquals(l, AppNotes.read(AppNotes.write(l))); assertEquals(emptyList<AppNotes.Note>(), AppNotes.read(""))
        assertTrue("عثمان" in AppNotes.forModel(l, "wa")); assertFalse("no other app's", "علي" in AppNotes.forModel(l, "wa")); assertEquals("", AppNotes.forModel(l, "bank"))
        repeat(20) { l = AppNotes.add(l, AppNotes.Note("x", "ملاحظة رقم $it")) }; assertEquals(AppNotes.PER_APP, l.count { it.app == "x" }); assertEquals(5, l.size - AppNotes.PER_APP + 2)
        for (s in listOf("كلمة السر حقتي أسد", "الرقم السري 1234", "بطاقتي 4111 1111 1111 1111")) assertTrue(s, AppNotes.secret(s))
        for (s in listOf("أخوي هو أحمد", "رقم أحمد 0912345678", "افتح السرعة الأولى")) assertFalse(s, AppNotes.secret(s))
    }

    @Test fun aNicknameInAMessage() {
        for (s in listOf("رسل لأخوي واتساب تقول إني وصلت", "ارسل لأخوي واتساب تقول وصلت")) { val c = p(s) as Cmd.WhatsApp; assertEquals(s, "أحمد", AppNotes.alias(listOf(AppNotes.Note("wa", "أخوي هو أحمد")), "wa", c.name)) }
    }
}
