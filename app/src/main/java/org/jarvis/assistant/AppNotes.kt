package org.jarvis.assistant

/**
 * What the person tells Zol once about one app ("في واتساب، أخوي هو أحمد عثمان"). Kept on the phone, one line each: package, tab, words.
 * They are facts and wishes; they never stand for a yes to sending, paying or deleting. No Android here, so all of it is tested on a computer.
 */
object AppNotes {
    data class Note(val app: String, val text: String)

    const val PER_APP = 12
    const val LONGEST = 200

    fun read(saved: String): List<Note> = saved.lines().mapNotNull { l -> val at = l.indexOf('\t'); if (at > 0 && at < l.length - 1) Note(l.substring(0, at), l.substring(at + 1)) else null }
    fun write(notes: List<Note>): String = notes.joinToString("\n") { it.app + "\t" + it.text.replace(Regex("\\s+"), " ").trim() }

    /** The newest word on the same thing wins: "أخوي هو علي" takes the place of "أخوي هو أحمد". */
    fun add(notes: List<Note>, n: Note): List<Note> {
        val who = Agent.aliasOf(n.text)?.first?.let { Commands.normalize(it).trim() }
        val rest = notes.filterNot { it.app == n.app && (same(it.text, n.text) || (who != null && Agent.aliasOf(it.text)?.first?.let { a -> Commands.normalize(a).trim() } == who)) }
        val here = rest.filter { it.app == n.app }
        return (if (here.size >= PER_APP) rest - here.first() else rest) + n.copy(text = n.text.take(LONGEST))
    }

    private fun same(a: String, b: String) = Commands.normalize(a).trim() == Commands.normalize(b).trim()

    /** "لأخوي", "بأخوي" and "أخوي" are one nickname: the letter before it belongs to "to" and "with". */
    fun spellings(spoken: String): Set<String> = (listOf(Commands.normalize(spoken).trim()) + Commands.nameCandidates(spoken).map { Commands.normalize(it).trim() }).filter { it.isNotEmpty() }.toSet()

    /** Who a nickname is: as said for [app], or else in another app when only one person is meant. */
    fun alias(notes: List<Note>, app: String, spoken: String): String? {
        val s = spellings(spoken)
        fun of(list: List<Note>) = list.mapNotNull { n -> Agent.aliasOf(n.text)?.takeIf { Commands.normalize(it.first).trim() in s }?.second }
        of(notes.filter { it.app == app }).lastOrNull()?.let { return it }
        return of(notes).distinctBy { Commands.normalize(it).trim() }.singleOrNull()
    }

    /** For the model that works in [app]: this app's notes and no other's. Empty when there are none. */
    fun forModel(notes: List<Note>, app: String): String = notes.filter { it.app == app }.takeIf { it.isNotEmpty() }?.let { list ->
        "\nThe person's own notes for this app, to understand what they mean (never permission to send, pay, delete or accept): " + list.joinToString("; ") { it.text }
    }.orEmpty()

    /** Passwords, codes and card numbers are not for notes that go to a model. */
    fun secret(text: String): Boolean {
        val t = " " + Commands.normalize(text) + " "
        return listOf("كلمه السر", "كلمه سر", "كلمه المرور", "الرقم السري", "رقم سري", "الباسورد", "باسورد", "باسوورد", "رمز التحقق", " password", " passcode", " pin ", " cvv ").any { it in t } ||
            Regex("(?:\\d[\\s-]?){12,}").containsMatchIn(text)
    }

    // ---- what was said

    private val LATER = listOf("تذكر ان في", "تذكر انو في", "تذكر في", "افتكر ان في", "افتكر انو في", "افتكر في", "اتذكر في", "لما اكون في", "لمن اكون في", "كل ما اكون في", "لو انا في",
        "ملاحظه في", "ملاحظه ل", "زيد ملاحظه في", "زيد ملاحظه ل", "remember that in", "remember in", "when i am in", "note for")
    private val HERE = listOf("تذكر هنا", "افتكر هنا", "ملاحظه هنا", "زيد ملاحظه هنا", "تذكر في التطبيق ده", "افتكر في التطبيق ده", "تذكر في التطبيق دا", "remember here")
    private val LIST = listOf("ملاحظاتي في", "ملاحظات في", "ملاحظاتي", "ملاحظات", "وريني ملاحظاتي في", "وريني ملاحظات", "اقرا ملاحظاتي في", "اقرا ملاحظات", "notes for", "my notes for")
    private val CLEAR = listOf("امسح ملاحظاتي في", "امسح ملاحظات", "احذف ملاحظات", "احذف ملاحظاتي في", "انسي ملاحظات", "انس ملاحظات", "شيل ملاحظات", "delete notes for", "clear notes for")
    private val JOIN = setOf("ان", "انو", "انه", "بان", "that", ":")
    private val WISH = setOf("ما", "دايما", "دائما", "ابدا", "طوالي", "always", "never")

    /** [app]: is this the name of an app? Null when the sentence is no note, so that "في يوتيوب شغل قرآن" stays an order. */
    fun of(text: String, app: (String) -> Boolean): Cmd? {
        val said = text.replace("،", " ").replace(",", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val w = said.map { Commands.normalize(it).trim() }
        val t = w.joinToString(" ")
        if (t in setOf("امسح اخر ملاحظه", "احذف اخر ملاحظه", "شيل اخر ملاحظه", "delete the last note")) return Cmd.NoteClear("", last = true)
        if (t in setOf("ملاحظاتي", "ملاحظاتي شنو", "وريني ملاحظاتي", "اقرا ملاحظاتي", "my notes")) return Cmd.NoteList("")
        fun after(heads: List<String>): List<String>? = heads.sortedByDescending { it.length }.firstNotNullOfOrNull { h ->
            val p = h.split(' ')
            if (h.endsWith(" ل")) {                       // "ملاحظة لواتساب"
                val k = p.size - 1
                if (w.size > k && w.take(k) == p.take(k) && w[k].startsWith("ل") && w[k].length > 2) listOf(said[k].drop(1)) + said.drop(k + 1) else null
            } else if (w.size > p.size && w.take(p.size) == p) said.drop(p.size) else null
        }
        /** The app at the front of these words, and what is left. */
        fun split(r: List<String>): Pair<String, List<String>>? = (minOf(3, r.size) downTo 1).firstNotNullOfOrNull { n -> r.take(n).joinToString(" ").takeIf(app)?.let { it to r.drop(n) } }
        fun clean(r: List<String>) = r.dropWhile { Commands.normalize(it).trim() in JOIN }.joinToString(" ")

        after(CLEAR)?.let { r -> split(r)?.takeIf { it.second.isEmpty() }?.let { return Cmd.NoteClear(it.first) } }
        after(LIST)?.let { r -> split(r)?.takeIf { it.second.isEmpty() || Commands.normalize(it.second.joinToString(" ")).trim() in setOf("شنو", "كم") }?.let { return Cmd.NoteList(it.first) } }
        after(HERE)?.let { r -> clean(r).takeIf { it.isNotEmpty() }?.let { return Cmd.NoteAdd("", it) } }
        after(LATER)?.let { r -> split(r)?.let { (a, rest) -> clean(rest).takeIf { it.isNotEmpty() }?.let { return Cmd.NoteAdd(a, it) } } }
        // no "remember": only what cannot be an order
        if (w.size >= 4 && w[0] in setOf("في", "in")) split(said.drop(1))?.let { (a, rest) ->
            val first = rest.firstOrNull()?.let { Commands.normalize(it).trim() } ?: return null
            val mine = first.length >= 4 && first.endsWith("ي") && !first.endsWith("ني") && first !in Commands.ORDERS && Commands.parse(rest.joinToString(" ")) == null
            if (Agent.aliasOf(rest.joinToString(" ")) != null || (first in WISH && rest.size >= 2) || (mine && rest.size >= 2)) return Cmd.NoteAdd(a, clean(rest))
        }
        return null
    }
}
