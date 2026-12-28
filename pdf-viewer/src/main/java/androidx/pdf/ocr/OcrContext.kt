/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.pdf.ocr

import android.graphics.RectF
import androidx.annotation.RestrictTo
import androidx.pdf.Dimension
import androidx.pdf.ExperimentalPdfApi
import androidx.pdf.PdfRect
import androidx.pdf.selection.model.TextSelection
import androidx.pdf.toPdfRect
import androidx.pdf.toRectF

/** Holds OCR results and the spatial data needed to map touches back to PDF pixels. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@OptIn(ExperimentalPdfApi::class)
public data class OcrContext(
    val ocrResult: OcrResult,
    val pageNum: Int,
    val imageRect: RectF,
    val bitmapSize: Dimension,
)

/** Gets all recognized text in the image in PDF coordinates. */
@OptIn(ExperimentalPdfApi::class)
internal fun OcrContext.getAllText(): TextSelection {
    val ocrAllText = ocrResult.getAllText()
    return TextSelection(ocrAllText.text, mapOcrTextToPdfBounds(ocrAllText))
}

/** Searches for occurrences of the [query] and returns their bounding boxes in PDF coordinates. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@OptIn(ExperimentalPdfApi::class)
public fun OcrContext.search(query: String, ignoreCase: Boolean = true): List<List<RectF>> {
    return ocrResult.getSearchBounds(query, ignoreCase).map { match ->
        match.map { ocrRect -> ocrRect.toPdfRect(pageNum, imageRect, bitmapSize).toRectF() }
    }
}

/** Maps [OcrText] bounds from image coordinates to PDF coordinates. */
@OptIn(ExperimentalPdfApi::class)
private fun OcrContext.mapOcrTextToPdfBounds(ocrText: OcrText): List<PdfRect> {
    return ocrText.bounds.map { it.toPdfRect(pageNum, imageRect, bitmapSize) }
}
