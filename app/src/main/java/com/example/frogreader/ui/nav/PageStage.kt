package com.example.frogreader.ui.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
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

    // A book grows out of the library as it opens, but only fades when it closes. [turned] is where it turned back.
    private var openFrom by mutableStateOf(if (covers < 1f) .92f else 1f)
    private var held by mutableStateOf<Float?>(null)
    private var turned by mutableStateOf<Float?>(null)

    val readerScale: Float get() = held ?: lerp(openFrom, 1f, covers)
    /** The text itself steps back while the book closes. */
    val closingScale: Float get() = turned?.let { if (it > 0f) lerp(.86f, 1f, (covers / it).coerceIn(0f, 1f)) else null } ?: 1f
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
) {
    var pages by mutableStateOf(emptyList<StagePage<T>>())
        private set
    private var history = emptyList<Any>()
    private var holding by mutableStateOf(false)
    private var holdFrom = 1f
    private var heldAt = 0L
    private var speed = 0f

    val front: StagePage<T>? get() = pages.lastOrNull { !it.leaving }
    val settled: Boolean get() = pages.size == 1 && !holding && pages[0].covers == 1f

    /** How far [page] is pushed aside and dimmed by the ones above it. */
    fun covered(page: StagePage<T>): Float = above(page).maxOfOrNull { if (it.reader) 0f else it.covers } ?: 0f

    /** The book above [page], if any. */
    fun readerAbove(page: StagePage<T>): StagePage<T>? = above(page).filter { it.reader }.maxByOrNull { it.covers }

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
        val velocity = if (holding) speed else 0f
        holding = false
        if (old == null || !animate) {
            pages.forEach { it.job?.cancel() }
            pages = listOf(StagePage<T>(key, top, isReader(top), 1f))
            return
        }
        // A book the app was started with has nothing behind it: the library then comes up new, but as the way back.
        val back = key in before || old.key !in history && old.reader && !isReader(top)
        val known = pages.firstOrNull { it.key == key }
        if (!back) {
            val page = known ?: StagePage<T>(key, top, isReader(top), 0f)
            page.leaving = false
            pages = pages - page + page
            page.move(1f)
            return
        }
        val page = known ?: StagePage<T>(key, top, isReader(top), 1f)
        if (known == null) pages = listOf(page) + pages
        val place = pages.indexOf(page)
        pages = pages.filterIndexed { index, it -> index <= place || isAlive(it.entry) }
        pages.drop(place + 1).filter { !it.leaving }.forEach {
            it.leaving = true
            it.turnBack()
            it.move(0f, if (it === old) velocity else 0f)
        }
        if (page.leaving || page.covers < 1f) {
            page.leaving = false
            page.move(1f)
        }
    }

    /** The back gesture has begun: [below] is what it would uncover. */
    fun hold(below: T) {
        val page = front ?: return
        val key = keyOf(below)
        if (pages.none { it.key == key }) {
            pages = pages.toMutableList().apply { add(indexOf(page), StagePage<T>(key, below, isReader(below), 1f)) }
        }
        page.job?.cancel()
        page.turnBack()
        holdFrom = page.covers
        speed = 0f
        heldAt = 0L
        holding = true
    }

    /** The page stays under the finger: [progress] is how far across the screen it has gone. */
    suspend fun drag(progress: Float, timeMillis: Long) {
        val page = front ?: return
        if (!holding) return
        val value = holdFrom * (1f - progress.coerceIn(0f, 1f))
        val passed = timeMillis - heldAt
        if (heldAt > 0L && passed in 1..100) speed = ((value - page.covers) * 1000f / passed).coerceIn(-6f, 6f)
        heldAt = timeMillis
        page.cover.snapTo(value)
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
            if (target == 1f) turnForward()
            val spec: AnimationSpec<Float> = when {
                !reader -> FrogMotion.move(.0005f)
                target == 1f -> ReaderFade
                else -> ReaderCloseMotion
            }
            cover.animateTo(target, spec, if (reader) 0f else velocity)
            cover.snapTo(target)
            clear()
        }
    }

    /** Takes away what has left and what can no longer be seen. */
    private fun clear() {
        val kept = pages.filter { !it.leaving || it.covers > 0f }
        val opaque = if (holding) 0 else kept.indexOfLast { !it.leaving && it.covers == 1f }.coerceAtLeast(0)
        pages = kept.drop(opaque)
    }
}
