package com.example.frogreader.ui.reader

import kotlin.math.roundToInt

/**
 * Contiguous slice `[startIndex, endIndexExclusive)` of the flat `ready.items` list
 * belonging to the currently open Markdown note inside a Vault / MD Bundle / MD.ZIP.
 *
 * Unlike book chapters, notes in a Markdown vault are independent documents:
 * scrolling or turning pages stops cleanly at the end of the active note instead
 * of bleeding into the next alphabetical note in the archive.
 */
internal data class MarkdownNoteSlice(
    val chapterIndex: Int,
    val startIndex: Int,
    val endIndexExclusive: Int,
) {
    val itemCount: Int get() = (endIndexExclusive - startIndex).coerceAtLeast(0)
    val lastIndex: Int get() = (endIndexExclusive - 1).coerceAtLeast(startIndex)
    val range: IntRange get() = startIndex..lastIndex

    fun toLocalIndex(globalIndex: Int): Int =
        (globalIndex - startIndex).coerceIn(0, (itemCount - 1).coerceAtLeast(0))

    fun toGlobalIndex(localIndex: Int): Int =
        (startIndex + localIndex).coerceIn(startIndex, lastIndex)

    fun fractionForPosition(globalPosition: Float): Float {
        if (itemCount <= 1) return 0f
        return ((globalPosition - startIndex) / (itemCount - 1).toFloat()).coerceIn(0f, 1f)
    }

    fun globalIndexForFraction(fraction: Float): Int {
        if (itemCount <= 1) return startIndex
        val local = (fraction.coerceIn(0f, 1f) * (itemCount - 1)).roundToInt()
        return toGlobalIndex(local)
    }
}

/**
 * Resolves the active note's slice for a Markdown collection, or `null` for ordinary books
 * (including single `.md` files) where the reader spans the full document stream.
 */
internal fun resolveMarkdownNoteSlice(
    isMarkdownBundle: Boolean,
    chapterStarts: List<Int>,
    itemCount: Int,
    anchorGlobalIndex: Int,
): MarkdownNoteSlice? {
    if (!isMarkdownBundle || chapterStarts.isEmpty() || itemCount <= 0) return null
    val clamped = anchorGlobalIndex.coerceIn(0, itemCount - 1)
    val chapter = ReaderNavigationPolicy.chapterIndexAt(chapterStarts, clamped)
    val start = chapterStarts[chapter].coerceIn(0, itemCount - 1)
    val end = (chapterStarts.getOrNull(chapter + 1) ?: itemCount).coerceIn(start + 1, itemCount)
    return MarkdownNoteSlice(
        chapterIndex = chapter,
        startIndex = start,
        endIndexExclusive = end,
    )
}
