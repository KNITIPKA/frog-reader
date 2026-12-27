package com.example.frogreader.ui.reader

import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The way back after a jump. Belongs to the book session, never to visible chrome.
 *
 * It stays while the reader looks around, however long that takes, leads to where they were reading rather than to
 * every place they glanced at, and goes away by itself when they read on at the new place or come back on their own.
 *
 * Its button is less patient: once the text has stood still under it for a while, the reader has chosen to stay, and it
 * leaves the screen. Opening the controls again brings it back for as long as the way back is remembered.
 */
internal class ReaderNavigationSession(
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long,
    private val habits: ReaderReturnHabits = ReaderReturnHabits(),
    private val between: (from: ReaderPlace, to: ReaderPlace) -> Int,
) {
    private val history = ReaderNavigationHistory()
    private val settling = ReaderSettling(between)
    /** Off: only coming back forgets the way back. */
    private var forgetsAfterReading = true
    /** Until the text has really moved, the old place is still on the screen and must not pass for a return. */
    private var away = false
    private var leftAt: Long? = null
    private var stopping: Job? = null
    private var barsShown = false
    private var leaving: Job? = null
    private var offeredAt = 0L
    /** The button had left once and was brought back with the controls. */
    private var recalled = false
    /** People who need more time to read and reach a button get it. */
    private var leastPatience = 0L

    private val _returnLocation = MutableStateFlow<ReaderReturnLocation?>(null)
    val returnLocation = _returnLocation.asStateFlow()
    private val _usesSystemBack = MutableStateFlow(false)
    val usesSystemBack = _usesSystemBack.asStateFlow()
    private val _offered = MutableStateFlow(true)
    /** False when the button has waited long enough over the same text. */
    val offered = _offered.asStateFlow()

    fun waitAtLeast(millis: Long) {
        leastPatience = millis
        waitToLeave()
    }

    fun showBars(shown: Boolean) {
        if (barsShown == shown) return
        barsShown = shown
        if (shown && !_offered.value) {
            recalled = true
            _offered.value = true
        }
        waitToLeave()
    }

    /** Starts the wait anew. Under hidden controls nobody sees the button, so its time does not run. */
    private fun waitToLeave() {
        leaving?.cancel()
        leaving = null
        if (!barsShown || !_offered.value || !forgetsAfterReading || !history.lastIsTemporary) return
        offeredAt = nowMillis()
        val patience = maxOf(habits.patience, leastPatience)
        if (patience == Long.MAX_VALUE) return
        leaving = scope.launch {
            delay(patience)
            _offered.value = false
        }
    }

    fun forgetAfterReading(enabled: Boolean) {
        forgetsAfterReading = enabled
        if (!enabled) _offered.value = true
        forgetWhenSettled()
        waitToLeave()
    }

    /**
     * [temporary] ways back lead to a place in the text of the book itself. [followed] is one left through a link in
     * the text: its place is always worth returning to. [target] is where the jump goes, when that is known.
     */
    fun remember(
        location: ReaderReturnLocation, temporary: Boolean, systemBack: Boolean = false, followed: Boolean = false,
        target: ReaderReturnLocation? = null,
    ) {
        if (temporary) {
            // A step to the words beside it needs no way back.
            if (!history.canGoBack && location is ReaderReturnLocation.Main && target is ReaderReturnLocation.Main && near(location.place, target.place)) return
            val browsing = !followed && history.lastIsTemporary && !settling.matters(nowMillis())
            startAgain()
            if (browsing) return publish()
        }
        history.push(location, temporary, systemBack)
        offerAgain()
        publish()
    }

    /** Called for every move of the text, so it does nothing without a way back to watch over. */
    fun observe(item: Int, char: Int) {
        if (!history.lastIsTemporary) return
        val place = ReaderPlace(item, char)
        val movedAt = nowMillis()
        if (leftAt == null) leftAt = movedAt
        stopping?.cancel()
        leaving?.cancel()
        stopping = scope.launch {
            delay(StillMillis)
            val left = leftAt ?: movedAt
            leftAt = null
            settling.stopped(place, left, movedAt)
            val origin = history.peek() as? ReaderReturnLocation.Main
            if (origin != null && near(origin.place, place)) {
                if (away) {
                    history.pop()
                    startAgain()
                }
            } else away = true
            forgetWhenSettled()
            publish()
            waitToLeave()
        }
    }

    fun take(): ReaderReturnLocation? {
        if (history.lastIsTemporary && barsShown) habits.used(nowMillis() - offeredAt, missed = recalled)
        return history.pop().also {
            startAgain()
            publish()
        }
    }

    fun clear() {
        history.clear()
        startAgain()
        publish()
    }

    private fun forgetWhenSettled() {
        if (!forgetsAfterReading || !settling.settled || !history.lastIsTemporary) return
        history.dropTemporary()
        startAgain()
        publish()
    }

    private fun startAgain() {
        stopping?.cancel()
        stopping = null
        leftAt = null
        away = false
        settling.jumped()
        offerAgain()
    }

    private fun offerAgain() {
        recalled = false
        _offered.value = true
        waitToLeave()
    }

    private fun publish() {
        _returnLocation.value = history.peek()
        _usesSystemBack.value = history.usesSystemBack()
    }

    private fun near(a: ReaderPlace, b: ReaderPlace): Boolean = between(a, b).let { it != Int.MIN_VALUE && abs(it) <= SamePlace }

    private val ReaderReturnLocation.Main.place get() = ReaderPlace(flatItemIndex, charOffset ?: 0)

    private companion object {
        /** A page or a fling that rests this long has arrived. */
        const val StillMillis = 600L
        /** Characters, about four lines: the words that were being read are on the screen. */
        const val SamePlace = 200
    }
}
