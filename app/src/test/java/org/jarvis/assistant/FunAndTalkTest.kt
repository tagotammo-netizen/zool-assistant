package org.jarvis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FunAndTalkTest {

    @Test fun commands() {
        assertEquals(Cmd.FindPhone(true), Commands.parse("زول انت وين"))
        assertEquals(Cmd.FindPhone(true), Commands.parse("زول التلفون وين"))
        assertEquals(Cmd.FindPhone(false), Commands.parse("زول لقيتك"))
        assertEquals(Cmd.Translate("انا عايز موية"), Commands.parse("زول ترجم لي انا عايز موية بالانجليزي"))
        assertEquals(Cmd.TranslateMode(true), Commands.parse("زول وضع الترجمة"))
        assertEquals(Cmd.TranslateMode(false), Commands.parse("زول وقف الترجمة"))
        assertEquals(Cmd.VoiceNote, Commands.parse("زول اقرا الرسالة الصوتية"))
        assertEquals(Cmd.VoiceMessage("لأمي"), Commands.parse("زول سجل لأمي"))
        assertEquals(Cmd.VoiceMessage("احمد"), Commands.parse("زول ارسل رسالة صوتية لـ احمد"))
        assertEquals(Cmd.VoiceMessage("احمد"), Commands.parse("زول رسالة صوتية ل احمد"))
    }

    @Test fun oldCommandsStillWork() {
        assertEquals(Cmd.ReadNotifs, Commands.parse("زول اقرا الرسايل"))
        assertTrue(Commands.parse("زول وين انا") is Cmd.Describe)
    }

    @Test fun found() {
        assertTrue(Fun.foundPhone("لقيتك"))
        assertTrue(Fun.foundPhone("خلاص خلاص"))
        assertFalse(Fun.foundPhone("موسيقى"))
    }

    @Test fun voiceNotes() {
        assertTrue(Fun.isVoiceNote("🎤 رسالة صوتية (0:12)"))
        assertTrue(Fun.isVoiceNote("🎤 Voice message (0:05)"))
        assertFalse(Fun.isVoiceNote("وصلت البيت"))
        assertEquals("احمد", Fun.voiceTarget("لـ احمد".replace("لـ", "ل")))
        assertEquals("English", Fun.translateTo("انا جيعان"))
        assertEquals("Sudanese Arabic", Fun.translateTo("I am hungry"))
    }
}
