package com.example.frogreader.data.pdf.compat

import androidx.annotation.Keep

/** Reads all characters of a page at once from the already loaded PDFium, inside the text worker. */
@Keep
internal object PdfiumTextNative {
    init { System.loadLibrary("frog_pdf_annotations") }

    /** Numbers in the result for each character: code, 1 when it is not drawn, left, top, right, bottom. */
    const val FIELDS = 6

    @JvmStatic external fun readCharacters(pagePointer: Long, width: Int, height: Int, limit: Int): FloatArray
}
