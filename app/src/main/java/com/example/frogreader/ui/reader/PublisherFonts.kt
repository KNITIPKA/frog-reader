package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import com.example.frogreader.data.model.INLINE_FONT_FAMILY_TAG
import com.example.frogreader.ui.theme.LiberationMonoFamily
import com.example.frogreader.ui.theme.bundledFontFamilyForCss
import com.example.frogreader.ui.theme.genericFontFamilyForCss

/**
 * What is left of the fonts of the book when the reader has chosen another one over them: its fonts for code
 * ([codeFonts]), and of the families it names only handwriting and code, unless the running text itself is set
 * in one of these.
 */
internal class ReplacedBookFonts(
    private val bodyFamily: String?,
    private val codeFonts: Map<String, FontFamily> = emptyMap(),
) : Map<String, FontFamily> by codeFonts {
    fun keeps(name: String): Boolean = name != bodyFamily &&
        (name in codeFonts || name == "cursive" || name == "monospace" || bundledFontFamilyForCss(name) === LiberationMonoFamily)

    override fun equals(other: Any?): Boolean =
        other is ReplacedBookFonts && other.bodyFamily == bodyFamily && other.codeFonts == codeFonts

    override fun hashCode(): Int = 31 * bodyFamily.hashCode() + codeFonts.hashCode()
}

/** Whether the book still decides the font where it asks for the family [name]. */
internal fun Map<String, FontFamily>.decide(name: String): Boolean = this !is ReplacedBookFonts || keeps(name)

/** Resolve authored inline faces for the current measurement/drawing settings. */
internal fun AnnotatedString.withBookFonts(
    bookFonts: Map<String, FontFamily>,
    enabled: Boolean = true,
): AnnotatedString {
    if (!enabled || length == 0 || !hasStringAnnotations(INLINE_FONT_FAMILY_TAG, 0, length)) return this
    val marks = getStringAnnotations(INLINE_FONT_FAMILY_TAG, 0, length)
    if (marks.isEmpty()) return this
    val resolved = marks.mapNotNull { mark ->
        if (!bookFonts.decide(mark.item)) null
        else publisherFamilyForCss(mark.item, bookFonts, text, mark.start, mark.end)?.let { mark to it }
    }
    if (resolved.isEmpty()) return this
    return AnnotatedString.Builder(this).apply {
        resolved.forEach { (mark, family) ->
            addStyle(SpanStyle(fontFamily = family), mark.start, mark.end)
        }
    }.toAnnotatedString()
}

/** The same choice as for a whole block, with the letters themselves to go by. */
private fun publisherFamilyForCss(
    name: String,
    bookFonts: Map<String, FontFamily>,
    text: String,
    start: Int,
    end: Int,
): FontFamily? {
    (bookFonts[name] ?: bundledFontFamilyForCss(name))?.let { return it }
    var latin = 0
    var european = 0
    var other = 0
    if (name != "monospace") for (index in start until end) {
        val char = text[index]
        when {
            !char.isLetter() -> Unit
            char < '\u0370' || char in '\u1E00'..'\u1EFF' -> latin++
            char < '\u0530' || char in '\u1F00'..'\u1FFF' -> european++
            else -> other++
        }
    }
    return genericFontFamilyForCss(name, ownLetters = other <= latin + european, latin = european + other <= latin)
}
