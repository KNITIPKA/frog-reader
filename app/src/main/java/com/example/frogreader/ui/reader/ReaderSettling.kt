package com.example.frogreader.ui.reader

/** A place in the text: the item and the character that a page or the screen begins with. */
internal data class ReaderPlace(val item: Int, val char: Int = 0)

/** Characters from one place to another, negative when going back. A long way is just far. */
internal fun textBetween(from: ReaderPlace, to: ReaderPlace, lengthOf: (Int) -> Int): Int {
    if (to.item == from.item) return to.char - from.char
    if (to.item < from.item) return -textBetween(to, from, lengthOf)
    if (to.item - from.item > 300) return Int.MAX_VALUE
    val rest = (lengthOf(from.item) - from.char).coerceAtLeast(0)
    return rest + (from.item + 1 until to.item).sumOf(lengthOf) + to.char
}

/**
 * Tells reading on from looking around after a jump. A step counts as read when the text left behind was looked at for
 * long enough to be read. Flipping through pages, going back or flying over them starts the count again. Time alone
 * proves nothing: a map may be studied for minutes, and the phone may lie on the table. It only takes the button off the
 * screen, see [ReaderNavigationSession].
 */
internal class ReaderSettling(private val between: (from: ReaderPlace, to: ReaderPlace) -> Int) {
    private var rest: ReaderPlace? = null
    private var restSince = 0L
    private var steps = 0
    private var characters = 0

    val settled: Boolean get() = steps >= StepsToSettle && characters >= CharactersToSettle || steps >= StepsOfLittleText

    fun jumped() {
        rest = null
        forget()
    }

    /** The text stands still at [place] since [now]; it was left alone until [leftAt] before that. */
    fun stopped(place: ReaderPlace, leftAt: Long, now: Long) {
        val from = rest
        if (from == null) {
            rest = place
            restSince = now
            return
        }
        val passed = between(from, place)
        // The same words, moved a little: they are still being read.
        if (passed == 0) return
        val looked = leftAt - restSince
        if (passed > 0 && looked >= ShortestLook && passed <= looked * FastestReading / 1000) {
            steps++
            characters += passed
        } else forget()
        rest = place
        restSince = now
    }

    /** Whether the place is worth coming back to: something was read here, or it was looked at for a while. */
    fun matters(now: Long): Boolean = steps > 0 || rest != null && now - restSince >= LongLook

    private fun forget() {
        steps = 0
        characters = 0
    }

    private companion object {
        const val StepsToSettle = 2
        const val CharactersToSettle = 800
        /** Pictures, verse and very large letters. */
        const val StepsOfLittleText = 5
        const val ShortestLook = 2_500L
        /** Characters a second. About twice as fast as people read, so that nobody has to read carefully to be believed. */
        const val FastestReading = 60
        const val LongLook = 15_000L
    }
}
