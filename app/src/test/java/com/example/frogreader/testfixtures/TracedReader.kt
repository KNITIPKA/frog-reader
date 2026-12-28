package com.example.frogreader.testfixtures

import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.db.TraceKind
import kotlin.math.exp
import kotlin.random.Random

/** A made-up reader whose habits are known, to see whether Statistics finds them, and only them. */
internal class TracedReader(seed: Int) {
    private val random = Random(seed)
    /** Pages do not take the same time even for the steadiest reader. */
    private fun noise(spread: Double) = exp((random.nextDouble() + random.nextDouble() + random.nextDouble() - 1.5) * spread * 2)

    /**
     * One sitting from [start], page after page from [firstPage] of [pages]. [pace] is in words a minute; [cold] multiplies
     * it for the first five minutes and [chapterPace] in certain chapters.
     */
    fun sitting(
        bookId: String, start: Long, minutes: Int, pace: Double, firstPage: Int = 0, pages: Int = 400, chapterPages: Int = 12,
        cold: Double = 1.0, chapterPace: Map<Int, Double> = emptyMap(), endAtChapter: Boolean = false, backs: Int = 0,
        lookups: Int = 0, away: Int = 0, theme: String? = null, spread: Double = .25,
        talk: Double = .3, talkPace: Double = 1.0, longPace: Double = 1.0,
    ): List<ReadingTrace> = buildList {
        var at = start
        var page = firstPage
        fun add(kind: TraceKind, words: Int = 0, millis: Long = 0, detail: String? = null) = add(ReadingTrace(
            bookId = bookId, at = at, kind = kind.name, place = (page.toFloat() / pages).coerceAtMost(1f),
            chapter = page / chapterPages, words = words, millis = millis, detail = detail,
        ))
        while (page < pages && (at - start < minutes * 60_000L || endAtChapter && page % chapterPages != 0)) {
            val words = 210 + random.nextInt(70)
            val said = random.nextDouble() < talk
            val sentence = if (said) 7 else if (random.nextBoolean()) 12 else 26
            val speed = pace * (if (at - start < 5 * 60_000) cold else 1.0) * (chapterPace[page / chapterPages] ?: 1.0) * noise(spread) *
                (if (said) talkPace else if (sentence > 20) longPace else 1.0)
            val millis = (words / speed * 60_000).toLong()
            at += millis
            add(TraceKind.PAGE, words, millis)
            this[lastIndex] = last().copy(spoken = if (said) words * 7 / 10 else words / 20, sentences = words / sentence)
            if ((page + 1) % chapterPages == 0) add(TraceKind.CHAPTER, detail = "Chapter ${page / chapterPages + 1}")
            page++
        }
        repeat(backs) { add(TraceKind.BACK, words = 220) }
        repeat(lookups) { add(TraceKind.DEFINE) }
        repeat(away) {
            add(TraceKind.LEFT, detail = TraceKind.LEFT_MIDWAY)
            at += 40_000
            add(TraceKind.CAME, millis = 40_000)
        }
        theme?.let { add(TraceKind.LOOK, detail = it) }
        add(TraceKind.LEFT, detail = if (page % chapterPages == 0) TraceKind.LEFT_AT_EDGE else TraceKind.LEFT_MIDWAY)
    }
}
