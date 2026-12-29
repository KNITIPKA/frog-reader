@file:Suppress("RestrictedApi")

package com.example.frogreader.reader.pdf

import androidx.pdf.PdfDocument
import androidx.pdf.PdfFeature
import androidx.pdf.selection.text.PageGlyphs
import androidx.pdf.selection.text.TextSpan
import com.example.frogreader.data.pdf.compat.*
import com.example.frogreader.ui.reader.pdf.ReaderPdfDocument
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

class ReaderPdfDocumentTest {
    private class TextBackend : PdfTextBackend {
        override val pageCount = 2
        var closed = 0
        var error: Exception? = null
        override var isConnected = true
        val glyphRequests = mutableListOf<List<Int>>()
        var searchRequest: List<Any>? = null
        override suspend fun pageSizes(): IntArray = intArrayOf(612, 792, 612, 792)
        override suspend fun pageContent(page: Int, width: Int, height: Int): PdfTextPageData {
            error?.let { throw it }
            return PdfTextPageData("Café", emptyList())
        }
        override suspend fun glyphs(page: Int, width: Int, height: Int): PageGlyphs {
            glyphRequests += listOf(page, width, height)
            error?.let { throw it }
            val word = if (page == 0) "Café" else ""
            return PageGlyphs(width.toFloat(), height.toFloat(), word.map { it.code }.toIntArray(), ByteArray(word.length),
                FloatArray(word.length * 4) { listOf(50f + it / 4 * 6, 100f, 56f + it / 4 * 6, 112f)[it % 4] })
        }
        override suspend fun search(page: Int, width: Int, height: Int, query: String): List<PdfTextMatchData> {
            error?.let { throw it }
            searchRequest = listOf(page, width, height, query)
            return emptyList()
        }
        override fun close() { closed++; error?.let { throw it } }
    }

    private suspend fun renderer() = mock(PdfDocument::class.java).also {
        whenever(it.pageCount).thenReturn(2)
        whenever(it.getPageInfo(any())).thenAnswer { call ->
            PdfDocument.PageInfo(call.getArgument(0), height = 800, width = 600)
        }
    }

    private fun document(renderer: PdfDocument, text: PdfTextBackend) = ReaderPdfDocument(renderer, systemText = false, text) { error("Already connected") }

    @Test fun `compatibility advertises only the text operations that it supplies`() = runTest {
        val renderer = renderer()
        whenever(renderer.isFeatureSupported(PdfFeature.LINKS)).thenReturn(true)
        val document = document(renderer, TextBackend())
        assertTrue(document.isFeatureSupported(PdfFeature.TEXT_SELECTION))
        assertTrue(document.isFeatureSupported(PdfFeature.SEARCH))
        assertTrue(document.isFeatureSupported(PdfFeature.TEXT_EXTRACTION))
        assertTrue(document.isFeatureSupported(PdfFeature.LINKS))
        assertFalse(document.isFeatureSupported(PdfFeature.ANNOTATIONS))
        document.close()
        assertFalse(document.isFeatureSupported(PdfFeature.SEARCH))
    }

    @Test fun `letters are read once per page in the size of the drawn page`() = runTest {
        val text = TextBackend()
        val document = document(renderer(), text)
        val page = document.pageText(0)!!
        assertEquals("Café", page.text(TextSpan(0, page.length)))
        assertSame(page, document.pageText(0))
        assertNull("A scan has no text", document.pageText(1))
        assertNull(document.pageText(1))
        assertEquals(listOf(listOf(0, 600, 800), listOf(1, 600, 800)), text.glyphRequests)
    }

    @Test fun `the system answers search where it can while letters still come from the worker`() = runTest {
        val renderer = renderer()
        val text = TextBackend()
        val document = ReaderPdfDocument(renderer, systemText = true) { text }
        document.searchDocument("Café", 0..1)
        document.getPageContent(0)
        verify(renderer).searchDocument("Café", 0..1)
        verify(renderer).getPageContent(0)
        assertNull(text.searchRequest)
        assertNotNull(document.pageText(0))
    }

    @Test fun `a worker that Android ended is started again`() = runTest {
        val gone = TextBackend().apply { error = IOException("Worker died"); isConnected = false }
        val fresh = TextBackend()
        val document = ReaderPdfDocument(renderer(), systemText = false, gone) { fresh }
        assertNotNull(document.pageText(0))
        assertEquals(1, gone.closed)
        document.close()
        assertEquals(1, fresh.closed)
    }

    @Test fun `text operations use actual renderer dimensions for rotated page coordinates`() = runTest {
        val text = TextBackend()
        val document = document(renderer(), text)
        document.searchDocument("Café", 1..1)
        assertEquals(listOf(1, 600, 800, "Café"), text.searchRequest)
        val content = document.getPageContent(0)!!
        assertEquals("Café", content.textContents.single().text)
        assertTrue(content.imageContents.isEmpty())
    }

    @Test fun `a failed read is told apart from an empty page and is tried again`() = runTest {
        val text = TextBackend().apply { error = IOException("Broken page") }
        val document = document(renderer(), text)
        assertTrue(runCatching { document.pageText(0) }.exceptionOrNull() is IOException)
        val failure = async(start = CoroutineStart.UNDISPATCHED) { document.selectionFailures.first() }
        document.onTextUnavailable()
        failure.await()
        assertNull(document.getPageContent(0))
        assertTrue(runCatching { document.searchDocument("text", 0..0) }.exceptionOrNull() is IOException)
        text.error = null
        assertNotNull(document.pageText(0))
    }

    @Test fun `cancellation is propagated instead of becoming a selection or accessibility failure`() = runTest {
        val text = TextBackend().apply { error = CancellationException("Reader left") }
        val document = document(renderer(), text)
        assertTrue(runCatching { document.pageText(0) }.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { document.getPageContent(0) }.exceptionOrNull() is CancellationException)
    }

    @Test fun `close releases both engines exactly once even if the text worker throws`() = runTest {
        val renderer = renderer()
        val text = TextBackend().apply { error = IOException("Worker died") }
        val document = document(renderer, text)
        assertTrue(runCatching { document.close() }.exceptionOrNull() is IOException)
        document.close()
        assertEquals(1, text.closed)
        verify(renderer, times(1)).close()
    }

    @Test fun `different page counts cannot create mismatched text anchors`() = runTest {
        val renderer = renderer()
        whenever(renderer.pageCount).thenReturn(3)
        val text = TextBackend()
        val document = ReaderPdfDocument(renderer, systemText = true) { text }
        assertTrue(runCatching { document.pageText(0) }.exceptionOrNull() is IOException)
        assertEquals(1, text.closed)
    }
}
