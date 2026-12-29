package org.jarvis.assistant

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    @After fun reset() { Commands.userPhrases = emptyMap() }

    @Test fun aRealCommandIsNeverLearnedAsAnother() {
        assertEquals(Training.Verdict.OTHER_COMMAND, Training.judge(listOf("افتح الإعدادات"), "كم الساعه"))
        assertEquals(Training.Verdict.OTHER_COMMAND, Training.judge(listOf("انزل"), "اطلع"))
    }

    @Test fun ownWordsAreLearnedAndKnownOnesAreNot() {
        assertEquals(Training.Verdict.LEARN, Training.judge(listOf("اديني ضو"), "ولع الكشاف"))
        assertEquals(Training.Verdict.KNOWN, Training.judge(listOf("جيب الواتس"), "افتح الواتساب"))
        assertEquals(Training.Verdict.KNOWN, Training.judge(listOf("ارجع"), "ارجع"))
        assertEquals("a talk in the room", Training.Verdict.UNCLEAR,
            Training.judge(listOf("قال ليهو امبارح الناس كلهم مشوا السوق بدري"), "ارجع"))
    }

    @Test fun brokenLessonsAreTakenOutAndGoodOnesStay() {
        val (kept, out) = Training.clean("افتح الإعدادات=كم الساعه\nجيب الواتس=افتح الواتساب\nانزل=انزل\nاديني ضو=ولع الكشاف")
        assertEquals("جيب الواتس=افتح الواتساب\nانزل=انزل\nاديني ضو=ولع الكشاف", kept)
        assertEquals(listOf("افتح الإعدادات"), out)
    }

    @Test fun cleaningIgnoresWhatWasTaughtWrongly() {
        Commands.userPhrases = Commands.parsePhrases("افتح الإعدادات=كم الساعه")
        assertEquals(1, Training.clean("افتح الإعدادات=كم الساعه").second.size)
        assertEquals("put back", 1, Commands.userPhrases.size)
    }
}
