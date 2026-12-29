package com.example.frogreader.reader

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.PublisherBoxStyle
import com.example.frogreader.data.model.PublisherClear
import com.example.frogreader.data.model.PublisherFloatSide
import com.example.frogreader.testfixtures.testWorkspace
import com.example.frogreader.ui.reader.BookPage
import com.example.frogreader.ui.reader.PaginationCache
import com.example.frogreader.ui.reader.PaginationSpec
import com.example.frogreader.ui.reader.ReaderChapterItems
import com.example.frogreader.ui.reader.paginateBook
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Several paragraphs around one figure, on real text measurement. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class FloatRunTest {
    private val measurer = TextMeasurer(
        createFontFamilyResolver(RuntimeEnvironment.getApplication() as Context), Density(2f), LayoutDirection.Ltr, 0,
    )
    private val folder = testWorkspace("float-run")
    private val picture = File(folder.apply { mkdirs() }, "tall.png").also { file ->
        file.outputStream().use { Bitmap.createBitmap(300, 600, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.path

    private fun line(text: String = "Don't you read?") = ContentElement.Paragraph(AnnotatedString(text))
    private val long = line("Up went a handful of soft snow, and the head turned at once. ".repeat(12).trim())

    private fun items(
        after: List<ContentElement>, before: List<ContentElement> = emptyList(), side: PublisherFloatSide = PublisherFloatSide.LEFT,
        spans: List<PublisherBoxSpan> = emptyList(),
    ) = ReaderChapterItems(listOf(Chapter(null, before + ContentElement.Image(picture) + after, publisherBoxes = listOf(
        PublisherBoxSpan("figure", startElement = before.size, endElementExclusive = before.size + 1,
            style = PublisherBoxStyle(widthFrac = .4f, marginRightEm = 1f, marginLeftEm = 1f), floatSide = side),
    ) + spans)))

    private fun spec(settings: ReaderSettings = ReaderSettings(bookStyles = true), height: Int = 1000) =
        PaginationSpec(contentWidthPx = 700, contentHeightPx = height, density = Density(2f), settings = settings, fontSize = 18f)

    private fun beside(pages: List<BookPage>) = pages.flatMap { it.parts }.filter { it.sideBox != null }

    @Test
    fun `short paragraphs fill the side of a figure one after another`() = runTest {
        for (side in PublisherFloatSide.entries) {
            val parts = beside(paginateBook(items(List(20) { line() }, side = side), measurer, spec()))
            assertTrue("${parts.size} paragraphs", parts.size > 3)
            assertEquals((1..parts.size).toList(), parts.map { it.itemIndex })
            // The parts of the figure follow each other without a gap or an overlap.
            parts.zipWithNext { above, below ->
                val (upper, lower) = above.sideBox!! to below.sideBox!!
                assertEquals(upper.slice!!.passedPx + upper.compositeHeightPx + upper.slice!!.belowPx, lower.slice!!.passedPx - lower.slice!!.abovePx)
            }
            val last = parts.last().sideBox!!
            assertTrue("the figure is whole", last.slice!!.passedPx + last.compositeHeightPx + last.slice!!.belowPx >= last.boxHeightPx)
        }
    }

    @Test
    fun `a long paragraph goes on below the figure and loses nothing`() = runTest {
        val elements = listOf(line(), long, line())
        val pages = paginateBook(items(elements), measurer, spec())
        val split = pages.flatMap { it.parts }.filter { it.itemIndex == 2 }
        assertNotNull(split.first().sideBox)
        assertNull(split[1].sideBox)
        assertEquals(long.text.text.filterNot(Char::isWhitespace), split.joinToString("") { it.text!!.text }.filterNot(Char::isWhitespace))
        assertNull("what is below stands alone", pages.flatMap { it.parts }.last { it.itemIndex == 3 }.sideBox)
    }

    @Test
    fun `a figure and all beside it stay on one page`() = runTest {
        for (lines in 0..14) {
            val pages = paginateBook(items(List(12) { line() }, before = List(lines) { line() }), measurer, spec())
            assertEquals("after $lines lines", 1, pages.count { page -> page.parts.any { it.sideBox != null } })
        }
    }

    @Test
    fun `a figure too high for the page is not beside anything`() = runTest {
        assertTrue(beside(paginateBook(items(List(12) { line() }), measurer, spec(height = 400))).isEmpty())
    }

    @Test
    fun `a heading, a cleared paragraph and the end of the container stop it`() = runTest {
        val heading = ContentElement.Heading("Next", 2)
        assertEquals(listOf(1, 2), beside(paginateBook(items(listOf(line(), line(), heading, line())), measurer, spec())).map { it.itemIndex })
        val clear = PublisherBoxSpan("clear", startElement = 2, endElementExclusive = 3, clear = PublisherClear.BOTH)
        assertEquals(listOf(1), beside(paginateBook(items(List(4) { line() }, spans = listOf(clear)), measurer, spec())).map { it.itemIndex })
    }

    @Test
    fun `pages restored from disk are the same`() = runTest {
        val items = items(listOf(line(), line(), long, line()))
        val pages = paginateBook(items, measurer, spec())
        val file = File(folder, "pages.json")
        PaginationCache.save(file, "key", items, pages)
        val restored = PaginationCache.load(file, "key", items)!!
        fun picture(pages: List<BookPage>) = pages.map { page -> page.parts.map { part ->
            listOf(part.itemIndex, part.charStart, part.charEnd) + part.sideBox?.run { listOf(slice, compositeHeightPx, besideWidthPx, besideHeightPx, publisherFloat) }.orEmpty()
        } }
        assertEquals(picture(pages), picture(restored))
    }
}
