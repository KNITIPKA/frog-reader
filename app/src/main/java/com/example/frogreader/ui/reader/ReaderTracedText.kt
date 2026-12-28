package com.example.frogreader.ui.reader

import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.anchorText

/** The words of an open book. Its text comes and goes in windows; what is not loaded counts as a usual paragraph. */
internal class ReaderTracedText(private val ready: () -> ReaderState.Ready?) : TracedText {
    override fun words(from: ReaderPlace, to: ReaderPlace): Int {
        val items = ready()?.items ?: return Int.MAX_VALUE
        if (to.item < from.item || to.item == from.item && to.char < from.char) {
            return words(to, from).let { if (it == Int.MAX_VALUE) it else -it }
        }
        if (to.item - from.item > FarItems) return Int.MAX_VALUE
        fun part(index: Int, start: Int, end: Int): Int {
            val item = items.getOrNull(index) ?: return 0
            if (item.isLoading) return UnknownParagraph
            return item.element.anchorText()?.let { countWords(it, start, end) } ?: 0
        }
        if (to.item == from.item) return part(from.item, from.char, to.char)
        var sum = part(from.item, from.char, Int.MAX_VALUE) + if (to.char > 0) part(to.item, 0, to.char) else 0
        for (index in from.item + 1 until to.item) sum += part(index, 0, Int.MAX_VALUE)
        return sum
    }

    override fun mix(from: ReaderPlace, to: ReaderPlace): (() -> TextMix)? {
        val items = ready()?.items ?: return null
        val parts = mutableListOf<Triple<String, Int, Int>>()
        for (index in from.item..to.item) {
            if (index == to.item && to.char <= 0) break
            val item = items.getOrNull(index) ?: return null
            if (item.isLoading) return null
            // Headings and tables are neither speech nor sentences.
            val text = (item.element as? ContentElement.Paragraph)?.text?.text ?: continue
            parts += Triple(text, if (index == from.item) from.char else 0, if (index == to.item) to.char else text.length)
        }
        return {
            val mixes = parts.map { (text, start, end) -> textMix(text, start, end) }
            TextMix(mixes.sumOf { it.spoken }, mixes.sumOf { it.sentences })
        }
    }

    override fun chapterAt(place: ReaderPlace): Int = ready()?.chapterAt(place.item) ?: 0

    override fun chapterTitle(chapter: Int): String? = ready()?.chapterTitles?.getOrNull(chapter)?.trim()?.take(80)?.takeIf(String::isNotEmpty)

    override fun chapterAround(place: ReaderPlace): Pair<Int, Int>? {
        val book = ready()?.takeIf { it.chapterStarts.size > 1 } ?: return null
        val chapter = book.chapterAt(place.item)
        val start = book.chapterStarts.getOrNull(chapter) ?: return null
        val end = book.chapterStarts.getOrNull(chapter + 1) ?: book.items.size
        return words(ReaderPlace(start), place) to words(place, ReaderPlace(end))
    }

    private companion object {
        const val FarItems = 300
        const val UnknownParagraph = 35
    }
}

/** Pages of a PDF have no words to count, so a page passes for a usual one and only its time is kept. */
internal class PdfTracedText : TracedText {
    override val countsWords get() = false
    override fun words(from: ReaderPlace, to: ReaderPlace): Int = ((to.item - from.item).coerceIn(-1_000, 1_000)) * UsualPage
    override fun chapterAt(place: ReaderPlace) = 0
    override fun chapterTitle(chapter: Int): String? = null
    override fun chapterAround(place: ReaderPlace): Pair<Int, Int>? = null

    private companion object { const val UsualPage = 250 }
}
