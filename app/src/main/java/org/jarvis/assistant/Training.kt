package org.jarvis.assistant

/**
 * "دربني": Zol names a command and learns the person's own words for it. What is learned stays, so a sentence that
 * already means something is never learned as something else: that would break a working command for good.
 */
object Training {
    enum class Verdict { KNOWN, LEARN, OTHER_COMMAND, UNCLEAR }

    /** The same order, also when an app is called by a short name ("الواتس" for "الواتساب"). */
    private fun same(a: List<Cmd>, b: List<Cmd>): Boolean = a == b || (a.size == b.size && a.zip(b).all { (x, y) ->
        x == y || (x is Cmd.OpenApp && y is Cmd.OpenApp && Commands.normalize(x.name).trim().let { n ->
            val m = Commands.normalize(y.name).trim()
            minOf(n.length, m.length) >= 4 && (n.startsWith(m) || m.startsWith(n)) }) })

    /**
     * Is it a command by itself? "give me light" is read as "open an app called light" when nothing better fits:
     * that is a guess, so the person may teach what it means. "افتح ..." is not a guess.
     */
    private fun sure(text: String): Boolean {
        val own = Commands.parseAll(text)
        if (own.isEmpty()) return false
        if (own.any { it !is Cmd.OpenApp }) return true
        return Commands.normalize(text).trim().split(" ").first() in setOf("افتح", "شغل", "open", "launch")
    }

    /** [guesses]: what was heard, best first; [target]: the command Zol asked for. */
    fun judge(guesses: List<String>, target: String): Verdict {
        val want = Commands.parseAll(target)
        if (guesses.any { same(Commands.parseAll(it), want) }) return Verdict.KNOWN
        if (sure(guesses.first())) return Verdict.OTHER_COMMAND
        val words = Commands.normalize(guesses.first()).split(" ").count { it.isNotEmpty() }
        return if (words in 1..5) Verdict.LEARN else Verdict.UNCLEAR
    }

    /**
     * Taught sentences ("phrase=meaning" lines) without the harmful ones: those whose words are a command of Zol's own
     * with another meaning. Returns what is kept, and the phrases taken out.
     */
    fun clean(lines: String): Pair<String, List<String>> {
        val taught = Commands.userPhrases
        Commands.userPhrases = emptyMap()                // what the words mean without anything taught
        try {
            val out = ArrayList<String>()
            val kept = lines.lines().filter { line ->
                val at = line.indexOf('=')
                if (at < 1) return@filter true
                val phrase = line.substring(0, at)
                val own = Commands.parseAll(phrase)
                val ok = !sure(phrase) || same(own, Commands.parseAll(line.substring(at + 1)))
                if (!ok) out.add(phrase.trim())
                ok
            }
            return kept.joinToString("\n") to out
        } finally { Commands.userPhrases = taught }
    }
}
