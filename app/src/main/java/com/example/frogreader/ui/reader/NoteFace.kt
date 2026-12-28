package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG

/**
 * What the card of a footnote shows of the note. Its number goes to the heading and is not repeated
 * in the text, and the arrow that leads back to the page is left out: closing the card does that.
 */
internal class NoteFace(
    /** The number or sign of the note, without brackets. */
    val mark: String?,
    /** Elements that hold nothing but the mark or the way back. */
    val hidden: Set<Int>,
    /** The part of an element's text that is left. */
    val shown: Map<Int, IntRange>,
    /** The element that the text begins with. */
    val first: Int,
)

private const val Mark = """\d{1,4}|[ivxlcdmIVXLCDM]{1,7}|\p{L}|[*†‡§¶]{1,4}|[⁰¹²³⁴-⁹]{1,4}"""
private val MarkAlone = Regex("""\s*[\[({]?\s*($Mark)\s*[])}]?\s*[.:]?\s*""")
/** Brackets and note signs say by themselves that this is a mark. A bare number may be a year. */
private val ClearMark = Regex("""\s*(?:\[\s*($Mark)\s*]|\(\s*(\d{1,4}|[*†‡§]{1,4})\s*\)|([*†‡§]{1,4}|[⁰¹²³⁴-⁹]{1,4}))[\s.:]*""")
private val BareMark = Regex("""\s*($Mark)(?!\p{L}|\d)\s*[.):]?\s*""")
private val WayBack = Regex("""[\s\[(]*(?:[↩↵⏎⤴⤶↑⇑⬆⇧⮌←⇐⬅]\x{FE0E}?\x{FE0F}?[\s\])]*)+$""")

internal fun noteFace(elements: List<ContentElement>): NoteFace {
    val texts = elements.map { it.noteText() }
    val hidden = mutableSetOf<Int>()
    val shown = mutableMapOf<Int, IntRange>()
    fun rest() = elements.indices.filter { it !in hidden && (texts[it] == null && elements[it].isPicture() || !texts[it].isNullOrBlank()) }

    val last = rest().lastOrNull()
    val end = last?.let { texts[it] }
    if (last != null && end != null) WayBack.find(end)?.takeIf { end.isLinked(it.range.first, it.range.last + 1) }?.let { arrow ->
        if (arrow.range.first == 0) hidden += last else shown[last] = 0 until arrow.range.first
    }

    var mark: String? = null
    val first = rest().firstOrNull()
    val start = first?.let { texts[it] }
    if (first != null && start != null) {
        val until = shown[first]?.let { it.last + 1 } ?: start.length
        val alone = MarkAlone.matchEntire(start.text.substring(0, until))
        if (alone != null) {
            if (rest().size > 1) {
                mark = alone.groupValues[1]
                hidden += 0..first
            }
        } else {
            val found = ClearMark.matchAt(start, 0)
                ?: BareMark.matchAt(start, 0)?.takeIf { bare ->
                    val number = bare.groups[1]!!.range
                    start.isLinked(number.first, number.last + 1) || start.isRaised(number.first, number.last + 1)
                }
            if (found != null && found.range.last + 1 < until) {
                mark = found.groupValues.drop(1).first { it.isNotEmpty() }
                shown[first] = found.range.last + 1 until until
            }
        }
    }
    return NoteFace(mark, hidden, shown, first = rest().firstOrNull() ?: 0)
}

private fun ContentElement.noteText(): AnnotatedString? = when (this) {
    is ContentElement.Paragraph -> text
    is ContentElement.Heading -> styledText
    else -> null
}

private fun ContentElement.isPicture() = this is ContentElement.Image || this is ContentElement.Table

private fun AnnotatedString.isLinked(start: Int, end: Int): Boolean =
    listOf(LINK_TAG, FOOTNOTE_TAG).any { tag -> getStringAnnotations(tag, start, end).isNotEmpty() }

private fun AnnotatedString.isRaised(start: Int, end: Int): Boolean = spanStyles.any {
    it.start <= start && it.end >= end && (it.item.baselineShift ?: BaselineShift.None).multiplier > 0f
}
