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

import android.annotation.SuppressLint
import android.os.Parcel
import android.os.Parcelable
import android.util.SparseArray
import androidx.core.util.valueIterator
import androidx.pdf.PdfPoint
import androidx.pdf.selection.model.TextSelection

/**
 * The selection as it is shown.
 *
 * @param pages the selected text of every page that has any, in the order of the pages
 * @param startBoundary the foot of the edge where the selection begins in reading order
 * @param endBoundary the foot of the edge where it ends
 */
internal class SelectionModel(
    val pages: SparseArray<TextSelection>,
    val startBoundary: UiSelectionBoundary,
    val endBoundary: UiSelectionBoundary,
) {
    val selection: TextSelection by lazy(LazyThreadSafetyMode.NONE) {
        val parts = pages.valueIterator().asSequence().toList()
        parts.singleOrNull() ?: TextSelection(joinPages(parts.map { it.text.toString() }), parts.flatMap { it.bounds })
    }

    fun boundary(edge: SelectionEdge) = if (edge == SelectionEdge.END) endBoundary else startBoundary

    fun toSaved() = SavedSelection(startBoundary.location, endBoundary.location)

    companion object {
        /** A sentence goes on over the page break; after a finished one a new line begins. */
        fun joinPages(texts: List<String>): String = buildString {
            for (text in texts) {
                if (isNotEmpty()) {
                    val last = trimEnd('"', '\'', '\u201D', '\u2019', '\u00BB', ')').lastOrNull()
                    append(if (last != null && (last.isLetterOrDigit() || last in ",;-\u2013\u2014")) ' ' else '\n')
                }
                append(text)
            }
        }
    }
}

/**
 * @param isRtl the direction of the text at this edge, which decides to which side its handle hangs
 * @param lineHeight of the text at this edge, in page points
 */
internal class UiSelectionBoundary(val location: PdfPoint, val isRtl: Boolean, val lineHeight: Float)

/** What is kept of a selection while its view is gone. The text itself is read again. */
@SuppressLint("BanParcelableUsage")
internal class SavedSelection(val start: PdfPoint, val end: PdfPoint) : Parcelable {
    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        for (point in listOf(start, end)) {
            dest.writeInt(point.pageNum)
            dest.writeFloat(point.x)
            dest.writeFloat(point.y)
        }
    }

    companion object CREATOR : Parcelable.Creator<SavedSelection> {
        override fun createFromParcel(source: Parcel) = SavedSelection(readPoint(source), readPoint(source))

        override fun newArray(size: Int): Array<SavedSelection?> = arrayOfNulls(size)

        private fun readPoint(source: Parcel) = PdfPoint(source.readInt(), source.readFloat(), source.readFloat())
    }
}
