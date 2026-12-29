package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class CallsAndNamesTest {
    @Test fun answerOrReject() {
        for (s in listOf("رد", "أرد", "أيوه رد", "نعم", "يا زول رد", "رد عليه", "أيوه")) assertEquals(s, true, Commands.callAnswer(s))
        for (s in listOf("ارفض", "أرفض", "لا ارفض", "يا زول ارفض", "ارفضها", "اقفل"))
            if (s == "لا ارفض") assertNull(s, Commands.callAnswer(s)) else assertEquals(s, false, Commands.callAnswer(s))
        // not clear: nothing is done to the call
        for (s in listOf("أرد ولا أرفض", "ما ترد", "لا", "منو", "", "ما ترفض", "أحمد متصل بيك أرد ولا أرفض")) assertNull(s, Commands.callAnswer(s))
    }

    @Test fun whoIsCalling() {
        assertEquals("أحمد", Commands.callerOf(listOf(null, "الهاتف", "مكالمة واردة", "أحمد")))
        assertEquals("Nfoo", Commands.callerOf(listOf("Nfoo", "الهاتف")))
        assertNull(Commands.callerOf(listOf(null, "الهاتف", "Incoming call", "")))
        assertEquals("+249 912 345 678", Commands.callerOf(listOf("Phone", "+249 912 345 678")))
    }

    @Test fun yaZolAnywhereBeforeACommand() {
        assertEquals("افتح الواتساب على الشاشة.", Commands.stripWake("على اليمين. يا زول افتح الواتساب على الشاشة."))
        assertEquals("كم الساعة", Commands.stripWake("طيب خلاص يا زول كم الساعة"))
        assertEquals("كم الساعة", Commands.stripWake("بعدين بشوف. زول كم الساعة"))
        assertEquals("افتح الكاميرا", Commands.stripWake("يا زول افتح الواتساب يا زول افتح الكاميرا"))
        for (s in listOf("شفت يا زول الكورة امبارح", "والله يا زول الدنيا سخنة", "امبارح شفت زول ساكن في الحلة دي", "كيفك يا زول عامل كيف")) assertNull(s, Commands.stripWake(s))
        assertEquals("افتح الواتساب", Commands.stripWake("يا زول افتح الواتساب"))
    }

    @Test fun arabicForALatinName() {
        assertEquals(0, Commands.soundsLike("نفوه", "Nfoo")); assertNotNull(Commands.soundsLike("نفوه.", "Nfoo"))
        assertNotNull(Commands.soundsLike("احمد", "Ahmed Ali")); assertNotNull(Commands.soundsLike("محمد", "Mohamed"))
        assertNull("another person", Commands.soundsLike("محمد", "Ahmed")); assertTrue(Commands.soundsLike("احمد", "Ahmed")!! < (Commands.soundsLike("احمد", "Mohamed") ?: 9))
        assertNotNull(Commands.soundsLike("فاطمة", "Fatima")); assertNull(Commands.soundsLike("نفوه", "Nada")); assertNull(Commands.soundsLike("سارة", "Omar")); assertNull(Commands.soundsLike("نفوه", "نوف"))
    }

    @Test fun openingZolHimself() {
        for (x in listOf("افتح تطبيق زول", "افتح زول", "يا زول افتح تطبيق زول", "زول افتح زول"))
            assertEquals(x, Cmd.OpenApp("زول"), Commands.parse(Commands.stripWake(x) ?: x))
        assertEquals("كم الساعة", Commands.stripWake("كم الساعة يا زول"))
    }

    @Test fun allTheWay() {
        for (x in listOf("انزل تحت للنهاية", "انزل لآخر الصفحة", "انزل للآخر", "انزل تحت خالص")) assertEquals(x, Cmd.Scroll(true, true), Commands.parse(x))
        for (x in listOf("اطلع لأول الصفحة", "اطلع فوق خالص", "اطلع للبداية")) assertEquals(x, Cmd.Scroll(false, true), Commands.parse(x))
        assertEquals(Cmd.Scroll(true), Commands.parse("انزل")); assertEquals(Cmd.Scroll(true), Commands.parse("انزل تحت")); assertEquals(Cmd.Global("home"), Commands.parse("اطلع من التطبيق"))
    }

    @Test fun featureButtonsNeedNoYesButTheSettingsDo() {
        assertTrue(Features.free("الإعداد والصيانة. المعالج، التحديث، المشاكل")); assertTrue(Features.free("🐞  تقرير مشكلة"))
        assertFalse("it asks before an emergency", Features.free("طوارئ. اتصال وتنبيه عاجل")); assertFalse(Features.free("أبلغ المرافق. رسالة إنك محتاجو"))
        assertFalse(Features.free("أسمح بإرسال نص الشاشة")); assertFalse(Features.free(""))
    }
}
