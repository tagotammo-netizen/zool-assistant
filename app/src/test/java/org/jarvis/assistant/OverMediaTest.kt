package org.jarvis.assistant

import org.junit.Assert.*
import org.junit.Test

class OverMediaTest {
    private var t = 0L
    private fun OverMedia.play(ms: Int, level: (Int) -> Double): List<OverMedia.Event> = (0 until ms / 20).mapNotNull { i -> t += 20; feed(level(i), true, t).takeIf { it != OverMedia.Event.NONE } }
    private fun video(i: Int) = 200.0 + 150 * Math.sin(i / 9.0)

    @Test fun theVideosOwnTalkIsNoSentence() { assertEquals(emptyList<Any>(), OverMedia().play(60_000, ::video)) }

    @Test fun thePersonOverTheVideo() {
        val m = OverMedia(); m.play(5_000, ::video)
        assertEquals(listOf(OverMedia.Event.START), m.play(1_500) { 1_200.0 })
        assertEquals("ends soon after, though the video goes on", listOf(OverMedia.Event.END), m.play(1_000) { 80.0 })
        assertEquals("and again", listOf(OverMedia.Event.START), m.play(1_000) { 1_200.0 })
    }

    @Test fun aLongLoudNoiseEnds() {
        val m = OverMedia(); m.play(3_000, ::video)
        assertEquals(listOf(OverMedia.Event.START, OverMedia.Event.END), m.play(8_600) { 2_000.0 })
    }

    @Test fun aLouderVideoIsLearnedAfterOneMistake() {
        val m = OverMedia(); m.play(3_000) { 100.0 }
        assertEquals(OverMedia.Event.START, m.play(1_000) { 260.0 }.first()); m.play(9_000) { 260.0 }
        m.close(); m.wrong()
        assertEquals(emptyList<Any>(), m.play(20_000) { 260.0 })
    }

    @Test fun aPersonFurtherAway() {
        val m = OverMedia(); m.play(5_000, ::video)
        assertEquals("a little louder, and long enough", OverMedia.Event.START, m.play(1_500) { 560.0 }.firstOrNull())
        val click = OverMedia(); click.play(5_000, ::video)
        assertEquals("a moment of that is nothing", emptyList<Any>(), click.play(240) { 560.0 })
    }

    @Test fun mistakesDoNotMakeItDeaf() {
        val m = OverMedia(); m.play(5_000, ::video)
        repeat(6) { m.play(1_000) { 900.0 }; m.play(1_500, ::video); m.wrong() }
        m.play(60_000, ::video)
        assertTrue("a minute later the person is heard again", OverMedia.Event.START in m.play(1_500) { 900.0 })
    }

    @Test fun whatPeopleSayToAVideo() {
        for ((s, c) in listOf("وقف الفيديو" to Cmd.Media("pause"), "كمل الفيديو" to Cmd.Media("play"), "الفيديو البعدو" to Cmd.Media("next"), "الأغنية القبلها" to Cmd.Media("prev"),
            "وطي صوت الفيديو" to Cmd.Volume(false), "علي الفيديو" to Cmd.Volume(true), "سكت الفيديو" to Cmd.Media("pause"), "تخطى الإعلان" to Cmd.SkipAd,
            "قدم الفيديو" to Cmd.Seek(true), "رجع الفيديو" to Cmd.Seek(false))) assertEquals(s, c, Commands.parse(s))
        assertEquals("الفيديو البعدو", Commands.stripWake("كلام من الفيديو يا زول الفيديو البعدو"))
    }
}
