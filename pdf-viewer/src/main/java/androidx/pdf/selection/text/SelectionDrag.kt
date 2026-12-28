package androidx.pdf.selection.text

import kotlin.math.hypot

/** A place between two characters of a document. A page is any stretch of text with its own numbering. */
data class TextPlace(val page: Int, val position: Int) : Comparable<TextPlace> {
    override fun compareTo(other: TextPlace): Int = compareValuesBy(this, other, TextPlace::page, TextPlace::position)
}

data class TextRange(val start: TextPlace, val end: TextPlace) {
    val isEmpty: Boolean get() = end <= start
}

/**
 * One finger changing a selection, from the moment it takes hold until it is lifted. The PDF viewer
 * and the book reader share it, so that selecting feels the same in both.
 *
 * There are two ways and they never mix. A long press that goes on into a drag takes whole words,
 * because that is all a finger can aim at while it covers the text. A handle goes letter by letter,
 * exactly to the place it is pulled to, because it is only taken to correct an edge. Where an edge
 * lands depends on the finger alone and not on the way it came, so nothing jumps.
 *
 * [anchor] is the part that stays selected whatever the finger does: the word a long press found,
 * or, when a handle is held, the empty place at the other end. A finger that crosses it goes on
 * with the other edge.
 */
class SelectionDrag(private val anchor: TextRange, private var current: TextRange) {
    private val byWords = !anchor.isEmpty

    /** Which edge the finger is moving. */
    var movesEnd: Boolean = current.end > anchor.end || current.start == anchor.start
        private set

    /** Where the column that the finger is expected to stay in begins. */
    val home: TextPlace get() = if (movesEnd) anchor.start else anchor.end

    /** [at] is the place nearest to the finger and [word] the word around it. */
    fun move(at: TextPlace, word: TextRange): TextRange {
        if (at in anchor.start..anchor.end) {
            // Back on the word that was pressed. With a handle, an empty selection helps nobody.
            if (byWords) current = anchor
            return current
        }
        movesEnd = at > anchor.end
        current = if (movesEnd) {
            // Before the first letter of a word there is nothing of it to take yet.
            val edge = if (byWords && at > word.start) maxOf(word.end, at) else at
            TextRange(anchor.start, edge)
        } else {
            val edge = if (byWords && at < word.end) minOf(word.start, at) else at
            TextRange(edge, anchor.end)
        }
        return current
    }
}

/**
 * Forgives a finger what it does not mean: trembling while it rests, and rolling aside as it is
 * lifted, which would move an edge that already stood right.
 *
 * @param tremble how far a resting finger strays, in the units of the coordinates
 */
class SteadyFinger<T>(private val tremble: Float) {
    private class Moment<T>(val time: Long, val x: Float, val y: Float, val result: T)

    private val moments = ArrayDeque<Moment<T>>()

    /** False while the finger has not really moved since the last [accepted] place. */
    fun hasMoved(x: Float, y: Float): Boolean = moments.lastOrNull()?.let { hypot(x - it.x, y - it.y) >= tremble } ?: true

    fun accepted(time: Long, x: Float, y: Float, result: T) {
        moments.addLast(Moment(time, x, y, result))
        while (moments.size > 1 && moments[1].time < time - LIFT_MS) moments.removeFirst()
    }

    /** What was selected before the finger began to leave, or null when it was still on its way. */
    fun lifted(time: Long): T? {
        val last = moments.lastOrNull() ?: return null
        val before = moments.lastOrNull { it.time <= time - LIFT_MS } ?: return null
        // It rested there, and has only slipped since.
        val next = moments.firstOrNull { it.time > before.time } ?: return null
        return before.result.takeIf { next.time - before.time >= REST_MS && hypot(last.x - before.x, last.y - before.y) <= tremble * SLIP }
    }

    private companion object {
        const val LIFT_MS = 120L
        const val REST_MS = 80L
        const val SLIP = 7f
    }
}
