package org.jarvis.assistant

/**
 * The numbers drawn on a picture of the screen, the same as in the list the model gets: a button that has no name in
 * its app (a game, a picture, a badly made app) can then be pressed by what it looks like.
 * No Android classes, so it can be tested on the computer.
 */
object Marks {
    class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun meets(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
    }
    /** [on]: the element; [badge]: where its number goes. */
    class Mark(val n: Int, val on: Box, val badge: Box)

    /** Big enough to be read after the picture is made smaller for sending. */
    fun size(width: Int, height: Int) = maxOf(width, height) / 44

    /** Where each number goes: a corner of its element that no other number covers. Null elements keep their number and get no mark. */
    fun place(items: List<Box?>, width: Int, height: Int): List<Mark> {
        val h = size(width, height)
        val out = ArrayList<Mark>()
        for ((i, b) in items.withIndex()) {
            if (b == null || b.right <= 0 || b.bottom <= 0 || b.left >= width || b.top >= height) continue
            val w = if (i < 9) h else h * 3 / 2
            fun at(x: Int, y: Int): Box { val l = x.coerceIn(0, maxOf(0, width - w)); val t = y.coerceIn(0, maxOf(0, height - h)); return Box(l, t, l + w, t + h) }
            val spots = listOf(at(b.left, b.top), at(b.right - w, b.top), at(b.left, b.bottom - h), at(b.right - w, b.bottom - h), at((b.left + b.right - w) / 2, b.top - h))
            out.add(Mark(i + 1, b, spots.firstOrNull { s -> out.none { it.badge.meets(s) } } ?: spots[0]))
        }
        return out
    }

    /** A button nobody named is worth a number: not a dot, not the whole page. */
    fun worth(b: Box, width: Int, height: Int): Boolean {
        val w = b.right - b.left; val h = b.bottom - b.top
        return w >= width / 40 && h >= width / 40 && w.toLong() * h < width.toLong() * height * 45 / 100
    }

    const val NO_NAME = "(no name: see its number on the picture)"
}
