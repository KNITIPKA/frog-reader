package com.example.frogreader.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.ui.reader.noteFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteFaceTest {
    private fun paragraph(text: String) = ContentElement.Paragraph(AnnotatedString(text))

    private fun linked(before: String, link: String, after: String) = ContentElement.Paragraph(
        buildAnnotatedString {
            append(before)
            pushStringAnnotation(LINK_TAG, "ch1.xhtml#back")
            append(link)
            pop()
            append(after)
        },
    )

    private fun check(mark: String?, shown: List<String>, vararg elements: ContentElement) {
        val face = noteFace(elements.toList())
        assertEquals(mark, face.mark)
        assertEquals(
            shown,
            elements.indices.filter { it !in face.hidden }.map { index ->
                val text = when (val element = elements[index]) {
                    is ContentElement.Paragraph -> element.text.text
                    is ContentElement.Heading -> element.text
                    else -> "image"
                }
                face.shown[index]?.let(text::substring) ?: text
            },
        )
    }

    @Test fun `a title that is only a number moves to the heading`() {
        check("3", listOf("The note.", "Its end."), ContentElement.Heading("3", 4), paragraph("The note."), paragraph("Its end."))
        check("12", listOf("The note."), ContentElement.Spacer(), paragraph("[12]"), paragraph("The note."))
        check("*", listOf("The note."), paragraph("*"), paragraph("The note."))
    }

    @Test fun `a clear mark at the start of the text moves to the heading`() {
        check("5", listOf("A note on a line."), paragraph("[5] A note on a line."))
        check("†", listOf("A note."), paragraph("† A note."))
        check("²", listOf("A note."), paragraph("² A note."))
        check("7", listOf("A note."), linked("", "7", ". A note."))
        check("8", listOf("A note."), ContentElement.Paragraph(buildAnnotatedString {
            pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript))
            append("8")
            pop()
            append(" A note.")
        }))
    }

    @Test fun `words and numbers that belong to the note stay in it`() {
        for (text in listOf("1984 was published in 1949.", "5. Mai 1945 in Berlin.", "I agree with the author.", "(see above) A note.", "42")) {
            check(null, listOf(text), paragraph(text))
        }
        check(null, listOf("Translator’s note", "The text."), ContentElement.Heading("Translator’s note", 4), paragraph("The text."))
        assertNull(noteFace(emptyList()).mark)
    }

    @Test fun `the way back to the page is left out`() {
        check("1", listOf("A note."), linked("[1] A note.", " ↩\uFE0E", ""))
        check("1", listOf("A note."), paragraph("1"), paragraph("A note."), linked("", "↑", ""))
        // An arrow that leads nowhere is a part of the text.
        check(null, listOf("Press ←"), paragraph("Press ←"))
    }
}
