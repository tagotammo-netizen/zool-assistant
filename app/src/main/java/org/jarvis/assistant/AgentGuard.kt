package org.jarvis.assistant

/**
 * What keeps the agent honest and safe, kept free of Android classes so it can be tested on the computer:
 * waiting for the screen to come to rest ([Settle]), noticing that it goes in circles ([LoopWatch]), deciding which
 * steps need the person's yes ([AgentGuard]) and understanding the short words said while it works ([AgentTalk]).
 */

/**
 * After a step: is the screen still moving? Feed it a fingerprint of the screen every moment. It is done when nothing
 * moved for [quietMs]; when nothing changed at all it waits [idleMs] first (a slow phone or network), and never longer
 * than [maxMs] (a video or a ticking clock never comes to rest).
 */
class Settle(private val start: Long, private val quietMs: Long = 500, private val idleMs: Long = 2_000, private val maxMs: Long = 6_000) {
    private var last: Int? = null
    private var movedAt = start
    private var moved = false

    /** True when the screen is at rest and the next step may look at it. */
    fun feed(fingerprint: Int, now: Long): Boolean {
        val before = last
        if (before != null && before != fingerprint) { moved = true; movedAt = now }
        last = fingerprint
        if (now - start >= maxMs) return true
        return now - movedAt >= if (moved) quietMs else idleMs
    }
}

/** The same step on the same screen again and again, or steps that change nothing: first a hint, then stop. */
class LoopWatch {
    enum class Verdict { OK, HINT, STOP }

    private val seen = HashMap<String, Int>()
    private var still = 0

    /** [screen] is the fingerprint before the step; [changed]: did the screen change after it? */
    fun note(action: String, screen: Int, changed: Boolean): Verdict {
        val times = (seen["$screen|$action"] ?: 0) + 1
        seen["$screen|$action"] = times
        still = if (changed) 0 else still + 1
        return when {
            times >= 4 || still >= 5 -> Verdict.STOP
            times >= 2 || still >= 2 -> Verdict.HINT
            else -> Verdict.OK
        }
    }

    companion object {
        const val HINT = "you are repeating yourself or nothing changes: try a DIFFERENT way (scroll, back, another element), or answer say"
    }
}

object AgentGuard {

    enum class Risk { FREE, ASK, NEVER }

    /** Whole words in the names of apps that hold money: there every press is asked about. */
    private val MONEY_WORDS = setOf("bank", "banking", "wallet", "pay", "paypal", "payment", "payments", "bankak", "mbok", "bok", "fawry",
        "binance", "cash", "cashi", "بنك", "بنكك", "البنك", "بنكي", "محفظه", "المحفظه", "كاش", "فوري", "كاشي")

    /** Android's own permission and install windows. */
    private val SYSTEM_GATES = listOf("permissioncontroller", "packageinstaller")

    private val SECRET = listOf("otp", "cvv", "password", "passcode", "verification code", "security code", "رمز التحقق", "كود التحقق",
        "رمز التاكيد", "كلمه السر", "كلمه المرور", "كلمه سر", "الرقم السري", "رقم سري", "الرمز السري")

    private fun tokens(s: String) = Commands.normalize(s).split(" ").filter { it.isNotEmpty() }

    /** [pkg] is the package name, [label] the name the person sees under the icon. */
    fun isMoneyApp(pkg: String, label: String): Boolean =
        (tokens(pkg) + tokens(label)).any { w -> w in MONEY_WORDS || (w.length > 4 && (w.startsWith("bank") || w.endsWith("bank"))) }

    fun isSecretField(name: String): Boolean {
        val n = " ${Commands.normalize(name)} "
        return SECRET.any { n.contains(Commands.normalize(it)) } || " pin " in n
    }

    /** May the agent press this? [own]: Zol's own screens, where a press could switch its safety off. */
    fun press(names: List<String>, pkg: String, appLabel: String, own: Boolean): Risk = when {
        own || SYSTEM_GATES.any { pkg.contains(it) } || isMoneyApp(pkg, appLabel) -> Risk.ASK
        names.all { it.isBlank() } || names.any { Agent.isRisky(it) } -> Risk.ASK
        else -> Risk.FREE
    }

    fun type(field: String, password: Boolean, pkg: String, appLabel: String, own: Boolean): Risk = when {
        password || isSecretField(field) -> Risk.NEVER
        own || isMoneyApp(pkg, appLabel) -> Risk.ASK
        else -> Risk.FREE
    }

    /** Screen text is somebody else's words: one line, no fake list entries, nothing invisible. */
    fun oneLine(s: String): String = s.filter { it.category != CharCategory.FORMAT }.replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim()
}

/** Short words said while the agent works. They are understood on the phone, without internet and without the wake word. */
object AgentTalk {
    enum class Word { STOP, PAUSE, GO_ON, STATUS }

    private val STOP = setOf("توقف", "وقف", "اوقف", "قيف", "اقيف", "كفايه", "خلاص", "الغ", "الغي", "الغي المهمه", "وقف المهمه", "stop", "cancel")
    private val PAUSE = setOf("استني", "استني شويه", "اصبر", "اصبر شويه", "انتظر", "دقيقه", "لحظه", "wait", "hold on", "pause")
    private val GO_ON = setOf("كمل", "واصل", "اكمل", "استمر", "كمل المهمه", "continue", "go on", "resume")
    private val STATUS = setOf("بتعمل في شنو", "بتعمل شنو", "وصلت وين", "عملت شنو", "شغال في شنو", "what are you doing", "status")

    fun of(text: String): Word? = when (Commands.normalize(text)) {
        in STOP -> Word.STOP
        in PAUSE -> Word.PAUSE
        in GO_ON -> Word.GO_ON
        in STATUS -> Word.STATUS
        else -> null
    }
}
