/*
 * Copyright 2025 The Android Open Source Project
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

package androidx.pdf.selection

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff.Mode
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.pdf.PdfRect
import androidx.pdf.R
import androidx.pdf.view.PdfPageColorStyle

/** Draws the selection on a page: the marked text and the two handles. */
internal class SelectionRenderer(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private var darkPageMode = false

    private val lightTextPaint = Paint().apply {
        xfermode = PorterDuffXfermode(Mode.MULTIPLY)
        setARGB(255, 160, 215, 255)
        isAntiAlias = true
    }
    private val darkTextPaint = Paint().apply {
        xfermode = PorterDuffXfermode(Mode.SCREEN)
        color = PdfPageColorStyle.DEFAULT_DARK_SELECTION_COLOR
        isAntiAlias = true
    }
    private val handlePaint = Paint().apply {
        color = context.getColor(R.color.pdf_viewer_selection_handles)
        isAntiAlias = true
    }
    private val path = Path()

    internal fun setColorStyle(style: PdfPageColorStyle) {
        darkPageMode = style.invert
        darkTextPaint.color = style.selectionColor
        handlePaint.color =
            if (style.invert) style.selectionHandleColor else context.getColor(R.color.pdf_viewer_selection_handles)
    }

    /** The canvas is scaled by [zoom]; [page] is where the page lies on it. */
    fun drawSelectionOnPage(model: SelectionModel, pageNum: Int, canvas: Canvas, page: RectF, zoom: Float, withHandles: Boolean) {
        model.pages[pageNum]?.bounds?.let { drawText(it, canvas, page) }
        if (!withHandles) return
        for (edge in SelectionEdge.entries) {
            val boundary = model.boundary(edge)
            if (boundary.location.pageNum == pageNum) drawHandle(boundary, edge, canvas, page, zoom)
        }
    }

    /** As one shape: where the boxes of two close lines overlap the color must not double. */
    private fun drawText(boxes: List<PdfRect>, canvas: Canvas, page: RectF) {
        path.rewind()
        for (box in boxes) {
            path.addRect(page.left + box.left, page.top + box.top, page.left + box.right, page.top + box.bottom, Path.Direction.CW)
        }
        canvas.drawPath(path, if (darkPageMode) darkTextPaint else lightTextPaint)
    }

    /** The same drop as in books: a circle below the line with one corner pointing at the letter. */
    private fun drawHandle(boundary: UiSelectionBoundary, edge: SelectionEdge, canvas: Canvas, page: RectF, zoom: Float) {
        val radius = handleRadius(boundary, zoom) / zoom
        val x = page.left + boundary.location.x
        val y = page.top + boundary.location.y
        val center = if (boundary.hangsRight(edge)) x + radius else x - radius
        canvas.drawCircle(center, y + radius, radius, handlePaint)
        canvas.drawRect(minOf(x, center), y, maxOf(x, center), y + radius, handlePaint)
    }

    /** In pixels. Beside small print a full-size handle would hide the next two lines. */
    private fun handleRadius(boundary: UiSelectionBoundary, zoom: Float): Float =
        (boundary.lineHeight * zoom * RADIUS_OF_LINE).coerceIn(MIN_RADIUS_DP * density, MAX_RADIUS_DP * density)

    /** From the point of a handle to the middle of its round part, in pixels. */
    fun handleCenter(boundary: UiSelectionBoundary, edge: SelectionEdge, zoom: Float): PointF {
        val radius = handleRadius(boundary, zoom)
        return PointF(if (boundary.hangsRight(edge)) radius else -radius, radius)
    }

    /** Handles hang outwards, clear of the selected text. */
    private fun UiSelectionBoundary.hangsRight(edge: SelectionEdge) = (edge == SelectionEdge.END) != isRtl

    private companion object {
        const val RADIUS_OF_LINE = .6f
        const val MIN_RADIUS_DP = 7f
        const val MAX_RADIUS_DP = 10f
    }
}
