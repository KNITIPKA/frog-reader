package com.example.frogreader.reader

import androidx.compose.ui.text.AnnotatedString
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.BookPage
import com.example.frogreader.ui.reader.PagePart
import com.example.frogreader.ui.reader.ReaderItem
import com.example.frogreader.ui.reader.ReaderResumePages
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReaderResumePagesTest {
    @get:Rule val temporary = TemporaryFolder()

    private val items = List(6) { ReaderItem(0, ContentElement.Paragraph(AnnotatedString("Paragraph $it"))) }
    private val pages = items.mapIndexed { index, item ->
        val element = item.element as ContentElement.Paragraph
        BookPage(listOf(PagePart(index, element, element.text, charStart = 0, charEnd = element.text.length)), firstItemIndex = index)
    }
    private fun key(value: Int) = ByteArray(32) { value.toByte() }

    @Test fun `keeps the page with one neighbour on each side`() {
        assertEquals(listOf(2, 3, 4), ReaderResumePages.around(pages, 3).map { it.firstItemIndex })
        assertEquals(listOf(0, 1), ReaderResumePages.around(pages, 0).map { it.firstItemIndex })
        assertEquals(listOf(4, 5), ReaderResumePages.around(pages, 5).map { it.firstItemIndex })
    }

    @Test fun `gives back the same pages for the same layout only`() {
        val file = ReaderResumePages.fileFor(temporary.root, "book")
        assertTrue(ReaderResumePages.save(file, key(1), ReaderResumePages.around(pages, 3)))
        val back = ReaderResumePages.load(file, key(1), items)
        assertNotNull(back)
        assertEquals(listOf(2, 3, 4), back!!.map { it.firstItemIndex })
        assertEquals("Paragraph 3", back[1].parts.single().text!!.text)
        assertNull(ReaderResumePages.load(file, key(2), items))
        assertEquals(listOf("book.resume"), temporary.root.list()!!.toList())
    }

    @Test fun `a damaged or missing file is no page at all`() {
        val file = ReaderResumePages.fileFor(temporary.root, "book")
        assertNull(ReaderResumePages.load(file, key(1), items))
        ReaderResumePages.save(file, key(1), pages.take(3))
        val whole = file.readBytes()
        for (length in listOf(0, 3, 36, 40, whole.size - 5)) {
            file.writeBytes(whole.copyOf(length))
            assertNull(ReaderResumePages.load(file, key(1), items))
        }
    }

    @Test fun `text that is not loaded gives no pages`() {
        val file = File(temporary.root, "book.resume")
        ReaderResumePages.save(file, key(1), pages.subList(3, 6))
        assertNull(ReaderResumePages.load(file, key(1), items.take(2)))
    }
}
