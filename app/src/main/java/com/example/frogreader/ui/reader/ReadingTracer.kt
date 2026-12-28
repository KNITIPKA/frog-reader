package com.example.frogreader.ui.reader

import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.db.TraceKind
import kotlin.math.abs

/** The text under a [ReadingTracer]. */
internal interface TracedText {
    /** Words from one place to another, negative backwards, [Int.MAX_VALUE] when it is too far to be worth counting. */
    fun words(from: ReaderPlace, to: ReaderPlace): Int
    fun chapterAt(place: ReaderPlace): Int
    fun chapterTitle(chapter: Int): String?
    /** Words left of the chapter behind [place] and ahead of it, null when the document has no chapters to speak of. */
    fun chapterAround(place: ReaderPlace): Pair<Int, Int>?
    /**
     * What was read between two places, null when it cannot be told. Asked after a page is turned, but looked through
     * only when the traces are written, away from the thread that turns pages.
     */
    fun mix(from: ReaderPlace, to: ReaderPlace): (() -> TextMix)? = null
    /** Off when [words] is only an estimate that must not count as text read, as in a PDF. */
    val countsWords: Boolean get() = true
}

/**
 * Notices how a book is read: how long each stretch of text was in front of the reader, where they turned back, leapt,
 * stopped or looked a word up. It hears of every move of the text, also of every frame of a scroll, so it only compares
 * places and keeps what it finds in memory. [write] gets it all at once when the reader pauses; calling what it gets is
 * the slow part and belongs in the background.
 */
internal class ReadingTracer(
    private val bookId: String,
    private val text: TracedText,
    private val monotonic: () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Looking around in a finished book, or preparing one nobody has opened yet, is not reading. */
    private val enabled: () -> Boolean = { true },
    private val write: (() -> List<ReadingTrace>) -> Unit,
) {
    private val found = ArrayList<Pair<ReadingTrace, (() -> TextMix)?>>()
    private var here: ReaderPlace? = null
    /** The latest place told, [here] stays behind until a real stretch of text has passed. */
    private var latest: ReaderPlace? = null
    private var fraction = 0f
    private var dwelt = 0L
    private var runningSince: Long? = null
    private var hasRead = false
    private var leaping = false
    private var leftAt: Long? = null
    private var wordAskedAt = Long.MIN_VALUE / 2
    private var lastPageWords = UsualPage
    private var look: String? = null

    /** The text is in front of the reader with nothing over it. */
    fun running(active: Boolean) {
        if (active && enabled()) {
            if (runningSince == null) runningSince = monotonic()
            hasRead = true
        } else {
            runningSince?.let { dwelt += (monotonic() - it).coerceAtLeast(0) }
            runningSince = null
            flush()
        }
    }

    /** The next move of the text is a leap, however short. */
    fun leap(back: Boolean = false) {
        if (!hasRead || !enabled()) return
        if (back) add(TraceKind.RETURN) else leaping = true
        if (back) settleAnew()
    }

    fun moved(to: ReaderPlace, fraction: Float?) {
        fraction?.let { this.fraction = it }
        if (to == latest) return
        latest = to
        val from = here
        if (from == null || !hasRead || !enabled()) return settleAnew()
        val words = text.words(from, to)
        when {
            leaping || words == Int.MAX_VALUE || abs(words) > LongestStep -> {
                add(TraceKind.JUMP, words = if (words == Int.MAX_VALUE) 0 else words, chapter = text.chapterAt(from))
                settleAnew()
            }
            words >= ShortestStep -> {
                readOver(from, to, words)
                settleAnew()
            }
            words <= -ShortestStepBack -> {
                add(TraceKind.BACK, words = -words)
                settleAnew()
            }
        }
    }

    private fun readOver(from: ReaderPlace, to: ReaderPlace, words: Int) {
        val millis = dwelt + (runningSince?.let { monotonic() - it } ?: 0L)
        val chapter = text.chapterAt(from)
        if (text.countsWords) lastPageWords = words.coerceIn(ShortestStep, UsualPage * 2)
        val mix = if (millis >= LeastRead) text.mix(from, to) else null
        add(TraceKind.PAGE, words = if (text.countsWords) words else 0, millis = millis, chapter = chapter, mix = mix)
        // Pages that flew by were not read, and neither was their chapter.
        if (text.chapterAt(to) > chapter && millis >= LeastRead) add(TraceKind.CHAPTER, chapter = chapter, detail = text.chapterTitle(chapter))
    }

    private fun settleAnew() {
        here = latest
        dwelt = 0
        leaping = false
        if (runningSince != null) runningSince = monotonic()
    }

    /** A tool was used on the text. */
    fun used(kind: TraceKind) {
        if (!hasRead || !enabled()) return
        if (kind == TraceKind.DEFINE || kind == TraceKind.TRANSLATE || kind == TraceKind.WEB) wordAskedAt = monotonic()
        add(kind)
        if (runningSince == null) flush()
    }

    fun looks(theme: String) { look = theme }

    /** The book leaves the screen: another app, a locked phone, or it is closed. */
    fun left() {
        running(false)
        if (!hasRead || leftAt != null || !enabled()) return
        leftAt = monotonic()
        val place = latest ?: return
        val detail = when {
            monotonic() - wordAskedAt < WordHandOff -> TraceKind.LEFT_FOR_WORD
            else -> text.chapterAround(place)?.let { (behind, ahead) ->
                if (behind <= ChapterBegins || ahead <= lastPageWords) TraceKind.LEFT_AT_EDGE else TraceKind.LEFT_MIDWAY
            }
        }
        look?.let { add(TraceKind.LOOK, detail = it) }
        add(TraceKind.LEFT, detail = detail)
        flush()
    }

    fun came() {
        val away = monotonic() - (leftAt ?: return)
        leftAt = null
        if (enabled()) add(TraceKind.CAME, millis = away)
    }

    /** The document starts from another place or in another layout: places told before mean nothing now. */
    fun forget() {
        here = null
        latest = null
        dwelt = 0
        leaping = false
        hasRead = runningSince != null
    }

    private fun add(kind: TraceKind, words: Int = 0, millis: Long = 0, chapter: Int? = null, detail: String? = null, mix: (() -> TextMix)? = null) {
        found += ReadingTrace(
            bookId = bookId, at = clock(), kind = kind.name, place = fraction.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
            chapter = chapter ?: latest?.let(text::chapterAt) ?: 0, words = words, millis = millis, detail = detail,
        ) to mix
        if (found.size >= FullBuffer) flush()
    }

    private fun flush() {
        if (found.isEmpty()) return
        val gathered = found.toList()
        write {
            gathered.map { (trace, mix) -> mix?.invoke()?.let { trace.copy(spoken = it.spoken, sentences = it.sentences) } ?: trace }
        }
        found.clear()
    }

    private companion object {
        /** Lines of a scroll and the few words of a chapter's last page join what follows them. */
        const val ShortestStep = 60
        const val ShortestStepBack = 40
        /** More than a page of a large tablet in small print. */
        const val LongestStep = 1_500
        const val UsualPage = 250
        const val ChapterBegins = 40
        const val LeastRead = 3_000L
        const val WordHandOff = 4_000L
        /** A phone may close the app without a word; no more than this is lost then. */
        const val FullBuffer = 40
    }
}

/** Words in a part of a text. Scripts that do not divide words count two characters for one. */
internal fun countWords(text: CharSequence, start: Int = 0, end: Int = text.length): Int {
    var words = 0
    var undivided = 0
    var inside = false
    for (index in start.coerceAtLeast(0) until end.coerceAtMost(text.length)) {
        val char = text[index]
        when {
            // Kana, ideographs and Hangul are apart: Korean is written with spaces.
            char in '\u3040'..'\u30FF' || char in '\u3400'..'\u9FFF' || char in '\uF900'..'\uFAFF' -> {
                undivided++
                inside = false
            }
            char.isLetterOrDigit() -> {
                if (!inside) words++
                inside = true
            }
            // An apostrophe or an accent stays inside its word.
            char != '\'' && char != '’' && char != '\u00AD' && Character.getType(char) != Character.NON_SPACING_MARK.toInt() -> inside = false
        }
    }
    return words + undivided / 2
}
