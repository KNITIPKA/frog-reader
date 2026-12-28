package com.example.frogreader.data

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.BlockAlign
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.INLINE_FONT_FAMILY_TAG
import com.example.frogreader.data.model.PublisherBoxStyle
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.data.model.publisherStyleOf
import com.example.frogreader.ui.reader.PaginationSpec
import com.example.frogreader.ui.reader.ReaderItem
import com.example.frogreader.ui.reader.ReaderMetrics
import com.example.frogreader.ui.reader.ReaderPublisherBox
import com.example.frogreader.ui.reader.ReaderPublisherEdits
import com.example.frogreader.ui.reader.ReplacedBookFonts
import com.example.frogreader.ui.reader.bookParagraphSpacing
import com.example.frogreader.ui.reader.marginSteps
import com.example.frogreader.ui.reader.readerPanelPeek
import com.example.frogreader.ui.reader.readerTypographyPlan
import com.example.frogreader.ui.reader.under
import com.example.frogreader.ui.reader.withMarginStep
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `changing the gap keeps the style of the book and starts from its value`() {
        var settings = ReaderSettings(bookStyles = true, justify = true, lineHeight = 1.4f)
        val style = PublisherStyle(justify = false, lineHeight = 1.7f, dropCaps = true)
        val edits = ReaderPublisherEdits(style, bookParagraphs = 6) { settings = it(settings) }
        repeat(2) { edits.update(BookChoice.PARAGRAPH_SPACING, dictated = true) { it.copy(paragraphSpacing = it.paragraphSpacing - 1) } }
        assertTrue(settings.bookStyles)
        assertEquals(4, settings.paragraphSpacing)
        assertEquals(setOf(BookChoice.PARAGRAPH_SPACING), settings.changedBookChoices)
        val shown = style.under(settings)!!
        assertEquals(1.7f, shown.lineHeight)
        assertEquals(false, shown.justify)
        edits.update(BookChoice.JUSTIFY, dictated = true) { it.copy(justify = true) }
        assertNull(style.under(settings)!!.justify)
        assertTrue(style.under(settings)!!.dropCaps)
        assertEquals("the whole style of the book comes back", emptySet<BookChoice>(), settings.withBookStyles(true).changedBookChoices)
        assertEquals(settings, Json.decodeFromString<ReaderSettings>(Json.encodeToString(ReaderSettings.serializer(), settings)))
    }

    @Test
    fun `the changed gap moves running text and leaves the pauses of the book`() {
        fun box(top: Float, bottom: Float, style: PublisherBoxStyle = PublisherBoxStyle(marginTopEm = top, marginBottomEm = bottom)) =
            listOf(ReaderPublisherBox("b", null, style, floatSide = null, startsAtElement = true, endsAtElement = true))
        fun text(align: BlockAlign? = null) = ContentElement.Paragraph(
            AnnotatedString("Text"), block = BlockStyle(align = align, spaceBeforeSpecified = true, spaceAfterSpecified = true),
        )
        val book = ReaderSettings(paragraphSpacing = 5)
        val own = book.copy(changedBookChoices = setOf(BookChoice.PARAGRAPH_SPACING))
        fun margins(settings: ReaderSettings, element: ContentElement, boxes: List<ReaderPublisherBox>) =
            ReaderMetrics.publisherBoxes(boxes, element, settings).single().style.let { it.marginTopEm + it.marginBottomEm }
        assertEquals(0f, gap(book, text()), 0f)
        assertEquals(15f, gap(own, text()), 0f)
        val verse = ContentElement.Paragraph(AnnotatedString("Verse"), block = BlockStyle(
            firstLineIndentEm = -3f, spaceBeforeSpecified = true, spaceAfterSpecified = true,
        ))
        assertEquals(0f, gap(own, verse), 0f)
        assertEquals(1f, margins(book, text(), box(.5f, .5f)), 0f)
        assertEquals(0f, margins(own, text(), box(.5f, .5f)), 0f)
        assertEquals("a pause", 3f, margins(own, text(), box(3f, 0f)), 0f)
        assertEquals("a title", 1f, margins(own, text(BlockAlign.CENTER), box(.5f, .5f)), 0f)
        assertEquals("a colored block", 1f, margins(own, text(), box(0f, 0f, PublisherBoxStyle(
            marginTopEm = .5f, marginBottomEm = .5f, backgroundColorArgb = 0xFFDDDDEE.toInt(),
        ))), 0f)
    }

    @Test
    fun `line height, alignment, hyphens and the font are taken back one by one`() {
        val element = ContentElement.Paragraph(AnnotatedString("Text"), block = BlockStyle(
            align = BlockAlign.JUSTIFY, lineHeightMult = 2f, hyphens = true, fontFamily = "serif",
        ))
        val book = ReaderSettings(lineHeight = 1.3f, justify = false, hyphenation = false, font = ReaderFont.SANS)
        fun style(vararg own: BookChoice) = ReaderMetrics.textStyle(element, book.copy(changedBookChoices = own.toSet()), 10f)
        val whole = style()
        assertEquals(20f, whole.lineHeight.value, 0f)
        assertEquals(whole.copy(lineHeight = 13.sp), style(BookChoice.LINE_HEIGHT))
        assertEquals(whole.copy(textAlign = TextAlign.Start), style(BookChoice.JUSTIFY))
        assertEquals(whole.copy(hyphens = Hyphens.None), style(BookChoice.HYPHENATION))
        val font = style(BookChoice.FONT)
        assertNotEquals(whole.fontFamily, font.fontFamily)
        assertEquals(whole.copy(fontFamily = font.fontFamily), font)
    }

    @Test
    fun `a chosen font replaces the one the book gives to pieces of its text`() {
        fun piece(family: String) = buildAnnotatedString {
            pushStringAnnotation(INLINE_FONT_FAMILY_TAG, family)
            append("Text")
            pop()
        }
        fun drawn(family: String, body: String, vararg own: BookChoice): FontFamily? {
            val settings = ReaderSettings(font = ReaderFont.SANS, changedBookChoices = own.toSet())
            val element = ContentElement.Paragraph(piece(family), block = BlockStyle(fontFamily = family))
            val fonts = if (settings.followsBook(BookChoice.FONT)) emptyMap<String, FontFamily>() else ReplacedBookFonts(body)
            val style = ReaderMetrics.textStyle(element, settings, 20f, bookFonts = fonts)
            val plan = readerTypographyPlan(element.text, style, Density(2f), publisherStyles = true, bookFonts = fonts)
            return plan.text.spanStyles.mapNotNull { it.item.fontFamily }.lastOrNull() ?: plan.style.fontFamily
        }
        val chosen = drawn("blackmoor let", "blackmoor let", BookChoice.FONT)
        for (family in listOf("times new roman", "serif", "sans-serif", "arial")) {
            // The chosen Sans is also what "any sans-serif" means.
            if (family != "sans-serif") assertNotEquals(family, chosen, drawn(family, family))
            assertEquals(family, chosen, drawn(family, family, BookChoice.FONT))
        }
        // Code and handwriting inside other text stay what they are, but not a whole book set in them.
        for (family in listOf("monospace", "courier new", "cursive")) {
            assertNotEquals(family, chosen, drawn(family, "times new roman", BookChoice.FONT))
            assertEquals(family, chosen, drawn(family, family, BookChoice.FONT))
        }
    }

    @Test
    fun `the font of a book that the app draws with its own is named and can be replaced`() {
        fun style(family: String) = publisherStyleOf(BookContent(listOf(Chapter(null, listOf(
            ContentElement.Paragraph(AnnotatedString("Text"), block = BlockStyle(fontFamily = family)),
        )))))
        assertEquals("Times New Roman", style("times new roman")?.fontName)
        assertEquals("Arial", style("helvetica")?.fontName)
        assertNull(style("blackmoor let")?.fontName)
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
