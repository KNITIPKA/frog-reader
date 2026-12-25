package com.example.frogreader.ui.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.util.lerp
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One page on the [PageStage]. [covers] is the only thing that moves: 0 is away beyond the right edge
 * (a book: not there yet), 1 is in front and in full view. The page underneath follows from it.
 */
@Stable
internal class StagePage<T>(val key: Any, entry: T, val reader: Boolean, covers: Float) {
    var entry by mutableStateOf(entry)
        internal set
    /** On its way out: it no longer belongs to the history. */
    var leaving by mutableStateOf(false)
        internal set
    internal val cover = Animatable(covers, visibilityThreshold = .0005f).apply { updateBounds(0f, 1f) }
    val covers: Float get() = cover.value
    internal var job: Job? = null
    /** The cover this book is growing out of, until it fills the screen, or going back into. */
    var origin by mutableStateOf<BookOrigin?>(null)
        internal set
    /** The text is on the page. */
    internal var inked = false
    /** Looks for the place a closing book goes back to, while the book is already on its way. */
    internal var seeking: Job? = null
    /** How far below its way a pulled book hangs, to stay on the finger. Let go, it makes up for that as it goes. */
    var drop by mutableStateOf(0f)
        internal set
    private var droppedAt = 1f
    private var dropped = 0f

    internal fun letDrop() {
        droppedAt = covers
        dropped = drop
    }

    /** It arrives where it belongs at the same moment as its size does: one way, not two after each other. */
    internal fun raise(to: Float) {
        if (dropped == 0f) return
        val left = ((to - covers) / (to - droppedAt).let { if (it == 0f) 1f else it }).coerceIn(0f, 1f)
        drop = dropped * left * (2f - left)
    }

    // Without a cover a book grows a little as it appears, and only fades when it closes. [turned] is where it turned back.
    private var openFrom by mutableStateOf(if (covers < 1f) .92f else 1f)
    private var held by mutableStateOf<Float?>(null)
    private var turned by mutableStateOf<Float?>(null)

    val readerScale: Float get() = held ?: lerp(openFrom, 1f, covers)
    /** The text itself steps back while the book closes. */
    val closingScale: Float get() = if (origin != null) 1f else turned?.let { if (it > 0f) lerp(.86f, 1f, (covers / it).coerceIn(0f, 1f)) else null } ?: 1f
    /** How the library settles behind a closing book. */
    val behindReaderScale: Float get() = if (turned == 1f) 1f - .03f * covers else 1f

    internal fun turnBack() {
        if (turned != null) return
        held = readerScale
        turned = covers
    }

    internal fun turnForward() {
        val scale = held ?: return
        openFrom = if (covers < 1f) 1f - (1f - scale) / (1f - covers) else 1f
        held = null
        turned = null
    }
}

/**
 * The pages in view, from the bottom up, as cards in a pile. A new page comes over from the right, Back slides
 * the front one off to the right, and whatever is below it gives way to the left. The direction is read from
 * the history itself and there is one number per page, so a hurried finger can turn a page around at any moment
 * but can never send it the wrong way.
 */
@Stable
internal class PageStage<T>(
    private val scope: CoroutineScope,
    private val keyOf: (T) -> Any,
    private val isReader: (T) -> Boolean,
    private val isAlive: (T) -> Boolean = { true },
    private val originOf: (T) -> BookOrigin? = { null },
    /** Where a closing book sets off to while its place is being found: near enough that the change is not seen. */
    private val aimOf: (book: T, below: T) -> BookOrigin? = { _, _ -> null },
    /** Finds the place a closing book goes back to on the page below it. */
    private val landingOf: suspend (book: T, below: T) -> BookOrigin? = { _, _ -> null },
) {
    var pages by mutableStateOf(emptyList<StagePage<T>>())
        private set
    private var history = emptyList<Any>()
    private var holding by mutableStateOf(false)
    private var holdFrom = 1f
    private var heldAt = 0L
    private var speed = 0f
    // Built ahead under a book that is likely to be closed.
    private var spare by mutableStateOf<Any?>(null)

    val front: StagePage<T>? get() = pages.lastOrNull { !it.leaving }
    val settled: Boolean get() = !holding && front?.covers == 1f && pages.all { it === front || it.key == spare }

    /** Builds [below] out of sight, so that closing the book over it starts without a pause. */
    fun prepare(below: T) {
        val page = front?.takeIf { it.reader && settled } ?: return
        spare = keyOf(below)
        addBelow(page, below)
    }

    /** The book stays open after all. */
    fun forget() {
        if (spare == null) return
        val idle = settled
        spare = null
        if (idle) clear()
    }

    /** How far [page] is pushed aside and dimmed by the ones above it. */
    fun covered(page: StagePage<T>): Float = above(page).maxOfOrNull { if (it.reader) 0f else it.covers } ?: 0f

    /** The book above [page], if any. */
    fun readerAbove(page: StagePage<T>): StagePage<T>? = above(page).filter { it.reader }.maxByOrNull { it.covers }

    /** How dark it gets behind a book that is growing out of its cover. */
    fun veil(page: StagePage<T>): Float = readerAbove(page)?.takeIf { it.origin != null }?.covers ?: 0f

    /** The finger holds the book at [progress] of its way to the front. */
    fun lift(progress: Float) {
        val page = front?.takeIf { it.origin?.held == true } ?: return
        page.job?.cancel()
        page.job = scope.launch { page.cover.snapTo(progress) }
    }

    /** The finger has let go and the book goes on by itself. */
    fun fly(velocity: Float) {
        front?.takeIf { it.origin != null }?.move(1f, velocity)
    }

    /** The text of [page] has been drawn. */
    fun ink(page: StagePage<T>) {
        page.inked = true
    }

    private fun above(page: StagePage<T>) = pages.let { it.subList(it.indexOf(page) + 1, it.size) }

    /** The history has changed: brings its last page into view. */
    fun show(stack: List<T>, animate: Boolean = true) {
        val top = stack.lastOrNull() ?: return
        val key = keyOf(top)
        val before = history
        history = stack.map(keyOf)
        pages.forEach { page -> stack.firstOrNull { keyOf(it) == page.key }?.let { page.entry = it } }
        val old = front
        if (old?.key == key) return
        val velocity = if (holding) speed else null
        holding = false
        spare = null
        if (old == null || !animate) {
            pages.forEach { it.job?.cancel() }
            pages = listOf(StagePage<T>(key, top, isReader(top), 1f))
            return
        }
        // A book the app was started with has nothing behind it: the library then comes up new, but as the way back.
        val back = key in before || old.key !in history && old.reader && !isReader(top)
        val known = pages.firstOrNull { it.key == key }
        if (!back) {
            val origin = if (known == null && isReader(top)) originOf(top) else null
            val page = known ?: StagePage<T>(key, top, isReader(top), origin?.lifted ?: 0f).also { it.origin = origin }
            page.leaving = false
            // Its last closing may not be over yet: there is only one book, and it turns around where it is wanted.
            pages.filter { it !== page && origin != null && it.origin?.bookId == origin.bookId }.forEach { stale ->
                stale.job?.cancel()
                stale.seeking?.cancel()
                stale.origin = null
                pages = pages - stale
            }
            pages = pages - page + page
            if (origin?.held != true) page.move(1f, origin?.speed ?: 0f)
            return
        }
        val page = known ?: StagePage<T>(key, top, isReader(top), 1f)
        if (known == null) pages = listOf(page) + pages
        val place = pages.indexOf(page)
        pages = pages.filterIndexed { index, it -> index <= place || isAlive(it.entry) }
        pages.drop(place + 1).filter { !it.leaving }.forEach {
            it.leaving = true
            it.turnBack()
            it.move(0f, velocity.takeIf { _ -> it === old } ?: it.origin?.speed ?: 0f)
        }
        if (page.leaving || page.covers < 1f) {
            page.leaving = false
            page.move(1f)
        }
    }

    /** The back gesture has begun: [below] is what it would uncover. */
    fun hold(below: T) {
        val page = front ?: return
        addBelow(page, below)
        page.job?.cancel()
        page.turnBack()
        holdFrom = page.covers
        speed = 0f
        heldAt = 0L
        holding = true
        page.takeAim()
    }

    private fun addBelow(page: StagePage<T>, below: T) {
        val key = keyOf(below)
        if (pages.any { it.key == key }) return
        pages = pages.toMutableList().apply { add(indexOf(page), StagePage<T>(key, below, isReader(below), 1f)) }
    }

    /**
     * The page stays under the finger: [progress] is how far across the screen it has gone. A book on its way to its
     * card only shows where it will go: the finger is not moving in that direction, and the text stays readable.
     */
    fun drag(progress: Float, timeMillis: Long) {
        val page = front ?: return
        if (!holding) return
        val value = holdFrom * (1f - progress.coerceIn(0f, 1f) * (if (page.origin != null) BackReach else 1f))
        val passed = timeMillis - heldAt
        if (heldAt > 0L && passed in 1..100) speed = ((value - page.covers) * 1000f / passed).coerceIn(-6f, 6f)
        heldAt = timeMillis
        page.follow(value)
    }

    /** The finger pulls the book down by its top edge, which stays under it. */
    fun pull(down: Float, height: Float) {
        val page = front ?: return
        if (!holding) return
        val place = page.origin?.from?.top ?: 0f
        // A cover near the top is no way down. The book stays a page that hangs on the finger, only a little smaller,
        // and turns into the cover when it is let go, all the way to where the cover is.
        val reach = (place / (height * PullReach)).coerceIn(BackReach, 1f)
        val covers = holdFrom * (1f - (down / page.way(height) * reach).coerceIn(0f, .98f))
        page.follow(covers)
        if (page.origin != null) page.drop = (down - place * (1f - covers)).coerceAtLeast(0f)
    }

    /** The finger that pulled lets go at [downwards] pixels a second. */
    fun pulled(downwards: Float, height: Float) {
        front?.let { speed = -downwards / it.way(height) }
    }

    private fun StagePage<T>.way(height: Float) = maxOf(origin?.from?.top ?: 0f, height * PullReach, 1f)

    private fun StagePage<T>.follow(value: Float) {
        job?.cancel()
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) { cover.snapTo(value) }
    }

    /**
     * Sends a closing book on its way at once. The page with its place has only just been put below it, so the place
     * is found a few frames later, and the way bends towards it.
     */
    private fun StagePage<T>.takeAim() {
        val below = pages.getOrNull(pages.indexOf(this) - 1) ?: return
        if (!reader || below.reader || origin != null || covers < 1f) return
        val aim = aimOf(entry, below.entry) ?: return
        origin = aim
        seeking?.cancel()
        seeking = scope.launch {
            val place = landingOf(entry, below.entry)
            if (origin !== aim) place?.giveBack()
            else if (place == null) aim.nowhere = true
            else {
                place.takeOver(aim.from)
                origin = place
                place.bend()
            }
        }
    }

    /** The finger has changed its mind. */
    fun release() {
        val page = front ?: return
        if (!holding) return
        holding = false
        page.turnForward()
        page.move(1f, speed)
    }

    private fun StagePage<T>.move(target: Float, velocity: Float = 0f) {
        job?.cancel()
        job = scope.launch {
            letDrop()
            val setsOff = target != 1f && covers == 1f
            if (target == 1f) turnForward() else takeAim()
            val spec: AnimationSpec<Float> = when {
                !reader || origin != null -> FrogMotion.move(.0005f)
                target == 1f -> ReaderFade
                else -> ReaderCloseMotion
            }
            // A frame that builds a page is long. The way starts after it, so none of the way is skipped.
            if (origin != null && target == 1f && cover.value == 0f) awaitText()
            else if (setsOff && origin != null) withFrameNanos { }
            cover.animateTo(target, spec, if (reader && origin == null) 0f else velocity) { raise(target) }
            cover.snapTo(target)
            drop = 0f
            seeking?.cancel()
            origin?.giveBack()
            origin = null
            clear()
        }
    }

    /**
     * The page is written while it still lies under its cover, and takes off with its text. A book that is not ready
     * by then flies as bare paper: waiting longer would feel like a tap that was not heard.
     */
    private suspend fun StagePage<T>.awaitText() {
        val began = withFrameNanos { it }
        while (!inked && withFrameNanos { it } - began < TextWaitNanos) Unit
    }

    /** Takes away what has left and what can no longer be seen. */
    private fun clear() {
        val kept = pages.filter { !it.leaving || it.covers > 0f }
        val opaque = if (holding) 0 else kept.indexOfLast { !it.leaving && it.covers == 1f }.coerceAtLeast(0)
        pages = kept.filterIndexed { index, it -> index >= opaque || it.key == spare }
    }
}

private const val BackReach = .4f
/** The part of the screen a pulled book goes at least. */
internal const val PullReach = .7f
private const val TextWaitNanos = 160_000_000L
