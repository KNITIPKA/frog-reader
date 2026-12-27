package com.example.frogreader.data

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.ui.reader.PaginationSpec
import com.example.frogreader.ui.reader.ReaderItem
import com.example.frogreader.ui.reader.ReaderMetrics
import com.example.frogreader.ui.reader.ReaderPublisherEdits
import com.example.frogreader.ui.reader.bookParagraphSpacing
import com.example.frogreader.ui.reader.marginSteps
import com.example.frogreader.ui.reader.readerPanelPeek
import com.example.frogreader.ui.reader.withMarginStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ReaderParagraphSpacingTest {
    private val paragraph = ContentElement.Paragraph(AnnotatedString("Text"))

    private fun gap(settings: ReaderSettings, element: ContentElement = paragraph): Float {
        val (top, bottom) = ReaderMetrics.verticalPaddings(element, 20f, settings)
        return top.value + bottom.value
    }

    @Test
    fun `books saved before the setting keep the gap they had`() {
        val old = Json.decodeFromString<ReaderSettings>("""{"lineHeight":1.5}""")
        assertEquals(ReaderSettings.DEFAULT_PARAGRAPH_SPACING, old.paragraphSpacing)
        assertEquals(6f, gap(old), 0f)
    }

    @Test
    fun `every step moves paragraphs apart by the same amount and stray values are held`() {
        for (step in 0..ReaderSettings.MAX_PARAGRAPH_SPACING) assertEquals(step * 3f, gap(ReaderSettings(paragraphSpacing = step)), 0f)
        assertEquals(0f, gap(ReaderSettings(paragraphSpacing = -5)), 0f)
        assertEquals(24f, gap(ReaderSettings(paragraphSpacing = 900)), 0f)
        val saved = ReaderSettings(paragraphSpacing = 7)
        assertEquals(saved, Json.decodeFromString<ReaderSettings>(Json.encodeToString(ReaderSettings.serializer(), saved)))
    }

    @Test
    fun `headings keep their own space`() {
        val heading = ContentElement.Heading("Chapter", 1)
        assertEquals(gap(ReaderSettings(paragraphSpacing = 0), heading), gap(ReaderSettings(paragraphSpacing = 8), heading), 0f)
    }

    @Test
    fun `pages are measured anew for another gap and kept for the usual one`() {
        fun key(settings: ReaderSettings) = PaginationSpec(
            contentWidthPx = 800, contentHeightPx = 1_200, density = Density(2f), fontSize = 18f, settings = settings,
        ).key
        assertNotEquals(key(ReaderSettings()), key(ReaderSettings(paragraphSpacing = 5)))
        assertFalse("saved page counts of every book stay valid", key(ReaderSettings()).contains("paragraphGap"))
    }

    @Test
    fun `the gap of the book is shown in our steps`() {
        fun item(before: Float, after: Float) = ReaderItem(
            0, ContentElement.Paragraph(AnnotatedString("Text"), block = BlockStyle(
                spaceBeforeEm = before, spaceAfterEm = after, spaceBeforeSpecified = true, spaceAfterSpecified = true,
            )),
        )
        assertEquals(0, bookParagraphSpacing(List(30) { item(0f, 0f) }, 10, 18f))
        assertEquals(6, bookParagraphSpacing(List(30) { item(0f, 1f) }, 10, 18f))
        assertNull("the book leaves it to the reader", bookParagraphSpacing(List(30) { ReaderItem(0, paragraph) }, 10, 18f))
        assertNull(bookParagraphSpacing(emptyList(), 0, 18f))
    }

    @Test
    fun `changing the gap steps out of the style of the book and keeps the rest of it`() {
        var settings = ReaderSettings(bookStyles = true, justify = true, lineHeight = 1.4f)
        val edits = ReaderPublisherEdits(
            PublisherStyle(justify = false, lineHeight = 1.7f), bookParagraphs = 6, File("."), CoroutineScope(Dispatchers.Unconfined),
            arrayOfNulls(1),
        ) { settings = it(settings) }
        repeat(2) { edits.update(dictated = true) { it.copy(paragraphSpacing = it.paragraphSpacing - 1) } }
        assertFalse(settings.bookStyles)
        assertEquals(4, settings.paragraphSpacing)
        assertEquals(1.7f, settings.lineHeight, 0f)
        assertFalse(settings.justify)
    }

    @Test
    fun `every press of the margins changes the number by one`() {
        for (saved in listOf(34, 14, 20, 10, 17)) {
            val settings = ReaderSettings(pageMarginDp = saved)
            assertEquals(settings.marginSteps() + 1, settings.withMarginStep(1).marginSteps())
            assertEquals(settings.marginSteps() - 1, settings.withMarginStep(-1).marginSteps())
        }
        assertEquals(0, ReaderSettings(pageMarginDp = 2).withMarginStep(-1).sideMarginDp)
        assertEquals(ReaderSettings.MAX_SIDE_MARGIN_DP, ReaderSettings(pageMarginDp = 47).withMarginStep(1).sideMarginDp)
    }

    @Test
    fun `a short screen opens the panel to the last whole row`() {
        val rows = listOf(74, 134, 194, 290, 386)
        assertEquals(396f, readerPanelPeek(rows, room = 500f, gap = 10f, least = 140f, estimate = 400f), 0f)
        assertEquals(290f, readerPanelPeek(rows, room = 300f, gap = 10f, least = 140f, estimate = 400f), 0f)
        assertEquals(140f, readerPanelPeek(rows, room = 100f, gap = 10f, least = 140f, estimate = 400f), 0f)
        assertEquals(300f, readerPanelPeek(emptyList(), room = 300f, gap = 10f, least = 140f, estimate = 400f), 0f)
    }
}
