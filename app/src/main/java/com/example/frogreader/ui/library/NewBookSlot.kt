package com.example.frogreader.ui.library

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntOffset
import com.example.frogreader.data.model.Book

/** Tells [flight] where the library is going to put a book that is not in it yet. */
@Composable
internal fun ExpectNewBooks(
    flight: CoverFlight,
    grid: LazyGridState,
    entries: List<LibraryEntry>,
    sort: Int,
    /** All books are listed. A new one brings the library back to that, so of a part only the first place is known. */
    whole: Boolean,
    lastRead: Book?,
    lastReadDismissed: Boolean,
) {
    val find by rememberUpdatedState { title: String ->
        // Without a book that was opened the new one becomes the card in the dock.
        val index = if (lastRead?.lastOpenedAtMillis == null || (!whole && sort != 0)) null
            else newBookIndex(entries, sort, title, lastReadDismissed)
        index?.let { flight.slot(grid, entries, it, except = lastRead?.id) }
    }
    DisposableEffect(flight) {
        val expected = { title: String -> find(title) }
        flight.expected = expected
        onDispose { if (flight.expected === expected) flight.expected = { null } }
    }
}

/** The index a new, unread book gets among [entries], which are in the order of [sort]. */
internal fun newBookIndex(entries: List<LibraryEntry>, sort: Int, title: String, lastReadDismissed: Boolean): Int = when (sort) {
    1 -> entries.count { it.sortTitle < title.lowercase() }
    2 -> entries.count { (it.sortProgress ?: 0f) > 0f }
    // The book put away from the dock keeps the first place.
    else -> if (lastReadDismissed) 1 else 0
}

internal val LibraryEntry.sortTitle: String
    get() = when (this) {
        is LibraryEntry.BookEntry -> book.title.lowercase()
        is LibraryEntry.ShelfEntry -> shelf.name.lowercase()
    }

/** Null for what has no progress of its own: it stands after all books. */
internal val LibraryEntry.sortProgress: Float?
    get() = (this as? LibraryEntry.BookEntry)?.book?.takeUnless { it.isMarkdownBundle }?.libraryProgressFraction

/** Measured from a cover that is there: places in the grid differ only by their offset. */
private fun CoverFlight.slot(grid: LazyGridState, entries: List<LibraryEntry>, index: Int, except: String?): CoverFlight.Slot? {
    val items = grid.layoutInfo.visibleItemsInfo
    val here = items.firstOrNull { it.index == index }
    val to = when {
        // The grid goes to its very top for a book that comes first.
        here != null && index > 0 -> here.offset
        // A place out of sight is scrolled to, and the first row can only end up at the top.
        else -> items.firstOrNull { it.row >= 0 && it.column == index }?.let { IntOffset(it.offset.x, 0) }
    } ?: return null
    return items.firstNotNullOfOrNull { item ->
        // The book in the dock has another cover there.
        val book = (entries.getOrNull(item.index) as? LibraryEntry.BookEntry)?.book?.takeIf { it.id != except }
        book?.let { slotBeside(it.id, to - item.offset) }
    }
}
