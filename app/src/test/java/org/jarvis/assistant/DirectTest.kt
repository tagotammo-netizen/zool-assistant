package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class DirectTest {
    private fun p(s: String) = Commands.parse(s)
    private fun page(s: String) = (p(s) as? Cmd.Page)?.let { it.page to it.on }

    @Test fun theSettingsPages() {
        assertEquals(Direct.Page.WIFI to null, page("افتح إعدادات الواي فاي"))
        assertEquals(Direct.Page.WIFI to true, page("افتح الواي فاي"))
        assertEquals(Direct.Page.WIFI to true, page("شغّل الواي فاي")); assertEquals(Direct.Page.WIFI to false, page("اقفل الواي فاي"))
        assertEquals(Direct.Page.BLUETOOTH to false, page("طفي البلوتوث")); assertEquals(Direct.Page.AIRPLANE to true, page("شغل وضع الطيران"))
        assertEquals(Direct.Page.BATTERY to null, page("افتح إعدادات البطارية")); assertEquals(Direct.Page.SOUND to null, page("إعدادات الصوت")); assertEquals(Direct.Page.NOTIFS to null, page("افتح إعدادات الإشعارات"))
        assertEquals(Direct.Page.DND to true, page("شغل عدم الإزعاج")); assertEquals(Direct.Page.KEYBOARD to null, page("افتح إعدادات لوحة المفاتيح"))
        assertEquals(Direct.Page.LOCATION to true, page("شغل تحديد الموقع")); assertFalse(p("افتح الموقع") is Cmd.Page)
        assertEquals(Cmd.OpenApp("الإعدادات"), p("افتح الإعدادات"))
        for (s in listOf("البطارية", "الإشعارات", "علي الصوت", "افتح الكاميرا", "افتح واتساب", "ولع المروحة", "طفي المروحة")) assertFalse(s, p(s) is Cmd.Page)
        Commands.homeDevices = setOf("واي فاي"); assertFalse("his own device of that name", p("اقفل الواي فاي") is Cmd.Page); Commands.homeDevices = emptySet()
    }

    @Test fun howThePhoneRings() {
        for (s in listOf("الوضع الصامت", "فعّل الوضع الصامت", "خلي التلفون صامت", "سكت التلفون", "حول التلفون للوضع الصامت")) assertEquals(s, Cmd.Ringer("silent"), p(s))
        for (s in listOf("الوضع العام", "فعّل الوضع العام", "اقفل الوضع الصامت", "الغي الصامت", "رجع التلفون للوضع العام")) assertEquals(s, Cmd.Ringer("normal"), p(s))
        for (s in listOf("وضع الاهتزاز", "خلي التلفون هزاز")) assertEquals(s, Cmd.Ringer("vibrate"), p(s))
        assertEquals(Cmd.Ringer("up"), p("علي صوت الرنين")); assertEquals(Cmd.Ringer("down"), p("وطي صوت الرنين"))
        for (s in listOf("سكت الصوت", "علي الصوت", "وطي الصوت", "الوضع العادي", "وضع السيارة", "سكت الفيديو", "اقفل التلفون", "السلام العام")) assertFalse(s, p(s) is Cmd.Ringer)
        assertEquals(Direct.Page.DARK to true, page("شغل الوضع الداكن")); assertEquals(Direct.Page.SAVER to true, page("شغل توفير البطارية"))
        assertEquals("the level of the battery, as before", Cmd.Battery, p("البطارية كم")); assertEquals(Direct.Page.HOTSPOT to false, page("اقفل نقطة الاتصال")); assertEquals(Direct.Page.DATA to true, page("افتح البيانات"))
    }

    @Test fun placesAndTheStore() {
        assertEquals(Cmd.Map("سوق ليبيا", false), p("وديني لسوق ليبيا")); assertEquals(Cmd.Map("المطار", false), p("وديني للمطار"))
        assertEquals(Cmd.Map("الخرطوم", false, maybeApp = true), p("وديني الخرطوم"))
        assertEquals(Cmd.Map("صيدليه", true), p("وين أقرب صيدلية")); assertEquals(Cmd.Map("مستشفي", true), p("اقرب مستشفى"))
        assertFalse(p("وديني الواتساب") is Cmd.Map); assertFalse(p("وديني للواتساب") is Cmd.Map); assertFalse(p("وديني الرئيسية") is Cmd.Map)
        assertEquals(Cmd.Store("تلغرام"), p("نزّل تطبيق تلغرام")); assertEquals(Cmd.Store("تلغرام"), p("ابحث في المتجر عن تلغرام"))
        assertEquals("it once emptied the field in front", Cmd.AppPage("تلغرام", true), p("امسح تطبيق تلغرام"))
        assertEquals(Cmd.AppPage("واتساب", false), p("معلومات تطبيق واتساب"))
        assertEquals(Cmd.ClearText, p("امسح")); assertTrue(p("انزل") is Cmd.Scroll); assertTrue(p("نزّل سورة الكهف") is Cmd.QuranDownload)
    }

    @Test fun theTextInAField() {
        for ((s, w) in listOf("انسخ" to "copy", "انسخ الكل" to "copy", "الصق" to "paste", "قص" to "cut", "حدد الكل" to "all", "تراجع" to "undo", "رجع الكلام المسحتو" to "undo")) assertEquals(s, Cmd.Edit(w), p(s))
        assertEquals(Cmd.Type("انسخ"), p("اكتب انسخ")); assertTrue(p("ارجع") is Cmd.Global)
    }

    @Test fun downUntilItIsFound() {
        assertEquals(Cmd.FindDown("الخصوصيه"), p("انزل لحد ما تلقى الخصوصية")); assertEquals(Cmd.FindDown("السعر"), p("فتش في الصفحة عن كلمة السعر"))
        assertTrue(p("انزل للآخر") is Cmd.Scroll); assertTrue(p("انزل لآخر الصفحة") is Cmd.Scroll); assertTrue(p("انزل تحت") is Cmd.Scroll)
    }

    @Test fun theTimeElsewhere() {
        assertEquals(Cmd.WorldTime("دبي"), p("الساعة كم في دبي")); assertEquals(Cmd.WorldTime("لندن"), p("كم الساعة في لندن"))
        assertEquals("Asia/Dubai", Direct.zone("دبي")!!.id); assertEquals("Africa/Cairo", Direct.zone("القاهرة")!!.id); assertEquals("Africa/Algiers", Direct.zone("الجزائر")!!.id)
        assertNull(Direct.zone("بلد ما في")); assertEquals(Cmd.Time, p("الساعة كم")); assertEquals(Cmd.Time, p("كم الساعة هسي"))
    }

    private fun m(s: String) = (p(s) as? Cmd.Measure)?.let { Direct.tidy(Direct.measure(it)) + " " + it.to }

    @Test fun measures() {
        assertEquals("160.93 كيلومتر", m("100 ميل كم كيلو")); assertEquals("11.02 رطل", m("حول 5 كيلو لرطل")); assertEquals("1609.34 متر", m("كم متر في الميل"))
        assertEquals("37.78 درجة مئوية", m("100 فهرنهايت كم مئوية")); assertEquals("98.6 فهرنهايت", m("37 درجة مئوية كم فهرنهايت"))
        assertEquals("8.05 كيلومتر", m("كم كيلو في خمسة ميل")); assertEquals("500 جرام", m("نص كيلو كم جرام")); assertEquals("11.34 كيلوجرام", m("خمسة وعشرين رطل كم كيلو"))
        assertEquals("8401.67 متر مربع", m("2 فدان كم متر مربع"))
        assertNull(m("كم الساعة")); assertNull(m("5 كيلو كم")); assertNull("weight is not length", m("5 رطل كم متر")); assertTrue(p("كم 5 في 6") is Cmd.Calc)
    }

    @Test fun storageAndTheRest() {
        for (s in listOf("المساحة كم", "باقي كم مساحة في التلفون", "التخزين فاضل كم")) assertEquals(s, Cmd.Storage, p(s))
        assertNotEquals(Cmd.Storage, p("مساحة السودان كم")); assertEquals(Cmd.CloseAll, p("اقفل كل التطبيقات")); assertEquals(Cmd.CloseApp, p("اقفل التطبيق"))
        assertEquals(Cmd.Global("quick"), p("الإعدادات السريعة")); assertEquals(Cmd.Global("recents"), p("التطبيقات الأخيرة"))
        assertEquals("افتح الكاميرا", Direct.next("بعد داك افتح الكاميرا")); assertEquals("ارجع", Direct.next("لمن تخلص ارجع")); assertNull(Direct.next("افتح الكاميرا")); assertNull(Direct.next("بعدين"))
        assertEquals(2, Commands.parseAll("افتح إعدادات الواي فاي وارجع").size)
    }
}
