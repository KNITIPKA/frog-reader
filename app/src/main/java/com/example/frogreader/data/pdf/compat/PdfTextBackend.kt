package com.example.frogreader.data.pdf.compat

import androidx.pdf.selection.text.PageGlyphs
import java.io.Closeable

/** Text-layer operations only. Implementations keep native parsing outside the application process. */
internal interface PdfTextBackend : Closeable {
    val pageCount: Int

    /** False once the process behind it is gone; it does not come back. */
    val isConnected: Boolean
    suspend fun pageContent(page: Int, width: Int, height: Int): PdfTextPageData
    /** Every character of a page with its box, in points of a page of this size. */
    suspend fun glyphs(page: Int, width: Int, height: Int): PageGlyphs
    suspend fun search(page: Int, width: Int, height: Int, query: String): List<PdfTextMatchData>
}
