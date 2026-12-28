package com.example.frogreader.ui.reader

/** What a stretch of text is made of, in numbers only. */
internal data class TextMix(val spoken: Int, val sentences: Int)

/**
 * Words said aloud and sentences between [start] and [end] of a paragraph. No book format marks speech, so it is told by
 * the signs of print: quotation marks, or the dash that opens a line of dialogue in Russian, French, Spanish or Polish.
 * The whole paragraph is looked at, because a page may begin in the middle of a remark.
 */
internal fun textMix(text: String, start: Int = 0, end: Int = text.length): TextMix {
    val from = start.coerceIn(0, text.length)
    val to = end.coerceIn(from, text.length)
    var spoken = 0
    for ((open, close) in speechIn(text)) {
        val a = maxOf(open, from)
        val b = minOf(close, to)
        if (a < b) spoken += countWords(text, a, b)
    }
    return TextMix(spoken, sentencesIn(text, from, to))
}

/** Beginnings and ends of everything said in one paragraph. */
internal fun speechIn(text: String): List<Pair<Int, Int>> {
    val first = text.indexOfFirst { !it.isWhitespace() }
    if (first < 0) return emptyList()
    if (text[first] in Dashes && opensRemark(text, first)) return remarks(text, first)
    val said = mutableListOf<Pair<Int, Int>>()
    var lonely = ""
    var at = first
    while (at < text.length) {
        val closers = if (text[at] in lonely) null else closersFor(text, at)
        if (closers == null) { at++; continue }
        var close = at + 1
        while (close < text.length && !closes(text, close, closers)) close++
        // A remark that goes on in the next paragraph has no closing mark in this one.
        // A quotation inside a remark may end together with it.
        val last = text.solidBefore(close, at + 1, skip = "’”»“")
        val isSaid = when {
            last == null -> false
            close == text.length -> at == first && text[at] != '"' && text[at] != '‘'
            // The title of a book or a word used with irony has no stop inside its marks.
            else -> last in EndsRemark || text.solidBefore(at, 0) == ':' || at == first && stopsOutside(text, close + 1)
        }
        if (isSaid) said += at + 1 to close
        // Without its other half the mark means nothing, and neither will the next one of its kind.
        if (close == text.length && !isSaid) lonely += text[at]
        at = if (close == text.length && !isSaid) at + 1 else close + 1
    }
    return said
}

/** Russian, French and German put the stop behind the closing mark. */
private fun stopsOutside(text: String, after: Int): Boolean =
    text.getOrNull(after) == ',' || text.getOrNull(after) == '.' && text.firstFrom(after + 1) { !it.isWhitespace() } == null

/** The last character before [end] that is not a space, looking no further back than [from]. */
private fun String.solidBefore(end: Int, from: Int, skip: String = ""): Char? {
    var at = end - 1
    while (at >= from) if (this[at].isWhitespace() || this[at] in skip) at-- else return this[at]
    return null
}

private inline fun String.firstFrom(from: Int, wanted: (Char) -> Boolean): Char? {
    for (at in from until length) if (wanted(this[at])) return this[at]
    return null
}

/** A line of a list also begins with a dash, but goes on with a small letter. */
private fun opensRemark(text: String, dash: Int): Boolean {
    val next = text.firstFrom(dash + 1) { !it.isWhitespace() && it !in "«“„\"…¿¡." } ?: return false
    if (text[dash] == '-' && text.getOrNull(dash + 1)?.isWhitespace() != true) return false
    return next.isUpperCase()
}

/** Speech and the words of the author take turns, parted by dashes: "— Да, — сказал он. — Иду". */
private fun remarks(text: String, first: Int): List<Pair<Int, Int>> {
    val said = mutableListOf<Pair<Int, Int>>()
    var open = first + 1
    var speaking = true
    for (at in first + 1 until text.length) {
        if (text[at] !in Dashes) continue
        val spaceBefore = text[at - 1].isWhitespace()
        val after = text.getOrNull(at + 1)
        val spaceAfter = after == null || after.isWhitespace()
        val afterStop = text.solidBefore(at, first + 1)?.let { it in ",.!?…" } == true
        val turns = when {
            spaceBefore && spaceAfter -> afterStop
            // The Spanish way: —Hola —dijo él—. ¿Vienes?
            spaceBefore -> true
            else -> spaceAfter || after in ".,:;"
        }
        if (!turns) continue
        if (speaking) said += open to at
        speaking = !speaking
        open = at + 1
    }
    if (speaking) said += open to text.length
    return said
}

private fun closersFor(text: String, at: Int): String? = when (text[at]) {
    '“' -> "”"
    '„' -> "“”"
    '«' -> "»"
    '»' -> "«"
    '"' -> "\""
    '「' -> "」"
    '『' -> "』"
    // The same sign as an apostrophe closes it, so it has to stand before a word.
    '‘' -> if (text.getOrNull(at - 1)?.isLetterOrDigit() != true && text.getOrNull(at + 1)?.isLetterOrDigit() == true) "’" else null
    else -> null
}

private fun closes(text: String, at: Int, closers: String): Boolean =
    text[at] in closers && (text[at] != '’' || text[at - 1] in EndsRemark && text.getOrNull(at + 1)?.isLetter() != true)

private fun sentencesIn(text: String, from: Int, to: Int): Int {
    var count = 0
    for (at in from until to) {
        val sign = text[at]
        if (sign in "。！？") { count++; continue }
        if (sign !in ".!?…" || at == 0) continue
        // "?!" and "..." end one sentence, and so do marks behind the stop.
        var next = at + 1
        if (text.getOrNull(next)?.let { it in ".!?…" } == true) continue
        while (text.getOrNull(next)?.let { it in "”“»«’\")]" } == true) next++
        if (next < text.length && !text[next].isWhitespace()) continue
        val following = text.firstFrom(next) { it.isLetterOrDigit() }
        if (following?.isLowerCase() == true) continue
        // Initials: J. R. R. Tolkien.
        if (sign == '.' && text[at - 1].isUpperCase() && text.getOrNull(at - 2)?.isLetter() != true) continue
        count++
    }
    return count
}

private const val Dashes = "—–―-"
private const val EndsRemark = ",.!?…—–─。！？"
