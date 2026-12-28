package com.example.frogreader.reader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.PaginationSpec
import com.example.frogreader.ui.reader.ReaderChapterItems
import com.example.frogreader.ui.reader.ReaderMetrics
import com.example.frogreader.ui.reader.continuation
import com.example.frogreader.ui.reader.fittingTitle
import com.example.frogreader.ui.reader.justifyLastLine
import com.example.frogreader.ui.reader.linesUpTo
import com.example.frogreader.ui.reader.measureReader
import com.example.frogreader.ui.reader.paginateBook
import com.example.frogreader.ui.reader.PublisherBoxGeometry
import com.example.frogreader.ui.reader.selection.TextGeometry
import com.example.frogreader.ui.reader.withPublisherHangingIndent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pauses, new parts of a book and the last line of a page, on real text measurement. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class BookPausesPaginationTest {
    private val density = Density(2f)
    private val measurer = TextMeasurer(
        createFontFamilyResolver(RuntimeEnvironment.getApplication() as Context), density, LayoutDirection.Ltr, 0,
    )

    private fun paragraph(block: BlockStyle? = null) = ContentElement.Paragraph(AnnotatedString("A line of text."), block = block)

    private suspend fun pages(elements: List<ContentElement>, settings: ReaderSettings = ReaderSettings()) = paginateBook(
        ReaderChapterItems(listOf(Chapter(null, elements))), measurer,
        PaginationSpec(contentWidthPx = 700, contentHeightPx = 1000, density = density, settings = settings, fontSize = 18f),
    ).map { page -> page.parts.map { it.itemIndex } }

    @Test
    fun `a pause takes room on a page and none at its top`() = runTest {
        val plain = pages(List(60) { paragraph() })
        val first = plain.first().size
        val inside = pages(List(60) { paragraph(BlockStyle(blankLinesBefore = 2f).takeIf { _ -> it == 1 }) })
        assertTrue("the pause pushes text to the next page", inside.first().size < first)
        val atTop = pages(List(60) { paragraph(BlockStyle(blankLinesBefore = 2f).takeIf { _ -> it == first }) })
        assertEquals(plain, atTop)
    }

    @Test
    fun `a new file of the book starts a page when chapters do`() = runTest {
        val elements = List(6) { paragraph(BlockStyle(startsFile = true).takeIf { _ -> it == 3 }) }
        assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4, 5)), pages(elements, ReaderSettings(startChaptersOnNewPage = true)))
        assertEquals(1, pages(elements, ReaderSettings(startChaptersOnNewPage = false)).size)
    }

    private fun measure(align: TextAlign, width: Int = 600) = { text: AnnotatedString ->
        measurer.measure(text, TextStyle(fontSize = 18.sp, textAlign = align), constraints = Constraints.fixedWidth(width))
    }

    @Test
    fun `the last line reaches the edge without moving a single break`() {
        val words = "It was a bright cold day in the city and all the clocks were striking when a stranger came along the road".split(' ')
        var filled = 0
        for (count in 8..words.size) {
            val text = AnnotatedString(words.take(count).joinToString(" ") + " ")
            val measure = measure(TextAlign.Justify)
            val before = measure(text)
            val result = justifyLastLine(text, density, measure)
            assertEquals(text.text, result.text)
            val after = measure(result)
            assertEquals(before.lineCount, after.lineCount)
            for (line in 0 until before.lineCount) assertEquals(before.getLineStart(line), after.getLineStart(line))
            if (result === text) continue
            filled++
            // The last letter is at the edge, the space behind it is not counted.
            val edge = TextGeometry(after).box(text.length - 2).right
            assertTrue("the edge is at $edge", edge in 598f..600f)
        }
        assertTrue("$filled lines were filled", filled >= 4)
    }

    @Test
    fun `ragged text stays as it is`() {
        val text = AnnotatedString("It was a bright cold day in the city and all the clocks were striking")
        assertSame(text, justifyLastLine(text, density, measure(TextAlign.Start)))
    }

    private val prose = ("By the bye, are you really serious in meditating a dance in the country? It would be better to consult " +
        "the wishes of the present party before anybody determines on it, for there are some among them to whom extraordinary " +
        "entertainments would be rather a punishment than a pleasure, however comfortably the evening may have been arranged. ").repeat(6).trim()

    @Test
    fun `a paragraph goes over the page as if it was not cut`() = runTest {
        var cuts = 0
        for (width in 500..900 step 40) {
            val spec = PaginationSpec(contentWidthPx = width, contentHeightPx = 460, density = density,
                settings = ReaderSettings(justify = true, hyphenation = true), fontSize = 18f, language = "en")
            val element = ContentElement.Paragraph(AnnotatedString(prose))
            val parts = paginateBook(ReaderChapterItems(listOf(Chapter(null, listOf(element)))), measurer, spec).flatMap { it.parts }
            assertEquals(prose.filterNot(Char::isWhitespace), parts.joinToString("") { it.text!!.text }.filterNot(Char::isWhitespace))
            for (part in parts.dropLast(1)) {
                val piece = part.text!!
                val rest = element.text.continuation(part.charStart, part.charStart + piece.length)!!
                val style = ReaderMetrics.textStyle(element, spec.settings, 18f, part.isParagraphStart, emptyMap(), "en")
                val whole = measurer.measure(piece + rest, style, constraints = Constraints.fixedWidth(width))
                // Only a divided word is taken to the next page as a whole.
                val lines = whole.linesUpTo(piece.length) ?: continue
                cuts++
                val drawn = measurer.measure(piece + rest, style, constraints = Constraints.fixedWidth(width), maxLines = lines)
                assertEquals(piece.length, drawn.getLineEnd(lines - 1))
                assertTrue("fits the page", drawn.size.height <= 460)
                val end = TextGeometry(drawn).box(piece.trimEnd().length - 1).right
                assertTrue("full to the edge: $end of $width", end in width - 1f..width + 1f)
            }
        }
        assertTrue("$cuts cuts at a line's end", cuts >= 15)
    }

    @Test
    fun `a hanging indent leaves no line wider than the column`() {
        val text = "Other information and formats: www.gutenberg.org/ebooks/1342"
        val style = TextStyle(fontSize = 18.sp, lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto, localeList = LocaleList("en"))
        val geometry = PublisherBoxGeometry.empty(700).copy(hangingIndentPx = 144)
        for (width in 400..800 step 10) {
            val layout = measurer.measure(text, style.withPublisherHangingIndent(geometry, density), constraints = Constraints.fixedWidth(width))
            for (line in 0 until layout.lineCount) assertTrue("$width, line $line", layout.getLineRight(line) <= width + 1f)
        }
    }

    @Test
    fun `a line with larger text is taller and the others are not`() {
        val style = TextStyle(fontSize = 18.sp, lineHeight = 27.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
        fun heights(vararg sizes: Float): List<Float> {
            val text = AnnotatedString.Builder("by\n").apply {
                val start = length
                append("The Author\nof the book")
                sizes.forEach { addStyle(SpanStyle(fontSize = it.em), start, start + 10) }
            }.toAnnotatedString()
            val layout = measurer.measureReader(text, style, density = density)
            return List(3) { layout.getLineBottom(it) - layout.getLineTop(it) }
        }
        assertEquals(1, heights(1.1f).distinct().size)
        val (before, large, after) = heights(1.4f, 1.4f)
        assertEquals(before, after)
        assertTrue("$large is taller than $before", large > before * 1.2f)
    }

    @Test
    fun `a title with a word wider than the column gets smaller and keeps the word whole`() {
        val style = TextStyle(fontSize = 54.sp, lineHeight = 81.sp)
        fun fitted(title: String) = style.fittingTitle(
            ContentElement.Heading(AnnotatedString(title), 1), 500, measurer, density, emptyMap(), true,
        )
        val title = "The Metamorphosis"
        assertTrue(measurer.measure(title, style, constraints = Constraints(maxWidth = 500)).lineCount > 2)
        val small = fitted(title)
        assertTrue(small.fontSize < style.fontSize)
        assertEquals(1.5f, small.lineHeight.value / small.fontSize.value, .001f)
        assertEquals(2, measurer.measure(title, small, constraints = Constraints(maxWidth = 500)).lineCount)
        assertSame(style, fitted("A Few Short Words"))
    }
}
